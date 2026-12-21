package com.musleem.dangnws

import android.accessibilityservice.AccessibilityService
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.os.Bundle
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

class DangnwsAccessibilityService : AccessibilityService() {

    companion object {
        var instance: DangnwsAccessibilityService? = null
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}

    override fun onInterrupt() {}

    override fun onDestroy() {
        super.onDestroy()
        instance = null
    }

    fun insertTextIntoFocusedField(newText: String): Boolean {
        val root = rootInActiveWindow ?: return false
        val focused = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT) ?: return false

        val cleanNewText = newText.trim()
        if (cleanNewText.isEmpty()) return false

        val rawText = focused.text?.toString() ?: ""
        val hintText = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            focused.hintText?.toString() ?: ""
        } else {
            ""
        }
        val isHint = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            focused.isShowingHintText
        } else {
            false
        }

        val isPlaceholder = isHint ||
            rawText.isBlank() ||
            (hintText.isNotBlank() && rawText.trim().equals(hintText.trim(), ignoreCase = true)) ||
            rawText.trim().equals("Message", ignoreCase = true) ||
            rawText.trim().equals("پەیام", ignoreCase = true) ||
            rawText.trim().equals("نووسین", ignoreCase = true)

        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val textToPaste = if (isPlaceholder) cleanNewText else " $cleanNewText"
        val clip = ClipData.newPlainText("dangnws_text", textToPaste)
        clipboard.setPrimaryClip(clip)

        if (isPlaceholder && rawText.isNotBlank()) {
            val clearArgs = Bundle().apply {
                putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, "")
            }
            focused.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, clearArgs)
        } else if (!isPlaceholder) {
            val selArgs = Bundle().apply {
                putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_START_INT, rawText.length)
                putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_END_INT, rawText.length)
            }
            focused.performAction(AccessibilityNodeInfo.ACTION_SET_SELECTION, selArgs)
        }

        val pasted = focused.performAction(AccessibilityNodeInfo.ACTION_PASTE)
        if (pasted) {
            return true
        }

        val finalText = if (isPlaceholder) cleanNewText else "${rawText.trimEnd()} $cleanNewText"
        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, finalText)
        }
        return focused.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
    }
}
