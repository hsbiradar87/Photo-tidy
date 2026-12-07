package com.phototidy.app.data

import android.content.Context
import android.net.Uri
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Family cleanup without any server: one person shares a small "fingerprint list" of forwards and memes
 * (no pictures, just sizes and 64-bit look-alike values), for example over WhatsApp. Family members open it
 * in Photo Tidy, which finds the same forwards on their phone so they can clear them in one go.
 */
object FamilyShare {
    data class Item(val size: Long, val dhash: Long)

    const val FILE_NAME = "photo-tidy-family-list.json"

    /** Writes the list for [photos] and returns the file (in the app's cache, for sharing). Blocking. */
    fun export(ctx: Context, photos: List<Photo>): File {
        val arr = JSONArray()
        photos.filter { !it.isVideo }.forEach { p ->
            val b = SmartAi.load(ctx, p, Quality.SIZE) ?: return@forEach
            try {
                arr.put(JSONObject().put("s", p.size).put("d", Hashing.dHash(b)))
            } finally {
                b.recycle()
            }
        }
        val dir = File(ctx.cacheDir, "shared").apply { mkdirs() }
        return File(dir, FILE_NAME).apply {
            writeText(JSONObject().put("app", "photo-tidy").put("v", 1).put("items", arr).toString())
        }
    }

    fun read(ctx: Context, uri: Uri): List<Item> {
        val text = ctx.contentResolver.openInputStream(uri)?.use { it.readBytes().toString(Charsets.UTF_8) } ?: return emptyList()
        val j = JSONObject(text)
        require(j.optString("app") == "photo-tidy") { "This isn't a Photo Tidy family list." }
        val arr = j.getJSONArray("items")
        return List(arr.length()) { i -> arr.getJSONObject(i).let { Item(it.getLong("s"), it.getLong("d")) } }
    }

    /**
     * Photos among [photos] that match the list: same file size and the same look (forwards keep their bytes),
     * or, for WhatsApp images, a near-identical look. Blocking.
     */
    fun match(ctx: Context, items: List<Item>, photos: List<Photo>, progress: (Int, Int) -> Unit): List<Photo> {
        if (items.isEmpty()) return emptyList()
        val sizes = items.map { it.size }.toHashSet()
        val hashes = items.map { it.dhash }
        val candidates = photos.filter { !it.isVideo && (it.size in sizes || it.source == PhotoSource.WHATSAPP) }
        val out = ArrayList<Photo>()
        candidates.forEachIndexed { i, p ->
            if (i % 20 == 0) progress(i, candidates.size)
            val b = SmartAi.load(ctx, p, Quality.SIZE) ?: return@forEachIndexed
            val d = try { Hashing.dHash(b) } finally { b.recycle() }
            val limit = if (p.size in sizes) 6 else 3
            if (hashes.any { Hashing.distance(it, d) <= limit }) out += p
        }
        return out
    }
}
