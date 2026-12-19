package com.musleem.dangnws

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat

class MainActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(64, 64, 64, 64)
            setBackgroundColor(0xFF0F172A.toInt())
        }

        val title = TextView(this).apply {
            text = "دەنگنووس\nکیبۆردی دەنگی کوردی سۆرانی"
            textSize = 22f
            gravity = Gravity.CENTER
            setTextColor(0xFF10B981.toInt())
            setPadding(0, 0, 0, 48)
        }

        val btnMic = Button(this).apply {
            text = "١. ڕێگەدان بە مایکرۆفۆن"
            setBackgroundColor(0xFF1E293B.toInt())
            setTextColor(0xFFFFFFFF.toInt())
            setPadding(32, 32, 32, 32)
            setOnClickListener {
                if (ContextCompat.checkSelfPermission(this@MainActivity, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                    ActivityCompat.requestPermissions(this@MainActivity, arrayOf(Manifest.permission.RECORD_AUDIO), 101)
                } else {
                    Toast.makeText(this@MainActivity, "مایکرۆفۆن ڕێگەپێدراوە!", Toast.LENGTH_SHORT).show()
                }
            }
        }

        val btnEnable = Button(this).apply {
            text = "٢. چالاککردنی کیبۆردی دەنگنووس"
            setBackgroundColor(0xFF10B981.toInt())
            setTextColor(0xFF0F172A.toInt())
            setPadding(32, 32, 32, 32)
            val params = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(0, 32, 0, 0) }
            layoutParams = params
            setOnClickListener {
                startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS))
            }
        }

        val btnSwitch = Button(this).apply {
            text = "٣. هەڵبژاردنی کیبۆردی دەنگنووس"
            setBackgroundColor(0xFF0EA5E9.toInt())
            setTextColor(0xFFFFFFFF.toInt())
            setPadding(32, 32, 32, 32)
            val params = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(0, 32, 0, 0) }
            layoutParams = params
            setOnClickListener {
                val imm = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
                imm.showInputMethodPicker()
            }
        }

        layout.addView(title)
        layout.addView(btnMic)
        layout.addView(btnEnable)
        layout.addView(btnSwitch)
        setContentView(layout)
    }
}
