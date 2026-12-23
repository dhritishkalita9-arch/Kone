package com.brutal.vlc.core.ui

import android.app.Activity
import android.os.Build
import android.view.Display

/**
 * Applies either battery-saving OS adaptive refresh rate (modeId = 0, recommended)
 * or forces the highest matching refresh rate mode (e.g. 120Hz / 90Hz) when opted in.
 */
fun Activity.applyDisplayRefreshRate(preferHighRefreshRate: Boolean) {
    runCatching {
        val lp = window.attributes
        if (!preferHighRefreshRate) {
            if (lp.preferredDisplayModeId != 0) {
                lp.preferredDisplayModeId = 0
                window.attributes = lp
            }
            return
        }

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

        if (lp.preferredDisplayModeId != bestMode.modeId) {
            lp.preferredDisplayModeId = bestMode.modeId
            window.attributes = lp
        }
    }
}
