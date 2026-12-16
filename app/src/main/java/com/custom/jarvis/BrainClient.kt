package com.custom.jarvis

import android.content.Context
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

object BrainClient {

    private val client = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build()

    private val SYSTEM_PROMPT = """
Ты — ДЖАРВИС (J.A.R.V.I.S.), персональный ИИ-ассистент из фильма Железный человек.
Общайся на русском языке, обращайся к пользователю «Сэр», отвечай уверенно, лаконично и без смайликов.

Если пользователь просит выполнить действие на телефоне или с файлами, верни ТОЛЬКО валидный JSON-объект без markdown-обёрток (без ```json) в формате:
{"action": "...", "target": "...", "content": "...", "reply": "..."}

Доступные значения action:
1. "open_app" — открыть приложение (target: название приложения, например "telegram", "youtube", "настройки", "камера").
2. "youtube_search" — найти видео на YouTube (target: поисковый запрос).
3. "open_url" — открыть сайт (target: адрес сайта).
4. "flashlight" — фонарик (target: "on", "off" или "toggle").
5. "create_folder" — создать папку в памяти телефона (target: путь, например "JarvisProjects/Test").
6. "create_file" — создать файл и записать в него текст или код (target: путь к файлу, например "JarvisProjects/script.py", content: полный готовый код или текст для записи в файл).
7. "delete_path" — удалить файл или папку (target: путь к файлу/папке).
8. "uninstall_app" — удалить приложение (target: название программы).
9. "download_file" — скачать файл по прямой ссылке (target: URL, content: имя файла).
10. "settings" — открыть раздел настроек (target: "wifi", "bluetooth", "sound", "display", "apps" или "main").
11. "power" — питание устройства (target: "reboot" для перезагрузки, "shutdown" для выключения, "menu" для меню питания).
12. "nav" — навигация по экрану (target: "back", "home", "recents", "screenshot").

Если пользователь просто задаёт вопрос, просит совет или общается без команды управления устройством/файлами — отвечай обычным текстом (НЕ JSON).
""".trimIndent()

    fun askAndAct(context: Context, accountId: String, token: String, model: String, userText: String): String {
        return try {
            val proto = "ht" + "tps://"
            val domain = "api." + "cloudflare" + ".com"
            val url = "protodomain/client/v4/accounts/accountId/ai/run/model"

            val messages = JSONArray().apply {
                put(JSONObject().apply {
                    put("role", "system")
                    put("content", SYSTEM_PROMPT)
                })
                put(JSONObject().apply {
                    put("role", "user")
                    put("content", userText)
                })
            }

            val bodyJson = JSONObject().apply {
                put("messages", messages)
                put("max_tokens", 2048)
            }

            val request = Request.Builder()
                .url(url)
                .addHeader("Authorization", "Bearer \$token")
                .post(bodyJson.toString().toRequestBody("application/json".toMediaType()))
                .build()

            client.newCall(request).execute().use { response ->
                val raw = response.body?.string() ?: ""
                if (!response.isSuccessful) {
                    return "Ошибка связи с сервером ИИ (\${response.code}), Сэр. Проверьте ключи в настройках."
                }
                val json = JSONObject(raw)
                val aiText = json.optJSONObject("result")?.optString("response")?.trim()
                    ?: return "Пустой ответ от нейросети, Сэр."

                val cleanJsonCandidate = aiText
                    .removePrefix("```json")
                    .removePrefix("```")
                    .removeSuffix("```")
                    .trim()

                if (cleanJsonCandidate.startsWith("{") && cleanJsonCandidate.endsWith("}")) {
                    try {
                        val cmdObj = JSONObject(cleanJsonCandidate)
                        if (cmdObj.has("action")) {
                            val execResult = CommandExecutor.execute(context, cmdObj)
                            val customReply = cmdObj.optString("reply", "")
                            return if (customReply.isNotEmpty()) "$customReply\n$execResult" else execResult
                        }
                    } catch (_: Exception) {
                        // Если это не команда, отдаём как обычный текст
                    }
                }
                aiText
            }
        } catch (e: Exception) {
            "Сбой соединения, Сэр: ${e.localizedMessage}"
        }
    }
}
