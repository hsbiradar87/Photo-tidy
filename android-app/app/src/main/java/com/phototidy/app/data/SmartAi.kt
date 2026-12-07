package com.phototidy.app.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Size
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.genai.common.DownloadCallback
import com.google.mlkit.genai.common.FeatureStatus
import com.google.mlkit.genai.common.GenAiException
import com.google.mlkit.genai.imagedescription.ImageDescriber
import com.google.mlkit.genai.imagedescription.ImageDescriberOptions
import com.google.mlkit.genai.imagedescription.ImageDescription
import com.google.mlkit.genai.imagedescription.ImageDescriptionRequest
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.label.ImageLabeling
import com.google.mlkit.vision.label.defaults.ImageLabelerOptions
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File

/**
 * Smart albums made from what is in the photo, worked out on the phone by Google ML Kit.
 * [labels] are ML Kit's own image labels (English names from its built-in list).
 */
enum class SmartAlbum(val label: String, val folderName: String, val labels: Set<String>) {
    PEOPLE("People & selfies", "People", setOf("Selfie", "Smile", "Crowd", "Baby", "Bride", "Child", "Team", "Dance", "Party")),
    PETS("Pets & animals", "Pets", setOf("Dog", "Cat", "Pet", "Bird", "Horse", "Cattle", "Fish", "Butterfly", "Insect", "Bear", "Duck")),
    FOOD("Food & drinks", "Food", setOf("Food", "Cake", "Fast food", "Cuisine", "Dessert", "Pizza", "Bread", "Cookie", "Juice", "Coffee", "Vegetable", "Fruit", "Sushi", "Bento", "Pho", "Barbecue", "Cutlery", "Tableware")),
    NATURE("Nature & travel", "Nature", setOf("Sky", "Flower", "Plant", "Mountain", "Beach", "Sunset", "Lake", "River", "Waterfall", "Garden", "Forest", "Desert", "Snow", "Cloud", "Rainbow", "Lighthouse", "Monument", "Temple", "Skyscraper", "Bridge")),
    DOCUMENTS("Documents & text", "Documents", emptySet());

    val relativePath: String get() = "Pictures/Albums/$folderName/"
}

/**
 * What ML Kit saw in one photo: its top labels, how many words of text it could read, and the start of
 * that text (for search). Everything stays on the phone.
 */
data class SmartInfo(val labels: List<String>, val words: Int, val text: String = "") {
    /** True when [query] matches a label or the photo's text, e.g. "dog", "receipt", "passport". */
    fun matches(query: String): Boolean =
        labels.any { it.contains(query, ignoreCase = true) } || text.contains(query, ignoreCase = true)

    val album: SmartAlbum?
        get() {
            if (words >= DOC_WORDS) return SmartAlbum.DOCUMENTS
            for (l in labels) SmartAlbum.entries.firstOrNull { l in it.labels }?.let { return it }
            return null
        }

    companion object { const val DOC_WORDS = 25; const val MAX_TEXT = 400 }
}

object SmartAi {
    private const val SIZE = 512

    /** A reasonably sharp copy of the photo for ML Kit: phone thumbnail, or the saved Google Photos thumbnail. */
    fun load(ctx: Context, p: Photo, size: Int = SIZE): Bitmap? = try {
        if (p.uri.scheme == "file") BitmapFactory.decodeFile(p.uri.path)
        else ctx.contentResolver.loadThumbnail(p.uri, Size(size, size), null)
    } catch (e: Exception) {
        null
    }

    /**
     * Labels every photo (cached between scans in [cacheFile]). Text is read only when the labels don't
     * already say it is a person, pet, food or nature shot, to keep scans quick.
     */
    fun classify(ctx: Context, photos: List<Photo>, cacheFile: File, progress: DuplicateFinder.Progress): Map<Long, SmartInfo> {
        val cache = SmartCache(cacheFile).apply { load() }
        val labeler = ImageLabeling.getClient(ImageLabelerOptions.Builder().setConfidenceThreshold(0.6f).build())
        val reader = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        val out = HashMap<Long, SmartInfo>()
        val todo = photos.filter { !it.isVideo && it.source != PhotoSource.TO_DELETE }
        try {
            todo.forEachIndexed { i, p ->
                if (i % 10 == 0) progress.update("Sorting photos by what's in them", i, todo.size)
                cache.get(p)?.let { out[p.id] = it; return@forEachIndexed }
                val bmp = load(ctx, p) ?: return@forEachIndexed
                try {
                    val img = InputImage.fromBitmap(bmp, 0)
                    val labels = runCatching { Tasks.await(labeler.process(img)) }.getOrNull().orEmpty()
                        .sortedByDescending { it.confidence }.take(5).map { it.text }
                    val photoLike = labels.any { l -> SmartAlbum.entries.any { l in it.labels } }
                    val text = if (photoLike) "" else runCatching { Tasks.await(reader.process(img)).text }.getOrDefault("")
                    SmartInfo(labels, countWords(text), text.replace(Regex("\\s+"), " ").trim().take(SmartInfo.MAX_TEXT)).also { out[p.id] = it; cache.put(p, it) }
                } finally {
                    bmp.recycle()
                }
            }
        } finally {
            labeler.close()
            reader.close()
            cache.retainOnly(photos.map { it.id }.toSet())
            cache.save()
        }
        return out
    }

    /**
     * Reads the words in text-heavy photos, for the duplicate check: two screenshots or documents only
     * count as copies when their words match. Results are remembered for the rest of the scan.
     */
    class TextReader(private val ctx: Context) : (Photo) -> Set<String>?, AutoCloseable {
        private val reader = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        private val memo = HashMap<Long, Set<String>?>()

        override fun invoke(p: Photo): Set<String>? = memo.getOrPut(p.id) {
            val bmp = load(ctx, p, 1024) ?: return@getOrPut null
            try {
                runCatching { words(Tasks.await(reader.process(InputImage.fromBitmap(bmp, 0))).text) }.getOrNull()
            } finally {
                bmp.recycle()
            }
        }

        override fun close() = reader.close()
    }

    private val wordRegex = Regex("[\\p{L}\\p{N}]{2,}")
    fun words(text: String): Set<String> = wordRegex.findAll(text.lowercase()).map { it.value }.toHashSet()
    private fun countWords(text: String): Int = wordRegex.findAll(text).count()

    /** Share of words the two have in common (0..1). */
    fun overlap(a: Set<String>, b: Set<String>): Float {
        if (a.isEmpty() && b.isEmpty()) return 1f
        val common = a.count { it in b }
        return common.toFloat() / (a.size + b.size - common)
    }
}

/**
 * Gemini Nano on the phone (through Android's AICore), for describing a photo in words.
 * Only some newer phones have it; everything else in the app works without it.
 */
object Nano {
    enum class Status(val text: String) {
        CHECKING("Checking…"),
        READY("Ready on this phone"),
        DOWNLOADABLE("Supported, needs a one-time download"),
        DOWNLOADING("Downloading…"),
        UNAVAILABLE("Not supported on this phone"),
    }

    private var client: ImageDescriber? = null

    @Synchronized
    private fun client(ctx: Context): ImageDescriber =
        client ?: ImageDescription.getClient(ImageDescriberOptions.builder(ctx.applicationContext).build()).also { client = it }

    /** Blocking: call off the main thread. */
    fun status(ctx: Context): Status = try {
        when (client(ctx).checkFeatureStatus().get()) {
            FeatureStatus.AVAILABLE -> Status.READY
            FeatureStatus.DOWNLOADABLE -> Status.DOWNLOADABLE
            FeatureStatus.DOWNLOADING -> Status.DOWNLOADING
            else -> Status.UNAVAILABLE
        }
    } catch (e: Throwable) {
        Status.UNAVAILABLE
    }

    fun download(ctx: Context, done: (Boolean) -> Unit) {
        try {
            client(ctx).downloadFeature(object : DownloadCallback {
                override fun onDownloadStarted(bytesToDownload: Long) {}
                override fun onDownloadProgress(totalBytesDownloaded: Long) {}
                override fun onDownloadCompleted() = done(true)
                override fun onDownloadFailed(e: GenAiException) = done(false)
            })
        } catch (e: Throwable) {
            done(false)
        }
    }

    /** Blocking: call off the main thread. Works only while the app is open. */
    fun describe(ctx: Context, p: Photo): String? {
        val bmp = SmartAi.load(ctx, p, 1024) ?: return null
        return try {
            client(ctx).runInference(ImageDescriptionRequest.builder(bmp).build()).get().description
        } finally {
            bmp.recycle()
        }
    }
}

/** Remembers [SmartInfo] between scans; an entry is reused while the photo's size and date are unchanged. */
class SmartCache(private val file: File) {
    private data class Entry(val size: Long, val modified: Long, val info: SmartInfo)

    private val map = HashMap<Long, Entry>()

    fun load() {
        map.clear()
        if (!file.exists()) return
        try {
            DataInputStream(file.inputStream().buffered()).use { inp ->
                if (inp.readInt() != VERSION) return
                repeat(inp.readInt()) {
                    val id = inp.readLong()
                    val size = inp.readLong()
                    val mod = inp.readLong()
                    val labels = List(inp.readInt()) { inp.readUTF() }
                    val words = inp.readInt()
                    map[id] = Entry(size, mod, SmartInfo(labels, words, inp.readUTF()))
                }
            }
        } catch (e: Exception) {
            map.clear()
        }
    }

    fun save() {
        val tmp = File(file.path + ".tmp")
        DataOutputStream(tmp.outputStream().buffered()).use { out ->
            out.writeInt(VERSION)
            out.writeInt(map.size)
            for ((id, e) in map) {
                out.writeLong(id); out.writeLong(e.size); out.writeLong(e.modified)
                out.writeInt(e.info.labels.size); e.info.labels.forEach { out.writeUTF(it) }
                out.writeInt(e.info.words)
                out.writeUTF(e.info.text)
            }
        }
        tmp.renameTo(file)
    }

    fun get(p: Photo): SmartInfo? = map[p.id]?.takeIf { it.size == p.size && it.modified == p.dateModified }?.info
    fun put(p: Photo, info: SmartInfo) { map[p.id] = Entry(p.size, p.dateModified, info) }
    fun retainOnly(ids: Set<Long>) { map.keys.retainAll(ids) }

    private companion object { const val VERSION = 2 }
}
