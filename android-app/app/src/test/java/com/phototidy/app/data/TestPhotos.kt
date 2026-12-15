package com.phototidy.app.data

import android.net.Uri

/** Builds test photos with sensible defaults; only the fields a test cares about need setting. */
internal fun photo(
    id: Long,
    size: Long = 1_000_000L + id,
    width: Int = 4000,
    height: Int = 3000,
    source: PhotoSource = PhotoSource.CAMERA,
    dateTaken: Long = 1_700_000_000_000L + id,
    isVideo: Boolean = false,
    durationMs: Long = 0,
    cloudKey: String? = null,
    name: String = "IMG_$id.jpg",
) = Photo(
    id = id,
    uri = Uri.parse("content://media/external/images/media/$id"),
    name = name,
    relativePath = "DCIM/Camera/",
    size = size,
    width = width,
    height = height,
    dateTaken = dateTaken,
    dateModified = dateTaken / 1000,
    mimeType = if (isVideo) "video/mp4" else "image/jpeg",
    ownerPackage = null,
    source = source,
    cloudKey = cloudKey,
    isVideo = isVideo,
    durationMs = durationMs,
)

/** Fingerprints given up front, so the finder's grouping can be tested without real pictures. */
internal class FakeFingerprints(
    private val shas: Map<Long, String> = emptyMap(),
    private val dhashes: Map<Long, Long> = emptyMap(),
    private val minis: Map<Long, ByteArray> = emptyMap(),
    private val qualities: Map<Long, Quality> = emptyMap(),
) : Fingerprints {
    val shaAsked = mutableListOf<Long>()
    var doneCalled = false
    override fun sha(p: Photo): String? { shaAsked += p.id; return shas[p.id] }
    override fun dhash(p: Photo): Long? = dhashes[p.id]
    override fun quality(p: Photo): Quality? = qualities[p.id]
    override fun mini(p: Photo): ByteArray? = minis[p.id]
    override fun done() { doneCalled = true }
}

internal val noProgress = DuplicateFinder.Progress { _, _, _ -> }

/** A 64-bit fingerprint that differs from [base] in exactly [bits] low bits. */
internal fun flip(base: Long, bits: Int): Long {
    var h = base
    for (i in 0 until bits) h = h xor (1L shl i)
    return h
}

/** A 64x64 grey picture: all [value], or a text-like pattern of black "letters" on white when [text] is set. */
internal fun mini(value: Int = 128, text: Int? = null): ByteArray = ByteArray(Hashing.MINI * Hashing.MINI) { i ->
    if (text == null) value.toByte()
    else {
        val x = i % Hashing.MINI
        val y = i / Hashing.MINI
        // Rows of "words": every few pixels black, with a pattern that depends on [text].
        val ink = y % 4 == 1 && ((x * 7 + y * 3 + text * 13) % 5 < 2)
        (if (ink) 10 else 245).toByte()
    }
}
