package com.custom.jarvis

import android.app.*
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import androidx.core.app.NotificationCompat
import kotlinx.coroutines.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.*
import java.util.concurrent.TimeUnit

class WakeWordService : Service(), TextToSpeech.OnInitListener {

    companion object {
        const val CHANNEL_ID = "jarvis_bg_channel"
        const val ACTION_USER_TEXT = "com.custom.jarvis.USER_TEXT"
        const val ACTION_ASSISTANT_REPLY = "com.custom.jarvis.ASSISTANT_REPLY"
        var isRunning = false
    }

    private var speechRecognizer: SpeechRecognizer? = null
    private var tts: TextToSpeech? = null
    private val mainHandler = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    private var isAwaitingCommand = false

    private val client = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .build()

    override fun onCreate() {
        super.onCreate()
        isRunning = true
        createNotificationChannel()
        startForeground(1001, buildNotification("Ожидаю команду «Джарвис»..."))
        tts = TextToSpeech(this, this)
        initRecognizer()
        startListeningLoop()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            tts?.language = Locale("ru", "RU")
            tts?.setPitch(0.85f)
            tts?.setSpeechRate(1.05f)
        }
    }

    private fun initRecognizer() {
        mainHandler.post {
            speechRecognizer?.destroy()
            if (!SpeechRecognizer.isRecognitionAvailable(this)) return@post
            speechRecognizer = SpeechRecognizer.createSpeechRecognizer(this).apply {
                setRecognitionListener(object : RecognitionListener {
                    override fun onReadyForSpeech(params: Bundle?) {}
                    override fun onBeginningOfSpeech() {}
                    override fun onRmsChanged(rmsdB: Float) {}
                    override fun onBufferReceived(buffer: ByteArray?) {}
                    override fun onEndOfSpeech() {}
                    override fun onPartialResults(partialResults: Bundle?) {}
                    override fun onEvent(eventType: Int, params: Bundle?) {}

                    override fun onError(error: Int) {
                        scheduleNextListen(600L)
                    }

                    override fun onResults(results: Bundle?) {
                        val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        val text = matches?.firstOrNull()?.trim() ?: ""
                        if (text.isNotEmpty()) {
                            processHeardPhrase(text)
                        } else {
                            scheduleNextListen(400L)
                        }
                    }
                })
            }
        }
    }
private fun startListeningLoop() {
        mainHandler.post {
            try {
                val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ru-RU")
                    putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                }
                speechRecognizer?.startListening(intent)
            } catch (e: Exception) {
                scheduleNextListen(1500L)
            }
        }
    }

    private fun scheduleNextListen(delayMs: Long) {
        mainHandler.removeCallbacksAndMessages(null)
        mainHandler.postDelayed({ startListeningLoop() }, delayMs)
    }

    private fun processHeardPhrase(rawText: String) {
        val prefs = getSharedPreferences("jarvis_prefs", Context.MODE_PRIVATE)
        val wakeWord = (prefs.getString("wake_word", "джарвис") ?: "джарвис").lowercase().trim()
        val lower = rawText.lowercase()

        if (isAwaitingCommand) {
            isAwaitingCommand = false
            updateNotification("Выполняю: $rawText")
            executeFullRequest(rawText)
            return
        }

        if (lower.contains(wakeWord)) {
            val cleaned = lower.replace(wakeWord, "").trim(' ', ',', '.', '!', '?')
            if (cleaned.isEmpty()) {
                isAwaitingCommand = true
                updateNotification("Слушаю команду, Сэр...")
                speakAndResume("Да, Сэр?")
            } else {
                updateNotification("Выполняю: $cleaned")
                executeFullRequest(cleaned)
            }
        } else {
            scheduleNextListen(300L)
        }
    }

    private fun executeFullRequest(query: String) {
        sendBroadcast(Intent(ACTION_USER_TEXT).putExtra("text", query))

        val prefs = getSharedPreferences("jarvis_prefs", Context.MODE_PRIVATE)
        val accountId = prefs.getString("cf_account_id", "") ?: ""
        val apiToken = prefs.getString("cf_api_token", "") ?: ""
        val model = prefs.getString("cf_model", "@cf/meta/llama-3.3-70b-instruct-fp8-fast")
            ?: "@cf/meta/llama-3.3-70b-instruct-fp8-fast"

        if (accountId.isEmpty() || apiToken.isEmpty()) {
            val msg = "Сэр, укажите ключи Cloudflare в настройках приложения."
            sendBroadcast(Intent(ACTION_ASSISTANT_REPLY).putExtra("text", msg))
            speakAndResume(msg)
            return
        }

        scope.launch {
            val reply = withContext(Dispatchers.IO) {
                BrainClient.askAndAct(this@WakeWordService, accountId, apiToken, model, query)
            }
            sendBroadcast(Intent(ACTION_ASSISTANT_REPLY).putExtra("text", reply))
            updateNotification("Ожидаю команду «Джарвис»...")
            speakAndResume(reply)
        }
    }

    private fun speakAndResume(text: String) {
        val prefs = getSharedPreferences("jarvis_prefs", Context.MODE_PRIVATE)
        val voiceOn = prefs.getBoolean("voice_enabled", true)
        if (!voiceOn) {
            scheduleNextListen(500L)
            return
        }
        val clean = text.replace("*", "").replace("#", "")
        tts?.speak(clean, TextToSpeech.QUEUE_FLUSH, null, "bg_reply")
        val estimatedMs = (clean.length * 65L).coerceIn(1500L, 12000L)
        scheduleNextListen(estimatedMs)
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Фоновая служба J.A.R.V.I.S.",
                NotificationManager.IMPORTANCE_LOW
            )
            val nm = getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(status: String): Notification {
        val openIntent = Intent(this, MainActivity::class.java)
        val pending = PendingIntent.getActivity(
            this, 0, openIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("J.A.R.V.I.S. Активен")
            .setContentText(status)
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentIntent(pending)
            .setOngoing(true)
            .build()
    }

    private fun updateNotification(status: String) {
        val nm = getSystemService(NotificationManager::class.java)
        nm.notify(1001, buildNotification(status))
    }

    override fun onDestroy() {
        isRunning = false
        mainHandler.removeCallbacksAndMessages(null)
        speechRecognizer?.destroy()
        tts?.shutdown()
        scope.cancel()
        super.onDestroy()
    }
}   
