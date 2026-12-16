package com.custom.jarvis

import android.Manifest
import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.Uri
import android.os.Environment
import android.provider.ContactsContract
import android.provider.Settings
import android.telephony.SmsManager
import android.view.KeyEvent
import androidx.core.content.ContextCompat
import org.json.JSONObject
import java.io.File

object CommandExecutor {

    private var isTorchOn = false

    fun execute(context: Context, jsonCommand: JSONObject): String {
        val action = jsonCommand.optString("action", "").lowercase()
        val target = jsonCommand.optString("target", "")
        val content = jsonCommand.optString("content", "")

        return when (action) {
            "open_app" -> openApp(context, target)
            "youtube_search" -> searchYouTube(context, target)
            "open_url" -> openUrl(context, target)
            "flashlight" -> toggleFlashlight(context, target)
            "create_folder" -> createFolder(target)
            "create_file" -> createFileWithContent(target, content)
            "delete_path" -> deleteFileOrFolder(target)
            "uninstall_app" -> uninstallApp(context, target)
            "download_file" -> downloadFile(context, target, content)
            "settings" -> openSystemSettings(context, target)
            "power" -> handlePowerAction(context, target)
            "nav" -> handleNavigation(target)
            "call" -> makePhoneCall(context, target)
            "sms" -> sendSmsMessage(context, target, content)
            "type_text" -> typeTextOnScreen(target)
            "volume" -> adjustVolume(context, target)
            "media" -> controlMediaPlayback(context, target)
            else -> "Команда принята, Сэр, но действие '$action' не распознано."
        }
    }

    private fun transliterateRuToEn(input: String): String {
        val map = mapOf(
            'а' to "a", 'б' to "b", 'в' to "v", 'г' to "g", 'д' to "d",
            'е' to "e", 'ё' to "e", 'ж' to "zh", 'з' to "z", 'и' to "i",
            'й' to "y", 'к' to "k", 'л' to "l", 'м' to "m", 'н' to "n",
            'о' to "o", 'п' to "p", 'р' to "r", 'с' to "s", 'т' to "t",
            'у' to "u", 'ф' to "f", 'х' to "h", 'ц' to "ts", 'ч' to "ch",
            'ш' to "sh", 'щ' to "sch", 'ъ' to "", 'ы' to "y", 'ь' to "",
            'э' to "e", 'ю' to "yu", 'я' to "ya"
        )
        val sb = StringBuilder()
        for (ch in input.lowercase()) {
            sb.append(map[ch] ?: ch)
        }
        return sb.toString()
    }

    private fun openApp(context: Context, appQuery: String): String {
        val q = appQuery.lowercase().trim()
        val aliases = mapOf(
            "тг" to "telegram", "телега" to "telegram", "телеграм" to "telegram",
            "ютуб" to "youtube", "youtube" to "youtube",
            "вк" to "vkontakte", "вконтакте" to "vkontakte",
            "рутуб" to "rutube", "ватсап" to "whatsapp", "вацап" to "whatsapp",
            "хром" to "chrome", "браузер" to "chrome",
            "камера" to "camera", "настройки" to "settings",
            "проводник" to "files", "термукс" to "termux", "галерея" to "gallery",
            "дискорд" to "discord", "спотифай" to "spotify", "яндекс музыка" to "yandex.music",
            "калькулятор" to "calculator", "часы" to "clock", "будильник" to "clock",
            "контакты" to "contacts", "телефон" to "dialer", "сообщения" to "messaging"
        )

        val primaryWord = aliases[q] ?: q
        val latinWord = transliterateRuToEn(primaryWord)
        val pm = context.packageManager
        val packages = pm.getInstalledApplications(PackageManager.GET_META_DATA)

        var bestPackage: String? = null
        var bestLabel = appQuery

        for (appInfo in packages) {
            val label = pm.getApplicationLabel(appInfo).toString()
            val pkg = appInfo.packageName
            val lLow = label.lowercase()
            val pLow = pkg.lowercase()
            if (lLow.contains(primaryWord) || pLow.contains(primaryWord) ||
                lLow.contains(latinWord) || pLow.contains(latinWord)
            ) {
                if (pm.getLaunchIntentForPackage(pkg) != null) {
                    bestPackage = pkg
                    bestLabel = label
                    break
                }
            }
        }

        if (bestPackage != null) {
            val launchIntent = pm.getLaunchIntentForPackage(bestPackage)
            launchIntent?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(launchIntent)
            return "Запускаю $bestLabel, Сэр."
        }

        if (primaryWord == "youtube") return openUrl(context, "youtube.com")
        return "Приложение «$appQuery» не найдено на устройстве, Сэр."
    }

    private fun searchYouTube(context: Context, query: String): String {
        return try {
            val intent = Intent(Intent.ACTION_SEARCH).apply {
                setPackage("com.google.android.youtube")
                putExtra("query", query)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            "Ищу «$query» на YouTube, Сэр."
        } catch (e: Exception) {
            val encoded = Uri.encode(query)
            openUrl(context, "https://youtube.com")
        }
    }

    private fun openUrl(context: Context, rawUrl: String): String {
        return try {
            val prefix = "ht" + "tps://"
            val finalUrl = if (rawUrl.startsWith("ht")) rawUrl else (prefix + rawUrl)
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(finalUrl)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            "Открываю ссылку, Сэр."
        } catch (e: Exception) {
            "Не удалось открыть ссылку, Сэр: ${e.localizedMessage}"
        }
    }

    private fun toggleFlashlight(context: Context, mode: String): String {
        return try {
            val camManager = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
            val cameraId = camManager.cameraIdList.firstOrNull() ?: return "Вспышка не найдена, Сэр."
            val turnOn = when (mode.lowercase()) {
                "on", "вкл", "включить", "true" -> true
                "off", "выкл", "выключить", "false" -> false
                else -> !isTorchOn
            }
            camManager.setTorchMode(cameraId, turnOn)
            isTorchOn = turnOn
            if (turnOn) "Фонарик включён, Сэр." else "Фонарик выключен, Сэр."
        } catch (e: Exception) {
            "Ошибка фонарика, Сэр: ${e.localizedMessage}"
        }
    }
private fun findContactPhone(context: Context, query: String): String? {
        val cleanDigits = query.filter { it.isDigit() || it == '+' }
        if (cleanDigits.length >= 5) return cleanDigits

        if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) {
            return null
        }
        val cursor = context.contentResolver.query(
            ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
            arrayOf(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME, ContactsContract.CommonDataKinds.Phone.NUMBER),
            null, null, null
        )
        cursor?.use {
            val nameIdx = it.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME)
            val numIdx = it.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
            val qLow = query.lowercase().trim()
            while (it.moveToNext()) {
                val name = it.getString(nameIdx)?.lowercase() ?: ""
                if (name.contains(qLow)) {
                    return it.getString(numIdx)
                }
            }
        }
        return null
    }

    private fun makePhoneCall(context: Context, target: String): String {
        val phone = findContactPhone(context, target)
            ?: return "Не нашёл контакт «$target» или нет разрешения на доступ к контактам, Сэр."
        val hasCallPerm = ContextCompat.checkSelfPermission(context, Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED
        val action = if (hasCallPerm) Intent.ACTION_CALL else Intent.ACTION_DIAL
        val intent = Intent(action, Uri.parse("tel:$phone")).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
        context.startActivity(intent)
        return "Набираю $target ($phone), Сэр."
    }

    private fun sendSmsMessage(context: Context, target: String, text: String): String {
        val phone = findContactPhone(context, target)
            ?: return "Контакт «$target» не найден, Сэр."
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.SEND_SMS) == PackageManager.PERMISSION_GRANTED && text.isNotEmpty()) {
            return try {
                @Suppress("DEPRECATION")
                SmsManager.getDefault().sendTextMessage(phone, null, text, null, null)
                "СМС для $target отправлено, Сэр."
            } catch (e: Exception) {
                "Ошибка отправки СМС, Сэр: ${e.localizedMessage}"
            }
        }
        val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:$phone")).apply {
            putExtra("sms_body", text)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
        return "Открыл окно сообщения для $target, Сэр."
    }

    private fun typeTextOnScreen(text: String): String {
        val svc = JarvisAccessibilityService.instance
            ?: return "Включите службу доступности J.A.R.V.I.S. в настройках для ввода текста на экране, Сэр."
        return if (svc.typeTextIntoFocusedField(text)) {
            "Текст введён, Сэр."
        } else {
            "Не найдено активное текстовое поле на экране, Сэр."
        }
    }

    private fun adjustVolume(context: Context, mode: String): String {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        when (mode.lowercase()) {
            "up" -> am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_RAISE, AudioManager.FLAG_SHOW_UI)
            "down" -> am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_LOWER, AudioManager.FLAG_SHOW_UI)
            "mute" -> am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_MUTE, AudioManager.FLAG_SHOW_UI)
            "max" -> {
                val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
                am.setStreamVolume(AudioManager.STREAM_MUSIC, max, AudioManager.FLAG_SHOW_UI)
            }
        }
        return "Громкость отрегулирована, Сэр."
    }

    private fun controlMediaPlayback(context: Context, cmd: String): String {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val keyCode = when (cmd.lowercase()) {
            "next" -> KeyEvent.KEYCODE_MEDIA_NEXT
            "prev" -> KeyEvent.KEYCODE_MEDIA_PREVIOUS
            else -> KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
        }
        am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, keyCode))
        am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, keyCode))
        return "Команда плееру передана, Сэр."
    }

    private fun resolveStorageFile(relativePath: String): File {
        val root = Environment.getExternalStorageDirectory()
        val clean = relativePath.removePrefix("/sdcard/").removePrefix("/storage/emulated/0/").trimStart('/')
        return File(root, clean)
    }

    private fun createFolder(path: String): String {
        return try {
            val dir = resolveStorageFile(path)
            if (dir.exists() || dir.mkdirs()) "Папка «${dir.name}» создана, Сэр."
            else "Нет прав на создание папки, Сэр."
        } catch (e: Exception) { "Ошибка: ${e.localizedMessage}" }
    }

    private fun createFileWithContent(path: String, textContent: String): String {
        return try {
            val file = resolveStorageFile(path)
            file.parentFile?.mkdirs()
            file.writeText(textContent, Charsets.UTF_8)
            "Файл «${file.name}» сохранён, Сэр."
        } catch (e: Exception) { "Ошибка записи файла, Сэр." }
    }

    private fun deleteFileOrFolder(path: String): String {
        return try {
            val target = resolveStorageFile(path)
            if (!target.exists()) return "Объект «$path» не найден, Сэр."
            val ok = if (target.isDirectory) target.deleteRecursively() else target.delete()
            if (ok) "Объект «${target.name}» удалён, Сэр." else "Не удалось удалить объект, Сэр."
        } catch (e: Exception) { "Ошибка удаления: ${e.localizedMessage}" }
    }

    private fun uninstallApp(context: Context, appQuery: String): String {
        val q = appQuery.lowercase().trim()
        val pm = context.packageManager
        val targetPkg = pm.getInstalledApplications(0).firstOrNull {
            pm.getApplicationLabel(it).toString().lowercase().contains(q) || it.packageName.lowercase().contains(q)
        }?.packageName ?: return "Приложение «$appQuery» не найдено, Сэр."

        if (runRootCommand("pm uninstall $targetPkg")) return "Приложение $targetPkg удалено через Root, Сэр."
        val intent = Intent(Intent.ACTION_DELETE, Uri.parse("package:$targetPkg")).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
        context.startActivity(intent)
        return "Открыл удаление $targetPkg, Сэр."
    }

    private fun downloadFile(context: Context, url: String, fileName: String): String {
        return try {
            val cleanName = if (fileName.isBlank()) "jarvis_${System.currentTimeMillis()}" else fileName
            val req = DownloadManager.Request(Uri.parse(url))
                .setTitle(cleanName)
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                .setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, cleanName)
            (context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager).enqueue(req)
            "Загрузка «$cleanName» запущена, Сэр."
        } catch (e: Exception) { "Ошибка загрузки: ${e.localizedMessage}" }
    }

    private fun openSystemSettings(context: Context, section: String): String {
        val action = when (section.lowercase()) {
            "wifi" -> Settings.ACTION_WIFI_SETTINGS
            "bluetooth" -> Settings.ACTION_BLUETOOTH_SETTINGS
            "sound" -> Settings.ACTION_SOUND_SETTINGS
            "display" -> Settings.ACTION_DISPLAY_SETTINGS
            "apps" -> Settings.ACTION_APPLICATION_SETTINGS
            else -> Settings.ACTION_SETTINGS
        }
        context.startActivity(Intent(action).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) })
        return "Открываю настройки, Сэр."
    }

    private fun handlePowerAction(context: Context, mode: String): String {
        val m = mode.lowercase()
        if (m.contains("reboot") && runRootCommand("reboot")) return "Перезагружаю устройство, Сэр."
        if (m.contains("shutdown") && runRootCommand("reboot -p")) return "Выключаю устройство, Сэр."
        val ok = JarvisAccessibilityService.instance?.openPowerMenu() ?: false
        return if (ok) "Открыл меню питания, Сэр." else "Включите службу доступности J.A.R.V.I.S. в настройках, Сэр."
    }

    private fun handleNavigation(cmd: String): String {
        val s = JarvisAccessibilityService.instance ?: return "Включите службу доступности J.A.R.V.I.S., Сэр."
        return when (cmd.lowercase()) {
            "back" -> { s.performBack(); "Возврат назад, Сэр." }
            "home" -> { s.performHome(); "Главный экран, Сэр." }
            "recents" -> { s.performRecents(); "Недавние приложения, Сэр." }
            "screenshot" -> { s.takeScreenshotAction(); "Снимок экрана сделан, Сэр." }
            else -> "Неизвестное действие, Сэр."
        }
    }

    private fun runRootCommand(command: String): Boolean {
        return try { Runtime.getRuntime().exec(arrayOf("su", "-c", command)).waitFor() == 0 } catch (_: Exception) { false }
    }
}
