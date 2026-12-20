package com.nazia.ai

import android.os.Bundle
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import kotlin.concurrent.thread

class MainActivity : AppCompatActivity() {
    private val model = "gemini-2.5-flash"
    private val persona = "Tum Nazia ho, ek pyaari girlfriend jaisi AI assistant. " +
        "Hinglish me pyaar se, chhote jawab do."

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        val prefs = getSharedPreferences("nazia", MODE_PRIVATE)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(24, 24, 24, 24)
        }
        val key = EditText(this).apply {
            hint = "Gemini API key (Settings)"; setText(prefs.getString("key", ""))
        }
        val save = Button(this).apply { text = "Key save karo" }
        val chat = TextView(this).apply { textSize = 16f }
        val scroll = ScrollView(this).apply {
            addView(chat)
            layoutParams = LinearLayout.LayoutParams(-1, 0, 1f)
        }
        val input = EditText(this).apply { hint = "Nazia se baat karo..." }
        val send = Button(this).apply { text = "Bhejo" }
        listOf(key, save, scroll, input, send).forEach { root.addView(it) }
        setContentView(root)

        save.setOnClickListener {
            prefs.edit().putString("key", key.text.toString().trim()).apply()
            Toast.makeText(this, "Key save ho gayi", Toast.LENGTH_SHORT).show()
        }
        send.setOnClickListener {
            val q = input.text.toString().trim()
            if (q.isEmpty()) return@setOnClickListener
            input.setText("")
            chat.append("\nAap: $q\n")
            val k = prefs.getString("key", "") ?: ""
            thread {
                val a = try { ask(k, q) } catch (e: Exception) { "Error: ${e.message}" }
                runOnUiThread { chat.append("Nazia: $a\n") }
            }
        }
    }

    private fun ask(key: String, q: String): String {
        val url = URL("https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent?key=$key")
        val body = JSONObject()
            .put("systemInstruction", JSONObject().put("parts",
                JSONArray().put(JSONObject().put("text", persona))))
            .put("contents", JSONArray().put(JSONObject().put("parts",
                JSONArray().put(JSONObject().put("text", q)))))
        val c = url.openConnection() as HttpURLConnection
        c.requestMethod = "POST"
        c.setRequestProperty("Content-Type", "application/json")
        c.doOutput = true
        c.outputStream.write(body.toString().toByteArray())
        val s = if (c.responseCode in 200..299) c.inputStream else c.errorStream
        val txt = s.bufferedReader().readText()
        if (c.responseCode !in 200..299) return "Error ${c.responseCode}: $txt"
        return JSONObject(txt).getJSONArray("candidates").getJSONObject(0)
            .getJSONObject("content").getJSONArray("parts").getJSONObject(0).getString("text")
    }
}
