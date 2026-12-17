package com.clicksip.app

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.util.Log
import androidx.appcompat.app.AlertDialog
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import kotlin.concurrent.thread

/**
 * Looks at the latest GitHub Release of the app (tag "build-N") and offers
 * the APK when N is newer than this build. Needs the repository to be public.
 */
object UpdateChecker {
    private const val LATEST = "https://api.github.com/repos/ClickComTV/clicksip-app/releases/latest"
    // The app process lives on in the background, so remember which build we
    // already offered instead of asking only once per process.
    private var offeredBuild = 0
    private var lastCheck = 0L

    fun check(activity: Activity) {
        if (System.currentTimeMillis() - lastCheck < 60_000) return
        lastCheck = System.currentTimeMillis()
        thread {
            try {
                val c = URL(LATEST).openConnection() as HttpURLConnection
                c.connectTimeout = 5000
                c.readTimeout = 5000
                c.setRequestProperty("Accept", "application/vnd.github+json")
                if (c.responseCode != 200) return@thread
                val j = JSONObject(c.inputStream.bufferedReader().readText())
                val build = j.optString("tag_name").removePrefix("build-").toIntOrNull() ?: return@thread
                if (build <= BuildConfig.VERSION_CODE || build <= offeredBuild) return@thread
                val assets = j.optJSONArray("assets") ?: return@thread
                val apk = (0 until assets.length()).map { assets.getJSONObject(it) }
                    .firstOrNull { it.optString("name").endsWith(".apk") }
                    ?.optString("browser_download_url") ?: return@thread
                activity.runOnUiThread { offer(activity, build, apk) }
            } catch (e: Exception) {
                Log.i("ClickSIP", "update check: ${e.message}")
            }
        }
    }

    private fun offer(activity: Activity, build: Int, url: String) {
        if (activity.isFinishing || build <= offeredBuild) return
        offeredBuild = build
        val version = "1.0.$build"
        AlertDialog.Builder(activity)
            .setTitle(R.string.update_title)
            .setMessage(activity.getString(R.string.update_message, version))
            .setPositiveButton(R.string.update_download) { _, _ ->
                activity.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
            }
            .setNegativeButton(R.string.update_later, null)
            .show()
    }
}
