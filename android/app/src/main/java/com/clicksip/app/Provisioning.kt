package com.clicksip.app

import android.content.Context
import android.net.Uri
import android.util.Base64
import org.json.JSONObject

/**
 * Account settings, usually delivered by the `clicksip://provision?d=...` QR
 * code that the push gateway's `provision.js add` command prints.
 */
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

        /** Parses the QR link, or returns null if it is not a ClickSIP link. */
        fun fromQr(raw: String): Provisioning? = try {
            val uri = Uri.parse(raw.trim())
            if (uri.scheme != "clicksip" || uri.host != "provision") null else {
                val d = uri.getQueryParameter("d") ?: return null
                val json = JSONObject(String(Base64.decode(d, Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP)))
                val sip = json.getJSONObject("sip")
                val push = json.optJSONObject("push")
                Provisioning(
                    sipDomain = sip.getString("domain"),
                    sipPort = sip.optInt("port", 5060),
                    sipTransport = sip.optString("transport", "udp"),
                    sipUser = sip.getString("user"),
                    sipPassword = sip.getString("password"),
                    displayName = json.optString("name", sip.getString("user")),
                    pushUrl = push?.optString("url")?.ifEmpty { null },
                    pushKey = push?.optString("key")?.ifEmpty { null },
                )
            }
        } catch (e: Exception) {
            null
        }
    }
}

/** Small wrapper over SharedPreferences (private to the app). */
class Settings(context: Context) {
    private val prefs = context.getSharedPreferences("clicksip", Context.MODE_PRIVATE)

    var account: Provisioning?
        get() = prefs.getString("account", null)?.let { Provisioning.fromJson(it) }
        set(v) = prefs.edit().putString("account", v?.toJson()).apply()

    /** DTMF code that opens the door on the intercom (Hikvision default "#"). */
    var doorCode: String
        get() = prefs.getString("doorCode", "#") ?: "#"
        set(v) = prefs.edit().putString("doorCode", v).apply()

    /** Send DTMF as SIP INFO instead of RFC 2833 (RFC 2833 works like PortSIP UC). */
    var dtmfViaSipInfo: Boolean
        get() = prefs.getBoolean("dtmfInfo", false)
        set(v) = prefs.edit().putBoolean("dtmfInfo", v).apply()

    val deviceId: String
        get() = prefs.getString("deviceId", null) ?: java.util.UUID.randomUUID().toString().also {
            prefs.edit().putString("deviceId", it).apply()
        }
}
