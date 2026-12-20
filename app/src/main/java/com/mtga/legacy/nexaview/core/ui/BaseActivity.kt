package com.mtga.legacy.nexaview.core.ui

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.BadParcelableException
import android.os.Bundle
import android.os.Build
import android.os.SystemClock
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import android.widget.Checkable
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import androidx.appcompat.app.AppCompatActivity
import com.mtga.legacy.nexaview.core.log.AppLog
import com.mtga.legacy.nexaview.BuildConfig
import com.mtga.legacy.nexaview.core.net.BiliClient
import com.mtga.legacy.nexaview.core.remote.RemoteDebugHost
import com.mtga.legacy.nexaview.core.util.DeviceAbi
import com.mtga.legacy.nexaview.core.remote.RemoteCommandHost
import com.mtga.legacy.nexaview.core.remote.RemoteKeyDispatchContext
import com.mtga.legacy.nexaview.core.remote.RemoteControlManager
import com.mtga.legacy.nexaview.core.theme.ThemePresets
import com.mtga.legacy.nexaview.ui.MainActivity

open class BaseActivity : AppCompatActivity(), RemoteCommandHost, RemoteDebugHost {
    private var createdUiScaleFactor: Float? = null
    private var pendingUiScaleRecreate: Boolean = false
    private var createdAppearanceMode: String? = null
    protected var restoredState: Bundle? = null
        private set

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(UiDensity.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        if (shouldApplyThemePreset()) {
            ThemePresets.applyTo(this)
        }
        restoredState = sanitizeSavedInstanceState(savedInstanceState)
        super.onCreate(restoredState)
        createdUiScaleFactor = UiScale.factor(this)
        createdAppearanceMode = ThemePresets.resolveAppearanceMode(this)
    }

    override fun onResume() {
        super.onResume()
        if (shouldApplyThemePreset() && BiliClient.prefs.appearanceMode == com.mtga.legacy.nexaview.core.prefs.AppPrefs.APPEARANCE_MODE_AUTO) {
            val current = ThemePresets.resolveAppearanceMode(this)
            if (createdAppearanceMode != null && current != createdAppearanceMode && !isFinishing) {
                recreate()
                return
            }
        }
        maybeRecreateOnUiScaleChanged()
    }

    fun reapplyWindowDisplayPolicy() {
        WindowDisplayPolicy.reapply(this)
    }

    protected open fun shouldRecreateOnUiScaleChange(): Boolean = true

    protected open fun shouldApplyThemePreset(): Boolean = true

    override fun handleRemoteKey(keyCode: Int): Boolean {
        val now = SystemClock.uptimeMillis()
        val down = KeyEvent(now, now, KeyEvent.ACTION_DOWN, keyCode, 0)
        val up = KeyEvent(now, SystemClock.uptimeMillis(), KeyEvent.ACTION_UP, keyCode, 0)
        RemoteKeyDispatchContext.withRemote {
            dispatchKeyEvent(down)
            dispatchKeyEvent(up)
        }
        return true
    }

    override fun handleRemoteText(text: String): Boolean {
        val focused = currentFocus
        val editText = focused as? EditText ?: return false
        editText.setText(text)
        editText.setSelection(editText.text?.length ?: 0)
        return true
    }

    override fun handleRemoteSubmit(): Boolean {
        val editText = currentFocus as? EditText ?: return false
        val action = editText.imeOptions and EditorInfo.IME_MASK_ACTION
        val resolvedAction = if (action == EditorInfo.IME_ACTION_NONE) EditorInfo.IME_ACTION_DONE else action
        editText.onEditorAction(resolvedAction)
        return true
    }

    override fun handleRemoteHome(): Boolean {
        if (isFinishing || isDestroyed) return false
        startActivity(
            Intent(this, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                .putExtra(RemoteControlManager.EXTRA_HOME_REQUEST, true),
        )
        return true
    }

    override fun remoteDebugOverview(): org.json.JSONObject {
        return org.json.JSONObject()
            .put("app", "NexaView")
            .put("version_name", BuildConfig.VERSION_NAME)
            .put("version_code", BuildConfig.VERSION_CODE)
            .put("build_type", BuildConfig.BUILD_TYPE)
            .put("flavor", BuildConfig.FLAVOR)
            .put("sdk", android.os.Build.VERSION.SDK_INT)
            .put("device", "${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}")
            .put("abi", DeviceAbi.getSupportedAbis().joinToString(","))
            .put("activity", javaClass.name)
            .put("resumed", !isFinishing && !isDestroyed)
    }

    override fun remoteDebugFocus(): org.json.JSONObject {
        val focused = currentFocus
        val path = org.json.JSONArray()
        var current: android.view.View? = focused
        while (current != null) {
            path.put(
                org.json.JSONObject()
                    .put("class", current.javaClass.name)
                    .put("id", resourceName(current.id))
                    .put("visible", current.visibility == android.view.View.VISIBLE)
                    .put("enabled", current.isEnabled),
            )
            current = current.parent as? android.view.View
        }
        return org.json.JSONObject()
            .put("has_focus", focused != null)
            .put("path", path)
    }

    override fun remoteDebugPlayer(): org.json.JSONObject {
        return org.json.JSONObject()
            .put("active", false)
            .put("activity", javaClass.name)
    }

    override fun remoteDebugPage(): org.json.JSONObject {
        val root = window?.decorView ?: return org.json.JSONObject().put("active", false)
        val focused = currentFocus
        return org.json.JSONObject()
            .put("active", true)
            .put("activity", javaClass.name)
            .put("focused_id", focused?.let(::debugResourceName) ?: org.json.JSONObject.NULL)
            .put("node_id_format", "slash-separated child indexes, root is 0")
            .put("tree", debugViewNode(root, nodeId = "0", depth = 0, budget = intArrayOf(2000)))
    }

    override fun remoteDebugNode(nodeId: String): org.json.JSONObject {
        val view = findDebugView(nodeId)
            ?: return org.json.JSONObject().put("ok", false).put("error", "node not found").put("node_id", nodeId)
        return org.json.JSONObject()
            .put("ok", true)
            .put("activity", javaClass.name)
            .put("node", debugViewNode(view, nodeId, depth = 0, budget = intArrayOf(200)))
    }

    override fun remoteDebugNodeAction(nodeId: String, action: String, value: String?): org.json.JSONObject {
        val view = findDebugView(nodeId)
            ?: return org.json.JSONObject().put("ok", false).put("error", "node not found").put("node_id", nodeId)
        val normalized = action.trim().lowercase(java.util.Locale.US)
        val result = org.json.JSONObject().put("node_id", nodeId).put("action", normalized)
        val ok = runCatching {
            when (normalized) {
                "focus" -> view.isShown && view.isFocusable && view.requestFocus()
                "click" -> view.isShown && view.isEnabled && view.performClick()
                "long_click" -> view.isShown && view.isEnabled && view.performLongClick()
                "toggle" -> view.isShown && view.isEnabled && view is Checkable && view.performClick()
                "set_text" -> {
                    val editText = view as? EditText ?: return@runCatching false
                    if (!view.isShown || !view.isEnabled || value == null) return@runCatching false
                    editText.setText(value)
                    editText.setSelection(editText.text?.length ?: 0)
                    true
                }
                "clear_text" -> {
                    val editText = view as? EditText ?: return@runCatching false
                    if (!view.isShown || !view.isEnabled) return@runCatching false
                    editText.setText("")
                    true
                }
                "scroll_forward", "scroll_backward" -> {
                    if (!view.isShown) return@runCatching false
                    val direction = if (normalized == "scroll_forward") 1 else -1
                    if (!view.canScrollVertically(direction)) return@runCatching false
                    val distance = (view.height * 0.75f).toInt().coerceAtLeast(1)
                    view.scrollBy(0, direction * distance)
                    true
                }
                else -> false
            }
        }.getOrDefault(false)
        result.put("ok", ok)
        if (!ok) result.put("error", "action rejected by node state or unsupported action")
        com.mtga.legacy.nexaview.core.remote.RemoteDebugEvents.record(
            "debug.node_action",
            org.json.JSONObject().put("node_id", nodeId).put("action", normalized).put("ok", ok),
        )
        return result
    }

    private fun debugViewNode(view: View, nodeId: String, depth: Int, budget: IntArray): org.json.JSONObject {
        val location = IntArray(2)
        runCatching { view.getLocationOnScreen(location) }
        val result = org.json.JSONObject()
            .put("node_id", nodeId)
            .put("class", view.javaClass.name)
            .put("class_name", view.javaClass.simpleName)
            .put("id", debugResourceName(view) ?: org.json.JSONObject.NULL)
            .put("resource_id", if (view.id == View.NO_ID) org.json.JSONObject.NULL else view.id)
            .put("visibility", when (view.visibility) {
                View.VISIBLE -> "visible"
                View.INVISIBLE -> "invisible"
                else -> "gone"
            })
            .put("shown", view.isShown)
            .put("enabled", view.isEnabled)
            .put("focused", view.isFocused)
            .put("focusable", view.isFocusable)
            .put("clickable", view.isClickable)
            .put("long_clickable", view.isLongClickable)
            .put("selected", view.isSelected)
            .put("x", view.left)
            .put("y", view.top)
            .put("width", view.width)
            .put("height", view.height)
            .put("screen_x", location[0])
            .put("screen_y", location[1])
            .put("scrollable_vertical", view.canScrollVertically(1) || view.canScrollVertically(-1))
            .put("scrollable_horizontal", view.canScrollHorizontally(1) || view.canScrollHorizontally(-1))
        if (view is TextView) {
            result.put("text", view.text?.toString()?.take(300) ?: "")
            result.put("hint", view.hint?.toString()?.take(160) ?: "")
            result.put("input_type", view.inputType)
        }
        if (view is Checkable) result.put("checked", view.isChecked)
        view.contentDescription?.toString()?.takeIf { it.isNotBlank() }?.let {
            result.put("description", it.take(300))
            result.put("content_description", it.take(300))
        }
        if (depth >= 12 || budget[0] <= 0) return result.put("truncated", true)
        if (view is ViewGroup) {
            val children = org.json.JSONArray()
            for (index in 0 until view.childCount) {
                if (budget[0]-- <= 0) break
                children.put(debugViewNode(view.getChildAt(index), "$nodeId/$index", depth + 1, budget))
            }
            result.put("child_count", view.childCount)
            result.put("children", children)
        }
        return result
    }

    private fun findDebugView(nodeId: String): View? {
        val segments = nodeId.trim().split('/')
        if (segments.isEmpty() || segments.first() != "0") return null
        var current: View = window?.decorView ?: return null
        for (segment in segments.drop(1)) {
            val index = segment.toIntOrNull() ?: return null
            val group = current as? ViewGroup ?: return null
            if (index !in 0 until group.childCount) return null
            current = group.getChildAt(index)
        }
        return current
    }

    private fun debugResourceName(view: View): String? {
        val id = view.id
        if (id == View.NO_ID) return null
        return runCatching { resources.getResourceEntryName(id) }.getOrNull()
    }

    override fun remoteDebugAction(action: String): Boolean {
        return when (action.trim().lowercase(java.util.Locale.US)) {
            "home" -> handleRemoteHome()
            "back" -> handleRemoteKey(KeyEvent.KEYCODE_BACK)
            "refresh" -> handleRemoteKey(KeyEvent.KEYCODE_REFRESH)
            "up" -> handleRemoteKey(KeyEvent.KEYCODE_DPAD_UP)
            "down" -> handleRemoteKey(KeyEvent.KEYCODE_DPAD_DOWN)
            "left" -> handleRemoteKey(KeyEvent.KEYCODE_DPAD_LEFT)
            "right" -> handleRemoteKey(KeyEvent.KEYCODE_DPAD_RIGHT)
            "ok", "enter" -> handleRemoteKey(KeyEvent.KEYCODE_DPAD_CENTER)
            "diagnostic_ping" -> true
            else -> false
        }
    }

    private fun resourceName(id: Int): String? {
        if (id == android.view.View.NO_ID) return null
        return runCatching { resources.getResourceEntryName(id) }.getOrNull()
    }

    private fun sanitizeSavedInstanceState(savedInstanceState: Bundle?): Bundle? {
        val state = savedInstanceState ?: return null
        state.classLoader = javaClass.classLoader
        return try {
            // Force unparcel up front so a bad saved state degrades to cold start instead of
            // crashing inside Activity/Fragment restoration.
            state.keySet()
            state
        } catch (t: Throwable) {
            if (!isBadSavedStateThrowable(t)) throw t
            AppLog.w("SavedState", "drop corrupted savedInstanceState for ${javaClass.simpleName}", t)
            null
        }
    }

    private fun isBadSavedStateThrowable(t: Throwable): Boolean {
        var current: Throwable? = t
        while (current != null) {
            when (current) {
                is BadParcelableException,
                is ClassNotFoundException,
                -> return true
            }
            if (current.message?.contains("ClassNotFoundException when unmarshalling") == true) {
                return true
            }
            current = current.cause
        }
        return false
    }

    private fun maybeRecreateOnUiScaleChanged() {
        if (!shouldRecreateOnUiScaleChange()) return
        if (isFinishing || isDestroyed) return

        val created = createdUiScaleFactor ?: UiScale.factor(this).also { createdUiScaleFactor = it }
        val now = UiScale.factor(this)
        if (created == now) return

        if (pendingUiScaleRecreate) return
        pendingUiScaleRecreate = true
        createdUiScaleFactor = now

        // Post to avoid triggering recreate while subclasses are still running their own onResume logic.
        window?.decorView?.post {
            pendingUiScaleRecreate = false
            if (!shouldRecreateOnUiScaleChange()) return@post
            if (isFinishing || isDestroyed) return@post
            recreate()
        }
    }

    protected fun applyCloseTransitionNoAnim() {
        if (Build.VERSION.SDK_INT >= 34) {
            overrideActivityTransition(Activity.OVERRIDE_TRANSITION_CLOSE, 0, 0)
        } else {
            @Suppress("DEPRECATION")
            overridePendingTransition(0, 0)
        }
    }
}
