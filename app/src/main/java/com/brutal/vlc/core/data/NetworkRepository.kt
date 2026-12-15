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

data class NetworkBrowserState(
    val isDiscoveringLan: Boolean = false,
    val isBrowsing: Boolean = false,
    val discoveredHosts: List<NetworkItem> = emptyList(),
    val currentPathTitle: String? = null,
    val currentUri: String? = null,
    val directoryItems: List<NetworkItem> = emptyList(),
    val errorMessage: String? = null,
    val pendingAuth: PendingNetworkAuth? = null,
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
    ) {
        val url = buildServerUrl(protocol, host, port, path, username, password)
        bookmarkDao.upsert(
            NetworkBookmarkEntity(
                name = name.trim().ifBlank { host.trim() },
                protocol = protocol.name,
                host = host.trim(),
                port = port,
                path = path.trim(),
                username = username,
                password = password,
                fullUrl = url,
                lastConnectedAtMs = System.currentTimeMillis(),
            ),
        )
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

    suspend fun browseUri(uri: String, title: String, pushHistory: Boolean = true) {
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
                    it.copy(isBrowsing = false, errorMessage = err.message ?: "Unable to browse $uri")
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
            _browserState.update { it.copy(errorMessage = "${dialog.title}: ${dialog.text}") }
        }

        override fun onDisplay(dialog: Dialog.LoginDialog) {
            _browserState.update {
                it.copy(
                    pendingAuth = PendingNetworkAuth(
                        title = dialog.title ?: "Authentication Required",
                        message = dialog.text ?: "Enter credentials for share access",
                        defaultUsername = dialog.defaultUsername.orEmpty(),
                        asksStore = dialog.asksStore(),
                        dialog = dialog,
                    ),
                )
            }
        }

        override fun onDisplay(dialog: Dialog.QuestionDialog) {
            // Auto-accept trusted host / certificate continuation for local LAN shares
            dialog.postAction(1)
        }

        override fun onDisplay(dialog: Dialog.ProgressDialog) = Unit
        override fun onCanceled(dialog: Dialog) {
            if (_browserState.value.pendingAuth?.dialog == dialog) {
                _browserState.update { it.copy(pendingAuth = null) }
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
        fun buildServerUrl(
            protocol: NetworkProtocol,
            host: String,
            port: Int?,
            path: String,
            username: String,
            password: String,
        ): String {
            val cleanHost = host.trim()
                .removePrefix("${protocol.scheme}://")
                .trimEnd('/')
            val auth = if (username.isNotBlank()) {
                val u = URLEncoder.encode(username, "UTF-8")
                if (password.isNotBlank()) {
                    val p = URLEncoder.encode(password, "UTF-8")
                    "$u:$p@"
                } else {
                    "$u@"
                }
            } else {
                ""
            }
            val portPart = if (port != null && port != protocol.defaultPort) ":$port" else ""
            val normalizedPath = path.trim().let { p ->
                if (p.isEmpty()) "" else if (p.startsWith("/")) p else "/$p"
            }
            return "${protocol.scheme}://$auth$cleanHost$portPart$normalizedPath"
        }
    }
}
