package com.brutal.vlc.feature.network

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Lan
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.VideoFile
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.brutal.vlc.core.database.entity.NetworkBookmarkEntity
import com.brutal.vlc.core.model.NetworkItem
import com.brutal.vlc.core.model.NetworkProtocol
import com.brutal.vlc.core.security.SecurityValidators
import com.brutal.vlc.ui.theme.BrutalColors
import com.brutal.vlc.ui.theme.BrutalMonoStyles
import com.brutal.vlc.ui.theme.BrutalTheme
import com.brutal.vlc.ui.theme.NeoButton
import com.brutal.vlc.ui.theme.NeoCard
import com.brutal.vlc.ui.theme.NeoChip
import com.brutal.vlc.ui.theme.NeoDialog
import com.brutal.vlc.ui.theme.NeoIconButton
import com.brutal.vlc.ui.theme.NeoTextField

@Composable
fun NetworkScreen(
    viewModel: NetworkViewModel,
    onPlayStream: (uri: Uri, title: String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val inDirectoryBrowser = state.browser.currentUri != null
    var streamUrlError by rememberSaveable { mutableStateOf<String?>(null) }

    BackHandler(enabled = inDirectoryBrowser) {
        viewModel.browseUp()
    }

    Box(modifier = modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Top Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 12.dp, end = 12.dp, top = 10.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f),
                ) {
                    if (inDirectoryBrowser) {
                        NeoIconButton(
                            icon = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Navigate up",
                            onClick = { viewModel.browseUp() },
                            containerColor = BrutalTheme.colors.accentMint,
                            contentColor = BrutalColors.PureBlack,
                            size = 38.dp,
                        )
                        Spacer(Modifier.width(10.dp))
                        Column {
                            Text(
                                text = (state.browser.currentPathTitle ?: "SHARE").uppercase(),
                                style = MaterialTheme.typography.titleLarge,
                                color = BrutalTheme.colors.ink,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = state.browser.currentDisplayUri
                                    ?: SecurityValidators.redactUrlCredentials(state.browser.currentUri.orEmpty()),
                                style = BrutalMonoStyles.CodecTag,
                                color = BrutalTheme.colors.inkMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    } else {
                        Column {
                            Text(
                                text = "NETWORK & STREAMS",
                                style = MaterialTheme.typography.headlineSmall,
                                color = BrutalTheme.colors.ink,
                            )
                            Text(
                                text = "SMB • FTP/SFTP • WEBDAV • UPnP/DLNA • HTTP/RTSP/HLS",
                                style = BrutalMonoStyles.CodecTag,
                                color = BrutalTheme.colors.inkMuted,
                            )
                        }
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    NeoIconButton(
                        icon = Icons.Default.Add,
                        contentDescription = "Add server bookmark",
                        onClick = { viewModel.setAddServerDialogVisible(true) },
                        containerColor = BrutalTheme.colors.accentYellow,
                        contentColor = BrutalColors.PureBlack,
                        size = 38.dp,
                    )
                    NeoIconButton(
                        icon = Icons.Default.Refresh,
                        contentDescription = "Scan LAN shares",
                        onClick = { viewModel.scanLanShares() },
                        containerColor = BrutalTheme.colors.accentMint,
                        contentColor = BrutalColors.PureBlack,
                        size = 38.dp,
                    )
                }
            }

            if (inDirectoryBrowser) {
                DirectoryBrowserList(
                    items = state.browser.directoryItems,
                    isBrowsing = state.browser.isBrowsing,
                    error = state.browser.errorMessage,
                    onItemClick = { item ->
                        if (item.isDirectory) {
                            viewModel.browse(item.uri, item.name)
                        } else {
                            onPlayStream(Uri.parse(item.uri), item.name)
                        }
                    },
                )
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    // Direct Stream URL Card
                    item(key = "direct_stream") {
                        NeoCard(modifier = Modifier.fillMaxWidth()) {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Link,
                                        contentDescription = null,
                                        tint = BrutalTheme.colors.ink,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Text(
                                        text = "DIRECT STREAM URL",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = BrutalTheme.colors.ink,
                                    )
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    NeoTextField(
                                        value = state.streamUrlInput,
                                        onValueChange = {
                                            streamUrlError = null
                                            viewModel.updateStreamUrlInput(it)
                                        },
                                        placeholder = "http://, rtsp://, rtmp://, m3u8, udp://...",
                                        textStyle = BrutalMonoStyles.Timestamp,
                                        trailingContent = if (state.streamUrlInput.isNotEmpty()) {
                                            {
                                                NeoIconButton(
                                                    icon = Icons.Default.Close,
                                                    contentDescription = "Clear",
                                                    onClick = {
                                                        streamUrlError = null
                                                        viewModel.updateStreamUrlInput("")
                                                    },
                                                    size = 26.dp,
                                                    iconSize = 14.dp,
                                                    shadowOffset = 2.dp,
                                                )
                                            }
                                        } else {
                                            null
                                        },
                                        modifier = Modifier.weight(1f),
                                    )
                                    NeoButton(
                                        text = "PLAY",
                                        leadingIcon = Icons.Default.PlayArrow,
                                        containerColor = BrutalTheme.colors.accentYellow,
                                        enabled = state.streamUrlInput.isNotBlank(),
                                        onClick = {
                                            val raw = state.streamUrlInput.trim()
                                            if (SecurityValidators.isSafeStreamUrl(raw)) {
                                                streamUrlError = null
                                                onPlayStream(Uri.parse(raw), SecurityValidators.redactUrlCredentials(raw))
                                            } else {
                                                streamUrlError = "Enter a valid network stream URL (http/https/rtsp/rtmp/smb/ftp/sftp/udp)."
                                            }
                                        },
                                    )
                                }
                                streamUrlError?.let { errMsg ->
                                    Text(
                                        text = errMsg,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = BrutalTheme.colors.accentPink,
                                    )
                                }
                            }
                        }
                    }

                    // Saved Bookmarks Section
                    item(key = "bookmarks_hdr") {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = "SAVED SERVERS",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = BrutalTheme.colors.ink,
                            )
                            NeoButton(
                                text = "+ SERVER",
                                containerColor = BrutalTheme.colors.accentYellow,
                                onClick = { viewModel.setAddServerDialogVisible(true) },
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                            )
                        }
                    }

                    if (state.bookmarks.isEmpty()) {
                        item(key = "no_bookmarks") {
                            NeoCard(modifier = Modifier.fillMaxWidth()) {
                                Text(
                                    text = "No saved servers yet. Tap + SERVER to add SMB/NAS, FTP, SFTP, or WebDAV bookmarks.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = BrutalTheme.colors.inkMuted,
                                )
                            }
                        }
                    } else {
                        items(state.bookmarks, key = { "bm:${it.id}" }) { bm ->
                            BookmarkRowCard(
                                bookmark = bm,
                                onBrowse = { viewModel.browseBookmark(bm) },
                                onDelete = { viewModel.deleteBookmark(bm.id) },
                            )
                        }
                    }

                    // LAN Auto-Discovery Section (UPnP / DLNA / SMB / mDNS)
                    item(key = "lan_hdr") {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = "LOCAL NETWORK (LAN / DLNA)",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = BrutalTheme.colors.ink,
                            )
                            NeoButton(
                                text = if (state.browser.isDiscoveringLan) "SCANNING..." else "SCAN LAN",
                                leadingIcon = Icons.Default.Lan,
                                containerColor = BrutalTheme.colors.accentMint,
                                onClick = { viewModel.scanLanShares() },
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                            )
                        }
                    }

                    state.browser.errorMessage?.let { err ->
                        item(key = "lan_err") {
                            NeoCard(
                                modifier = Modifier.fillMaxWidth(),
                                backgroundColor = BrutalTheme.colors.accentPink,
                            ) {
                                Text(
                                    text = err,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = BrutalColors.PureBlack,
                                )
                            }
                        }
                    }

                    if (state.browser.isDiscoveringLan && state.browser.discoveredHosts.isEmpty()) {
                        item(key = "lan_loading") {
                            NeoCard(modifier = Modifier.fillMaxWidth()) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(20.dp),
                                        color = BrutalTheme.colors.ink,
                                        strokeWidth = 2.5.dp,
                                    )
                                    Text(
                                        text = "Discovering SMB, UPnP/DLNA & mDNS servers...",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = BrutalTheme.colors.ink,
                                    )
                                }
                            }
                        }
                    } else if (state.browser.discoveredHosts.isEmpty()) {
                        item(key = "lan_empty") {
                            NeoCard(modifier = Modifier.fillMaxWidth()) {
                                Text(
                                    text = "Tap SCAN LAN to discover SMB shares, NAS devices, and DLNA/UPnP media servers on your Wi-Fi network.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = BrutalTheme.colors.inkMuted,
                                )
                            }
                        }
                    } else {
                        items(
                            items = state.browser.discoveredHosts,
                            key = { "host:${it.uri}" },
                        ) { host ->
                            NetworkShareItemCard(
                                item = host,
                                onClick = {
                                    if (host.isDirectory || host.isDiscoveredHost) {
                                        viewModel.browse(host.uri, host.name)
                                    } else {
                                        onPlayStream(Uri.parse(host.uri), host.name)
                                    }
                                },
                            )
                        }
                    }
                }
            }
        }

        if (state.showAddServerDialog) {
            AddServerDialog(
                errorMessage = state.formError,
                onDismiss = { viewModel.setAddServerDialogVisible(false) },
                onSave = { name, proto, host, port, path, user, pass ->
                    viewModel.saveServerBookmark(name, proto, host, port, path, user, pass)
                },
            )
        }

        state.browser.pendingAuth?.let { auth ->
            NetworkAuthPromptDialog(
                title = auth.title,
                message = auth.message,
                defaultUser = auth.defaultUsername,
                onSubmit = { u, p -> viewModel.submitAuth(u, p, store = true) },
                onDismiss = { viewModel.dismissAuth() },
            )
        }

        state.browser.pendingQuestion?.let { question ->
            NetworkQuestionDialog(
                title = question.title,
                message = question.message,
                cancelText = question.cancelText,
                action1Text = question.action1Text,
                action2Text = question.action2Text,
                isWarning = question.isWarning,
                onAction = { viewModel.answerQuestion(it) },
                onDismiss = { viewModel.dismissQuestion() },
            )
        }
    }
}

@Composable
private fun DirectoryBrowserList(
    items: List<NetworkItem>,
    isBrowsing: Boolean,
    error: String?,
    onItemClick: (NetworkItem) -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (error != null) {
            item(key = "dir_err") {
                NeoCard(
                    modifier = Modifier.fillMaxWidth(),
                    backgroundColor = BrutalTheme.colors.accentPink,
                ) {
                    Text(text = error, style = MaterialTheme.typography.bodyMedium, color = BrutalColors.PureBlack)
                }
            }
        }
        if (isBrowsing && items.isEmpty()) {
            item(key = "dir_loading") {
                NeoCard(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            color = BrutalTheme.colors.ink,
                            strokeWidth = 2.5.dp,
                        )
                        Text("Loading directory...", style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        } else if (items.isEmpty() && !isBrowsing) {
            item(key = "dir_empty") {
                NeoCard(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = "Empty remote directory or unsupported protocol listing.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = BrutalTheme.colors.inkMuted,
                    )
                }
            }
        } else {
            items(items, key = { "dir:${it.uri}" }) { item ->
                NetworkShareItemCard(item = item, onClick = { onItemClick(item) })
            }
        }
    }
}

@Composable
private fun BookmarkRowCard(
    bookmark: NetworkBookmarkEntity,
    onBrowse: () -> Unit,
    onDelete: () -> Unit,
) {
    NeoCard(
        modifier = Modifier.fillMaxWidth(),
        onClick = onBrowse,
        contentPadding = PaddingValues(10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .background(BrutalTheme.colors.accentYellow)
                    .border(2.dp, BrutalColors.PureBlack),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Default.Dns,
                    contentDescription = null,
                    tint = BrutalColors.PureBlack,
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    text = bookmark.name,
                    style = MaterialTheme.typography.titleMedium,
                    color = BrutalTheme.colors.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    NeoChip(
                        text = bookmark.protocol,
                        selected = true,
                        selectedColor = BrutalTheme.colors.accentMint,
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp),
                    )
                    Text(
                        text = bookmark.host,
                        style = BrutalMonoStyles.CodecTag,
                        color = BrutalTheme.colors.inkMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            NeoIconButton(
                icon = Icons.Default.Delete,
                contentDescription = "Delete server",
                onClick = onDelete,
                size = 34.dp,
                iconSize = 16.dp,
                shadowOffset = 2.dp,
            )
        }
    }
}

@Composable
private fun NetworkShareItemCard(
    item: NetworkItem,
    onClick: () -> Unit,
) {
    NeoCard(
        modifier = Modifier.fillMaxWidth(),
        onClick = onClick,
        contentPadding = PaddingValues(10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .background(
                        if (item.isDirectory || item.isDiscoveredHost) {
                            BrutalTheme.colors.accentMint
                        } else {
                            BrutalTheme.colors.accentYellow
                        },
                    )
                    .border(2.dp, BrutalColors.PureBlack),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = if (item.isDirectory || item.isDiscoveredHost) {
                        Icons.Default.Folder
                    } else {
                        Icons.Default.VideoFile
                    },
                    contentDescription = null,
                    tint = BrutalColors.PureBlack,
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.name,
                    style = MaterialTheme.typography.titleSmall,
                    color = BrutalTheme.colors.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = item.protocolLabel,
                    style = BrutalMonoStyles.CodecTag,
                    color = BrutalTheme.colors.inkMuted,
                )
            }
        }
    }
}

@Composable
private fun AddServerDialog(
    errorMessage: String?,
    onDismiss: () -> Unit,
    onSave: (
        name: String,
        protocol: NetworkProtocol,
        host: String,
        port: Int?,
        path: String,
        username: String,
        password: String,
    ) -> Unit,
) {
    val supportedProtocols = listOf(
        NetworkProtocol.SMB,
        NetworkProtocol.FTP,
        NetworkProtocol.FTPS,
        NetworkProtocol.FTPES,
        NetworkProtocol.SFTP,
        NetworkProtocol.WEBDAV,
        NetworkProtocol.WEBDAVS,
    )
    var protocol by rememberSaveable { mutableStateOf(NetworkProtocol.SMB) }
    var name by rememberSaveable { mutableStateOf("") }
    var host by rememberSaveable { mutableStateOf("") }
    var portStr by rememberSaveable { mutableStateOf("445") }
    var path by rememberSaveable { mutableStateOf("") }
    var username by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }

    NeoDialog(
        title = "Add Server Bookmark",
        onDismiss = onDismiss,
        headerColor = BrutalTheme.colors.accentMint,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .height(380.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                supportedProtocols.forEach { p ->
                    NeoChip(
                        text = p.name,
                        selected = p == protocol,
                        selectedColor = BrutalTheme.colors.accentYellow,
                        onClick = {
                            protocol = p
                            portStr = p.defaultPort?.toString().orEmpty()
                        },
                    )
                }
            }
            NeoTextField(value = name, onValueChange = { name = it }, placeholder = "Label (e.g. Home NAS)")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                NeoTextField(
                    value = host,
                    onValueChange = { host = it },
                    placeholder = "IP or Hostname (192.168.1.10)",
                    modifier = Modifier.weight(1f),
                )
                NeoTextField(
                    value = portStr,
                    onValueChange = { portStr = it },
                    placeholder = "Port",
                    textStyle = BrutalMonoStyles.Timestamp,
                    modifier = Modifier.width(78.dp),
                )
            }
            NeoTextField(value = path, onValueChange = { path = it }, placeholder = "Share / Folder Path (optional)")
            NeoTextField(value = username, onValueChange = { username = it }, placeholder = "Username (optional)")
            NeoTextField(
                value = password,
                onValueChange = { password = it },
                placeholder = "Password (optional)",
                visualTransformation = PasswordVisualTransformation(),
            )
            errorMessage?.let { err ->
                Text(
                    text = err,
                    style = MaterialTheme.typography.bodySmall,
                    color = BrutalTheme.colors.accentPink,
                )
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                NeoButton(
                    text = "CANCEL",
                    containerColor = BrutalTheme.colors.surfaceAlt,
                    contentColor = BrutalTheme.colors.ink,
                    onClick = onDismiss,
                )
                Spacer(Modifier.width(8.dp))
                NeoButton(
                    text = "SAVE",
                    containerColor = BrutalTheme.colors.accentYellow,
                    enabled = host.isNotBlank(),
                    onClick = {
                        onSave(
                            name,
                            protocol,
                            host,
                            portStr.toIntOrNull(),
                            path,
                            username,
                            password,
                        )
                    },
                )
            }
        }
    }
}

@Composable
private fun NetworkAuthPromptDialog(
    title: String,
    message: String,
    defaultUser: String,
    onSubmit: (String, String) -> Unit,
    onDismiss: () -> Unit,
) {
    var user by rememberSaveable { mutableStateOf(defaultUser) }
    var pass by rememberSaveable { mutableStateOf("") }

    NeoDialog(
        title = title,
        onDismiss = onDismiss,
        headerColor = BrutalTheme.colors.accentPink,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(text = message, style = MaterialTheme.typography.bodySmall, color = BrutalTheme.colors.ink)
            NeoTextField(value = user, onValueChange = { user = it }, placeholder = "Username")
            NeoTextField(
                value = pass,
                onValueChange = { pass = it },
                placeholder = "Password",
                visualTransformation = PasswordVisualTransformation(),
            )
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                NeoButton(
                    text = "CANCEL",
                    containerColor = BrutalTheme.colors.surfaceAlt,
                    contentColor = BrutalTheme.colors.ink,
                    onClick = onDismiss,
                )
                Spacer(Modifier.width(8.dp))
                NeoButton(
                    text = "CONNECT",
                    containerColor = BrutalTheme.colors.accentMint,
                    onClick = { onSubmit(user, pass) },
                )
            }
        }
    }
}

@Composable
private fun NetworkQuestionDialog(
    title: String,
    message: String,
    cancelText: String,
    action1Text: String?,
    action2Text: String?,
    isWarning: Boolean,
    onAction: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    NeoDialog(
        title = title,
        onDismiss = onDismiss,
        headerColor = if (isWarning) BrutalTheme.colors.accentPink else BrutalTheme.colors.accentYellow,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(text = message, style = MaterialTheme.typography.bodySmall, color = BrutalTheme.colors.ink)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
            ) {
                NeoButton(
                    text = cancelText.uppercase(),
                    containerColor = BrutalTheme.colors.surfaceAlt,
                    contentColor = BrutalTheme.colors.ink,
                    onClick = onDismiss,
                )
                action2Text?.let { label ->
                    NeoButton(
                        text = label.uppercase(),
                        containerColor = BrutalTheme.colors.accentYellow,
                        onClick = { onAction(2) },
                    )
                }
                action1Text?.let { label ->
                    NeoButton(
                        text = label.uppercase(),
                        containerColor = BrutalTheme.colors.accentMint,
                        onClick = { onAction(1) },
                    )
                }
            }
        }
    }
}
