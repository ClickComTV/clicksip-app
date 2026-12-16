package com.clicksip.app

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.clicksip.app.databinding.ActivitySetupBinding
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions

/** First screen: scan the QR from the administrator, or type the account in. */
class SetupActivity : AppCompatActivity() {
    private lateinit var b: ActivitySetupBinding

    private val scan = registerForActivityResult(ScanContract()) { r ->
        val text = r.contents ?: return@registerForActivityResult
        val p = Provisioning.fromQr(text)
        if (p == null) Toast.makeText(this, R.string.qr_invalid, Toast.LENGTH_LONG).show() else save(p)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        b = ActivitySetupBinding.inflate(layoutInflater)
        setContentView(b.root)

        // Opened from a clicksip:// link
        intent?.data?.toString()?.let { Provisioning.fromQr(it) }?.let { save(it); return }

        b.scanButton.setOnClickListener {
            scan.launch(ScanOptions().setPrompt(getString(R.string.scan_prompt)).setBeepEnabled(false).setOrientationLocked(false))
        }
        b.saveButton.setOnClickListener {
            val server = b.server.text.toString().trim()
            val user = b.user.text.toString().trim()
            val pass = b.password.text.toString()
            if (server.isEmpty() || user.isEmpty() || pass.isEmpty()) {
                Toast.makeText(this, R.string.fill_all, Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            val transport = when (b.transport.checkedRadioButtonId) {
                R.id.tls -> "tls"
                R.id.tcp -> "tcp"
                else -> "udp"
            }
            val port = b.port.text.toString().toIntOrNull() ?: if (transport == "tls") 5061 else 5060
            save(Provisioning(server, port, transport, user, pass, user))
        }
    }

    private fun save(p: Provisioning) {
        Settings(this).account = p
        LinphoneManager.start(this)
        LinphoneManager.configureAccount(p)
        PushRegistration.refresh(this)
        startActivity(Intent(this, MainActivity::class.java))
        finish()
    }
}
