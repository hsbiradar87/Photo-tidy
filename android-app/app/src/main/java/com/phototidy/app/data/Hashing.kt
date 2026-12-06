package com.phototidy.app.data

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.Color
import android.util.Size
import java.security.MessageDigest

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
    fun perceptualHash(resolver: ContentResolver, photo: Photo): Long? {
        var thumb: Bitmap? = null
        var small: Bitmap? = null
        return try {
            thumb = resolver.loadThumbnail(photo.uri, Size(96, 96), null)
            small = Bitmap.createScaledBitmap(thumb, 9, 8, true)
            var hash = 0L
            var bit = 0
            for (y in 0 until 8) {
                for (x in 0 until 8) {
                    if (luma(small.getPixel(x, y)) > luma(small.getPixel(x + 1, y))) {
                        hash = hash or (1L shl bit)
                    }
                    bit++
                }
            }
            hash
        } catch (e: Exception) {
            null
        } finally {
            if (small !== thumb) small?.recycle()
            thumb?.recycle()
        }
    }

    private fun luma(c: Int): Int =
        (Color.red(c) * 299 + Color.green(c) * 587 + Color.blue(c) * 114) / 1000

    fun distance(a: Long, b: Long): Int = java.lang.Long.bitCount(a xor b)
}
