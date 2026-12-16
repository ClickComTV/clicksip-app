package com.clicksip.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.RingtoneManager
import androidx.core.app.NotificationCompat
import androidx.core.app.Person
import org.linphone.core.Call

/** Full-screen incoming call notification and the ongoing call notification. */
object CallNotifications {
    private const val CH_INCOMING = "incoming_calls"
    private const val CH_ONGOING = "ongoing_calls"
    private const val ID = 1001

    fun createChannels(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        val ring = NotificationChannel(CH_INCOMING, ctx.getString(R.string.channel_incoming), NotificationManager.IMPORTANCE_HIGH).apply {
            setSound(
                RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE),
                AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build(),
            )
            enableVibration(true)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }
        val ongoing = NotificationChannel(CH_ONGOING, ctx.getString(R.string.channel_ongoing), NotificationManager.IMPORTANCE_LOW)
        nm.createNotificationChannels(listOf(ring, ongoing))
    }

    fun callerName(call: Call): String {
        val a = call.remoteAddress
        return a.displayName?.takeIf { it.isNotBlank() } ?: a.username ?: "Interfon"
    }

    private fun openCall(ctx: Context): PendingIntent = PendingIntent.getActivity(
        ctx, 0, Intent(ctx, CallActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun action(ctx: Context, action: String, code: Int): PendingIntent = PendingIntent.getBroadcast(
        ctx, code, Intent(ctx, CallActionReceiver::class.java).setAction(action),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    fun showIncoming(ctx: Context, call: Call) {
        val caller = Person.Builder().setName(callerName(call)).setImportant(true).build()
        val n = NotificationCompat.Builder(ctx, CH_INCOMING)
            .setSmallIcon(R.drawable.ic_stat_clicksip)
            .setColor(ctx.getColor(R.color.brand_green))
            .setContentTitle(callerName(call))
            .setContentText(ctx.getString(R.string.incoming_video_call))
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setOngoing(true)
            .setFullScreenIntent(openCall(ctx), true)
            .setContentIntent(openCall(ctx))
            .setStyle(
                NotificationCompat.CallStyle.forIncomingCall(
                    caller,
                    action(ctx, CallActionReceiver.DECLINE, 2),
                    PendingIntent.getActivity(
                        ctx, 3,
                        Intent(ctx, CallActivity::class.java).setAction(CallActivity.ACTION_ANSWER)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                    ),
                ).setIsVideo(true),
            )
            .build()
        notifySafely(ctx, n, openCallScreen = true)
    }

    fun showOngoing(ctx: Context, call: Call) {
        // A plain notification: Android only allows CallStyle "ongoing" for
        // foreground services, and refusing it crashed the app on answer.
        val n = NotificationCompat.Builder(ctx, CH_ONGOING)
            .setSmallIcon(R.drawable.ic_stat_clicksip)
            .setColor(ctx.getColor(R.color.brand_green))
            .setContentTitle(callerName(call))
            .setContentText(ctx.getString(R.string.in_call))
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setOngoing(true)
            .setContentIntent(openCall(ctx))
            .addAction(0, ctx.getString(R.string.hangup), action(ctx, CallActionReceiver.HANGUP, 4))
            .build()
        notifySafely(ctx, n)
    }

    /** Never let a refused notification take the call down with it. */
    private fun notifySafely(ctx: Context, n: Notification, openCallScreen: Boolean = false) {
        try {
            ctx.getSystemService(NotificationManager::class.java).notify(ID, n)
        } catch (e: Exception) {
            android.util.Log.w("ClickSIP", "notification refused: ${e.message}")
            if (openCallScreen) {
                ctx.startActivity(Intent(ctx, CallActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
        }
    }

    fun cancel(ctx: Context) {
        ctx.getSystemService(NotificationManager::class.java).cancel(ID)
    }
}
