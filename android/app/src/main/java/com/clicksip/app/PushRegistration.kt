package com.clicksip.app

import android.content.Context
import android.util.Log
import com.google.firebase.FirebaseApp
import com.google.firebase.messaging.FirebaseMessaging
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import kotlin.concurrent.thread

/** Sends the FCM token to the ClickSIP push gateway. */
object PushRegistration {
    private const val TAG = "ClickSIP"

    fun isAvailable(ctx: Context) = FirebaseApp.getApps(ctx).isNotEmpty()

    fun refresh(ctx: Context) {
        if (!isAvailable(ctx)) {
            Log.w(TAG, "Firebase not configured (no google-services.json): push disabled")
            return
        }
        FirebaseMessaging.getInstance().token.addOnSuccessListener { send(ctx, it) }
    }

    fun send(ctx: Context, token: String) {
        val s = Settings(ctx)
        val acc = s.account ?: return
        val url = acc.pushUrl ?: return
        val key = acc.pushKey ?: return
        val body = JSONObject().apply {
            put("ext", acc.sipUser); put("key", key); put("deviceId", s.deviceId)
            put("platform", "android"); put("pushToken", token); put("appVersion", BuildConfig.VERSION_NAME)
        }.toString()
        request(url, "POST", body)
    }

    fun unregister(ctx: Context) {
        val s = Settings(ctx)
        val acc = s.account ?: return
        val url = acc.pushUrl ?: return
        val body = JSONObject().apply { put("ext", acc.sipUser); put("key", acc.pushKey); put("deviceId", s.deviceId) }.toString()
        request(url, "DELETE", body)
    }

    private fun request(base: String, method: String, body: String) = thread {
        try {
            val c = URL("$base/api/devices").openConnection() as HttpURLConnection
            c.requestMethod = method
            c.doOutput = true
            c.connectTimeout = 5000
            c.readTimeout = 5000
            c.setRequestProperty("content-type", "application/json")
            c.outputStream.use { it.write(body.toByteArray()) }
            Log.i(TAG, "push gateway $method -> ${c.responseCode}")
            c.disconnect()
        } catch (e: Exception) {
            Log.w(TAG, "push gateway $method failed: ${e.message}")
        }
    }
}
