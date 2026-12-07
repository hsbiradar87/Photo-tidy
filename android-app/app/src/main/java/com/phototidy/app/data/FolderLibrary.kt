package com.phototidy.app.data

import android.content.ContentResolver
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import android.util.Size

/**
 * Folders and files picked through Android's own file picker: Google Drive, OneDrive, Dropbox, SD cards,
 * USB drives, Nextcloud… Whatever app provides them. Access is kept with a persistable permission.
 */
object FolderLibrary {
    data class Entry(val uri: Uri, val isFolder: Boolean, val label: String)

    private fun prefs(ctx: Context) = ctx.getSharedPreferences("folders", Context.MODE_PRIVATE)

    fun entries(ctx: Context): List<Entry> = prefs(ctx).getStringSet("entries", emptySet()).orEmpty().mapNotNull { s ->
        val folder = s.startsWith("tree|")
        val uri = Uri.parse(s.substringAfter('|'))
        Entry(uri, folder, label(ctx, uri, folder))
    }.sortedBy { it.label }

    fun add(ctx: Context, uris: List<Uri>, folder: Boolean) {
        val set = prefs(ctx).getStringSet("entries", emptySet()).orEmpty().toMutableSet()
        uris.forEach { set += (if (folder) "tree|" else "doc|") + it }
        prefs(ctx).edit().putStringSet("entries", set).apply()
    }

    fun remove(ctx: Context, e: Entry) {
        val set = prefs(ctx).getStringSet("entries", emptySet()).orEmpty().toMutableSet()
        set -= (if (e.isFolder) "tree|" else "doc|") + e.uri
        prefs(ctx).edit().putStringSet("entries", set).apply()
        runCatching {
            ctx.contentResolver.releasePersistableUriPermission(
                e.uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
            )
        }
    }

    /** "Google Drive", "OneDrive", "SD card"… from the app that provides the file. */
    fun providerLabel(ctx: Context, uri: Uri): String {
        val auth = uri.authority ?: return "Files"
        return when {
            "externalstorage" in auth -> "Phone storage"
            "google.android.apps.docs" in auth -> "Google Drive"
            "skydrive" in auth || "onedrive" in auth -> "OneDrive"
            "dropbox" in auth -> "Dropbox"
            else -> runCatching {
                ctx.packageManager.resolveContentProvider(auth, 0)?.loadLabel(ctx.packageManager)?.toString()
            }.getOrNull() ?: auth
        }
    }

    private fun label(ctx: Context, uri: Uri, folder: Boolean): String {
        val name = runCatching {
            val doc = if (folder) DocumentsContract.buildDocumentUriUsingTree(uri, DocumentsContract.getTreeDocumentId(uri)) else uri
            ctx.contentResolver.query(doc, arrayOf(Document.COLUMN_DISPLAY_NAME), null, null, null)?.use {
                if (it.moveToFirst()) it.getString(0) else null
            }
        }.getOrNull() ?: uri.lastPathSegment ?: "?"
        return providerLabel(ctx, uri) + " · " + name
    }

    private val COLS = arrayOf(
        Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE,
        Document.COLUMN_SIZE, Document.COLUMN_LAST_MODIFIED,
    )

    /** Every photo (and video, when asked) in the picked folders (sub-folders too) and picked files. */
    fun load(ctx: Context, videos: Boolean, progress: (Int) -> Unit = {}): List<Photo> {
        val r = ctx.contentResolver
        val out = LinkedHashMap<String, Photo>()
        fun wanted(mime: String) = mime.startsWith("image/") || (videos && mime.startsWith("video/"))
        for (e in entries(ctx)) {
            val provider = providerLabel(ctx, e.uri)
            if (!e.isFolder) {
                runCatching {
                    r.query(e.uri, COLS, null, null, null)?.use { c ->
                        if (c.moveToFirst() && wanted(c.getString(2) ?: "")) {
                            photo(e.uri, c.getString(1) ?: "photo", "$provider/", c.getString(2), c.getLong(3), c.getLong(4))
                                ?.let { out[e.uri.toString()] = it }
                        }
                    }
                }
                continue
            }
            // Walk the folder tree (breadth first, with a safety limit).
            val queue = ArrayDeque<Pair<String, String>>()
            queue += DocumentsContract.getTreeDocumentId(e.uri) to "$provider/"
            var folders = 0
            while (queue.isNotEmpty() && folders < 5000 && out.size < 100_000) {
                val (docId, path) = queue.removeFirst()
                folders++
                val children = DocumentsContract.buildChildDocumentsUriUsingTree(e.uri, docId)
                runCatching {
                    r.query(children, COLS, null, null, null)?.use { c ->
                        while (c.moveToNext()) {
                            val id = c.getString(0) ?: continue
                            val name = c.getString(1) ?: continue
                            val mime = c.getString(2) ?: ""
                            if (mime == Document.MIME_TYPE_DIR) {
                                if (!name.startsWith(".")) queue += id to "$path$name/"
                            } else if (wanted(mime)) {
                                val uri = DocumentsContract.buildDocumentUriUsingTree(e.uri, id)
                                photo(uri, name, path, mime, c.getLong(3), c.getLong(4))?.let { out[uri.toString()] = it }
                            }
                        }
                    }
                }
                progress(out.size)
            }
        }
        return out.values.toList()
    }

    private fun photo(uri: Uri, name: String, path: String, mime: String, size: Long, modified: Long): Photo? {
        if (size <= 0) return null
        val folder = path.substringAfter('/')
        return Photo(
            id = TakeoutImporter.idOf("doc:$uri"), uri = uri, name = name, relativePath = path, size = size,
            width = 0, height = 0, dateTaken = modified, dateModified = modified, mimeType = mime, ownerPackage = null,
            source = SourceDetector.detect(folder, name, null), isVideo = mime.startsWith("video/"),
        )
    }

    /** Deletes picked files through the app that provides them (most clouds keep them in their own trash). */
    fun delete(ctx: Context, photos: List<Photo>): Pair<List<Photo>, Int> {
        val done = ArrayList<Photo>()
        var failed = 0
        for (p in photos) {
            val ok = runCatching { DocumentsContract.deleteDocument(ctx.contentResolver, p.uri) }.getOrDefault(false)
            if (ok) done += p else failed++
        }
        // Forget picked single files that are gone.
        val gone = done.map { it.uri.toString() }.toSet()
        val set = prefs(ctx).getStringSet("entries", emptySet()).orEmpty().filterNot { it.substringAfter('|') in gone }.toSet()
        prefs(ctx).edit().putStringSet("entries", set).apply()
        return done to failed
    }

    /**
     * A small copy of a picked file: the provider's thumbnail when it has one, otherwise the file itself,
     * decoded at a reduced size.
     */
    fun smallBitmap(r: ContentResolver, uri: Uri, size: Int): Bitmap? {
        runCatching { return r.loadThumbnail(uri, Size(size, size), null) }
        return runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            r.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            var sample = 1
            while (bounds.outWidth / (sample * 2) >= size && bounds.outHeight / (sample * 2) >= size) sample *= 2
            r.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample }) }
        }.getOrNull()
    }
}

/** Fingerprints for picked files, remembered between scans like the phone's. */
class FolderFingerprints(private val ctx: Context, private val cache: HashCache) : Fingerprints {
    private val r = ctx.contentResolver
    override fun sha(p: Photo): String? {
        val e = cache.get(p)
        return e.sha ?: Hashing.contentHash(r, p)?.also { e.sha = it }
    }
    override fun dhash(p: Photo): Long? {
        val e = cache.get(p)
        if (e.dHash == null || e.quality == null) {
            val b = FolderLibrary.smallBitmap(r, p.uri, Quality.SIZE) ?: return null
            try { e.dHash = Hashing.dHash(b); e.quality = Quality.of(b) } finally { b.recycle() }
        }
        return e.dHash
    }
    override fun quality(p: Photo): Quality? = cache.get(p).quality
    override fun mini(p: Photo): ByteArray? {
        val b = FolderLibrary.smallBitmap(r, p.uri, Quality.SIZE) ?: return null
        return try { Hashing.mini(b) } finally { b.recycle() }
    }
    override fun done() = cache.save()
}
