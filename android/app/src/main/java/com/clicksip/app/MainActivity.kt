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
        setSupportActionBar(b.toolbar)

        val acc = settings.account!!
        b.accountName.text = acc.displayName
        b.accountUri.text = getString(R.string.account_uri, acc.sipUser, acc.sipDomain)
        b.history.layoutManager = LinearLayoutManager(this)

        b.doorCode.setText(settings.doorCode)
        b.dtmfInfo.isChecked = settings.dtmfViaSipInfo
        b.saveSettings.setOnClickListener {
            settings.doorCode = b.doorCode.text.toString().ifBlank { "#" }
            settings.dtmfViaSipInfo = b.dtmfInfo.isChecked
            LinphoneManager.applyDtmfSettings(settings)
            b.saveSettings.text = getString(R.string.saved)
        }
        b.pushState.text = getString(
            if (PushRegistration.isAvailable(this)) R.string.push_on else R.string.push_off,
        )
        b.sourceLink.setOnClickListener {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(getString(R.string.source_url))))
        }
        b.logout.setOnClickListener {
            AlertDialog.Builder(this).setMessage(R.string.logout_confirm)
                .setPositiveButton(R.string.logout) { _, _ ->
                    PushRegistration.unregister(this)
                    LinphoneManager.removeAccount()
                    settings.account = null
                    startActivity(Intent(this, SetupActivity::class.java))
                    finish()
                }.setNegativeButton(android.R.string.cancel, null).show()
        }
        askPermissions()
    }

    override fun onStart() {
        super.onStart()
        if (!::b.isInitialized) return
        LinphoneManager.addRegistrationListener(regListener)
        LinphoneManager.addCallListener(callListener)
        LinphoneManager.core.ensureRegistered()
        loadHistory()
        if (LinphoneManager.core.callsNb > 0) startActivity(Intent(this, CallActivity::class.java))
    }

    override fun onStop() {
        super.onStop()
        LinphoneManager.removeRegistrationListener(regListener)
        LinphoneManager.removeCallListener(callListener)
    }

    private fun showState(s: RegistrationState) {
        val (text, color) = when (s) {
            RegistrationState.Ok -> R.string.state_online to R.color.brand_green
            RegistrationState.Progress -> R.string.state_connecting to R.color.state_wait
            RegistrationState.Failed -> R.string.state_failed to R.color.state_error
            else -> R.string.state_offline to R.color.state_wait
        }
        b.state.setText(text)
        b.stateDot.setColorFilter(getColor(color))
    }

    private fun loadHistory() {
        val logs = LinphoneManager.core.callLogs.take(50)
        b.emptyHistory.visibility = if (logs.isEmpty()) android.view.View.VISIBLE else android.view.View.GONE
        b.history.adapter = HistoryAdapter(logs)
    }

    private fun askPermissions() {
        val wanted = mutableListOf(Manifest.permission.RECORD_AUDIO, Manifest.permission.CAMERA)
        if (Build.VERSION.SDK_INT >= 33) wanted += Manifest.permission.POST_NOTIFICATIONS
        val missing = wanted.filter { ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED }
        if (missing.isNotEmpty()) requestPermissions(missing.toTypedArray(), 1)
    }

    private class HistoryAdapter(val items: List<CallLog>) : RecyclerView.Adapter<HistoryAdapter.VH>() {
        class VH(v: android.view.View) : RecyclerView.ViewHolder(v) {
            val title: TextView = v.findViewById(android.R.id.text1)
            val sub: TextView = v.findViewById(android.R.id.text2)
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
            VH(LayoutInflater.from(parent.context).inflate(android.R.layout.simple_list_item_2, parent, false))

        override fun getItemCount() = items.size

        override fun onBindViewHolder(h: VH, i: Int) {
            val log = items[i]
            val ctx = h.itemView.context
            val who = log.remoteAddress.displayName?.takeIf { it.isNotBlank() } ?: log.remoteAddress.username ?: "?"
            val status = when (log.status) {
                Call.Status.Success -> ctx.getString(R.string.call_answered)
                Call.Status.Missed -> ctx.getString(R.string.call_missed)
                Call.Status.Declined -> ctx.getString(R.string.call_declined)
                else -> ctx.getString(R.string.call_other)
            }
            val time = DateFormat.format("dd.MM HH:mm", Date(log.startDate * 1000))
            h.title.text = who
            h.sub.text = "$time · $status"
        }
    }
}
