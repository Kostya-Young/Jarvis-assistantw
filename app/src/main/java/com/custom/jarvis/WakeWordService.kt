package com.custom.jarvis

import android.app.*
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Environment
import android.os.IBinder
import androidx.core.app.NotificationCompat
import kotlinx.coroutines.*
import org.json.JSONObject
import org.vosk.Model
import org.vosk.Recognizer
import org.vosk.android.RecognitionListener
import org.vosk.android.SpeechService
import java.io.File

class WakeWordService : Service(), RecognitionListener {

    companion object {
        const val CHANNEL_ID = "jarvis_bg_channel"
        const val ACTION_USER_TEXT = "com.custom.jarvis.USER_TEXT"
        const val ACTION_ASSISTANT_REPLY = "com.custom.jarvis.ASSISTANT_REPLY"
        var isRunning = false
    }

    private var voskModel: Model? = null
    private var speechService: SpeechService? = null
    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    private var isAwaitingCommand = false

    override fun onCreate() {
        super.onCreate()
        isRunning = true
        VoiceManager.init(this)
        createNotificationChannel()
        startForeground(1001, buildNotification("Инициализация офлайн-слуха..."))
        startOfflineVosk()
    }

    private fun startOfflineVosk() {
        scope.launch(Dispatchers.IO) {
            val modelDir = File(Environment.getExternalStorageDirectory(), "JarvisModel")
            if (!modelDir.exists() || modelDir.listFiles().isNullOrEmpty()) {
                JarvisLogger.log(
                    this@WakeWordService,
                    "BG",
                    "Папка /sdcard/JarvisModel пуста! Скачайте vosk-model-small-ru-0.22 и распакуйте её содержимое в /sdcard/JarvisModel для бесшумного фонового слуха без пиканья."
                )
                updateNotification("Нет офлайн-модели в /sdcard/JarvisModel")
                return@launch
            }

            try {
                val model = Model(modelDir.absolutePath)
                voskModel = model
                val rec = Recognizer(model, 16000.0f)
                val svc = SpeechService(rec, 16000.0f)
                speechService = svc
                svc.startListening(this@WakeWordService)
                JarvisLogger.log(this@WakeWordService, "BG", "Бесшумный офлайн-слух Vosk активен. Жду слово активации.")
                updateNotification("Бесшумно жду слово «Джарвис»...")
            } catch (e: Exception) {
                JarvisLogger.log(this@WakeWordService, "ERROR", "Ошибка запуска Vosk: ${e.localizedMessage}")
                updateNotification("Ошибка офлайн-модели Vosk")
            }
        }
    }

    override fun onPartialResult(hypothesis: String?) {
        // Не реагируем на обрывки фраз, ждём законченную фразу
    }

    override fun onResult(hypothesis: String?) {
        if (hypothesis.isNullOrBlank()) return
        val text = try {
            JSONObject(hypothesis).optString("text", "").trim()
        } catch (_: Exception) {
            ""
        }
        if (text.isEmpty()) return
        processHeardPhrase(text)
    }

    override fun onFinalResult(hypothesis: String?) {
        onResult(hypothesis)
    }

    override fun onError(exception: Exception?) {
        JarvisLogger.log(this, "BG", "Сбой потока распознавания: ${exception?.localizedMessage}")
    }

    override fun onTimeout() {}

    private fun processHeardPhrase(rawText: String) {
        val prefs = getSharedPreferences("jarvis_prefs", Context.MODE_PRIVATE)
        val wakeWord = (prefs.getString("wake_word", "джарвис") ?: "джарвис").lowercase().trim()
        val lower = rawText.lowercase()

        if (isAwaitingCommand) {
            isAwaitingCommand = false
            JarvisLogger.log(this, "BG", "Команда: $rawText")
            updateNotification("Выполняю: $rawText")
            executeFullRequest(rawText)
            return
        }

        // Строгая проверка: срабатываем ТОЛЬКО если в фразе есть слово активации
        if (lower.contains(wakeWord)) {
            val cleaned = lower.replace(wakeWord, "").trim(' ', ',', '.', '!', '?')
            if (cleaned.isEmpty()) {
                isAwaitingCommand = true
                JarvisLogger.log(this, "BG", "Слово «$wakeWord» распознано")
                updateNotification("Слушаю команду, Сэр...")
                VoiceManager.speak(this, "Да, Сэр?", "hello")
            } else {
                JarvisLogger.log(this, "BG", "Команда: $cleaned")
                updateNotification("Выполняю: $cleaned")
                executeFullRequest(cleaned)
            }
        }
    }

    private fun executeFullRequest(query: String) {
        sendBroadcast(Intent(ACTION_USER_TEXT).putExtra("text", query))
        scope.launch {
            val reply = withContext(Dispatchers.IO) {
                BrainClient.processRequest(this@WakeWordService, query)
            }
            sendBroadcast(Intent(ACTION_ASSISTANT_REPLY).putExtra("text", reply))
            updateNotification("Бесшумно жду слово «Джарвис»...")
            VoiceManager.speak(this@WakeWordService, reply, "done")
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int = START_STICKY

    override fun onBind(intent: Intent?): IBinder? = null

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(CHANNEL_ID, "Фоновая служба J.A.R.V.I.S.", NotificationManager.IMPORTANCE_LOW)
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    private fun buildNotification(status: String): Notification {
        val pending = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("J.A.R.V.I.S. (Офлайн-слух)")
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
        speechService?.stop()
        speechService?.shutdown()
        voskModel?.close()
        scope.cancel()
        JarvisLogger.log(this, "BG", "Фоновая служба остановлена")
        super.onDestroy()
    }
}
