package com.phototidy.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Plain JVM tests: the source decides what is offered as "old screenshots" or "WhatsApp forwards". */
class SourceDetectorTest {
    private fun detect(path: String?, name: String = "x.jpg", owner: String? = null) = SourceDetector.detect(path, name, owner)

    @Test
    fun theAppsOwnFolders_winOverEverythingElse() {
        assertEquals(PhotoSource.TO_DELETE, detect("Pictures/To delete/", "IMG-20240101-WA0001.jpg", "com.whatsapp"))
        assertEquals(PhotoSource.TO_DELETE, detect("pictures/to delete/"))
        assertEquals(PhotoSource.SCREENSHOT, detect("Pictures/Sorted/Screenshots/", "IMG_20240101_1.jpg"))
        assertEquals(PhotoSource.WHATSAPP, detect("Pictures/Sorted/WhatsApp/"))
    }

    @Test
    fun messagingApps() {
        assertEquals(PhotoSource.WHATSAPP, detect("Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Images/"))
        assertEquals(PhotoSource.WHATSAPP, detect("Pictures/", "IMG-20240101-WA0007.jpg"))
        assertEquals(PhotoSource.WHATSAPP, detect("Pictures/", owner = "com.whatsapp.w4b"))
        assertEquals(PhotoSource.TELEGRAM, detect("Pictures/Telegram/"))
        assertEquals(PhotoSource.INSTAGRAM, detect("Pictures/", owner = "com.instagram.android"))
        assertEquals(PhotoSource.FACEBOOK, detect("Pictures/Messenger/"))
        assertEquals(PhotoSource.SNAPCHAT, detect("Pictures/Snapchat/"))
    }

    @Test
    fun cameraScreenshotsAndDownloads() {
        assertEquals(PhotoSource.CAMERA, detect("DCIM/Camera/", "PXL_20240101_123456.jpg"))
        assertEquals(PhotoSource.CAMERA, detect("Pictures/", owner = "com.google.android.googlecamera"))
        assertEquals(PhotoSource.SCREENSHOT, detect("DCIM/Screenshots/", "Screenshot_20240101.png"))
        assertEquals(PhotoSource.SCREENSHOT, detect("Pictures/", "screenshot_1.png"))
        assertEquals(PhotoSource.DOWNLOAD, detect("Download/"))
        assertEquals(PhotoSource.BLUETOOTH, detect("Pictures/Nearby Share/"))
        assertEquals(PhotoSource.OTHER, detect(null, "random.png"))
    }

    @Test
    fun wordOverlap_isShareOfWordsInCommon() {
        assertEquals(1f, SmartAi.overlap(emptySet(), emptySet()), 0f)
        assertEquals(1f, SmartAi.overlap(setOf("a", "b"), setOf("b", "a")), 0f)
        assertEquals(0f, SmartAi.overlap(setOf("a"), setOf("b")), 0f)
        assertEquals(1f / 3f, SmartAi.overlap(setOf("a", "b"), setOf("b", "c")), 1e-6f)
    }

    @Test
    fun words_areLowercaseAndSkipSingleLetters() {
        val w = SmartAi.words("Pay RENT by Monday, a 2nd time ✓")
        assertTrue(w.containsAll(setOf("pay", "rent", "by", "monday", "2nd", "time")))
        assertTrue("a" !in w)
    }
}
