package com.clicksip.app

import android.content.Context
import android.media.AudioAttributes
import android.media.Ringtone
import android.media.RingtoneManager
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager

/**
 * Our own ringtone + vibration, used while a call is in silent preview
 * (accepted in the background to show the intercom's picture, so Linphone's
 * own ringing has stopped). Follows the phone's ring volume and silent mode.
 */
object Ringer {
    private var tone: Ringtone? = null
    private var vibrator: Vibrator? = null

    fun start(ctx: Context) {
        if (tone != null) return
        try {
            tone = RingtoneManager.getRingtone(ctx, RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE))?.apply {
                audioAttributes = AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
                if (Build.VERSION.SDK_INT >= 28) isLooping = true
                play()
            }
        } catch (_: Exception) {}
        // Silent mode: no sound, no vibration. Vibrate mode: vibration only
        // (the ringtone follows the ring volume, which is 0 then).
        val mode = ctx.getSystemService(android.media.AudioManager::class.java)?.ringerMode
        if (mode == android.media.AudioManager.RINGER_MODE_SILENT) return
        try {
            vibrator = if (Build.VERSION.SDK_INT >= 31) {
                ctx.getSystemService(VibratorManager::class.java).defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                ctx.getSystemService(Vibrator::class.java)
            }
            vibrator?.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 800, 800), 0))
        } catch (_: Exception) {}
    }

    fun stop() {
        try { tone?.stop() } catch (_: Exception) {}
        try { vibrator?.cancel() } catch (_: Exception) {}
        tone = null
        vibrator = null
    }
}
