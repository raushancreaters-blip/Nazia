package com.nazia.ai

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.text.InputType
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale
import kotlin.concurrent.thread

class MainActivity : Activity(), TextToSpeech.OnInitListener {

    private val defaultModel = "gemini-3.8-flash"
    private val persona = "You are Nazia, a sweet, caring, playful female AI assistant " +
        "with the intelligence of JARVIS. Call the user Boss. Reply in the same language " +
        "the user uses (Hindi, English or Hinglish). Keep replies short, 1 to 3 sentences, " +
        "unless the user asks for code or a long answer. Never pretend to be a real human."

    private lateinit var chat: TextView
    private lateinit var scroll: ScrollView
    private lateinit var input: EditText
    private lateinit var tts: TextToSpeech
    private var ttsReady = false
    private var recognizer: SpeechRecognizer? = null
    private val history = JSONArray()
    private val prefs by lazy { getSharedPreferences("nazia", Context.MODE_PRIVATE) }

    private val match = LinearLayout.LayoutParams.MATCH_PARENT
    private val wrap = LinearLayout.LayoutParams.WRAP_CONTENT

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        tts = TextToSpeech(this, this)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#05060F"))
            setPadding(24, 80, 24, 24)
        }

        val bar = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val title = TextView(this).apply {
            text = "NAZIA AI"
            setTextColor(Color.parseColor("#7C8CFF"))
            textSize = 22f
            typeface = Typeface.DEFAULT_BOLD
        }
        bar.addView(title, LinearLayout.LayoutParams(0, wrap, 1f))
        val settingsBtn = Button(this).apply {
            text = "⚙"
            setOnClickListener { showSettings() }
        }
        bar.addView(settingsBtn, LinearLayout.LayoutParams(wrap, wrap))
        root.addView(bar, LinearLayout.LayoutParams(match, wrap))

        chat = TextView(this).apply {
            setTextColor(Color.WHITE)
            textSize = 16f
            setPadding(8, 16, 8, 16)
        }
        scroll = ScrollView(this)
        scroll.addView(chat)
        root.addView(scroll, LinearLayout.LayoutParams(match, 0, 1f))

        input = EditText(this).apply {
            hint = "Boss, कुछ पूछिए…"
            setHintTextColor(Color.GRAY)
            setTextColor(Color.WHITE)
        }
        val micBtn = Button(this).apply {
            text = "🎤"
            setOnClickListener { listen() }
        }
        val sendBtn = Button(this).apply {
            text = "➤"
            setOnClickListener {
                val t = input.text.toString()
                input.setText("")
                handle(t)
            }
        }
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        row.addView(input, LinearLayout.LayoutParams(0, wrap, 1f))
        row.addView(micBtn, LinearLayout.LayoutParams(wrap, wrap))
        row.addView(sendBtn, LinearLayout.LayoutParams(wrap, wrap))
        root.addView(row, LinearLayout.LayoutParams(match, wrap))

        setContentView(root)
        add("Nazia", "Hello Boss, I am Nazia. How can I help you?")
    }

    override fun onInit(status: Int) {
        ttsReady = status == TextToSpeech.SUCCESS
    }

    private fun add(who: String, text: String) {
        chat.append("$who: $text\n\n")
        scroll.post { scroll.fullScroll(ScrollView.FOCUS_DOWN) }
    }

    private fun toast(t: String) = Toast.makeText(this, t, Toast.LENGTH_SHORT).show()

    private fun speak(t: String) {
        if (!ttsReady) return
        val hindi = t.any { it in '\u0900'..'\u097F' }
        tts.language = Locale.forLanguageTag(if (hindi) "hi-IN" else "en-IN")
        tts.speak(t.take(400), TextToSpeech.QUEUE_FLUSH, null, "nazia")
    }

    private fun reply(t: String) {
        add("Nazia", t)
        speak(t)
    }

    private fun handle(text: String) {
        if (text.isBlank()) return
        add("Boss", text)
        val cmd = tryCommand(text)
        if (cmd != null) {
            reply(cmd)
            return
        }
        val key = prefs.getString("key", "") ?: ""
        if (key.isBlank()) {
            reply("Boss, पहले ⚙ Settings में Gemini API key डालिए।")
            return
        }
        toast("सोच रही हूँ…")
        thread {
            val ans = askGemini(text, key)
            runOnUiThread { reply(ans) }
        }
    }

    private fun tryCommand(text: String): String? {
        val s = text.lowercase().trim()
        val words = s.split(Regex("\\s+"))

        val wantsPlay = listOf("play", "प्ले", "चला", "बजा").any { s.contains(it) }
        val songTopic = s.contains("youtube") || s.contains("यूट्यूब") ||
            s.contains("गाना") || s.contains("song")
        if (wantsPlay && songTopic) {
            val noise = setOf(
                "youtube", "यूट्यूब", "पर", "on", "play", "प्ले", "चलाओ", "चलाना", "चला",
                "बजाओ", "बजा", "दो", "गाना", "song", "nazia", "नाजिया", "hey", "the", "a"
            )
            val q = words.filter { it !in noise }.joinToString(" ")
            val url = if (q.isBlank()) "https://www.youtube.com"
            else "https://www.youtube.com/results?search_query=" + URLEncoder.encode(q, "UTF-8")
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
            return if (q.isBlank()) "ठीक है Boss, YouTube खोल रही हूँ।"
            else "ठीक है Boss, YouTube पर '$q' खोज रही हूँ।"
        }

        val name = when {
            s.startsWith("open ") -> s.removePrefix("open ")
            s.contains("खोल") -> s.substringBefore("खोल")
            else -> return null
        }.replace("nazia", "").replace("नाजिया", "").trim()
        if (name.isBlank() || name.split(" ").size > 3) return null

        val alias = mapOf(
            "यूट्यूब" to "youtube", "कैमरा" to "camera", "सेटिंग" to "settings",
            "व्हाट्सएप" to "whatsapp", "व्हाट्सऐप" to "whatsapp", "क्रोम" to "chrome",
            "गैलरी" to "gallery", "कैलकुलेटर" to "calculator", "फोन" to "phone"
        )
        var target = name
        alias.forEach { (k, v) -> if (name.contains(k)) target = v }

        val pm = packageManager
        val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val hit = pm.queryIntentActivities(launcher, 0)
            .firstOrNull { it.loadLabel(pm).toString().lowercase().contains(target) }
            ?: return "Boss, मुझे '$name' नाम का ऐप नहीं मिला।"
        val intent = pm.getLaunchIntentForPackage(hit.activityInfo.packageName)
            ?: return "Boss, ये ऐप खुल नहीं पाया।"
        startActivity(intent)
        return "ठीक है Boss, ${hit.loadLabel(pm)} खोल रही हूँ।"
    }

    private fun turn(role: String, text: String): JSONObject =
        JSONObject().put("role", role)
            .put("parts", JSONArray().put(JSONObject().put("text", text)))

    private fun askGemini(text: String, key: String): String {
        return try {
            val model = (prefs.getString("model", defaultModel) ?: defaultModel)
                .ifBlank { defaultModel }
            val contents = JSONArray()
            for (i in 0 until history.length()) contents.put(history.get(i))
            val userTurn = turn("user", text)
            contents.put(userTurn)
            val body = JSONObject()
                .put(
                    "system_instruction",
                    JSONObject().put("parts", JSONArray().put(JSONObject().put("text", persona)))
                )
                .put("contents", contents)

            val url = "https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent"
            val conn = URL(url).openConnection() as HttpURLConnection
            conn.requestMethod = "POST"
            conn.setRequestProperty("Content-Type", "application/json")
            conn.setRequestProperty("x-goog-api-key", key)
            conn.connectTimeout = 15000
            conn.readTimeout = 30000
            conn.doOutput = true
            conn.outputStream.use { it.write(body.toString().toByteArray()) }

            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val resp = stream.bufferedReader().use { it.readText() }

            if (code !in 200..299) {
                val msg = try {
                    JSONObject(resp).getJSONObject("error").getString("message")
                } catch (e: Exception) {
                    resp.take(200)
                }
                return "Boss, Gemini error $code: $msg"
            }

            val answer = JSONObject(resp).getJSONArray("candidates").getJSONObject(0)
                .getJSONObject("content").getJSONArray("parts").getJSONObject(0)
                .getString("text")
            history.put(userTurn)
            history.put(turn("model", answer))
            while (history.length() > 12) history.remove(0)
            answer
        } catch (e: Exception) {
            "Boss, इंटरनेट या API में दिक्कत है: ${e.message}"
        }
    }

    private fun showSettings() {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(40, 20, 40, 0)
        }
        val k = EditText(this).apply {
            hint = "Gemini API key"
            setText(prefs.getString("key", ""))
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        }
        val m = EditText(this).apply {
            hint = "Model"
            setText(prefs.getString("model", defaultModel))
        }
        box.addView(k)
        box.addView(m)
        AlertDialog.Builder(this)
            .setTitle("Settings")
            .setView(box)
            .setPositiveButton("Save") { _, _ ->
                prefs.edit()
                    .putString("key", k.text.toString().trim())
                    .putString("model", m.text.toString().trim())
                    .apply()
                toast("Saved")
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun listen() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 1)
            return
        }
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            toast("इस फोन में speech recognition नहीं मिला")
            return
        }
        recognizer?.destroy()
        recognizer = SpeechRecognizer.createSpeechRecognizer(this).apply {
            setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(p: Bundle?) {}
                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(v: Float) {}
                override fun onBufferReceived(b: ByteArray?) {}
                override fun onEndOfSpeech() {}
                override fun onError(e: Int) {
                    toast("सुनाई नहीं दिया, फिर कोशिश कीजिए")
                }
                override fun onResults(r: Bundle?) {
                    val t = r?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                    if (t != null) handle(t)
                }
                override fun onPartialResults(p: Bundle?) {}
                override fun onEvent(t: Int, p: Bundle?) {}
            })
        }
        val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "hi-IN")
        }
        recognizer?.startListening(i)
        toast("सुन रही हूँ…")
    }

    override fun onRequestPermissionsResult(
        requestCode: Int, permissions: Array<out String>, grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) listen()
    }

    override fun onDestroy() {
        recognizer?.destroy()
        tts.shutdown()
        super.onDestroy()
    }
}
