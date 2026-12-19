package com.jarvis.assistant

import android.content.Context
import android.content.Intent
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Perintah bawaan (buka/tutup aplikasi, jam). Jika ucapan bukan perintah bawaan,
 * [tryHandle] mengembalikan null dan Jarvis meneruskannya ke mode ngobrol (AI).
 */
object CommandProcessor {

    private val openWords = listOf("buka", "open", "jalankan")
    private val closeWords = listOf("tutup", "close")
    private val endPhrases = setOf(
        "sudah", "udah", "cukup", "sudah cukup", "udah cukup", "selesai", "stop",
        "terima kasih", "terima kasih banyak", "makasih", "thanks", "thank you", "tidak ada"
    )

    private fun normalize(raw: String): String {
        var t = raw.lowercase(Locale.getDefault())
            .replace(Regex("[^\\p{L}\\p{N} ]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
        if (t.startsWith("jarvis ")) t = t.removePrefix("jarvis ").trim() else if (t == "jarvis") t = ""
        if (t.endsWith(" jarvis")) t = t.removeSuffix(" jarvis").trim()
        return t
    }

    /** True jika pengguna mengakhiri obrolan ("sudah", "cukup", "terima kasih", ...). */
    fun isEnd(raw: String): Boolean = normalize(raw) in endPhrases

    /** Mengembalikan kalimat balasan, atau null jika bukan perintah bawaan. */
    fun tryHandle(ctx: Context, raw: String): String? {
        val text = normalize(raw)
        if (text.isEmpty()) return null

        for (w in openWords) {
            if (text.startsWith("$w ")) return open(ctx, text.removePrefix("$w ").trim())
        }
        for (w in closeWords) {
            if (text.startsWith("$w ")) return close(ctx, text.removePrefix("$w ").trim())
        }
        if (text.contains("jam berapa") || text.contains("what time")) {
            return "Sekarang pukul " + SimpleDateFormat("HH.mm", Locale("id", "ID")).format(Date())
        }
        return null
    }

    private fun findApp(ctx: Context, name: String): AppEntry? {
        val n = name.lowercase().trim()
        if (n.isEmpty()) return null
        val apps = Prefs.apps(ctx)
        return apps.firstOrNull { it.label.lowercase() == n }
            ?: apps.firstOrNull { it.label.lowercase().contains(n) || n.contains(it.label.lowercase()) }
    }

    private fun open(ctx: Context, name: String): String {
        val app = findApp(ctx, name) ?: return "Aplikasi $name belum ada di daftar saya."
        val needVerify = app.locked && SecurityManager.hasPassword(ctx)
        val intent: Intent? = if (needVerify) {
            Intent(ctx, LockActivity::class.java).putExtra(LockActivity.EXTRA_TARGET, app.pkg)
        } else {
            ctx.packageManager.getLaunchIntentForPackage(app.pkg)
        }
        if (intent == null) return "Aplikasi ${app.label} tidak bisa dibuka."
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        ctx.startActivity(intent)
        return if (needVerify) "Verifikasi dulu untuk membuka ${app.label}." else "Membuka ${app.label}."
    }

    private fun close(ctx: Context, name: String): String {
        val app = findApp(ctx, name) ?: return "Aplikasi $name belum ada di daftar saya."
        val svc = JarvisAccessibilityService.instance
            ?: return "Aktifkan layanan aksesibilitas Jarvis dulu di pengaturan."
        svc.goHome()
        return "Menutup ${app.label}, kembali ke beranda."
    }
}
