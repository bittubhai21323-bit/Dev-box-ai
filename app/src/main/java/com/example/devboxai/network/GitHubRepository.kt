package com.example.devboxai.network

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

class GitHubRepository {
    // Bug fix (audit 2026-12-05): shared client + explicit timeouts —
    // pehle har instance naya client banata tha, timeout default par tha.
    private val client: OkHttpClient get() = sharedClient

    companion object {
        private val sharedClient = OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .writeTimeout(10, TimeUnit.SECONDS)
            .build()
    }
    suspend fun repos(token: String): String = withContext(Dispatchers.IO) {
        if (token.isBlank()) return@withContext "Settings → GitHub token daalo."
        try {
            val req = Request.Builder()
                .url("https://api.github.com/user/repos?per_page=10")
                .header("Authorization", "Bearer $token")
                .header("Accept", "application/vnd.github+json").build()
            client.newCall(req).execute().use { res ->
                val body = res.body?.string().orEmpty()
                if (res.isSuccessful) body else "GitHub error ${res.code}: $body"
            }
        } catch (e: CancellationException) { throw e }
          catch (e: Exception) { "GitHub error: ${e.message}" }
    }
}
