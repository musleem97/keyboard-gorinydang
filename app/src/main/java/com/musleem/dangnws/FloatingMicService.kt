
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

    // یاسا وردەکانی «پوختەی ڕێنووس - وەزارەتی پەروەردە ٢٠٢٦» + قبوڵکردنی وشەی عەرەبی بە ڕێنووسی کوردی + کوالێتی بەرزی دەنگ
    private val bookStyleRules = """
        CRITICAL TRANSCRIPTION RULES (STRICTLY FOLLOW ALL):
        1. PRIMARY SPEAKER ONLY: Ignore all background noise and secondary/distant speakers. Transcribe ONLY the loudest, closest main speaker's voice.
        2. HIGH-ACCURACY VERBATIM TRANSCRIPTION: Listen VERY carefully to every syllable and word. Do NOT paraphrase, do NOT summarize, and do NOT guess or replace words with different synonyms. Keep the EXACT spoken words.
        3. ARABIC & LOANWORDS IN KURDISH PHONETIC SPELLING (VERY IMPORTANT):
           - When the speaker uses Arabic or foreign words, ACCEPT them and transcribe them EXACTLY as pronounced by the speaker, using Kurdish Unicode letters (Kurdish phonetic orthography).
           - NEVER write them in Arabic script or convert them to pure Arabic spelling.
           - Examples:
             * Arabic "براءة" pronounced as "بەڕائەت" -> write "بەڕائەت" (NOT "براءة" or "برائە").
             * Arabic "إن شاء الله" pronounced as "ئینشائەڵڵا" -> write "ئینشائەڵڵا".
             * Arabic "موضوع" pronounced as "مەوزوع" -> write "مەوزوع".
             * Arabic "تقريباً" pronounced as "تەقریبەن" -> write "تەقریبەن".
             * Arabic "صراحة" pronounced as "سەراحەتەن" or "سەراحەت" -> write exactly as spoken.
        4. KURDISH UNICODE ALPHABET: Strictly distinguish (ر / ڕ), (ل / ڵ), (و / ۆ / وو), (ی / ێ), (ه / ە), (ک, گ, چ, پ, ژ, ڤ). Never use Arabic هـ for vowel ە, and never use ك/ي.
        5. HAMZA IN COMPOUNDS: Drop hamza when meaning doesn't change (e.g., ڕۆژاوا not ڕۆژئاوا, خۆراوا, ماڵاوایی, کاراسانی).
        6. LONG ی vs DOUBLE یی: Write long "ی" with a single ی (e.g., کوردی, هەولێری, تیر, شیرینی). Use double یی for linking/izafe after words ending in ی (e.g., ڕۆژی جیهانیی کرێکاران, ڕۆژی جیهانیی ژنان) and for یی + ە (سپی -> سپییە, چییە, نییە, کوردییە). Use یی for past tense verbs (نووسیی, پرسیی, دزیی, کڕیی, گۆڕیی).
        7. CONJUNCTION و: Always write و separately (e.g., من و تۆ, سەر و ماڵ, کوڕ و کچ).
        8. KEEP ت: Keep ت in words like ماستاوچی, دەستەسەر, دەستاودەست.
        9. DEMONSTRATIVES & COMPOUNDS: Keep demonstratives separate (ئەم جارە, ئەم خوارە). Write compound nouns/infinitives together (نانخواردن, فڕێدان, هەڵگرتن, لەگەڵ, لەژێر, لەسەر, مارماسی, دووشەممە, سێشەممە).
        10. PREPOSITIONS پێ / تێ / لێ: Write infinitives together (پێدان, تێگەیشتن, لێدان), but keep conjugated verbs separate (پێی دەڵێم, تێ دەگەم, لێی کرد).
        11. NUMBERS: Write compound numbers separately (بیست و یەک, سێ و پێنج, دوو سەد, یەک هەزار).
        12. PUNCTUATION: Add natural Kurdish punctuation (، . ؟ ! : ؛). No space before punctuation, exactly one space after.
        13. OUTPUT ONLY the final transcribed Kurdish text. No notes, no explanations, no quotes.
    """.trimIndent()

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
                // کوالێتی بەرز بۆ ڕوونی تەواوی پیت و وشەکان لەلایەن AIـەوە
                setAudioSamplingRate(44100)
                setAudioEncodingBitRate(96000)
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
                val rawTranscription = sendToWorker(base64Audio, "audio/mp4")
                val transcription = rawTranscription?.let { cleanKurdishPunctuation(it) }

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
