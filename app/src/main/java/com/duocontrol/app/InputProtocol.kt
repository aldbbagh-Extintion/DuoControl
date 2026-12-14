package com.duocontrol.app

import org.json.JSONObject

/**
 * Input events sent controller -> host over the WebRTC data channel.
 * Coordinates are normalized 0..1 relative to the remote screen.
 */
sealed class InputEvent {
    data class Tap(val x: Float, val y: Float) : InputEvent()
    data class LongPress(val x: Float, val y: Float, val durationMs: Long) : InputEvent()
    data class Swipe(
        val x1: Float, val y1: Float,
        val x2: Float, val y2: Float,
        val durationMs: Long
    ) : InputEvent()
    data class Key(val key: String) : InputEvent() // home | back | recents | notifications

    fun toJson(): String = when (this) {
        is Tap -> JSONObject().put("t", "tap").put("x", x).put("y", y)
        is LongPress -> JSONObject().put("t", "long").put("x", x).put("y", y).put("d", durationMs)
        is Swipe -> JSONObject().put("t", "swipe")
            .put("x1", x1).put("y1", y1).put("x2", x2).put("y2", y2).put("d", durationMs)
        is Key -> JSONObject().put("t", "key").put("k", key)
    }.toString()

    companion object {
        fun fromJson(s: String): InputEvent? = try {
            val j = JSONObject(s)
            when (j.getString("t")) {
                "tap" -> Tap(j.getDouble("x").toFloat(), j.getDouble("y").toFloat())
                "long" -> LongPress(
                    j.getDouble("x").toFloat(), j.getDouble("y").toFloat(),
                    j.optLong("d", 600L)
                )
                "swipe" -> Swipe(
                    j.getDouble("x1").toFloat(), j.getDouble("y1").toFloat(),
                    j.getDouble("x2").toFloat(), j.getDouble("y2").toFloat(),
                    j.optLong("d", 250L)
                )
                "key" -> Key(j.getString("k"))
                else -> null
            }
        } catch (e: Exception) {
            null
        }
    }
}
