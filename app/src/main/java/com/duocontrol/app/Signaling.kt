package com.duocontrol.app

import android.util.Log
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * Thin WebSocket signaling client. Joins a room and relays offer/answer/ICE
 * through the server to the single other peer in that room.
 */
class SignalingClient(
    private val url: String,
    private val room: String,
    private val role: String, // "controller" | "host"
    private val token: String,
    private val listener: Listener
) {
    interface Listener {
        fun onOpen()
        fun onPeerJoined()
        fun onPeerLeft()
        fun onRoomFull()
        fun onSignal(type: String, msg: JSONObject)
        fun onClosed(reason: String)
    }

    private val client = OkHttpClient.Builder()
        .pingInterval(20, TimeUnit.SECONDS)
        .connectTimeout(15, TimeUnit.SECONDS)
        .build()

    private var ws: WebSocket? = null

    fun connect() {
        val req = Request.Builder().url(url).build()
        ws = client.newWebSocket(req, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                val join = JSONObject()
                    .put("type", "join")
                    .put("room", room)
                    .put("role", role)
                    .put("token", token)
                webSocket.send(join.toString())
                listener.onOpen()
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                try {
                    val json = JSONObject(text)
                    when (json.optString("type")) {
                        "peer-joined" -> listener.onPeerJoined()
                        "peer-left" -> listener.onPeerLeft()
                        "full" -> listener.onRoomFull()
                        "unauthorized" -> listener.onClosed("Wrong server token")
                        "offer", "answer", "candidate" ->
                            listener.onSignal(json.getString("type"), json)
                        else -> Log.d(TAG, "ignored message: $text")
                    }
                } catch (e: Exception) {
                    Log.e(TAG, "bad message", e)
                }
            }

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                webSocket.close(1000, null)
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                listener.onClosed(reason)
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                Log.e(TAG, "ws failure", t)
                listener.onClosed(t.message ?: "connection failed")
            }
        })
    }

    fun send(json: JSONObject) {
        ws?.send(json.toString())
    }

    fun close() {
        ws?.close(1000, "bye")
        ws = null
    }

    companion object {
        private const val TAG = "Signaling"
    }
}
