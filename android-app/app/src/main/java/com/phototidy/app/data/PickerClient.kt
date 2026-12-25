package com.phototidy.app.data

import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * Google Photos Picker API (https://developers.google.com/photos/picker). The person chooses photos in
 * Google's own picker; the app can then read only those photos. It cannot delete or change anything.
 */
class PickerClient(private val token: String) {
    data class Session(val id: String, val pickerUri: String, val itemsSet: Boolean, val pollMs: Long, val timeoutMs: Long)
    data class Item(
        val id: String, val baseUrl: String, val filename: String, val mimeType: String,
        val width: Int, val height: Int, val createTime: Long, val isVideo: Boolean,
    )

    class ApiException(code: Int, message: String, retryAfterMs: Long? = null) : Retry.HttpError(code, message, retryAfterMs)

    fun createSession(): Session = parseSession(call("POST", "$BASE/sessions", "{}"))

    fun getSession(id: String): Session = parseSession(call("GET", "$BASE/sessions/$id"))

    fun deleteSession(id: String) {
        runCatching { call("DELETE", "$BASE/sessions/$id") }
    }

    fun listItems(sessionId: String): List<Item> {
        val out = ArrayList<Item>()
        var page: String? = null
        do {
            val q = "sessionId=" + enc(sessionId) + "&pageSize=100" + (page?.let { "&pageToken=" + enc(it) } ?: "")
            val o = JSONObject(call("GET", "$BASE/mediaItems?$q"))
            val arr = o.optJSONArray("mediaItems")
            if (arr != null) for (i in 0 until arr.length()) {
                val m = arr.getJSONObject(i)
                val f = m.optJSONObject("mediaFile") ?: continue
                val meta = f.optJSONObject("mediaFileMetadata")
                out += Item(
                    id = m.getString("id"),
                    baseUrl = f.getString("baseUrl"),
                    filename = f.optString("filename", m.getString("id")),
                    mimeType = f.optString("mimeType"),
                    width = meta?.optInt("width") ?: 0,
                    height = meta?.optInt("height") ?: 0,
                    createTime = parseTime(m.optString("createTime")),
                    isVideo = m.optString("type") == "VIDEO" || f.optString("mimeType").startsWith("video/"),
                )
            }
            page = o.optString("nextPageToken").ifEmpty { null }
        } while (page != null)
        return out
    }

    /** A small copy of a picked photo (or a video frame), at most [size] px on its long side. */
    fun thumbnail(item: Item, size: Int): ByteArray =
        download("${item.baseUrl}=w$size-h$size" + if (item.isVideo) "-no" else "")

    private fun download(url: String): ByteArray = Retry.call(SERVICE) { downloadOnce(url) }

    private fun downloadOnce(url: String): ByteArray {
        val c = open("GET", url)
        try {
            if (c.responseCode !in 200..299) throw ApiException(
                c.responseCode, "Download failed (${c.responseCode})", Retry.parseRetryAfter(c.getHeaderField("Retry-After")),
            )
            return c.inputStream.use { it.readBytes() }
        } finally {
            c.disconnect()
        }
    }

    private fun call(method: String, url: String, body: String? = null): String =
        Retry.call(SERVICE) { callOnce(method, url, body) }

    private fun callOnce(method: String, url: String, body: String?): String {
        val c = open(method, url)
        try {
            if (body != null) {
                c.doOutput = true
                c.setRequestProperty("Content-Type", "application/json")
                c.outputStream.use { it.write(body.toByteArray()) }
            }
            val code = c.responseCode
            val stream = if (code in 200..299) c.inputStream else c.errorStream
            val text = stream?.use { s -> ByteArrayOutputStream().also { s.copyTo(it) }.toString("UTF-8") } ?: ""
            if (code !in 200..299) {
                val msg = runCatching { JSONObject(text).getJSONObject("error").getString("message") }.getOrDefault("HTTP $code")
                throw ApiException(code, msg, Retry.parseRetryAfter(c.getHeaderField("Retry-After")))
            }
            return text
        } finally {
            c.disconnect()
        }
    }

    private fun open(method: String, url: String): HttpURLConnection =
        (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 20_000
            readTimeout = 60_000
            setRequestProperty("Authorization", "Bearer $token")
        }

    private fun parseSession(text: String): Session {
        val o = JSONObject(text)
        val poll = o.optJSONObject("pollingConfig")
        return Session(
            id = o.getString("id"),
            pickerUri = o.optString("pickerUri"),
            itemsSet = o.optBoolean("mediaItemsSet"),
            pollMs = duration(poll?.optString("pollInterval"), 5_000),
            timeoutMs = duration(poll?.optString("timeoutIn"), 30 * 60_000L),
        )
    }

    companion object {
        private const val SERVICE = "Google Photos"
        const val SCOPE = "https://www.googleapis.com/auth/photospicker.mediaitems.readonly"
        private const val BASE = "https://photospicker.googleapis.com/v1"

        private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

        /** "5s" / "1.5s" -> milliseconds. */
        private fun duration(s: String?, default: Long): Long =
            s?.removeSuffix("s")?.toDoubleOrNull()?.let { (it * 1000).toLong().coerceAtLeast(1000) } ?: default

        private fun parseTime(s: String): Long = try {
            java.time.Instant.parse(s).toEpochMilli()
        } catch (e: Exception) {
            0L
        }
    }
}
