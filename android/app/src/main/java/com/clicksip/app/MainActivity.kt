package com.clicksip.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.text.format.DateFormat
import android.view.LayoutInflater
import android.view.ViewGroup
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.clicksip.app.databinding.ActivityMainBinding
import org.linphone.core.Call
import org.linphone.core.CallLog
import org.linphone.core.RegistrationState
import java.util.Date

class MainActivity : AppCompatActivity() {
    private lateinit var b: ActivityMainBinding
    private lateinit var settings: Settings

    private val regListener: (RegistrationState) -> Unit = { s -> runOnUiThread { showState(s) } }
    private val callListener: (Call, Call.State) -> Unit = { _, s ->
        if (s == Call.State.IncomingReceived) startActivity(Intent(this, CallActivity::class.java))
        if (s == Call.State.Released) loadHistory()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        settings = Settings(this)
        if (settings.account == null) {
            startActivity(Intent(this, SetupActivity::class.java))
            finish()
            return
        }
        b = ActivityMainBinding.inflate(layoutInflater)
        setContentView(b.root)
        b.history.layoutManager = LinearLayoutManager(this)
        b.menu.setOnClickListener { v ->
            val m = android.widget.PopupMenu(this, v)
            m.menu.add(0, 1, 0, R.string.source_code)
            if (AutoStart.needed) m.menu.add(0, 3, 0, R.string.autostart_title)
            m.menu.add(0, 2, 1, R.string.logout)
            m.setOnMenuItemClickListener {
                when (it.itemId) {
                    1 -> startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(getString(R.string.source_url))))
                    2 -> confirmLogout()
                    3 -> AutoStart.show(this)
                }
                true
            }
            m.show()
        }
        askPermissions()
        askBatteryExemption()
        KeepAliveService.start(this)
        UpdateChecker.check(this)
    }

    private fun confirmLogout() {
        AlertDialog.Builder(this).setMessage(R.string.logout_confirm)
            .setPositiveButton(R.string.logout) { _, _ ->
                PushRegistration.unregister(this)
                LinphoneManager.removeAccount()
                settings.account = null
                KeepAliveService.stop(this)
                startActivity(Intent(this, SetupActivity::class.java))
                finish()
            }.setNegativeButton(android.R.string.cancel, null).show()
    }

    override fun onStart() {
        super.onStart()
        if (!::b.isInitialized) return
        LinphoneManager.addRegistrationListener(regListener)
        LinphoneManager.addCallListener(callListener)
        LinphoneManager.core.ensureRegistered()
        PushRegistration.refresh(this)
        loadHistory()
        if (LinphoneManager.core.callsNb > 0) startActivity(Intent(this, CallActivity::class.java))
    }

    override fun onStop() {
        super.onStop()
        LinphoneManager.removeRegistrationListener(regListener)
        LinphoneManager.removeCallListener(callListener)
    }

    private fun showState(s: RegistrationState) {
        val (head, text, color) = when (s) {
            RegistrationState.Ok -> Triple(R.string.headline_ready, R.string.state_online, R.color.brand_green_light)
            RegistrationState.Progress -> Triple(R.string.headline_wait, R.string.state_connecting, R.color.state_wait)
            RegistrationState.Failed -> Triple(R.string.headline_off, R.string.state_failed, R.color.state_error)
            else -> Triple(R.string.headline_off, R.string.state_offline, R.color.state_wait)
        }
        b.headline.setText(head)
        b.state.setText(text)
        b.stateDot.setColorFilter(getColor(color))
    }

    private fun loadHistory() {
        val logs = LinphoneManager.core.callLogs.take(50)
        b.emptyHistory.visibility = if (logs.isEmpty()) android.view.View.VISIBLE else android.view.View.GONE
        b.history.adapter = HistoryAdapter(logs)
    }

    /** Without this many phones kill the app in the background and calls stop arriving. */
    @android.annotation.SuppressLint("BatteryLife")
    private fun askBatteryExemption() {
        val pm = getSystemService(android.os.PowerManager::class.java)
        if (pm.isIgnoringBatteryOptimizations(packageName)) {
            AutoStart.askOnce(this)
            return
        }
        try {
            startActivity(
                Intent(android.provider.Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS)
                    .setData(Uri.parse("package:$packageName")),
            )
        } catch (_: Exception) {}
    }

    private fun askPermissions() {
        val wanted = mutableListOf(Manifest.permission.RECORD_AUDIO, Manifest.permission.CAMERA)
        if (Build.VERSION.SDK_INT >= 33) wanted += Manifest.permission.POST_NOTIFICATIONS
        val missing = wanted.filter { ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED }
        if (missing.isNotEmpty()) requestPermissions(missing.toTypedArray(), 1)
    }

    private class HistoryAdapter(val items: List<CallLog>) : RecyclerView.Adapter<HistoryAdapter.VH>() {
        class VH(v: android.view.View) : RecyclerView.ViewHolder(v) {
            val icon: android.widget.ImageView = v.findViewById(R.id.icon)
            val title: TextView = v.findViewById(R.id.title)
            val status: TextView = v.findViewById(R.id.status)
            val time: TextView = v.findViewById(R.id.time)
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
            VH(LayoutInflater.from(parent.context).inflate(R.layout.item_call, parent, false))

        override fun getItemCount() = items.size

        override fun onBindViewHolder(h: VH, i: Int) {
            val log = items[i]
            val ctx = h.itemView.context
            val who = log.remoteAddress.displayName?.takeIf { it.isNotBlank() } ?: ctx.getString(R.string.intercom)
            val (status, color, icon) = when (log.status) {
                Call.Status.Success -> Triple(R.string.call_answered, R.color.brand_green, R.drawable.ic_videocam)
                Call.Status.Missed -> Triple(R.string.call_missed, R.color.state_error, R.drawable.ic_call_missed)
                Call.Status.Declined -> Triple(R.string.call_declined, R.color.state_error, R.drawable.ic_call_missed)
                else -> Triple(R.string.call_other, R.color.ink, R.drawable.ic_videocam)
            }
            h.title.text = who
            h.status.setText(status)
            h.status.setTextColor(ctx.getColor(color))
            h.icon.setImageResource(icon)
            h.icon.backgroundTintList = android.content.res.ColorStateList.valueOf(ctx.getColor(color))
            h.time.text = whenText(ctx, log.startDate * 1000)
        }

        private fun whenText(ctx: android.content.Context, ms: Long): String {
            val hm = DateFormat.format("HH:mm", Date(ms)).toString()
            return when {
                android.text.format.DateUtils.isToday(ms) -> "${ctx.getString(R.string.today)}, $hm"
                android.text.format.DateUtils.isToday(ms + 86_400_000L) -> "${ctx.getString(R.string.yesterday)}, $hm"
                else -> DateFormat.format("dd.MM, HH:mm", Date(ms)).toString()
            }
        }
    }
}
