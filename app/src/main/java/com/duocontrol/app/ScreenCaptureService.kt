package com.duocontrol.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.projection.MediaProjection
import android.os.Build
import android.os.IBinder
import android.util.DisplayMetrics
import android.util.Log
import android.view.WindowManager
import kotlinx.coroutines.flow.MutableStateFlow
import org.json.JSONObject
import org.webrtc.ScreenCapturerAndroid
import org.webrtc.SurfaceTextureHelper
import org.webrtc.VideoSource
import org.webrtc.VideoTrack

/**
 * Host role. Captures this device's screen and streams it to the controller,
 * and feeds incoming input events to the accessibility service.
 */
class ScreenCaptureService : Service() {

    private var capturer: ScreenCapturerAndroid? = null
    private var videoSource: VideoSource? = null
    private var videoTrack: VideoTrack? = null
    private var surfaceHelper: SurfaceTextureHelper? = null
    private var signaling: SignalingClient? = null
    private var session: RtcSession? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopEverything()
            return START_NOT_STICKY
        }

        startAsForeground()

        @Suppress("DEPRECATION")
        val resultData: Intent? = intent?.getParcelableExtra(EXTRA_RESULT_DATA)
        val room = intent?.getStringExtra(EXTRA_ROOM).orEmpty()
        if (resultData == null || room.isBlank()) {
            status.value = "Missing capture permission or room"
            stopSelf()
            return START_NOT_STICKY
        }

        running = true
        startStreaming(resultData, room)
        return START_STICKY
    }

    private fun startStreaming(resultData: Intent, room: String) {
        Rtc.ensure(this)
        val prefs = Prefs(this)

        val (w, h) = targetSize()
        val projectionCallback = object : MediaProjection.Callback() {
            override fun onStop() {
                status.value = "Capture stopped"
                stopEverything()
            }
        }

        val cap = ScreenCapturerAndroid(resultData, projectionCallback)
        val source = Rtc.factory.createVideoSource(true /* isScreencast */)
        val helper = SurfaceTextureHelper.create("CaptureThread", Rtc.eglBase.eglBaseContext)
        cap.initialize(helper, applicationContext, source.capturerObserver)
        cap.startCapture(w, h, 30)
        val track = Rtc.factory.createVideoTrack("screen", source)

        capturer = cap
        videoSource = source
        surfaceHelper = helper
        videoTrack = track

        val sig = SignalingClient(
            url = prefs.serverUrl,
            room = room,
            role = "host",
            token = prefs.token,
            listener = object : SignalingClient.Listener {
                override fun onOpen() { status.value = "Waiting for controller…" }
                override fun onPeerJoined() { status.value = "Controller connected" }
                override fun onPeerLeft() { status.value = "Controller left" }
                override fun onRoomFull() { status.value = "Room is full"; stopEverything() }
                override fun onClosed(reason: String) { status.value = "Disconnected: $reason" }
                override fun onSignal(type: String, msg: JSONObject) {
                    when (type) {
                        "offer", "answer" -> session?.onRemoteSdp(type, msg)
                        "candidate" -> session?.onRemoteCandidate(msg)
                    }
                }
            }
        )

        session = RtcSession(
            context = this,
            isController = false,
            prefs = prefs,
            signaling = sig,
            hostVideoTrack = track,
            onInput = { event ->
                if (ControlAccessibilityService.isRunning) {
                    ControlAccessibilityService.dispatch(event)
                } else {
                    status.value = "Enable Accessibility to allow control"
                }
            },
            onState = { s -> Log.d(TAG, s) }
        )
        signaling = sig
        sig.connect()
    }

    private fun targetSize(): Pair<Int, Int> {
        val wm = getSystemService(WINDOW_SERVICE) as WindowManager
        val m = DisplayMetrics()
        @Suppress("DEPRECATION")
        wm.defaultDisplay.getRealMetrics(m)
        val w = m.widthPixels
        val h = m.heightPixels
        val maxDim = 1280f
        val scale = minOf(1f, maxDim / maxOf(w, h))
        fun even(v: Int) = if (v % 2 == 0) v else v - 1
        return even((w * scale).toInt()) to even((h * scale).toInt())
    }

    private fun startAsForeground() {
        val mgr = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID, "Screen sharing", NotificationManager.IMPORTANCE_LOW
            )
            mgr.createNotificationChannel(channel)
        }
        val notification: Notification = Notification.Builder(this, CHANNEL_ID)
            .setContentTitle("DuoControl")
            .setContentText("Sharing this screen for remote control")
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setOngoing(true)
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIF_ID, notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
            )
        } else {
            startForeground(NOTIF_ID, notification)
        }
    }

    private fun stopEverything() {
        running = false
        status.value = "Stopped"
        try { session?.close() } catch (_: Exception) {}
        try { signaling?.close() } catch (_: Exception) {}
        try { capturer?.stopCapture() } catch (_: Exception) {}
        try { capturer?.dispose() } catch (_: Exception) {}
        try { videoSource?.dispose() } catch (_: Exception) {}
        try { surfaceHelper?.dispose() } catch (_: Exception) {}
        session = null; signaling = null; capturer = null
        videoSource = null; surfaceHelper = null; videoTrack = null
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        stopEverything()
        super.onDestroy()
    }

    companion object {
        private const val TAG = "HostService"
        private const val CHANNEL_ID = "duocontrol_capture"
        private const val NOTIF_ID = 42
        const val EXTRA_RESULT_DATA = "result_data"
        const val EXTRA_ROOM = "room"
        const val ACTION_STOP = "com.duocontrol.app.STOP"

        @Volatile var running = false
            private set
        val status = MutableStateFlow("Idle")

        fun start(context: Context, resultData: Intent, room: String) {
            val i = Intent(context, ScreenCaptureService::class.java)
                .putExtra(EXTRA_RESULT_DATA, resultData)
                .putExtra(EXTRA_ROOM, room)
            context.startForegroundService(i)
        }

        fun stop(context: Context) {
            val i = Intent(context, ScreenCaptureService::class.java)
                .setAction(ACTION_STOP)
            context.startService(i)
        }
    }
}
