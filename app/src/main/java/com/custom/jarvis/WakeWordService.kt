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
import androidx.core.app.NotificationCompat
import kotlinx.coroutines.*

class WakeWordService : Service() {

    companion object {
        const val CHANNEL_ID = "jarvis_bg_channel"
        const val ACTION_USER_TEXT = "com.custom.jarvis.USER_TEXT"
        const val ACTION_ASSISTANT_REPLY = "com.custom.jarvis.ASSISTANT_REPLY"
        var isRunning = false
    }

    private var speechRecognizer: SpeechRecognizer? = null
    private val mainHandler = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    private var isAwaitingCommand = false

    override fun onCreate() {
        super.onCreate()
        isRunning = true
        VoiceManager.init(this)
        createNotificationChannel()
        startForeground(1001, buildNotification("Ожидаю команду «Джарвис»..."))
        JarvisLogger.log(this, "BG", "Фоновая служба 24/7 запущена")
        initRecognizer()
        startListeningLoop()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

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
                        scheduleNextListen(700L)
                    }

                    override fun onResults(results: Bundle?) {
                        val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        val text = matches?.firstOrNull()?.trim() ?: ""
                        if (text.isNotEmpty()) {
                            processHeardPhrase(text)
                        } else {
                            scheduleNextListen(500L)
                        }
                    }
                })
            }
        }
    }

    private fun startListeningLoop() {
        mainHandler.post {
            try {
                VoiceManager.muteSystemBeepTemporarily(this, 400L)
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
            JarvisLogger.log(this, "BG", "Услышана команда после активации: $rawText")
            updateNotification("Выполняю: $rawText")
            executeFullRequest(rawText)
            return
        }

        // Реагируем ТОЛЬКО если прозвучало слово активации (например «джарвис»)
        if (lower.contains(wakeWord)) {
            val cleaned = lower.replace(wakeWord, "").trim(' ', ',', '.', '!', '?')
            if (cleaned.isEmpty()) {
                isAwaitingCommand = true
                JarvisLogger.log(this, "BG", "Активация по слову «$wakeWord»")
                updateNotification("Слушаю команду, Сэр...")
                VoiceManager.speak(this, "Да, Сэр?", "hello")
                scheduleNextListen(1400L)
            } else {
                JarvisLogger.log(this, "BG", "Активация + команда: $cleaned")
                updateNotification("Выполняю: $cleaned")
                executeFullRequest(cleaned)
            }
        } else {
            // Игнорируем постороннюю речь без пиканья
            scheduleNextListen(400L)
        }
    }

    private fun executeFullRequest(query: String) {
        sendBroadcast(Intent(ACTION_USER_TEXT).putExtra("text", query))
        scope.launch {
            val reply = withContext(Dispatchers.IO) {
                BrainClient.processRequest(this@WakeWordService, query)
            }
            sendBroadcast(Intent(ACTION_ASSISTANT_REPLY).putExtra("text", reply))
            updateNotification("Ожидаю команду «Джарвис»...")
            VoiceManager.speak(this@WakeWordService, reply, "done")
            val estimatedMs = (reply.length * 60L).coerceIn(1500L, 12000L)
            scheduleNextListen(estimatedMs)
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Фоновая служба J.A.R.V.I.S.",
                NotificationManager.IMPORTANCE_LOW
            )
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    private fun buildNotification(status: String): Notification {
        val pending = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("J.A.R.V.I.S. Активен")
            .setContentText(status)
            .setSmallIcon(R.drawable.ic_jarvis_launcher)
            .setContentIntent(pending)
            .setOngoing(true)
            .build()
    }

    private fun updateNotification(status: String) {
        getSystemService(NotificationManager::class.java).notify(1001, buildNotification(status))
    }

    override fun onDestroy() {
        isRunning = false
        mainHandler.removeCallbacksAndMessages(null)
        speechRecognizer?.destroy()
        scope.cancel()
        JarvisLogger.log(this, "BG", "Фоновая служба остановлена")
        super.onDestroy()
    }
}
