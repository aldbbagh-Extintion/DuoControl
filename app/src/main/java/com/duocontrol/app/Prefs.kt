package com.duocontrol.app

import android.content.Context

/** Small persistent store for connection settings. */
class Prefs(context: Context) {
    private val sp = context.getSharedPreferences("duocontrol", Context.MODE_PRIVATE)

    var serverUrl: String
        get() = sp.getString("serverUrl", DEFAULT_SERVER) ?: DEFAULT_SERVER
        set(v) = sp.edit().putString("serverUrl", v.trim()).apply()

    var room: String
        get() = sp.getString("room", "") ?: ""
        set(v) = sp.edit().putString("room", v.trim()).apply()

    var turnUrl: String
        get() = sp.getString("turnUrl", DEFAULT_TURN_URL) ?: DEFAULT_TURN_URL
        set(v) = sp.edit().putString("turnUrl", v.trim()).apply()

    var turnUser: String
        get() = sp.getString("turnUser", DEFAULT_TURN_USER) ?: DEFAULT_TURN_USER
        set(v) = sp.edit().putString("turnUser", v.trim()).apply()

    var turnPass: String
        get() = sp.getString("turnPass", DEFAULT_TURN_PASS) ?: DEFAULT_TURN_PASS
        set(v) = sp.edit().putString("turnPass", v.trim()).apply()

    companion object {
        // Set this to your deployed signaling server (see server/ and README).
        const val DEFAULT_SERVER = "wss://duocontrol-signal.onrender.com"

        // Free public TURN relay (OpenRelay). Replace with your own for reliability.
        const val DEFAULT_TURN_URL = "turn:openrelay.metered.ca:80"
        const val DEFAULT_TURN_USER = "openrelayproject"
        const val DEFAULT_TURN_PASS = "openrelayproject"
    }
}
