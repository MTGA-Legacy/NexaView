package blbl.cat3399.core.remote

import org.json.JSONObject

/** Supplies read-only diagnostics and a small fixed action set to the LAN developer tools. */
interface RemoteDebugHost {
    fun remoteDebugOverview(): JSONObject

    fun remoteDebugFocus(): JSONObject

    fun remoteDebugPlayer(): JSONObject = JSONObject().put("active", false)

    /** Returns a semantic view tree for node-style automation and inspection. */
    fun remoteDebugPage(): JSONObject = JSONObject().put("active", false)

    fun remoteDebugAction(action: String): Boolean
}
