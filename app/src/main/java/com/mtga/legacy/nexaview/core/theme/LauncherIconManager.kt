package com.mtga.legacy.nexaview.core.theme

import android.app.UiModeManager
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.os.Build
import com.mtga.legacy.nexaview.core.net.BiliClient
import com.mtga.legacy.nexaview.core.prefs.AppPrefs

/** Applies the user-selected launcher icon through activity aliases. */
object LauncherIconManager {
    // The source namespace differs from the applicationId. Keep the full class names here so
    // ComponentName does not accidentally resolve aliases under com.mtga.legacy.nexaview.ui.
    private const val LIGHT_ALIAS = "com.mtga.legacy.nexaview.ui.MainLauncherLightIconAlias"
    private const val DARK_ALIAS = "com.mtga.legacy.nexaview.ui.MainLauncherDarkIconAlias"
    private const val LEGACY_ALIAS = "com.mtga.legacy.nexaview.ui.MainLauncherDarkAlias"

    fun supportsManualSwitch(): Boolean = Build.VERSION.SDK_INT >= 21

    fun supportsAutomaticSwitch(context: Context): Boolean {
        if (!supportsManualSwitch() || Build.VERSION.SDK_INT < 29) return false
        val uiModeManager = context.getSystemService(Context.UI_MODE_SERVICE) as? UiModeManager
        return uiModeManager != null
    }

    fun apply(context: Context) {
        if (!supportsManualSwitch()) return
        val mode = BiliClient.prefs.appIconMode
        val dark = when {
            mode == AppPrefs.APP_ICON_MODE_DARK -> true
            mode == AppPrefs.APP_ICON_MODE_AUTO && supportsAutomaticSwitch(context) ->
                (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
            else -> false
        }
        val packageManager = context.packageManager
        setEnabled(context, packageManager, LEGACY_ALIAS, false)
        setEnabled(context, packageManager, LIGHT_ALIAS, !dark)
        setEnabled(context, packageManager, DARK_ALIAS, dark)
    }

    private fun setEnabled(context: Context, packageManager: PackageManager, className: String, enabled: Boolean) {
        val component = ComponentName(context, className)
        val state = if (enabled) PackageManager.COMPONENT_ENABLED_STATE_ENABLED else PackageManager.COMPONENT_ENABLED_STATE_DISABLED
        runCatching {
            packageManager.setComponentEnabledSetting(component, state, PackageManager.DONT_KILL_APP)
        }
    }
}
