package com.phototidy.app.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import com.phototidy.app.BuildConfig
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest
import java.security.SecureRandom

/**
 * Dropbox and OneDrive, read through their own APIs after the person signs in (OAuth with PKCE, in the
 * browser). They switch on only when the app was built with their IDs (GitHub secrets DROPBOX_APP_KEY and
 * ONEDRIVE_CLIENT_ID). Only small previews and fingerprints are kept on the phone.
 */
enum class RemoteCloud(val label: String) {
    DROPBOX("Dropbox"),
    ONEDRIVE("OneDrive");

    val clientId: String get() = if (this == DROPBOX) BuildConfig.DROPBOX_APP_KEY else BuildConfig.ONEDRIVE_CLIENT_ID
    // OneDrive also needs the signing key's hash for its redirect; without it, sign-in can't come back to the app.
    val available: Boolean
        get() = clientId.isNotBlank() && (this == DROPBOX || BuildConfig.ONEDRIVE_SIGNATURE_HASH.isNotBlank())

    val redirectUri: String
        get() = if (this == DROPBOX) "com.phototidy.app://dropbox"
        else "msauth://com.phototidy.app/" + URLEncoder.encode(BuildConfig.ONEDRIVE_SIGNATURE_HASH, "UTF-8")

    fun authorizeUrl(challenge: String, state: String): String = if (this == DROPBOX) {
        "https://www.dropbox.com/oauth2/authorize?client_id=$clientId&response_type=code&token_access_type=offline" +
            "&code_challenge=$challenge&code_challenge_method=S256&state=$state&redirect_uri=" + enc(redirectUri)
    } else {
        "https://login.microsoftonline.com/common/oauth2/v2.0/authorize?client_id=$clientId&response_type=code" +
            "&scope=" + enc(MS_SCOPES) + "&code_challenge=$challenge&code_challenge_method=S256&state=$state" +
            "&redirect_uri=" + enc(redirectUri)
    }

    val tokenUrl: String
        get() = if (this == DROPBOX) "https://api.dropboxapi.com/oauth2/token"
        else "https://login.microsoftonline.com/common/oauth2/v2.0/token"

    companion object {
        const val MS_SCOPES = "Files.ReadWrite User.Read offline_access"
        fun enc(s: String): String = URLEncoder.encode(s, "UTF-8")
    }
}

/** Sign-in state for the two clouds, kept in the app's private storage on the phone. */
object CloudAuth {
    private fun prefs(ctx: Context) = ctx.getSharedPreferences("cloud_auth", Context.MODE_PRIVATE)

    fun connected(ctx: Context, c: RemoteCloud) = prefs(ctx).getString("${c.name}_refresh", null) != null

    /** Builds the sign-in page address and remembers the one-time secret for when the browser comes back. */
    fun start(ctx: Context, c: RemoteCloud): String {
        val verifier = randomString(64)
        val state = randomString(16)
        prefs(ctx).edit().putString("verifier", verifier).putString("state", state).putString("pending", c.name).apply()
        val challenge = Base64.encodeToString(
            MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray()),
            Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP,
        )
        return c.authorizeUrl(challenge, state)
    }

    /** Handles the browser's return to the app. Blocking (network): call off the main thread. */
    fun complete(ctx: Context, uri: Uri): RemoteCloud {
        val p = prefs(ctx)
        val c = RemoteCloud.valueOf(p.getString("pending", null) ?: error("No sign-in in progress"))
        uri.getQueryParameter("error")?.let { error(uri.getQueryParameter("error_description") ?: it) }
        if (uri.getQueryParameter("state") != p.getString("state", null)) error("Sign-in didn't match. Please try again.")
        val code = uri.getQueryParameter("code") ?: error("No sign-in code")
        val form = mutableMapOf(
            "grant_type" to "authorization_code", "code" to code, "client_id" to c.clientId,
            "redirect_uri" to c.redirectUri, "code_verifier" to (p.getString("verifier", "") ?: ""),
        )
        if (c == RemoteCloud.ONEDRIVE) form["scope"] = RemoteCloud.MS_SCOPES
        saveTokens(ctx, c, Http.postForm(c.tokenUrl, form))
        p.edit().remove("verifier").remove("state").remove("pending").apply()
        return c
    }

    fun disconnect(ctx: Context, c: RemoteCloud) {
        prefs(ctx).edit().remove("${c.name}_refresh").remove("${c.name}_access").remove("${c.name}_expires").apply()
        RemoteImporter(ctx, c).reset()
    }

    /** A valid access token, refreshed when needed. Blocking. */
    fun token(ctx: Context, c: RemoteCloud): String {
        val p = prefs(ctx)
        val access = p.getString("${c.name}_access", null)
        if (access != null && p.getLong("${c.name}_expires", 0) > System.currentTimeMillis() + 60_000) return access
        val refresh = p.getString("${c.name}_refresh", null) ?: error("${c.label} isn't connected")
        val form = mutableMapOf("grant_type" to "refresh_token", "refresh_token" to refresh, "client_id" to c.clientId)
        if (c == RemoteCloud.ONEDRIVE) form["scope"] = RemoteCloud.MS_SCOPES
        val j = Http.postForm(c.tokenUrl, form)
        saveTokens(ctx, c, j)
        return j.getString("access_token")
    }

    private fun saveTokens(ctx: Context, c: RemoteCloud, j: JSONObject) {
        val e = prefs(ctx).edit()
            .putString("${c.name}_access", j.getString("access_token"))
            .putLong("${c.name}_expires", System.currentTimeMillis() + j.optLong("expires_in", 3600) * 1000)
        j.optString("refresh_token").takeIf { it.isNotBlank() }?.let { e.putString("${c.name}_refresh", it) }
        e.apply()
    }

    private fun randomString(n: Int): String {
        val chars = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-._~"
        val r = SecureRandom()
        return String(CharArray(n) { chars[r.nextInt(chars.length)] })
    }
}

/** Tiny HTTP helper (no extra libraries). */
internal object Http {
    fun postForm(url: String, form: Map<String, String>): JSONObject {
        val body = form.entries.joinToString("&") { RemoteCloud.enc(it.key) + "=" + RemoteCloud.enc(it.value) }
        return JSONObject(String(request(url, "POST", body.toByteArray(), mapOf("Content-Type" to "application/x-www-form-urlencoded"))))
    }

    fun request(url: String, method: String, body: ByteArray?, headers: Map<String, String>): ByteArray =
        Retry.call(URL(url).host) { requestOnce(url, method, body, headers) }

    private fun requestOnce(url: String, method: String, body: ByteArray?, headers: Map<String, String>): ByteArray {
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.requestMethod = method
            c.connectTimeout = 20_000
            c.readTimeout = 60_000
            headers.forEach { (k, v) -> c.setRequestProperty(k, v) }
            if (body != null) {
                c.doOutput = true
                c.outputStream.use { it.write(body) }
            }
            val code = c.responseCode
            val stream = if (code in 200..299) c.inputStream else c.errorStream
            val bytes = stream?.use { it.readBytes() } ?: ByteArray(0)
            if (code !in 200..299) throw Retry.HttpError(
                code, "HTTP $code: " + String(bytes).take(300), Retry.parseRetryAfter(c.getHeaderField("Retry-After")),
            )
            return bytes
        } finally {
            c.disconnect()
        }
    }
}

/**
 * Lists every photo in a connected Dropbox or OneDrive, keeps a preview and fingerprints of each, and deletes
 * on request (both services keep deleted files in their own trash for a while).
 */
class RemoteImporter(private val ctx: Context, private val cloud: RemoteCloud) {
    data class Entry(
        val key: String, val name: String, val folder: String, val size: Long, val modified: Long,
        val hash: String?, val thumb: String?, val dhash: Long?, val quality: Quality?, val isVideo: Boolean,
    )

    private val dir = File(ctx.filesDir, "remote_${cloud.name.lowercase()}").apply { mkdirs() }
    private val indexFile = File(dir, "index.json")

    fun reset() { dir.deleteRecursively(); dir.mkdirs() }

    /** Reads the whole library; previews are downloaded only for new or changed photos. Blocking. */
    fun sync(videos: Boolean, progress: (String, Int, Int) -> Unit): Int {
        val token = CloudAuth.token(ctx, cloud)
        progress("Listing photos in ${cloud.label}", 0, 0)
        val listed = if (cloud == RemoteCloud.DROPBOX) listDropbox(token, videos) else listOneDrive(token, videos)
        val old = load().associateBy { it.key }
        val out = ArrayList<Entry>()
        var fresh = 0
        listed.forEachIndexed { i, e ->
            if (i % 10 == 0) progress("Reading ${cloud.label} previews", i, listed.size)
            val prev = old[e.key]
            if (prev != null && prev.size == e.size && prev.modified == e.modified && prev.thumb != null) {
                out += prev
            } else {
                fresh++
                out += withPreview(e)
                if (fresh % 100 == 0) save(out + listed.drop(i + 1).mapNotNull { old[it.key] })
            }
        }
        // Remove previews of photos that are gone.
        val keep = out.mapNotNull { it.thumb }.toSet()
        dir.listFiles()?.filter { (it.name.endsWith(".jpg") || it.name.endsWith(".webp")) && it.path !in keep }?.forEach { it.delete() }
        save(out)
        return fresh
    }

    private fun withPreview(e: Entry): Entry {
        val bytes = runCatching { thumbnail(e) }.getOrNull() ?: return e
        val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return e
        return try {
            val f = File(dir, TakeoutImporter.idOf(e.key).toULong().toString(16) + ".webp")
            f.outputStream().use { bmp.compress(Bitmap.CompressFormat.WEBP_LOSSY, 80, it) }
            e.copy(thumb = f.path, dhash = Hashing.dHash(bmp), quality = Quality.of(bmp))
        } finally {
            bmp.recycle()
        }
    }

    private fun isMedia(name: String, videos: Boolean): Boolean {
        val ext = name.substringAfterLast('.', "").lowercase()
        return ext in IMAGE_EXT || (videos && ext in VIDEO_EXT)
    }

    private fun listDropbox(token: String, videos: Boolean): List<Entry> {
        val out = ArrayList<Entry>()
        val auth = mapOf("Authorization" to "Bearer $token", "Content-Type" to "application/json")
        var j = JSONObject(String(Http.request(
            "https://api.dropboxapi.com/2/files/list_folder", "POST",
            JSONObject().put("path", "").put("recursive", true).put("limit", 2000).toString().toByteArray(), auth,
        )))
        while (true) {
            val arr = j.getJSONArray("entries")
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                if (o.getString(".tag") != "file") continue
                val name = o.getString("name")
                if (!isMedia(name, videos)) continue
                val path = o.getString("path_display")
                out += Entry(
                    "dropbox:$path", name, path.substringBeforeLast('/').trimStart('/'), o.getLong("size"),
                    parseTime(o.optString("client_modified")), o.optString("content_hash").takeIf { it.isNotBlank() }?.let { "dbx:$it" },
                    null, null, null, name.substringAfterLast('.').lowercase() in VIDEO_EXT,
                )
            }
            if (!j.optBoolean("has_more")) break
            j = JSONObject(String(Http.request(
                "https://api.dropboxapi.com/2/files/list_folder/continue", "POST",
                JSONObject().put("cursor", j.getString("cursor")).toString().toByteArray(), auth,
            )))
        }
        return out
    }

    private fun listOneDrive(token: String, videos: Boolean): List<Entry> {
        val out = ArrayList<Entry>()
        val auth = mapOf("Authorization" to "Bearer $token")
        var next: String? = "https://graph.microsoft.com/v1.0/me/drive/root/delta" +
            "?\$select=id,name,size,file,folder,deleted,parentReference,lastModifiedDateTime,fileSystemInfo"
        while (next != null) {
            val j = JSONObject(String(Http.request(next, "GET", null, auth)))
            val arr = j.getJSONArray("value")
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                if (o.has("deleted") || !o.has("file")) continue
                val name = o.optString("name")
                if (!isMedia(name, videos)) continue
                val hashes = o.getJSONObject("file").optJSONObject("hashes")
                val hash = hashes?.optString("sha1Hash")?.takeIf { it.isNotBlank() }?.let { "sha1:$it" }
                    ?: hashes?.optString("quickXorHash")?.takeIf { it.isNotBlank() }?.let { "qx:$it" }
                val folder = o.optJSONObject("parentReference")?.optString("path")?.substringAfter("root:")?.trimStart('/') ?: ""
                val time = o.optJSONObject("fileSystemInfo")?.optString("lastModifiedDateTime") ?: o.optString("lastModifiedDateTime")
                out += Entry(
                    "onedrive:" + o.getString("id"), name, folder, o.optLong("size"), parseTime(time), hash,
                    null, null, null, name.substringAfterLast('.').lowercase() in VIDEO_EXT,
                )
            }
            next = j.optString("@odata.nextLink").takeIf { it.isNotBlank() }
        }
        return out
    }

    private fun thumbnail(e: Entry): ByteArray {
        val token = CloudAuth.token(ctx, cloud)
        return if (cloud == RemoteCloud.DROPBOX) {
            val arg = JSONObject()
                .put("resource", JSONObject().put(".tag", "path").put("path", e.key.removePrefix("dropbox:")))
                .put("format", "jpeg").put("size", "w256h256").put("mode", "bestfit")
            Http.request(
                "https://content.dropboxapi.com/2/files/get_thumbnail_v2", "POST", null,
                mapOf("Authorization" to "Bearer $token", "Dropbox-API-Arg" to asciiJson(arg.toString())),
            )
        } else {
            Http.request(
                "https://graph.microsoft.com/v1.0/me/drive/items/${e.key.removePrefix("onedrive:")}/thumbnails/0/medium/content",
                "GET", null, mapOf("Authorization" to "Bearer $token"),
            )
        }
    }

    /** Deletes in the cloud (to its trash). Returns the photos that were deleted. Blocking. */
    fun delete(photos: List<Photo>): List<Photo> {
        val token = CloudAuth.token(ctx, cloud)
        val done = photos.filter { p ->
            val key = p.remote ?: return@filter false
            runCatching {
                if (cloud == RemoteCloud.DROPBOX) Http.request(
                    "https://api.dropboxapi.com/2/files/delete_v2", "POST",
                    JSONObject().put("path", key.removePrefix("dropbox:")).toString().toByteArray(),
                    mapOf("Authorization" to "Bearer $token", "Content-Type" to "application/json"),
                ) else Http.request(
                    "https://graph.microsoft.com/v1.0/me/drive/items/${key.removePrefix("onedrive:")}", "DELETE", null,
                    mapOf("Authorization" to "Bearer $token"),
                )
            }.isSuccess
        }
        val gone = done.mapNotNull { it.remote }.toSet()
        save(load().filterNot { it.key in gone })
        return done
    }

    fun loadSaved(): List<Photo> = load().map { e ->
        Photo(
            id = TakeoutImporter.idOf(e.key), uri = e.thumb?.let { Uri.fromFile(File(it)) } ?: Uri.EMPTY, name = e.name,
            relativePath = "${cloud.label}/${e.folder}".trimEnd('/') + "/", size = e.size, width = 0, height = 0,
            dateTaken = e.modified, dateModified = e.modified, mimeType = if (e.isVideo) "video/*" else "image/*",
            ownerPackage = null, source = SourceDetector.detect(e.folder, e.name, null), isVideo = e.isVideo, remote = e.key,
        )
    }

    fun count(): Int = load().size

    fun fingerprints(): Fingerprints {
        val byId = load().associateBy { TakeoutImporter.idOf(it.key) }
        return object : Fingerprints {
            override fun sha(p: Photo) = byId[p.id]?.hash
            override fun dhash(p: Photo) = byId[p.id]?.dhash
            override fun quality(p: Photo) = byId[p.id]?.quality
            override fun mini(p: Photo) = Hashing.miniFromFile(byId[p.id]?.thumb)
        }
    }

    private fun load(): List<Entry> = try {
        val arr = JSONArray(indexFile.readText())
        List(arr.length()) { i ->
            val o = arr.getJSONObject(i)
            Entry(
                o.getString("k"), o.getString("n"), o.optString("f"), o.getLong("s"), o.getLong("m"),
                o.optString("h").takeIf { it.isNotBlank() }, o.optString("t").takeIf { it.isNotBlank() },
                if (o.has("d")) o.getLong("d") else null,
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
                put("k", e.key); put("n", e.name); put("f", e.folder); put("s", e.size); put("m", e.modified)
                put("h", e.hash ?: ""); put("t", e.thumb ?: ""); e.dhash?.let { put("d", it) }
                e.quality?.let { put("qb", it.brightness.toDouble()); put("qs", it.sharpness.toDouble()) }
                put("v", e.isVideo)
            })
        }
        val tmp = File(indexFile.path + ".tmp")
        tmp.writeText(arr.toString())
        tmp.renameTo(indexFile)
    }

    private companion object {
        val IMAGE_EXT = setOf("jpg", "jpeg", "png", "heic", "heif", "webp", "gif", "bmp", "dng")
        val VIDEO_EXT = setOf("mp4", "mov", "3gp", "mkv", "webm", "m4v")

        fun parseTime(s: String?): Long = runCatching { java.time.Instant.parse(s).toEpochMilli() }.getOrDefault(0L)

        /** Dropbox-API-Arg must be ASCII: escape anything else as \uXXXX. */
        fun asciiJson(s: String): String = buildString {
            for (ch in s) if (ch.code < 128) append(ch) else append("\\u%04x".format(ch.code))
        }
    }
}
