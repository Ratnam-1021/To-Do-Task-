package com.example.ui

import android.util.Log
import com.example.BuildConfig
import com.example.data.Task
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

object GeminiSuggestHelper {
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, java.util.concurrent.TimeUnit.SECONDS)
        .readTimeout(15, java.util.concurrent.TimeUnit.SECONDS)
        .build()

    data class SuggestionResult(
        val priority: String,
        val tags: List<String>
    )

    suspend fun suggestForTask(title: String, existingTasks: List<Task>): SuggestionResult? = withContext(Dispatchers.IO) {
        val apiKey = try { BuildConfig.GEMINI_API_KEY } catch (e: Exception) { "" }
        if (apiKey.isEmpty() || apiKey == "null") {
            Log.e("GeminiSuggest", "API key is missing")
            return@withContext null
        }

        val existingContext = existingTasks.take(15).joinToString("\n") { "- ${it.title} (Priority: ${it.priority}, Tags: ${it.tagsString})" }

        val prompt = """
            You are a smart task manager assistant.
            Given the new task title, suggest:
            1. An appropriate priority level: "Low", "Medium", or "High".
            2. Up to 3 relevant short task tags (lowercase, no hash #).
            
            Existing tasks context to match style:
            $existingContext
            
            New Task Title: "$title"
            
            Respond strictly in JSON format as:
            {
              "priority": "Low" | "Medium" | "High",
              "tags": ["tag1", "tag2"]
            }
        """.trimIndent()

        val url = "https://generativelanguage.googleapis.com/v1beta/models/gemini-3.5-flash:generateContent?key=$apiKey"

        val jsonRequest = JSONObject().apply {
            put("contents", JSONArray().apply {
                put(JSONObject().apply {
                    put("parts", JSONArray().apply {
                        put(JSONObject().apply {
                            put("text", prompt)
                        })
                    })
                })
            })
            put("generationConfig", JSONObject().apply {
                put("responseMimeType", "application/json")
            })
        }

        val mediaType = "application/json; charset=utf-8".toMediaType()
        val requestBody = jsonRequest.toString().toRequestBody(mediaType)

        val request = Request.Builder()
            .url(url)
            .post(requestBody)
            .build()

        try {
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    Log.e("GeminiSuggest", "Request failed with code: ${response.code}")
                    return@withContext null
                }
                val responseBody = response.body?.string() ?: return@withContext null
                val rootJson = JSONObject(responseBody)
                val candidates = rootJson.getJSONArray("candidates")
                if (candidates.length() > 0) {
                    val firstCandidate = candidates.getJSONObject(0)
                    val content = firstCandidate.getJSONObject("content")
                    val parts = content.getJSONArray("parts")
                    if (parts.length() > 0) {
                        val text = parts.getJSONObject(0).getString("text").trim()
                        val resultJson = JSONObject(text)
                        val priority = resultJson.optString("priority", "Medium")
                        val tagsArray = resultJson.optJSONArray("tags")
                        val tags = mutableListOf<String>()
                        if (tagsArray != null) {
                            for (i in 0 until tagsArray.length()) {
                                tags.add(tagsArray.getString(i).trim().lowercase())
                            }
                        }
                        return@withContext SuggestionResult(
                            priority = if (priority in listOf("Low", "Medium", "High")) priority else "Medium",
                            tags = tags
                        )
                    }
                }
            }
        } catch (e: Exception) {
            Log.e("GeminiSuggest", "Error calling Gemini", e)
        }
        return@withContext null
    }
}
