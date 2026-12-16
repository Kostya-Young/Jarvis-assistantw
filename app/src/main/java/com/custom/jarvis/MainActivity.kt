package com.custom.jarvis

import android.Manifest
import android.app.ActivityManager
import android.content.*
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.*
import java.text.SimpleDateFormat
import java.util.*

class MainActivity : AppCompatActivity() {

    private lateinit var rootLayout: FrameLayout
    private lateinit var pageHome: ScrollView
    private lateinit var pageLogs: LinearLayout
    private lateinit var pageSettings: ScrollView

    private lateinit var reactorView: ReactorView
    private lateinit var statusBadge: TextView
    private lateinit var centerStatusPill: TextView
    private lateinit var clockText: TextView
    private lateinit var dateText: TextView
    private lateinit var chatBox: LinearLayout
    private lateinit var chatScroll: ScrollView
    private lateinit var inputField: EditText
    private lateinit var logsTextView: TextView

    private lateinit var navHomeBtn: LinearLayout
    private lateinit var navLogsBtn: LinearLayout
    private lateinit var navSettingsBtn: LinearLayout

    private var speechRecognizer: SpeechRecognizer? = null
    private var isListening = false
    private var currentTheme = ReactorView.ThemeStyle.CARBON_SILVER
    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())

    private val eventReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                WakeWordService.ACTION_USER_TEXT -> {
                    val t = intent.getStringExtra("text") ?: return
                    addChatBubble("Вы", t, true)
                }
                WakeWordService.ACTION_ASSISTANT_REPLY -> {
                    val t = intent.getStringExtra("text") ?: return
                    addChatBubble("J.A.R.V.I.S.", t, false)
                }
                JarvisLogger.ACTION_LOG_UPDATED -> refreshLogsView()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val prefs = getSharedPreferences("jarvis_prefs", Context.MODE_PRIVATE)
        val idx = prefs.getInt("theme_index", 0)
        currentTheme = ReactorView.ThemeStyle.values().getOrElse(idx) { ReactorView.ThemeStyle.CARBON_SILVER }

        VoiceManager.init(this)
        buildInterface()
        applyTheme(currentTheme)
        checkPermissions()
        initSpeechRecognizer()

        val filter = IntentFilter().apply {
            addAction(WakeWordService.ACTION_USER_TEXT)
            addAction(WakeWordService.ACTION_ASSISTANT_REPLY)
            addAction(JarvisLogger.ACTION_LOG_UPDATED)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(eventReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            registerReceiver(eventReceiver, filter)
        }

        JarvisLogger.log(this, "SYS", "Интерфейс J.A.R.V.I.S. v2.0 загружен")
        addChatBubble("J.A.R.V.I.S.", "Системы в сети, Сэр. Управление телефоном работает локально, а для сложных вопросов подключён ИИ-роутер.", false)
    }

    private fun makeCardBg(fill: Int, stroke: Int, radius: Float = 36f): GradientDrawable {
        return GradientDrawable().apply {
            setColor(fill)
            cornerRadius = radius
            setStroke(2, stroke)
        }
    }

    private fun buildInterface() {
        rootLayout = FrameLayout(this).apply {
            layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        }

        buildHomePage()
        buildLogsPage()
        buildSettingsPage()

        rootLayout.addView(pageHome)
        rootLayout.addView(pageLogs)
        rootLayout.addView(pageSettings)

        buildBottomCapsuleNav()
        switchTab(0)
        setContentView(rootLayout)
    }
private fun buildHomePage() {
        pageHome = ScrollView(this).apply {
            layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            setPadding(32, 28, 32, 220)
            isFillViewport = true
        }

        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        }

        val headerRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(4, 8, 4, 20)
        }

        val appTitle = TextView(this).apply {
            text = "Jarvis OS"
            setTextColor(Color.WHITE)
            textSize = 18f
            setTypeface(null, Typeface.BOLD)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }

        val verText = TextView(this).apply {
            text = "v2.0   "
            setTextColor(Color.parseColor("#6E7681"))
            textSize = 13f
        }

        statusBadge = TextView(this).apply {
            text = "● Готов"
            setTextColor(Color.parseColor("#3FB950"))
            textSize = 13f
            setPadding(24, 10, 24, 10)
            background = makeCardBg(Color.parseColor("#14191F"), Color.parseColor("#262C36"), 40f)
        }

        headerRow.addView(appTitle)
        headerRow.addView(verText)
        headerRow.addView(statusBadge)
        col.addView(headerRow)

        val am = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val curVol = am.getStreamVolume(AudioManager.STREAM_MUSIC)
        val maxVol = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val volPct = (curVol * 100) / maxVol

        val memInfo = ActivityManager.MemoryInfo()
        (getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).getMemoryInfo(memInfo)
        val usedMemPct = (((memInfo.totalMem - memInfo.availMem) * 100) / memInfo.totalMem.coerceAtLeast(1)).toInt()

        col.addView(makeMetricBar("Громкость", volPct))
        col.addView(makeMetricBar("Память", usedMemPct))

        val greet = TextView(this).apply {
            text = "Привет, я Jarvis OS"
            setTextColor(Color.WHITE)
            textSize = 22f
            gravity = Gravity.CENTER
            setPadding(0, 24, 0, 4)
        }
        val subGreet = TextView(this).apply {
            text = "Скажите «Джарвис» или введите запрос"
            setTextColor(Color.parseColor("#8B949E"))
            textSize = 13f
            gravity = Gravity.CENTER
        }
        col.addView(greet)
        col.addView(subGreet)

        reactorView = ReactorView(this).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 330).apply {
                setMargins(0, 12, 0, 8)
            }
        }
        col.addView(reactorView)

        centerStatusPill = TextView(this).apply {
            text = "Ожидаю команду..."
            setTextColor(Color.parseColor("#E6EDF3"))
            textSize = 14f
            gravity = Gravity.CENTER
            setPadding(48, 18, 48, 18)
            background = makeCardBg(Color.parseColor("#14161B"), Color.parseColor("#2A2E37"), 50f)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                setMargins(0, 0, 0, 20)
            }
        }
        col.addView(centerStatusPill)

        val infoRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(8, 0, 8, 14)
        }
        val hintLeft = TextView(this).apply {
            text = "Нажмите на микрофон или\nнапишите запрос ниже"
            setTextColor(Color.parseColor("#8B949E"))
            textSize = 12f
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        val timeCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.END
        }
        clockText = TextView(this).apply {
            text = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())
            setTextColor(Color.WHITE)
            textSize = 20f
        }
        dateText = TextView(this).apply {
            text = SimpleDateFormat("d MMMM, EEEE", Locale("ru")).format(Date())
            setTextColor(Color.parseColor("#8B949E"))
            textSize = 11f
        }
        timeCol.addView(clockText)
        timeCol.addView(dateText)
        infoRow.addView(hintLeft)
        infoRow.addView(timeCol)
        col.addView(infoRow)

        chatScroll = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 260).apply {
                setMargins(0, 0, 0, 16)
            }
            background = makeCardBg(Color.parseColor("#0F1115"), Color.parseColor("#21262D"), 32f)
            setPadding(20, 14, 20, 14)
        }
        chatBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        chatScroll.addView(chatBox)
        col.addView(chatScroll)

        val inputRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        inputField = EditText(this).apply {
            hint = "Напишите команду или вопрос..."
            setHintTextColor(Color.parseColor("#6E7681"))
            setTextColor(Color.WHITE)
            textSize = 14f
            background = makeCardBg(Color.parseColor("#14161B"), Color.parseColor("#262B33"), 44f)
            setPadding(34, 24, 34, 24)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        val sendBtn = ImageButton(this).apply {
            setImageDrawable(IconFactory.getIcon("send", Color.WHITE, 46))
            background = makeCardBg(Color.parseColor("#1A1D24"), Color.parseColor("#30363D"), 60f)
            layoutParams = LinearLayout.LayoutParams(116, 116).apply { setMargins(16, 0, 0, 0) }
            setOnClickListener {
                val q = inputField.text.toString().trim()
                if (q.isNotEmpty()) {
                    inputField.text.clear()
                    handleQuery(q)
                }
            }
        }
        inputRow.addView(inputField)
        inputRow.addView(sendBtn)
        col.addView(inputRow)

        val micCircle = ImageButton(this).apply {
            setImageDrawable(IconFactory.getIcon("mic", Color.parseColor("#C9D1D9"), 64))
            background = makeCardBg(Color.parseColor("#13151A"), Color.parseColor("#2B303B"), 90f)
            layoutParams = LinearLayout.LayoutParams(156, 156).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                setMargins(0, 22, 0, 12)
            }
            setOnClickListener { toggleListening() }
        }
        col.addView(micCircle)

        pageHome.addView(col)
}
private fun makeMetricBar(title: String, percent: Int): LinearLayout {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(4, 6, 4, 10)
        }
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val left = TextView(this).apply {
            text = title
            setTextColor(Color.parseColor("#8B949E"))
            textSize = 12f
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        val right = TextView(this).apply {
            text = "$percent%"
            setTextColor(Color.parseColor("#8B949E"))
            textSize = 12f
        }
        row.addView(left)
        row.addView(right)

        val pb = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            progress = percent
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 10).apply {
                setMargins(0, 6, 0, 0)
            }
        }
        box.addView(row)
        box.addView(pb)
        return box
    }

    private fun addChatBubble(sender: String, text: String, isUser: Boolean) {
        val item = TextView(this).apply {
            this.text = "$sender: $text"
            setTextColor(if (isUser) Color.parseColor("#9ECBFF") else Color.parseColor("#E6EDF3"))
            textSize = 13f
            setPadding(18, 12, 18, 12)
            background = makeCardBg(
                if (isUser) Color.parseColor("#162232") else Color.parseColor("#171A21"),
                Color.parseColor("#2A303C"),
                24f
            )
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                setMargins(0, 6, 0, 6)
            }
        }
        chatBox.addView(item)
        chatScroll.post { chatScroll.fullScroll(ScrollView.FOCUS_DOWN) }
    }

    private fun buildLogsPage() {
        pageLogs = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(32, 32, 32, 220)
            visibility = View.GONE
        }
        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, 20)
        }
        val title = TextView(this).apply {
            text = "Логи системы"
            setTextColor(Color.WHITE)
            textSize = 22f
            setTypeface(null, Typeface.BOLD)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        val clearBtn = Button(this).apply {
            text = "Очистить"
            setTextColor(Color.WHITE)
            background = makeCardBg(Color.parseColor("#1C2128"), Color.parseColor("#30363D"), 30f)
            setOnClickListener { JarvisLogger.clear(this@MainActivity) }
        }
        top.addView(title)
        top.addView(clearBtn)
        pageLogs.addView(top)

        val scroll = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
            background = makeCardBg(Color.parseColor("#0D1015"), Color.parseColor("#21262D"), 32f)
            setPadding(24, 24, 24, 24)
        }
        logsTextView = TextView(this).apply {
            setTextColor(Color.parseColor("#8B949E"))
            textSize = 12f
            typeface = Typeface.MONOSPACE
        }
        scroll.addView(logsTextView)
        pageLogs.addView(scroll)
    }

    private fun refreshLogsView() {
        val all = JarvisLogger.getAll()
        logsTextView.text = if (all.isEmpty()) "Журнал событий пуст." else all.joinToString("\n")
    }

    private fun buildBottomCapsuleNav() {
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            background = makeCardBg(Color.parseColor("#E6121419"), Color.parseColor("#2B303B"), 64f)
            setPadding(16, 12, 16, 12)
            layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM).apply {
                setMargins(36, 0, 36, 28)
            }
        }

        fun makeTab(iconType: String, label: String, index: Int): LinearLayout {
            return LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding(12, 14, 12, 14)
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                val iv = ImageView(this@MainActivity).apply {
                    setImageDrawable(IconFactory.getIcon(iconType, Color.WHITE, 46))
                }
                val tv = TextView(this@MainActivity).apply {
                    text = label
                    setTextColor(Color.WHITE)
                    textSize = 11f
                    setPadding(0, 6, 0, 0)
                }
                addView(iv)
                addView(tv)
                setOnClickListener { switchTab(index) }
            }
        }

        navHomeBtn = makeTab("home", "Главная", 0)
        navLogsBtn = makeTab("logs", "Логи", 1)
        navSettingsBtn = makeTab("settings", "Настройки", 2)

        bar.addView(navHomeBtn)
        bar.addView(navLogsBtn)
        bar.addView(navSettingsBtn)
        rootLayout.addView(bar)
    }

    private fun switchTab(idx: Int) {
        pageHome.visibility = if (idx == 0) View.VISIBLE else View.GONE
        pageLogs.visibility = if (idx == 1) View.VISIBLE else View.GONE
        pageSettings.visibility = if (idx == 2) View.VISIBLE else View.GONE

        val activeBg = makeCardBg(Color.parseColor("#222630"), Color.parseColor("#3B4252"), 50f)
        navHomeBtn.background = if (idx == 0) activeBg else null
        navLogsBtn.background = if (idx == 1) activeBg else null
        navSettingsBtn.background = if (idx == 2) activeBg else null
        if (idx == 1) refreshLogsView()
    }
private fun buildSettingsPage() {
        val prefs = getSharedPreferences("jarvis_prefs", Context.MODE_PRIVATE)
        pageSettings = ScrollView(this).apply {
            setPadding(32, 32, 32, 240)
            visibility = View.GONE
        }
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

        col.addView(TextView(this).apply {
            text = "Настройки"
            setTextColor(Color.WHITE)
            textSize = 24f
            setTypeface(null, Typeface.BOLD)
            setPadding(0, 0, 0, 20)
        })

        fun sectionHeader(t: String) = TextView(this).apply {
            text = "• $t"
            setTextColor(Color.parseColor("#8B949E"))
            textSize = 12f
            setPadding(8, 22, 0, 10)
        }

        fun darkInput(h: String, v: String, secret: Boolean = false) = EditText(this).apply {
            hint = h
            setText(v)
            setHintTextColor(Color.parseColor("#6E7681"))
            setTextColor(Color.WHITE)
            textSize = 14f
            if (secret) inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            background = makeCardBg(Color.parseColor("#161920"), Color.parseColor("#2A2F3A"), 28f)
            setPadding(28, 22, 28, 22)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                setMargins(0, 8, 0, 8)
            }
        }

        col.addView(sectionHeader("ИНТЕРФЕЙС И ГОЛОС ДЖАРВИСА"))
        val cardAppearance = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = makeCardBg(Color.parseColor("#111318"), Color.parseColor("#242832"), 36f)
            setPadding(28, 24, 28, 24)
        }

        val themeSpinner = Spinner(this).apply {
            adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item, ReactorView.ThemeStyle.values().map { it.title })
            setSelection(prefs.getInt("theme_index", 0))
        }
        val voiceSpinner = Spinner(this).apply {
            adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item, listOf("Голос Джарвиса (Баритон + Семплы)", "Инженер (Спокойный)", "Стандартный Android"))
            setSelection(prefs.getInt("voice_preset", 0))
        }
        val voiceHint = TextView(this).apply {
            text = "Для озвучки из фильма положите файлы hello.mp3, done.mp3 в папку /sdcard/JarvisVoice/"
            setTextColor(Color.parseColor("#6E7681"))
            textSize = 11f
            setPadding(4, 8, 4, 12)
        }
        val bgSwitch = Switch(this).apply {
            text = "Слушать слово «Джарвис» 24/7 в фоне (без пиканья)"
            setTextColor(Color.WHITE)
            isChecked = WakeWordService.isRunning
        }
        val wakeInput = darkInput("Слово активации", prefs.getString("wake_word", "джарвис") ?: "джарвис")

        cardAppearance.addView(themeSpinner)
        cardAppearance.addView(voiceSpinner)
        cardAppearance.addView(voiceHint)
        cardAppearance.addView(bgSwitch)
        cardAppearance.addView(wakeInput)
        col.addView(cardAppearance)

        col.addView(sectionHeader("ПРОВАЙДЕРЫ ИИ (АВТОПЕРЕКЛЮЧЕНИЕ ПРИ ЛИМИТЕ)"))
        val cardAi = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = makeCardBg(Color.parseColor("#111318"), Color.parseColor("#242832"), 36f)
            setPadding(28, 24, 28, 24)
        }
        val cfId = darkInput("1. Cloudflare Account ID (без VPN)", prefs.getString("cf_account_id", "") ?: "")
        val cfTok = darkInput("1. Cloudflare API Token", prefs.getString("cf_api_token", "") ?: "", true)
        val cfMod = darkInput("1. Cloudflare Модель", prefs.getString("cf_model", "@cf/meta/llama-3.3-70b-instruct-fp8-fast") ?: "")
        val orKey = darkInput("2. OpenRouter Ключ (резерв)", prefs.getString("or_api_key", "") ?: "", true)
        val orMod = darkInput("2. OpenRouter Модель", prefs.getString("or_model", "openrouter/free") ?: "")
        val groqKey = darkInput("3. Groq API Ключ (резерв)", prefs.getString("groq_api_key", "") ?: "", true)
        val gemKey = darkInput("4. Google Gemini Ключ (резерв)", prefs.getString("gemini_api_key", "") ?: "", true)
        val custUrl = darkInput("5. Свой URL (DeepSeek / OpenAI)", prefs.getString("custom_api_url", "") ?: "")
        val custKey = darkInput("5. Свой API Ключ", prefs.getString("custom_api_key", "") ?: "", true)

        listOf(cfId, cfTok, cfMod, orKey, orMod, groqKey, gemKey, custUrl, custKey).forEach { cardAi.addView(it) }
        col.addView(cardAi)

        col.addView(sectionHeader("РАЗРЕШЕНИЯ И СОХРАНЕНИЕ"))
        val permFiles = Button(this).apply {
            text = "Доступ ко всем файлам (создание/удаление)"
            setTextColor(Color.WHITE)
            background = makeCardBg(Color.parseColor("#161920"), Color.parseColor("#2A2F3A"), 32f)
            setOnClickListener {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    startActivity(Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:$packageName")))
                }
            }
        }
        val permAcc = Button(this).apply {
            text = "Специальные возможности (экран и питание)"
            setTextColor(Color.WHITE)
            background = makeCardBg(Color.parseColor("#161920"), Color.parseColor("#2A2F3A"), 32f)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { setMargins(0, 12, 0, 16) }
            setOnClickListener { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
        }
        val saveBtn = Button(this).apply {
            text = "СОХРАНИТЬ НАСТРОЙКИ"
            setTextColor(Color.BLACK)
            setTypeface(null, Typeface.BOLD)
            background = makeCardBg(Color.parseColor("#E0E6ED"), Color.WHITE, 36f)
            setOnClickListener {
                val tIdx = themeSpinner.selectedItemPosition
                prefs.edit()
                    .putInt("theme_index", tIdx)
                    .putInt("voice_preset", voiceSpinner.selectedItemPosition)
                    .putString("wake_word", wakeInput.text.toString().trim().ifEmpty { "джарвис" })
                    .putString("cf_account_id", cfId.text.toString().trim())
                    .putString("cf_api_token", cfTok.text.toString().trim())
                    .putString("cf_model", cfMod.text.toString().trim())
                    .putString("or_api_key", orKey.text.toString().trim())
                    .putString("or_model", orMod.text.toString().trim())
                    .putString("groq_api_key", groqKey.text.toString().trim())
                    .putString("gemini_api_key", gemKey.text.toString().trim())
                    .putString("custom_api_url", custUrl.text.toString().trim())
                    .putString("custom_api_key", custKey.text.toString().trim())
                    .apply()

                applyTheme(ReactorView.ThemeStyle.values()[tIdx])
                VoiceManager.applyVoiceSettings(this@MainActivity)

                val svc = Intent(this@MainActivity, WakeWordService::class.java)
                if (bgSwitch.isChecked) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) startForegroundService(svc) else startService(svc)
                } else {
                    stopService(svc)
                }
                Toast.makeText(this@MainActivity, "Настройки применены, Сэр", Toast.LENGTH_SHORT).show()
                switchTab(0)
            }
        }
        col.addView(permFiles)
        col.addView(permAcc)
        col.addView(saveBtn)
        pageSettings.addView(col)
    }

    private fun applyTheme(theme: ReactorView.ThemeStyle) {
        currentTheme = theme
        reactorView.currentTheme = theme
        rootLayout.setBackgroundColor(theme.bg)
    }

    private fun handleQuery(query: String) {
        addChatBubble("Вы", query, true)
        reactorView.currentState = ReactorView.State.THINKING
        centerStatusPill.text = "Обработка запроса..."
        statusBadge.text = "● Работаю"
        statusBadge.setTextColor(Color.parseColor("#D29922"))

        scope.launch {
            val reply = withContext(Dispatchers.IO) {
                BrainClient.processRequest(this@MainActivity, query)
            }
            addChatBubble("J.A.R.V.I.S.", reply, false)
            reactorView.currentState = ReactorView.State.SPEAKING
            VoiceManager.speak(this@MainActivity, reply, "done")
            delay(1500L)
            resetIdle()
        }
    }

    private fun initSpeechRecognizer() {
        if (!SpeechRecognizer.isRecognitionAvailable(this)) return
        speechRecognizer = SpeechRecognizer.createSpeechRecognizer(this).apply {
            setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(p: Bundle?) {
                    reactorView.currentState = ReactorView.State.LISTENING
                    centerStatusPill.text = "Слушаю вас, Сэр..."
                }
                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(v: Float) {}
                override fun onBufferReceived(b: ByteArray?) {}
                override fun onEndOfSpeech() { isListening = false }
                override fun onError(e: Int) { isListening = false; resetIdle() }
                override fun onResults(results: Bundle?) {
                    isListening = false
                    val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                    if (!text.isNullOrBlank()) handleQuery(text) else resetIdle()
                }
override fun onPartialResults(p: Bundle?) {}
override fun onEvent(t: Int, p: Bundle?) {}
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
resetIdle()
} else {
VoiceManager.stop()
val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ru-RU")
}
speechRecognizer?.startListening(intent)
isListening = true
}
}
private fun resetIdle() {
reactorView.currentState = ReactorView.State.IDLE
centerStatusPill.text = "Ожидаю команду..."
statusBadge.text = "● Готов"
statusBadge.setTextColor(Color.parseColor("#3FB950"))
}
private fun checkPermissions() {
val perms = mutableListOf(Manifest.permission.RECORD_AUDIO)
if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) perms.add(Manifest.permission.POST_NOTIFICATIONS)
val missing = perms.filter { ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED }
if (missing.isNotEmpty()) ActivityCompat.requestPermissions(this, missing.toTypedArray(), 101)
}
override fun onDestroy() {
unregisterReceiver(eventReceiver)
speechRecognizer?.destroy()
scope.cancel()
super.onDestroy()
}
}
