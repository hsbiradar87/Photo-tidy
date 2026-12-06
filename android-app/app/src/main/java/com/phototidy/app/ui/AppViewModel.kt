package com.phototidy.app.ui

import android.Manifest
import android.app.Application
import android.app.PendingIntent
import android.content.Context
import android.provider.OpenableColumns
import com.phototidy.app.ScanService
import com.phototidy.app.data.Library
import com.phototidy.app.data.LibraryResult
import com.phototidy.app.data.ScanEngine
import com.phototidy.app.data.ScanProgress
import com.phototidy.app.data.TakeoutImporter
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
    data class Viewer(val photo: Photo) : Screen
}

enum class Access { NONE, PARTIAL, FULL }

data class UiState(
    val access: Access = Access.NONE,
    val library: Library = Library.GOOGLE_PHOTOS,
    val progress: ScanProgress = ScanProgress(),
    val results: Map<Library, LibraryResult> = emptyMap(),
    val strictness: Strictness = Strictness.NORMAL,
    val takeoutFiles: List<Pair<Uri, String>> = emptyList(),
    val takeoutRead: Int = 0,
    val takeoutLeft: Int = -1,
    val cloudDeleted: Set<String> = emptySet(),
    val message: String? = null,
    val stack: List<Screen> = listOf(Screen.Home),
) {
    val screen: Screen get() = stack.last()
    val isCloud: Boolean get() = library == Library.GOOGLE_PHOTOS
    val scanning: Boolean get() = progress.running
    val scanningThis: Boolean get() = progress.running && progress.library == library
    val result: LibraryResult? get() = results[library]
    val scanned: Boolean get() = result != null
    val photos: List<Photo> get() = result?.photos.orEmpty()
    val groups: List<DuplicateGroup> get() = result?.groups.orEmpty()
    val bySource: Map<PhotoSource, List<Photo>> get() = photos.groupBy { it.source }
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
                library = lib,
                takeoutFiles = TakeoutState.files(app).map { u -> u to displayName(u) },
                cloudDeleted = TakeoutState.deleted(app),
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
                    _state.update { it.copy(takeoutRead = read, takeoutLeft = TakeoutState.left(app)) }
                }
            }
        }
        // Show what was read from Google Photos before, without asking again.
        if (ScanEngine.results.value[Library.GOOGLE_PHOTOS] == null && !ScanEngine.progress.value.running) {
            viewModelScope.launch(Dispatchers.IO) {
                if (TakeoutImporter(app).readCount() > 0) ScanEngine.regroupTakeout(app, _state.value.strictness)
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
    }

    // ---------- navigation ----------
    fun open(s: Screen) = _state.update { it.copy(stack = it.stack + s) }
    fun back(): Boolean {
        if (_state.value.stack.size <= 1) return false
        _state.update { it.copy(stack = it.stack.dropLast(1)) }
        return true
    }
    fun clearMessage() = _state.update { it.copy(message = null) }
    fun setStrictness(s: Strictness) = _state.update { it.copy(strictness = s) }
    fun setLibrary(l: Library) {
        ctx.getSharedPreferences("ui", Context.MODE_PRIVATE).edit().putString("library", l.name).apply()
        _state.update { it.copy(library = l, stack = listOf(Screen.Home)) }
    }

    // ---------- scanning (runs in the background service) ----------
    fun scan() = startScan(Library.DEVICE, null)

    /** Google Photos: read the next part of the Takeout export, then group everything read so far. */
    fun scanTakeout(plan: TakeoutPlan) = startScan(Library.GOOGLE_PHOTOS, plan)

    /** Google Photos: group again what was already read (e.g. after changing strictness). */
    fun regroupTakeout() = startScan(Library.GOOGLE_PHOTOS, null)

    private fun startScan(lib: Library, plan: TakeoutPlan?) {
        if (_state.value.scanning) {
            _state.update { it.copy(message = "A scan is already running.") }
            return
        }
        ScanService.start(ctx, lib, _state.value.strictness, plan)
    }

    fun setTakeoutFiles(uris: List<Uri>) {
        TakeoutState.setFiles(ctx, uris)
        _state.update { it.copy(takeoutFiles = uris.map { u -> u to displayName(u) }, takeoutLeft = -1) }
    }

    fun resetTakeout() {
        if (_state.value.scanning) return
        viewModelScope.launch(Dispatchers.IO) {
            TakeoutState.reset(ctx)
            ScanEngine.regroupTakeout(ctx, _state.value.strictness)
            _state.update { it.copy(cloudDeleted = emptySet(), takeoutRead = 0, takeoutLeft = -1, message = "Cleared. Start reading again from the newest photos.") }
        }
    }

    fun toggleCloudDeleted(p: Photo) {
        val url = p.webUrl ?: return
        val s = _state.value.cloudDeleted.let { if (url in it) it - url else it + url }
        TakeoutState.setDeleted(ctx, s)
        _state.update { it.copy(cloudDeleted = s) }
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
    fun trash(photos: List<Photo>) {
        var count = 0
        startBatches(photos.map { it.uri }) { chunk ->
            SystemRequest(MediaActions.trashRequest(resolver, chunk)) { count += chunk.size }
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
        _state.update { it.copy(message = msg) }
        scan()
    }


    private companion object { const val BATCH = 300 }
}
