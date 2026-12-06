package com.phototidy.app.data

import android.content.ContentResolver
import android.content.ContentUris
import android.provider.MediaStore

/** Reads the list of images on the phone from Android's media index (MediaStore). */
object MediaScanner {
    val collection = MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)

    fun loadPhotos(resolver: ContentResolver): List<Photo> {
        val cols = arrayOf(
            MediaStore.Images.Media._ID,
            MediaStore.Images.Media.DISPLAY_NAME,
            MediaStore.Images.Media.RELATIVE_PATH,
            MediaStore.Images.Media.SIZE,
            MediaStore.Images.Media.WIDTH,
            MediaStore.Images.Media.HEIGHT,
            MediaStore.Images.Media.DATE_TAKEN,
            MediaStore.Images.Media.DATE_MODIFIED,
            MediaStore.Images.Media.MIME_TYPE,
            MediaStore.Images.Media.OWNER_PACKAGE_NAME,
        )
        val out = ArrayList<Photo>()
        resolver.query(collection, cols, null, null, "${MediaStore.Images.Media.DATE_TAKEN} DESC")?.use { c ->
            val iId = c.getColumnIndexOrThrow(cols[0])
            val iName = c.getColumnIndexOrThrow(cols[1])
            val iPath = c.getColumnIndexOrThrow(cols[2])
            val iSize = c.getColumnIndexOrThrow(cols[3])
            val iW = c.getColumnIndexOrThrow(cols[4])
            val iH = c.getColumnIndexOrThrow(cols[5])
            val iTaken = c.getColumnIndexOrThrow(cols[6])
            val iMod = c.getColumnIndexOrThrow(cols[7])
            val iMime = c.getColumnIndexOrThrow(cols[8])
            val iOwner = c.getColumnIndexOrThrow(cols[9])
            while (c.moveToNext()) {
                val id = c.getLong(iId)
                val name = c.getString(iName) ?: "image_$id"
                val path = c.getString(iPath) ?: ""
                val owner = c.getString(iOwner)
                val modified = c.getLong(iMod)
                out += Photo(
                    id = id,
                    uri = ContentUris.withAppendedId(collection, id),
                    name = name,
                    relativePath = path,
                    size = c.getLong(iSize),
                    width = c.getInt(iW),
                    height = c.getInt(iH),
                    dateTaken = c.getLong(iTaken).takeIf { it > 0 } ?: (modified * 1000),
                    dateModified = modified,
                    mimeType = c.getString(iMime) ?: "",
                    ownerPackage = owner,
                    source = SourceDetector.detect(path, name, owner),
                )
            }
        }
        return out
    }
}
