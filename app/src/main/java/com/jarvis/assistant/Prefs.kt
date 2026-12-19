package com.jarvis.assistant

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** Aplikasi yang ditambahkan manual lewat UI. [locked] = butuh verifikasi sebelum dibuka lewat Jarvis. */
data class AppEntry(val label: String, val pkg: String, val locked: Boolean)

object Prefs {
    const val PROVIDER_CLAUDE = "claude"
    const val PROVIDER_GEMINI = "gemini"

    private fun sp(c: Context) = c.getSharedPreferences("jarvis_prefs", Context.MODE_PRIVATE)

    fun accessKey(c: Context): String = sp(c).getString("access_key", "") ?: ""
    fun setAccessKey(c: Context, v: String) = sp(c).edit().putString("access_key", v.trim()).apply()

    /** Kunci layar utama aplikasi Jarvis dengan password / biometrik. */
    fun lockUiEnabled(c: Context): Boolean = sp(c).getBoolean("lock_ui", false)
    fun setLockUiEnabled(c: Context, v: Boolean) = sp(c).edit().putBoolean("lock_ui", v).apply()

    fun biometricEnabled(c: Context): Boolean = sp(c).getBoolean("biometric", true)
    fun setBiometricEnabled(c: Context, v: Boolean) = sp(c).edit().putBoolean("biometric", v).apply()

    // ---- Mode ngobrol (otak AI) ----
    fun chatEnabled(c: Context): Boolean = sp(c).getBoolean("chat_enabled", false)
    fun setChatEnabled(c: Context, v: Boolean) = sp(c).edit().putBoolean("chat_enabled", v).apply()

    fun aiProvider(c: Context): String = sp(c).getString("ai_provider", PROVIDER_CLAUDE) ?: PROVIDER_CLAUDE
    fun setAiProvider(c: Context, v: String) = sp(c).edit().putString("ai_provider", v).apply()

    fun aiKey(c: Context, provider: String): String = sp(c).getString("ai_key_$provider", "") ?: ""
    fun setAiKey(c: Context, provider: String, v: String) =
        sp(c).edit().putString("ai_key_$provider", v.trim()).apply()

    fun aiModel(c: Context, provider: String): String = sp(c).getString("ai_model_$provider", "") ?: ""
    fun setAiModel(c: Context, provider: String, v: String) =
        sp(c).edit().putString("ai_model_$provider", v.trim()).apply()

    // ---- Daftar aplikasi ----
    fun apps(c: Context): MutableList<AppEntry> {
        val raw = sp(c).getString("apps", "[]") ?: "[]"
        val arr = JSONArray(raw)
        val list = mutableListOf<AppEntry>()
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            list.add(AppEntry(o.getString("label"), o.getString("pkg"), o.optBoolean("locked", false)))
        }
        return list
    }

    fun saveApps(c: Context, list: List<AppEntry>) {
        val arr = JSONArray()
        list.forEach {
            arr.put(JSONObject().put("label", it.label).put("pkg", it.pkg).put("locked", it.locked))
        }
        sp(c).edit().putString("apps", arr.toString()).apply()
    }
}
