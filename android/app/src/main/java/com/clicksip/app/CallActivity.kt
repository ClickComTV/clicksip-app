package com.clicksip.app

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.WindowManager
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.clicksip.app.databinding.ActivityCallBinding
import org.linphone.core.Call

/** Incoming / active call: intercom video, answer, decline, open door. */
class CallActivity : AppCompatActivity() {
    companion object {
        const val ACTION_ANSWER = "com.clicksip.app.ANSWER"
    }

    private lateinit var b: ActivityCallBinding
    private val handler = Handler(Looper.getMainLooper())
    private var connectedAt = 0L
    private var player: androidx.media3.exoplayer.ExoPlayer? = null
    private var previewAsked = false
    private var previewFailed = false
    private var previewShown = false
    private var previewInfo: PushRegistration.Preview? = null
    private var previewTries = 0
    private var handingOver = false
    // After Answer, keep the preview on screen until the call's own video
    // shows its first picture, so there is no black gap.
    private val handOver = object : org.linphone.core.CallListenerStub() {
        override fun onNextVideoFrameDecoded(call: Call) { runOnUiThread { stopPreview() } }
    }

    // Picture that came with the call itself while ringing (early media).
    private var earlyVideo = false
    private var earlyWatch = false
    private val earlyFrame = object : org.linphone.core.CallListenerStub() {
        override fun onNextVideoFrameDecoded(call: Call) {
            runOnUiThread { earlyVideo = true; stopPreview(); render() }
        }
    }

    private val callListener: (Call, Call.State) -> Unit = { _, _ -> runOnUiThread { render() } }

    private val ticker = object : Runnable {
        override fun run() {
            if (connectedAt > 0) {
                val s = (System.currentTimeMillis() - connectedAt) / 1000
                b.timer.text = String.format("%02d:%02d", s / 60, s % 60)
            }
            handler.postDelayed(this, 1000)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 27) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        b = ActivityCallBinding.inflate(layoutInflater)
        setContentView(b.root)
        LinphoneManager.start(this)
        LinphoneManager.core.nativeVideoWindowId = b.remoteVideo

        b.answer.setOnClickListener { LinphoneManager.currentCall()?.let { LinphoneManager.answer(it) } }
        b.decline.setOnClickListener { LinphoneManager.currentCall()?.let { LinphoneManager.decline(it) } ?: finish() }
        b.hangup.setOnClickListener { LinphoneManager.currentCall()?.terminate() ?: finish() }
        b.openDoor.setOnClickListener {
            val call = LinphoneManager.currentCall() ?: return@setOnClickListener
            LinphoneManager.openDoor(call)
            Toast.makeText(this, R.string.door_opening, Toast.LENGTH_SHORT).show()
        }
        b.speaker.setOnClickListener { toggleSpeaker() }
        b.keypad.setOnClickListener { showKeypad() }

        handleIntent(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        if (intent?.action == ACTION_ANSWER) {
            LinphoneManager.currentCall()?.let { if (LinphoneManager.isRinging(it)) LinphoneManager.answer(it) }
        }
    }

    override fun onStart() {
        super.onStart()
        LinphoneManager.addCallListener(callListener)
        handler.post(ticker)
        render()
    }

    override fun onStop() {
        super.onStop()
        LinphoneManager.removeCallListener(callListener)
        handler.removeCallbacks(ticker)
    }

    override fun onDestroy() {
        stopPreview()
        if (earlyWatch) LinphoneManager.currentCall()?.removeListener(earlyFrame)
        super.onDestroy()
        if (LinphoneManager.isStarted) LinphoneManager.core.nativeVideoWindowId = null
    }

    /** Phone-style keypad; every key is sent to the intercom as DTMF. */
    private fun showKeypad() {
        val keys = listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "*", "0", "#")
        val shown = android.widget.TextView(this).apply {
            textSize = 28f
            gravity = android.view.Gravity.CENTER
            setPadding(0, 24, 0, 24)
        }
        val grid = android.widget.GridLayout(this).apply { columnCount = 3; setPadding(24, 0, 24, 24) }
        keys.forEach { k ->
            grid.addView(com.google.android.material.button.MaterialButton(this).apply {
                text = k
                textSize = 24f
                layoutParams = android.widget.GridLayout.LayoutParams(
                    android.widget.GridLayout.spec(android.widget.GridLayout.UNDEFINED, 1f),
                    android.widget.GridLayout.spec(android.widget.GridLayout.UNDEFINED, 1f),
                ).apply { width = 0; setMargins(8, 8, 8, 8) }
                setOnClickListener {
                    LinphoneManager.currentCall()?.sendDtmf(k[0])
                    shown.append(k)
                }
            })
        }
        val box = android.widget.LinearLayout(this).apply {
            orientation = android.widget.LinearLayout.VERTICAL
            addView(shown)
            addView(grid)
        }
        androidx.appcompat.app.AlertDialog.Builder(this).setView(box)
            .setPositiveButton(android.R.string.ok, null).show()
    }

    private fun toggleSpeaker() {
        val call = LinphoneManager.currentCall() ?: return
        val core = LinphoneManager.core
        val speaker = core.audioDevices.firstOrNull { it.type == org.linphone.core.AudioDevice.Type.Speaker }
        val earpiece = core.audioDevices.firstOrNull { it.type == org.linphone.core.AudioDevice.Type.Earpiece }
        val onSpeaker = call.outputAudioDevice?.type == org.linphone.core.AudioDevice.Type.Speaker
        call.outputAudioDevice = if (onSpeaker) earpiece ?: speaker else speaker
        b.speaker.isSelected = !onSpeaker
    }

    /** Shows the intercom camera (through the PBX) while the phone rings. */
    @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
    private fun startPreview(p: PushRegistration.Preview) {
        if (player != null || isFinishing || previewFailed || previewShown || earlyVideo) return
        previewInfo = p
        previewTries++
        val call = LinphoneManager.currentCall() ?: return
        if (!LinphoneManager.isRinging(call)) return
        val uri = p.url.replaceFirst("rtsp://", "rtsp://${Uri.encode(p.user)}:${Uri.encode(p.pass)}@")
        val source = androidx.media3.exoplayer.rtsp.RtspMediaSource.Factory()
            .setForceUseRtpTcp(true)
            .createMediaSource(androidx.media3.common.MediaItem.fromUri(uri))
        player = androidx.media3.exoplayer.ExoPlayer.Builder(this).build().apply {
            addListener(object : androidx.media3.common.Player.Listener {
                override fun onRenderedFirstFrame() { previewShown = true }
                override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                    android.util.Log.w("ClickSIP", "preview error ${error.errorCodeName}: ${error.cause}")
                    // The relay starts the intercom stream on demand, so the first
                    // answer may not describe the picture yet: try again shortly.
                    retryPreview()
                }
            })
            volume = 0f
            setVideoTextureView(b.preview)
            setMediaSource(source)
            prepare()
            playWhenReady = true
        }
        b.preview.visibility = View.VISIBLE
        // No picture after a few seconds: say so instead of a black box.
        // Connected but no picture yet (the first answer may lack the video
        // details, and then only sound plays): start over.
        val tryNo = previewTries
        handler.postDelayed({ if (!previewShown && player != null && previewTries == tryNo) retryPreview() }, 3000)
        if (previewTries == 1) handler.postDelayed({ if (!previewShown) previewError() }, 12000)
    }

    private fun retryPreview() {
        val again = previewInfo
        player?.release(); player = null
        if (again != null && previewTries < 4 && !previewFailed) {
            handler.postDelayed({ startPreview(again) }, 1000)
        } else {
            previewError()
        }
    }

    private fun previewError() {
        previewFailed = true
        stopPreview()
        render()
    }

    private fun stopPreview() {
        if (handingOver) LinphoneManager.currentCall()?.removeListener(handOver)
        player?.release()
        player = null
        b.preview.visibility = View.GONE
    }

    private fun render() {
        val call = LinphoneManager.currentCall()
        if (call == null || call.state == Call.State.End || call.state == Call.State.Released || call.state == Call.State.Error) {
            finish()
            return
        }
        b.caller.text = CallNotifications.callerName(call)
        val incoming = LinphoneManager.isRinging(call)
        b.incomingButtons.visibility = if (incoming) View.VISIBLE else View.GONE
        b.activeButtons.visibility = if (incoming) View.GONE else View.VISIBLE
        // The door opens only once the call is answered.
        b.openDoor.visibility = if (incoming) View.GONE else View.VISIBLE
        b.status.setText(if (incoming) R.string.incoming_video_call else R.string.in_call)
        if (!incoming && connectedAt == 0L && call.state == Call.State.StreamsRunning) {
            connectedAt = System.currentTimeMillis()
            // Door intercoms are loud and far: default to loudspeaker.
            if (!b.speaker.isSelected) toggleSpeaker()
        }
        if (incoming && !earlyWatch && LinphoneManager.EARLY_MEDIA) {
            earlyWatch = true
            call.addListener(earlyFrame)
            call.requestNotifyNextVideoFrameDecoded()
        }
        // No picture from the call within 3 s: fall back to the camera stream
        // through the PBX (if one is set up for this intercom).
        if (incoming && !previewAsked) {
            previewAsked = true
            handler.postDelayed({
                val c = LinphoneManager.currentCall()
                if (!earlyVideo && c != null && LinphoneManager.isRinging(c)) {
                    PushRegistration.preview(this) { p -> if (p != null) runOnUiThread { if (!earlyVideo) startPreview(p) } }
                }
            }, if (LinphoneManager.EARLY_MEDIA) 3000L else 0L)
        }
        if (!incoming && player != null && !handingOver) {
            handingOver = true
            call.addListener(handOver)
            call.requestNotifyNextVideoFrameDecoded()
            // Ask the intercom for a full picture now instead of waiting for the next one.
            handler.postDelayed({ try { LinphoneManager.currentCall()?.sendVfuRequest() } catch (_: Exception) {} }, 300)
            handler.postDelayed({ stopPreview() }, 10000)
        } else if (!incoming && !handingOver) {
            stopPreview()
        }
        b.noVideo.visibility = when {
            incoming -> if (previewFailed && !earlyVideo) View.VISIBLE else View.GONE
            call.currentParams.isVideoEnabled -> View.GONE
            else -> View.VISIBLE
        }
    }
}
