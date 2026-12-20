package com.mtga.legacy.nexaview.core.remote

import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.atomic.AtomicLong

/** Small bounded event stream used by the web panel and CLI polling loop. */
object RemoteDebugEvents {
    private const val MAX_EVENTS = 300
    private val nextId = AtomicLong(0L)
    private val lock = Any()
    private val events = java.util.ArrayDeque<JSONObject>()

    fun record(type: String, detail: JSONObject = JSONObject()): Long {
        val id = nextId.incrementAndGet()
        val event = JSONObject(detail.toString())
            .put("id", id)
            .put("at_ms", System.currentTimeMillis())
            .put("type", type)
        synchronized(lock) {
            events.addLast(event)
            while (events.size > MAX_EVENTS) events.removeFirst()
        }
        return id
    }

    fun since(after: Long, limit: Int = 100): JSONArray {
        val safeLimit = limit.coerceIn(1, MAX_EVENTS)
        val result = JSONArray()
        synchronized(lock) {
            events.asSequence()
                .filter { it.optLong("id", 0L) > after }
                .take(safeLimit)
                .forEach { result.put(JSONObject(it.toString())) }
        }
        return result
    }
}
