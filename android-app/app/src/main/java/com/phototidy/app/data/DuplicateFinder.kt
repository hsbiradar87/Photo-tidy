package com.phototidy.app.data

import android.content.ContentResolver
import kotlin.math.abs

/**
 * How alike two photos must look to count as "similar". Lower = stricter.
 * [maxTextDetail] is the closer check for text-heavy pictures (screenshots, chats, documents),
 * where the overall layout is the same but the words differ.
 */
enum class Strictness(val label: String, val maxDistance: Int, val maxTextDetail: Float, val minTextOverlap: Float) {
    STRICT("Strict", 3, 0.8f, 0.9f), NORMAL("Normal", 6, 1.2f, 0.8f), LOOSE("Loose", 10, 1.6f, 0.7f)
}

/** Where fingerprints come from: computed from phone files, or already worked out during a Takeout import. */
interface Fingerprints {
    fun sha(p: Photo): String?
    fun dhash(p: Photo): Long?
    fun quality(p: Photo): Quality? = null
    /** 64x64 grey copy for the closer check ([Hashing.mini]); null skips that check. */
    fun mini(p: Photo): ByteArray? = null
    fun done() {}
}

data class FindResult(val groups: List<DuplicateGroup>, val quality: Map<Long, Quality>)

/** Phone photos: computed on demand and remembered in [cache]. */
class DeviceFingerprints(private val resolver: ContentResolver, private val cache: HashCache) : Fingerprints {
    override fun sha(p: Photo): String? {
        val e = cache.get(p)
        return e.sha ?: Hashing.contentHash(resolver, p)?.also { e.sha = it }
    }
    override fun dhash(p: Photo): Long? {
        val e = cache.get(p)
        if (e.dHash == null || e.quality == null) Hashing.analyze(resolver, p)?.let { e.dHash = it.dHash; e.quality = it.quality }
        return e.dHash
    }
    override fun quality(p: Photo): Quality? = cache.get(p).quality
    override fun mini(p: Photo): ByteArray? {
        var thumb: android.graphics.Bitmap? = null
        return try {
            thumb = resolver.loadThumbnail(p.uri, android.util.Size(Quality.SIZE, Quality.SIZE), null)
            Hashing.mini(thumb)
        } catch (e: Exception) {
            null
        } finally {
            thumb?.recycle()
        }
    }
    override fun done() = cache.save()
}

/**
 * [readText], when given (smart features on), reads the words in text-heavy pictures so that two
 * screenshots or documents only count as copies when their words match too.
 */
class DuplicateFinder(private val fp: Fingerprints, private val readText: ((Photo) -> Set<String>?)? = null) {
    fun interface Progress { fun update(phase: String, done: Int, total: Int) }

    fun find(all: List<Photo>, strictness: Strictness, bestShot: Boolean, progress: Progress): FindResult {
        // Photos already parked in "To delete" are not compared again.
        val photos = all.filter { it.source != PhotoSource.TO_DELETE }

        // 1) Exact copies: only files that share a byte size can be identical, so hash just those.
        val sameSize = photos.groupBy { it.size }.values.filter { it.size > 1 && it[0].size > 0 }.flatten() +
            photos.filter { it.size == 0L && it.isCloud } // Google Photos picks: size unknown, fingerprint is cheap
        val sha = HashMap<Long, String>()
        sameSize.forEachIndexed { i, p ->
            if (i % 20 == 0) progress.update("Checking exact copies", i, sameSize.size)
            val h = fp.sha(p)
            if (h != null) sha[p.id] = h
        }

        // 2) Look-alike fingerprints for every photo.
        val dhash = HashMap<Long, Long>()
        photos.forEachIndexed { i, p ->
            if (i % 20 == 0) progress.update("Comparing how photos look", i, photos.size)
            val h = fp.dhash(p)
            if (h != null) dhash[p.id] = h
        }
        val quality = HashMap<Long, Quality>()
        photos.forEach { p -> fp.quality(p)?.let { quality[p.id] = it } }
        fp.done()

        // 3) Join matches into groups (union-find).
        val index = photos.withIndex().associate { it.value.id to it.index }
        val parent = IntArray(photos.size) { it }
        fun root(x: Int): Int { var r = x; while (parent[r] != r) { parent[r] = parent[parent[r]]; r = parent[r] }; return r }
        fun join(a: Int, b: Int) { val ra = root(a); val rb = root(b); if (ra != rb) parent[rb] = ra }

        // Closer check, done only for pairs that already look alike. Grey copies are worked out once.
        val minis = HashMap<Long, ByteArray?>()
        fun mini(p: Photo) = minis.getOrPut(p.id) { fp.mini(p) }
        fun closeEnough(a: Photo, b: Photo, s: Strictness): Boolean {
            val ma = mini(a) ?: return true
            val mb = mini(b) ?: return true
            val texty = a.source == PhotoSource.SCREENSHOT || b.source == PhotoSource.SCREENSHOT ||
                Hashing.isTexty(ma) || Hashing.isTexty(mb)
            if (!texty) return true
            // Text-heavy pictures: the fine detail must match too, not just the layout and colours...
            if (Hashing.detailDifference(ma, mb) > s.maxTextDetail) return false
            // ...and, with smart features on, the words themselves.
            val r = readText ?: return true
            val wa = r(a) ?: return true
            val wb = r(b) ?: return true
            if (wa.size < 5 && wb.size < 5) return true
            return SmartAi.overlap(wa, wb) >= s.minTextOverlap
        }
        val byId = photos.associateBy { it.id }

        sha.entries.groupBy({ it.value }, { it.key }).values.filter { it.size > 1 }.forEach { ids ->
            val first = index.getValue(ids[0])
            // Google Photos picks have no file bytes; their "exact" key is only a look-alike key, so check closely.
            val lookKey = sha.getValue(ids[0]).startsWith("look:")
            ids.drop(1).forEach {
                if (!lookKey || closeEnough(byId.getValue(ids[0]), byId.getValue(it), Strictness.STRICT)) {
                    join(first, index.getValue(it))
                }
            }
        }

        val hashed = photos.filter { dhash.containsKey(it.id) }
        val hv = LongArray(hashed.size) { dhash.getValue(hashed[it].id) }
        val hi = IntArray(hashed.size) { index.getValue(hashed[it].id) }
        progress.update("Grouping look-alikes", 0, hashed.size)
        for (a in hashed.indices) {
            if (a % 200 == 0) progress.update("Grouping look-alikes", a, hashed.size)
            for (b in a + 1 until hashed.size) {
                if (Hashing.distance(hv[a], hv[b]) <= strictness.maxDistance &&
                    similarShape(hashed[a], hashed[b]) &&
                    root(hi[a]) != root(hi[b]) &&
                    closeEnough(hashed[a], hashed[b], strictness)
                ) join(hi[a], hi[b])
            }
        }

        // 4) Build groups, best photo first.
        val groups = photos.indices.groupBy { root(it) }.values
            .filter { it.size > 1 }
            .map { members ->
                val raw = members.map { photos[it] }
                val allSame = raw.all { sha[it.id] != null && sha[it.id] == sha[raw[0].id] }
                // Burst / look-alike shots: optionally keep the sharpest one rather than the biggest.
                val order = if (!allSame && bestShot) sharpestFirst(quality) else bestFirst
                val ps = raw.sortedWith(order)
                DuplicateGroup(ps[0].id, if (allSame) DuplicateKind.EXACT else DuplicateKind.SIMILAR, ps)
            }
            .sortedByDescending { it.reclaimableBytes }
        return FindResult(groups, quality)
    }

    /** Same orientation and roughly the same width/height ratio (avoids matching a crop with the original). */
    private fun similarShape(a: Photo, b: Photo): Boolean {
        if (a.isVideo != b.isVideo) return false
        if (a.isVideo) {
            val da = a.durationMs
            val db = b.durationMs
            if (da > 0 && db > 0 && abs(da - db) > maxOf(1000L, maxOf(da, db) / 50)) return false
        }
        if (a.width <= 0 || a.height <= 0 || b.width <= 0 || b.height <= 0) return true
        val ra = a.width.toDouble() / a.height
        val rb = b.width.toDouble() / b.height
        return abs(ra - rb) / maxOf(ra, rb) < 0.08
    }

    companion object {
        /** Keep suggestion: highest resolution, then biggest file, then camera original, then oldest. */
        val bestFirst = compareByDescending<Photo> { it.pixels }
            .thenByDescending { it.size }
            .thenBy { if (it.source == PhotoSource.CAMERA) 0 else 1 }
            .thenBy { it.dateTaken }

        /** Sharpest first (clearly sharper wins), then the usual order. */
        fun sharpestFirst(q: Map<Long, Quality>): Comparator<Photo> =
            compareByDescending<Photo> { ((q[it.id]?.sharpness ?: 0f) / 10f).toInt() }.then(bestFirst)
    }
}
