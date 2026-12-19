package com.jarvis.assistant

import ai.picovoice.porcupine.Porcupine
import ai.picovoice.porcupine.PorcupineException
import ai.picovoice.porcupine.PorcupineManager
import ai.picovoice.porcupine.PorcupineManagerCallback
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.widget.Toast
import androidx.core.app.NotificationCompat

/**
 * Service latar depan yang hanya mendengarkan kata kunci "Jarvis" (offline, via Porcupine).
 * Setelah kata kunci terdeteksi: tampil overlay -> dengar -> perintah bawaan atau jawaban AI -> ucapkan.
 * Di mode ngobrol, Jarvis menunggu pertanyaan lanjutan sampai pengguna diam atau berkata "sudah".
 */
class JarvisService : Service() {

    companion object {
        @Volatile
        var running = false
        const val CHANNEL = "jarvis_channel"
        const val ACTION_STOP = "com.jarvis.assistant.STOP"
        private const val MAX_TURNS = 8
    }

    private val handler = Handler(Looper.getMainLooper())
    private var porcupine: PorcupineManager? = null
    private var recognizer: SpeechRecognizer? = null
    private lateinit var tts: TtsManager
    private lateinit var overlay: OverlayView

    private var turns = 0
    private var ending = false
    private var aiToken = 0

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        tts = TtsManager(this)
        overlay = OverlayView(this)
        val channel = NotificationChannel(CHANNEL, "Jarvis", NotificationManager.IMPORTANCE_LOW)
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(1, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
        } else {
            startForeground(1, notification)
        }
        running = true
        startWakeWord()
        return START_STICKY
    }

    private fun buildNotification() = run {
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
        )
        val stop = PendingIntent.getService(
            this, 1, Intent(this, JarvisService::class.java).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE
        )
        NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle("Jarvis aktif")
            .setContentText("Menunggu kata kunci \"Jarvis\"")
            .setOngoing(true)
            .setContentIntent(open)
            .addAction(0, "Matikan", stop)
            .build()
    }

    private fun startWakeWord() {
        porcupine?.let {
            try {
                it.start()
            } catch (_: PorcupineException) {
            }
            return
        }
        val key = Prefs.accessKey(this)
        if (key.isBlank()) {
            Toast.makeText(this, R.string.access_key_needed, Toast.LENGTH_LONG).show()
            stopSelf()
            return
        }
        try {
            porcupine = PorcupineManager.Builder()
                .setAccessKey(key)
                .setKeyword(Porcupine.BuiltInKeyword.JARVIS)
                .build(this, PorcupineManagerCallback { handler.post { onWakeWord() } })
            porcupine?.start()
        } catch (e: PorcupineException) {
            Toast.makeText(this, "Porcupine: ${e.message}", Toast.LENGTH_LONG).show()
            stopSelf()
        }
    }

    private fun onWakeWord() {
        try {
            porcupine?.stop()
        } catch (_: PorcupineException) {
        }
        ending = false
        turns = 0
        overlay.show(getString(R.string.overlay_listening))
        tts.speak("Ya?") { handler.post { listen() } }
    }

    private fun listen() {
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            finishCycle(getString(R.string.speech_unavailable), 2500)
            return
        }
        recognizer?.destroy()
        val r = SpeechRecognizer.createSpeechRecognizer(this)
        recognizer = r
        r.setRecognitionListener(object : RecognitionListener {
            override fun onResults(results: Bundle?) {
                val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull().orEmpty()
                handleSpeech(text)
            }

            override fun onError(error: Int) {
                finishCycle(null)
            }

            override fun onPartialResults(partialResults: Bundle?) {
                val t = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                if (!t.isNullOrBlank()) overlay.show("“$t”")
            }

            override fun onReadyForSpeech(params: Bundle?) {
                overlay.show(getString(R.string.overlay_listening_short))
            }

            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onEvent(eventType: Int, params: Bundle?) {}
        })
        val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "id-ID")
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        }
        r.startListening(i)
    }

    /** Urutan: akhiri obrolan -> perintah bawaan -> jawaban AI -> pesan "belum mengerti". */
    private fun handleSpeech(text: String) {
        if (text.isBlank()) {
            finishCycle(null)
            return
        }
        turns++
        if (CommandProcessor.isEnd(text)) {
            reply(getString(R.string.reply_welcome), false)
            return
        }
        val local = CommandProcessor.tryHandle(this, text)
        if (local != null) {
            reply(local, false)
            return
        }
        if (AiClient.isConfigured(this)) {
            askAi(text)
            return
        }
        reply(getString(R.string.cmd_unknown), false)
    }

    private fun reply(text: String, continueTalking: Boolean) {
        overlay.show(text)
        tts.speak(text) {
            handler.post {
                if (continueTalking && running && turns < MAX_TURNS) listen() else finishCycle(null)
            }
        }
    }

    private fun askAi(text: String) {
        overlay.show(getString(R.string.overlay_thinking))
        val token = ++aiToken
        val appCtx = applicationContext
        Thread {
            val result = runCatching { AiClient.ask(appCtx, text) }
            handler.post {
                if (token != aiToken || !running) return@post
                result.fold(
                    onSuccess = { reply(it, true) },
                    onFailure = { e ->
                        val ex = e as? AiException
                            ?: AiException(getString(R.string.ai_generic_error), e.message ?: "Kesalahan")
                        overlay.show(ex.spoken + "\n(" + ex.detail + ")")
                        tts.speak(ex.spoken) { handler.post { finishCycle(null, 4000) } }
                    }
                )
            }
        }.start()
    }

    private fun finishCycle(message: String?, holdMs: Long = 900) {
        if (ending) return
        ending = true
        if (message != null) overlay.show(message)
        handler.postDelayed({
            overlay.hide()
            recognizer?.destroy()
            recognizer = null
            if (running) startWakeWord()
        }, holdMs)
    }

    override fun onDestroy() {
        running = false
        aiToken++
        handler.removeCallbacksAndMessages(null)
        try {
            porcupine?.stop()
            porcupine?.delete()
        } catch (_: Exception) {
        }
        porcupine = null
        recognizer?.destroy()
        recognizer = null
        tts.shutdown()
        overlay.hide()
        super.onDestroy()
    }
}
