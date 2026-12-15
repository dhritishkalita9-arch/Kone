package com.brutal.vlc.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext
import com.brutal.vlc.BrutalVlcApp
import com.brutal.vlc.core.audio.NeoSoundEngine

val LocalNeoSoundEngine = staticCompositionLocalOf<NeoSoundEngine?> { null }

object BrutalTheme {
    val colors: BrutalPalette
        @Composable
        @ReadOnlyComposable
        get() = LocalBrutalPalette.current
}

@Composable
fun BrutalVlcTheme(
    darkTheme: Boolean = false,
    hudMode: Boolean = false,
    content: @Composable () -> Unit,
) {
    val palette = when {
        hudMode -> PlayerHudBrutalPalette
        darkTheme -> DarkBrutalPalette
        else -> LightBrutalPalette
    }

    val materialColors = if (palette.isDark) {
        darkColorScheme(
            primary = palette.accentYellow,
            onPrimary = BrutalColors.PureBlack,
            secondary = palette.accentMint,
            onSecondary = BrutalColors.PureBlack,
            tertiary = palette.accentPink,
            onTertiary = BrutalColors.PureBlack,
            background = palette.canvas,
            onBackground = palette.ink,
            surface = palette.surface,
            onSurface = palette.ink,
            surfaceVariant = palette.surfaceAlt,
            onSurfaceVariant = palette.inkMuted,
            outline = palette.border,
        )
    } else {
        lightColorScheme(
            primary = palette.accentYellow,
            onPrimary = BrutalColors.PureBlack,
            secondary = palette.accentMint,
            onSecondary = BrutalColors.PureBlack,
            tertiary = palette.accentPink,
            onTertiary = BrutalColors.PureBlack,
            background = palette.canvas,
            onBackground = palette.ink,
            surface = palette.surface,
            onSurface = palette.ink,
            surfaceVariant = palette.surfaceAlt,
            onSurfaceVariant = palette.inkMuted,
            outline = palette.border,
        )
    }

    val context = LocalContext.current
    val resolvedSoundEngine = remember(context) {
        (context.applicationContext as? BrutalVlcApp)?.container?.soundEngine
    }

    CompositionLocalProvider(
        LocalBrutalPalette provides palette,
        LocalNeoSoundEngine provides resolvedSoundEngine,
    ) {
        MaterialTheme(
            colorScheme = materialColors,
            typography = BrutalMaterialTypography,
            content = content,
        )
    }
}
