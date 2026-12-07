package com.phototidy.app.data

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import java.io.File

data class ScanProgress(
    val running: Boolean = false,
    val library: Library? = null,
    val phase: String = "",
    val done: Int = 0,
    val total: Int = 0,
)

data class LibraryResult(
    val photos: List<Photo>,
    val groups: List<DuplicateGroup>,
    val quality: Map<Long, Quality> = emptyMap(),
    /** What on-phone AI saw in each photo (empty when smart features are off). */
    val smart: Map<Long, SmartInfo> = emptyMap(),
)

/**
 * Does the actual scanning. Lives outside any screen so a scan keeps going in the background
 * (driven by [com.phototidy.app.ScanService]) and the screens just watch [progress] and [results].
 */
object ScanEngine {
    private val _progress = MutableStateFlow(ScanProgress())
    val progress: StateFlow<ScanProgress> = _progress

    private val _results = MutableStateFlow<Map<Library, LibraryResult>>(emptyMap())
    val results: StateFlow<Map<Library, LibraryResult>> = _results

    /** One-line outcome of the last run, for the "done" notification and the app. */
    @Volatile var lastSummary: String = ""
        private set

    private fun report(lib: Library, phase: String, done: Int, total: Int) =
        _progress.update { ScanProgress(true, lib, phase, done, total) }

    fun scanDevice(ctx: Context) = run(Library.DEVICE) {
        val f = FeatureStore.load(ctx)
        val resolver = ctx.contentResolver
        report(Library.DEVICE, "Reading photo list", 0, 0)
        val cache = HashCache(File(ctx.filesDir, "hashes.bin")).apply { load() }
        val photos = MediaScanner.loadPhotos(resolver) + (if (f.videos) MediaScanner.loadVideos(resolver) else emptyList())
        cache.retainOnly(photos.map { it.id }.toSet())
        val reader = if (f.smartAi) SmartAi.TextReader(ctx) else null
        val r = try {
            DuplicateFinder(DeviceFingerprints(resolver, cache), reader).find(photos, f.strictness, f.bestShot) { p, d, t ->
                report(Library.DEVICE, p, d, t)
            }
        } finally {
            reader?.close()
        }
        publish(Library.DEVICE, LibraryResult(photos, r.groups, r.quality))
        if (f.smartAi) {
            val smart = SmartAi.classify(ctx, photos, File(ctx.filesDir, "smart_device.bin")) { p, d, t -> report(Library.DEVICE, p, d, t) }
            publish(Library.DEVICE, LibraryResult(photos, r.groups, r.quality, smart))
        }
        "Checked ${photos.size} ${if (f.videos) "photos and videos" else "photos"} on this phone."
    }

    /** Google Photos picker: wait for the person to finish picking, read the picks, then find duplicates. */
    fun scanPicker(ctx: Context, token: String, sessionId: String) = run(Library.GOOGLE_PHOTOS) {
        val n = PickerImporter(ctx).waitAndImport(token, sessionId) { p, d, t -> report(Library.GOOGLE_PHOTOS, p, d, t) }
        groupCloud(ctx, FeatureStore.load(ctx))
        "Read $n new photos from Google Photos."
    }

    fun scanTakeout(ctx: Context, zips: List<Uri>, plan: TakeoutPlan) = run(Library.GOOGLE_PHOTOS) {
        val f = FeatureStore.load(ctx)
        val importer = TakeoutImporter(ctx)
        val pass = importer.import(zips, plan, f.videos) { p, d, t -> report(Library.GOOGLE_PHOTOS, p, d, t) }
        TakeoutState.saveLeft(ctx, pass.leftInFiles)
        groupCloud(ctx, f)
        "Read ${pass.readNow} new photos (${pass.readTotal} so far" +
            (if (pass.leftInFiles > 0) ", ${pass.leftInFiles} still to read in these files)." else ", all read).")
    }

    /** Re-groups what was already read (e.g. after changing strictness or on app start). */
    fun regroupTakeout(ctx: Context) = run(Library.GOOGLE_PHOTOS) {
        groupCloud(ctx, FeatureStore.load(ctx))
        ""
    }

    /** Everything read from Google Photos so far: Takeout passes and picker picks together. */
    private fun groupCloud(ctx: Context, f: Features) {
        report(Library.GOOGLE_PHOTOS, "Loading what was read", 0, 0)
        val takeout = TakeoutImporter(ctx)
        val picker = PickerImporter(ctx)
        val fromTakeout = takeout.loadSaved()
        val fromPicker = picker.loadSaved()
        val photos = (fromTakeout + fromPicker).filter { f.videos || !it.isVideo }
        val pickerIds = fromPicker.map { it.id }.toHashSet()
        val tf = takeout.fingerprints()
        val pf = picker.fingerprints()
        val fp = object : Fingerprints {
            override fun sha(p: Photo) = if (p.id in pickerIds) pf.sha(p) else tf.sha(p)
            override fun dhash(p: Photo) = if (p.id in pickerIds) pf.dhash(p) else tf.dhash(p)
            override fun quality(p: Photo) = if (p.id in pickerIds) pf.quality(p) else tf.quality(p)
            override fun mini(p: Photo) = if (p.id in pickerIds) pf.mini(p) else tf.mini(p)
        }
        val reader = if (f.smartAi) SmartAi.TextReader(ctx) else null
        val r = try {
            DuplicateFinder(fp, reader).find(photos, f.strictness, f.bestShot) { p, d, t ->
                report(Library.GOOGLE_PHOTOS, p, d, t)
            }
        } finally {
            reader?.close()
        }
        publish(Library.GOOGLE_PHOTOS, LibraryResult(photos, r.groups, r.quality))
        if (f.smartAi) {
            val smart = SmartAi.classify(ctx, photos, File(ctx.filesDir, "smart_cloud.bin")) { p, d, t -> report(Library.GOOGLE_PHOTOS, p, d, t) }
            publish(Library.GOOGLE_PHOTOS, LibraryResult(photos, r.groups, r.quality, smart))
        }
    }

    /** Other clouds: picked folders and files, plus Dropbox and OneDrive when connected (their lists are refreshed). */
    fun scanClouds(ctx: Context) = run(Library.CLOUDS) {
        val f = FeatureStore.load(ctx)
        val parts = ArrayList<Pair<List<Photo>, Fingerprints>>()
        var notes = ""
        for (c in RemoteCloud.entries.filter { it.available && CloudAuth.connected(ctx, it) }) {
            val imp = RemoteImporter(ctx, c)
            try {
                imp.sync(f.videos) { p, d, t -> report(Library.CLOUDS, p, d, t) }
            } catch (e: Exception) {
                notes += " ${c.label} couldn't be refreshed (${e.message?.take(80)}); showing what was read before."
            }
            parts += imp.loadSaved().filter { f.videos || !it.isVideo } to imp.fingerprints()
        }
        report(Library.CLOUDS, "Listing picked folders and files", 0, 0)
        val folderPhotos = FolderLibrary.load(ctx, f.videos) { n -> report(Library.CLOUDS, "Listing picked folders and files", n, 0) }
        val cache = HashCache(File(ctx.filesDir, "hashes_folders.bin")).apply { load() }
        cache.retainOnly(folderPhotos.map { it.id }.toSet())
        parts += folderPhotos to FolderFingerprints(ctx, cache)
        val (photos, fp) = combine(parts)
        findAndPublish(ctx, Library.CLOUDS, f, photos, fp, File(ctx.filesDir, "smart_clouds.bin"))
        "Checked ${photos.size} photos in other clouds.$notes"
    }

    /** Everything at once: the phone, Google Photos (what was read) and other clouds, so copies across them show up. */
    fun scanAll(ctx: Context) = run(Library.ALL) {
        val f = FeatureStore.load(ctx)
        val parts = ArrayList<Pair<List<Photo>, Fingerprints>>()
        report(Library.ALL, "Reading photo lists", 0, 0)
        val perm = if (android.os.Build.VERSION.SDK_INT >= 33) android.Manifest.permission.READ_MEDIA_IMAGES
        else android.Manifest.permission.READ_EXTERNAL_STORAGE
        if (ctx.checkSelfPermission(perm) == android.content.pm.PackageManager.PERMISSION_GRANTED ||
            (android.os.Build.VERSION.SDK_INT >= 34 &&
                ctx.checkSelfPermission(android.Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED) == android.content.pm.PackageManager.PERMISSION_GRANTED)
        ) {
            val resolver = ctx.contentResolver
            val device = MediaScanner.loadPhotos(resolver) + (if (f.videos) MediaScanner.loadVideos(resolver) else emptyList())
            val cache = HashCache(File(ctx.filesDir, "hashes.bin")).apply { load() }
            parts += device to DeviceFingerprints(resolver, cache)
        }
        val takeout = TakeoutImporter(ctx)
        val picker = PickerImporter(ctx)
        parts += takeout.loadSaved() to takeout.fingerprints()
        parts += picker.loadSaved() to picker.fingerprints()
        for (c in RemoteCloud.entries) {
            val imp = RemoteImporter(ctx, c)
            if (imp.count() > 0) parts += imp.loadSaved() to imp.fingerprints()
        }
        val folderPhotos = FolderLibrary.load(ctx, f.videos)
        val fcache = HashCache(File(ctx.filesDir, "hashes_folders.bin")).apply { load() }
        parts += folderPhotos to FolderFingerprints(ctx, fcache)
        val (photos0, fp) = combine(parts.map { (ps, fp) -> ps.filter { f.videos || !it.isVideo } to fp })
        // Reuse what on-phone AI already worked out for each library.
        val smart = _results.value.values.fold(emptyMap<Long, SmartInfo>()) { acc, r -> acc + r.smart }
        val reader = if (f.smartAi) SmartAi.TextReader(ctx) else null
        val r = try {
            DuplicateFinder(fp, reader).find(photos0, f.strictness, f.bestShot) { p, d, t -> report(Library.ALL, p, d, t) }
        } finally {
            reader?.close()
        }
        publish(Library.ALL, LibraryResult(photos0, r.groups, r.quality, smart))
        val places = r.groups.count { g -> g.photos.map { place(it) }.toSet().size > 1 }
        "Checked ${photos0.size} photos everywhere. $places sets have copies in more than one place."
    }

    /** Where a photo lives, for "copies in more than one place". */
    fun place(p: Photo): String = when {
        p.isCloud -> "Google Photos"
        p.isRemote -> p.relativePath.substringBefore('/')
        p.isDocument -> p.relativePath.substringBefore('/')
        else -> "This phone"
    }

    /** Several photo collections as one, each photo asking its own collection for fingerprints. */
    private fun combine(parts: List<Pair<List<Photo>, Fingerprints>>): Pair<List<Photo>, Fingerprints> {
        val owner = HashMap<Long, Fingerprints>()
        val photos = ArrayList<Photo>()
        for ((ps, fp) in parts) for (p in ps) if (owner.putIfAbsent(p.id, fp) == null) photos += p
        val all = parts.map { it.second }.distinct()
        return photos to object : Fingerprints {
            override fun sha(p: Photo) = owner[p.id]?.sha(p)
            override fun dhash(p: Photo) = owner[p.id]?.dhash(p)
            override fun quality(p: Photo) = owner[p.id]?.quality(p)
            override fun mini(p: Photo) = owner[p.id]?.mini(p)
            override fun done() = all.forEach { it.done() }
        }
    }

    private fun findAndPublish(ctx: Context, lib: Library, f: Features, photos: List<Photo>, fp: Fingerprints, smartFile: File) {
        val reader = if (f.smartAi) SmartAi.TextReader(ctx) else null
        val r = try {
            DuplicateFinder(fp, reader).find(photos, f.strictness, f.bestShot) { p, d, t -> report(lib, p, d, t) }
        } finally {
            reader?.close()
        }
        publish(lib, LibraryResult(photos, r.groups, r.quality))
        if (f.smartAi) {
            val smart = SmartAi.classify(ctx, photos, smartFile) { p, d, t -> report(lib, p, d, t) }
            publish(lib, LibraryResult(photos, r.groups, r.quality, smart))
        }
    }

    /** Drops deleted photos from a library's results right away, without a new scan. */
    fun forget(lib: Library, gone: Set<Long>) = _results.update { m ->
        val r = m[lib] ?: return@update m
        val groups = r.groups.map { g -> g.copy(photos = g.photos.filter { it.id !in gone }) }.filter { it.photos.size > 1 }
        m + (lib to r.copy(photos = r.photos.filter { it.id !in gone }, groups = groups))
    }

    private fun publish(lib: Library, r: LibraryResult) = _results.update { it + (lib to r) }

    private inline fun run(lib: Library, block: () -> String): Boolean {
        if (_progress.value.running) return false
        _progress.value = ScanProgress(true, lib, "Starting", 0, 0)
        try {
            val msg = block()
            val r = _results.value[lib]
            lastSummary = listOf(
                msg,
                r?.let { res ->
                    if (res.groups.isEmpty()) "No duplicates found."
                    else "${res.groups.size} sets of duplicates, about ${human(res.groups.sumOf { it.reclaimableBytes })} to free."
                } ?: "",
            ).filter { it.isNotBlank() }.joinToString(" ")
            return true
        } catch (e: Exception) {
            lastSummary = "Scan stopped: ${e.message ?: e.javaClass.simpleName}"
            return false
        } finally {
            _progress.value = ScanProgress()
        }
    }

    private fun human(b: Long): String = when {
        b >= 1L shl 30 -> "%.1f GB".format(b / (1L shl 30).toDouble())
        b >= 1L shl 20 -> "%.0f MB".format(b / (1L shl 20).toDouble())
        else -> "%.0f KB".format(b / 1024.0)
    }
}

/** Small saved settings for the Google Photos (Takeout) library. */
object TakeoutState {
    private fun prefs(ctx: Context) = ctx.getSharedPreferences("takeout", Context.MODE_PRIVATE)

    fun files(ctx: Context): List<Uri> =
        prefs(ctx).getString("files", "")!!.split('\n').filter { it.isNotBlank() }.map(Uri::parse)

    fun setFiles(ctx: Context, uris: List<Uri>) =
        prefs(ctx).edit().putString("files", uris.joinToString("\n")).apply()

    fun left(ctx: Context): Int = prefs(ctx).getInt("left", -1)
    fun saveLeft(ctx: Context, n: Int) = prefs(ctx).edit().putInt("left", n).apply()

    /** Google Photos links the person has ticked as deleted. */
    fun deleted(ctx: Context): Set<String> = prefs(ctx).getStringSet("deleted", emptySet())!!.toSet()
    fun setDeleted(ctx: Context, s: Set<String>) = prefs(ctx).edit().putStringSet("deleted", s).apply()

    fun reset(ctx: Context) {
        TakeoutImporter(ctx).reset()
        prefs(ctx).edit().remove("left").remove("deleted").apply()
    }
}
