package com.clicksip.app

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.clicksip.app.databinding.ActivitySetupBinding

/** First screen: the user types in the account. */
class SetupActivity : AppCompatActivity() {
    private lateinit var b: ActivitySetupBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        b = ActivitySetupBinding.inflate(layoutInflater)
        setContentView(b.root)

        // Opened from a clicksip:// link
        intent?.data?.toString()?.let { Provisioning.fromQr(it) }?.let { save(it); return }

        b.saveButton.setOnClickListener {
            val server = b.server.text.toString().trim()
            val user = b.user.text.toString().trim()
            val pass = b.password.text.toString()
            if (server.isEmpty() || user.isEmpty() || pass.isEmpty()) {
                Toast.makeText(this, R.string.fill_all, Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            // Server may be written as "host" or "host:port"
            val host = server.substringBefore(":")
            val port = server.substringAfter(":", "").toIntOrNull() ?: 5060
            save(Provisioning(host, port, "udp", user, pass, user))
        }
    }

    private fun save(p: Provisioning) {
        Settings(this).account = p
        LinphoneManager.start(this)
        LinphoneManager.configureAccount(p)
        PushRegistration.refresh(this)
        KeepAliveService.start(this)
        startActivity(Intent(this, MainActivity::class.java))
        finish()
    }
}
