package com.custom.jarvis

import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.camera2.CameraManager
import android.net.Uri
import android.os.Environment
import android.provider.Settings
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
            else -> "Команда принята, Сэр, но действие '$action' пока не поддерживается."
        }
    }

    private fun openApp(context: Context, appQuery: String): String {
        val q = appQuery.lowercase().trim()
        val aliases = mapOf(
            "тг" to "telegram",
            "телега" to "telegram",
            "телеграм" to "telegram",
            "ютуб" to "youtube",
            "youtube" to "youtube",
            "вк" to "vkontakte",
            "вконтакте" to "vkontakte",
            "рутуб" to "rutube",
            "ватсап" to "whatsapp",
            "вацап" to "whatsapp",
            "хром" to "chrome",
            "браузер" to "chrome",
            "камера" to "camera",
            "настройки" to "settings",
            "проводник" to "files",
            "термукс" to "termux",
            "галерея" to "gallery"
        )

        val searchWord = aliases[q] ?: q
        val pm = context.packageManager
        val packages = pm.getInstalledApplications(PackageManager.GET_META_DATA)

        var bestPackage: String? = null
        var bestLabel = appQuery

        for (appInfo in packages) {
            val label = pm.getApplicationLabel(appInfo).toString()
            val pkg = appInfo.packageName
            if (label.lowercase().contains(searchWord) || pkg.lowercase().contains(searchWord)) {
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

        if (searchWord == "youtube") {
            return openUrl(context, "youtube.com")
        }

        return "Не удалось найти приложение «$appQuery» на устройстве, Сэр."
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
            "Открываю ссылку в браузере, Сэр."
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
            "Ошибка управления фонариком, Сэр: ${e.localizedMessage}"
        }
    }
private fun resolveStorageFile(relativePath: String): File {
        val root = Environment.getExternalStorageDirectory()
        val clean = relativePath.removePrefix("/sdcard/").removePrefix("/storage/emulated/0/").trimStart('/')
        return File(root, clean)
    }

    private fun createFolder(path: String): String {
        return try {
            val dir = resolveStorageFile(path)
            if (dir.exists() || dir.mkdirs()) {
                "Папка «${dir.name}» создана по пути ${dir.absolutePath}, Сэр."
            } else {
                "Не удалось создать папку, Сэр. Проверьте разрешение на доступ ко всем файлам в настройках."
            }
        } catch (e: Exception) {
            "Ошибка при создании папки, Сэр: ${e.localizedMessage}"
        }
    }

    private fun createFileWithContent(path: String, textContent: String): String {
        return try {
            val file = resolveStorageFile(path)
            file.parentFile?.mkdirs()
            file.writeText(textContent, Charsets.UTF_8)
            "Файл «${file.name}» создан и заполнен, Сэр. Путь: ${file.absolutePath}"
        } catch (e: Exception) {
            "Не удалось записать файл, Сэр. Убедитесь, что выдано разрешение «Доступ ко всем файлам»."
        }
    }

    private fun deleteFileOrFolder(path: String): String {
        return try {
            val target = resolveStorageFile(path)
            if (!target.exists()) return "Файл или папка «$path» не найдены, Сэр."
            val ok = if (target.isDirectory) target.deleteRecursively() else target.delete()
            if (ok) "Объект «${target.name}» удалён, Сэр." else "Не удалось удалить объект, Сэр."
        } catch (e: Exception) {
            "Ошибка удаления, Сэр: ${e.localizedMessage}"
        }
    }

    private fun uninstallApp(context: Context, appQuery: String): String {
        val q = appQuery.lowercase().trim()
        val pm = context.packageManager
        val targetPkg = pm.getInstalledApplications(0).firstOrNull {
            pm.getApplicationLabel(it).toString().lowercase().contains(q) || it.packageName.lowercase().contains(q)
        }?.packageName ?: return "Приложение «$appQuery» не найдено, Сэр."

        if (runRootCommand("pm uninstall $targetPkg")) {
            return "Приложение $targetPkg удалено через Root-доступ, Сэр."
        }

        val intent = Intent(Intent.ACTION_DELETE, Uri.parse("package:$targetPkg")).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
        return "Открыл системное окно удаления для $targetPkg, Сэр."
    }

    private fun downloadFile(context: Context, url: String, fileName: String): String {
        return try {
            val cleanName = if (fileName.isBlank()) "jarvis_download_${System.currentTimeMillis()}" else fileName
            val request = DownloadManager.Request(Uri.parse(url))
                .setTitle(cleanName)
                .setDescription("Загрузка через J.A.R.V.I.S.")
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                .setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, cleanName)
            val dm = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
            dm.enqueue(request)
            "Загрузка файла «$cleanName» запущена в папку Download, Сэр."
        } catch (e: Exception) {
            "Ошибка запуска загрузки, Сэр: ${e.localizedMessage}"
        }
    }

    private fun openSystemSettings(context: Context, section: String): String {
        val action = when (section.lowercase()) {
            "wifi", "вайфай" -> Settings.ACTION_WIFI_SETTINGS
            "bluetooth", "блютуз" -> Settings.ACTION_BLUETOOTH_SETTINGS
            "sound", "звук", "громкость" -> Settings.ACTION_SOUND_SETTINGS
            "display", "экран", "яркость" -> Settings.ACTION_DISPLAY_SETTINGS
            "apps", "приложения" -> Settings.ACTION_APPLICATION_SETTINGS
            else -> Settings.ACTION_SETTINGS
        }
        val intent = Intent(action).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
        context.startActivity(intent)
        return "Открываю нужный раздел настроек, Сэр."
    }

    private fun handlePowerAction(context: Context, mode: String): String {
        val m = mode.lowercase()
        if (m.contains("reboot") || m.contains("перезагруз")) {
            if (runRootCommand("reboot")) return "Выполняю перезагрузку системы, Сэр."
        }
        if (m.contains("shutdown") || m.contains("poweroff") || m.contains("выключ")) {
            if (runRootCommand("reboot -p")) return "Отключаю питание устройства, Сэр."
        }
        val ok = JarvisAccessibilityService.instance?.openPowerMenu() ?: false
        return if (ok) {
            "Открыл меню питания устройства, Сэр."
        } else {
            "Для управления питанием без Root включите J.A.R.V.I.S. в «Специальных возможностях» телефона, Сэр."
        }
    }

    private fun handleNavigation(cmd: String): String {
        val service = JarvisAccessibilityService.instance
            ?: return "Включите службу доступности J.A.R.V.I.S. в настройках телефона, Сэр."
        return when (cmd.lowercase()) {
            "back", "назад" -> { service.performBack(); "Выполнил возврат назад, Сэр." }
            "home", "домой" -> { service.performHome(); "Перешёл на главный экран, Сэр." }
            "recents", "недавние" -> { service.performRecents(); "Открыл список недавних приложений, Сэр." }
            "screenshot", "скриншот" -> { service.takeScreenshotAction(); "Сделал снимок экрана, Сэр." }
            else -> "Неизвестное навигационное действие, Сэр."
        }
    }

    private fun runRootCommand(command: String): Boolean {
        return try {
            val process = Runtime.getRuntime().exec(arrayOf("su", "-c", command))
            process.waitFor() == 0
        } catch (e: Exception) {
            false
        }
    }
}
