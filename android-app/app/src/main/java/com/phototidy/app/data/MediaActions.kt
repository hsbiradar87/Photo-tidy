package com.phototidy.app.data

import android.app.PendingIntent
import android.content.ContentResolver
import android.content.ContentValues
import android.net.Uri
import android.provider.MediaStore

/**
 * Changes to photos. Android always shows its own "Allow ... ?" dialog before any of these
 * happen, on top of the confirmation inside this app.
 */
object MediaActions {
    /** System dialog: move to the phone's trash (recoverable for about 30 days). */
    fun trashRequest(resolver: ContentResolver, uris: List<Uri>): PendingIntent =
        MediaStore.createTrashRequest(resolver, uris, true)

    /** System dialog: let this app edit (move) these photos. */
    fun writeRequest(resolver: ContentResolver, uris: List<Uri>): PendingIntent =
        MediaStore.createWriteRequest(resolver, uris)

    data class MoveResult(val moved: Int, val failed: Int)

    /** Move photos into a folder such as "Pictures/To delete/". Call only after writeRequest was allowed. */
    fun move(resolver: ContentResolver, uris: List<Uri>, relativePath: String): MoveResult {
        var ok = 0
        var bad = 0
        for (uri in uris) {
            try {
                val values = ContentValues().apply { put(MediaStore.MediaColumns.RELATIVE_PATH, relativePath) }
                if (resolver.update(uri, values, null, null) > 0) ok++ else bad++
            } catch (e: Exception) {
                bad++
            }
        }
        return MoveResult(ok, bad)
    }
}
