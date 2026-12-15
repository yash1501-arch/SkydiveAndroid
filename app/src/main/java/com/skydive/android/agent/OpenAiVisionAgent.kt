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

class OpenAiVisionAgent(private val apiKey: String, private val model: String) {
    fun decide(goal: String, ui: List<UiElement>, screenshot: Bitmap?): AgentAction {
        val tree = JSONArray()
        ui.take(100).forEach { e ->
            tree.put(JSONObject().apply {
                putOpt("text", e.text); putOpt("description", e.contentDescription)
                putOpt("package", e.packageName); put("clickable", e.clickable)
                put("editable", e.editable); put("enabled", e.enabled)
                put("x", e.x); put("y", e.y); put("w", e.width); put("h", e.height)
            })
        }
        val instruction = "You control an Android phone. Goal: " + goal +
            ". Use screenshot and accessibility tree. Return ONLY one JSON action. " +
            "Allowed: tap_text{text}, tap{x,y}, type_text{text}, swipe{x1,y1,x2,y2,ms}, back, wait{ms}, done{message}. " +
            "Prefer tap_text. Never invent labels. Do not purchase, send, delete, or submit unless the goal explicitly asks."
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
            put("max_output_tokens", 250)
        }
        val c = URL("https://api.openai.com/v1/responses").openConnection() as HttpURLConnection
        c.requestMethod = "POST"; c.connectTimeout = 20000; c.readTimeout = 40000; c.doOutput = true
        c.setRequestProperty("Authorization", "Bearer " + apiKey)
        c.setRequestProperty("Content-Type", "application/json")
        c.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
        val code = c.responseCode
        val stream = if (code in 200..299) c.inputStream else c.errorStream
        val raw = stream.bufferedReader().use { it.readText() }
        c.disconnect()
        if (code !in 200..299) throw IllegalStateException("OpenAI HTTP " + code + ": " + raw)
        val root = JSONObject(raw)
        val text = root.optString("output_text").ifBlank { extract(root) }
        return parse(text)
    }

    private fun extract(root: JSONObject): String {
        val out = root.optJSONArray("output") ?: return ""
        for (i in 0 until out.length()) {
            val item = out.optJSONObject(i) ?: continue
            val cs = item.optJSONArray("content") ?: continue
            for (j in 0 until cs.length()) {
                val x = cs.optJSONObject(j) ?: continue
                if (x.optString("type") == "output_text") return x.optString("text")
            }
        }
        return ""
    }

    private fun parse(raw: String): AgentAction {
        val fence = String(charArrayOf(96, 96, 96))
        val s = raw.trim().removePrefix(fence + "json").removePrefix(fence).removeSuffix(fence).trim()
        val start = s.indexOf('{'); val end = s.lastIndexOf('}')
        if (start < 0 || end <= start) throw IllegalStateException("AI returned invalid action")
        val o = JSONObject(s.substring(start, end + 1))
        return AgentAction(
            o.getString("action"),
            o.optString("text").takeIf { it.isNotBlank() },
            o.optInt("x"), o.optInt("y"),
            o.optInt("x1"), o.optInt("y1"), o.optInt("x2"), o.optInt("y2"),
            o.optLong("ms", 700).coerceIn(100, 3000),
            o.optString("message").takeIf { it.isNotBlank() }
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
