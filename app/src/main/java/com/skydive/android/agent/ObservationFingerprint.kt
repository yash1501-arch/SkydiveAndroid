package com.skydive.android.agent

import android.graphics.Bitmap
import java.security.MessageDigest

object ObservationFingerprint {
    fun of(observation: Observation): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val semantic = buildString {
            append(observation.packageName.orEmpty())
            append('|')
            append(observation.accessibilityVersion)
            observation.accessibilityElements.take(250).forEach {
                append('|').append(it.id)
                append('|').append(it.text.orEmpty())
                append('|').append(it.contentDescription.orEmpty())
                append('|').append(it.enabled)
                append('|').append(it.clickable)
                append('|').append(it.editable)
                append('|').append(it.scrollable)
                append('|').append(it.x).append(',').append(it.y)
                append(',').append(it.width).append(',').append(it.height)
            }
        }
        digest.update(semantic.toByteArray(Charsets.UTF_8))

        observation.screenshot?.let { addBitmapSample(digest, it) }

        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun addBitmapSample(digest: MessageDigest, bitmap: Bitmap) {
        if (bitmap.isRecycled || bitmap.width <= 0 || bitmap.height <= 0) return
        val sampleW = 24
        val sampleH = 24
        val pixels = IntArray(sampleW * sampleH)
        for (y in 0 until sampleH) {
            val sy = (y * bitmap.height / sampleH).coerceAtMost(bitmap.height - 1)
            for (x in 0 until sampleW) {
                val sx = (x * bitmap.width / sampleW).coerceAtMost(bitmap.width - 1)
                pixels[y * sampleW + x] = bitmap.getPixel(sx, sy)
            }
        }
        val bytes = ByteArray(pixels.size * 4)
        var i = 0
        for (pixel in pixels) {
            bytes[i++] = (pixel shr 24).toByte()
            bytes[i++] = (pixel shr 16).toByte()
            bytes[i++] = (pixel shr 8).toByte()
            bytes[i++] = pixel.toByte()
        }
        digest.update(bytes)
    }
}
