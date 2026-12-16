package com.clicksip.app

import android.content.Intent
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
import org.linphone.core.Reason

/** Incoming / active call: intercom video, answer, decline, open door. */
class CallActivity : AppCompatActivity() {
    companion object {
        const val ACTION_ANSWER = "com.clicksip.app.ANSWER"
    }

    private lateinit var b: ActivityCallBinding
    private val handler = Handler(Looper.getMainLooper())
    private var connectedAt = 0L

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
        b.decline.setOnClickListener { LinphoneManager.currentCall()?.decline(Reason.Declined) ?: finish() }
        b.hangup.setOnClickListener { LinphoneManager.currentCall()?.terminate() ?: finish() }
        b.openDoor.setOnClickListener {
            val call = LinphoneManager.currentCall() ?: return@setOnClickListener
            LinphoneManager.openDoor(call, Settings(this).doorCode)
            Toast.makeText(this, R.string.door_opening, Toast.LENGTH_SHORT).show()
        }
        b.mute.setOnClickListener {
            val core = LinphoneManager.core
            core.isMicEnabled = !core.isMicEnabled
            b.mute.isSelected = !core.isMicEnabled
            b.mute.setText(if (core.isMicEnabled) R.string.mute else R.string.unmute)
        }
        b.speaker.setOnClickListener { toggleSpeaker() }

        handleIntent(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        if (intent?.action == ACTION_ANSWER) {
            LinphoneManager.currentCall()?.let { if (it.state == Call.State.IncomingReceived) LinphoneManager.answer(it) }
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
        super.onDestroy()
        if (LinphoneManager.isStarted) LinphoneManager.core.nativeVideoWindowId = null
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

    private fun render() {
        val call = LinphoneManager.currentCall()
        if (call == null || call.state == Call.State.End || call.state == Call.State.Released || call.state == Call.State.Error) {
            finish()
            return
        }
        b.caller.text = CallNotifications.callerName(call)
        val incoming = call.state == Call.State.IncomingReceived || call.state == Call.State.IncomingEarlyMedia
        b.incomingButtons.visibility = if (incoming) View.VISIBLE else View.GONE
        b.activeButtons.visibility = if (incoming) View.GONE else View.VISIBLE
        b.status.setText(if (incoming) R.string.incoming_video_call else R.string.in_call)
        if (!incoming && connectedAt == 0L && call.state == Call.State.StreamsRunning) {
            connectedAt = System.currentTimeMillis()
            // Door intercoms are loud and far: default to loudspeaker.
            if (!b.speaker.isSelected) toggleSpeaker()
        }
        b.noVideo.visibility = if (call.currentParams.isVideoEnabled) View.GONE else View.VISIBLE
    }
}
