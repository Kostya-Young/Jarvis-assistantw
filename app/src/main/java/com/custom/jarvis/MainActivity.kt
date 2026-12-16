package com.custom.jarvis

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.text.InputType
import android.view.Gravity
import android.view.ViewGroup
import android.widget.*
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.*
import java.util.concurrent.TimeUnit

class MainActivity : AppCompatActivity(), TextToSpeech.OnInitListener {

    private lateinit var chatContainer: LinearLayout
    private lateinit var scrollView: ScrollView
    private lateinit var inputField: EditText
    private lateinit var micButton: Button
    private lateinit var statusText: TextView

    private var tts: TextToSpeech? = null
    private var speechRecognizer: SpeechRecognizer? = null
    private var isListening = false
    private var voiceOutputEnabled = true

    private val client = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .build()

    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        tts = TextToSpeech(this, this)
        setupUI()
        checkAudioPermission()
        initSpeechRecognizer()

        addMessage("J.A.R.V.I.S.", "Системы онлайн, Сэр. Нажмите на шестерёнку вверху, чтобы указать ваши ключи Cloudflare AI, или задайте вопрос.", false)
    }

    private fun setupUI() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#0A0E14"))
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }

        val topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundColor(Color.parseColor("#111822"))
            setPadding(36, 36, 36, 36)
            gravity = Gravity.CENTER_VERTICAL
        }

        val titleBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }

        val title = TextView(this).apply {
            text = "J.A.R.V.I.S."
            setTextColor(Color.parseColor("#00E5FF"))
            textSize = 20f
            setTypeface(null, Typeface.BOLD)
        }

        statusText = TextView(this).apply {
            text = "● Готов к работе"
            setTextColor(Color.parseColor("#4CAF50"))
            textSize = 12f
        }

        titleBox.addView(title)
        titleBox.addView(statusText)

        val muteBtn = Button(this).apply {
            text = "🔊"
            setBackgroundColor(Color.TRANSPARENT)
            setTextColor(Color.WHITE)
            textSize = 18f
            setOnClickListener {
                voiceOutputEnabled = !voiceOutputEnabled
                text = if (voiceOutputEnabled) "🔊" else "🔇"
                if (!voiceOutputEnabled) tts?.stop()
            }
        }

        val settingsBtn = Button(this).apply {
            text = "⚙️"
            setBackgroundColor(Color.TRANSPARENT)
            setTextColor(Color.WHITE)
            textSize = 18f
            setOnClickListener { showSettingsDialog() }
        }

        topBar.addView(titleBox)
        topBar.addView(muteBtn)
        topBar.addView(settingsBtn)
        root.addView(topBar)

        scrollView = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
            setPadding(24, 16, 24, 16)
        }

        chatContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }
        scrollView.addView(chatContainer)
        root.addView(scrollView)

        val bottomBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundColor(Color.parseColor("#111822"))
            setPadding(20, 20, 20, 20)
            gravity = Gravity.CENTER_VERTICAL
        }

        inputField = EditText(this).apply {
            hint = "Введите запрос или нажмите микрофон..."
            setHintTextColor(Color.parseColor("#607D8B"))
            setTextColor(Color.WHITE)
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#1A2332"))
                cornerRadius = 40f
            }
            setPadding(36, 24, 36, 24)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }

        val sendBtn = Button(this).apply {
            text = "➤"
            setTextColor(Color.parseColor("#0A0E14"))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#00E5FF"))
                cornerRadius = 50f
            }
            layoutParams = LinearLayout.LayoutParams(120, 120).apply {
                setMargins(16, 0, 8, 0)
            }
            setOnClickListener {
                val query = inputField.text.toString().trim()
                if (query.isNotEmpty()) {
                    inputField.text.clear()
                    handleUserQuery(query)
                }
            }
        }

        micButton = Button(this).apply {
            text = "🎙️"
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#1E88E5"))
                cornerRadius = 50f
            }
            layoutParams = LinearLayout.LayoutParams(120, 120).apply {
                setMargins(8, 0, 0, 0)
            }
            setOnClickListener { toggleListening() }
        }

        bottomBar.addView(inputField)
        bottomBar.addView(sendBtn)
        bottomBar.addView(micButton)
        root.addView(bottomBar)

        setContentView(root)
    }

    private fun addMessage(sender: String, text: String, isUser: Boolean) {
        val wrapper = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = if (isUser) Gravity.END else Gravity.START
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(0, 12, 0, 12) }
        }

        val bubble = TextView(this).apply {
            this.text = text
            setTextColor(Color.WHITE)
            textSize = 15f
            setPadding(32, 24, 32, 24)
            background = GradientDrawable().apply {
                setColor(if (isUser) Color.parseColor("#1565C0") else Color.parseColor("#16202E"))
                cornerRadius = 32f
                if (!isUser) setStroke(2, Color.parseColor("#00E5FF"))
            }
            maxWidth = (resources.displayMetrics.widthPixels * 0.8).toInt()
        }

        wrapper.addView(bubble)
        chatContainer.addView(wrapper)
        scrollView.post { scrollView.fullScroll(ScrollView.FOCUS_DOWN) }
    }
        private fun handleUserQuery(query: String) {
        addMessage("Вы", query, true)
        statusText.text = "● Думаю..."
        statusText.setTextColor(Color.parseColor("#FFC107"))

        val prefs = getSharedPreferences("jarvis_prefs", Context.MODE_PRIVATE)
        val accountId = prefs.getString("cf_account_id", "") ?: ""
        val apiToken = prefs.getString("cf_api_token", "") ?: ""
        val model = prefs.getString("cf_model", "@cf/meta/llama-3.3-70b-instruct-fp8-fast") ?: "@cf/meta/llama-3.3-70b-instruct-fp8-fast"

        if (accountId.isEmpty() || apiToken.isEmpty()) {
            val warn = "Сэр, сначала укажите Account ID и API Token от Cloudflare в настройках (значок ⚙️ вверху)."
            addMessage("J.A.R.V.I.S.", warn, false)
            speak(warn)
            resetStatus()
            return
        }

        scope.launch {
            val reply = withContext(Dispatchers.IO) {
                askCloudflareAI(accountId, apiToken, model, query)
            }
            addMessage("J.A.R.V.I.S.", reply, false)
            speak(reply)
            resetStatus()
        }
    }

    private fun askCloudflareAI(accountId: String, token: String, model: String, userText: String): String {
        return try {
            val proto = "ht" + "tps://"
            val domain = "api." + "cloudflare" + ".com"
            val url = "$proto$domain/client/v4/accounts/$accountId/ai/run/$model"
            val messages = JSONArray().apply {
                put(JSONObject().apply {
                    put("role", "system")
                    put("content", "Ты — ДЖАРВИС (J.A.R.V.I.S.), персональный ИИ-ассистент из фильма Железный человек. Отвечай на русском языке, обращайся к пользователю «Сэр», говори уверенно, лаконично и по делу, без лишней воды и без смайликов, так как твой текст озвучивается голосом.")
                })
                put(JSONObject().apply {
                    put("role", "user")
                    put("content", userText)
                })
            }

            val bodyJson = JSONObject().apply {
                put("messages", messages)
            }

            val request = Request.Builder()
                .url(url)
                .addHeader("Authorization", "Bearer $token")
                .post(bodyJson.toString().toRequestBody("application/json".toMediaType()))
                .build()

            client.newCall(request).execute().use { response ->
                val raw = response.body?.string() ?: ""
                if (!response.isSuccessful) {
                    return "Ошибка связи с сервером ИИ (${response.code}), Сэр. Проверьте токен или модель."
                }
                val json = JSONObject(raw)
                json.optJSONObject("result")?.optString("response")
                    ?: "Не удалось разобрать ответ нейросети, Сэр."
            }
        } catch (e: Exception) {
            "Сбой соединения, Сэр: ${e.localizedMessage}"
        }
    }

    private fun speak(text: String) {
        if (!voiceOutputEnabled) return
        val cleanText = text.replace("*", "").replace("#", "")
        tts?.speak(cleanText, TextToSpeech.QUEUE_FLUSH, null, "jarvis_reply")
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            tts?.language = Locale("ru", "RU")
            tts?.setPitch(0.85f)
            tts?.setSpeechRate(1.05f)
        }
    }

    private fun initSpeechRecognizer() {
        if (!SpeechRecognizer.isRecognitionAvailable(this)) return
        speechRecognizer = SpeechRecognizer.createSpeechRecognizer(this).apply {
            setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {
                    statusText.text = "● Слушаю вас, Сэр..."
                    statusText.setTextColor(Color.parseColor("#00E5FF"))
                }
                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(rmsdB: Float) {}
                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEndOfSpeech() { isListening = false }
                override fun onError(error: Int) {
                    isListening = false
                    resetStatus()
                }
                override fun onResults(results: Bundle?) {
                    isListening = false
                    val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    val recognized = matches?.firstOrNull()
                    if (!recognized.isNullOrBlank()) {
                        handleUserQuery(recognized)
                    } else {
                        resetStatus()
                    }
                }
                override fun onPartialResults(partialResults: Bundle?) {}
                override fun onEvent(eventType: Int, params: Bundle?) {}
            })
        }
    }

    private fun toggleListening() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            checkAudioPermission()
            return
        }
        if (isListening) {
            speechRecognizer?.stopListening()
            isListening = false
            resetStatus()
        } else {
            tts?.stop()
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ru-RU")
            }
            speechRecognizer?.startListening(intent)
            isListening = true
        }
    }

    private fun resetStatus() {
        statusText.text = "● Готов к работе"
        statusText.setTextColor(Color.parseColor("#4CAF50"))
    }

    private fun showSettingsDialog() {
        val prefs = getSharedPreferences("jarvis_prefs", Context.MODE_PRIVATE)
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 32, 48, 16)
        }

        val idInput = EditText(this).apply {
            hint = "Cloudflare Account ID"
            setText(prefs.getString("cf_account_id", ""))
        }
        val tokenInput = EditText(this).apply {
            hint = "Cloudflare API Token"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            setText(prefs.getString("cf_api_token", ""))
        }
        val modelInput = EditText(this).apply {
            hint = "Модель (например @cf/meta/llama-3.3-70b-instruct-fp8-fast)"
            setText(prefs.getString("cf_model", "@cf/meta/llama-3.3-70b-instruct-fp8-fast"))
        }

        layout.addView(idInput)
        layout.addView(tokenInput)
        layout.addView(modelInput)

        AlertDialog.Builder(this)
            .setTitle("Настройки Cloudflare AI")
            .setView(layout)
            .setPositiveButton("Сохранить") { _, _ ->
                prefs.edit()
                    .putString("cf_account_id", idInput.text.toString().trim())
                    .putString("cf_api_token", tokenInput.text.toString().trim())
                    .putString("cf_model", modelInput.text.toString().trim())
                    .apply()
                Toast.makeText(this, "Ключи сохранены", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Отмена", null)
            .show()
    }

    private fun checkAudioPermission() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.RECORD_AUDIO), 101)
        }
    }

    override fun onDestroy() {
        tts?.shutdown()
        speechRecognizer?.destroy()
        scope.cancel()
        super.onDestroy()
    }
}
