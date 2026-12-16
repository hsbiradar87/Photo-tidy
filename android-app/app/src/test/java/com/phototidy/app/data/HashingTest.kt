package com.phototidy.app.data

import android.graphics.Bitmap
import android.graphics.Color
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class HashingTest {
    @Test
    fun distance_countsDifferentBits() {
        assertEquals(0, Hashing.distance(0x1234L, 0x1234L))
        assertEquals(1, Hashing.distance(0L, 1L))
        assertEquals(64, Hashing.distance(0L, -1L))
        assertEquals(Hashing.distance(7L, 100L), Hashing.distance(100L, 7L))
    }

    @Test
    fun isTexty_spotsBlackOnWhitePictures() {
        assertTrue(Hashing.isTexty(mini(text = 3)))
        assertTrue(Hashing.isTexty(mini(value = 250)))
        assertFalse(Hashing.isTexty(mini(value = 128)))
    }

    @Test
    fun detailDifference_isZeroForTheSamePicture_andLargeForDifferentText() {
        assertEquals(0f, Hashing.detailDifference(mini(text = 1), mini(text = 1)), 0f)
        assertEquals(0f, Hashing.detailDifference(mini(value = 10), mini(value = 200)), 0f)
        assertTrue(Hashing.detailDifference(mini(text = 1), mini(text = 2)) > Strictness.LOOSE.maxTextDetail)
    }

    private fun gradient(w: Int, h: Int, reverse: Boolean = false): Bitmap {
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        for (y in 0 until h) for (x in 0 until w) {
            val t = ((x * 255) / (w - 1)).let { if (reverse) 255 - it else it }
            val v = (t + (y * 40) / h).coerceAtMost(255)
            b.setPixel(x, y, Color.rgb(v, v, v))
        }
        return b
    }

    @Test
    fun dHash_matchesAResizedCopy_andNotADifferentPicture() {
        val original = Hashing.dHash(gradient(400, 300))
        val resized = Hashing.dHash(gradient(120, 90))
        val mirrored = Hashing.dHash(gradient(400, 300, reverse = true))

        assertTrue(Hashing.distance(original, resized) <= Strictness.STRICT.maxDistance)
        assertTrue(Hashing.distance(original, mirrored) > Strictness.LOOSE.maxDistance)
    }

    @Test
    fun mini_isA64x64GreyCopy() {
        val m = Hashing.mini(gradient(300, 200))
        assertEquals(Hashing.MINI * Hashing.MINI, m.size)
    }

    @Test
    fun quality_flagsDarkAndBlurryAtItsThresholds() {
        assertTrue(Quality(39.9f, 100f).isDark)
        assertFalse(Quality(40f, 100f).isDark)
        assertTrue(Quality(120f, 14.9f).isBlurry)
        assertFalse(Quality(120f, 15f).isBlurry)
    }
}
