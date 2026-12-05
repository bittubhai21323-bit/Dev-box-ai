package com.example.devboxai.ui

import android.graphics.BitmapFactory
import android.util.Base64
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext

/**
 * Full-screen hacker photo background for EVERY section (Boss, 2026-12-01:
 * "sabhi section me background me ye photo full screen pe" — Scanner, APK,
 * sabhi section). The photo ships as a base64 asset (app_bg.b64) because
 * the repo push route is text-only. A dark overlay keeps text readable.
 *
 * Bitmap ek hi baar decode hota hai (process-level cache) — pehle har
 * DevBoxBackground instance (loading, license, drawer, main) aur har
 * rotation par poora photo dobara decode hota tha.
 */
private object BgCache {
    @Volatile var bitmap: androidx.compose.ui.graphics.ImageBitmap? = null
    @Volatile var tried: Boolean = false
}

@Composable
fun DevBoxBackground(content: @Composable () -> Unit) {
    val context = LocalContext.current
    val bitmap = remember {
        if (!BgCache.tried) {
            synchronized(BgCache) {
                if (!BgCache.tried) {
                    BgCache.tried = true
                    BgCache.bitmap = try {
                        val b64 = context.assets.open("app_bg.b64").bufferedReader().use { it.readText() }
                        val bytes = Base64.decode(b64, Base64.DEFAULT)
                        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
                    } catch (_: Exception) {
                        null
                    }
                }
            }
        }
        BgCache.bitmap
    }
    Box(Modifier.fillMaxSize()) {
        if (bitmap != null) {
            Image(
                bitmap = bitmap,
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop
            )
            // Dark veil so light text/cards stay readable over the photo
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.62f)))
        } else {
            Box(Modifier.fillMaxSize().background(Color(0xFF050A08)))
        }
        content()
    }
}
