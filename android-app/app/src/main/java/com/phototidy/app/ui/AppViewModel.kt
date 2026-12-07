package com.phototidy.app.ui

import android.Manifest
import android.app.Application
import android.app.PendingIntent
import android.content.Context
import android.provider.OpenableColumns
import com.phototidy.app.ScanService
import com.phototidy.app.WeeklyScanWorker
import com.phototidy.app.MonthlyReminderWorker
import com.phototidy.app.data.SpaceStats
import com.phototidy.app.data.CloudAuth
import com.phototidy.app.data.FamilyShare
import com.phototidy.app.data.FolderLibrary
import com.phototidy.app.data.RemoteCloud
import com.phototidy.app.data.RemoteImporter
import com.phototidy.app.data.FeatureStore
import com.phototidy.app.data.Features
import com.phototidy.app.data.Library
import com.phototidy.app.data.LibraryResult
import com.phototidy.app.data.ScanEngine
import com.phototidy.app.data.ScanProgress
import com.phototidy.app.data.TakeoutImporter
import com.phototidy.app.data.PickerImporter
import com.phototidy.app.data.TakeoutPlan
import com.phototidy.app.data.TakeoutState
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.phototidy.app.data.DuplicateGroup
import com.phototidy.app.data.MediaActions
import com.phototidy.app.data.Nano
import com.phototidy.app.data.SmartAlbum
import com.phototidy.app.data.Photo
import com.phototidy.app.data.PhotoSource
import com.phototidy.app.data.Strictness
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed interface Screen {
    data object Home : Screen
    data object Duplicates : Screen
    data class Group(val groupId: Long) : Screen
    data class Source(val source: PhotoSource) : Screen
    /** Full-size view of [photo]; swiping moves through [list] (the photos of the screen it was opened from). */
    data class Viewer(val photo: Photo, val list: List<Photo> = listOf(photo)) : Screen
    data object Settings : Screen
    data object Storage : Screen
    data class Suggestions(val kind: Suggestion) : Screen
    data class Smart(val album: SmartAlbum) : Screen
    data class Search(val query: String) : Screen
    data object Family : Screen
}

/** Groups of photos the app suggests clearing (each can be switched off in Settings). */
enum class Suggestion(val label: String, val description: String) {
    BLURRY("Blurry photos", "Shots that look out of focus or shaky."),
    DARK("Very dark photos", "Shots that came out almost black."),
    OLD_SCREENSHOTS("Old screenshots", "Screenshots you probably don't need any more."),
    WHATSAPP("WhatsApp forwards & memes", "Images you received on WhatsApp: forwards, memes, greetings."),
}

enum class Access { NONE, PARTIAL, FULL }

data class UiState(
    val access: Access = Access.NONE,
    val library: Library = Library.GOOGLE_PHOTOS,
    val progress: ScanProgress = ScanProgress(),
    val results: Map<Library, LibraryResult> = emptyMap(),
    val features: Features = Features(),
    val takeoutFiles: List<Pair<Uri, String>> = emptyList(),
    val takeoutRead: Int = 0,
    val takeoutLeft: Int = -1,
    val pickedCount: Int = 0,
    val pickerBusy: Boolean = false,
    val cloudDeleted: Set<String> = emptySet(),
    val message: String? = null,
    /** Signed-in Google account (email), kept only on this phone. */
    val account: String? = null,
    val accountName: String? = null,
    val signInSkipped: Boolean = false,
    val signInError: String? = null,
    val stack: List<Screen> = listOf(Screen.Home),
    /** Gemini Nano on this phone (only checked while smart features are on). */
    val nano: Nano.Status = Nano.Status.CHECKING,
    /** Photo descriptions written by Gemini Nano, by photo id. */
    val descriptions: Map<Long, String> = emptyMap(),
    val describing: Long? = null,
    /** Space freed with Photo Tidy so far. */
    val stats: SpaceStats = SpaceStats(),
    /** Folders and files picked for "Other clouds". */
    val folders: List<FolderLibrary.Entry> = emptyList(),
    /** Dropbox / OneDrive signed in on this phone. */
    val connected: Set<RemoteCloud> = emptySet(),
    /** Photos on this phone (or the current library) that match a family list someone shared. */
    val familyMatches: List<Photo> = emptyList(),
    val familyBusy: String? = null,
) {
    /** Moving into folders works only for this phone's own photos. */
    val canMove: Boolean get() = library == Library.DEVICE
    val screen: Screen get() = stack.last()
    val isCloud: Boolean get() = library == Library.GOOGLE_PHOTOS
    val scanning: Boolean get() = progress.running
    val scanningThis: Boolean get() = progress.running && progress.library == library
    val result: LibraryResult? get() = results[library]
    val scanned: Boolean get() = result != null
    val photos: List<Photo> get() = result?.photos.orEmpty()
    val groups: List<DuplicateGroup> get() = result?.groups.orEmpty()
    val bySource: Map<PhotoSource, List<Photo>> get() = photos.groupBy { it.source }
    val strictness: Strictness get() = features.strictness

    /** Smart albums (People, Pets, Food, Nature, Documents) from on-phone AI; empty when switched off. */
    val smartAlbums: Map<SmartAlbum, List<Photo>> get() {
        val r = result ?: return emptyMap()
        if (!features.smartAi || r.smart.isEmpty()) return emptyMap()
        val out = r.photos.mapNotNull { p -> r.smart[p.id]?.album?.let { it to p } }.groupBy({ it.first }, { it.second })
        return SmartAlbum.entries.mapNotNull { a -> out[a]?.let { a to it } }.toMap()
    }

    /** Photos whose labels, text, Gemini Nano description or file name match [query]. */
    fun search(query: String): List<Photo> {
        val q = query.trim()
        val r = result ?: return emptyList()
        if (q.isEmpty()) return emptyList()
        return r.photos.filter { p ->
            r.smart[p.id]?.matches(q) == true || descriptions[p.id]?.contains(q, ignoreCase = true) == true ||
                p.name.contains(q, ignoreCase = true)
        }
    }

    /** Suggested photos to clear, by kind; only kinds switched on in Settings. */
    val suggestions: Map<Suggestion, List<Photo>> get() {
        val f = features
        val r = result ?: return emptyMap()
        if (!f.suggestions) return emptyMap()
        val pool = r.photos.filter { !it.isVideo && it.source != PhotoSource.TO_DELETE && (it.deleteKey == null || it.deleteKey !in cloudDeleted) }
        val out = LinkedHashMap<Suggestion, List<Photo>>()
        if (f.blurryDark) {
            out[Suggestion.BLURRY] = pool.filter { p -> r.quality[p.id]?.let { it.isBlurry && !it.isDark } == true }
            out[Suggestion.DARK] = pool.filter { p -> r.quality[p.id]?.isDark == true }
        }
        if (f.oldScreenshots) {
            val cutoff = System.currentTimeMillis() - f.screenshotDays * 86_400_000L
            out[Suggestion.OLD_SCREENSHOTS] = pool.filter { it.source == PhotoSource.SCREENSHOT && it.dateTaken in 1 until cutoff }
        }
        if (f.whatsappForwards) {
            out[Suggestion.WHATSAPP] = pool.filter {
                it.source == PhotoSource.WHATSAPP && !it.relativePath.contains("sent", ignoreCase = true)
            }
        }
        return out.filterValues { it.isNotEmpty() }
    }
}

/** A system dialog Android must show (trash or edit permission). [launched] stops it showing twice after rotation. */
class SystemRequest(val intent: PendingIntent, val onAllowed: suspend () -> Unit) {
    var launched = false
}

class AppViewModel(app: Application) : AndroidViewModel(app) {
    private val ctx: Application get() = getApplication()
    private val resolver = app.contentResolver

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state

    private val _request = MutableStateFlow<SystemRequest?>(null)
    val request: StateFlow<SystemRequest?> = _request

    /** Remaining batches of a big action (Android dialogs are limited in size, so large jobs go in chunks). */
    private var queued: ArrayDeque<SystemRequest> = ArrayDeque()

    init {
        val prefs = app.getSharedPreferences("ui", Context.MODE_PRIVATE)
        val lib = runCatching { Library.valueOf(prefs.getString("library", Library.GOOGLE_PHOTOS.name)!!) }
            .getOrDefault(Library.GOOGLE_PHOTOS)
        _state.update {
            it.copy(
                features = FeatureStore.load(app),
                account = app.getSharedPreferences("account", Context.MODE_PRIVATE).getString("email", null),
                accountName = app.getSharedPreferences("account", Context.MODE_PRIVATE).getString("name", null),
                library = lib,
                takeoutFiles = TakeoutState.files(app).map { u -> u to displayName(u) },
                cloudDeleted = TakeoutState.deleted(app),
                stats = SpaceStats.load(app),
                folders = FolderLibrary.entries(app),
                connected = RemoteCloud.entries.filter { c -> CloudAuth.connected(app, c) }.toSet(),
                takeoutLeft = TakeoutState.left(app),
            )
        }
        viewModelScope.launch { ScanEngine.progress.collect { p -> _state.update { it.copy(progress = p) } } }
        viewModelScope.launch {
            ScanEngine.results.collect { r ->
                _state.update { it.copy(results = r) }
            }
        }
        viewModelScope.launch {
            ScanEngine.progress.collect { p ->
                if (!p.running) {
                    val read = withContext(Dispatchers.IO) { TakeoutImporter(app).readCount() }
                    val picked = withContext(Dispatchers.IO) { PickerImporter(app).count() }
                    _state.update { it.copy(takeoutRead = read, pickedCount = picked, takeoutLeft = TakeoutState.left(app)) }
                }
            }
        }
        if (_state.value.features.smartAi) checkNano()
        // Show what was read from Google Photos before, without asking again.
        if (ScanEngine.results.value[Library.GOOGLE_PHOTOS] == null && !ScanEngine.progress.value.running) {
            viewModelScope.launch(Dispatchers.IO) {
                if (TakeoutImporter(app).readCount() + PickerImporter(app).count() > 0) ScanEngine.regroupTakeout(app)
            }
        }
    }

    // ---------- permission ----------
    fun refreshAccess() {
        fun granted(p: String) = ContextCompat.checkSelfPermission(ctx, p) == PackageManager.PERMISSION_GRANTED
        val access = when {
            Build.VERSION.SDK_INT >= 33 && granted(Manifest.permission.READ_MEDIA_IMAGES) -> Access.FULL
            Build.VERSION.SDK_INT < 33 && granted(Manifest.permission.READ_EXTERNAL_STORAGE) -> Access.FULL
            Build.VERSION.SDK_INT >= 34 && granted(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED) -> Access.PARTIAL
            else -> Access.NONE
        }
        _state.update { it.copy(access = access) }
        // Scanned before? Refresh this phone's results on open (fast: fingerprints are cached), so people
        // don't have to press "Scan" every time they come back.
        val prefs = ctx.getSharedPreferences("ui", Context.MODE_PRIVATE)
        if (access != Access.NONE && prefs.getBoolean("deviceScanned", false) &&
            ScanEngine.results.value[Library.DEVICE] == null && !ScanEngine.progress.value.running && !autoScanned
        ) {
            autoScanned = true
            ScanService.start(ctx, Library.DEVICE, null)
        }
    }
    private var autoScanned = false

    // ---------- sign-in ----------
    fun signedIn(email: String, name: String?) {
        ctx.getSharedPreferences("account", Context.MODE_PRIVATE).edit().putString("email", email).putString("name", name).apply()
        _state.update { it.copy(account = email, accountName = name, signInError = null) }
    }
    fun signInFailed(msg: String) = _state.update { it.copy(signInError = msg) }
    fun skipSignIn() = _state.update { it.copy(signInSkipped = true) }
    fun signOut() {
        ctx.getSharedPreferences("account", Context.MODE_PRIVATE).edit().clear().apply()
        _state.update { it.copy(account = null, accountName = null, signInSkipped = false, stack = listOf(Screen.Home)) }
    }

    // ---------- navigation ----------
    fun open(s: Screen) = _state.update { it.copy(stack = it.stack + s) }

    /** Swiping in the viewer: show another photo of the same list without adding to the back stack. */
    fun viewerShows(p: Photo) = _state.update { st ->
        val top = st.screen as? Screen.Viewer ?: return@update st
        st.copy(stack = st.stack.dropLast(1) + top.copy(photo = p))
    }
    fun back(): Boolean {
        if (_state.value.stack.size <= 1) return false
        _state.update { it.copy(stack = it.stack.dropLast(1)) }
        return true
    }
    fun clearMessage() = _state.update { it.copy(message = null) }
    fun setStrictness(s: Strictness) = updateFeatures { it.copy(strictness = s) }

    fun updateFeatures(change: (Features) -> Features) {
        val old = _state.value.features
        val new = change(old)
        FeatureStore.save(ctx, new)
        _state.update { it.copy(features = new) }
        if (new.weeklyScan != old.weeklyScan) WeeklyScanWorker.schedule(ctx, new.weeklyScan)
        if (new.smartAi && !old.smartAi) checkNano()
        if (new.monthlyReminder != old.monthlyReminder) MonthlyReminderWorker.schedule(ctx, new.monthlyReminder)
    }

    // ---------- Gemini Nano (on-phone) ----------
    fun checkNano() {
        viewModelScope.launch {
            val s = withContext(Dispatchers.IO) { Nano.status(ctx) }
            _state.update { it.copy(nano = s) }
        }
    }

    fun downloadNano() {
        _state.update { it.copy(nano = Nano.Status.DOWNLOADING) }
        Nano.download(ctx) { ok ->
            if (ok) checkNano()
            else _state.update { it.copy(nano = Nano.Status.DOWNLOADABLE, message = "Gemini Nano couldn't be downloaded. Try again on Wi-Fi.") }
        }
    }

    fun describe(p: Photo) {
        if (_state.value.describing != null) return
        _state.update { it.copy(describing = p.id) }
        viewModelScope.launch {
            val text = withContext(Dispatchers.IO) { runCatching { Nano.describe(ctx, p) }.getOrNull() }
            _state.update {
                if (text.isNullOrBlank()) it.copy(describing = null, message = "Gemini Nano couldn't describe this photo.")
                else it.copy(describing = null, descriptions = it.descriptions + (p.id to text.trim()))
            }
        }
    }
    fun setLibrary(l: Library) {
        ctx.getSharedPreferences("ui", Context.MODE_PRIVATE).edit().putString("library", l.name).apply()
        _state.update { it.copy(library = l, stack = listOf(Screen.Home)) }
    }

    // ---------- scanning (runs in the background service) ----------
    /** Scans the library on screen. */
    fun scanCurrent() = when (_state.value.library) {
        Library.DEVICE -> scan()
        Library.GOOGLE_PHOTOS -> regroupTakeout()
        Library.CLOUDS -> startScan(Library.CLOUDS, null)
        Library.ALL -> startScan(Library.ALL, null)
    }

    // ---------- other clouds ----------
    fun addFolders(uris: List<Uri>, folder: Boolean) {
        FolderLibrary.add(ctx, uris, folder)
        _state.update { it.copy(folders = FolderLibrary.entries(ctx)) }
    }
    fun removeFolder(e: FolderLibrary.Entry) {
        FolderLibrary.remove(ctx, e)
        _state.update { it.copy(folders = FolderLibrary.entries(ctx)) }
    }
    /** Address of the cloud's sign-in page; the Activity opens it in the browser. */
    fun connectUrl(c: RemoteCloud): String = CloudAuth.start(ctx, c)
    fun cloudReturned(uri: Uri) {
        viewModelScope.launch {
            val r = withContext(Dispatchers.IO) { runCatching { CloudAuth.complete(ctx, uri) } }
            r.onSuccess { c ->
                _state.update { it.copy(connected = it.connected + c, message = "${c.label} connected. Scanning it now.", library = Library.CLOUDS, stack = listOf(Screen.Home)) }
                ctx.getSharedPreferences("ui", Context.MODE_PRIVATE).edit().putString("library", Library.CLOUDS.name).apply()
                startScan(Library.CLOUDS, null)
            }.onFailure { e -> _state.update { it.copy(message = "Couldn't connect: ${e.message}") } }
        }
    }
    fun disconnect(c: RemoteCloud) {
        viewModelScope.launch(Dispatchers.IO) { CloudAuth.disconnect(ctx, c) }
        _state.update { it.copy(connected = it.connected - c, message = "${c.label} disconnected. Its previews were removed from this phone.") }
    }

    // ---------- family cleanup ----------
    /** Builds the family list from the given photos and hands the file to [share]. */
    fun shareFamilyList(photos: List<Photo>, share: (java.io.File) -> Unit) {
        _state.update { it.copy(familyBusy = "Preparing the list…") }
        viewModelScope.launch {
            val f = withContext(Dispatchers.IO) { runCatching { FamilyShare.export(ctx, photos) } }
            _state.update { it.copy(familyBusy = null) }
            f.onSuccess(share).onFailure { e -> _state.update { it.copy(message = "Couldn't make the list: ${e.message}") } }
        }
    }
    fun openFamilyList(uri: Uri) {
        val photos = _state.value.photos
        if (photos.isEmpty()) {
            _state.update { it.copy(message = "Scan this library first, then open the family list again.") }
            return
        }
        _state.update { it.copy(familyBusy = "Looking for the shared forwards…", stack = it.stack + Screen.Family) }
        viewModelScope.launch {
            val r = withContext(Dispatchers.IO) {
                runCatching { FamilyShare.match(ctx, FamilyShare.read(ctx, uri), photos) { d, t -> _state.update { it.copy(familyBusy = "Looking for the shared forwards… $d of $t") } } }
            }
            r.onSuccess { m -> _state.update { it.copy(familyBusy = null, familyMatches = m) } }
                .onFailure { e -> _state.update { it.copy(familyBusy = null, message = "Couldn't read the list: ${e.message}") } }
        }
    }

    fun scan() {
        ctx.getSharedPreferences("ui", Context.MODE_PRIVATE).edit().putBoolean("deviceScanned", true).apply()
        startScan(Library.DEVICE, null)
    }

    /** Google Photos: read the next part of the Takeout export, then group everything read so far. */
    fun scanTakeout(plan: TakeoutPlan) = startScan(Library.GOOGLE_PHOTOS, plan)

    /** Google Photos: group again what was already read (e.g. after changing strictness). */
    fun regroupTakeout() = startScan(Library.GOOGLE_PHOTOS, null)

    private fun startScan(lib: Library, plan: TakeoutPlan?) {
        if (_state.value.scanning) {
            _state.update { it.copy(message = "A scan is already running.") }
            return
        }
        ScanService.start(ctx, lib, plan)
    }

    fun setTakeoutFiles(uris: List<Uri>) {
        TakeoutState.setFiles(ctx, uris)
        _state.update { it.copy(takeoutFiles = uris.map { u -> u to displayName(u) }, takeoutLeft = -1) }
    }

    fun resetTakeout() {
        if (_state.value.scanning) return
        viewModelScope.launch(Dispatchers.IO) {
            TakeoutState.reset(ctx)
            ScanEngine.regroupTakeout(ctx)
            _state.update { it.copy(cloudDeleted = emptySet(), takeoutRead = 0, takeoutLeft = -1, message = "Cleared. Start reading again from the newest photos.") }
        }
    }

    // ---------- Google Photos picker ----------
    fun pickerStarting(busy: Boolean) = _state.update { it.copy(pickerBusy = busy) }
    fun pickerFailed(msg: String) = _state.update { it.copy(pickerBusy = false, message = msg) }

    /** Called once Google's picker is open: reads the picks in the background when the person is done. */
    fun pickerOpened(token: String, sessionId: String) {
        _state.update { it.copy(pickerBusy = false) }
        startScan(Library.GOOGLE_PHOTOS, TakeoutPlan.Picker(token, sessionId))
    }

    fun forgetPicked() {
        if (_state.value.scanning) return
        viewModelScope.launch(Dispatchers.IO) {
            PickerImporter(ctx).reset()
            ScanEngine.regroupTakeout(ctx)
            _state.update { it.copy(pickedCount = 0) }
        }
    }

    fun toggleCloudDeleted(p: Photo) {
        val url = p.deleteKey ?: return
        val nowDeleted = url !in _state.value.cloudDeleted
        val s = _state.value.cloudDeleted.let { if (nowDeleted) it + url else it - url }
        TakeoutState.setDeleted(ctx, s)
        val stats = SpaceStats.add(ctx, if (nowDeleted) p.size else -p.size, if (nowDeleted) 1 else -1)
        _state.update { it.copy(cloudDeleted = s, stats = stats) }
    }

    private fun displayName(u: Uri): String = try {
        resolver.query(u, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
            if (it.moveToFirst()) it.getString(0) else null
        } ?: u.lastPathSegment ?: "file"
    } catch (e: Exception) {
        u.lastPathSegment ?: "file"
    }

    // ---------- actions ----------
    /** Move to the phone's trash. Android asks "Allow Photo Tidy to move N items to trash?". */
    fun trash(all: List<Photo>) {
        val docs = all.filter { it.isDocument }
        val remote = all.filter { it.isRemote }
        val photos = all.filter { it.isDevice }
        val gp = all.count { it.isCloud }
        if (docs.isNotEmpty() || remote.isNotEmpty()) {
            viewModelScope.launch {
                val gone = withContext(Dispatchers.IO) {
                    val d = FolderLibrary.delete(ctx, docs).first
                    val r = RemoteCloud.entries.flatMap { c ->
                        val mine = remote.filter { it.remote?.startsWith(c.name.lowercase() + ":") == true }
                        if (mine.isEmpty()) emptyList() else runCatching { RemoteImporter(ctx, c).delete(mine) }.getOrDefault(emptyList())
                    }
                    d + r
                }
                val stats = SpaceStats.add(ctx, gone.sumOf { it.size }, gone.size)
                val ids = gone.map { it.id }.toSet()
                Library.entries.forEach { ScanEngine.forget(it, ids) }
                val failed = docs.size + remote.size - gone.size
                _state.update {
                    it.copy(stats = stats, familyMatches = it.familyMatches.filter { p -> p.id !in ids }, message =
                        "Deleted ${gone.size} from your clouds (most keep them in their own trash for a while)." +
                            (if (failed > 0) " $failed couldn't be deleted there." else "") +
                            (if (gp > 0) " $gp Google Photos copies must be deleted in Google Photos." else ""))
                }
            }
        }
        if (photos.isEmpty()) return
        var count = 0
        val sizes = photos.associate { it.uri to it.size }
        startBatches(photos.map { it.uri }) { chunk ->
            SystemRequest(MediaActions.trashRequest(resolver, chunk)) {
                count += chunk.size
                val stats = SpaceStats.add(ctx, chunk.sumOf { sizes[it] ?: 0L }, chunk.size)
                _state.update { it.copy(stats = stats) }
            }
        }
        afterBatches = {
            scanAfter(
                if (count == 0) "Nothing was deleted."
                else "Moved $count photo(s) to the phone's trash. You can restore them from there for about 30 days."
            )
        }
    }

    /** Move into a folder. Android first asks "Allow Photo Tidy to modify N items?". */
    fun moveTo(photos: List<Photo>, relativePath: String) {
        var moved = 0
        var failed = 0
        startBatches(photos.map { it.uri }) { chunk ->
            SystemRequest(MediaActions.writeRequest(resolver, chunk)) {
                val r = withContext(Dispatchers.IO) { MediaActions.move(resolver, chunk, relativePath) }
                moved += r.moved; failed += r.failed
            }
        }
        afterBatches = {
            val folder = relativePath.trimEnd('/')
            if (moved == 0 && failed == 0) scanAfter("Nothing was moved.")
            else scanAfter("Moved $moved photo(s) to \"$folder\"." + if (failed > 0) " $failed could not be moved." else "")
        }
    }

    private var afterBatches: (() -> Unit)? = null

    private fun startBatches(uris: List<Uri>, make: (List<Uri>) -> SystemRequest) {
        if (uris.isEmpty()) return
        queued = ArrayDeque(uris.chunked(BATCH).map(make))
        _request.value = queued.removeFirst()
    }

    /** Called by the Activity when the system dialog closes. */
    fun onSystemResult(allowed: Boolean) {
        val req = _request.value ?: return
        _request.value = null
        if (!allowed) {
            queued.clear()
            afterBatches?.invoke()
            afterBatches = null
            return
        }
        viewModelScope.launch {
            req.onAllowed()
            if (queued.isNotEmpty()) {
                _request.value = queued.removeFirst()
            } else {
                afterBatches?.invoke()
                afterBatches = null
            }
        }
    }

    private fun scanAfter(msg: String) {
        _state.update { it.copy(message = msg, familyMatches = it.familyMatches.filter { p -> !p.isDevice }) }
        when (_state.value.library) {
            Library.DEVICE -> scan()
            Library.ALL -> startScan(Library.ALL, null)
            else -> {}
        }
    }


    private companion object { const val BATCH = 300 }
}
