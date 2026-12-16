package com.custom.jarvis

import android.content.Context
import org.json.JSONObject

object LocalCommandParser {

    fun tryExecuteLocal(context: Context, rawInput: String): String? {
        val text = rawInput.trim()
        val lower = text.lowercase()

        // 1. Фонарик
        if (lower.contains("фонарик") || lower.contains("вспышк")) {
            val mode = when {
                lower.contains("выкл") || lower.contains("погаси") -> "off"
                lower.contains("вкл") || lower.contains("зажги") -> "on"
                else -> "toggle"
            }
            JarvisLogger.log(context, "LOCAL", "Фонарик -> $mode")
            return CommandExecutor.execute(context, JSONObject().put("action", "flashlight").put("target", mode))
        }

        // 2. Поиск видео на YouTube
        val ytPrefixes = listOf("найди на ютубе ", "включи на ютубе ", "поищи на ютубе ", "youtube ", "ютуб ")
        for (p in ytPrefixes) {
            if (lower.startsWith(p) && lower.length > p.length) {
                val query = text.substring(p.length).trim()
                JarvisLogger.log(context, "LOCAL", "Поиск YouTube -> $query")
                return CommandExecutor.execute(context, JSONObject().put("action", "youtube_search").put("target", query))
            }
        }

        // 3. Создание папки
        val folderPrefixes = listOf("создай папку ", "новая папка ", "сделай папку ")
        for (p in folderPrefixes) {
            if (lower.startsWith(p) && lower.length > p.length) {
                val folderName = text.substring(p.length).trim()
                JarvisLogger.log(context, "LOCAL", "Создание папки -> $folderName")
                return CommandExecutor.execute(context, JSONObject().put("action", "create_folder").put("target", folderName))
            }
        }

        // 4. Простое создание файла без сложной генерации кода ИИ
        if (lower.startsWith("создай файл ") && !lower.contains("с кодом") && !lower.contains("напиши код")) {
            val rest = text.substring("создай файл ".length).trim()
            val parts = rest.split(" с текстом ", ignoreCase = true, limit = 2)
            val fileName = parts[0].trim()
            val fileBody = if (parts.size > 1) parts[1] else ""
            JarvisLogger.log(context, "LOCAL", "Создание файла -> $fileName")
            return CommandExecutor.execute(
                context,
                JSONObject().put("action", "create_file").put("target", fileName).put("content", fileBody)
            )
        }

        // 5. Удаление приложения или файла
        if (lower.startsWith("удали приложение ") || lower.startsWith("удали программу ")) {
            val appName = text.substringAfter(" ").substringAfter(" ").trim()
            JarvisLogger.log(context, "LOCAL", "Удаление приложения -> $appName")
            return CommandExecutor.execute(context, JSONObject().put("action", "uninstall_app").put("target", appName))
        }
        if (lower.startsWith("удали файл ") || lower.startsWith("удали папку ")) {
            val path = text.substringAfter(" ").substringAfter(" ").trim()
            JarvisLogger.log(context, "LOCAL", "Удаление пути -> $path")
            return CommandExecutor.execute(context, JSONObject().put("action", "delete_path").put("target", path))
        }

        // 6. Системные настройки
        if (lower.contains("настройк") || lower.startsWith("включи вайфай") || lower.startsWith("открой вайфай") || lower.startsWith("открой блютуз")) {
            val sec = when {
                lower.contains("вайфай") || lower.contains("wi-fi") || lower.contains("wifi") -> "wifi"
                lower.contains("блютуз") || lower.contains("bluetooth") -> "bluetooth"
                lower.contains("звук") || lower.contains("громкост") -> "sound"
                lower.contains("экран") || lower.contains("яркость") -> "display"
                lower.contains("приложен") -> "apps"
                else -> "main"
            }
            JarvisLogger.log(context, "LOCAL", "Настройки -> $sec")
            return CommandExecutor.execute(context, JSONObject().put("action", "settings").put("target", sec))
        }

        // 7. Навигация и питание
        if (lower == "назад" || lower == "вернись назад") {
            return CommandExecutor.execute(context, JSONObject().put("action", "nav").put("target", "back"))
        }
        if (lower == "домой" || lower == "на главный экран" || lower == "сверни все") {
            return CommandExecutor.execute(context, JSONObject().put("action", "nav").put("target", "home"))
        }
        if (lower.contains("скриншот") || lower.contains("снимок экрана")) {
            return CommandExecutor.execute(context, JSONObject().put("action", "nav").put("target", "screenshot"))
        }
        if (lower.contains("перезагрузи телефон") || lower.contains("перезагрузка")) {
            return CommandExecutor.execute(context, JSONObject().put("action", "power").put("target", "reboot"))
        }
        if (lower.contains("выключи телефон") || lower.contains("меню питания")) {
            return CommandExecutor.execute(context, JSONObject().put("action", "power").put("target", "shutdown"))
        }

        // 8. Открытие любого приложения (должно идти последним среди префиксов «открой»)
        val openPrefixes = listOf("открой ", "запусти ", "включи ", "старт ")
        for (p in openPrefixes) {
            if (lower.startsWith(p) && lower.length > p.length) {
                val targetApp = text.substring(p.length).trim()
                JarvisLogger.log(context, "LOCAL", "Запуск приложения -> $targetApp")
                return CommandExecutor.execute(context, JSONObject().put("action", "open_app").put("target", targetApp))
            }
        }

        // Не найдено среди локальных команд -> передаём в нейросеть
        return null
    }
}
