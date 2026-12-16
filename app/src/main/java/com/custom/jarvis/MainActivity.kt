package com.custom.jarvis

import android.Manifest
import android.content.*
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.text.InputType
import android.view.Gravity
import android.view.ViewGroup
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.google.android.material.bottomsheet.BottomSheetDialog
import kotlinx.coroutines.*
import java.util.*

class MainActivity : AppCompatActivity(), TextToSpeech.OnInitListener {

    private lateinit var rootLayout: LinearLayout
    private lateinit var topBar: LinearLayout
    private lateinit var bottomBar: LinearLayout
    private lateinit var reactorView: ReactorView
    private lateinit var chatContainer: LinearLayout
    private lateinit var scrollView: ScrollView
    private lateinit var inputField: EditText
    private lateinit var sendBtn: Button
    private lateinit var micButton: Button
    private lateinit var statusText: TextView
    private lateinit var titleText: TextView

    private var tts: TextToSpeech? = null
    private var speechRecognizer: SpeechRecognizer? = null
    private var isListening = false
    private var voiceOutputEnabled = true
    private var currentTheme = ReactorView.ThemeStyle.ARC_BLUE

    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())

    private val bgReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val txt = intent?.getStringExtra("text") ?: return
            when (intent.action) {
                WakeWordService.ACTION_USER_TEXT -> addMessage("Вы (Голос)", txt, true)
                WakeWordService.ACTION_ASSISTANT_REPLY -> addMessage("J.A.R.V.I.S.", txt, false)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val prefs = getSharedPreferences("jarvis_prefs", Context.MODE_PRIVATE)
        voiceOutputEnabled = prefs.getBoolean("voice_enabled", true)
        val savedThemeIdx = prefs.getInt("theme_index", 0)
        currentTheme = ReactorView.ThemeStyle.values().getOrElse(savedThemeIdx) { ReactorView.ThemeStyle.ARC_BLUE }

        tts = TextToSpeech(this, this)
        setupUI()
        applyTheme(currentTheme)
        checkPermissions()
        initSpeechRecognizer()

        val filter = IntentFilter().apply {
            addAction(WakeWordService.ACTION_USER_TEXT)
            addAction(WakeWordService.ACTION_ASSISTANT_REPLY)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(bgReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            registerReceiver(bgReceiver, filter)
        }

        addMessage(
            "J.A.R.V.I.S.",
            "Все системы в норме, Сэр. Я готов отвечать на вопросы, писать код в файлы и управлять устройством. Откройте ⚙️ для настройки тем, прав и фонового режима.",
            false
        )
    }

    private fun setupUI() {
        rootLayout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }

        topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(36, 28, 28, 28)
            gravity = Gravity.CENTER_VERTICAL
        }

        val titleBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }

        titleText = TextView(this).apply {
            text = "J.A.R.V.I.S. // OS"
            textSize = 19f
            setTypeface(null, Typeface.BOLD)
            letterSpacing = 0.08f
        }

        statusText = TextView(this).apply {
            text = "● СИСТЕМА АКТИВНА"
            setTextColor(Color.parseColor("#00E676"))
            textSize = 11f
            letterSpacing = 0.05f
        }

        titleBox.addView(titleText)
        titleBox.addView(statusText)

        val muteBtn = Button(this).apply {
            text = if (voiceOutputEnabled) "🔊" else "🔇"
            setBackgroundColor(Color.TRANSPARENT)
            setTextColor(Color.WHITE)
            textSize = 18f
            layoutParams = LinearLayout.LayoutParams(110, 110)
            setOnClickListener {
                voiceOutputEnabled = !voiceOutputEnabled
                getSharedPreferences("jarvis_prefs", Context.MODE_PRIVATE)
                    .edit().putBoolean("voice_enabled", voiceOutputEnabled).apply()
                text = if (voiceOutputEnabled) "🔊" else "🔇"
                if (!voiceOutputEnabled) tts?.stop()
            }
        }

        val settingsBtn = Button(this).apply {
            text = "⚙️"
            setBackgroundColor(Color.TRANSPARENT)
            setTextColor(Color.WHITE)
            textSize = 18f
            layoutParams = LinearLayout.LayoutParams(110, 110)
            setOnClickListener { showModernSettings() }
        }

        topBar.addView(titleBox)
        topBar.addView(muteBtn)
        topBar.addView(settingsBtn)
        rootLayout.addView(topBar)

        val reactorWrapper = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                340
            )
            setPadding(0, 8, 0, 8)
        }
        reactorView = ReactorView(this).apply {
            layoutParams = FrameLayout.LayoutParams(320, 320, Gravity.CENTER)
        }
        reactorWrapper.addView(reactorView)
        rootLayout.addView(reactorWrapper)

        scrollView = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
            setPadding(28, 8, 28, 16)
        }

        chatContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }
        scrollView.addView(chatContainer)
        rootLayout.addView(scrollView)
    }
private fun applyTheme(theme: ReactorView.ThemeStyle) {
        currentTheme = theme
        reactorView.currentTheme = theme
        rootLayout.setBackgroundColor(theme.bg)
        topBar.setBackgroundColor(theme.card)
        if (::bottomBar.isInitialized) bottomBar.setBackgroundColor(theme.card)
        titleText.setTextColor(theme.primary)
        if (::sendBtn.isInitialized) {
            sendBtn.background = GradientDrawable().apply {
                setColor(theme.primary)
                cornerRadius = 60f
            }
        }
    }

    private fun buildBottomBarIfNeeded() {
        if (::bottomBar.isInitialized) return
        bottomBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(24, 18, 24, 24)
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(currentTheme.card)
        }

        val inputWrapper = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#162030"))
                cornerRadius = 56f
                setStroke(2, Color.parseColor("#263850"))
            }
            setPadding(28, 6, 12, 6)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }

        inputField = EditText(this).apply {
            hint = "Команда или вопрос, Сэр..."
            setHintTextColor(Color.parseColor("#6E85A3"))
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.TRANSPARENT)
            textSize = 15f
            setPadding(8, 20, 8, 20)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }

        micButton = Button(this).apply {
            text = "🎙️"
            setBackgroundColor(Color.TRANSPARENT)
            textSize = 19f
            layoutParams = LinearLayout.LayoutParams(105, 105)
            setOnClickListener { toggleListening() }
        }

        inputWrapper.addView(inputField)
        inputWrapper.addView(micButton)

        sendBtn = Button(this).apply {
            text = "➤"
            setTextColor(Color.BLACK)
            textSize = 18f
            background = GradientDrawable().apply {
                setColor(currentTheme.primary)
                cornerRadius = 60f
            }
            layoutParams = LinearLayout.LayoutParams(118, 118).apply {
                setMargins(16, 0, 0, 0)
            }
            setOnClickListener {
                val query = inputField.text.toString().trim()
                if (query.isNotEmpty()) {
                    inputField.text.clear()
                    handleUserQuery(query)
                }
            }
        }

        bottomBar.addView(inputWrapper)
        bottomBar.addView(sendBtn)
        rootLayout.addView(bottomBar)
        setContentView(rootLayout)
    }

    private fun addMessage(sender: String, text: String, isUser: Boolean) {
        buildBottomBarIfNeeded()
        val wrapper = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = if (isUser) Gravity.END else Gravity.START
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(0, 10, 0, 10) }
        }

        val label = TextView(this).apply {
            this.text = sender.uppercase()
            setTextColor(if (isUser) Color.parseColor("#8FA8C8") else currentTheme.primary)
            textSize = 10f
            letterSpacing = 0.06f
            setPadding(16, 0, 16, 4)
        }

        val bubble = TextView(this).apply {
            this.text = text
            setTextColor(Color.WHITE)
            textSize = 15f
            setLineSpacing(6f, 1.05f)
            setPadding(34, 24, 34, 24)
            background = GradientDrawable().apply {
                if (isUser) {
                    setColor(currentTheme.secondary)
                } else {
                    setColor(currentTheme.card)
                    setStroke(2, currentTheme.primary)
                }
                cornerRadius = 36f
            }
            maxWidth = (resources.displayMetrics.widthPixels * 0.84).toInt()
        }

        wrapper.addView(label)
        wrapper.addView(bubble)
        chatContainer.addView(wrapper)
        scrollView.post { scrollView.fullScroll(ScrollView.FOCUS_DOWN) }
    }

    private fun handleUserQuery(query: String) {
        addMessage("Вы", query, true)
        reactorView.currentState = ReactorView.State.THINKING
        statusText.text = "● ОБРАБОТКА ЗАПРОСА..."
        statusText.setTextColor(Color.parseColor("#FFC107"))

        val prefs = getSharedPreferences("jarvis_prefs", Context.MODE_PRIVATE)
        val accountId = prefs.getString("cf_account_id", "") ?: ""
        val apiToken = prefs.getString("cf_api_token", "") ?: ""
        val model = prefs.getString("cf_model", "@cf/meta/llama-3.3-70b-instruct-fp8-fast")
            ?: "@cf/meta/llama-3.3-70b-instruct-fp8-fast"

        if (accountId.isEmpty() || apiToken.isEmpty()) {
            val warn = "Сэр, укажите Account ID и API Token от Cloudflare в меню настроек ⚙️."
            addMessage("J.A.R.V.I.S.", warn, false)
            speak(warn)
            resetStatus()
            return
        }

        scope.launch {
            val reply = withContext(Dispatchers.IO) {
                BrainClient.askAndAct(this@MainActivity, accountId, apiToken, model, query)
            }
            addMessage("J.A.R.V.I.S.", reply, false)
            speak(reply)
            resetStatus()
        }
    }

    private fun speak(text: String) {
        if (!voiceOutputEnabled) return
        reactorView.currentState = ReactorView.State.SPEAKING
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
                    reactorView.currentState = ReactorView.State.LISTENING
                    statusText.text = "● СЛУШАЮ ВАС, СЭР..."
                    statusText.setTextColor(currentTheme.primary)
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
            checkPermissions()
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
        reactorView.currentState = ReactorView.State.IDLE
        statusText.text = "● СИСТЕМА АКТИВНА"
        statusText.setTextColor(Color.parseColor("#00E676"))
    }

    private fun showModernSettings() {
        val prefs = getSharedPreferences("jarvis_prefs", Context.MODE_PRIVATE)
        val dialog = BottomSheetDialog(this)
        val scroll = ScrollView(this).apply { setBackgroundColor(Color.parseColor("#0E1520")) }
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(44, 36, 44, 48)
        }

        fun makeTitle(t: String) = TextView(this).apply {
            text = t
            setTextColor(currentTheme.primary)
            textSize = 13f
            setTypeface(null, Typeface.BOLD)
            setPadding(0, 24, 0, 10)
        }

        fun makeInput(h: String, v: String, secret: Boolean = false) = EditText(this).apply {
            hint = h
            setText(v)
            setHintTextColor(Color.parseColor("#607D8B"))
            setTextColor(Color.WHITE)
            if (secret) inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#182232"))
                cornerRadius = 24f
                setStroke(2, Color.parseColor("#2A3B55"))
            }
            setPadding(28, 22, 28, 22)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(0, 8, 0, 8) }
        }

        container.addView(TextView(this).apply {
            text = "ПАРАМЕТРЫ СИСТЕМЫ J.A.R.V.I.S."
            setTextColor(Color.WHITE)
            textSize = 17f
            setTypeface(null, Typeface.BOLD)
        })

        container.addView(makeTitle("ЦВЕТОВАЯ ТЕМА ИНТЕРФЕЙСА"))
        val themeSpinner = Spinner(this).apply {
            val names = ReactorView.ThemeStyle.values().map { it.title }
            adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item, names)
            setSelection(prefs.getInt("theme_index", 0))
            setBackgroundColor(Color.parseColor("#182232"))
        }
        container.addView(themeSpinner)

        container.addView(makeTitle("ФОНОВОЕ ПРОСЛУШИВАНИЕ (БЕЗ РУК)"))
        val bgSwitch = Switch(this).apply {
            text = "Слушать слово активации в фоне"
            setTextColor(Color.WHITE)
            isChecked = WakeWordService.isRunning
        }
        val wakeInput = makeInput("Слово активации (по умолчанию: джарвис)", prefs.getString("wake_word", "джарвис") ?: "джарвис")
        container.addView(bgSwitch)
        container.addView(wakeInput)

        container.addView(makeTitle("МОДУЛЬ ИИ (CLOUDFLARE БЕЗ VPN)"))
        val idInput = makeInput("Cloudflare Account ID", prefs.getString("cf_account_id", "") ?: "")
        val tokenInput = makeInput("Cloudflare API Token", prefs.getString("cf_api_token", "") ?: "", true)
        val modelInput = makeInput("Модель ИИ", prefs.getString("cf_model", "@cf/meta/llama-3.3-70b-instruct-fp8-fast") ?: "")
        container.addView(idInput)
        container.addView(tokenInput)
        container.addView(modelInput)

        container.addView(makeTitle("РАЗРЕШЕНИЯ ДЛЯ УПРАВЛЕНИЯ ТЕЛЕФОНОМ"))
        val filesPermBtn = Button(this).apply {
            text = "📁 Разрешить создание/удаление файлов"
            setTextColor(Color.WHITE)
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#1E2B3E"))
                cornerRadius = 24f
            }
            setOnClickListener {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    startActivity(Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:$packageName")))
                }
            }
        }
        val accPermBtn = Button(this).apply {
            text = "🦾 Включить управление экраном и питанием"
            setTextColor(Color.WHITE)
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#1E2B3E"))
                cornerRadius = 24f
            }
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(0, 12, 0, 16) }
            setOnClickListener { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
        }
        container.addView(filesPermBtn)
        container.addView(accPermBtn)

        val saveBtn = Button(this).apply {
            text = "СОХРАНИТЬ И ПРИМЕНИТЬ"
            setTextColor(Color.BLACK)
            setTypeface(null, Typeface.BOLD)
            background = GradientDrawable().apply {
                setColor(currentTheme.primary)
                cornerRadius = 28f
            }
            setOnClickListener {
                val chosenIdx = themeSpinner.selectedItemPosition
                prefs.edit()
                    .putInt("theme_index", chosenIdx)
                    .putString("wake_word", wakeInput.text.toString().trim().ifEmpty { "джарвис" })
                    .putString("cf_account_id", idInput.text.toString().trim())
                    .putString("cf_api_token", tokenInput.text.toString().trim())
                    .putString("cf_model", modelInput.text.toString().trim())
                    .apply()
                applyTheme(ReactorView.ThemeStyle.values()[chosenIdx])

                val svcIntent = Intent(this@MainActivity, WakeWordService::class.java)
                if (bgSwitch.isChecked) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) startForegroundService(svcIntent)
                    else startService(svcIntent)
                } else {
                    stopService(svcIntent)
                }
                Toast.makeText(this@MainActivity, "Параметры обновлены, Сэр", Toast.LENGTH_SHORT).show()
                dialog.dismiss()
            }
        }
        container.addView(saveBtn)

        scroll.addView(container)
        dialog.setContentView(scroll)
        dialog.show()
    }

    private fun checkPermissions() {
        val perms = mutableListOf(Manifest.permission.RECORD_AUDIO)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            perms.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        val missing = perms.filter { ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED }
        if (missing.isNotEmpty()) {
            ActivityCompat.requestPermissions(this, missing.toTypedArray(), 101)
        }
    }

    override fun onDestroy() {
        unregisterReceiver(bgReceiver)
        tts?.shutdown()
        speechRecognizer?.destroy()
        scope.cancel()
        super.onDestroy()
    }
}
