package com.phototidy.app.data

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.util.Size
import java.security.MessageDigest
import kotlin.math.abs

object Hashing {
    /** Exact fingerprint of the file bytes. Two photos with the same value are byte-for-byte identical. */
    fun contentHash(resolver: ContentResolver, photo: Photo): String? {
        return try {
            val md = MessageDigest.getInstance("SHA-256")
            val input = resolver.openInputStream(photo.uri) ?: return null
            input.use {
                val buf = ByteArray(64 * 1024)
                while (true) {
                    val n = it.read(buf)
                    if (n <= 0) break
                    md.update(buf, 0, n)
                }
            }
            md.digest().joinToString("") { b -> "%02x".format(b) }
        } catch (e: Exception) {
            null
        }
    }

    /**
     * "Looks like" fingerprint (difference hash, 64 bits). Shrinks the picture to 9x8 grey pixels
     * and records whether each pixel is brighter than its right-hand neighbour. Resized,
     * re-compressed (e.g. WhatsApp) or slightly edited copies give the same or a very close value.
     */
    data class Analysis(val dHash: Long, val quality: Quality)

    fun perceptualHash(resolver: ContentResolver, photo: Photo): Long? = analyze(resolver, photo)?.dHash

    /** Look-alike fingerprint plus brightness/sharpness, from one small thumbnail (works for videos too). */
    fun analyze(resolver: ContentResolver, photo: Photo): Analysis? {
        var thumb: Bitmap? = null
        return try {
            thumb = resolver.loadThumbnail(photo.uri, Size(Quality.SIZE, Quality.SIZE), null)
            Analysis(dHash(thumb), Quality.of(thumb))
        } catch (e: Exception) {
            null
        } finally {
            thumb?.recycle()
        }
    }

    fun dHash(src: Bitmap): Long {
        val small = Bitmap.createScaledBitmap(src, 9, 8, true)
        var hash = 0L
        var bit = 0
        for (y in 0 until 8) {
            for (x in 0 until 8) {
                if (luma(small.getPixel(x, y)) > luma(small.getPixel(x + 1, y))) hash = hash or (1L shl bit)
                bit++
            }
        }
        if (small !== src) small.recycle()
        return hash
    }

    private fun luma(c: Int): Int =
        (Color.red(c) * 299 + Color.green(c) * 587 + Color.blue(c) * 114) / 1000

    fun distance(a: Long, b: Long): Int = java.lang.Long.bitCount(a xor b)

    /** Side of the small grey picture used for the second, closer check. */
    const val MINI = 64

    /**
     * A 64x64 grey copy of the picture, for a closer comparison than the 64-bit fingerprint.
     * Thumbnails of any size are first brought to the same 128px size so phone, Takeout and
     * Google Photos copies compare fairly.
     */
    fun mini(src: Bitmap): ByteArray {
        val scale = Quality.SIZE.toFloat() / maxOf(src.width, src.height)
        val mid = if (scale < 1f) Bitmap.createScaledBitmap(
            src, (src.width * scale).toInt().coerceAtLeast(1), (src.height * scale).toInt().coerceAtLeast(1), true,
        ) else src
        val small = Bitmap.createScaledBitmap(mid, MINI, MINI, true)
        val px = IntArray(MINI * MINI)
        small.getPixels(px, 0, MINI, 0, 0, MINI, MINI)
        if (small !== mid && small !== src) small.recycle()
        if (mid !== src) mid.recycle()
        return ByteArray(px.size) { luma(px[it]).toByte() }
    }

    fun miniFromFile(path: String?): ByteArray? {
        if (path.isNullOrEmpty()) return null
        return try {
            val b = BitmapFactory.decodeFile(path) ?: return null
            mini(b).also { b.recycle() }
        } catch (e: Exception) {
            null
        }
    }

    /** Mostly near-white and near-black pixels: screenshots, chats, documents, memes with captions. */
    fun isTexty(m: ByteArray): Boolean {
        var n = 0
        for (b in m) { val v = b.toInt() and 0xff; if (v > 215 || v < 40) n++ }
        return n > m.size * 0.6f
    }

    /**
     * How different the fine detail (left/right brightness steps, i.e. letters and edges) is,
     * on average per pixel. Same picture re-saved or resized: well under 1. Two different chats
     * or documents with the same layout: 2 or more, even when the overall look is the same.
     */
    fun detailDifference(a: ByteArray, b: ByteArray): Float {
        var sum = 0L
        var n = 0
        for (y in 0 until MINI) for (x in 0 until MINI - 1) {
            val i = y * MINI + x
            val ea = abs((a[i].toInt() and 0xff) - (a[i + 1].toInt() and 0xff))
            val eb = abs((b[i].toInt() and 0xff) - (b[i + 1].toInt() and 0xff))
            sum += abs(ea - eb); n++
        }
        return sum.toFloat() / n
    }
}
