package com.phototidy.app.data

import android.content.ContentResolver
import kotlin.math.abs

/** How alike two photos must look to count as "similar". Lower = stricter. */
enum class Strictness(val label: String, val maxDistance: Int) {
    STRICT("Strict", 3), NORMAL("Normal", 6), LOOSE("Loose", 10)
}

/** Where fingerprints come from: computed from phone files, or already worked out during a Takeout import. */
interface Fingerprints {
    fun sha(p: Photo): String?
    fun dhash(p: Photo): Long?
    fun done() {}
}

/** Phone photos: computed on demand and remembered in [cache]. */
class DeviceFingerprints(private val resolver: ContentResolver, private val cache: HashCache) : Fingerprints {
    override fun sha(p: Photo): String? {
        val e = cache.get(p)
        return e.sha ?: Hashing.contentHash(resolver, p)?.also { e.sha = it }
    }
    override fun dhash(p: Photo): Long? {
        val e = cache.get(p)
        return e.dHash ?: Hashing.perceptualHash(resolver, p)?.also { e.dHash = it }
    }
    override fun done() = cache.save()
}

class DuplicateFinder(private val fp: Fingerprints) {
    fun interface Progress { fun update(phase: String, done: Int, total: Int) }

    fun find(all: List<Photo>, strictness: Strictness, progress: Progress): List<DuplicateGroup> {
        // Photos already parked in "To delete" are not compared again.
        val photos = all.filter { it.source != PhotoSource.TO_DELETE }

        // 1) Exact copies: only files that share a byte size can be identical, so hash just those.
        val sameSize = photos.groupBy { it.size }.values.filter { it.size > 1 && it[0].size > 0 }.flatten()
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
        fp.done()

        // 3) Join matches into groups (union-find).
        val index = photos.withIndex().associate { it.value.id to it.index }
        val parent = IntArray(photos.size) { it }
        fun root(x: Int): Int { var r = x; while (parent[r] != r) { parent[r] = parent[parent[r]]; r = parent[r] }; return r }
        fun join(a: Int, b: Int) { val ra = root(a); val rb = root(b); if (ra != rb) parent[rb] = ra }

        sha.entries.groupBy({ it.value }, { it.key }).values.filter { it.size > 1 }.forEach { ids ->
            val first = index.getValue(ids[0]); ids.drop(1).forEach { join(first, index.getValue(it)) }
        }

        val hashed = photos.filter { dhash.containsKey(it.id) }
        val hv = LongArray(hashed.size) { dhash.getValue(hashed[it].id) }
        val hi = IntArray(hashed.size) { index.getValue(hashed[it].id) }
        progress.update("Grouping look-alikes", 0, hashed.size)
        for (a in hashed.indices) {
            if (a % 200 == 0) progress.update("Grouping look-alikes", a, hashed.size)
            for (b in a + 1 until hashed.size) {
                if (Hashing.distance(hv[a], hv[b]) <= strictness.maxDistance &&
                    similarShape(hashed[a], hashed[b])
                ) join(hi[a], hi[b])
            }
        }

        // 4) Build groups, best photo first.
        return photos.indices.groupBy { root(it) }.values
            .filter { it.size > 1 }
            .map { members ->
                val ps = members.map { photos[it] }.sortedWith(bestFirst)
                val allSame = ps.all { sha[it.id] != null && sha[it.id] == sha[ps[0].id] }
                DuplicateGroup(ps[0].id, if (allSame) DuplicateKind.EXACT else DuplicateKind.SIMILAR, ps)
            }
            .sortedByDescending { it.reclaimableBytes }
    }

    /** Same orientation and roughly the same width/height ratio (avoids matching a crop with the original). */
    private fun similarShape(a: Photo, b: Photo): Boolean {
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
    }
}
