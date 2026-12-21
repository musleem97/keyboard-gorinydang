
package com.musleem.dangnws

import android.accessibilityservice.AccessibilityService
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

        // هێنانی نووسینی ئێستای ناو خانەکە بۆ ئەوەی نەسڕێتەوە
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

        // ئەگەر نووسینی ناو خانەکە بەتاڵ بێت یان تەنها وشەی وەک Message بێت، با بیسڕێتەوە و دەقە نوێیەکە بنووسێت
        val isPlaceholder = isHint ||
            rawText.isBlank() ||
            (hintText.isNotBlank() && rawText.trim().equals(hintText.trim(), ignoreCase = true)) ||
            rawText.trim().equals("Message", ignoreCase = true) ||
            rawText.trim().equals("پەیام", ignoreCase = true) ||
            rawText.trim().equals("نووسین", ignoreCase = true)

        val finalText = if (isPlaceholder) {
            newText.trim()
        } else {
            "${rawText.trimEnd()} ${newText.trim()}"
        }

        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, finalText)
        }
        val setResult = focused.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
        if (setResult) {
            val selArgs = Bundle().apply {
                putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_START_INT, finalText.length)
                putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_END_INT, finalText.length)
            }
            focused.performAction(AccessibilityNodeInfo.ACTION_SET_SELECTION, selArgs)
            return true
        }

        return focused.performAction(AccessibilityNodeInfo.ACTION_FOCUS) &&
            focused.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
    }
}
