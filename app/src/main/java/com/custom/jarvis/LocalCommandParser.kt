package com.custom.jarvis

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

object LocalCommandParser {

    fun getBuiltinCommandsHelp(): String {
        return """
• Приложения: «открой телеграм / ютуб / вк / дискорд / спотифай / настройки»
• Видео: «найди на ютубе [запрос]»
• Звонки: «позвони [имя контакта или номер]»
• СМС: «напиши смс [имя] с текстом [сообщение]»
• Ввод текста на экране: «напиши текст [фраза]»
• Фонарик: «включи фонарик» / «выключи фонарик»
• Файлы и папки: «создай папку [имя]», «создай файл [имя] с текстом [текст]», «удали файл/папку [имя]»
• Удаление программ: «удали приложение [название]»
• Настройки: «открой вайфай / блютуз / звук / экран / приложения»
• Звук и плеер: «прибавь громкость», «сделай тише», «выключи звук», «пауза», «следующий трек»
• Навигация и питание: «назад», «домой», «сделай скриншот», «перезагрузи телефон», «выключи телефон»
        """.trimIndent()
    }

    fun getCustomCommands(context: Context): MutableList<Pair<String, String>> {
        val prefs = context.getSharedPreferences("jarvis_prefs", Context.MODE_PRIVATE)
        val raw = prefs.getString("custom_commands_json", "[]") ?: "[]"
        val list = mutableListOf<Pair<String, String>>()
        try {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                list.add(obj.getString("trigger") to obj.getString("response"))
            }
        } catch (_: Exception) {}
        return list
    }

    fun addCustomCommand(context: Context, trigger: String, response: String) {
        val list = getCustomCommands(context)
        list.add(trigger.lowercase().trim() to response.trim())
        val arr = JSONArray()
        list.forEach { (t, r) -> arr.put(JSONObject().put("trigger", t).put("response", r)) }
        context.getSharedPreferences("jarvis_prefs", Context.MODE_PRIVATE)
            .edit().putString("custom_commands_json", arr.toString()).apply()
    }

    fun tryExecuteLocal(context: Context, rawInput: String): String? {
        val text = rawInput.trim()
        val lower = text.lowercase()

        // 0. Проверяем пользовательские команды из настроек
        for ((trigger, response) in getCustomCommands(context)) {
            if (lower == trigger || lower.contains(trigger)) {
                JarvisLogger.log(context, "CUSTOM", "Сработала своя команда: $trigger")
                return response
            }
        }

        // 1. Звонки
        val callPrefixes = listOf("позвони ", "набери ", "вызов ")
        for (p in callPrefixes) {
            if (lower.startsWith(p) && lower.length > p.length) {
                val target = text.substring(p.length).trim()
                JarvisLogger.log(context, "LOCAL", "Звонок -> $target")
                return CommandExecutor.execute(context, JSONObject().put("action", "call").put("target", target))
            }
        }

        // 2. Отправка СМС
        if (lower.startsWith("напиши смс ") || lower.startsWith("отправь смс ")) {
            val rest = text.substringAfter("смс ").trim()
            val parts = rest.split(" с текстом ", ignoreCase = true, limit = 2)
            val target = parts[0].trim()
            val msg = if (parts.size > 1) parts[1] else ""
            JarvisLogger.log(context, "LOCAL", "СМС -> $target")
            return CommandExecutor.execute(context, JSONObject().put("action", "sms").put("target", target).put("content", msg))
        }

        // 3. Ввод текста в активное поле на экране
        if (lower.startsWith("напиши текст ") || lower.startsWith("введи текст ")) {
            val payload = text.substringAfter("текст ").trim()
            JarvisLogger.log(context, "LOCAL", "Ввод текста на экране")
            return CommandExecutor.execute(context, JSONObject().put("action", "type_text").put("target", payload))
        }

        // 4. Громкость и плеер
        if (lower.contains("прибавь громкост") || lower.contains("громче")) {
            return CommandExecutor.execute(context, JSONObject().put("action", "volume").put("target", "up"))
        }
        if (lower.contains("убавь громкост") || lower.contains("сделай тише") || lower == "тише") {
            return CommandExecutor.execute(context, JSONObject().put("action", "volume").put("target", "down"))
        }
        if (lower.contains("выключи звук") || lower.contains("без звука")) {
            return CommandExecutor.execute(context, JSONObject().put("action", "volume").put("target", "mute"))
        }
        if (lower.contains("полная громкост") || lower.contains("максимальная громкост")) {
            return CommandExecutor.execute(context, JSONObject().put("action", "volume").put("target", "max"))
        }
        if (lower == "пауза" || lower == "поставь на паузу" || lower == "продолжи" || lower == "играй") {
            return CommandExecutor.execute(context, JSONObject().put("action", "media").put("target", "toggle"))
        }
        if (lower.contains("следующий трек") || lower == "дальше") {
            return CommandExecutor.execute(context, JSONObject().put("action", "media").put("target", "next"))
        }
        if (lower.contains("предыдущий трек") || lower == "предыдущий") {
            return CommandExecutor.execute(context, JSONObject().put("action", "media").put("target", "prev"))
        }

        // 5. Фонарик
        if (lower.contains("фонарик") || lower.contains("вспышк")) {
            val mode = when {
                lower.contains("выкл") || lower.contains("погаси") -> "off"
                lower.contains("вкл") || lower.contains("зажги") -> "on"
                else -> "toggle"
            }
            return CommandExecutor.execute(context, JSONObject().put("action", "flashlight").put("target", mode))
        }

        // 6. Поиск на YouTube
        val ytPrefixes = listOf("найди на ютубе ", "включи на ютубе ", "поищи на ютубе ", "youtube ", "ютуб ")
        for (p in ytPrefixes) {
            if (lower.startsWith(p) && lower.length > p.length) {
                val query = text.substring(p.length).trim()
                return CommandExecutor.execute(context, JSONObject().put("action", "youtube_search").put("target", query))
            }
        }

        // 7. Создание папок и файлов
        val folderPrefixes = listOf("создай папку ", "новая папка ", "сделай папку ")
        for (p in folderPrefixes) {
            if (lower.startsWith(p) && lower.length > p.length) {
                val folderName = text.substring(p.length).trim()
                return CommandExecutor.execute(context, JSONObject().put("action", "create_folder").put("target", folderName))
            }
        }
        if (lower.startsWith("создай файл ") && !lower.contains("с кодом") && !lower.contains("напиши код")) {
            val rest = text.substring("создай файл ".length).trim()
            val parts = rest.split(" с текстом ", ignoreCase = true, limit = 2)
            val fileName = parts[0].trim()
            val fileBody = if (parts.size > 1) parts[1] else ""
            return CommandExecutor.execute(context, JSONObject().put("action", "create_file").put("target", fileName).put("content", fileBody))
        }

        // 8. Удаление программ и файлов
        if (lower.startsWith("удали приложение ") || lower.startsWith("удали программу ")) {
            val appName = text.substringAfter(" ").substringAfter(" ").trim()
            return CommandExecutor.execute(context, JSONObject().put("action", "uninstall_app").put("target", appName))
        }
        if (lower.startsWith("удали файл ") || lower.startsWith("удали папку ")) {
            val path = text.substringAfter(" ").substringAfter(" ").trim()
            return CommandExecutor.execute(context, JSONObject().put("action", "delete_path").put("target", path))
        }

        // 9. Настройки, навигация, питание
        if (lower.contains("настройк") || lower.startsWith("включи вайфай") || lower.startsWith("открой вайфай") || lower.startsWith("открой блютуз")) {
            val sec = when {
                lower.contains("вайфай") || lower.contains("wifi") -> "wifi"
                lower.contains("блютуз") || lower.contains("bluetooth") -> "bluetooth"
                lower.contains("звук") || lower.contains("громкост") -> "sound"
                lower.contains("экран") || lower.contains("яркость") -> "display"
                lower.contains("приложен") -> "apps"
                else -> "main"
            }
            return CommandExecutor.execute(context, JSONObject().put("action", "settings").put("target", sec))
        }
        if (lower == "назад" || lower == "вернись назад") return CommandExecutor.execute(context, JSONObject().put("action", "nav").put("target", "back"))
        if (lower == "домой" || lower == "на главный экран") return CommandExecutor.execute(context, JSONObject().put("action", "nav").put("target", "home"))
        if (lower.contains("скриншот")) return CommandExecutor.execute(context, JSONObject().put("action", "nav").put("target", "screenshot"))
        if (lower.contains("перезагрузи телефон")) return CommandExecutor.execute(context, JSONObject().put("action", "power").put("target", "reboot"))
        if (lower.contains("выключи телефон")) return CommandExecutor.execute(context, JSONObject().put("action", "power").put("target", "shutdown"))

        // 10. Запуск любого приложения
        val openPrefixes = listOf("открой ", "запусти ", "включи ", "старт ")
        for (p in openPrefixes) {
            if (lower.startsWith(p) && lower.length > p.length) {
                val targetApp = text.substring(p.length).trim()
                return CommandExecutor.execute(context, JSONObject().put("action", "open_app").put("target", targetApp))
            }
        }

        return null
    }
}
