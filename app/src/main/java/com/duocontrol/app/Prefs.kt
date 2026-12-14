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

    var token: String
        get() = sp.getString("token", "") ?: ""
        set(v) = sp.edit().putString("token", v.trim()).apply()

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
        // Your deployed signaling server. Matches server/render.yaml's service
        // name, so a one-click Render deploy usually lands on exactly this URL.
        const val DEFAULT_SERVER = "wss://duocontrol-signal.onrender.com"

        // Metered's live TURN host, all transports (works through strict NAT/
        // firewalls via TCP/TLS on 443). TURN is only used once you paste your
        // free Metered username/credential below; until then it's STUN-only.
        const val DEFAULT_TURN_URL =
            "turn:global.relay.metered.ca:80," +
                "turn:global.relay.metered.ca:443," +
                "turn:global.relay.metered.ca:443?transport=tcp," +
                "turns:global.relay.metered.ca:443?transport=tcp"
        const val DEFAULT_TURN_USER = ""
        const val DEFAULT_TURN_PASS = ""
    }
}
