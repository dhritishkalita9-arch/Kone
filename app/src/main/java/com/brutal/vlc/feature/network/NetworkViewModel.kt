package com.brutal.vlc.feature.network

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.brutal.vlc.core.data.NetworkBrowserState
import com.brutal.vlc.core.data.NetworkRepository
import com.brutal.vlc.core.database.entity.NetworkBookmarkEntity
import com.brutal.vlc.core.model.NetworkProtocol
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class NetworkUiState(
    val streamUrlInput: String = "",
    val bookmarks: List<NetworkBookmarkEntity> = emptyList(),
    val browser: NetworkBrowserState = NetworkBrowserState(),
    val showAddServerDialog: Boolean = false,
)

class NetworkViewModel(
    private val networkRepository: NetworkRepository,
) : ViewModel() {

    private val streamInput = MutableStateFlow("")
    private val showAddDialog = MutableStateFlow(false)

    val uiState: StateFlow<NetworkUiState> = combine(
        streamInput,
        networkRepository.observeBookmarks(),
        networkRepository.browserState,
        showAddDialog,
    ) { url, bookmarks, browser, addDialog ->
        NetworkUiState(
            streamUrlInput = url,
            bookmarks = bookmarks,
            browser = browser,
            showAddServerDialog = addDialog,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = NetworkUiState(),
    )

    fun updateStreamUrlInput(value: String) {
        streamInput.value = value
    }

    fun setAddServerDialogVisible(visible: Boolean) {
        showAddDialog.value = visible
    }

    fun scanLanShares() {
        viewModelScope.launch {
            networkRepository.startLanDiscovery()
        }
    }

    fun browse(uri: String, title: String) {
        viewModelScope.launch {
            networkRepository.browseUri(uri, title)
        }
    }

    fun browseUp() {
        viewModelScope.launch {
            networkRepository.browseUp()
        }
    }

    fun saveServerBookmark(
        name: String,
        protocol: NetworkProtocol,
        host: String,
        port: Int?,
        path: String,
        username: String,
        password: String,
    ) {
        viewModelScope.launch {
            networkRepository.saveBookmark(name, protocol, host, port, path, username, password)
            showAddDialog.value = false
        }
    }

    fun deleteBookmark(id: Long) {
        viewModelScope.launch {
            networkRepository.deleteBookmark(id)
        }
    }

    fun submitAuth(username: String, password: String, store: Boolean) {
        networkRepository.submitAuth(username, password, store)
    }

    fun dismissAuth() {
        networkRepository.dismissAuth()
    }

    class Factory(
        private val networkRepository: NetworkRepository,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return NetworkViewModel(networkRepository) as T
        }
    }
}
