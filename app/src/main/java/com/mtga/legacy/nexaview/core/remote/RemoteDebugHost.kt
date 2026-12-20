package com.mtga.legacy.nexaview.core.remote

import org.json.JSONObject

/** Supplies diagnostics and a fixed, node-addressed action set to the LAN developer tools. */
interface RemoteDebugHost {
    fun remoteDebugOverview(): JSONObject

    fun remoteDebugFocus(): JSONObject

    fun remoteDebugPlayer(): JSONObject = JSONObject().put("active", false)

    /** Returns a semantic view tree for node-style automation and inspection. */
    fun remoteDebugPage(): JSONObject = JSONObject().put("active", false)

    /** Returns one node from the current semantic view tree. */
    fun remoteDebugNode(nodeId: String): JSONObject =
        JSONObject().put("ok", false).put("error", "node lookup is unsupported")

    /** Performs one fixed action against a node; arbitrary code is never accepted. */
    fun remoteDebugNodeAction(nodeId: String, action: String, value: String?): JSONObject =
        JSONObject().put("ok", false).put("error", "node actions are unsupported")

    fun remoteDebugAction(action: String): Boolean
}
