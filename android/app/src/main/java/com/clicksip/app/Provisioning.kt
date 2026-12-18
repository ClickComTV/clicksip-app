package com.clicksip.app

import android.content.Context
import org.json.JSONObject

/** Account settings, typed in by the user on the setup screen. */
data class Provisioning(
    val sipDomain: String,
    val sipPort: Int,
    val sipTransport: String, // udp | tcp | tls
    val sipUser: String,
    val sipPassword: String,
    val displayName: String,
    val pushUrl: String? = null,
    val pushKey: String? = null,
) {
    fun toJson(): String = JSONObject().apply {
        put("sipDomain", sipDomain); put("sipPort", sipPort); put("sipTransport", sipTransport)
        put("sipUser", sipUser); put("sipPassword", sipPassword); put("displayName", displayName)
        put("pushUrl", pushUrl); put("pushKey", pushKey)
    }.toString()

    companion object {
        fun fromJson(s: String): Provisioning {
            val j = JSONObject(s)
            return Provisioning(
                j.getString("sipDomain"), j.getInt("sipPort"), j.getString("sipTransport"),
                j.getString("sipUser"), j.getString("sipPassword"), j.getString("displayName"),
                j.optString("pushUrl").ifEmpty { null }, j.optString("pushKey").ifEmpty { null },
            )
        }
    }
}

/** Small wrapper over SharedPreferences (private to the app). */
class Settings(context: Context) {
    private val prefs = context.getSharedPreferences("clicksip", Context.MODE_PRIVATE)

    var account: Provisioning?
        get() = prefs.getString("account", null)?.let { Provisioning.fromJson(it) }
        set(v) = prefs.edit().putString("account", v?.toJson()).apply()

    val deviceId: String
        get() = prefs.getString("deviceId", null) ?: java.util.UUID.randomUUID().toString().also {
            prefs.edit().putString("deviceId", it).apply()
        }
}
