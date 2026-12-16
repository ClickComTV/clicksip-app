package com.clicksip.app

import android.util.Log
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage

/**
 * Receives the high-priority data push that FreePBX triggers when the
 * intercom rings. We only need to wake up and re-register: FreePBX then
 * sends the SIP INVITE and the normal incoming-call notification shows.
 */
class FcmService : FirebaseMessagingService() {
    override fun onMessageReceived(message: RemoteMessage) {
        Log.i("ClickSIP", "push ${message.data}")
        when (message.data["type"]) {
            "call" -> LinphoneManager.wakeUp(applicationContext)
            "cancel" -> if (LinphoneManager.isStarted && LinphoneManager.core.callsNb == 0) {
                CallNotifications.cancel(applicationContext)
            }
        }
    }

    override fun onNewToken(token: String) {
        PushRegistration.send(applicationContext, token)
    }
}
