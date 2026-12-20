package com.mtga.legacy.nexaview

import android.os.Build
import android.content.res.Configuration
import androidx.multidex.MultiDexApplication
import com.mtga.legacy.nexaview.core.log.AppLog
import com.mtga.legacy.nexaview.core.log.CrashTracker
import com.mtga.legacy.nexaview.core.emote.ReplyEmotePanelRepository
import com.mtga.legacy.nexaview.core.net.BiliClient
import com.mtga.legacy.nexaview.core.net.WebCookieMaintainer
import com.mtga.legacy.nexaview.core.remote.RemoteControlManager
import com.mtga.legacy.nexaview.core.util.DeviceAbi
import com.mtga.legacy.nexaview.core.theme.LauncherIconManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class NexaViewApp : MultiDexApplication() {
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    lateinit var remoteControl: RemoteControlManager
        private set

    override fun onCreate() {
        super.onCreate()
        instance = this
        remoteControl = RemoteControlManager(this)
        AppLog.init(this)
        CrashTracker.install(this)
        AppLog.i(
            "Startup",
            "app=${BuildConfig.VERSION_NAME} api=${Build.VERSION.SDK_INT} device=${Build.MANUFACTURER} ${Build.MODEL} abi=${DeviceAbi.getFirstAbi()}",
        )
        AppLog.i("NexaViewApp", "onCreate")
        if (Build.VERSION.SDK_INT < 21) {
            installConscrypt()
        }
        BiliClient.init(this)
        if (BiliClient.prefs.developerDebugEnabled) {
            remoteControl.start()
        }
        LauncherIconManager.apply(this)
        appScope.launch {
            runCatching { WebCookieMaintainer.ensureDailyMaintenance() }
                .onFailure { AppLog.w("NexaViewApp", "daily maintenance failed", it) }
        }
        appScope.launch {
            runCatching { ReplyEmotePanelRepository.warmup(this@NexaViewApp) }
                .onFailure { AppLog.w("NexaViewApp", "reply emote warmup failed", it) }
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        LauncherIconManager.apply(this)
    }

    companion object {
        @JvmStatic
        lateinit var instance: NexaViewApp
            private set

        fun launchIo(block: suspend CoroutineScope.() -> Unit) {
            instance.appScope.launch(block = block)
        }

        private fun installConscrypt() {
            try {
                val providerClass = Class.forName("org.conscrypt.Conscrypt")
                val provider = providerClass.getMethod("newProvider").invoke(null) as java.security.Provider
                java.security.Security.insertProviderAt(provider, 1)
            } catch (e: Exception) {
                // Conscrypt not available in this build variant
            }
        }
    }
}
