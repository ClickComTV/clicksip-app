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
    private const val LATEST_PAGE = "https://github.com/ClickComTV/clicksip-app/releases/latest"
    // The app process lives on in the background, so remember which build we
    // already offered instead of asking only once per process.
    private var offeredBuild = 0
    private var lastCheck = 0L

    fun check(activity: Activity) {
        if (System.currentTimeMillis() - lastCheck < 60_000) return
        lastCheck = System.currentTimeMillis()
        thread {
            try {
                // The web redirect of releases/latest names the newest tag and,
                // unlike the GitHub API, is not limited to 60 checks an hour.
                val c = URL(LATEST_PAGE).openConnection() as HttpURLConnection
                c.instanceFollowRedirects = false
                c.requestMethod = "HEAD"
                c.connectTimeout = 5000
                c.readTimeout = 5000
                val loc = c.getHeaderField("Location") ?: return@thread
                c.disconnect()
                val build = loc.substringAfterLast("/tag/build-", "").toIntOrNull() ?: return@thread
                if (build <= BuildConfig.VERSION_CODE || build <= offeredBuild) return@thread
                val apk = "https://github.com/ClickComTV/clicksip-app/releases/download/build-$build/ClickSIP.apk"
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
