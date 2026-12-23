package com.brutal.vlc.core.ui

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import androidx.annotation.DrawableRes
import com.brutal.vlc.R

enum class AppIconVariant(
    val code: String,
    val label: String,
    val subtitle: String,
    val description: String,
    val isDefault: Boolean,
    val aliasClassName: String,
    val mipmapRes: Int,
    @DrawableRes val previewRes: Int,
) {
    W2_ORANGE_GLASS(
        code = "w2_glass",
        label = "W2 GLASS",
        subtitle = "Warm White",
        description = "Unified orange frosted glass on warm alabaster",
        isDefault = true,
        aliasClassName = "com.brutal.vlc.MainActivityAliasW2",
        mipmapRes = R.mipmap.ic_launcher_w2,
        previewRes = R.drawable.icon_preview_w2,
    ),
    OBSIDIAN(
        code = "obsidian",
        label = "OBSIDIAN",
        subtitle = "Dark Glass",
        description = "Orange & opal-white frosted glass on midnight dark",
        isDefault = false,
        aliasClassName = "com.brutal.vlc.MainActivityAliasDark",
        mipmapRes = R.mipmap.ic_launcher,
        previewRes = R.drawable.icon_preview_obsidian,
    ),
    W3_FLAT_ORANGE(
        code = "w3_flat",
        label = "W3 FLAT",
        subtitle = "Pure White",
        description = "Minimal flat orange gradient mark on pure white",
        isDefault = false,
        aliasClassName = "com.brutal.vlc.MainActivityAliasW3",
        mipmapRes = R.mipmap.ic_launcher_w3,
        previewRes = R.drawable.icon_preview_w3,
    ),
    ;

    companion object {
        fun fromCode(code: String?): AppIconVariant =
            entries.firstOrNull { it.code == code } ?: W2_ORANGE_GLASS
    }
}

object AppIconManager {
    fun currentVariant(context: Context): AppIconVariant {
        val pm = context.packageManager
        return AppIconVariant.entries.firstOrNull { variant ->
            val state = pm.getComponentEnabledSetting(
                ComponentName(context, variant.aliasClassName),
            )
            when (state) {
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED -> true
                PackageManager.COMPONENT_ENABLED_STATE_DEFAULT -> variant.isDefault
                else -> false
            }
        } ?: AppIconVariant.W2_ORANGE_GLASS
    }

    fun applyVariant(context: Context, target: AppIconVariant) {
        val pm = context.packageManager
        // Enable target first so there is always an active LAUNCHER component.
        pm.setComponentEnabledSetting(
            ComponentName(context, target.aliasClassName),
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
            PackageManager.DONT_KILL_APP,
        )
        AppIconVariant.entries.forEach { variant ->
            if (variant != target) {
                pm.setComponentEnabledSetting(
                    ComponentName(context, variant.aliasClassName),
                    PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                    PackageManager.DONT_KILL_APP,
                )
            }
        }
    }
}
