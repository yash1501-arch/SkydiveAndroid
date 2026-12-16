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
            put("text", instruction + "\\nACCESSIBILITY_TREE:\\n" + tree.toString())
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


