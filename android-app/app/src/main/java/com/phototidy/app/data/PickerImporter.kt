package com.phototidy.app.data

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Photos chosen with the Google Photos picker. Keeps a small preview and fingerprints of each picked
 * photo; picks add up over time so duplicates are found across them. Nothing is uploaded or changed.
 */
class PickerImporter(private val context: Context) {
    data class Entry(
        val id: String, val name: String, val width: Int, val height: Int, val taken: Long,
        val thumb: String?, val dhash: Long?, val quality: Quality?, val isVideo: Boolean,
    )

    fun interface Progress { fun update(phase: String, done: Int, total: Int) }

    private val thumbDir = File(context.filesDir, "picker_thumbs").apply { mkdirs() }
    private val indexFile = File(context.filesDir, "picker_index.json")

    /** Waits until the person has finished picking, then reads the chosen photos. Returns how many were new. */
    fun waitAndImport(token: String, sessionId: String, progress: Progress): Int {
        val api = PickerClient(token)
        val started = System.currentTimeMillis()
        progress.update("Waiting for you to finish picking in Google Photos", 0, 0)
        var s = api.getSession(sessionId)
        while (!s.itemsSet) {
            if (System.currentTimeMillis() - started > s.timeoutMs) {
                api.deleteSession(sessionId)
                throw IllegalStateException("Picking timed out. Please try again.")
            }
            Thread.sleep(s.pollMs)
            s = api.getSession(sessionId)
        }
        val items = api.listItems(sessionId)
        val known = load().associateBy { it.id }.toMutableMap()
        val fresh = items.filter { it.id !in known }
        fresh.forEachIndexed { i, item ->
            if (i % 5 == 0) progress.update("Reading picked photos", i, fresh.size)
            known[item.id] = read(api, item)
            if (i % 200 == 199) save(known.values)
        }
        save(known.values)
        api.deleteSession(sessionId)
        return fresh.size
    }

    private fun read(api: PickerClient, item: PickerClient.Item): Entry {
        var thumbPath: String? = null
        var dhash: Long? = null
        var quality: Quality? = null
        try {
            val bytes = api.thumbnail(item, THUMB)
            val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            if (bmp != null) {
                val f = File(thumbDir, TakeoutImporter.idOf(item.id).toULong().toString(16) + ".jpg")
                f.writeBytes(bytes)
                thumbPath = f.path
                dhash = Hashing.dHash(bmp)
                quality = Quality.of(bmp)
                bmp.recycle()
            }
        } catch (e: Exception) {
            // keep the item without a preview
        }
        return Entry(item.id, item.filename, item.width, item.height, item.createTime, thumbPath, dhash, quality, item.isVideo)
    }

    fun count(): Int = load().size

    fun reset() {
        thumbDir.deleteRecursively(); thumbDir.mkdirs(); indexFile.delete()
    }

    fun loadSaved(): List<Photo> = load().map { e ->
        Photo(
            id = TakeoutImporter.idOf("picker:" + e.id),
            uri = e.thumb?.let { Uri.fromFile(File(it)) } ?: Uri.EMPTY,
            name = e.name,
            relativePath = "Google Photos/",
            size = 0,
            width = e.width,
            height = e.height,
            dateTaken = e.taken,
            dateModified = e.taken / 1000,
            mimeType = "",
            ownerPackage = null,
            source = SourceDetector.detect("", e.name, null),
            cloudKey = "picker:" + e.id,
            isVideo = e.isVideo,
        )
    }

    /** Picker items have no file bytes, so "exact" means: identical look and identical size in pixels. */
    fun fingerprints(): Fingerprints {
        val byId = load().associateBy { TakeoutImporter.idOf("picker:" + it.id) }
        return object : Fingerprints {
            override fun sha(p: Photo): String? = byId[p.id]?.let { e -> e.dhash?.let { "look:$it:${e.width}x${e.height}" } }
            override fun dhash(p: Photo) = byId[p.id]?.dhash
            override fun quality(p: Photo) = byId[p.id]?.quality
            override fun mini(p: Photo) = Hashing.miniFromFile(byId[p.id]?.thumb)
        }
    }

    private fun load(): List<Entry> = try {
        val arr = JSONArray(indexFile.readText())
        (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            Entry(
                o.getString("i"), o.getString("n"), o.getInt("w"), o.getInt("h"), o.getLong("t"),
                o.optString("p").ifEmpty { null }, if (o.has("d")) o.getLong("d") else null,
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
                put("i", e.id); put("n", e.name); put("w", e.width); put("h", e.height); put("t", e.taken)
                put("p", e.thumb ?: ""); e.dhash?.let { put("d", it) }
                e.quality?.let { put("qb", it.brightness.toDouble()); put("qs", it.sharpness.toDouble()) }
                if (e.isVideo) put("v", true)
            })
        }
        val tmp = File(indexFile.path + ".tmp")
        tmp.writeText(arr.toString())
        tmp.renameTo(indexFile)
    }

    private companion object { const val THUMB = 384 }
}
