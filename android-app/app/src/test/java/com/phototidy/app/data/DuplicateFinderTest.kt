package com.phototidy.app.data

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.random.Random

/**
 * The finder decides which photos are offered for deletion: in every group, photos[0] is kept and the
 * rest are suggested for the trash. These tests pin down what may and may not end up in a group.
 */
@RunWith(AndroidJUnit4::class)
class DuplicateFinderTest {
    private val base = 0x5A5A_1234_F0F0_0F0FL

    private fun find(
        photos: List<Photo>,
        fp: Fingerprints,
        strictness: Strictness = Strictness.NORMAL,
        bestShot: Boolean = false,
        readText: ((Photo) -> Set<String>?)? = null,
    ) = DuplicateFinder(fp, readText).find(photos, strictness, bestShot, noProgress)

    // ---------- exact copies

    @Test
    fun exactCopies_areOneGroup_keepingTheHighestResolution() {
        val small = photo(1, size = 500_000, width = 1600, height = 1200, source = PhotoSource.WHATSAPP)
        val big = photo(2, size = 500_000, width = 4000, height = 3000)
        val mid = photo(3, size = 500_000, width = 2000, height = 1500)
        val fp = FakeFingerprints(shas = mapOf(1L to "aa", 2L to "aa", 3L to "aa"))

        val groups = find(listOf(small, big, mid), fp).groups

        assertEquals(1, groups.size)
        val g = groups[0]
        assertEquals(DuplicateKind.EXACT, g.kind)
        assertEquals(2L, g.photos[0].id)
        assertEquals(setOf(1L, 3L), g.photos.drop(1).map { it.id }.toSet())
        assertEquals(1_000_000L, g.reclaimableBytes)
        assertTrue("cache is saved after fingerprinting", fp.doneCalled)
    }

    @Test
    fun exactCopies_sameSizeAndResolution_keepTheCameraOriginalThenTheOldest() {
        val waCopy = photo(1, size = 800_000, source = PhotoSource.WHATSAPP, dateTaken = 100)
        val newerCamera = photo(2, size = 800_000, dateTaken = 300)
        val olderCamera = photo(3, size = 800_000, dateTaken = 200)
        val fp = FakeFingerprints(shas = mapOf(1L to "x", 2L to "x", 3L to "x"))

        val g = find(listOf(waCopy, newerCamera, olderCamera), fp).groups.single()

        assertEquals(listOf(3L, 2L, 1L), g.photos.map { it.id })
    }

    @Test
    fun filesOfDifferentByteSize_areNeverContentHashed() {
        val a = photo(1, size = 100)
        val b = photo(2, size = 200)
        val c = photo(3, size = 200)
        val fp = FakeFingerprints(shas = mapOf(1L to "s", 2L to "s", 3L to "s"))

        find(listOf(a, b, c), fp)

        assertEquals(setOf(2L, 3L), fp.shaAsked.toSet())
    }

    @Test
    fun sameSizeButDifferentContent_isNotAGroup() {
        val a = photo(1, size = 100)
        val b = photo(2, size = 100)
        val fp = FakeFingerprints(shas = mapOf(1L to "one", 2L to "two"))

        assertTrue(find(listOf(a, b), fp).groups.isEmpty())
    }

    @Test
    fun photosAlreadyInToDelete_areNeverComparedOrGrouped() {
        val kept = photo(1, size = 100)
        val parked = photo(2, size = 100, source = PhotoSource.TO_DELETE)
        val fp = FakeFingerprints(
            shas = mapOf(1L to "s", 2L to "s"),
            dhashes = mapOf(1L to base, 2L to base),
        )

        assertTrue(find(listOf(kept, parked), fp).groups.isEmpty())
        assertFalse(2L in fp.shaAsked)
    }

    @Test
    fun missingFingerprints_doNotGroupAnything() {
        val fp = FakeFingerprints()
        assertTrue(find(listOf(photo(1, size = 5), photo(2, size = 5)), fp).groups.isEmpty())
    }

    // ---------- look-alikes

    @Test
    fun lookAlikes_areGroupedOnlyWithinTheStrictnessDistance() {
        for (s in Strictness.entries) {
            val within = FakeFingerprints(dhashes = mapOf(1L to base, 2L to flip(base, s.maxDistance)))
            val g = find(listOf(photo(1), photo(2)), within, s).groups
            assertEquals("$s at its limit", 1, g.size)
            assertEquals(DuplicateKind.SIMILAR, g[0].kind)

            val beyond = FakeFingerprints(dhashes = mapOf(1L to base, 2L to flip(base, s.maxDistance + 1)))
            assertTrue("$s one bit past its limit", find(listOf(photo(1), photo(2)), beyond, s).groups.isEmpty())
        }
    }

    @Test
    fun strictnessLevels_getLooserInOrder() {
        val (strict, normal, loose) = Strictness.entries.let { Triple(it[0], it[1], it[2]) }
        assertTrue(strict.maxDistance < normal.maxDistance && normal.maxDistance < loose.maxDistance)
        assertTrue(strict.maxTextDetail < normal.maxTextDetail && normal.maxTextDetail < loose.maxTextDetail)
        assertTrue(strict.minTextOverlap > normal.minTextOverlap && normal.minTextOverlap > loose.minTextOverlap)
    }

    @Test
    fun aCropWithADifferentShape_isNotGroupedWithTheOriginal() {
        val original = photo(1, width = 4000, height = 3000)
        val squareCrop = photo(2, width = 3000, height = 3000)
        val portrait = photo(3, width = 3000, height = 4000)
        val fp = FakeFingerprints(dhashes = mapOf(1L to base, 2L to base, 3L to base))

        assertTrue(find(listOf(original, squareCrop, portrait), fp, Strictness.LOOSE).groups.isEmpty())
    }

    @Test
    fun aResizedCopyWithTheSameShape_isGrouped() {
        val original = photo(1, width = 4000, height = 3000)
        val resized = photo(2, width = 1600, height = 1200, size = 200_000)
        val fp = FakeFingerprints(dhashes = mapOf(1L to base, 2L to flip(base, 1)))

        val g = find(listOf(resized, original), fp).groups.single()
        assertEquals(1L, g.photos[0].id)
    }

    @Test
    fun aPhotoAndAVideo_areNeverGrouped() {
        val p = photo(1)
        val v = photo(2, isVideo = true, durationMs = 5_000)
        val fp = FakeFingerprints(dhashes = mapOf(1L to base, 2L to base))

        assertTrue(find(listOf(p, v), fp, Strictness.LOOSE).groups.isEmpty())
    }

    @Test
    fun videosOfClearlyDifferentLength_areNotGrouped_butNearlyEqualOnesAre() {
        val a = photo(1, isVideo = true, durationMs = 60_000)
        val b = photo(2, isVideo = true, durationMs = 90_000)
        val c = photo(3, isVideo = true, durationMs = 60_500)
        val fp = FakeFingerprints(dhashes = mapOf(1L to base, 2L to base, 3L to base))

        val g = find(listOf(a, b, c), fp).groups.single()
        assertEquals(setOf(1L, 3L), g.photos.map { it.id }.toSet())
    }

    // ---------- text-heavy pictures (screenshots, chats, documents)

    @Test
    fun screenshotsWithTheSameLayoutButDifferentText_areNotGrouped() {
        val a = photo(1, source = PhotoSource.SCREENSHOT, width = 1080, height = 2400)
        val b = photo(2, source = PhotoSource.SCREENSHOT, width = 1080, height = 2400)
        val ma = mini(text = 1)
        val mb = mini(text = 2)
        assertTrue("test pictures must look text-heavy", Hashing.isTexty(ma) && Hashing.isTexty(mb))
        assertTrue(Hashing.detailDifference(ma, mb) > Strictness.LOOSE.maxTextDetail)
        val fp = FakeFingerprints(dhashes = mapOf(1L to base, 2L to base), minis = mapOf(1L to ma, 2L to mb))

        assertTrue(find(listOf(a, b), fp, Strictness.LOOSE).groups.isEmpty())
    }

    @Test
    fun theSameScreenshotTwice_isGrouped() {
        val a = photo(1, source = PhotoSource.SCREENSHOT, width = 1080, height = 2400)
        val b = photo(2, source = PhotoSource.SCREENSHOT, width = 1080, height = 2400)
        val fp = FakeFingerprints(dhashes = mapOf(1L to base, 2L to base), minis = mapOf(1L to mini(text = 1), 2L to mini(text = 1)))

        assertEquals(1, find(listOf(a, b), fp, Strictness.STRICT).groups.size)
    }

    @Test
    fun withSmartFeatures_screenshotsNeedMatchingWords() {
        val a = photo(1, source = PhotoSource.SCREENSHOT, width = 1080, height = 2400)
        val b = photo(2, source = PhotoSource.SCREENSHOT, width = 1080, height = 2400)
        val same = mini(text = 1)
        val fp = FakeFingerprints(dhashes = mapOf(1L to base, 2L to base), minis = mapOf(1L to same, 2L to same))
        val wordsA = setOf("pay", "rent", "monday", "thanks", "see", "you", "soon")
        val differentWords = setOf("meeting", "moved", "tuesday", "bring", "slides", "please", "ok")

        assertEquals(1, find(listOf(a, b), fp, readText = { wordsA }).groups.size)
        assertTrue(find(listOf(a, b), fp, readText = { if (it.id == 1L) wordsA else differentWords }).groups.isEmpty())
    }

    @Test
    fun googlePhotosPicksWithTheSameLookKey_stillNeedTheCloseCheck() {
        // Picks have no file bytes, so their "exact" key is only a look-alike key ("look:...").
        val a = photo(1, size = 0, cloudKey = "a", source = PhotoSource.SCREENSHOT, width = 1080, height = 2400)
        val b = photo(2, size = 0, cloudKey = "b", source = PhotoSource.SCREENSHOT, width = 1080, height = 2400)
        val far = 0L.inv()
        val fp = FakeFingerprints(
            shas = mapOf(1L to "look:1", 2L to "look:1"),
            dhashes = mapOf(1L to 0L, 2L to far), // too far apart to match as look-alikes
            minis = mapOf(1L to mini(text = 1), 2L to mini(text = 2)),
        )

        assertTrue(find(listOf(a, b), fp).groups.isEmpty())
    }

    // ---------- which photo is kept

    @Test
    fun bestShot_keepsTheClearlySharpestLookAlike() {
        val bigBlurry = photo(1, size = 5_000_000)
        val smallSharp = photo(2, size = 3_000_000)
        val q = mapOf(1L to Quality(120f, 20f), 2L to Quality(120f, 200f))
        val fp = FakeFingerprints(dhashes = mapOf(1L to base, 2L to flip(base, 2)), qualities = q)

        assertEquals(1L, find(listOf(bigBlurry, smallSharp), fp, bestShot = false).groups.single().photos[0].id)
        assertEquals(2L, find(listOf(bigBlurry, smallSharp), fp, bestShot = true).groups.single().photos[0].id)
    }

    @Test
    fun bestShot_doesNotChangeTheKeeperOfExactCopies() {
        val a = photo(1, size = 100, width = 4000, height = 3000)
        val b = photo(2, size = 100, width = 2000, height = 1500)
        val fp = FakeFingerprints(shas = mapOf(1L to "s", 2L to "s"), qualities = mapOf(1L to Quality(100f, 1f), 2L to Quality(100f, 900f)))

        assertEquals(1L, find(listOf(a, b), fp, bestShot = true).groups.single().photos[0].id)
    }

    @Test
    fun groups_areSortedBySpaceFreed() {
        val fp = FakeFingerprints(shas = mapOf(1L to "a", 2L to "a", 3L to "b", 4L to "b"))
        val photos = listOf(photo(1, size = 10), photo(2, size = 10), photo(3, size = 999), photo(4, size = 999))

        val groups = find(photos, fp).groups
        assertEquals(listOf(999L, 10L), groups.map { it.reclaimableBytes })
    }

    @Test
    fun randomLibrary_everyPhotoIsInAtMostOneGroup_andEachGroupKeepsItsBest() {
        val rnd = Random(42)
        val photos = (1L..300L).map {
            photo(it, size = rnd.nextLong(1, 20) * 1000, width = if (rnd.nextBoolean()) 4000 else 3000, height = 3000)
        }
        val shas = photos.associate { it.id to "sha" + rnd.nextInt(40) }
        val dhashes = photos.associate { it.id to flip(base shl rnd.nextInt(3), rnd.nextInt(12)) }
        val fp = FakeFingerprints(shas = shas, dhashes = dhashes)

        for (s in Strictness.entries) {
            val groups = find(photos, fp, s).groups
            val seen = groups.flatMap { g -> g.photos.map { it.id } }
            assertEquals("$s: a photo is in two groups", seen.size, seen.toSet().size)
            groups.forEach { g ->
                assertTrue(g.photos.size >= 2)
                assertEquals(g.photos.sortedWith(DuplicateFinder.bestFirst), g.photos)
                assertEquals(g.photos.drop(1).sumOf { it.size }, g.reclaimableBytes)
            }
        }
    }
}
