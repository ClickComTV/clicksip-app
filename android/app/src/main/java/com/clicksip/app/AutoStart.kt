package com.clicksip.app

import android.app.Activity
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.appcompat.app.AlertDialog

/**
 * Some phones (Xiaomi, Huawei, Oppo, Vivo...) block apps from starting after a
 * reboot unless the user turns on "Autostart" for them. Apps cannot turn it on
 * themselves, so we explain it once and open the right settings screen.
 */
object AutoStart {
    private val brand get() = (Build.MANUFACTURER + " " + Build.BRAND).lowercase()

    private val screens = listOf(
        // Xiaomi / Redmi / POCO (MIUI, HyperOS)
        ComponentName("com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity"),
        // Huawei / Honor
        ComponentName("com.huawei.systemmanager", "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity"),
        ComponentName("com.huawei.systemmanager", "com.huawei.systemmanager.optimize.process.ProtectActivity"),
        // Oppo / Realme / OnePlus (ColorOS)
        ComponentName("com.coloros.safecenter", "com.coloros.safecenter.permission.startup.StartupAppListActivity"),
        ComponentName("com.oppo.safe", "com.oppo.safe.permission.startup.StartupAppListActivity"),
        // Vivo
        ComponentName("com.vivo.permissionmanager", "com.vivo.permissionmanager.activity.BgStartUpManagerActivity"),
        ComponentName("com.iqoo.secure", "com.iqoo.secure.ui.phoneoptimize.BgStartUpManager"),
    )

    val needed: Boolean
        get() = listOf("xiaomi", "redmi", "poco", "huawei", "honor", "oppo", "realme", "oneplus", "vivo", "iqoo")
            .any { brand.contains(it) }

    /** Shows the explanation once per install, after the battery question is settled. */
    fun askOnce(a: Activity) {
        if (!needed) return
        val prefs = a.getSharedPreferences("clicksip", Context.MODE_PRIVATE)
        if (prefs.getBoolean("autostart_asked", false)) return
        prefs.edit().putBoolean("autostart_asked", true).apply()
        show(a)
    }

    fun show(a: Activity) {
        AlertDialog.Builder(a)
            .setTitle(R.string.autostart_title)
            .setMessage(R.string.autostart_text)
            .setPositiveButton(R.string.autostart_open) { _, _ -> open(a) }
            .setNegativeButton(R.string.later, null)
            .show()
    }

    private fun open(a: Activity) {
        for (c in screens) {
            try {
                a.startActivity(Intent().setComponent(c).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                return
            } catch (_: Exception) {}
        }
        // Fallback: the app's own settings page (battery / autostart are usually there).
        try {
            a.startActivity(
                Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                    .setData(Uri.parse("package:${a.packageName}")),
            )
        } catch (_: Exception) {}
    }
}
