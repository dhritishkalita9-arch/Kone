package com.brutal.vlc

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Lan
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.brutal.vlc.BrutalVlcApp
import com.brutal.vlc.core.datastore.AppSettings
import com.brutal.vlc.core.ui.applyDisplayRefreshRate
import com.brutal.vlc.feature.library.LibraryScreen
import com.brutal.vlc.feature.library.LibraryViewModel
import com.brutal.vlc.feature.network.NetworkScreen
import com.brutal.vlc.feature.network.NetworkViewModel
import com.brutal.vlc.feature.player.PlayerActivity
import com.brutal.vlc.feature.settings.AppUpdateDialog
import com.brutal.vlc.feature.settings.SettingsScreen
import com.brutal.vlc.feature.settings.SettingsViewModel
import kotlinx.coroutines.flow.first
import com.brutal.vlc.ui.theme.BrutalColors
import com.brutal.vlc.ui.theme.BrutalTheme
import com.brutal.vlc.ui.theme.BrutalVlcTheme
import com.brutal.vlc.ui.theme.neoBrutalBox
import com.brutal.vlc.ui.theme.neoClickable
import com.brutal.vlc.ui.theme.rememberNeoPressInteraction

enum class MainTab(
    val label: String,
    val icon: ImageVector,
    val accentSelector: @Composable () -> Color,
) {
    LIBRARY("LIBRARY", Icons.Default.Folder, { BrutalTheme.colors.accentYellow }),
    NETWORK("NETWORK", Icons.Default.Lan, { BrutalTheme.colors.accentMint }),
    SETTINGS("SETTINGS", Icons.Default.Settings, { BrutalTheme.colors.accentPink }),
}

class MainActivity : ComponentActivity() {

    private var lastHighRefreshPref: Boolean = false

    override fun onResume() {
        super.onResume()
        applyDisplayRefreshRate(lastHighRefreshPref)
        (application as BrutalVlcApp).container.appUpdateManager.refreshInstallPermissionState()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val appContainer = (application as BrutalVlcApp).container

        setContent {
            val settings by appContainer.settingsRepository.settings.collectAsStateWithLifecycle(
                initialValue = AppSettings(),
            )

            LaunchedEffect(settings.amoledDarkTheme) {
                val controller = WindowCompat.getInsetsController(window, window.decorView)
                controller.isAppearanceLightStatusBars = !settings.amoledDarkTheme
                controller.isAppearanceLightNavigationBars = !settings.amoledDarkTheme
            }

            LaunchedEffect(settings.highRefreshRateEnabled) {
                lastHighRefreshPref = settings.highRefreshRateEnabled
                applyDisplayRefreshRate(settings.highRefreshRateEnabled)
            }

            val libraryViewModel: LibraryViewModel = viewModel(
                factory = LibraryViewModel.Factory(
                    mediaRepository = appContainer.localMediaRepository,
                    settingsRepository = appContainer.settingsRepository,
                    playbackQueueManager = appContainer.playbackQueueManager,
                    thumbnailLoader = appContainer.thumbnailLoader,
                ),
            )
            val networkViewModel: NetworkViewModel = viewModel(
                factory = NetworkViewModel.Factory(appContainer.networkRepository),
            )
            val settingsViewModel: SettingsViewModel = viewModel(
                factory = SettingsViewModel.Factory(
                    settingsRepository = appContainer.settingsRepository,
                    mediaRepository = appContainer.localMediaRepository,
                    watchHistoryDao = appContainer.database.watchHistoryDao(),
                    appUpdateManager = appContainer.appUpdateManager,
                ),
            )
            val updateState by appContainer.appUpdateManager.state.collectAsStateWithLifecycle()

            LaunchedEffect(Unit) {
                if (appContainer.settingsRepository.settings.first().autoCheckUpdates) {
                    appContainer.appUpdateManager.checkForUpdates(manual = false)
                }
            }

            BrutalVlcTheme(darkTheme = settings.amoledDarkTheme) {
                var selectedTab by rememberSaveable { mutableStateOf(MainTab.LIBRARY) }

                Scaffold(
                    containerColor = BrutalTheme.colors.canvas,
                    contentWindowInsets = WindowInsets(0, 0, 0, 0),
                    bottomBar = {
                        BrutalBottomNavBar(
                            selectedTab = selectedTab,
                            onSelectTab = { selectedTab = it },
                        )
                    },
                ) { innerPadding ->
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(BrutalTheme.colors.canvas)
                            .statusBarsPadding()
                            .padding(innerPadding),
                    ) {
                        AnimatedContent(
                            targetState = selectedTab,
                            transitionSpec = {
                                val dir = if (targetState.ordinal >= initialState.ordinal) 1 else -1
                                (fadeIn(tween(150)) + slideInHorizontally(tween(170)) { it / 8 * dir }) togetherWith
                                    (fadeOut(tween(110)) + slideOutHorizontally(tween(140)) { -it / 10 * dir })
                            },
                            label = "mainTabTransition",
                        ) { tab ->
                            when (tab) {
                                MainTab.LIBRARY -> LibraryScreen(
                                    viewModel = libraryViewModel,
                                    onPlayMedia = { uri, title, folderPath, resumeMs, audioOnly, openSheet ->
                                        startActivity(
                                            PlayerActivity.createLaunchIntent(
                                                context = this@MainActivity,
                                                uri = uri,
                                                title = title,
                                                folderPath = folderPath,
                                                startPositionMs = resumeMs,
                                                audioOnly = audioOnly,
                                                openSheet = openSheet,
                                            ),
                                        )
                                    },
                                )
                                MainTab.NETWORK -> NetworkScreen(
                                    viewModel = networkViewModel,
                                    onPlayStream = { uri, title ->
                                        startActivity(
                                            PlayerActivity.createLaunchIntent(
                                                context = this@MainActivity,
                                                uri = uri,
                                                title = title,
                                                folderPath = "network://${uri.host.orEmpty()}",
                                                startPositionMs = 0L,
                                                audioOnly = false,
                                            ),
                                        )
                                    },
                                )
                                MainTab.SETTINGS -> SettingsScreen(viewModel = settingsViewModel)
                            }
                        }
                    }
                }

                AppUpdateDialog(
                    state = updateState,
                    updateManager = appContainer.appUpdateManager,
                )
            }
        }
    }
}

@Composable
private fun BrutalBottomNavBar(
    selectedTab: MainTab,
    onSelectTab: (MainTab) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(BrutalTheme.colors.canvas)
            .navigationBarsPadding()
            .padding(horizontal = 12.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        MainTab.entries.forEach { tab ->
            val selected = tab == selectedTab
            val (interactionSource, isPressed) = rememberNeoPressInteraction(hapticOnPress = true)
            val bg = if (selected) tab.accentSelector() else BrutalTheme.colors.surface
            val fg = if (selected) BrutalColors.PureBlack else BrutalTheme.colors.ink

            Box(
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 3.dp, bottom = 3.dp)
                    .neoBrutalBox(
                        backgroundColor = bg,
                        borderColor = BrutalTheme.colors.border,
                        shadowColor = BrutalTheme.colors.shadow,
                        borderWidth = BrutalTheme.colors.borderWidth,
                        cornerRadius = 2.dp,
                        shadowOffsetX = 3.dp,
                        shadowOffsetY = 3.dp,
                        pressTranslate = 2.dp,
                        isPressed = isPressed,
                    )
                    .neoClickable(interactionSource = interactionSource) {
                        onSelectTab(tab)
                    }
                    .padding(vertical = 10.dp, horizontal = 8.dp),
                contentAlignment = Alignment.Center,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                ) {
                    Icon(
                        imageVector = tab.icon,
                        contentDescription = tab.label,
                        tint = fg,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = tab.label,
                        style = MaterialTheme.typography.labelMedium,
                        color = fg,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}
