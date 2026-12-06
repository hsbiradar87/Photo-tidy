package com.phototidy.app.data

import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File

/**
 * Remembers fingerprints between scans so the second scan is fast.
 * An entry is reused only while the photo's size and modified-time are unchanged.
 */
class HashCache(private val file: File) {
    data class Entry(val size: Long, val modified: Long, var dHash: Long?, var sha: String?, var quality: Quality? = null)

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
                    val d = if (inp.readBoolean()) inp.readLong() else null
                    val s = if (inp.readBoolean()) inp.readUTF() else null
                    val q = if (inp.readBoolean()) Quality(inp.readFloat(), inp.readFloat()) else null
                    map[id] = Entry(size, mod, d, s, q)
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
                out.writeBoolean(e.dHash != null); e.dHash?.let { out.writeLong(it) }
                out.writeBoolean(e.sha != null); e.sha?.let { out.writeUTF(it) }
                out.writeBoolean(e.quality != null); e.quality?.let { out.writeFloat(it.brightness); out.writeFloat(it.sharpness) }
            }
        }
        tmp.renameTo(file)
    }

    fun get(p: Photo): Entry {
        val e = map[p.id]
        if (e != null && e.size == p.size && e.modified == p.dateModified) return e
        return Entry(p.size, p.dateModified, null, null).also { map[p.id] = it }
    }

    /** Drop entries for photos that no longer exist. */
    fun retainOnly(ids: Set<Long>) { map.keys.retainAll(ids) }

    private companion object { const val VERSION = 2 }
}
