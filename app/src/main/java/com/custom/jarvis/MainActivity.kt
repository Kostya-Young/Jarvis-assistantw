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
import android.os.Environment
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
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.util.*
import java.util.zip.ZipInputStream

class MainActivity : AppCompatActivity() {

    private lateinit var rootLayout: FrameLayout
    private lateinit var pageHome: ScrollView
    private lateinit var pageLogs: LinearLayout
    private lateinit var pageSettings: LinearLayout

    private lateinit var reactorView: ReactorView
    private lateinit var statusBadge: TextView
    private lateinit var centerStatusPill: TextView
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

        JarvisLogger.log(this, "SYS", "J.A.R.V.I.S. v3.0 запущен")
        addChatBubble("J.A.R.V.I.S.", "Системы активны, Сэр. Все команды управления телефоном работают локально.", false)
    }

    private fun makeCardBg(fill: Int, stroke: Int, radius: Float = 28f): GradientDrawable {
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
            setPadding(28, 24, 28, 210)
            isFillViewport = true
        }

        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        }

        val headerRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(4, 4, 4, 16)
        }

        val appTitle = TextView(this).apply {
            text = "Jarvis OS"
            setTextColor(Color.WHITE)
            textSize = 18f
            setTypeface(null, Typeface.BOLD)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }

        val verText = TextView(this).apply {
            text = "v3.0  "
            setTextColor(Color.parseColor("#6E7681"))
            textSize = 13f
        }

        statusBadge = TextView(this).apply {
            text = "● Готов"
            setTextColor(Color.parseColor("#3FB950"))
            textSize = 12f
            setPadding(22, 8, 22, 8)
            background = makeCardBg(Color.parseColor("#14191F"), Color.parseColor("#262C36"), 40f)
        }

        headerRow.addView(appTitle)
        headerRow.addView(verText)
        headerRow.addView(statusBadge)
        col.addView(headerRow)

        val am = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val volPct = (am.getStreamVolume(AudioManager.STREAM_MUSIC) * 100) / am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val memInfo = ActivityManager.MemoryInfo()
        (getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).getMemoryInfo(memInfo)
        val usedMemPct = (((memInfo.totalMem - memInfo.availMem) * 100) / memInfo.totalMem.coerceAtLeast(1)).toInt()

        col.addView(makeMetricBar("Громкость", volPct))
        col.addView(makeMetricBar("Память", usedMemPct))

        reactorView = ReactorView(this).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 290).apply {
                setMargins(0, 10, 0, 6)
            }
        }
        col.addView(reactorView)

        centerStatusPill = TextView(this).apply {
            text = "Ожидаю команду..."
            setTextColor(Color.parseColor("#E6EDF3"))
            textSize = 13f
            gravity = Gravity.CENTER
            setPadding(40, 14, 40, 14)
            background = makeCardBg(Color.parseColor("#14161B"), Color.parseColor("#2A2E37"), 50f)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                setMargins(0, 0, 0, 16)
            }
        }
        col.addView(centerStatusPill)

        chatScroll = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 270).apply {
                setMargins(0, 0, 0, 14)
            }
            background = makeCardBg(Color.parseColor("#0F1115"), Color.parseColor("#21262D"), 28f)
            setPadding(18, 12, 18, 12)
        }
        chatBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        chatScroll.addView(chatBox)
        col.addView(chatScroll)

        val inputRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        inputField = EditText(this).apply {
            hint = "Команда или вопрос..."
            setHintTextColor(Color.parseColor("#6E7681"))
            setTextColor(Color.WHITE)
            textSize = 14f
            background = makeCardBg(Color.parseColor("#14161B"), Color.parseColor("#262B33"), 32f)
            setPadding(28, 22, 28, 22)
            layoutParams = LinearLayout.LayoutParams(0, 112, 1f)
        }

        val micBtn = ImageButton(this).apply {
            setImageDrawable(IconFactory.getIcon("mic", Color.WHITE, 46))
            scaleType = ImageView.ScaleType.CENTER
            background = makeCardBg(Color.parseColor("#181B22"), Color.parseColor("#2E3440"), 32f)
            layoutParams = LinearLayout.LayoutParams(112, 112).apply { setMargins(12, 0, 0, 0) }
            setOnClickListener { toggleListening() }
        }

        val sendBtn = ImageButton(this).apply {
            setImageDrawable(IconFactory.getIcon("send", Color.WHITE, 44))
            scaleType = ImageView.ScaleType.CENTER
            background = makeCardBg(Color.parseColor("#1F242D"), Color.parseColor("#38404E"), 32f)
            layoutParams = LinearLayout.LayoutParams(112, 112).apply { setMargins(12, 0, 0, 0) }
            setOnClickListener {
                val q = inputField.text.toString().trim()
                if (q.isNotEmpty()) {
                    inputField.text.clear()
                    handleQuery(q)
                }
            }
        }

        inputRow.addView(inputField)
        inputRow.addView(micBtn)
        inputRow.addView(sendBtn)
        col.addView(inputRow)

        pageHome.addView(col)
}
private fun makeMetricBar(title: String, percent: Int): LinearLayout {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(4, 4, 4, 8)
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
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 8).apply { setMargins(0, 4, 0, 0) }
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
                22f
            )
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                setMargins(0, 5, 0, 5)
            }
        }
        chatBox.addView(item)
        chatScroll.post { chatScroll.fullScroll(ScrollView.FOCUS_DOWN) }
    }

    private fun buildLogsPage() {
        pageLogs = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(28, 28, 28, 210)
            visibility = View.GONE
        }
        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, 16)
        }
        val title = TextView(this).apply {
            text = "Логи системы"
            setTextColor(Color.WHITE)
            textSize = 20f
            setTypeface(null, Typeface.BOLD)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        val clearBtn = Button(this).apply {
            text = "Очистить"
            setTextColor(Color.WHITE)
            textSize = 12f
            background = makeCardBg(Color.parseColor("#1C2128"), Color.parseColor("#30363D"), 24f)
            setOnClickListener { JarvisLogger.clear(this@MainActivity) }
        }
        top.addView(title)
        top.addView(clearBtn)
        pageLogs.addView(top)

        val scroll = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
            background = makeCardBg(Color.parseColor("#0D1015"), Color.parseColor("#21262D"), 28f)
            setPadding(20, 20, 20, 20)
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
private fun buildSettingsPage() {
        val prefs = getSharedPreferences("jarvis_prefs", Context.MODE_PRIVATE)
        pageSettings = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(28, 28, 28, 210)
            visibility = View.GONE
        }

        pageSettings.addView(TextView(this).apply {
            text = "Настройки"
            setTextColor(Color.WHITE)
            textSize = 22f
            setTypeface(null, Typeface.BOLD)
            setPadding(0, 0, 0, 14)
        })

        val tabsScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            setPadding(0, 0, 0, 14)
        }
        val tabsRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        tabsScroll.addView(tabsRow)
        pageSettings.addView(tabsScroll)

        val subPages = mutableListOf<ScrollView>()
        val tabButtons = mutableListOf<Button>()

        fun makeSubScroll(): ScrollView {
            val sv = ScrollView(this).apply {
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
                visibility = View.GONE
            }
            subPages.add(sv)
            pageSettings.addView(sv)
            return sv
        }

        fun darkInput(h: String, v: String, secret: Boolean = false) = EditText(this).apply {
            hint = h
            setText(v)
            setHintTextColor(Color.parseColor("#6E7681"))
            setTextColor(Color.WHITE)
            textSize = 13f
            if (secret) inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            background = makeCardBg(Color.parseColor("#161920"), Color.parseColor("#2A2F3A"), 24f)
            setPadding(24, 18, 24, 18)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                setMargins(0, 6, 0, 6)
            }
        }

        fun cardBox(): LinearLayout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = makeCardBg(Color.parseColor("#111318"), Color.parseColor("#242832"), 28f)
            setPadding(24, 20, 24, 20)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                setMargins(0, 0, 0, 14)
            }
        }

        val svUi = makeSubScroll()
        val colUi = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val cardUi = cardBox()
        cardUi.addView(TextView(this).apply { text = "Цветовая тема"; setTextColor(Color.WHITE); textSize = 14f; setPadding(0, 0, 0, 8) })
        val themeSpinner = Spinner(this).apply {
            adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item, ReactorView.ThemeStyle.values().map { it.title })
            setSelection(prefs.getInt("theme_index", 0))
        }
        cardUi.addView(themeSpinner)
        cardUi.addView(TextView(this).apply {
            text = "\nСвои PNG-картинки для кнопок:\nПоложите файлы home.png, logs.png, settings.png, mic.png, send.png в папку /sdcard/JarvisIcons/ и перезапустите приложение."
            setTextColor(Color.parseColor("#8B949E"))
            textSize = 12f
        })
        colUi.addView(cardUi)
        svUi.addView(colUi)

        val svCmd = makeSubScroll()
        val colCmd = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val cardCustom = cardBox()
        cardCustom.addView(TextView(this).apply { text = "Добавить свою локальную команду"; setTextColor(Color.WHITE); textSize = 14f; setPadding(0, 0, 0, 8) })
        val trigInput = darkInput("Ваша фраза (например: боевой режим)", "")
        val respInput = darkInput("Ответ Джарвиса (например: Активирую протокол защиты, Сэр)", "")
        val customListText = TextView(this).apply {
            setTextColor(Color.parseColor("#8B949E"))
            textSize = 12f
            setPadding(0, 10, 0, 0)
            text = "Ваши команды: " + LocalCommandParser.getCustomCommands(this@MainActivity).joinToString { "${it.first} -> ${it.second}" }
        }
        val addCmdBtn = Button(this).apply {
            text = "Добавить команду"
            setTextColor(Color.BLACK)
            background = makeCardBg(Color.parseColor("#E0E6ED"), Color.WHITE, 24f)
            setOnClickListener {
                val t = trigInput.text.toString().trim()
                val r = respInput.text.toString().trim()
                if (t.isNotEmpty() && r.isNotEmpty()) {
                    LocalCommandParser.addCustomCommand(this@MainActivity, t, r)
                    trigInput.text.clear()
                    respInput.text.clear()
                    customListText.text = "Ваши команды: " + LocalCommandParser.getCustomCommands(this@MainActivity).joinToString { "${it.first} -> ${it.second}" }
                    Toast.makeText(this@MainActivity, "Команда сохранена", Toast.LENGTH_SHORT).show()
                }
            }
        }
        cardCustom.addView(trigInput)
        cardCustom.addView(respInput)
        cardCustom.addView(addCmdBtn)
        cardCustom.addView(customListText)
        colCmd.addView(cardCustom)

        val cardAllCmd = cardBox()
        cardAllCmd.addView(TextView(this).apply { text = "Вшитые 100% локальные команды:"; setTextColor(Color.WHITE); textSize = 14f; setPadding(0, 0, 0, 8) })
        cardAllCmd.addView(TextView(this).apply {
            text = LocalCommandParser.getBuiltinCommandsHelp()
            setTextColor(Color.parseColor("#8B949E"))
            textSize = 12f
        })
        colCmd.addView(cardAllCmd)
        svCmd.addView(colCmd)

        val svVoice = makeSubScroll()
        val colVoice = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val cardVoice = cardBox()
        cardVoice.addView(TextView(this).apply { text = "Голос и тембр ответа"; setTextColor(Color.WHITE); textSize = 14f; setPadding(0, 0, 0, 8) })
        val voiceSpinner = Spinner(this).apply {
            adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item, listOf("Голос Джарвиса (Баритон + Семплы)", "Инженер (Нейтральный)", "Стандартный Android"))
            setSelection(prefs.getInt("voice_preset", 0))
        }
        val bgSwitch = Switch(this).apply {
            text = "Бесшумный фоновый слух (только по слову активации)"
            setTextColor(Color.WHITE)
            setPadding(0, 12, 0, 12)
            isChecked = WakeWordService.isRunning
        }
        val wakeInput = darkInput("Слово активации (по умолчанию: джарвис)", prefs.getString("wake_word", "джарвис") ?: "джарвис")
        val dlModelBtn = Button(this).apply {
            text = "Скачать офлайн-модель речи Vosk (45 МБ)"
            setTextColor(Color.WHITE)
            textSize = 12f
            background = makeCardBg(Color.parseColor("#1D222B"), Color.parseColor("#343B48"), 24f)
            setOnClickListener { downloadVoskModel() }
        }
        cardVoice.addView(voiceSpinner)
        cardVoice.addView(bgSwitch)
        cardVoice.addView(wakeInput)
        cardVoice.addView(dlModelBtn)
        cardVoice.addView(TextView(this).apply {
            text = "\nСвой голос Джарвиса:\nПоложите файлы hello.mp3, done.mp3 в папку /sdcard/JarvisVoice/ — ассистент будет говорить голосом из фильма."
            setTextColor(Color.parseColor("#8B949E"))
            textSize = 12f
        })
        colVoice.addView(cardVoice)
        svVoice.addView(colVoice)

        val svAi = makeSubScroll()
        val colAi = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val cardAi = cardBox()
        cardAi.addView(TextView(this).apply { text = "Ключи нейросетей (автопереключение при лимите)"; setTextColor(Color.WHITE); textSize = 14f; setPadding(0, 0, 0, 8) })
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
        colAi.addView(cardAi)
        svAi.addView(colAi)

        val svPerm = makeSubScroll()
        val colPerm = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val cardPerm = cardBox()
        fun permButton(label: String, onClick: () -> Unit) = Button(this).apply {
            text = label
            setTextColor(Color.WHITE)
            textSize = 13f
            background = makeCardBg(Color.parseColor("#181B22"), Color.parseColor("#2E3440"), 24f)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { setMargins(0, 6, 0, 6) }
            setOnClickListener { onClick() }
        }
        cardPerm.addView(permButton("1. Микрофон, Контакты, Звонки и СМС") { checkPermissions(forceAll = true) })
        cardPerm.addView(permButton("2. Доступ ко всем файлам (создание/удаление)") {
if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
startActivity(Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:$packageName")))
}
})
cardPerm.addView(permButton("3. Специальные возможности (текст и питание)") {
startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
})
colPerm.addView(cardPerm)
svPerm.addView(colPerm)
val tabNames = listOf("Интерфейс", "Команды", "Звук", "ИИ-ключи", "Права")
fun selectSubTab(index: Int) {
subPages.forEachIndexed { i, sv -> sv.visibility = if (i == index) View.VISIBLE else View.GONE }
tabButtons.forEachIndexed { i, btn ->
btn.background = makeCardBg(
if (i == index) Color.parseColor("#282D37") else Color.parseColor("#14161B"),
if (i == index) Color.parseColor("#4B5563") else Color.parseColor("#242832"),
24f
)
}
}
tabNames.forEachIndexed { idx, name ->
val b = Button(this).apply {
text = name
setTextColor(Color.WHITE)
textSize = 12f
layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
setMargins(0, 0, 10, 0)
}
setOnClickListener { selectSubTab(idx) }
}
tabButtons.add(b)
tabsRow.addView(b)
}
selectSubTab(0)
val saveBtn = Button(this).apply {
text = "СОХРАНИТЬ НАСТРОЙКИ"
setTextColor(Color.BLACK)
setTypeface(null, Typeface.BOLD)
background = makeCardBg(Color.parseColor("#E0E6ED"), Color.WHITE, 28f)
layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
setMargins(0, 12, 0, 0)
}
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
Toast.makeText(this@MainActivity, "Настройки сохранены, Сэр", Toast.LENGTH_SHORT).show()
switchTab(0)
}
}
pageSettings.addView(saveBtn)
}
```kotlin
    private fun downloadVoskModel() {
        Toast.makeText(this, "Начинаю загрузку офлайн-модели Vosk (45 МБ)...", Toast.LENGTH_LONG).show()
        JarvisLogger.log(this, "VOSK", "Загрузка офлайн-модели речи...")
        scope.launch(Dispatchers.IO) {
            try {
                val h = "ht" + "tps://"
                val url = h + "alphacephei.com/vosk/models/vosk-model-small-ru-0.22.zip"
                val client = OkHttpClient()
                val resp = client.newCall(Request.Builder().url(url).build()).execute()
                val body = resp.body ?: throw Exception("Пустой ответ сервера")
                val targetDir = File(Environment.getExternalStorageDirectory(), "JarvisModel")
                targetDir.mkdirs()

                ZipInputStream(body.byteStream()).use { zis ->
                    var entry = zis.nextEntry
                    while (entry != null) {
                        val cleanName = entry.name.substringAfter("/")
                        if (cleanName.isNotEmpty()) {
                            val outFile = File(targetDir, cleanName)
                            if (entry.isDirectory) {
                                outFile.mkdirs()
                            } else {
                                outFile.parentFile?.mkdirs()
                                FileOutputStream(outFile).use { fos -> zis.copyTo(fos) }
                            }
                        }
                        entry = zis.nextEntry
                    }
                }
                JarvisLogger.log(this@MainActivity, "VOSK", "Офлайн-модель успешно установлена в /sdcard/JarvisModel")
                withContext(Dispatchers.Main) {
                    Toast.makeText(this@MainActivity, "Модель Vosk готова! Включите фоновый режим.", Toast.LENGTH_LONG).show()
                }
            } catch (e: Exception) {
                JarvisLogger.log(this@MainActivity, "ERROR", "Ошибка загрузки Vosk: ${e.localizedMessage}")
                withContext(Dispatchers.Main) {
                    Toast.makeText(this@MainActivity, "Ошибка загрузки: ${e.localizedMessage}", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    private fun buildBottomCapsuleNav() {
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            background = makeCardBg(Color.parseColor("#F0121419"), Color.parseColor("#2B303B"), 60f)
            setPadding(14, 10, 14, 10)
            layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM).apply {
                setMargins(32, 0, 32, 24)
            }
        }

        fun makeTab(iconType: String, label: String, index: Int): LinearLayout {
            return LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding(10, 12, 10, 12)
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                val iv = ImageView(this@MainActivity).apply { setImageDrawable(IconFactory.getIcon(iconType, Color.WHITE, 42)) }
                val tv = TextView(this@MainActivity).apply {
                    text = label
                    setTextColor(Color.WHITE)
                    textSize = 11f
                    setPadding(0, 4, 0, 0)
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

        val activeBg = makeCardBg(Color.parseColor("#222630"), Color.parseColor("#3B4252"), 48f)
        navHomeBtn.background = if (idx == 0) activeBg else null
        navLogsBtn.background = if (idx == 1) activeBg else null
        navSettingsBtn.background = if (idx == 2) activeBg else null
        if (idx == 1) refreshLogsView()
    }

    private fun applyTheme(theme: ReactorView.ThemeStyle) {
        currentTheme = theme
        reactorView.currentTheme = theme
        rootLayout.setBackgroundColor(theme.bg)
    }

    private fun handleQuery(query: String) {
        addChatBubble("Вы", query, true)
        reactorView.currentState = ReactorView.State.THINKING
        centerStatusPill.text = "Обработка..."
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

    private fun checkPermissions(forceAll: Boolean = false) {
        val perms = mutableListOf(
            Manifest.permission.RECORD_AUDIO,
            Manifest.permission.READ_CONTACTS,
            Manifest.permission.CALL_PHONE,
            Manifest.permission.SEND_SMS
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) perms.add(Manifest.permission.POST_NOTIFICATIONS)
        val missing = if (forceAll) perms else perms.filter { ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED }
        if (missing.isNotEmpty()) ActivityCompat.requestPermissions(this, missing.toTypedArray(), 101)
    }

    override fun onDestroy() {
        unregisterReceiver(eventReceiver)
        speechRecognizer?.destroy()
        scope.cancel()
        super.onDestroy()
    }
}
