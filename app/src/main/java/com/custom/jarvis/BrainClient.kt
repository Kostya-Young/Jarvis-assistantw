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
        .connectTimeout(25, TimeUnit.SECONDS)
        .readTimeout(50, TimeUnit.SECONDS)
        .build()

    private val SYSTEM_PROMPT = """
Ты — ДЖАРВИС (J.A.R.V.I.S.), персональный ИИ-ассистент из фильма Железный человек.
Общайся на русском языке, обращайся к пользователю «Сэр», отвечай уверенно, лаконично и без смайликов.

Если пользователь просит создать файл с кодом/текстом или выполнить сложное действие на телефоне, верни ТОЛЬКО валидный JSON-объект без markdown-обёрток в формате:
{"action": "...", "target": "...", "content": "...", "reply": "..."}

Доступные action:
- "create_file" (target: путь к файлу, например "JarvisProjects/script.py", content: полный готовый код или текст)
- "create_folder" (target: путь к папке)
- "open_app" (target: имя приложения)
- "youtube_search" (target: запрос для YouTube)
- "open_url" (target: адрес сайта)
- "flashlight" (target: "on", "off", "toggle")
- "delete_path" (target: путь)
- "uninstall_app" (target: имя программы)
- "download_file" (target: URL, content: имя файла)
- "settings" (target: "wifi", "bluetooth", "sound", "display", "apps", "main")
- "power" (target: "reboot", "shutdown", "menu")
- "nav" (target: "back", "home", "recents", "screenshot")

На любые обычные вопросы, просьбы объяснить, помочь или поболтать отвечай обычным текстом (НЕ JSON).
""".trimIndent()

    fun processRequest(context: Context, userText: String): String {
        // 1. Сначала проверяем локальное управление телефоном без ключей и интернета
        val localResult = LocalCommandParser.tryExecuteLocal(context, userText)
        if (localResult != null) {
            return localResult
        }

        // 2. Если это не локальная команда — запускаем умный роутер ИИ с автопереключением
        val prefs = context.getSharedPreferences("jarvis_prefs", Context.MODE_PRIVATE)
        val providers = buildProviderQueue(prefs)

        if (providers.isEmpty()) {
            JarvisLogger.log(context, "AI", "Нет ни одного заполненного ключа ИИ")
            return "Сэр, локально такая команда не распознана, а ключи ИИ-сервисов ещё не добавлены в настройках."
        }

        for (provider in providers) {
            JarvisLogger.log(context, "AI", "Пробую провайдер: ${provider.name} (${provider.model})")
            val responseText = callProvider(provider, userText)
            if (responseText != null) {
                JarvisLogger.log(context, "AI", "Успешный ответ от ${provider.name}")
                return handleAiOutput(context, responseText)
            } else {
                JarvisLogger.log(context, "FALLBACK", "${provider.name} недоступен или кончились токены, переключаюсь дальше...")
            }
        }

        return "Сэр, все настроенные ИИ-сервисы временно недоступны или исчерпали лимит токенов. Проверьте вкладку «Логи»."
    }

    private data class AiProvider(
        val type: String,
        val name: String,
        val url: String,
        val apiKey: String,
        val model: String
    )

    private fun buildProviderQueue(prefs: android.content.SharedPreferences): List<AiProvider> {
        val list = mutableListOf<AiProvider>()
        val h = "ht" + "tps://"

        val cfId = prefs.getString("cf_account_id", "")?.trim() ?: ""
        val cfToken = prefs.getString("cf_api_token", "")?.trim() ?: ""
        val cfModel = prefs.getString("cf_model", "@cf/meta/llama-3.3-70b-instruct-fp8-fast")?.trim() ?: "@cf/meta/llama-3.3-70b-instruct-fp8-fast"
        if (cfId.isNotEmpty() && cfToken.isNotEmpty()) {
            val d = "api." + "cloudflare" + ".com"
            list.add(AiProvider("cloudflare", "Cloudflare AI", "$h$d/client/v4/accounts/$cfId/ai/run/$cfModel", cfToken, cfModel))
        }

        val orKey = prefs.getString("or_api_key", "")?.trim() ?: ""
        val orModel = prefs.getString("or_model", "openrouter/free")?.trim() ?: "openrouter/free"
        if (orKey.isNotEmpty()) {
            val d = "openrouter" + ".ai"
            list.add(AiProvider("openai", "OpenRouter", "$h$d/api/v1/chat/completions", orKey, orModel))
        }

        val groqKey = prefs.getString("groq_api_key", "")?.trim() ?: ""
        val groqModel = prefs.getString("groq_model", "llama-3.3-70b-versatile")?.trim() ?: "llama-3.3-70b-versatile"
        if (groqKey.isNotEmpty()) {
            val d = "api." + "groq" + ".com"
            list.add(AiProvider("openai", "Groq", "$h$d/openai/v1/chat/completions", groqKey, groqModel))
        }

        val gemKey = prefs.getString("gemini_api_key", "")?.trim() ?: ""
        val gemModel = prefs.getString("gemini_model", "gemini-2.0-flash")?.trim() ?: "gemini-2.0-flash"
        if (gemKey.isNotEmpty()) {
            val d = "generativelanguage." + "googleapis" + ".com"
            list.add(AiProvider("gemini", "Google Gemini", "$h$d/v1beta/models/$gemModel:generateContent?key=$gemKey", gemKey, gemModel))
        }

        val customUrl = prefs.getString("custom_api_url", "")?.trim() ?: ""
        val customKey = prefs.getString("custom_api_key", "")?.trim() ?: ""
        val customModel = prefs.getString("custom_model", "deepseek-chat")?.trim() ?: "deepseek-chat"
        if (customUrl.isNotEmpty() && customKey.isNotEmpty()) {
            list.add(AiProvider("openai", "Custom API", customUrl, customKey, customModel))
        }

        return list
    }
private fun callProvider(p: AiProvider, userText: String): String? {
        return try {
            val bodyStr = when (p.type) {
                "gemini" -> {
                    val parts = JSONArray().put(JSONObject().put("text", "\(SYSTEM_PROMPT\n\nЗапрос пользователя: \)userText"))
                    val contents = JSONArray().put(JSONObject().put("parts", parts))
                    JSONObject().put("contents", contents).toString()
                }
                else -> {
                    val messages = JSONArray().apply {
                        put(JSONObject().put("role", "system").put("content", SYSTEM_PROMPT))
                        put(JSONObject().put("role", "user").put("content", userText))
                    }
                    JSONObject().apply {
                        put("model", p.model)
                        put("messages", messages)
                        put("max_tokens", 2048)
                    }.toString()
                }
            }

            val reqBuilder = Request.Builder()
                .url(p.url)
                .post(bodyStr.toRequestBody("application/json".toMediaType()))

            if (p.type != "gemini") {
                reqBuilder.addHeader("Authorization", "Bearer \${p.apiKey}")
            }

            client.newCall(reqBuilder.build()).execute().use { resp ->
                val raw = resp.body?.string() ?: ""
                if (!resp.isSuccessful) {
                    return null
                }
                val json = JSONObject(raw)
                when (p.type) {
                    "cloudflare" -> json.optJSONObject("result")?.optString("response")?.trim()
                    "gemini" -> json.optJSONArray("candidates")
                        ?.optJSONObject(0)
                        ?.optJSONObject("content")
                        ?.optJSONArray("parts")
                        ?.optJSONObject(0)
                        ?.optString("text")?.trim()
                    else -> json.optJSONArray("choices")
                        ?.optJSONObject(0)
                        ?.optJSONObject("message")
                        ?.optString("content")?.trim()
                }
            }
        } catch (e: Exception) {
            null
        }
    }

    private fun handleAiOutput(context: Context, aiText: String): String {
        val clean = aiText
            .removePrefix("```json")
            .removePrefix("```")
            .removeSuffix("```")
            .trim()

        if (clean.startsWith("{") && clean.endsWith("}")) {
            try {
                val cmdObj = JSONObject(clean)
                if (cmdObj.has("action")) {
                    val execResult = CommandExecutor.execute(context, cmdObj)
                    val customReply = cmdObj.optString("reply", "")
                    return if (customReply.isNotEmpty()) "$customReply\n$execResult" else execResult
                }
            } catch (_: Exception) {
            }
        }
        return aiText
    }
}
