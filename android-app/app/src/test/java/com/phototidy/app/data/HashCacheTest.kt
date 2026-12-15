package com.phototidy.app.data

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith

/** A stale fingerprint could group two different photos, so the cache must only reuse unchanged files. */
@RunWith(AndroidJUnit4::class)
class HashCacheTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test
    fun savedFingerprints_comeBackAfterLoading() {
        val file = tmp.newFile("hashes.bin")
        val p = photo(7)
        HashCache(file).apply {
            get(p).apply { dHash = 42L; sha = "abc"; quality = Quality(10f, 20f) }
            save()
        }

        val e = HashCache(file).apply { load() }.get(p)
        assertEquals(42L, e.dHash)
        assertEquals("abc", e.sha)
        assertEquals(Quality(10f, 20f), e.quality)
    }

    @Test
    fun aFileThatChangedSizeOrTime_isFingerprintedAgain() {
        val file = tmp.newFile("hashes.bin")
        val p = photo(7)
        HashCache(file).apply { get(p).apply { dHash = 42L; sha = "abc" }; save() }

        val cache = HashCache(file).apply { load() }
        val resized = cache.get(p.copy(size = p.size + 1))
        assertNull(resized.dHash)
        assertNull(resized.sha)

        val cache2 = HashCache(file).apply { load() }
        val touched = cache2.get(p.copy(dateModified = p.dateModified + 1))
        assertNull(touched.dHash)
    }

    @Test
    fun aDamagedOrMissingFile_startsEmptyInsteadOfCrashing() {
        val damaged = tmp.newFile("bad.bin").apply { writeBytes(byteArrayOf(0, 0, 0, 2, 0, 0, 0, 9, 1)) }
        assertNull(HashCache(damaged).apply { load() }.get(photo(1)).sha)

        val missing = tmp.root.resolve("nope.bin")
        assertNull(HashCache(missing).apply { load() }.get(photo(1)).sha)
    }

    @Test
    fun aFileFromAnOtherVersion_isIgnored() {
        val file = tmp.newFile("old.bin").apply { writeBytes(byteArrayOf(0, 0, 0, 1, 0, 0, 0, 0)) }
        assertNull(HashCache(file).apply { load() }.get(photo(1)).dHash)
    }

    @Test
    fun retainOnly_forgetsDeletedPhotos() {
        val file = tmp.newFile("hashes.bin")
        HashCache(file).apply {
            get(photo(1)).sha = "one"
            get(photo(2)).sha = "two"
            retainOnly(setOf(2L))
            save()
        }
        val cache = HashCache(file).apply { load() }
        assertNull(cache.get(photo(1)).sha)
        assertEquals("two", cache.get(photo(2)).sha)
    }
}
