package com.phototidy.app.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import org.apache.commons.compress.archivers.zip.ZipArchiveEntry
import org.apache.commons.compress.archivers.zip.ZipFile
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.InputStream
import java.security.MessageDigest

/** Which part of the export to read in this pass. */
sealed interface TakeoutPlan {
    /** Everything not read yet. */
    data object All : TakeoutPlan
    /** Only photos taken between these dates (milliseconds, inclusive). */
    data class Dates(val fromMs: Long, val toMs: Long) : TakeoutPlan
    /** The newest [count] photos not read yet. Running it again continues where the last pass stopped. */
    data class NextBatch(val count: Int) : TakeoutPlan
    /** Not Takeout: photos picked in the Google Photos picker (session already created). */
    data class Picker(val token: String, val sessionId: String) : TakeoutPlan
}

/**
 * Reads a Google Takeout export of Google Photos (.zip files picked with the system file picker, so they
 * can be on the phone or in Google Drive). Photos can be read in passes: every pass adds to one saved
 * index, so duplicates are found across passes, and already-read photos are skipped next time.
 * Nothing is uploaded or changed in Google Photos.
 */
class TakeoutImporter(private val context: Context) {

    data class Entry(
        val key: String, val name: String, val dir: String, val size: Long,
        val sha: String, val dhash: Long?, val width: Int, val height: Int, val thumb: String?,
        val url: String?, val taken: Long, val deviceFolder: String?,
        val quality: Quality? = null, val isVideo: Boolean = false,
    )

    /** Result of a pass. */
    data class PassResult(val readNow: Int, val readTotal: Int, val leftInFiles: Int)

    private data class Sidecar(val file: String, val title: String, val url: String?, val taken: Long, val folder: String?)
    private data class Candidate(
        val zip: ZipFile, val entry: ZipArchiveEntry, val dir: String, val name: String,
        var url: String? = null, var taken: Long = 0, var folder: String? = null,
    ) {
        /** Same key whichever export or zip the photo comes from. */
        val key get() = url ?: "$dir/$name#${entry.size}"
    }

    fun interface Progress { fun update(phase: String, done: Int, total: Int) }

    private val thumbDir = File(context.filesDir, "takeout_thumbs").apply { mkdirs() }
    private val indexFile = File(context.filesDir, "takeout_index.json")

    fun readCount(): Int = loadEntries().size

    fun reset() {
        thumbDir.deleteRecursively(); thumbDir.mkdirs()
        indexFile.delete()
    }

    fun import(zips: List<Uri>, plan: TakeoutPlan, videos: Boolean, progress: Progress): PassResult {
        val known = loadEntries().associateBy { it.key }.toMutableMap()
        val opened = ArrayList<Pair<ZipFile, AutoCloseable>>()
        try {
            // 1) List the zips and read the small .json files (photo date, link, phone folder).
            progress.update("Opening Takeout files", 0, zips.size)
            val candidates = ArrayList<Candidate>()
            val sidecars = HashMap<String, MutableList<Sidecar>>()
            zips.forEachIndexed { i, uri ->
                progress.update("Opening Takeout files", i, zips.size)
                val pfd = context.contentResolver.openFileDescriptor(uri, "r") ?: return@forEachIndexed
                val stream = FileInputStream(pfd.fileDescriptor)
                val zip = ZipFile.builder().setSeekableByteChannel(stream.channel).get()
                opened += zip to AutoCloseable { stream.close(); pfd.close() }
                for (e in zip.entries) {
                    if (e.isDirectory) continue
                    val path = e.name.replace('\\', '/')
                    val dir = path.substringBeforeLast('/', "")
                    val name = path.substringAfterLast('/')
                    val ext = name.substringAfterLast('.', "").lowercase()
                    if (ext == "json") {
                        zip.getInputStream(e).use { readSidecar(it, name) }?.let { sidecars.getOrPut(dir) { mutableListOf() }.add(it) }
                    } else if (ext in IMAGE_EXT || (videos && ext in VIDEO_EXT)) {
                        candidates += Candidate(zip, e, dir, name)
                    }
                }
            }
            for (c in candidates) matchSidecar(c, sidecars[c.dir].orEmpty())?.let { s ->
                c.url = s.url; c.taken = s.taken; c.folder = s.folder
            }

            // 2) One per Google Photos item (Takeout repeats photos once per album), skip ones already read.
            val seen = HashSet<String>()
            val unread = candidates.filter { seen.add(it.key) && it.key !in known }

            // 3) Pick this pass.
            val chosen = when (plan) {
                TakeoutPlan.All -> unread
                is TakeoutPlan.Dates -> unread.filter { it.taken * 1000 in plan.fromMs..plan.toMs }
                is TakeoutPlan.NextBatch -> unread.sortedByDescending { it.taken }.take(plan.count)
                is TakeoutPlan.Picker -> emptyList()
            }

            // 4) Fingerprint + preview for each chosen photo.
            chosen.forEachIndexed { i, c ->
                if (i % 5 == 0) progress.update("Reading photos", i, chosen.size)
                val isVideo = c.name.substringAfterLast('.', "").lowercase() in VIDEO_EXT
                c.zip.getInputStream(c.entry).use { inp -> if (isVideo) readVideo(inp, c) else readImage(inp, c) }
                    ?.let { known[it.key] = it }
                if (i % 500 == 499) save(known.values)
            }
            save(known.values)
            return PassResult(chosen.size, known.size, unread.size - chosen.size)
        } finally {
            opened.forEach { (z, c) -> runCatching { z.close() }; runCatching { c.close() } }
        }
    }

    /** Everything read so far, as photos. */
    fun loadSaved(): List<Photo> = loadEntries().map(::toPhoto)

    /** Fingerprints were worked out while reading; hand them to the duplicate finder. */
    fun fingerprints(): Fingerprints {
        val byId = loadEntries().associateBy { idOf(it.key) }
        return object : Fingerprints {
            override fun sha(p: Photo) = byId[p.id]?.sha
            override fun dhash(p: Photo) = byId[p.id]?.dhash
            override fun quality(p: Photo) = byId[p.id]?.quality
            override fun mini(p: Photo) = Hashing.miniFromFile(byId[p.id]?.thumb)
        }
    }

    private fun loadEntries(): List<Entry> = try {
        val arr = JSONArray(indexFile.readText())
        (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            Entry(
                o.getString("k"), o.getString("n"), o.getString("d"), o.getLong("s"), o.getString("h"),
                if (o.has("p")) o.getLong("p") else null, o.getInt("w"), o.getInt("ht"),
                o.optString("t").ifEmpty { null }, o.optString("u").ifEmpty { null }, o.optLong("ts"),
                o.optString("f").ifEmpty { null },
                if (o.has("qb")) Quality(o.getDouble("qb").toFloat(), o.getDouble("qs").toFloat()) else null,
                o.optBoolean("v"),
            )
        }
    } catch (e: Exception) {
        emptyList()
    }

    private fun save(list: Collection<Entry>) {
        val arr = JSONArray()
        list.forEach { e ->
            arr.put(JSONObject().apply {
                put("k", e.key); put("n", e.name); put("d", e.dir); put("s", e.size); put("h", e.sha)
                e.dhash?.let { put("p", it) }; put("w", e.width); put("ht", e.height); put("t", e.thumb ?: "")
                put("u", e.url ?: ""); put("ts", e.taken); put("f", e.deviceFolder ?: "")
                e.quality?.let { put("qb", it.brightness.toDouble()); put("qs", it.sharpness.toDouble()) }
                if (e.isVideo) put("v", true)
            })
        }
        val tmp = File(indexFile.path + ".tmp")
        tmp.writeText(arr.toString())
        tmp.renameTo(indexFile)
    }

    private fun toPhoto(e: Entry): Photo {
        val folder = e.deviceFolder ?: e.dir.substringAfterLast('/')
        return Photo(
            id = idOf(e.key),
            uri = e.thumb?.let { Uri.fromFile(File(it)) } ?: Uri.EMPTY,
            name = e.name,
            relativePath = "$folder/",
            size = e.size,
            width = e.width,
            height = e.height,
            dateTaken = e.taken * 1000,
            dateModified = e.taken,
            mimeType = "",
            ownerPackage = null,
            source = SourceDetector.detect(e.deviceFolder?.let { "$it/" } ?: "", e.name, null),
            webUrl = e.url,
            isVideo = e.isVideo,
        )
    }

    private fun readSidecar(z: InputStream, file: String): Sidecar? = try {
        val bytes = readAll(z, 2 shl 20)
        val o = if (bytes == null) null else JSONObject(String(bytes))
        if (o == null || !o.has("title")) null else Sidecar(
            file = file,
            title = o.getString("title"),
            url = o.optString("url").ifEmpty { null },
            taken = (o.optJSONObject("photoTakenTime") ?: o.optJSONObject("creationTime"))
                ?.optString("timestamp")?.toLongOrNull() ?: 0,
            folder = o.optJSONObject("googlePhotosOrigin")?.optJSONObject("mobileUpload")
                ?.optJSONObject("deviceFolder")?.optString("localFolderName")?.ifEmpty { null },
        )
    } catch (e: Exception) {
        null
    }

    private fun readImage(z: InputStream, c: Candidate): Entry? {
        val bytes = readAll(z, MAX_IMAGE_BYTES) ?: return null
        val sha = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
        var w = 0
        var h = 0
        var dhash: Long? = null
        var thumbPath: String? = null
        var quality: Quality? = null
        try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            val rotation = try {
                when (ExifInterface(ByteArrayInputStream(bytes)).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1)) {
                    ExifInterface.ORIENTATION_ROTATE_90, ExifInterface.ORIENTATION_TRANSPOSE -> 90
                    ExifInterface.ORIENTATION_ROTATE_180 -> 180
                    ExifInterface.ORIENTATION_ROTATE_270, ExifInterface.ORIENTATION_TRANSVERSE -> 270
                    else -> 0
                }
            } catch (e: Exception) { 0 }
            w = if (rotation % 180 == 0) bounds.outWidth else bounds.outHeight
            h = if (rotation % 180 == 0) bounds.outHeight else bounds.outWidth
            var sample = 1
            while (bounds.outWidth / (sample * 2) >= THUMB && bounds.outHeight / (sample * 2) >= THUMB) sample *= 2
            var bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
            if (bmp != null) {
                if (rotation != 0) {
                    val r = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, Matrix().apply { postRotate(rotation.toFloat()) }, true)
                    if (r !== bmp) bmp.recycle()
                    bmp = r
                }
                val scale = THUMB.toFloat() / maxOf(bmp.width, bmp.height)
                val thumb = if (scale < 1f) Bitmap.createScaledBitmap(
                    bmp, (bmp.width * scale).toInt().coerceAtLeast(1), (bmp.height * scale).toInt().coerceAtLeast(1), true,
                ) else bmp
                val out = File(thumbDir, md5(c.key) + ".webp")
                out.outputStream().use { thumb.compress(Bitmap.CompressFormat.WEBP_LOSSY, 75, it) }
                thumbPath = out.path
                dhash = dHash(thumb)
                quality = Quality.of(thumb)
                if (thumb !== bmp) thumb.recycle()
                bmp.recycle()
            }
        } catch (e: Throwable) {
            // Unreadable image: still compared as an exact copy.
        }
        return Entry(c.key, c.name, c.dir, bytes.size.toLong(), sha, dhash, w, h, thumbPath, c.url, c.taken, c.folder, quality)
    }

    /** Videos: exact copies only (fingerprint of the whole file, read in pieces). */
    private fun readVideo(z: InputStream, c: Candidate): Entry {
        val md = MessageDigest.getInstance("SHA-256")
        val buf = ByteArray(256 * 1024)
        var size = 0L
        while (true) {
            val n = z.read(buf)
            if (n < 0) break
            md.update(buf, 0, n); size += n
        }
        val sha = md.digest().joinToString("") { "%02x".format(it) }
        return Entry(c.key, c.name, c.dir, size, sha, null, 0, 0, null, c.url, c.taken, c.folder, null, isVideo = true)
    }

    private fun dHash(b: Bitmap): Long {
        val s = Bitmap.createScaledBitmap(b, 9, 8, true)
        var v = 0L
        var bit = 0
        for (y in 0 until 8) for (x in 0 until 8) {
            if (luma(s.getPixel(x, y)) > luma(s.getPixel(x + 1, y))) v = v or (1L shl bit)
            bit++
        }
        if (s !== b) s.recycle()
        return v
    }

    private fun luma(c: Int) = (Color.red(c) * 299 + Color.green(c) * 587 + Color.blue(c) * 114) / 1000

    private fun matchSidecar(c: Candidate, list: List<Sidecar>): Sidecar? {
        if (list.isEmpty()) return null
        var stem = c.name.substringBeforeLast('.', c.name)
        var ext = if ('.' in c.name) "." + c.name.substringAfterLast('.') else ""
        var n: String? = null
        DUP_N.matchEntire(c.name)?.let { m ->
            stem = m.groupValues[1]; n = m.groupValues[2]; ext = m.groupValues[3]
        }
        EDITED.firstOrNull { stem.lowercase().endsWith(it) }?.let { stem = stem.dropLast(it.length) }
        val title = (stem + ext).lowercase()
        var tagged = list.filter { it.title.lowercase() == title }
        if (tagged.isEmpty()) tagged = list.filter { it.file.lowercase().startsWith(title.take(40)) }
        if (tagged.isEmpty()) return null
        n?.let { num -> tagged.firstOrNull { "($num)" in it.file }?.let { return it } }
        return tagged.firstOrNull { !NUMBERED.containsMatchIn(it.file) } ?: tagged.first()
    }

    companion object {
        private val IMAGE_EXT = setOf("jpg", "jpeg", "png", "heic", "heif", "webp", "gif", "bmp")
        private val VIDEO_EXT = setOf("mp4", "mov", "3gp", "mkv", "m4v", "webm", "avi")
        private val DUP_N = Regex("^(.*)\\((\\d+)\\)(\\.[^.]*)?$")
        private val NUMBERED = Regex("\\(\\d+\\)")
        private val EDITED = listOf("-edited", "-bearbeitet", "-modifié", "-editado", "-modificato", "-bewerkt")
        private const val THUMB = 384
        private const val MAX_IMAGE_BYTES = 80 shl 20

        fun idOf(key: String): Long {
            val d = MessageDigest.getInstance("MD5").digest(key.toByteArray())
            var v = 0L
            for (i in 0 until 8) v = (v shl 8) or (d[i].toLong() and 0xff)
            return v
        }

        private fun md5(s: String) = MessageDigest.getInstance("MD5").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }

        private fun readAll(z: InputStream, limit: Int): ByteArray? {
            val out = ByteArrayOutputStream()
            val buf = ByteArray(64 * 1024)
            while (true) {
                val n = z.read(buf)
                if (n < 0) break
                if (out.size() + n > limit) return null
                out.write(buf, 0, n)
            }
            return out.toByteArray()
        }
    }
}
