package com.phototidy.app.data

import android.content.Context

/** Running total of space freed with Photo Tidy ("You've freed 4.2 GB"). Kept only on this phone. */
data class SpaceStats(val freedBytes: Long = 0, val freedPhotos: Int = 0, val since: Long = 0) {
    companion object {
        private fun prefs(ctx: Context) = ctx.getSharedPreferences("stats", Context.MODE_PRIVATE)

        fun load(ctx: Context): SpaceStats {
            val p = prefs(ctx)
            return SpaceStats(p.getLong("bytes", 0), p.getInt("photos", 0), p.getLong("since", 0))
        }

        /** Adds (or, with negative values, takes back) freed space. Returns the new totals. */
        fun add(ctx: Context, bytes: Long, photos: Int): SpaceStats {
            val old = load(ctx)
            val new = SpaceStats(
                (old.freedBytes + bytes).coerceAtLeast(0),
                (old.freedPhotos + photos).coerceAtLeast(0),
                if (old.since == 0L) System.currentTimeMillis() else old.since,
            )
            prefs(ctx).edit().putLong("bytes", new.freedBytes).putInt("photos", new.freedPhotos).putLong("since", new.since).apply()
            return new
        }
    }
}
