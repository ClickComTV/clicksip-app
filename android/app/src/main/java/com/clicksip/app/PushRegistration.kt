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

    /**
     * The push gateway runs on the FreePBX server. An older account may carry
     * its own gateway URL; it is used only if it points at that same server.
     */
    private fun gatewayUrl(acc: Provisioning): String {
        val default = "http://${acc.sipDomain}:3100"
        val custom = acc.pushUrl?.let { android.net.Uri.parse(it) } ?: return default
        val ok = (custom.scheme == "https" || custom.scheme == "http") &&
            custom.host.equals(acc.sipDomain, ignoreCase = true) &&
            custom.userInfo == null && custom.query == null && custom.fragment == null
        return if (ok) acc.pushUrl.trimEnd('/') else default
    }

    /**
     * Proves the extension with an HMAC of the SIP password, so the password
     * itself is never sent to the gateway.
     */
    private fun signed(acc: Provisioning, deviceId: String, token: String): JSONObject {
        val ts = System.currentTimeMillis() / 1000
        val mac = javax.crypto.Mac.getInstance("HmacSHA256")
        mac.init(javax.crypto.spec.SecretKeySpec(acc.sipPassword.toByteArray(), "HmacSHA256"))
        val sig = mac.doFinal("${acc.sipUser}|$deviceId|$token|$ts".toByteArray()).joinToString("") { "%02x".format(it) }
        return JSONObject().apply {
            put("ext", acc.sipUser); put("deviceId", deviceId); put("ts", ts); put("sig", sig)
            acc.pushKey?.let { put("key", it) }
        }
    }

    fun send(ctx: Context, token: String) {
        val s = Settings(ctx)
        val acc = s.account ?: return
        val body = signed(acc, s.deviceId, token).apply {
            put("platform", "android"); put("pushToken", token); put("appVersion", BuildConfig.VERSION_NAME)
        }.toString()
        request(gatewayUrl(acc), "POST", body)
    }

    data class Preview(val url: String, val user: String, val pass: String)

    /**
     * Asks the gateway for the intercom's live stream for the call ringing us
     * right now. Calls back with null when there is none.
     */
    fun preview(ctx: Context, cb: (Preview?) -> Unit) {
        val s = Settings(ctx)
        val acc = s.account ?: return cb(null)
        val body = signed(acc, s.deviceId, "").toString()
        thread {
            val result = try {
                val c = URL("${gatewayUrl(acc)}/api/preview").openConnection() as HttpURLConnection
                c.requestMethod = "POST"
                c.doOutput = true
                c.connectTimeout = 4000
                c.readTimeout = 4000
                c.setRequestProperty("content-type", "application/json")
                c.outputStream.use { it.write(body.toByteArray()) }
                if (c.responseCode == 200) {
                    val j = JSONObject(c.inputStream.bufferedReader().readText())
                    Preview(j.getString("url"), j.getString("user"), j.getString("pass"))
                } else {
                    Log.i(TAG, "preview -> ${c.responseCode}")
                    null
                }
            } catch (e: Exception) {
                Log.w(TAG, "preview failed: ${e.message}")
                null
            }
            cb(result)
        }
    }

    fun unregister(ctx: Context) {
        val s = Settings(ctx)
        val acc = s.account ?: return
        request(gatewayUrl(acc), "DELETE", signed(acc, s.deviceId, "").toString())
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
