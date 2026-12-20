package com.mtga.legacy.nexaview.core.theme

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.res.Configuration
import android.os.Build
import com.mtga.legacy.nexaview.R
import com.mtga.legacy.nexaview.core.net.BiliClient
import com.mtga.legacy.nexaview.core.prefs.AppPrefs
import com.mtga.legacy.nexaview.feature.live.LivePlayerActivity
import com.mtga.legacy.nexaview.feature.player.PlayerActivity

object ThemePresets {
    data class Spec(
        val baseThemeRes: Int,
        val overlayRes: Int? = null,
    )

    fun applyTo(activity: Activity) {
        val spec = resolve(activity)
        activity.setTheme(spec.baseThemeRes)
        spec.overlayRes?.let { activity.theme.applyStyle(it, true) }
    }

    fun resolve(context: Context): Spec {
        // Player is frozen for this iteration: do not follow preset.
        val activity = context.findActivity()
        if (activity is PlayerActivity || activity is LivePlayerActivity) {
            return Spec(baseThemeRes = R.style.Theme_NexaView_Player_Fixed, overlayRes = null)
        }

        val preset =
            AppPrefs.normalizeThemePreset(
                runCatching { BiliClient.prefs.themePreset }.getOrNull(),
            )
        val appearance = resolveAppearanceMode(context)

        return when (preset) {
            AppPrefs.THEME_PRESET_TV_PINK ->
                Spec(
                    baseThemeRes = if (appearance == AppPrefs.APPEARANCE_MODE_DARK) R.style.Theme_NexaView_Base_Dark else R.style.Theme_NexaView_Base_PinkLight,
                    overlayRes = R.style.ThemeOverlay_NexaView_Accent_TvPink,
                )

            AppPrefs.THEME_PRESET_TV_PINK_ILLUSTRATION ->
                Spec(
                    baseThemeRes = if (appearance == AppPrefs.APPEARANCE_MODE_DARK) R.style.Theme_NexaView_Base_Dark else R.style.Theme_NexaView_Base_TvPinkIllustration,
                    overlayRes = R.style.ThemeOverlay_NexaView_Accent_Classic,
                )

            else ->
                Spec(
                    baseThemeRes = if (appearance == AppPrefs.APPEARANCE_MODE_LIGHT) R.style.Theme_NexaView_Base_PinkLight else R.style.Theme_NexaView_Base_Dark,
                    overlayRes = R.style.ThemeOverlay_NexaView_Accent_Violet,
                )
        }
    }

    fun resolveAppearanceMode(context: Context): String {
        val configured = AppPrefs.normalizeAppearanceMode(runCatching { BiliClient.prefs.appearanceMode }.getOrNull())
        if (configured != AppPrefs.APPEARANCE_MODE_AUTO) return configured
        // Android TV boxes and API19 devices often report UI_MODE_NIGHT_NO even
        // though they have no system appearance switch. Only trust the system
        // night flag on Android 10+, where it is an actual user setting.
        if (Build.VERSION.SDK_INT >= 29) {
            val mask = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
            if (mask == Configuration.UI_MODE_NIGHT_YES) return AppPrefs.APPEARANCE_MODE_DARK
            if (mask == Configuration.UI_MODE_NIGHT_NO) return AppPrefs.APPEARANCE_MODE_LIGHT
        }
        // Keep auto mode useful on legacy TVs: use the device timezone and a
        // predictable daytime window when no system setting is available.
        val hour = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)
        return if (hour in 6..17) AppPrefs.APPEARANCE_MODE_LIGHT else AppPrefs.APPEARANCE_MODE_DARK
    }

    private fun Context.findActivity(): Activity? {
        var current: Context? = this
        while (current is ContextWrapper) {
            if (current is Activity) return current
            current = current.baseContext
        }
        return current as? Activity
    }
}
