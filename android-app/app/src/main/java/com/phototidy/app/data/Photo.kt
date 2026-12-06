package com.phototidy.app.data

import android.net.Uri

/** One image found on the phone. */
data class Photo(
    val id: Long,
    val uri: Uri,
    val name: String,
    val relativePath: String,
    val size: Long,
    val width: Int,
    val height: Int,
    val dateTaken: Long,
    val dateModified: Long,
    val mimeType: String,
    val ownerPackage: String?,
    val source: PhotoSource,
    /** Google Photos link, for photos found in a Takeout export (then [uri] points at a small preview). */
    val webUrl: String? = null,
    val isVideo: Boolean = false,
    val durationMs: Long = 0,
) {
    val isCloud: Boolean get() = webUrl != null
    val pixels: Long get() = width.toLong() * height.toLong()
    val folder: String get() = relativePath.trimEnd('/')
}

enum class DuplicateKind { EXACT, SIMILAR }

/** A set of photos that are the same (EXACT) or look alike (SIMILAR). photos[0] is the suggested one to keep. */
data class DuplicateGroup(
    val id: Long,
    val kind: DuplicateKind,
    val photos: List<Photo>,
) {
    /** Bytes freed if every photo except the kept one is removed. */
    val reclaimableBytes: Long get() = photos.drop(1).sumOf { it.size }
}
