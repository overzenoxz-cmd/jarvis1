package com.jarvis.assistant

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.UnknownHostException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** [spoken] = kalimat singkat untuk diucapkan, [detail] = pesan teknis untuk ditampilkan. */
class AiException(val spoken: String, val detail: String) : Exception(detail)

/**
 * Klien AI untuk mode ngobrol. Mendukung Claude (Anthropic) dan Gemini (Google) lewat REST,
 * tanpa library tambahan. Panggil [ask] dari thread latar belakang, bukan thread utama.
 */
object AiClient {
    const val DEFAULT_CLAUDE_MODEL = "claude-haiku-5-5"
    const val DEFAULT_GEMINI_MODEL = "gemini-flash-latest"

    private const val MAX_MESSAGES = 12
    private const val IDLE_RESET_MS = 5 * 60 * 1000L

    private class Turn(val role: String, val text: String) // role: "user" atau "assistant"

    private val history = mutableListOf<Turn>()
    private var lastUse = 0L

    fun defaultModel(provider: String) =
        if (provider == Prefs.PROVIDER_GEMINI) DEFAULT_GEMINI_MODEL else DEFAULT_CLAUDE_MODEL

    fun isConfigured(c: Context): Boolean =
        Prefs.chatEnabled(c) && Prefs.aiKey(c, Prefs.aiProvider(c)).isNotBlank()

    @Synchronized
    fun resetConversation() {
        history.clear()
    }

    fun ask(c: Context, userText: String): String {
        val provider = Prefs.aiProvider(c)
        val key = Prefs.aiKey(c, provider)
        if (key.isBlank()) throw AiException("API key belum diisi di pengaturan.", "API key kosong")
        val model = Prefs.aiModel(c, provider).ifBlank { defaultModel(provider) }.removePrefix("models/")

        val msgs = snapshotWith(userText)
        val system = systemPrompt(c)
        val raw = if (provider == Prefs.PROVIDER_GEMINI) {
            callGemini(key, model, system, msgs)
        } else {
            callClaude(key, model, system, msgs)
        }
        val answer = speakable(raw)
        if (answer.isBlank()) throw AiException("Maaf, saya tidak mendapat jawaban.", "Respons kosong dari server")
        remember(userText, answer)
        return answer
    }

    // ---------- Riwayat percakapan (hilang jika diam lebih dari 5 menit) ----------

    @Synchronized
    private fun snapshotWith(userText: String): List<Turn> {
        val now = System.currentTimeMillis()
        if (now - lastUse > IDLE_RESET_MS) history.clear()
        lastUse = now
        return history.toList() + Turn("user", userText)
    }

    @Synchronized
    private fun remember(user: String, reply: String) {
        history.add(Turn("user", user))
        history.add(Turn("assistant", reply))
        while (history.size > MAX_MESSAGES) history.removeAt(0)
        while (history.isNotEmpty() && history[0].role != "user") history.removeAt(0)
        lastUse = System.currentTimeMillis()
    }

    private fun systemPrompt(c: Context): String {
        val now = SimpleDateFormat("EEEE, d MMMM yyyy, HH.mm", Locale("id", "ID")).format(Date())
        val apps = Prefs.apps(c).joinToString(", ") { it.label }.ifBlank { "belum ada" }
        return "Kamu adalah Jarvis, asisten suara pribadi di HP pengguna. " +
            "Jawaban kamu akan diucapkan dengan suara, jadi: jawab dalam bahasa yang dipakai pengguna " +
            "(utamanya bahasa Indonesia), singkat (satu sampai tiga kalimat), santai tapi sopan, " +
            "tanpa markdown, daftar, tabel, tautan, atau emoji. " +
            "Kamu tidak bisa mengontrol HP kecuali pengguna memberi perintah \"Jarvis buka <nama aplikasi>\" " +
            "untuk aplikasi di daftar mereka ($apps). Jangan berpura-pura sudah melakukan tindakan di HP. " +
            "Jika tidak yakin, katakan terus terang dan jangan mengarang. " +
            "Sekarang: $now."
    }

    /** Bersihkan sisa format agar enak diucapkan oleh Text-to-Speech. */
    private fun speakable(s: String): String = s
        .replace(Regex("```[\\s\\S]*?```"), " ")
        .replace(Regex("https?://\\S+"), "")
        .replace(Regex("[*_#`>~|]"), "")
        .replace(Regex("[\\p{So}\\p{Cs}]"), "")
        .replace(Regex("(?m)^\\s*[-•]\\s+"), "")
        .replace(Regex("\\s+"), " ")
        .trim()

    // ---------- Claude (Anthropic) ----------

    private fun callClaude(key: String, model: String, system: String, msgs: List<Turn>): String {
        val arr = JSONArray()
        msgs.forEach { arr.put(JSONObject().put("role", it.role).put("content", it.text)) }
        val body = JSONObject()
            .put("model", model)
            .put("max_tokens", 400)
            .put("system", system)
            .put("messages", arr)
        val resp = post(
            "https://api.anthropic.com/v1/messages",
            body.toString(),
            mapOf("x-api-key" to key, "anthropic-version" to "2023-06-01")
        )
        val content = JSONObject(resp).optJSONArray("content") ?: return ""
        val sb = StringBuilder()
        for (i in 0 until content.length()) {
            val o = content.getJSONObject(i)
            if (o.optString("type") == "text") sb.append(o.optString("text"))
        }
        return sb.toString()
    }

    // ---------- Gemini (Google) ----------

    private fun callGemini(key: String, model: String, system: String, msgs: List<Turn>): String {
        val contents = JSONArray()
        msgs.forEach {
            val role = if (it.role == "assistant") "model" else "user"
            contents.put(
                JSONObject().put("role", role)
                    .put("parts", JSONArray().put(JSONObject().put("text", it.text)))
            )
        }
        val body = JSONObject()
            .put("system_instruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", system))))
            .put("contents", contents)
            .put("generationConfig", JSONObject().put("maxOutputTokens", 1024))
        val resp = post(
            "https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent",
            body.toString(),
            mapOf("x-goog-api-key" to key)
        )
        val cands = JSONObject(resp).optJSONArray("candidates") ?: return ""
        if (cands.length() == 0) return ""
        val parts = cands.getJSONObject(0).optJSONObject("content")?.optJSONArray("parts") ?: return ""
        val sb = StringBuilder()
        for (i in 0 until parts.length()) sb.append(parts.getJSONObject(i).optString("text"))
        return sb.toString()
    }

    // ---------- HTTP ----------

    private fun post(url: String, json: String, headers: Map<String, String>): String {
        val conn = URL(url).openConnection() as HttpURLConnection
        try {
            conn.requestMethod = "POST"
            conn.connectTimeout = 10_000
            conn.readTimeout = 30_000
            conn.doOutput = true
            conn.setRequestProperty("Content-Type", "application/json")
            headers.forEach { (k, v) -> conn.setRequestProperty(k, v) }
            conn.outputStream.use { it.write(json.toByteArray(Charsets.UTF_8)) }

            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
            if (code !in 200..299) throw httpError(code, text)
            return text
        } catch (e: AiException) {
            throw e
        } catch (e: UnknownHostException) {
            throw AiException("Tidak ada koneksi internet.", "Tidak bisa menjangkau server")
        } catch (e: SocketTimeoutException) {
            throw AiException("Server terlalu lama menjawab.", "Timeout")
        } catch (e: IOException) {
            throw AiException("Gagal terhubung ke server.", e.message ?: "Kesalahan jaringan")
        } finally {
            conn.disconnect()
        }
    }

    private fun httpError(code: Int, body: String): AiException {
        val msg = try {
            val o = JSONObject(body)
            o.optJSONObject("error")?.optString("message")?.ifBlank { null } ?: o.optString("message")
        } catch (_: Exception) {
            body
        }
        val spoken = when (code) {
            400 -> "Permintaan ditolak oleh server."
            401, 403 -> "API key ditolak. Periksa kunci di pengaturan."
            404 -> "Model tidak ditemukan. Periksa nama model di pengaturan."
            429 -> "Kuota atau batas permintaan terlampaui. Coba lagi nanti."
            in 500..599 -> "Server AI sedang bermasalah."
            else -> "Terjadi kesalahan dari server."
        }
        return AiException(spoken, "HTTP $code: ${msg.take(160)}")
    }
}
