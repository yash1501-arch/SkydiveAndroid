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
        ui.take(100).forEach { e ->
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

        val instruction = "You control an Android phone. Goal: " + goal +
            ". Use the screenshot and accessibility tree. Return exactly one JSON object. " +
            "Allowed actions: tap_text, tap, type_text, swipe, back, wait, done. " +
            "For tap_text use text. For tap use x,y. For type_text use text. " +
            "For swipe use x1,y1,x2,y2,ms. For wait use ms. For done use message. " +
            "Prefer tap_text. Never invent labels. Do not purchase, send, delete, or submit unless the goal explicitly asks."

        return when (format) {
            AiApiFormat.RESPONSES -> parse(callResponses(instruction, tree, screenshot))
            AiApiFormat.CHAT_COMPLETIONS -> parse(callChatCompletions(instruction, tree, screenshot))
        }
    }

    private fun callResponses(instruction: String, tree: JSONArray, screenshot: Bitmap?): String {
        val content = JSONArray().put(JSONObject().apply {
            put("type", "input_text")
            put("text", instruction + "\nTREE:\n" + tree.toString())
        })
        if (screenshot != null) content.put(JSONObject().apply {
            put("type", "input_image")
            put("image_url", "data:image/jpeg;base64," + encode(screenshot))
        })
        val body = JSONObject().apply {
            put("model", model)
            put("input", JSONArray().put(JSONObject().apply {
                put("role", "user"); put("content", content)
            }))
            put("max_output_tokens", 350)
        }
        val root = post(body, endpoint("/responses"))
        return root.optString("output_text").ifBlank { extractResponsesText(root) }
    }

    private fun callChatCompletions(instruction: String, tree: JSONArray, screenshot: Bitmap?): String {
        val content = JSONArray().put(JSONObject().apply {
            put("type", "text")
            put("text", instruction + "\nTREE:\n" + tree.toString())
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
            put("max_tokens", 350)

            if (baseUrl.contains("openrouter.ai", ignoreCase = true)) {
                put("plugins", JSONArray().put(JSONObject().put("id", "response-healing")))
                put("response_format", JSONObject().apply {
                    put("type", "json_schema")
                    put("json_schema", JSONObject().apply {
                        put("name", "android_action")
                        put("strict", true)
                        put("schema", JSONObject().apply {
                            put("type", "object")
                            put("additionalProperties", false)
                            put("properties", JSONObject().apply {
                                put("action", JSONObject().apply {
                                    put("type", "string")
                                    put("enum", JSONArray()
                                        .put("tap_text").put("tap").put("type_text")
                                        .put("swipe").put("back").put("wait").put("done"))
                                })
                                put("text", JSONObject().apply {
                                    put("type", JSONArray().put("string").put("null"))
                                })
                                put("x", JSONObject().put("type", "integer"))
                                put("y", JSONObject().put("type", "integer"))
                                put("x1", JSONObject().put("type", "integer"))
                                put("y1", JSONObject().put("type", "integer"))
                                put("x2", JSONObject().put("type", "integer"))
                                put("y2", JSONObject().put("type", "integer"))
                                put("ms", JSONObject().put("type", "integer"))
                                put("message", JSONObject().apply {
                                    put("type", JSONArray().put("string").put("null"))
                                })
                            })
                            put("required", JSONArray()
                                .put("action").put("text").put("x").put("y")
                                .put("x1").put("y1").put("x2").put("y2")
                                .put("ms").put("message"))
                        })
                    })
                })
            }
        }

        val root = post(body, endpoint("/chat/completions"))
        val message = root.optJSONArray("choices")?.optJSONObject(0)?.optJSONObject("message")
            ?: throw IllegalStateException("AI response missing message: " + root.toString().take(800))

        val toolCalls = message.optJSONArray("tool_calls")
        if (toolCalls != null && toolCalls.length() > 0) {
            val args = toolCalls.optJSONObject(0)?.optJSONObject("function")?.optString("arguments")
            if (!args.isNullOrBlank()) return args
        }

        return message.optString("content").ifBlank {
            throw IllegalStateException("AI returned no action content: " + root.toString().take(800))
        }
    }

    private fun post(body: JSONObject, endpoint: String): JSONObject {
        val c = URL(endpoint).openConnection() as HttpURLConnection
        c.requestMethod = "POST"
        c.connectTimeout = 20000
        c.readTimeout = 40000
        c.doOutput = true
        c.setRequestProperty("Authorization", "Bearer " + apiKey)
        c.setRequestProperty("Content-Type", "application/json")
        c.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
        val code = c.responseCode
        val stream = if (code in 200..299) c.inputStream else c.errorStream
        val raw = stream.bufferedReader().use { it.readText() }
        c.disconnect()
        if (code !in 200..299) throw IllegalStateException("AI HTTP " + code + ": " + raw.take(800))
        return JSONObject(raw)
    }

    private fun endpoint(path: String): String {
        val root = baseUrl.trim().removeSuffix("/")
        if (root.endsWith("/responses") || root.endsWith("/chat/completions")) return root
        return root + path
    }

    private fun extractResponsesText(root: JSONObject): String {
        val out = root.optJSONArray("output") ?: return ""
        for (i in 0 until out.length()) {
            val cs = out.optJSONObject(i)?.optJSONArray("content") ?: continue
            for (j in 0 until cs.length()) {
                val x = cs.optJSONObject(j) ?: continue
                if (x.optString("type") == "output_text") return x.optString("text")
            }
        }
        return ""
    }

    private fun parse(raw: String): AgentAction {
        val fence = "\u0060\u0060\u0060"
        val s = raw.trim()
            .removePrefix(fence + "json")
            .removePrefix(fence)
            .removeSuffix(fence)
            .trim()

        val start = s.indexOf('{')
        val end = s.lastIndexOf('}')
        if (start < 0 || end <= start) {
            throw IllegalStateException("AI returned invalid action JSON: " + raw.take(500))
        }

        val o = JSONObject(s.substring(start, end + 1))
        val action = o.optString("action").trim()
        if (action.isBlank()) {
            throw IllegalStateException("AI JSON did not contain an action: " + s.take(500))
        }

        return AgentAction(
            action = action,
            text = o.optString("text").takeIf { it.isNotBlank() },
            x = o.optInt("x"),
            y = o.optInt("y"),
            x1 = o.optInt("x1"),
            y1 = o.optInt("y1"),
            x2 = o.optInt("x2"),
            y2 = o.optInt("y2"),
            ms = o.optLong("ms", 700).coerceIn(100, 3000),
            message = o.optString("message").takeIf { it.isNotBlank() }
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
