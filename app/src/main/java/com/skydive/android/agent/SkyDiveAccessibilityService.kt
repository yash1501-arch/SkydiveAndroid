package com.skydive.android.agent

import android.accessibilityservice.AccessibilityService
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

class SkyDiveAccessibilityService: AccessibilityService(){
 companion object { @Volatile var instance: SkyDiveAccessibilityService? = null }
 override fun onServiceConnected(){ super.onServiceConnected(); instance=this }
 override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
 override fun onInterrupt() {}
 override fun onDestroy(){ instance=null; super.onDestroy() }
 fun readUi(): List<UiElement>{ val root=rootInActiveWindow ?: return emptyList(); val out=mutableListOf<UiElement>(); walk(root,out,0); return out }
 private fun walk(n:AccessibilityNodeInfo,out:MutableList<UiElement>,d:Int){ if(d>12)return; val t=n.text?.toString()?.takeIf{it.isNotBlank()}; val c=n.contentDescription?.toString()?.takeIf{it.isNotBlank()}; if(t!=null||c!=null)out+=UiElement(t,c,n.isClickable,n.isEnabled); for(i in 0 until n.childCount){n.getChild(i)?.let{ch->walk(ch,out,d+1);ch.recycle()}} }
}
