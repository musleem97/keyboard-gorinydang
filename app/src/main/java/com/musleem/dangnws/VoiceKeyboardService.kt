package com.musleem.dangnws

import android.inputmethodservice.InputMethodService
import android.media.MediaRecorder
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Base64
import android.view.Gravity
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

class VoiceKeyboardService : InputMethodService() {

    private var mediaRecorder: MediaRecorder? = null
    private var audioFile: File? = null
    private var isRecording = false
    private lateinit var btnMic: Button
    private lateinit var tvStatus: TextView
    private val mainHandler = Handler(Looper.getMainLooper())

    override fun onCreateInputView(): View {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(0xFF0F172A.toInt())
            setPadding(32, 36, 32, 36)
        }

        tvStatus = TextView(this).apply {
            text = "دەنگنووس ئامادەیە"
            textSize = 16f
            gravity = Gravity.CENTER
            setTextColor(0xFF94A3B8.toInt())
            setPadding(0, 0, 0, 24)
        }

        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }

        val btnSwitch = Button(this).apply {
            text = "🌐 کیبۆرد"
            setBackgroundColor(0xFF1E293B.toInt())
            setTextColor(0xFFFFFFFF.toInt())
            setPadding(24, 24, 24, 24)
            setOnClickListener {
                val imm = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
                imm.showInputMethodPicker()
            }
        }

        btnMic = Button(this).apply {
            text = "🎤 قسە بکە"
            textSize = 18f
            setBackgroundColor(0xFF10B981.toInt())
            setTextColor(0xFF0F172A.toInt())
            setPadding(48, 36, 48, 36)
            val params = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(24, 0, 24, 0) }
            layoutParams = params
            setOnClickListener {
                if (isRecording) stopAndTranscribe() else startRecording()
            }
        }

        val btnBackspace = Button(this).apply {
            text = "⌫"
            textSize = 18f
            setBackgroundColor(0xFF1E293B.toInt())
            setTextColor(0xFFF87171.toInt())
            setPadding(32, 24, 32, 24)
            setOnClickListener {
                currentInputConnection?.deleteSurroundingText(1, 0)
            }
        }

        row.addView(btnSwitch)
        row.addView(btnMic)
        row.addView(btnBackspace)

        root.addView(tvStatus)
        root.addView(row)
        return root
    }

    private fun startRecording() {
        try {
            audioFile = File(cacheDir, "voice_input.m4a")
            mediaRecorder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                MediaRecorder(this)
            } else {
                @Suppress("DEPRECATION")
                MediaRecorder()
            }.apply {
                setAudioSource(MediaRecorder.AudioSource.MIC)
                setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                setAudioEncodingBitRate(64000)
                setAudioSamplingRate(16000)
                setOutputFile(audioFile!!.absolutePath)
                prepare()
                start()
            }
            isRecording = true
            btnMic.text = "⏹ وەستاندن"
            btnMic.setBackgroundColor(0xFFEF4444.toInt())
            btnMic.setTextColor(0xFFFFFFFF.toInt())
            tvStatus.text = "خەریکی گوێگرتنە..."
            tvStatus.setTextColor(0xFFFCA5A5.toInt())
        } catch (e: Exception) {
            tvStatus.text = "هەڵە: تکایە مۆڵەتی مایکرۆفۆن بدە"
            tvStatus.setTextColor(0xFFEF4444.toInt())
        }
    }

    private fun stopAndTranscribe() {
        try {
            mediaRecorder?.apply {
                stop()
                release()
            }
        } catch (_: Exception) { }
        mediaRecorder = null
        isRecording = false

        btnMic.isEnabled = false
        btnMic.text = "⏳ چاوەڕێ بکە..."
        btnMic.setBackgroundColor(0xFFF59E0B.toInt())
        btnMic.setTextColor(0xFF0F172A.toInt())
        tvStatus.text = "خەریکی نووسینەوەیە..."
        tvStatus.setTextColor(0xFFFCD34D.toInt())

        val file = audioFile ?: return
        Thread {
            try {
                val bytes = file.readBytes()
                val base64Audio = Base64.encodeToString(bytes, Base64.NO_WRAP)

                val payload = JSONObject().apply {
                    put("systemInstruction", JSONObject().apply {
                        put("parts", JSONArray().put(JSONObject().apply {
                            put("text", "You are an expert Central Kurdish (Sorani) transcriptionist. Listen carefully and transcribe accurately into standard Central Kurdish (Sorani) Unicode. Pay attention to Kurdish letters (ڕ، ڵ، ێ، ۆ، وو، ە، گ، چ، پ، ژ، ڤ). Return ONLY the Kurdish text with no explanations.")
                        }))
                    })
                    put("contents", JSONArray().put(JSONObject().apply {
                        put("role", "user")
                        put("parts", JSONArray()
                            .put(JSONObject().apply { put("text", "تکایە ئەم دەنگە بە ڕێنووسی دروستی کوردی سۆرانی بنووسەرەوە. تەنها دەقەکە بنووسە.") })
                            .put(JSONObject().apply {
                                put("inlineData", JSONObject().apply {
                                    put("mimeType", "audio/mp4")
                                    put("data", base64Audio)
                                })
                            })
                        )
                    }))
                }

                val url = URL("https://autumn-rain-437a.zadybooks.workers.dev")
                val conn = (url.openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    setRequestProperty("Content-Type", "application/json")
                    doOutput = true
                    connectTimeout = 20000
                    readTimeout = 30000
                }
                conn.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }

                val responseCode = conn.responseCode
                val responseText = (if (responseCode in 200..299) conn.inputStream else conn.errorStream)
                    ?.bufferedReader()?.readText() ?: ""

                if (responseCode in 200..299) {
                    val json = JSONObject(responseText)
                    val text = json.optJSONArray("candidates")
                        ?.optJSONObject(0)
                        ?.optJSONObject("content")
                        ?.optJSONArray("parts")
                        ?.optJSONObject(0)
                        ?.optString("text", "")
                        ?.trim() ?: ""

                    mainHandler.post {
                        if (text.isNotEmpty()) {
                            currentInputConnection?.commitText("$text ", 1)
                            tvStatus.text = "تەواو بوو ✓"
                            tvStatus.setTextColor(0xFF10B981.toInt())
                        } else {
                            tvStatus.text = "هیچ قسەیەک نەبیسترا"
                            tvStatus.setTextColor(0xFF94A3B8.toInt())
                        }
                        resetMicButton()
                    }
                } else {
                    mainHandler.post {
                        tvStatus.text = "هەڵە لە سێرڤەر ($responseCode)"
                        tvStatus.setTextColor(0xFFEF4444.toInt())
                        resetMicButton()
                    }
                }
            } catch (e: Exception) {
                mainHandler.post {
                    tvStatus.text = "هەڵەی ئینتەرنێت"
                    tvStatus.setTextColor(0xFFEF4444.toInt())
                    resetMicButton()
                }
            }
        }.start()
    }

    private fun resetMicButton() {
        btnMic.isEnabled = true
        btnMic.text = "🎤 قسە بکە"
        btnMic.setBackgroundColor(0xFF10B981.toInt())
        btnMic.setTextColor(0xFF0F172A.toInt())
    }
}
