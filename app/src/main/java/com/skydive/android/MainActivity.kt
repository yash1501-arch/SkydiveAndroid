package com.skydive.android

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import com.skydive.android.agent.SkyDiveAccessibilityService

class MainActivity : Activity() {
    private lateinit var status: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(32, 48, 32, 32)
        }

        val title = TextView(this).apply {
            text = "SkyDive Android — Android 10 Test"
            textSize = 22f
            setPadding(0, 0, 0, 24)
        }

        val description = TextView(this).apply {
            text = "Compatibility build for Realme 2 Pro / Android 10"
            textSize = 16f
            setPadding(0, 0, 0, 24)
        }

        val enable = Button(this).apply {
            text = "Enable Accessibility"
            setOnClickListener {
                startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            }
        }

        val inspect = Button(this).apply {
            text = "Inspect Current UI"
            setOnClickListener {
                val service = SkyDiveAccessibilityService.instance
                status.text = if (service == null) {
                    "Accessibility service is not connected"
                } else {
                    "UI elements found: ${service.readUi().size}"
                }
            }
        }

        status = TextView(this).apply {
            text = "Ready"
            textSize = 16f
            setPadding(0, 24, 0, 0)
        }

        root.addView(title, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        root.addView(description, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        root.addView(enable, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        root.addView(inspect, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        root.addView(status, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)

        setContentView(root)
    }
}
