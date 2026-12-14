package com.duocontrol.app

import android.content.Context
import android.util.Log
import org.json.JSONObject
import org.webrtc.DataChannel
import org.webrtc.IceCandidate
import org.webrtc.MediaConstraints
import org.webrtc.MediaStream
import org.webrtc.MediaStreamTrack
import org.webrtc.PeerConnection
import org.webrtc.RtpReceiver
import org.webrtc.RtpTransceiver
import org.webrtc.SdpObserver
import org.webrtc.SessionDescription
import org.webrtc.VideoTrack
import java.nio.ByteBuffer
import java.nio.charset.StandardCharsets
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Drives one peer connection. The controller is the offerer and owns the input
 * data channel; the host is the answerer and attaches its screen video track.
 */
class RtcSession(
    context: Context,
    private val isController: Boolean,
    private val prefs: Prefs,
    private val signaling: SignalingClient,
    private val hostVideoTrack: VideoTrack? = null,
    private val onRemoteVideo: (VideoTrack) -> Unit = {},
    private val onInput: (InputEvent) -> Unit = {},
    private val onState: (String) -> Unit = {}
) {
    private val pc: PeerConnection
    private var dataChannel: DataChannel? = null
    private val pendingCandidates = CopyOnWriteArrayList<IceCandidate>()
    @Volatile private var remoteSet = false
    @Volatile private var offerCreated = false

    init {
        Rtc.ensure(context)
        val config = PeerConnection.RTCConfiguration(buildIceServers()).apply {
            sdpSemantics = PeerConnection.SdpSemantics.UNIFIED_PLAN
            bundlePolicy = PeerConnection.BundlePolicy.MAXBUNDLE
            rtcpMuxPolicy = PeerConnection.RtcpMuxPolicy.REQUIRE
            continualGatheringPolicy =
                PeerConnection.ContinualGatheringPolicy.GATHER_CONTINUALLY
        }

        pc = Rtc.factory.createPeerConnection(config, makeObserver())
            ?: error("Failed to create PeerConnection")

        if (isController) {
            // Receive video from the host, and open the input channel.
            pc.addTransceiver(
                MediaStreamTrack.MediaType.MEDIA_TYPE_VIDEO,
                RtpTransceiver.RtpTransceiverInit(
                    RtpTransceiver.RtpTransceiverDirection.RECV_ONLY
                )
            )
            val init = DataChannel.Init().apply { ordered = true }
            dataChannel = pc.createDataChannel("input", init).also { bindDataChannel(it) }
        }
    }

    private fun buildIceServers(): List<PeerConnection.IceServer> {
        val servers = mutableListOf(
            PeerConnection.IceServer.builder("stun:stun.l.google.com:19302")
                .createIceServer(),
            PeerConnection.IceServer.builder("stun:stun1.l.google.com:19302")
                .createIceServer(),
            PeerConnection.IceServer.builder("stun:stun.relay.metered.ca:80")
                .createIceServer()
        )
        // TURN relays this peer's media when a direct path is blocked. Added only
        // when credentials are present. turnUrl may list several transports.
        val turnUrls = prefs.turnUrl
            .split(',', ' ', '\n')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
        if (turnUrls.isNotEmpty() && prefs.turnUser.isNotBlank() && prefs.turnPass.isNotBlank()) {
            servers.add(
                PeerConnection.IceServer.builder(turnUrls)
                    .setUsername(prefs.turnUser)
                    .setPassword(prefs.turnPass)
                    .createIceServer()
            )
        }
        return servers
    }

    // ---- signaling entry points -------------------------------------------

    /** Controller calls this once the other peer is present. */
    fun startIfController() {
        if (!isController || offerCreated) return
        offerCreated = true
        pc.createOffer(object : SimpleSdp() {
            override fun onCreateSuccess(sdp: SessionDescription) {
                pc.setLocalDescription(SimpleSdp(), sdp)
                sendSdp("offer", sdp)
            }
        }, MediaConstraints())
    }

    fun onRemoteSdp(type: String, msg: JSONObject) {
        val sdp = SessionDescription(
            if (type == "offer") SessionDescription.Type.OFFER
            else SessionDescription.Type.ANSWER,
            msg.getString("sdp")
        )
        pc.setRemoteDescription(object : SimpleSdp() {
            override fun onSetSuccess() {
                remoteSet = true
                drainCandidates()
                if (type == "offer" && !isController) answerOffer()
            }
        }, sdp)
    }

    private fun answerOffer() {
        // Attach the screen track; addTrack reuses the controller's recvonly
        // transceiver, flipping it to send-only from the host.
        hostVideoTrack?.let { pc.addTrack(it, listOf("screen")) }
        pc.createAnswer(object : SimpleSdp() {
            override fun onCreateSuccess(sdp: SessionDescription) {
                pc.setLocalDescription(SimpleSdp(), sdp)
                sendSdp("answer", sdp)
            }
        }, MediaConstraints())
    }

    fun onRemoteCandidate(msg: JSONObject) {
        val c = IceCandidate(
            msg.getString("sdpMid"),
            msg.getInt("sdpMLineIndex"),
            msg.getString("candidate")
        )
        if (remoteSet) pc.addIceCandidate(c) else pendingCandidates.add(c)
    }

    private fun drainCandidates() {
        pendingCandidates.forEach { pc.addIceCandidate(it) }
        pendingCandidates.clear()
    }

    // ---- outbound ----------------------------------------------------------

    fun sendInput(event: InputEvent) {
        val dc = dataChannel ?: return
        if (dc.state() != DataChannel.State.OPEN) return
        val bytes = event.toJson().toByteArray(StandardCharsets.UTF_8)
        dc.send(DataChannel.Buffer(ByteBuffer.wrap(bytes), false))
    }

    private fun sendSdp(type: String, sdp: SessionDescription) {
        signaling.send(JSONObject().put("type", type).put("sdp", sdp.description))
    }

    // ---- data channel ------------------------------------------------------

    private fun bindDataChannel(dc: DataChannel) {
        dc.registerObserver(object : DataChannel.Observer {
            override fun onBufferedAmountChange(previousAmount: Long) {}
            override fun onStateChange() {
                onState("channel:${dc.state()}")
            }
            override fun onMessage(buffer: DataChannel.Buffer) {
                val data = ByteArray(buffer.data.remaining())
                buffer.data.get(data)
                val text = String(data, StandardCharsets.UTF_8)
                InputEvent.fromJson(text)?.let(onInput)
            }
        })
    }

    // ---- peer connection events -------------------------------------------

    private fun makeObserver() = object : PeerConnection.Observer {
        override fun onIceCandidate(candidate: IceCandidate) {
            signaling.send(
                JSONObject()
                    .put("type", "candidate")
                    .put("sdpMid", candidate.sdpMid)
                    .put("sdpMLineIndex", candidate.sdpMLineIndex)
                    .put("candidate", candidate.sdp)
            )
        }

        override fun onDataChannel(dc: DataChannel) {
            // Host receives the controller's input channel here.
            dataChannel = dc
            bindDataChannel(dc)
        }

        override fun onTrack(transceiver: RtpTransceiver) {
            val track = transceiver.receiver?.track()
            if (track is VideoTrack) onRemoteVideo(track)
        }

        override fun onAddTrack(receiver: RtpReceiver, streams: Array<out MediaStream>) {
            val track = receiver.track()
            if (track is VideoTrack) onRemoteVideo(track)
        }

        override fun onConnectionChange(newState: PeerConnection.PeerConnectionState) {
            onState("pc:$newState")
        }

        override fun onIceConnectionChange(newState: PeerConnection.IceConnectionState) {
            onState("ice:$newState")
        }

        override fun onSignalingChange(newState: PeerConnection.SignalingState) {}
        override fun onIceConnectionReceivingChange(receiving: Boolean) {}
        override fun onIceGatheringChange(newState: PeerConnection.IceGatheringState) {}
        override fun onIceCandidatesRemoved(candidates: Array<out IceCandidate>) {}
        override fun onAddStream(stream: MediaStream) {}
        override fun onRemoveStream(stream: MediaStream) {}
        override fun onRenegotiationNeeded() {}
    }

    fun close() {
        try {
            dataChannel?.close()
            pc.close()
            pc.dispose()
        } catch (e: Exception) {
            Log.e("RtcSession", "close", e)
        }
    }

    /** Convenience base so each call site overrides only what it needs. */
    open class SimpleSdp : SdpObserver {
        override fun onCreateSuccess(sdp: SessionDescription) {}
        override fun onSetSuccess() {}
        override fun onCreateFailure(error: String?) {
            Log.e("RtcSession", "create sdp failed: $error")
        }
        override fun onSetFailure(error: String?) {
            Log.e("RtcSession", "set sdp failed: $error")
        }
    }
}
