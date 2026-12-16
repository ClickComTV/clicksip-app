package com.clicksip.app

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import org.linphone.core.Reason

/** Handles Decline / Hang up buttons from the call notification. */
class CallActionReceiver : BroadcastReceiver() {
    companion object {
        const val DECLINE = "com.clicksip.app.DECLINE"
        const val HANGUP = "com.clicksip.app.HANGUP"
    }

    override fun onReceive(context: Context, intent: Intent) {
        LinphoneManager.start(context)
        val call = LinphoneManager.currentCall() ?: return CallNotifications.cancel(context)
        when (intent.action) {
            DECLINE -> call.decline(Reason.Declined)
            HANGUP -> call.terminate()
        }
    }
}
