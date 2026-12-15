package com.skydive.android

import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.skydive.android.agent.SkyDiveAccessibilityService

class MainActivity: ComponentActivity(){
 override fun onCreate(b:Bundle?){ super.onCreate(b); setContent { MaterialTheme { var status by remember{mutableStateOf("Ready")}; Column(Modifier.fillMaxSize().padding(20.dp),verticalArrangement=Arrangement.spacedBy(12.dp)){ Text("SkyDive Android — M6 Test",style=MaterialTheme.typography.headlineSmall); Text("Accessibility inspection test build"); Button(onClick={startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))}){Text("Enable Accessibility")}; Button(onClick={val s=SkyDiveAccessibilityService.instance; status=if(s==null)"Accessibility service is not connected" else "UI elements found: "+s.readUi().size}){Text("Inspect Current UI")}; Text(status) } } } }
}
