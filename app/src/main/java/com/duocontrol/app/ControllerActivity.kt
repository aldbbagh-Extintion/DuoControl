package com.duocontrol.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import org.json.JSONObject
import org.webrtc.RendererCommon
import org.webrtc.SurfaceViewRenderer
import org.webrtc.VideoTrack

class ControllerActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val room = intent.getStringExtra(EXTRA_ROOM).orEmpty()
        setContent { MaterialTheme { ControllerScreen(room) } }
    }

    companion object {
        const val EXTRA_ROOM = "room"
    }
}

@Composable
private fun ControllerScreen(room: String) {
    val context = LocalContext.current
    val prefs = remember { Prefs(context) }
    Rtc.ensure(context)

    val renderer = remember {
        SurfaceViewRenderer(context).apply {
            setScalingType(RendererCommon.ScalingType.SCALE_ASPECT_FIT)
        }
    }

    var status by remember { mutableStateOf("Connecting…") }
    var remoteTrack by remember { mutableStateOf<VideoTrack?>(null) }
    val viewSize = remember { mutableStateOf(IntSize.Zero) }
    val frameSize = remember { mutableStateOf(IntSize.Zero) } // displayed (rotation applied)

    val sessionHolder = remember { arrayOfNulls<RtcSession>(1) }
    val signalingHolder = remember { arrayOfNulls<SignalingClient>(1) }

    DisposableEffect(Unit) {
        renderer.init(
            Rtc.eglBase.eglBaseContext,
            object : RendererCommon.RendererEvents {
                override fun onFirstFrameRendered() {}
                override fun onFrameResolutionChanged(w: Int, h: Int, rotation: Int) {
                    frameSize.value =
                        if (rotation == 90 || rotation == 270) IntSize(h, w) else IntSize(w, h)
                }
            }
        )

        val sig = SignalingClient(
            url = prefs.serverUrl,
            room = room,
            role = "controller",
            token = prefs.token,
            listener = object : SignalingClient.Listener {
                override fun onOpen() { status = "Joined room, waiting for device…" }
                override fun onPeerJoined() {
                    status = "Device connected, negotiating…"
                    sessionHolder[0]?.startIfController()
                }
                override fun onPeerLeft() { status = "Device left" }
                override fun onRoomFull() { status = "Room is full" }
                override fun onClosed(reason: String) { status = "Disconnected: $reason" }
                override fun onSignal(type: String, msg: JSONObject) {
                    when (type) {
                        "offer", "answer" -> sessionHolder[0]?.onRemoteSdp(type, msg)
                        "candidate" -> sessionHolder[0]?.onRemoteCandidate(msg)
                    }
                }
            }
        )

        val session = RtcSession(
            context = context,
            isController = true,
            prefs = prefs,
            signaling = sig,
            onRemoteVideo = { track -> remoteTrack = track },
            onState = { s -> status = s }
        )
        sessionHolder[0] = session
        signalingHolder[0] = sig
        sig.connect()

        onDispose {
            try { remoteTrack?.removeSink(renderer) } catch (_: Exception) {}
            sessionHolder[0]?.close()
            signalingHolder[0]?.close()
            renderer.release()
        }
    }

    LaunchedEffect(remoteTrack) {
        remoteTrack?.let { track ->
            try { track.addSink(renderer) } catch (_: Exception) {}
            status = "Connected"
        }
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        AndroidView(
            factory = { renderer },
            modifier = Modifier
                .fillMaxSize()
                .onSizeChanged { viewSize.value = it }
                .pointerInput(Unit) {
                    val touchSlop = viewConfiguration.touchSlop
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        val startPos = down.position
                        val startTime = System.currentTimeMillis()
                        var lastPos = startPos
                        var moved = false
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id }
                                ?: break
                            lastPos = change.position
                            if ((lastPos - startPos).getDistance() > touchSlop) moved = true
                            val stillDown = change.pressed
                            change.consume()
                            if (!stillDown) break
                        }
                        val duration = (System.currentTimeMillis() - startTime)
                            .coerceIn(20, 2000)

                        val n1 = mapToNorm(startPos.x, startPos.y, viewSize.value, frameSize.value)
                        val n2 = mapToNorm(lastPos.x, lastPos.y, viewSize.value, frameSize.value)
                        val session = sessionHolder[0] ?: return@awaitEachGesture
                        when {
                            n1 == null -> {}
                            moved && n2 != null ->
                                session.sendInput(
                                    InputEvent.Swipe(n1.first, n1.second, n2.first, n2.second, duration)
                                )
                            duration > 400 ->
                                session.sendInput(InputEvent.LongPress(n1.first, n1.second, duration))
                            else ->
                                session.sendInput(InputEvent.Tap(n1.first, n1.second))
                        }
                    }
                }
        )

        if (remoteTrack == null) {
            Text(
                status,
                color = Color.White,
                modifier = Modifier.align(Alignment.Center)
            )
        }

        // Navigation bar: Back / Home / Recents on the remote device.
        Row(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .background(Color(0x990B1221))
                .padding(4.dp),
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            IconButton(onClick = {
                sessionHolder[0]?.sendInput(InputEvent.Key("back"))
            }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = Color.White) }
            IconButton(onClick = {
                sessionHolder[0]?.sendInput(InputEvent.Key("home"))
            }) { Icon(Icons.Filled.Home, "Home", tint = Color.White) }
            IconButton(onClick = {
                sessionHolder[0]?.sendInput(InputEvent.Key("recents"))
            }) { Icon(Icons.Filled.Menu, "Recents", tint = Color.White) }
        }
    }
}

/**
 * Maps a touch point in the view to normalized 0..1 coordinates inside the
 * letterboxed video content. Returns null if the touch is on the black bars.
 */
private fun mapToNorm(
    px: Float, py: Float, view: IntSize, frame: IntSize
): Pair<Float, Float>? {
    if (view.width == 0 || view.height == 0 || frame.width == 0 || frame.height == 0) {
        return null
    }
    val viewAspect = view.width.toFloat() / view.height
    val frameAspect = frame.width.toFloat() / frame.height

    val contentW: Float
    val contentH: Float
    if (viewAspect > frameAspect) {
        // bars on left/right
        contentH = view.height.toFloat()
        contentW = contentH * frameAspect
    } else {
        contentW = view.width.toFloat()
        contentH = contentW / frameAspect
    }
    val offsetX = (view.width - contentW) / 2f
    val offsetY = (view.height - contentH) / 2f

    val nx = (px - offsetX) / contentW
    val ny = (py - offsetY) / contentH
    if (nx < 0f || nx > 1f || ny < 0f || ny > 1f) return null
    return nx to ny
}
