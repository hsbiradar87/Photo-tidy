package com.phototidy.app.ui

import android.Manifest
import android.app.Application
import android.app.PendingIntent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.phototidy.app.data.DuplicateFinder
import com.phototidy.app.data.DuplicateGroup
import com.phototidy.app.data.HashCache
import com.phototidy.app.data.MediaActions
import com.phototidy.app.data.MediaScanner
import com.phototidy.app.data.Photo
import com.phototidy.app.data.PhotoSource
import com.phototidy.app.data.Strictness
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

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
    val scanning: Boolean = false,
    val phase: String = "",
    val done: Int = 0,
    val total: Int = 0,
    val scanned: Boolean = false,
    val photos: List<Photo> = emptyList(),
    val groups: List<DuplicateGroup> = emptyList(),
    val strictness: Strictness = Strictness.NORMAL,
    val message: String? = null,
    val stack: List<Screen> = listOf(Screen.Home),
) {
    val screen: Screen get() = stack.last()
    val bySource: Map<PhotoSource, List<Photo>> get() = photos.groupBy { it.source }
}

/** A system dialog Android must show (trash or edit permission). [launched] stops it showing twice after rotation. */
class SystemRequest(val intent: PendingIntent, val onAllowed: suspend () -> Unit) {
    var launched = false
}

class AppViewModel(app: Application) : AndroidViewModel(app) {
    private val resolver = app.contentResolver
    private val cache = HashCache(File(app.filesDir, "hashes.bin"))

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state

    private val _request = MutableStateFlow<SystemRequest?>(null)
    val request: StateFlow<SystemRequest?> = _request

    /** Remaining batches of a big action (Android dialogs are limited in size, so large jobs go in chunks). */
    private var queued: ArrayDeque<SystemRequest> = ArrayDeque()

    // ---------- permission ----------
    fun refreshAccess() {
        val ctx = getApplication<Application>()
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

    // ---------- scanning ----------
    fun scan() {
        if (_state.value.scanning) return
        _state.update { it.copy(scanning = true, phase = "Reading photo list", done = 0, total = 0) }
        viewModelScope.launch {
            try {
                val (photos, groups) = withContext(Dispatchers.IO) {
                    cache.load()
                    val photos = MediaScanner.loadPhotos(resolver)
                    val groups = DuplicateFinder(resolver, cache).find(photos, _state.value.strictness) { phase, d, t ->
                        _state.update { it.copy(phase = phase, done = d, total = t) }
                    }
                    photos to groups
                }
                _state.update { it.copy(photos = photos, groups = groups, scanned = true) }
            } catch (e: Exception) {
                _state.update { it.copy(message = "Scan failed: ${e.message}") }
            } finally {
                _state.update { it.copy(scanning = false) }
            }
        }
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
