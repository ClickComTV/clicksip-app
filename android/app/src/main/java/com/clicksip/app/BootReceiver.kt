package com.clicksip.app

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Starts listening for intercom calls again after the phone restarts or the app updates. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        android.util.Log.i("ClickSIP", "boot/update broadcast: ${intent.action}")
        KeepAliveService.start(context)
    }
}
