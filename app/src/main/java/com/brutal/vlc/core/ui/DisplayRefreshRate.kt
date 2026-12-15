package com.brutal.vlc.core.ui

import android.app.Activity
import android.os.Build
import android.view.Display

/**
 * Selects the highest supported refresh rate mode (e.g., 120Hz / 90Hz) matching the
 * display's current physical resolution, automatically staying at 60Hz on 60Hz panels.
 */
fun Activity.enableAdaptiveHighRefreshRate() {
    runCatching {
        @Suppress("DEPRECATION")
        val activeDisplay: Display = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            display ?: windowManager.defaultDisplay
        } else {
            windowManager.defaultDisplay
        } ?: return

        val currentMode = activeDisplay.mode ?: return
        val bestMode = activeDisplay.supportedModes
            .filter {
                it.physicalWidth == currentMode.physicalWidth &&
                    it.physicalHeight == currentMode.physicalHeight
            }
            .maxByOrNull { it.refreshRate }
            ?: return

        val lp = window.attributes
        if (lp.preferredDisplayModeId != bestMode.modeId) {
            lp.preferredDisplayModeId = bestMode.modeId
            window.attributes = lp
        }
    }
}
