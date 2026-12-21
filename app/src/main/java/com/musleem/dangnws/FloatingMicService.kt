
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
import android.view.ViewConfiguration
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
import kotlin.math.abs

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

    private val bookStyleRules = """
        TRANSCRIPTION RULES (MAXIMUM ACCURACY - CENTRAL KURDISH / SORANI):
        1. Listen VERY carefully from start to finish and transcribe EVERY SINGLE word spoken. Never skip, summarize, cut off, or hallucinate any words.
        2. Write strictly in standard Central Kurdish (Sorani) Unicode script.
        3. Write Arabic or foreign loanwords in Kurdish Unicode letters matching the exact spoken pronunciation (e.g., "براءة" pronounced "بەڕائەت" -> write "بەڕائەت", NOT Arabic script).
        4. Pay extreme attention to Kurdish letter distinctions:
           - (ر) light vs (ڕ) heavy rolled
           - (ل) light vs (ڵ) heavy velarized
           - (و) short/consonant vs (ۆ) o vs (وو) long u
           - (ی) vs (ێ)
           - (ه) consonant h vs (ە) vowel a/e
           - (ک، گ، چ، پ، ژ، ڤ) instead of Arabic letters (ك، ي، هـ، ة).
        5. Keep proper Kurdish punctuation (، . ؟) matching natural pauses.
        6. Output ONLY the final transcribed Kurdish text. No notes, no explanations, no quotes, no English/Arabic commentary.
    """.trimIndent()

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager

        val touchSlop = ViewConfiguration.get(this).scaledTouchSlop * 2

        val button = ImageButton(this).apply {
            setImageResource(android.R.drawable.ic_btn_speak_now)
            setBackgroundResource(android.R.drawable.toast_frame)
            setColorFilter(Color.parseColor("#10B981"))
            alpha = 0.96f
            isClickable = true
            isFocusable = false
        }

        val layoutFlag = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        val params = WindowManager.LayoutParams(
            165,
            165,
            layoutFlag,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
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
        var downTime = 0L

        button.setOnTouchListener { view, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    initialX = params.x
                    initialY = params.y
                    initialTouchX = event.rawX
                    initialTouchY = event.rawY
                    moved = false
                    downTime = System.currentTimeMillis()
                    view.alpha = 0.75f
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - initialTouchX).toInt()
                    val dy = (event.rawY - initialTouchY).toInt()
                    if (abs(dx) > touchSlop || abs(dy) > touchSlop) {
                        moved = true
                        params.x = initialX + dx
                        params.y = initialY + dy
                        try {
                            windowManager?.updateViewLayout(button, params)
                        } catch (_: Exception) {}
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    view.alpha = 0.96f
                    val clickDuration = System.currentTimeMillis() - downTime
                    if (!moved || clickDuration < 220) {
                        handleMicClick()
                    }
                    true
                }
                MotionEvent.ACTION_CANCEL -> {
                    view.alpha = 0.96f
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

    private fun releaseRecorderSafely() {
        try {
            mediaRecorder?.stop()
        } catch (_: Exception) {
        }
        try {
            mediaRecorder?.reset()
        } catch (_: Exception) {
        }
        try {
            mediaRecorder?.release()
        } catch (_: Exception) {
        }
        mediaRecorder = null
    }

    private fun startRecording() {
        releaseRecorderSafely()
        try {
            val file = File(cacheDir, "dangnws_voice_${System.currentTimeMillis()}.m4a")
            audioFile = file

            mediaRecorder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                MediaRecorder(this)
            } else {
                @Suppress("DEPRECATION")
                MediaRecorder()
            }.apply {
                setAudioSource(MediaRecorder.AudioSource.MIC)
                setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                setAudioSamplingRate(16000)
                setAudioEncodingBitRate(32000)
                setOutputFile(file.absolutePath)
                prepare()
                start()
            }

            isRecording = true
            bubbleButton?.setColorFilter(Color.RED)
            showToast("قسە بکە... دووبارە کلیک بکە بۆ وەستان")
        } catch (e: Exception) {
            releaseRecorderSafely()
            isRecording = false
            isProcessing = false
            bubbleButton?.setColorFilter(Color.parseColor("#10B981"))
            showToast("کێشەی مایکرۆفۆن: مۆڵەتی مایکرۆفۆن بپشکنە")
        }
    }

    private fun stopRecordingAndTranscribe() {
        isRecording = false
        isProcessing = true
        bubbleButton?.setColorFilter(Color.parseColor("#F59E0B"))

        releaseRecorderSafely()

        val fileToSend = audioFile
        if (fileToSend == null || !fileToSend.exists() || fileToSend.length() < 500L) {
            isProcessing = false
            bubbleButton?.setColorFilter(Color.parseColor("#10B981"))
            showToast("هیچ دەنگێک تۆمار نەکرا، دووبارە قسە بکە")
            return
        }

        showToast("خەریکی نووسینەوەی کوردی سۆرانییە...")

        executor.execute {
            try {
                val base64Audio = Base64.encodeToString(fileToSend.readBytes(), Base64.NO_WRAP)
                fileToSend.delete()
                val rawTranscription = sendToWorker(base64Audio, "audio/mp4")
                val transcription = rawTranscription?.let { cleanKurdishPunctuation(it) }

                mainHandler.post {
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
                    showToast("هەڵە لە پەیوەندی، دووبارە هەوڵ بدەرەوە")
                }
            } finally {
                mainHandler.post {
                    isProcessing = false
                    bubbleButton?.setColorFilter(Color.parseColor("#10B981"))
                }
            }
        }
    }

    private fun sendToWorker(base64Audio: String, mimeType: String): String? {
        val systemPrompt = """
            You are an expert Central Kurdish (Sorani) transcriptionist.
            Transcribe the audio accurately and apply these reference book rules:
            $bookStyleRules
        """.trimIndent()

        val systemInstruction = JSONObject().put(
            "parts",
            JSONArray().put(
                JSONObject().put("text", systemPrompt)
            )
        )

        val inlineData = JSONObject()
            .put("mimeType", mimeType)
            .put("data", base64Audio)

        val userParts = JSONArray()
            .put(JSONObject().put("text", "تکایە ئەم دەنگە بە وردییەکی زۆر بەرز و ڕێک وەک دەربڕینی قسەکەر بنووسەرەوە. ئەگەر وشەی عەرەبی تێدا بوو، قبوڵی بکە و بە ڕێنووسی کوردی وەک دەربڕینەکە بینووسە (بۆ نموونە بەڕائەت). تەنها دەقەکە بنووسە."))
            .put(JSONObject().put("inlineData", inlineData))

        val contents = JSONArray().put(
            JSONObject()
                .put("role", "user")
                .put("parts", userParts)
        )

        val payload = JSONObject()
            .put("systemInstruction", systemInstruction)
            .put("contents", contents)
            .put(
                "generationConfig",
                JSONObject()
                    .put("temperature", 0.0)
                    .put("topP", 0.1)
            )

        val connection = (URL(workerUrl).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 30000
            readTimeout = 180000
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

    private fun cleanKurdishPunctuation(input: String): String {
        var text = input.trim()
        text = text.replace(Regex("\\s+([،,.؟?!:;؛])"), "$1")
        text = text.replace(Regex("([،,.؟?!:;؛])(?=\\S)"), "$1 ")
        text = text.replace(Regex("[ \\t]{2,}"), " ")
        return text.trim()
    }

    private fun showToast(message: String) {
        mainHandler.post {
            Toast.makeText(applicationContext, message, Toast.LENGTH_SHORT).show()
        }
    }

    override fun onDestroy() {
        releaseRecorderSafely()
        executor.shutdownNow()
        bubbleButton?.let {
            try {
                windowManager?.removeView(it)
            } catch (_: Exception) {}
        }
        bubbleButton = null
        super.onDestroy()
    }
}
