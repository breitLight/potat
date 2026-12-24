package com.jrs8205.appletvremote.nowplaying

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Shader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

object Images {
    private const val MAX_BYTES = 8L * 1024 * 1024
    private const val MAX_SIDE = 800

    private val http by lazy { OkHttpClient.Builder().callTimeout(10, TimeUnit.SECONDS).followSslRedirects(false).build() }

    /** Loads a cover from the address an app on the TV named; null when that fails. */
    suspend fun fetch(url: String): ByteArray? = withContext(Dispatchers.IO) {
        runCatching {
            http.newCall(Request.Builder().url(url).build()).execute().use { reply ->
                val body = reply.body
                if (!reply.isSuccessful || body.contentLength() > MAX_BYTES) return@use null
                body.source().let { source -> if (source.request(MAX_BYTES + 1)) null else source.readByteArray() }
            }
        }.getOrNull()
    }

    fun decode(image: ByteArray): Bitmap? = runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(image, 0, image.size, bounds)
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= MAX_SIDE) sample *= 2
        BitmapFactory.decodeByteArray(image, 0, image.size, BitmapFactory.Options().apply { inSampleSize = sample })
    }.getOrNull()

    /** A small square cut from the middle with rounded corners: a widget gets its pictures sent, so they must stay small. */
    fun thumbnail(image: Bitmap, side: Int): Bitmap {
        val scale = side.toFloat() / minOf(image.width, image.height)
        val shader = BitmapShader(image, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
        shader.setLocalMatrix(android.graphics.Matrix().apply {
            setScale(scale, scale)
            postTranslate((side - image.width * scale) / 2f, (side - image.height * scale) / 2f)
        })
        return Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888).also { target ->
            val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply { this.shader = shader }
            Canvas(target).drawRoundRect(0f, 0f, side.toFloat(), side.toFloat(), side * 0.2f, side * 0.2f, paint)
        }
    }
}
