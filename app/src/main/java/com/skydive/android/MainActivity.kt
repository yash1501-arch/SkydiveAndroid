package com.skydive.android

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.media.projection.MediaProjectionManager
import android.os.Build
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
import com.skydive.android.agent.ApiKeyStore
import com.skydive.android.agent.ScreenCaptureService
import com.skydive.android.agent.SkyDiveAccessibilityService

class MainActivity : Activity() {
    private lateinit var status: TextView
    private lateinit var apiKey: EditText
    private lateinit var goal: EditText
    private lateinit var model: EditText
    private lateinit var baseUrl: EditText

    private lateinit var keyStore: ApiKeyStore
    private var agent: AgentController? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        keyStore = ApiKeyStore(this)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(28, 36, 28, 36)
        }

        fun label(text: String, size: Float = 16f) = TextView(this).apply {
            this.text = text
            textSize = size
            setPadding(0, 14, 0, 8)
        }

        root.addView(
            label("SkyDive Android — M7/M8 Agent Core", 24f),
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
        root.addView(
            label(
                "Semantic accessibility + visual observation + strict AI tools + verification/recovery",
                14f
            )
        )

        apiKey = EditText(this).apply {
            hint = "AI API key (stored with Android Keystore)"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            setSingleLine(true)
            setText(keyStore.read().orEmpty())
        }

        baseUrl = EditText(this).apply {
            setText("https://openrouter.ai/api/v1")
            hint = "Provider root URL"
            setSingleLine(true)
        }

        model = EditText(this).apply {
            setText("nvidia/nemotron-3.5-super-vl:free")
            hint = "Vision + tool-calling model"
            setSingleLine(true)
        }

        goal = EditText(this).apply {
            hint = "Example: Open YouTube and search for Diljit Dosanjh"
            minLines = 2
            gravity = Gravity.TOP
        }

        fun addField(title: String, view: EditText) {
            root.addView(label(title))
            root.addView(
                view,
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }

        addField("AI API key", apiKey)
        addField("Provider root URL", baseUrl)
        addField("Vision model", model)
        addField("User goal", goal)

        val accessibility = Button(this).apply {
            text = "1. Enable Accessibility"
            setOnClickListener {
                startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            }
        }

        val capture = Button(this).apply {
            text = "2. Start Screen Observation"
            setOnClickListener { requestScreenCapture() }
        }

        val start = Button(this).apply {
            text = "3. Start Autonomous AI Control"
            setOnClickListener {
                val key = apiKey.text.toString().trim()
                val task = goal.text.toString().trim()
                val selectedModel = model.text.toString().trim()
                    .ifBlank { "nvidia/nemotron-3.5-super-vl:free" }
                val selectedBaseUrl = baseUrl.text.toString().trim()
                    .ifBlank { "https://openrouter.ai/api/v1" }

                when {
                    key.isBlank() -> status.text = "Enter an AI API key."
                    !selectedBaseUrl.startsWith("https://") ->
                        status.text = "Provider URL must use HTTPS."
                    task.isBlank() ->
                        status.text = "Enter a goal."
                    SkyDiveAccessibilityService.instance == null ->
                        status.text = "Enable SkyDive Accessibility first."
                    !ScreenCaptureService.running ->
                        status.text = "Start screen observation first."
                    else -> {
                        keyStore.save(key)
                        agent?.shutdown()
                        agent = AgentController(
                            onStatus = { message -> status.text = "Status: " + message },
                            onFinished = { message -> status.text = "Status: " + message }
                        )
                        status.text = "Status: starting agent..."
                        agent?.start(
                            goal = task,
                            apiKey = key,
                            model = selectedModel,
                            baseUrl = selectedBaseUrl,
                            maxSteps = 12
                        )
                    }
                }
            }
        }

        val stop = Button(this).apply {
            text = "Emergency Stop"
            setOnClickListener {
                agent?.stop()
                status.text = "Status: stop requested."
            }
        }

        val clearKey = Button(this).apply {
            text = "Clear Stored API Key"
            setOnClickListener {
                keyStore.clear()
                apiKey.setText("")
                status.text = "Status: API key removed."
            }
        }

        status = label("Status: Ready", 15f)

        root.addView(accessibility, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        root.addView(capture, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        root.addView(start, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        root.addView(stop, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        root.addView(clearKey, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        root.addView(status, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)

        val scroll = ScrollView(this)
        scroll.addView(root)
        setContentView(scroll)

        if (Build.VERSION.SDK_INT >= 33) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 7001)
        }
    }

    private fun requestScreenCapture() {
        val manager = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        startActivityForResult(manager.createScreenCaptureIntent(), 9001)
    }

    @Deprecated("Uses ActivityResult callback for Android 10 compatibility.")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != 9001 || data == null || resultCode != RESULT_OK) {
            status.text = "Status: screen capture permission was not granted."
            return
        }

        val intent = Intent(this, ScreenCaptureService::class.java).apply {
            putExtra(ScreenCaptureService.EXTRA_RESULT_CODE, resultCode)
            putExtra(ScreenCaptureService.EXTRA_RESULT_DATA, data)
        }

        if (Build.VERSION.SDK_INT >= 26) {
            startForegroundService(intent)
        } else {
            startService(intent)
        }

        status.text = "Status: starting screen observation..."
    }

    override fun onDestroy() {
        agent?.shutdown()
        agent = null
        super.onDestroy()
    }
}
