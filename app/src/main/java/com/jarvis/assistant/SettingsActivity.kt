package com.jarvis.assistant

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.widget.Button
import android.widget.EditText
import android.widget.RadioGroup
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.SwitchCompat
import androidx.core.content.ContextCompat

class SettingsActivity : AppCompatActivity() {

    private lateinit var statusOverlay: TextView
    private lateinit var statusAccessibility: TextView
    private lateinit var aiKey: EditText
    private lateinit var aiModel: EditText
    private lateinit var aiKeyHelp: TextView

    // Nilai kunci/model per penyedia disimpan sementara supaya tidak hilang saat berganti pilihan.
    private var provider = Prefs.PROVIDER_CLAUDE
    private val keys = mutableMapOf<String, String>()
    private val models = mutableMapOf<String, String>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_settings)

        val accessKey = findViewById<EditText>(R.id.setAccessKey)
        val oldPassword = findViewById<EditText>(R.id.setOldPassword)
        val password = findViewById<EditText>(R.id.setPassword)
        val password2 = findViewById<EditText>(R.id.setPassword2)
        val swLock = findViewById<SwitchCompat>(R.id.swLockUi)
        val swBio = findViewById<SwitchCompat>(R.id.swBiometric)
        val swChat = findViewById<SwitchCompat>(R.id.swChat)
        val rgProvider = findViewById<RadioGroup>(R.id.rgProvider)
        statusOverlay = findViewById(R.id.statusOverlay)
        statusAccessibility = findViewById(R.id.statusAccessibility)
        aiKey = findViewById(R.id.setAiKey)
        aiModel = findViewById(R.id.setAiModel)
        aiKeyHelp = findViewById(R.id.aiKeyHelp)

        accessKey.setText(Prefs.accessKey(this))
        swLock.isChecked = Prefs.lockUiEnabled(this)
        swBio.isChecked = Prefs.biometricEnabled(this)
        swChat.isChecked = Prefs.chatEnabled(this)

        provider = Prefs.aiProvider(this)
        for (p in listOf(Prefs.PROVIDER_CLAUDE, Prefs.PROVIDER_GEMINI)) {
            keys[p] = Prefs.aiKey(this, p)
            models[p] = Prefs.aiModel(this, p)
        }
        rgProvider.check(if (provider == Prefs.PROVIDER_GEMINI) R.id.rbGemini else R.id.rbClaude)
        bindProvider()
        rgProvider.setOnCheckedChangeListener { _, id ->
            stashProvider()
            provider = if (id == R.id.rbGemini) Prefs.PROVIDER_GEMINI else Prefs.PROVIDER_CLAUDE
            bindProvider()
        }

        findViewById<Button>(R.id.btnOverlay).setOnClickListener {
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
        }
        findViewById<Button>(R.id.btnAccessibility).setOnClickListener {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }

        findViewById<Button>(R.id.btnSave).setOnClickListener {
            stashProvider()

            if (swChat.isChecked && keys[provider].orEmpty().isBlank()) {
                aiKey.error = getString(R.string.ai_key_required)
                aiKey.requestFocus()
                return@setOnClickListener
            }

            val newPw = password.text.toString()
            if (newPw.isNotEmpty()) {
                if (SecurityManager.hasPassword(this) &&
                    !SecurityManager.verifyPassword(this, oldPassword.text.toString())
                ) {
                    oldPassword.error = getString(R.string.old_password_wrong)
                    oldPassword.requestFocus()
                    return@setOnClickListener
                }
                if (newPw.length < 6) {
                    password.error = getString(R.string.password_short)
                    password.requestFocus()
                    return@setOnClickListener
                }
                if (newPw != password2.text.toString()) {
                    password2.error = getString(R.string.password_mismatch)
                    password2.requestFocus()
                    return@setOnClickListener
                }
                SecurityManager.setPassword(this, newPw)
            }
            if (swLock.isChecked && !SecurityManager.hasPassword(this)) {
                swLock.isChecked = false
                password.error = getString(R.string.set_password_first)
                password.requestFocus()
                return@setOnClickListener
            }

            Prefs.setAccessKey(this, accessKey.text.toString())
            Prefs.setLockUiEnabled(this, swLock.isChecked)
            Prefs.setBiometricEnabled(this, swBio.isChecked)
            Prefs.setChatEnabled(this, swChat.isChecked)
            Prefs.setAiProvider(this, provider)
            for (p in listOf(Prefs.PROVIDER_CLAUDE, Prefs.PROVIDER_GEMINI)) {
                Prefs.setAiKey(this, p, keys[p].orEmpty())
                Prefs.setAiModel(this, p, models[p].orEmpty())
            }
            AiClient.resetConversation()
            toast(getString(R.string.settings_saved))
            finish()
        }
    }

    override fun onResume() {
        super.onResume()
        showStatus(statusOverlay, Settings.canDrawOverlays(this))
        showStatus(statusAccessibility, JarvisAccessibilityService.instance != null)
    }

    private fun stashProvider() {
        keys[provider] = aiKey.text.toString().trim()
        models[provider] = aiModel.text.toString().trim()
    }

    private fun bindProvider() {
        aiKey.setText(keys[provider].orEmpty())
        aiKey.error = null
        aiModel.setText(models[provider].orEmpty())
        aiModel.hint = AiClient.defaultModel(provider)
        aiKeyHelp.setText(
            if (provider == Prefs.PROVIDER_GEMINI) R.string.help_key_gemini else R.string.help_key_claude
        )
    }

    /** Status izin ditulis dengan teks ("✓ Aktif" / "Belum aktif"), bukan hanya warna. */
    private fun showStatus(view: TextView, on: Boolean) {
        view.text = getString(if (on) R.string.perm_on else R.string.perm_off)
        view.setTextColor(
            ContextCompat.getColor(this, if (on) R.color.jarvis_success else R.color.jarvis_text_muted)
        )
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_LONG).show()
}
