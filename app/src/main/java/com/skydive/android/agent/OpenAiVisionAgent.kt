package com.skydive.android.agent

import android.graphics.Bitmap
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL

data class AgentAction(
    val action: String,
    val text: String? = null,
    val x: Int = 0, val y: Int = 0,
    val x1: Int = 0, val y1: Int = 0, val x2: Int = 0, val y2: Int = 0,
    val ms: Long = 700, val message: String? = null
)

enum class AiApiFormat { RESPONSES, CHAT_COMPLETIONS }

class OpenAiVisionAgent(
    private val apiKey: String,
    private val model: String,
    private val baseUrl: String = "https://api.openai.com/v1",
    private val format: AiApiFormat = AiApiFormat.RESPONSES
) {
    fun decide(goal: String, ui: List<UiElement>, screenshot: Bitmap?): AgentAction {
        val tree = JSONArray()
        ui.take(120).forEach { e ->
            tree.put(JSONObject().apply {
                putOpt("text", e.text)
                putOpt("description", e.contentDescription)
                putOpt("package", e.packageName)
                put("clickable", e.clickable)
                put("editable", e.editable)
                put("enabled", e.enabled)
                put("x", e.x); put("y", e.y); put("w", e.width); put("h", e.height)
            })
        }

        val instruction = "You are SkyDive, an Android computer-use agent. Goal: " + goal +
            ". Inspect BOTH the screenshot and accessibility tree. Return exactly ONE action. " +
            "Allowed: tap_text, tap, type_text, swipe, back, wait, done. " +
            "tap_text uses text; tap uses x,y; type_text uses text; swipe uses x1,y1,x2,y2,ms; " +
            "wait uses ms; done uses message. Prefer tap_text. Never invent labels. " +
            "Do not purchase, send, delete, submit, or confirm a consequential action unless explicitly requested."

        return when (format) {
            AiApiFormat.RESPONSES -> parse(callResponses(instruction, tree, screenshot))
            AiApiFormat.CHAT_COMPLETIONS -> parse(callChatCompletions(instruction, tree, screenshot))
        }
    }

    private fun callResponses(instruction: String, tree: JSONArray, screenshot: Bitmap?): String {
        val content = JSONArray().put(JSONObject().apply {
            put("type", "input_text")
            put("text", instruction + "\nACCESSIBILITY_TREE:\n" + tree.toString())
        })
        if (screenshot != null) content.put(JSONObject().apply {
            put("type", "input_image")
            put("image_url", "data:image/jpeg;base64," + encode(screenshot))
        })

        val body = JSONObject().apply {
            put("model", model)
            put("input", JSONArray().put(JSONObject().apply {
                put("role", "user")
                put("content", content)
            }))
            put("max_output_tokens", 500)
        }

        val root = post(body, endpoint("/responses"))
        return root.optString("output_text").ifBlank { extractResponsesText(root) }
    }

    private fun callChatCompletions(instruction: String, tree: JSONArray, screenshot: Bitmap?): String {
        val content = JSONArray().put(JSONObject().apply {
            put("type", "text")
            put("text", instruction + "\nACCESSIBILITY_TREE:\n" + tree.toString())
        })
        if (screenshot != null) content.put(JSONObject().apply {
            put("type", "image_url")
            put("image_url", JSONObject().put("url", "data:image/jpeg;base64," + encode(screenshot)))
        })

        val body = JSONObject().apply {
            put("model", model)
            put("messages", JSONArray().put(JSONObject().apply {
                put("role", "user")
                put("content", content)
            }))
            put("max_tokens", 500)
            put("temperature", 0)
            put("stream", false)

            if (baseUrl.contains("openrouter.ai", ignoreCase = true)) {
                put("parallel_tool_calls", false)
                put("tool_choice", JSONObject().apply {
                    put("type", "function")
                    put("function", JSONObject().put("name", "android_action"))
                })
                put("tools", JSONArray().put(JSONObject().apply {
                    put("type", "function")
                    put("function", JSONObject().apply {
                        put("name", "android_action")
                        put("description", "Return exactly one Android UI action for the current screen.")
                        put("parameters", actionSchema())
                    })
                }))
            }
        }

        val root = post(body, endpoint("/chat/completions"))
        val choice = root.optJSONArray("choices")?.optJSONObject(0)
            ?: throw IllegalStateException("Provider returned no choices: " + root.toString().take(1200))
        val message = choice.optJSONObject("message")
            ?: throw IllegalStateException("Provider returned no message: " + root.toString().take(1200))

        val toolCalls = message.optJSONArray("tool_calls")
        if (toolCalls != null && toolCalls.length() > 0) {
            val args = toolCalls.optJSONObject(0)?.optJSONObject("function")?.optString("arguments")
            if (!args.isNullOrBlank()) return args
        }

        val contentText = message.optString("content").trim()
        if (contentText.isNotBlank()) return contentText

        throw IllegalStateException(
            "Provider returned no action. model=" + root.optString("model") +
                ", finish_reason=" + choice.optString("finish_reason") +
                ", response=" + root.toString().take(1600)
        )
    }

    private fun actionSchema(): JSONObject = JSONObject().apply {
        put("type", "object")
        put("additionalProperties", false)
        put("properties", JSONObject().apply {
            put("action", JSONObject().apply {
                put("type", "string")
                put("enum", JSONArray().put("tap_text").put("tap").put("type_text")
                    .put("swipe").put("back").put("wait").put("done"))
            })
            put("text", JSONObject().put("type", "string"))
            put("x", JSONObject().put("type", "integer"))
            put("y", JSONObject().put("type", "integer"))
            put("x1", JSONObject().put("type", "integer"))
            put("y1", JSONObject().put("type", "integer"))
            put("x2", JSONObject().put("type", "integer"))
            put("y2", JSONObject().put("type", "integer"))
            put("ms", JSONObject().put("type", "integer"))
            put("message", JSONObject().put("type", "string"))
        })
        put("required", JSONArray().put("action"))
    }

    private fun post(body: JSONObject, endpoint: String): JSONObject {
        val c = URL(endpoint).openConnection() as HttpURLConnection
        c.requestMethod = "POST"
        c.connectTimeout = 20000
        c.readTimeout = 60000
        c.doOutput = true
        c.setRequestProperty("Authorization", "Bearer " + apiKey)
        c.setRequestProperty("Content-Type", "application/json")
        if (baseUrl.contains("openrouter.ai", ignoreCase = true)) {
            c.setRequestProperty("HTTP-Referer", "https://github.com/yash1501-arch/SkydiveAndroid")
            c.setRequestProperty("X-Title", "SkyDive Android")
        }

        c.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
        val code = c.responseCode
        val stream = if (code in 200..299) c.inputStream else c.errorStream
        val raw = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
        c.disconnect()

        if (code !in 200..299) throw IllegalStateException("AI HTTP $code: " + raw.take(1600))
        return JSONObject(raw)
    }

    private fun endpoint(path: String): String {
        val root = baseUrl.trim().removeSuffix("/")
        if (root.endsWith("/responses") || root.endsWith("/chat/completions")) return root
        return root + path
    }

    private fun extractResponsesText(root: JSONObject): String {
        val output = root.optJSONArray("output") ?: return ""
        for (i in 0 until output.length()) {
            val contents = output.optJSONObject(i)?.optJSONArray("content") ?: continue
            for (j in 0 until contents.length()) {
                val item = contents.optJSONObject(j) ?: continue
                if (item.optString("type") == "output_text") return item.optString("text")
            }
        }
        return ""
    }

    private fun parse(raw: String): AgentAction {
        val fence = String.fromCharCode(96)
        val cleaned = raw.trim().removePrefix(fence + "json").removePrefix(fence).removeSuffix(fence).trim()
        val start = cleaned.indexOf('{')
        val end = cleaned.lastIndexOf('}')
        if (start < 0 || end <= start) throw IllegalStateException("AI returned invalid action JSON: " + raw.take(800))

        val json = JSONObject(cleaned.substring(start, end + 1))
        val action = json.optString("action").trim()
        if (action.isBlank()) throw IllegalStateException("AI action JSON is missing 'action': " + cleaned.take(800))

        return AgentAction(
            action = action,
            text = json.optString("text").takeIf { it.isNotBlank() },
            x = json.optInt("x"),
            y = json.optInt("y"),
            x1 = json.optInt("x1"),
            y1 = json.optInt("y1"),
            x2 = json.optInt("x2"),
            y2 = json.optInt("y2"),
            ms = json.optLong("ms", 700).coerceIn(100, 5000),
            message = json.optString("message").takeIf { it.isNotBlank() }
        )
    }

    private fun encode(bitmap: Bitmap): String {
        val w = 720
        val h = (bitmap.height * w.toFloat() / bitmap.width).toInt().coerceAtLeast(1)
        val scaled = Bitmap.createScaledBitmap(bitmap, w, h, true)
        val out = ByteArrayOutputStream()
        scaled.compress(Bitmap.CompressFormat.JPEG, 70, out)
        if (scaled !== bitmap) scaled.recycle()
        return Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
    }
}
