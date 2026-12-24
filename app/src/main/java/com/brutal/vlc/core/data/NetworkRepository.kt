package com.brutal.vlc.core.data

import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import com.brutal.vlc.core.database.dao.NetworkBookmarkDao
import com.brutal.vlc.core.database.entity.NetworkBookmarkEntity
import com.brutal.vlc.core.datastore.SettingsRepository
import com.brutal.vlc.core.model.NetworkItem
import com.brutal.vlc.core.model.NetworkProtocol
import com.brutal.vlc.core.security.CredentialCipher
import com.brutal.vlc.core.security.SecurityValidators
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import org.videolan.libvlc.Dialog
import org.videolan.libvlc.LibVLC
import org.videolan.libvlc.interfaces.IMedia
import org.videolan.libvlc.util.MediaBrowser
import java.net.URLEncoder

data class PendingNetworkAuth(
    val title: String,
    val message: String,
    val defaultUsername: String,
    val asksStore: Boolean,
    internal val dialog: Dialog.LoginDialog,
)

data class PendingNetworkQuestion(
    val title: String,
    val message: String,
    val cancelText: String,
    val action1Text: String?,
    val action2Text: String?,
    val isWarning: Boolean,
    internal val dialog: Dialog.QuestionDialog,
)

data class NetworkBrowserState(
    val isDiscoveringLan: Boolean = false,
    val isBrowsing: Boolean = false,
    val discoveredHosts: List<NetworkItem> = emptyList(),
    val currentPathTitle: String? = null,
    val currentUri: String? = null,
    val currentDisplayUri: String? = null,
    val directoryItems: List<NetworkItem> = emptyList(),
    val errorMessage: String? = null,
    val pendingAuth: PendingNetworkAuth? = null,
    val pendingQuestion: PendingNetworkQuestion? = null,
)

class NetworkRepository(
    private val context: Context,
    private val bookmarkDao: NetworkBookmarkDao,
    private val settingsRepository: SettingsRepository,
) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val _browserState = MutableStateFlow(NetworkBrowserState())
    val browserState: StateFlow<NetworkBrowserState> = _browserState.asStateFlow()

    private var libVlc: LibVLC? = null
    private var activeSmbV1: Boolean? = null
    private var mediaBrowser: MediaBrowser? = null
    private var activeModeDiscoveringLan = true

    private val backStack = ArrayDeque<Pair<String, String>>() // uri to title

    fun observeBookmarks(): Flow<List<NetworkBookmarkEntity>> = bookmarkDao.observeAll()

    suspend fun saveBookmark(
        name: String,
        protocol: NetworkProtocol,
        host: String,
        port: Int?,
        path: String,
        username: String,
        password: String,
    ): Result<Unit> = runCatching {
        val cleanHost = SecurityValidators.normalizeAndValidateHost(host, protocol.scheme)
        require(SecurityValidators.isValidPort(port)) { "Port must be between 1 and 65535." }
        val cleanName = SecurityValidators.sanitizeControlChars(name, maxLen = 80).ifBlank { cleanHost }
        val cleanPath = SecurityValidators.sanitizeControlChars(path, maxLen = 512)
        val cleanUser = SecurityValidators.sanitizeControlChars(username, maxLen = 128)
        val cleanPass = SecurityValidators.sanitizeControlChars(password, maxLen = 256)
        val displayUrl = buildDisplayUrl(protocol, cleanHost, port, cleanPath)
        val encryptedPass = if (cleanPass.isEmpty()) "" else CredentialCipher.encrypt(cleanPass)
        bookmarkDao.upsert(
            NetworkBookmarkEntity(
                name = cleanName,
                protocol = protocol.name,
                host = cleanHost,
                port = port,
                path = cleanPath,
                username = cleanUser,
                password = encryptedPass,
                fullUrl = displayUrl,
                lastConnectedAtMs = System.currentTimeMillis(),
            ),
        )
    }

    suspend fun migrateLegacyBookmarksIfNeeded() {
        val rows = bookmarkDao.observeAll().first()
        rows.forEach { bm ->
            val needsPasswordEnc = bm.password.isNotEmpty() && !SecurityValidators.isEncryptedValue(bm.password)
            val redactedUrl = SecurityValidators.redactUrlCredentials(bm.fullUrl)
            val needsUrlRedact = redactedUrl != bm.fullUrl
            if (needsPasswordEnc || needsUrlRedact) {
                val updatedPass = if (needsPasswordEnc) {
                    runCatching { CredentialCipher.encrypt(bm.password) }.getOrDefault("")
                } else {
                    bm.password
                }
                bookmarkDao.upsert(bm.copy(password = updatedPass, fullUrl = redactedUrl))
            }
        }
    }

    fun resolveBookmarkUrl(bookmark: NetworkBookmarkEntity): String {
        val protocol = NetworkProtocol.entries.firstOrNull {
            it.name.equals(bookmark.protocol, ignoreCase = true)
        } ?: NetworkProtocol.fromScheme(Uri.parse(bookmark.fullUrl).scheme)
        val decryptedPass = CredentialCipher.decrypt(bookmark.password)
        return buildServerUrl(
            protocol = protocol,
            host = bookmark.host,
            port = bookmark.port,
            path = bookmark.path,
            username = bookmark.username,
            password = decryptedPass,
        )
    }

    suspend fun browseBookmark(bookmark: NetworkBookmarkEntity) {
        val resolved = runCatching { resolveBookmarkUrl(bookmark) }
        resolved.onSuccess { realUrl ->
            browseUri(
                uri = realUrl,
                title = bookmark.name,
                displayUri = SecurityValidators.redactUrlCredentials(realUrl),
            )
        }.onFailure { err ->
            _browserState.update {
                it.copy(errorMessage = err.message ?: "Invalid server bookmark configuration.")
            }
        }
    }

    suspend fun deleteBookmark(id: Long) {
        bookmarkDao.deleteById(id)
    }

    suspend fun startLanDiscovery() {
        val smbV1 = settingsRepository.settings.first().smbForceV1
        ensureLibVlcAndBrowser(smbV1)

        activeModeDiscoveringLan = true
        backStack.clear()
        _browserState.update {
            it.copy(
                isDiscoveringLan = true,
                isBrowsing = false,
                currentPathTitle = null,
                currentUri = null,
                currentDisplayUri = null,
                directoryItems = emptyList(),
                errorMessage = null,
            )
        }

        mainHandler.post {
            runCatching {
                mediaBrowser?.discoverNetworkShares()
            }.onFailure { err ->
                _browserState.update {
                    it.copy(isDiscoveringLan = false, errorMessage = err.message ?: "LAN discovery failed.")
                }
            }
        }
    }

    suspend fun browseUri(
        uri: String,
        title: String,
        pushHistory: Boolean = true,
        displayUri: String = SecurityValidators.redactUrlCredentials(uri),
    ) {
        val parsedScheme = runCatching { Uri.parse(uri).scheme }.getOrNull()
        if (!SecurityValidators.isSafeMediaScheme(parsedScheme) || parsedScheme.isNullOrBlank()) {
            _browserState.update { it.copy(errorMessage = "Unsupported network URL scheme.") }
            return
        }
        val smbV1 = settingsRepository.settings.first().smbForceV1
        ensureLibVlcAndBrowser(smbV1)

        val prevUri = _browserState.value.currentUri
        val prevTitle = _browserState.value.currentPathTitle
        if (pushHistory && prevUri != null && prevTitle != null && prevUri != uri) {
            backStack.addLast(prevUri to prevTitle)
        }

        activeModeDiscoveringLan = false
        _browserState.update {
            it.copy(
                isBrowsing = true,
                isDiscoveringLan = false,
                currentUri = uri,
                currentDisplayUri = displayUri,
                currentPathTitle = title,
                directoryItems = emptyList(),
                errorMessage = null,
            )
        }

        mainHandler.post {
            runCatching {
                mediaBrowser?.browse(uri, MediaBrowser.Flag.Interact)
            }.onFailure { err ->
                _browserState.update {
                    it.copy(
                        isBrowsing = false,
                        errorMessage = SecurityValidators.redactUrlCredentials(
                            err.message ?: "Unable to browse $displayUri",
                        ),
                    )
                }
            }
        }
    }

    suspend fun browseUp(): Boolean {
        val prev = backStack.removeLastOrNull()
        return if (prev != null) {
            browseUri(prev.first, prev.second, pushHistory = false)
            true
        } else if (_browserState.value.currentUri != null) {
            _browserState.update {
                it.copy(
                    currentUri = null,
                    currentDisplayUri = null,
                    currentPathTitle = null,
                    directoryItems = emptyList(),
                    isBrowsing = false,
                )
            }
            true
        } else {
            false
        }
    }

    fun submitAuth(username: String, password: String, store: Boolean) {
        val pending = _browserState.value.pendingAuth ?: return
        _browserState.update { it.copy(pendingAuth = null) }
        pending.dialog.postLogin(username, password, store)
    }

    fun dismissAuth() {
        val pending = _browserState.value.pendingAuth ?: return
        _browserState.update { it.copy(pendingAuth = null) }
        pending.dialog.dismiss()
    }

    fun answerQuestion(action: Int) {
        val pending = _browserState.value.pendingQuestion ?: return
        _browserState.update { it.copy(pendingQuestion = null) }
        pending.dialog.postAction(action)
    }

    fun dismissQuestion() {
        val pending = _browserState.value.pendingQuestion ?: return
        _browserState.update { it.copy(pendingQuestion = null) }
        pending.dialog.dismiss()
    }

    fun release() {
        mainHandler.post {
            runCatching { libVlc?.let { Dialog.setCallbacks(it, null) } }
            runCatching { mediaBrowser?.release() }
            runCatching { libVlc?.release() }
            mediaBrowser = null
            libVlc = null
        }
    }

    private fun ensureLibVlcAndBrowser(smbV1: Boolean) {
        if (libVlc != null && mediaBrowser != null && activeSmbV1 == smbV1) return

        mainHandler.post {
            runCatching { libVlc?.let { Dialog.setCallbacks(it, null) } }
            runCatching { mediaBrowser?.release() }
            runCatching { libVlc?.release() }

            activeSmbV1 = smbV1
            val opts = arrayListOf("--avcodec-fast")
            if (smbV1) opts.add("--smb-force-v1")

            val instance = LibVLC(context, opts)
            Dialog.setCallbacks(instance, dialogCallbacks)
            val browser = MediaBrowser(instance, browserListener, mainHandler)

            libVlc = instance
            mediaBrowser = browser
        }
    }

    private val dialogCallbacks = object : Dialog.Callbacks {
        override fun onDisplay(dialog: Dialog.ErrorMessage) {
            val safeText = SecurityValidators.redactUrlCredentials(dialog.text.orEmpty())
            _browserState.update { it.copy(errorMessage = "${dialog.title}: $safeText") }
        }

        override fun onDisplay(dialog: Dialog.LoginDialog) {
            _browserState.update {
                it.copy(
                    pendingAuth = PendingNetworkAuth(
                        title = dialog.title ?: "Authentication Required",
                        message = SecurityValidators.redactUrlCredentials(
                            dialog.text ?: "Enter credentials for share access",
                        ),
                        defaultUsername = dialog.defaultUsername.orEmpty(),
                        asksStore = dialog.asksStore(),
                        dialog = dialog,
                    ),
                )
            }
        }

        override fun onDisplay(dialog: Dialog.QuestionDialog) {
            // Require explicit user confirmation for TLS certificates, SSH host keys, and prompts
            val qType = dialog.getQuestionType()
            _browserState.update {
                it.copy(
                    pendingQuestion = PendingNetworkQuestion(
                        title = dialog.title ?: "Security Confirmation",
                        message = SecurityValidators.redactUrlCredentials(
                            dialog.text ?: "Confirm whether to trust and continue this connection.",
                        ),
                        cancelText = dialog.getCancelText()?.takeIf { t -> t.isNotBlank() } ?: "Cancel",
                        action1Text = dialog.getAction1Text()?.takeIf { t -> t.isNotBlank() },
                        action2Text = dialog.getAction2Text()?.takeIf { t -> t.isNotBlank() },
                        isWarning = qType == Dialog.QuestionDialog.TYPE_WARNING ||
                            qType == Dialog.QuestionDialog.TYPE_ERROR,
                        dialog = dialog,
                    ),
                )
            }
        }

        override fun onDisplay(dialog: Dialog.ProgressDialog) = Unit
        override fun onCanceled(dialog: Dialog) {
            _browserState.update { st ->
                st.copy(
                    pendingAuth = if (st.pendingAuth?.dialog == dialog) null else st.pendingAuth,
                    pendingQuestion = if (st.pendingQuestion?.dialog == dialog) null else st.pendingQuestion,
                )
            }
        }

        override fun onProgressUpdate(dialog: Dialog.ProgressDialog) = Unit
    }

    private val browserListener = object : MediaBrowser.EventListener {
        override fun onMediaAdded(index: Int, media: IMedia) {
            val item = convertMediaToNetworkItem(media)
            _browserState.update { st ->
                if (activeModeDiscoveringLan) {
                    val updated = (st.discoveredHosts + item).distinctBy { it.uri }
                    st.copy(discoveredHosts = updated)
                } else {
                    val updated = (st.directoryItems + item).distinctBy { it.uri }
                        .sortedWith(compareByDescending<NetworkItem> { it.isDirectory }.thenBy { it.name.lowercase() })
                    st.copy(directoryItems = updated)
                }
            }
        }

        override fun onMediaRemoved(index: Int, media: IMedia) {
            val uriStr = media.uri.toString()
            _browserState.update { st ->
                st.copy(
                    discoveredHosts = st.discoveredHosts.filterNot { it.uri == uriStr },
                    directoryItems = st.directoryItems.filterNot { it.uri == uriStr },
                )
            }
        }

        override fun onBrowseEnd() {
            _browserState.update {
                it.copy(
                    isDiscoveringLan = false,
                    isBrowsing = false,
                )
            }
        }
    }

    private fun convertMediaToNetworkItem(media: IMedia): NetworkItem {
        val uri = media.uri
        val uriStr = uri.toString()
        val isDir = media.type == IMedia.Type.Directory
        val title = media.getMeta(IMedia.Meta.Title)
            ?.takeIf { it.isNotBlank() }
            ?: uri.lastPathSegment
            ?: uriStr
        val proto = NetworkProtocol.fromScheme(uri.scheme).label
        return NetworkItem(
            uri = uriStr,
            name = title,
            isDirectory = isDir,
            protocolLabel = proto,
            isDiscoveredHost = activeModeDiscoveringLan,
        )
    }

    companion object {
        fun buildDisplayUrl(
            protocol: NetworkProtocol,
            host: String,
            port: Int?,
            path: String,
        ): String = buildServerUrl(
            protocol = protocol,
            host = host,
            port = port,
            path = path,
            username = "",
            password = "",
        )

        fun buildServerUrl(
            protocol: NetworkProtocol,
            host: String,
            port: Int?,
            path: String,
            username: String,
            password: String,
        ): String {
            val cleanHost = SecurityValidators.normalizeAndValidateHost(host, protocol.scheme)
            require(SecurityValidators.isValidPort(port)) { "Port must be between 1 and 65535." }
            val cleanUser = SecurityValidators.sanitizeControlChars(username, maxLen = 128)
            val cleanPass = SecurityValidators.sanitizeControlChars(password, maxLen = 256)
            val cleanPath = SecurityValidators.sanitizeControlChars(path, maxLen = 512)
            val auth = if (cleanUser.isNotBlank()) {
                val u = URLEncoder.encode(cleanUser, "UTF-8")
                if (cleanPass.isNotBlank()) {
                    val p = URLEncoder.encode(cleanPass, "UTF-8")
                    "$u:$p@"
                } else {
                    "$u@"
                }
            } else {
                ""
            }
            val portPart = if (port != null && port != protocol.defaultPort) ":$port" else ""
            val normalizedPath = cleanPath.let { p ->
                if (p.isEmpty()) "" else if (p.startsWith("/")) p else "/$p"
            }
            return "${protocol.scheme}://$auth$cleanHost$portPart$normalizedPath"
        }
    }
}
