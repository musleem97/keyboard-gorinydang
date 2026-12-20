```kotlin
package com.musleem.dangnws

import android.app.Service
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.media.MediaRecorder
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.Base64
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.ImageButton
import android.widget.Toast
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

class FloatingMicService : Service() {

    private var windowManager: WindowManager? = null
    private var bubbleButton: ImageButton? = null
    private var mediaRecorder: MediaRecorder? = null
    private var audioFile: File? = null
    private var isRecording = false
    private var isProcessing = false

    private val mainHandler = Handler(Looper.getMainLooper())
    private val executor = Executors.newSingleThreadExecutor()
    private val workerUrl = "https://autumn-rain-437a.zadybooks.workers.dev"

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager

        val button = ImageButton(this).apply {
            setImageResource(android.R.drawable.ic_btn_speak_now)
            setBackgroundResource(android.R.drawable.toast_frame)
            setColorFilter(Color.parseColor("#10B981"))
            alpha = 0.96f
        }

        val layoutFlag = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        val params = WindowManager.LayoutParams(
            160,
            160,
            layoutFlag,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 40
            y = 420
        }

        var initialX = 0
        var initialY = 0
        var initialTouchX = 0f
        var initialTouchY = 0f
        var moved = false

        button.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    initialX = params.x
                    initialY = params.y
                    initialTouchX = event.rawX
                    initialTouchY = event.rawY
                    moved = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - initialTouchX).toInt()
                    val dy = (event.rawY - initialTouchY).toInt()
                    if (Math.abs(dx) > 12 || Math.abs(dy) > 12) moved = true
                    params.x = initialX + dx
                    params.y = initialY + dy
                    windowManager?.updateViewLayout(button, params)
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (!moved) {
                        handleMicClick()
                    }
                    true
                }
                else -> false
            }
        }

        bubbleButton = button
        windowManager?.addView(button, params)
    }

    private fun handleMicClick() {
        if (isProcessing) {
            showToast("خەریکی نووسینەوەیە، کەمێک چاوەڕێ بە...")
            return
        }

        val service = DangnwsAccessibilityService.instance
        if (service == null) {
            showToast("سەرەتا Accessibility بۆ دەنگنووس چالاک بکە")
            return
        }

        if (!isRecording) {
            startRecording()
        } else {
            stopRecordingAndTranscribe()
        }
    }

    private fun startRecording() {
        try {
            audioFile = File(cacheDir, "dangnws_voice.m4a")
            mediaRecorder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                MediaRecorder(this)
            } else {
                @Suppress("DEPRECATION")
                MediaRecorder()
            }.apply {
                setAudioSource(MediaRecorder.AudioSource.MIC)
                setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                setAudioSamplingRate(44100)
                setAudioEncodingBitRate(128000)
                setOutputFile(audioFile?.absolutePath)
                prepare()
                start()
            }

            isRecording = true
            bubbleButton?.setColorFilter(Color.RED)
            showToast("قسە بکە... دووبارە کلیک بکە بۆ وەستان")
        } catch (e: Exception) {
            isRecording = false
            bubbleButton?.setColorFilter(Color.parseColor("#10B981"))
            showToast("کێشەی مایکرۆفۆن: مۆڵەتی RECORD_AUDIO بدە")
        }
    }

    private fun stopRecordingAndTranscribe() {
        isRecording = false
        isProcessing = true
        bubbleButton?.setColorFilter(Color.parseColor("#F59E0B"))

        try {
            mediaRecorder?.stop()
        } catch (_: Exception) {
        } finally {
            mediaRecorder?.release()
            mediaRecorder = null
        }

        val fileToSend = audioFile
        if (fileToSend == null || !fileToSend.exists() || fileToSend.length() == 0L) {
            isProcessing = false
            bubbleButton?.setColorFilter(Color.parseColor("#10B981"))
            showToast("هیچ دەنگێک تۆمار نەکرا")
            return
        }

        showToast("خەریکی نووسینەوەی کوردی سۆرانییە...")

        executor.execute {
            try {
                val base64Audio = Base64.encodeToString(fileToSend.readBytes(), Base64.NO_WRAP)
                val transcription = sendToWorker(base64Audio, "audio/mp4")

                mainHandler.post {
                    isProcessing = false
                    bubbleButton?.setColorFilter(Color.parseColor("#10B981"))

                    if (transcription.isNullOrBlank()) {
                        showToast("هیچ قسەیەک نەبیسترا")
                    } else {
                        val inserted = DangnwsAccessibilityService.instance?.insertTextIntoFocusedField(transcription) ?: false
                        if (inserted) {
                            showToast("نووسرا!")
                        } else {
                            showToast("کلیک لە خانەی نووسین بکە و دووبارە تاقی بکەرەوە")
                        }
                    }
                }
            } catch (e: Exception) {
                mainHandler.post {
                    isProcessing = false
                    bubbleButton?.setColorFilter(Color.parseColor("#10B981"))
                    showToast("هەڵە لە پەیوەندی: ${e.message ?: "Worker"}")
                }
            }
        }
    }

    private fun sendToWorker(base64Audio: String, mimeType: String): String? {
        val systemInstruction = JSONObject().put(
            "parts",
            JSONArray().put(
                JSONObject().put(
                    "text",
                    "You are an expert Central Kurdish (Sorani) transcriptionist. Transcribe the audio accurately into standard Central Kurdish (Sorani) Unicode. Pay attention to ڕ، ڵ، ێ، ۆ، وو، ه، ە. Return ONLY the transcription text."
                )
            )
        )

        val inlineData = JSONObject()
            .put("mimeType", mimeType)
            .put("data", base64Audio)

        val userParts = JSONArray()
            .put(JSONObject().put("text", "تکایە ئەم دەنگە بە کوردی سۆرانی بنووسەرەوە. تەنها دەقەکە بنووسە."))
            .put(JSONObject().put("inlineData", inlineData))

        val contents = JSONArray().put(
            JSONObject()
                .put("role", "user")
                .put("parts", userParts)
        )

        val payload = JSONObject()
            .put("systemInstruction", systemInstruction)
            .put("contents", contents)

        val connection = (URL(workerUrl).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 30000
            readTimeout = 60000
            doOutput = true
            setRequestProperty("Content-Type", "application/json; charset=UTF-8")
        }

        OutputStreamWriter(connection.outputStream, Charsets.UTF_8).use { writer ->
            writer.write(payload.toString())
            writer.flush()
        }

        val responseCode = connection.responseCode
        val responseBody = if (responseCode in 200..299) {
            connection.inputStream.bufferedReader().use { it.readText() }
        } else {
            val err = connection.errorStream?.bufferedReader()?.use { it.readText() } ?: "HTTP $responseCode"
            throw RuntimeException(err)
        }
        connection.disconnect()

        val json = JSONObject(responseBody)
        val candidates = json.optJSONArray("candidates") ?: return null
        if (candidates.length() == 0) return null
        val content = candidates.getJSONObject(0).optJSONObject("content") ?: return null
        val parts = content.optJSONArray("parts") ?: return null
        if (parts.length() == 0) return null
        return parts.getJSONObject(0).optString("text", "").trim()
    }

    private fun showToast(message: String) {
        mainHandler.post {
            Toast.makeText(applicationContext, message, Toast.LENGTH_SHORT).show()
        }
    }

    override fun onDestroy() {
        try {
            mediaRecorder?.release()
        } catch (_: Exception) {
        }
        executor.shutdownNow()
        bubbleButton?.let { windowManager?.removeView(it) }
        bubbleButton = null
        super.onDestroy()
    }
}
```
