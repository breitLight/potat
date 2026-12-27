package com.jrs8205.appletvremote.nowplaying

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Shader
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

object Images {
    private const val MAX_BYTES = 8L * 1024 * 1024
    private const val MAX_SIDE = 800

    private val http by lazy { OkHttpClient.Builder().callTimeout(10, TimeUnit.SECONDS).followSslRedirects(false).build() }

    /** Loads a cover from the address an app on the TV named, or throws. */
    suspend fun fetch(url: String): ByteArray = withContext(Dispatchers.IO) {
        http.newCall(Request.Builder().url(url).build()).execute().use { reply ->
            if (!reply.isSuccessful) throw CoverRefused("HTTP ${reply.code}", final = reply.code in 400..499 && reply.code != 408 && reply.code != 429)
            val source = reply.body.source()
            if (reply.body.contentLength() > MAX_BYTES || source.request(MAX_BYTES + 1)) throw CoverRefused("too large", final = true)
            source.readByteArray()
        }
    }

    fun decode(image: ByteArray): Bitmap? = runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(image, 0, image.size, bounds)
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= MAX_SIDE) sample *= 2
        BitmapFactory.decodeByteArray(image, 0, image.size, BitmapFactory.Options().apply { inSampleSize = sample })
    }.getOrNull()

    /** A small square cut from the middle with rounded corners: a widget gets its pictures sent, so they must stay small. */
    fun thumbnail(image: Bitmap, side: Int): Bitmap = rounded(image, side, side, side * 0.2f)

    /** The whole of a film poster or an album cover. What is wider than high, such as a still, is cut to a square. */
    fun poster(image: Bitmap, height: Int): Bitmap =
        rounded(image, (height * (image.width.toFloat() / image.height).coerceIn(0.6f, 1f)).toInt(), height, height * 0.15f)

    private fun rounded(image: Bitmap, width: Int, height: Int, radius: Float): Bitmap {
        val scale = maxOf(width.toFloat() / image.width, height.toFloat() / image.height)
        val shader = BitmapShader(image, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
        shader.setLocalMatrix(android.graphics.Matrix().apply {
            setScale(scale, scale)
            postTranslate((width - image.width * scale) / 2f, (height - image.height * scale) / 2f)
        })
        return Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also { target ->
            val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply { this.shader = shader }
            Canvas(target).drawRoundRect(0f, 0f, width.toFloat(), height.toFloat(), radius, radius, paint)
        }
    }

    /** The colour a cover is remembered by: its average, in which strong colours count for more than grey, black and white. */
    fun tint(image: Bitmap): Int? {
        val small = Bitmap.createScaledBitmap(image, 16, 16, true)
        val hsv = FloatArray(3)
        var red = 0f; var green = 0f; var blue = 0f; var total = 0f
        for (y in 0 until 16) for (x in 0 until 16) {
            val color = small.getPixel(x, y)
            // The rounded corners are empty.
            if (Color.alpha(color) < 128) continue
            Color.colorToHSV(color, hsv)
            val weight = 0.02f + hsv[1] * hsv[2]
            red += Color.red(color) * weight; green += Color.green(color) * weight; blue += Color.blue(color) * weight
            total += weight
        }
        return if (total == 0f) null else Color.rgb((red / total).toInt(), (green / total).toInt(), (blue / total).toInt())
    }
}
