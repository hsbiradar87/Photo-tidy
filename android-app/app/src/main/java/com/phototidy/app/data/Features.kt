package com.phototidy.app.data

import android.content.Context

/** Optional features. Each one can be switched on or off in Settings. */
data class Features(
    val suggestions: Boolean = true,
    val blurryDark: Boolean = true,
    val oldScreenshots: Boolean = true,
    val screenshotDays: Int = 30,
    val whatsappForwards: Boolean = true,
    val bestShot: Boolean = true,
    val weeklyScan: Boolean = false,
    val videos: Boolean = false,
    val storageOverview: Boolean = true,
    val strictness: Strictness = Strictness.NORMAL,
    /** On-phone AI (Google ML Kit, and Gemini Nano where the phone has it). Nothing is uploaded. */
    val smartAi: Boolean = true,
    /** Once a month: "Time for a tidy-up", with the space freed so far. */
    val monthlyReminder: Boolean = true,
)

object FeatureStore {
    private fun prefs(ctx: Context) = ctx.getSharedPreferences("features", Context.MODE_PRIVATE)

    fun load(ctx: Context): Features {
        val p = prefs(ctx)
        val d = Features()
        return Features(
            suggestions = p.getBoolean("suggestions", d.suggestions),
            blurryDark = p.getBoolean("blurryDark", d.blurryDark),
            oldScreenshots = p.getBoolean("oldScreenshots", d.oldScreenshots),
            screenshotDays = p.getInt("screenshotDays", d.screenshotDays),
            whatsappForwards = p.getBoolean("whatsappForwards", d.whatsappForwards),
            bestShot = p.getBoolean("bestShot", d.bestShot),
            weeklyScan = p.getBoolean("weeklyScan", d.weeklyScan),
            videos = p.getBoolean("videos", d.videos),
            storageOverview = p.getBoolean("storageOverview", d.storageOverview),
            smartAi = p.getBoolean("smartAi", d.smartAi),
            monthlyReminder = p.getBoolean("monthlyReminder", d.monthlyReminder),
            strictness = runCatching { Strictness.valueOf(p.getString("strictness", d.strictness.name)!!) }.getOrDefault(d.strictness),
        )
    }

    fun save(ctx: Context, f: Features) {
        prefs(ctx).edit()
            .putBoolean("suggestions", f.suggestions)
            .putBoolean("blurryDark", f.blurryDark)
            .putBoolean("oldScreenshots", f.oldScreenshots)
            .putInt("screenshotDays", f.screenshotDays)
            .putBoolean("whatsappForwards", f.whatsappForwards)
            .putBoolean("bestShot", f.bestShot)
            .putBoolean("weeklyScan", f.weeklyScan)
            .putBoolean("videos", f.videos)
            .putBoolean("storageOverview", f.storageOverview)
            .putString("strictness", f.strictness.name)
            .putBoolean("smartAi", f.smartAi)
            .putBoolean("monthlyReminder", f.monthlyReminder)
            .apply()
    }
}

/** How bright and how sharp a photo is, measured on a small grey copy (long side [Quality.SIZE] px). */
data class Quality(val brightness: Float, val sharpness: Float) {
    val isDark get() = brightness < 40f
    val isBlurry get() = sharpness < 15f

    companion object {
        const val SIZE = 128

        /** Mean brightness (0-255) and variance of the Laplacian (a standard blur measure). */
        fun of(src: android.graphics.Bitmap): Quality {
            val scale = SIZE.toFloat() / maxOf(src.width, src.height)
            val b = if (scale < 1f) android.graphics.Bitmap.createScaledBitmap(
                src, (src.width * scale).toInt().coerceAtLeast(3), (src.height * scale).toInt().coerceAtLeast(3), true,
            ) else src
            val w = b.width
            val h = b.height
            val px = IntArray(w * h)
            b.getPixels(px, 0, w, 0, 0, w, h)
            if (b !== src) b.recycle()
            val g = FloatArray(px.size) { i ->
                val c = px[i]
                ((c shr 16 and 0xff) * 0.299f + (c shr 8 and 0xff) * 0.587f + (c and 0xff) * 0.114f)
            }
            val mean = g.average().toFloat()
            var sum = 0.0
            var sumSq = 0.0
            var n = 0
            for (y in 1 until h - 1) for (x in 1 until w - 1) {
                val i = y * w + x
                val lap = g[i - 1] + g[i + 1] + g[i - w] + g[i + w] - 4 * g[i]
                sum += lap; sumSq += lap * lap; n++
            }
            val variance = if (n == 0) 0.0 else sumSq / n - (sum / n) * (sum / n)
            return Quality(mean, variance.toFloat())
        }
    }
}
