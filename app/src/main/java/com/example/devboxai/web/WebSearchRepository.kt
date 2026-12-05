package com.example.devboxai.web

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

class WebSearchRepository {
    private val client: OkHttpClient get() = sharedClient

    companion object {
        private val sharedClient = OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .writeTimeout(10, TimeUnit.SECONDS)
            .build()
    }

    suspend fun search(query: String): String = withContext(Dispatchers.IO) {
        try {
            val q = URLEncoder.encode(query, "UTF-8")
            val req = Request.Builder()
                .url("https://api.duckduckgo.com/?q=$q&format=json&no_html=1&skip_disambig=1").build()
            client.newCall(req).execute().use { res ->
                // Bug fix: HTTP error body ko bhi JSON maan kar parse karte
                // the — ab status pehle check karo.
                if (!res.isSuccessful) return@withContext "Search error: HTTP ${res.code}"
                val obj = JSONObject(res.body?.string().orEmpty())
                val abstract = obj.optString("AbstractText", "")
                if (abstract.isNotBlank()) return@withContext abstract
                val related = obj.optJSONArray("RelatedTopics")
                if (related != null && related.length() > 0) {
                    val sb = StringBuilder()
                    var shown = 0
                    for (i in 0 until related.length()) {
                        if (shown >= 5) break
                        val item = related.optJSONObject(i) ?: continue
                        // Bug fix: kuch topics nested "Topics" array me hote
                        // hain — pehle wo chhoot jaate the.
                        val nested = item.optJSONArray("Topics")
                        if (nested != null) {
                            for (j in 0 until nested.length()) {
                                if (shown >= 5) break
                                val t = nested.optJSONObject(j)?.optString("Text", "").orEmpty()
                                if (t.isNotBlank()) { sb.append("• ").append(t).append("\n"); shown++ }
                            }
                        } else {
                            val t = item.optString("Text", "")
                            if (t.isNotBlank()) { sb.append("• ").append(t).append("\n"); shown++ }
                        }
                    }
                    return@withContext sb.toString().ifBlank { "No results." }
                }
                "No results for: $query"
            }
        } catch (e: CancellationException) { throw e }
          catch (e: Exception) { "Search error: ${e.message}" }
    }
}
