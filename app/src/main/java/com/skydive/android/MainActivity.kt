package com.skydive.android

import android.app.Activity
import android.content.Intent
import android.media.projection.MediaProjectionManager
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.text.InputType
import com.skydive.android.agent.AgentController
import com.skydive.android.agent.AiApiFormat
import com.skydive.android.agent.ScreenCaptureService
import com.skydive.android.agent.SkyDiveAccessibilityService

class MainActivity : Activity() {
    private lateinit var status: TextView
    private lateinit var apiKey: EditText
    private lateinit var goal: EditText
    private lateinit var model: EditText
    private lateinit var baseUrl: EditText
    private var agent: AgentController? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(28, 36, 28, 36)
        }

        fun label(text: String, size: Float = 16f) = TextView(this).apply {
            this.text = text
            textSize = size
            setPadding(0, 14, 0, 8)
        }

        val title = label("SkyDive Android — AI Control", 24f)
        val subtitle = label("Accessibility + screen vision + multi-provider AI", 15f)

        apiKey = EditText(this).apply {
            hint = "AI API key"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            setSingleLine(true)
        }

        baseUrl = EditText(this).apply {
            setText("https://api.openai.com/v1")
            hint = "AI provider root URL"
            setSingleLine(true)
        }

        model = EditText(this).apply {
            setText("nvidia/nemotron-3.5-super-vl:free")
            hint = "Vision model"
            setSingleLine(true)
        }

        goal = EditText(this).apply {
            hint = "What should SkyDive do?"
            minLines = 2
            gravity = Gravity.TOP
        }

        val accessibility = Button(this).apply {
            text = "1. Enable Accessibility"
            setOnClickListener { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
        }

        val capture = Button(this).apply {
            text = "2. Start Screen Capture"
            setOnClickListener { requestScreenCapture() }
        }

        val start = Button(this).apply {
            text = "3. Start AI Control"
            setOnClickListener {
                val key = apiKey.text.toString().trim()
                val task = goal.text.toString().trim()
                val selectedModel = model.text.toString().trim().ifBlank { "gpt-4o-mini" }
                val selectedBaseUrl = baseUrl.text.toString().trim().ifBlank { "https://api.openai.com/v1" }
                val selectedFormat = if (selectedBaseUrl.contains("/responses")) {
                    AiApiFormat.RESPONSES
                } else {
                    AiApiFormat.CHAT_COMPLETIONS
                }

                when {
                    key.isBlank() -> status.text = "Enter your AI API key."
                    !selectedBaseUrl.startsWith("https://") -> status.text = "Provider URL must use HTTPS."
                    task.isBlank() -> status.text = "Enter a goal."
                    SkyDiveAccessibilityService.instance == null -> status.text = "Enable SkyDive Accessibility first."
                    !ScreenCaptureService.running -> status.text = "Start screen capture first."
                    else -> {
                        status.text = "Starting AI..."
                        agent = AgentController(
                            { s -> status.text = s },
                            { s -> status.text = s }
                        )
                        agent?.start(task, key, selectedModel, selectedBaseUrl, selectedFormat, 12)
                    }
                }
            }
        }

        val stop = Button(this).apply {
            text = "Stop AI"
            setOnClickListener {
                agent?.stop()
                status.text = "Stop requested."
            }
        }

        status = label("Status: Ready", 15f)

        root.addView(title, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        root.addView(subtitle, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        root.addView(label("AI API key"))
        root.addView(apiKey, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        root.addView(label("AI provider root URL"))
        root.addView(baseUrl, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        root.addView(label("Vision model"))
        root.addView(model, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        root.addView(label("Goal"))
        root.addView(goal, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        root.addView(accessibility, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        root.addView(capture, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        root.addView(start, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        root.addView(stop, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        root.addView(status, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)

        val scroll = ScrollView(this)
        scroll.addView(root)
        setContentView(scroll)
    }

    private fun requestScreenCapture() {
        val manager = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        startActivityForResult(manager.createScreenCaptureIntent(), 9001)
    }

    @Deprecated("Android 10-compatible callback")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != 9001 || data == null || resultCode != RESULT_OK) {
            status.text = "Screen capture permission was not granted."
            return
        }
        val intent = Intent(this, ScreenCaptureService::class.java).apply {
            putExtra(ScreenCaptureService.EXTRA_RESULT_CODE, resultCode)
            putExtra(ScreenCaptureService.EXTRA_RESULT_DATA, data)
        }
        startService(intent)
        status.text = "Starting screen capture..."
    }
}
