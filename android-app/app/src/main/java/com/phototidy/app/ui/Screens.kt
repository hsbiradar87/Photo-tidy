@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)

package com.phototidy.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Switch
import androidx.compose.material3.Surface
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.phototidy.app.data.DuplicateGroup
import com.phototidy.app.data.DuplicateKind
import com.phototidy.app.data.Photo
import com.phototidy.app.data.TakeoutPlan
import com.phototidy.app.data.Library
import com.phototidy.app.data.Nano
import com.phototidy.app.data.SmartAlbum
import com.phototidy.app.data.RemoteCloud
import com.phototidy.app.data.Features
import com.phototidy.app.data.PhotoSource
import com.phototidy.app.data.Strictness

private val Green = Color(0xFF2E7D32)
private val Danger = Color(0xFFC62828)

/** A pending "are you sure?" question inside the app, shown before Android's own dialog. */
private data class Confirm(val title: String, val text: String, val button: String, val danger: Boolean, val action: () -> Unit)

@Composable
fun PhotoTidyApp(
    vm: AppViewModel,
    onAskPermission: () -> Unit,
    onPickTakeout: () -> Unit,
    onPickPhotos: () -> Unit,
    onSignIn: () -> Unit,
    onSignOut: () -> Unit,
    actions: AppActions = AppActions(),
) {
    val state by vm.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    var confirm by remember { mutableStateOf<Confirm?>(null) }
    val ask: (Confirm) -> Unit = { confirm = it }

    LaunchedEffect(state.message) {
        state.message?.let { snackbar.showSnackbar(it); vm.clearMessage() }
    }

    MaterialTheme(
        colorScheme = lightColorScheme(
            primary = Green,
            secondaryContainer = Color(0xFFC8E6C9),
            onSecondaryContainer = Color(0xFF1B5E20),
            surface = Color(0xFFFAFAFA),
            background = Color(0xFFFAFAFA),
            surfaceVariant = Color(0xFFEEF2EE),
        ),
    ) {
        if (state.account == null && !state.signInSkipped) {
            SignInScreen(state, onSignIn) { vm.skipSignIn() }
            return@MaterialTheme
        }
        val screen = state.screen
        // Each screen keeps its scroll position, selections and typed text while you look at a photo and come back.
        val saved = rememberSaveableStateHolder()
        Scaffold(
            snackbarHost = { SnackbarHost(snackbar) },
            topBar = {
                TopAppBar(
                    title = { Text(titleFor(screen, state)) },
                    navigationIcon = {
                        if (state.stack.size > 1) IconButton(onClick = { vm.back() }) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                        }
                    },
                    actions = {
                        if (screen != Screen.Settings) IconButton(onClick = { vm.open(Screen.Settings) }) {
                            Icon(Icons.Filled.Settings, contentDescription = "Settings")
                        }
                        if (state.scanned && !state.scanning && (!state.isCloud || state.takeoutRead > 0)) IconButton(
                            onClick = { vm.scanCurrent() },
                        ) {
                            Icon(Icons.Filled.Refresh, contentDescription = "Scan again")
                        }
                    },
                )
            },
        ) { pad ->
            Box(Modifier.padding(pad).fillMaxSize()) {
                saved.SaveableStateProvider(stateKey(screen)) { when (screen) {
                    Screen.Home -> HomeScreen(state, vm, onAskPermission, onPickTakeout, onPickPhotos, actions)
                    Screen.Duplicates -> DuplicatesScreen(state, vm, ask)
                    is Screen.Group -> GroupScreen(state, screen.groupId, vm, ask)
                    is Screen.Source -> SourceScreen(state, screen.source, vm, ask)
                    is Screen.Viewer -> ViewerScreen(screen, state, vm)
                    Screen.Settings -> SettingsScreen(state, vm, onSignOut)
                    Screen.Storage -> StorageScreen(state)
                    is Screen.Suggestions -> SuggestionsScreen(state, screen.kind, vm, ask)
                    is Screen.Smart -> SmartScreen(state, screen.album, vm, ask)
                    is Screen.Search -> SearchScreen(state, screen.query, vm)
                    Screen.Family -> FamilyScreen(state, vm, ask)
                } }
                if (state.scanningThis && screen != Screen.Home) {
                    LinearProgressIndicator(Modifier.fillMaxWidth().align(Alignment.TopCenter))
                }
            }
        }

        confirm?.let { c ->
            AlertDialog(
                onDismissRequest = { confirm = null },
                title = { Text(c.title) },
                text = { Text(c.text) },
                confirmButton = {
                    TextButton(onClick = { confirm = null; c.action() }) {
                        Text(c.button, color = if (c.danger) Danger else Green)
                    }
                },
                dismissButton = { TextButton(onClick = { confirm = null }) { Text("Cancel") } },
            )
        }
    }
}

/** Identifies a screen for remembering its state; the viewer keeps one key while you swipe through its list. */
private fun stateKey(s: Screen): String = when (s) {
    is Screen.Viewer -> "viewer:" + s.list.size + ":" + (s.list.firstOrNull()?.id ?: 0)
    is Screen.Group -> "group:" + s.groupId
    is Screen.Source -> "source:" + s.source.name
    is Screen.Suggestions -> "sugg:" + s.kind.name
    is Screen.Smart -> "smart:" + s.album.name
    is Screen.Search -> "search:" + s.query
    else -> s.toString()
}

private fun titleFor(s: Screen, st: UiState) = when (s) {
    Screen.Home -> "Photo Tidy"
    Screen.Duplicates -> "Duplicates (${st.groups.size} sets)"
    is Screen.Group -> "Compare"
    is Screen.Source -> s.source.label
    is Screen.Viewer -> if (s.list.size > 1) "${s.list.indexOfFirst { it.id == s.photo.id } + 1} of ${s.list.size}" else s.photo.name
    Screen.Settings -> "Settings"
    Screen.Storage -> "Storage overview"
    is Screen.Suggestions -> s.kind.label
    is Screen.Smart -> s.album.label
    is Screen.Search -> "\u201c${s.query}\u201d"
    Screen.Family -> "Family cleanup"
}

// ---------------------------------------------------------------- Home

@Composable
private fun HomeScreen(
    state: UiState, vm: AppViewModel, onAskPermission: () -> Unit, onPickTakeout: () -> Unit, onPickPhotos: () -> Unit,
    actions: AppActions,
) {
    // On tablets and unfolded foldables keep the list readable instead of stretching it edge to edge.
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
    LazyColumn(
        Modifier.widthIn(max = 720.dp).fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Library", fontWeight = FontWeight.SemiBold)
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    Library.entries.forEachIndexed { i, l ->
                        SegmentedButton(
                            selected = state.library == l,
                            onClick = { vm.setLibrary(l) },
                            shape = SegmentedButtonDefaults.itemShape(i, Library.entries.size),
                            colors = SegmentedButtonDefaults.colors(
                                activeContainerColor = Green, activeContentColor = Color.White,
                                inactiveContainerColor = Color.White, inactiveContentColor = Color(0xFF444444),
                            ),
                        ) { Text(l.short, maxLines = 1) }
                    }
                }
            }
        }
        if (state.stats.freedBytes > 0) item { SpaceSavedCard(state) }
        if (state.features.smartAi) item { SmartNotice(state, vm) }
        if (state.scanning && !state.scanningThis) {
            item {
                Text(
                    "A scan of ${state.progress.library?.label} is running in the background.",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }

        if (state.isCloud) {
            item { PickerPanel(state, vm, onPickPhotos) }
            item { TakeoutPanel(state, vm, onPickTakeout) }
        } else if (state.library == Library.CLOUDS) {
            item { CloudsPanel(state, vm, actions) }
        } else if (state.library == Library.ALL) {
            item {
                InfoCard(
                    "Everything in one place",
                    "Finds copies across this phone, the Google Photos photos read so far and your other clouds. " +
                        "Scan each library once first; then scan here to compare them together.",
                ) {}
            }
        } else {
            if (state.access == Access.NONE) {
                item {
                    InfoCard(
                        "Photo Tidy needs to see the photos on this phone",
                        "It reads them only on this phone. Nothing is uploaded anywhere.",
                    ) { Button(onClick = onAskPermission) { Text("Allow access to photos") } }
                }
                return@LazyColumn
            }
            if (state.access == Access.PARTIAL) {
                item {
                    InfoCard(
                        "You allowed only some photos",
                        "Only the photos you picked will be checked. To check everything, choose \"Allow all\".",
                    ) { OutlinedButton(onClick = onAskPermission) { Text("Change access") } }
                }
            }
        }

        item {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Look-alike matching", fontWeight = FontWeight.SemiBold)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Strictness.entries.forEach { s ->
                            Choice(state.strictness == s, { vm.setStrictness(s) }, s.label, enabled = !state.scanning)
                        }
                    }
                    Text(
                        "Strict finds only near-identical copies. Loose also finds burst shots, but may group photos that are only similar.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    if (state.scanningThis) {
                        ScanProgressView(state)
                    } else if (state.isCloud) {
                        if (state.takeoutRead > 0) OutlinedButton(
                            onClick = { vm.regroupTakeout() }, enabled = !state.scanning, modifier = Modifier.fillMaxWidth(),
                        ) { Text("Find duplicates again with this setting") }
                    } else {
                        val nothing = state.library == Library.CLOUDS && state.folders.isEmpty() && state.connected.isEmpty()
                        Button(onClick = { vm.scanCurrent() }, enabled = !state.scanning && !nothing, modifier = Modifier.fillMaxWidth()) {
                            Text(if (state.scanned) "Scan again" else if (state.library == Library.DEVICE) "Scan my photos" else "Scan ${state.library.label.lowercase()}")
                        }
                    }
                }
            }
        }

        if (state.scanned) {
            val extras = state.groups.sumOf { it.photos.size - 1 }
            val bytesFree = state.groups.sumOf { it.reclaimableBytes }
            item {
                Text("${state.photos.size} photos checked in ${state.library.label}", style = MaterialTheme.typography.titleMedium)
            }
            item {
                Card(
                    Modifier.fillMaxWidth().clickable(enabled = state.groups.isNotEmpty()) { vm.open(Screen.Duplicates) },
                    colors = CardDefaults.cardColors(containerColor = Color(0xFFFFF3E0)),
                ) {
                    Column(Modifier.padding(16.dp)) {
                        Text("Duplicates", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        if (state.groups.isEmpty()) Text("No duplicates found.")
                        else if (state.isCloud) {
                            val done = state.groups.sumOf { g -> g.photos.drop(1).count { it.deleteKey in state.cloudDeleted } }
                            Text("${state.groups.size} sets, $extras extra photos, about ${bytes(bytesFree)} to free")
                            Text("$done of $extras extras ticked as deleted in Google Photos")
                            Spacer(Modifier.height(8.dp))
                            Button(onClick = { vm.open(Screen.Duplicates) }) { Text("Review duplicates") }
                        } else {
                            val exact = state.groups.count { it.kind == DuplicateKind.EXACT }
                            Text("${state.groups.size} sets ($exact exact copies, ${state.groups.size - exact} look-alikes)")
                            Text("$extras extra photos, about ${bytes(bytesFree)} could be freed")
                            Spacer(Modifier.height(8.dp))
                            Button(
                                onClick = { vm.open(Screen.Duplicates) },
                                colors = ButtonDefaults.buttonColors(containerColor = Danger),
                            ) { Text("Review and delete") }
                        }
                    }
                }
            }
            val sugg = state.suggestions
            if (sugg.isNotEmpty()) {
                item { Text("Suggestions to clear", style = MaterialTheme.typography.titleMedium) }
                items(sugg.entries.toList(), key = { "s_" + it.key.name }) { (kind, list) ->
                    Card(Modifier.fillMaxWidth().clickable { vm.open(Screen.Suggestions(kind)) }) {
                        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Thumb(list.first(), Modifier.size(56.dp))
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(kind.label, fontWeight = FontWeight.SemiBold)
                                Text("${list.size} photos · ${bytes(list.sumOf { it.size })}", style = MaterialTheme.typography.bodySmall)
                            }
                            Text("→", color = Green)
                        }
                    }
                }
            }
            val albums = state.smartAlbums
            if (state.features.smartAi && state.result?.smart?.isNotEmpty() == true) item { SearchBox(vm) }
            if (albums.isNotEmpty()) {
                item { Text("Smart albums", style = MaterialTheme.typography.titleMedium) }
                items(albums.entries.toList(), key = { "a_" + it.key.name }) { (album, list) ->
                    Card(Modifier.fillMaxWidth().clickable { vm.open(Screen.Smart(album)) }) {
                        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Thumb(list.first(), Modifier.size(56.dp))
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(album.label, fontWeight = FontWeight.SemiBold)
                                Text("${list.size} photos · ${bytes(list.sumOf { it.size })}", style = MaterialTheme.typography.bodySmall)
                            }
                            Text("→", color = Green)
                        }
                    }
                }
            }
            item { FamilyCard(state, vm, actions) }
            if (state.features.storageOverview) {
                item {
                    OutlinedButton(onClick = { vm.open(Screen.Storage) }, modifier = Modifier.fillMaxWidth()) {
                        Text("Storage overview")
                    }
                }
            }
            item { Text("By source", style = MaterialTheme.typography.titleMedium) }
            val sources = state.bySource.entries.sortedWith(
                compareBy<Map.Entry<PhotoSource, List<Photo>>> { it.key == PhotoSource.TO_DELETE }.thenByDescending { it.value.size }
            )
            items(sources, key = { it.key.name }) { (src, list) ->
                Card(
                    Modifier.fillMaxWidth().clickable { vm.open(Screen.Source(src)) },
                    colors = if (src == PhotoSource.TO_DELETE) CardDefaults.cardColors(containerColor = Color(0xFFFFEBEE))
                    else CardDefaults.cardColors(),
                ) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Thumb(list.first(), Modifier.size(56.dp))
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(src.label, fontWeight = FontWeight.SemiBold)
                            Text("${list.size} photos · ${bytes(list.sumOf { it.size })}", style = MaterialTheme.typography.bodySmall)
                        }
                        Text("→", color = Green)
                    }
                }
            }
        }
        item {
            val uri = LocalUriHandler.current
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.Center) {
                TextButton(onClick = { uri.openUri("https://hsbiradar87.github.io/Photo-tidy/privacy.html") }) { Text("Privacy policy") }
                TextButton(onClick = { uri.openUri("https://hsbiradar87.github.io/Photo-tidy/terms.html") }) { Text("Terms") }
                TextButton(onClick = { uri.openUri("https://hsbiradar87.github.io/Photo-tidy/support.html") }) { Text("Help") }
            }
        }
    }
    }
}

@Composable
private fun InfoCard(title: String, text: String, action: @Composable () -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, fontWeight = FontWeight.Bold)
            Text(text)
            action()
        }
    }
}

// ---------------------------------------------------------------- Duplicates list

@Composable
private fun DuplicatesScreen(state: UiState, vm: AppViewModel, ask: (Confirm) -> Unit) {
    val extras = state.groups.flatMap { it.photos.drop(1) }
    Column(Modifier.fillMaxSize()) {
        if (extras.isNotEmpty()) {
            Column(Modifier.padding(16.dp, 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    "In each set, the photo with the best quality is kept (marked ✓). Open a set to choose a different one.",
                    style = MaterialTheme.typography.bodySmall,
                )
                if (state.isCloud) {
                    val done = extras.count { it.deleteKey in state.cloudDeleted }
                    Text(
                        "Google doesn't let apps delete from Google Photos, so open each extra there and delete it, then tick it here. $done of ${extras.size} done.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        }
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(state.groups, key = { it.id }) { g -> GroupRow(g, state.cloudDeleted) { vm.open(Screen.Group(g.id)) } }
        }
        if (extras.isNotEmpty() && state.isCloud) GooglePhotosBar(vm)
        if (extras.isNotEmpty() && !state.isCloud) ActionBar("${extras.size} extra photos · ${bytes(extras.sumOf { it.size })}") {
                    if (state.canMove) OutlinedButton(onClick = {
                        ask(Confirm(
                            "Move ${extras.size} extra photos to \"To delete\"?",
                            "They go to the folder Pictures/To delete so you can look through them later and delete them in one go. Android will ask you to allow this.",
                            "Move", false,
                        ) { vm.moveTo(extras, PhotoSource.TO_DELETE_PATH) })
                    }) { Text("Move all extras to \"To delete\"") }
                    OutlinedButton(
                        onClick = {
                            ask(Confirm(
                                "Delete ${extras.size} extra photos?",
                                whereTheyGo(extras),
                                "Delete", true,
                            ) { vm.trash(extras) })
                        },
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = Danger),
                        border = BorderStroke(1.dp, Danger),
                    ) { Text("Delete all extras") }
        }
    }
}

@Composable
private fun GroupRow(g: DuplicateGroup, deleted: Set<String>, onClick: () -> Unit) {
    Card(Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Column(Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                KindBadge(g.kind)
                Spacer(Modifier.width(8.dp))
                Text("${g.photos.size} photos · free ${bytes(g.reclaimableBytes)}", style = MaterialTheme.typography.bodyMedium)
            }
            Spacer(Modifier.height(8.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(g.photos, key = { it.id }) { p ->
                    Box {
                        Thumb(p, Modifier.size(88.dp))
                        if (p.id == g.photos[0].id) KeepMark(Modifier.align(Alignment.TopEnd))
                        else if (p.deleteKey != null && p.deleteKey in deleted) Text(
                            "Deleted", color = Color.White, style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.align(Alignment.Center).background(Danger).padding(3.dp),
                        )
                        Text(
                            p.source.label, color = Color.White, style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.align(Alignment.BottomStart).background(Color(0x99000000)).padding(2.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun KindBadge(kind: DuplicateKind) {
    val (txt, col) = if (kind == DuplicateKind.EXACT) "Exact copies" to Danger else "Look-alikes" to Color(0xFFEF6C00)
    Text(
        txt, color = Color.White, style = MaterialTheme.typography.labelMedium,
        modifier = Modifier.background(col, MaterialTheme.shapes.small).padding(horizontal = 6.dp, vertical = 2.dp),
    )
}

@Composable
private fun KeepMark(modifier: Modifier) {
    Icon(
        Icons.Filled.CheckCircle, contentDescription = "Keep", tint = Green,
        modifier = modifier.padding(3.dp).background(Color.White, MaterialTheme.shapes.extraLarge),
    )
}

// ---------------------------------------------------------------- Compare one set

@Composable
private fun GroupScreen(state: UiState, groupId: Long, vm: AppViewModel, ask: (Confirm) -> Unit) {
    val group = state.groups.firstOrNull { it.id == groupId }
    if (group == null) {
        // Set cleared: go straight back to the list instead of leaving people on an empty page.
        if (!state.scanning) LaunchedEffect(groupId) { vm.back() }
        Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(if (state.scanning) "Updating…" else "This set is sorted out. 🎉")
            if (!state.scanning) Button(onClick = { vm.back() }) { Text("Back to the list") }
        }
        return
    }
    var keep by rememberSaveable(groupId) { mutableStateOf(setOf(group.photos[0].id)) }
    val haptic = LocalHapticFeedback.current
    val others = group.photos.filter { it.id !in keep }

    Column(Modifier.fillMaxSize()) {
    LazyVerticalGrid(
        modifier = Modifier.weight(1f),
        columns = GridCells.Fixed(2),
        contentPadding = PaddingValues(10.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item(span = { GridItemSpan(2) }) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    KindBadge(group.kind)
                    Spacer(Modifier.width(8.dp))
                    Text("Tap ✓ to choose which to keep. Tap a photo to see it full size.", style = MaterialTheme.typography.bodySmall)
                }
                if (state.isCloud) Text(
                    "For each photo you don't keep: tap \"Open in Google Photos\", delete it there, then tick \"Deleted\".",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
        items(group.photos, key = { it.id }) { p ->
            val kept = p.id in keep
            Card(
                border = if (kept) BorderStroke(3.dp, Green) else null,
                colors = CardDefaults.cardColors(containerColor = if (kept) Color(0xFFE8F5E9) else Color(0xFFF5F5F5)),
            ) {
                Box {
                    Thumb(
                        p, Modifier.fillMaxWidth().aspectRatio(0.8f).background(Color.Black)
                            .clickable { vm.open(Screen.Viewer(p, group.photos)) },
                        ContentScale.Fit,
                    )
                    IconButton(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            keep = if (kept) keep - p.id else keep + p.id
                        },
                        modifier = Modifier.align(Alignment.TopEnd),
                    ) {
                        Icon(
                            Icons.Filled.CheckCircle, contentDescription = if (kept) "Kept" else "Keep",
                            tint = if (kept) Green else Color.LightGray,
                            modifier = Modifier.background(Color.White, MaterialTheme.shapes.extraLarge),
                        )
                    }
                }
                PhotoDetails(p, Modifier.padding(8.dp))
                if (p.isCloud && !kept) CloudActions(p, p.deleteKey in state.cloudDeleted) { vm.toggleCloudDeleted(p) }
            }
        }
    }
    if (state.isCloud) GooglePhotosBar(vm)
    if (!state.isCloud) ActionBar("Keeping ${keep.size} · ${others.size} to remove") {
                    if (state.canMove) OutlinedButton(enabled = others.isNotEmpty(), onClick = {
                        ask(Confirm(
                            "Move ${others.size} photo(s) to \"To delete\"?",
                            "They go to Pictures/To delete to delete later. Android will ask you to allow this.",
                            "Move", false,
                        ) { vm.moveTo(others, PhotoSource.TO_DELETE_PATH) })
                    }) { Text("Move others to \"To delete\"") }
                    Button(
                        enabled = others.isNotEmpty(),
                        colors = ButtonDefaults.buttonColors(containerColor = Danger),
                        onClick = {
                            ask(Confirm(
                                "Delete ${others.size} photo(s)?",
                                whereTheyGo(others),
                                "Delete", true,
                            ) { vm.trash(others) })
                        },
                    ) { Text("Delete others") }
    }
    }
}

/** "Open in Google Photos" + "Deleted" tick for a photo from the Google Photos library. */
@Composable
private fun CloudActions(p: Photo, deleted: Boolean, onToggle: () -> Unit) {
    val uri = LocalUriHandler.current
    Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        if (p.webUrl != null) {
            TextButton(onClick = { uri.openUri(p.webUrl) }) { Text("Open in Google Photos", color = Danger) }
        } else {
            Text(
                "Find it in Google Photos (${date(p.dateTaken)})",
                style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(2f).padding(start = 8.dp),
            )
        }
        Spacer(Modifier.weight(1f))
        Checkbox(checked = deleted, onCheckedChange = { onToggle() })
        Text("Deleted", style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun PhotoDetails(p: Photo, modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(p.name, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text("${p.width}×${p.height} · ${bytes(p.size)}", style = MaterialTheme.typography.bodySmall)
        Text(date(p.dateTaken), style = MaterialTheme.typography.bodySmall)
        Text("${p.source.label} · ${p.folder}", style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

// ---------------------------------------------------------------- One source

@Composable
private fun SourceScreen(state: UiState, source: PhotoSource, vm: AppViewModel, ask: (Confirm) -> Unit) {
    val photos = state.bySource[source].orEmpty()
    val target = source.sortedRelativePath
    val notSorted = photos.filterNot { it.relativePath.equals(target, ignoreCase = true) }

    Column(Modifier.fillMaxSize()) {
    LazyVerticalGrid(
        modifier = Modifier.weight(1f),
        columns = GridCells.Adaptive(100.dp),
        contentPadding = PaddingValues(6.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Column(Modifier.padding(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("${photos.size} photos · ${bytes(photos.sumOf { it.size })}")
                if (state.isCloud) {
                    Text(
                        "These photos were backed up from the \"${source.label}\" folder on your phone. Google doesn't let apps put existing photos into albums, so this list is for browsing; tap a photo to open it in Google Photos.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                } else if (source == PhotoSource.TO_DELETE) {
                    Text(
                        "These are the photos you parked for deleting. Check them, then delete them all at once.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                } else if (notSorted.isEmpty()) {
                    Text("All of these are already in the folder ${target.trimEnd('/')}.", style = MaterialTheme.typography.bodySmall)
                } else {
                    Text(
                        "Sorting moves them into the folder ${target.trimEnd('/')}. It shows up as its own album in your gallery and in Google Photos under \"Photos on device\".",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        }
        items(photos, key = { it.id }) { p ->
            Thumb(p, Modifier.aspectRatio(1f).clickable { vm.open(Screen.Viewer(p, photos)) })
        }
    }
    if (!state.isCloud && source == PhotoSource.TO_DELETE && photos.isNotEmpty()) {
        ActionBar("${photos.size} photos · ${bytes(photos.sumOf { it.size })}") {
                    Button(
                        enabled = photos.isNotEmpty(),
                        colors = ButtonDefaults.buttonColors(containerColor = Danger),
                        onClick = {
                            ask(Confirm(
                                "Delete all ${photos.size} photos in \"To delete\"?",
                                "This frees about ${bytes(photos.sumOf { it.size })}. They go to the phone's trash (restorable for about 30 days). Android will ask you to confirm.",
                                "Delete all", true,
                            ) { vm.trash(photos) })
                        },
                    ) { Text("Delete all") }
        }
    } else if (state.canMove && source != PhotoSource.TO_DELETE && notSorted.isNotEmpty()) {
        ActionBar("${notSorted.size} not sorted yet") {
                    Button(onClick = {
                        ask(Confirm(
                            "Move ${notSorted.size} photos to ${target.trimEnd('/')}?",
                            "Nothing is deleted; the photos just change folder. Android will ask you to allow this.",
                            "Move", false,
                        ) { vm.moveTo(notSorted, target) })
                    }) { Text("Sort into \"${source.folderName}\" folder") }
        }
    }
    }
}

// ---------------------------------------------------------------- Full-size view

@Composable
private fun ViewerScreen(screen: Screen.Viewer, state: UiState, vm: AppViewModel) {
    val list = screen.list
    val pager = rememberPagerState(initialPage = list.indexOfFirst { it.id == screen.photo.id }.coerceAtLeast(0)) { list.size }
    LaunchedEffect(pager) { snapshotFlow { pager.currentPage }.collect { i -> list.getOrNull(i)?.let { vm.viewerShows(it) } } }
    val p = list.getOrNull(pager.currentPage) ?: screen.photo
    Column(Modifier.fillMaxSize().background(Color.Black)) {
        HorizontalPager(pager, Modifier.weight(1f).fillMaxWidth(), key = { list[it].id }) { i ->
            ZoomablePhoto(list[i])
        }
        Card(Modifier.fillMaxWidth()) {
            PhotoDetails(p, Modifier.padding(12.dp))
            if (p.isVideo && !p.isCloud) {
                val uri = LocalUriHandler.current
                TextButton(onClick = { uri.openUri(p.uri.toString()) }, modifier = Modifier.padding(horizontal = 4.dp)) { Text("▶ Play video") }
            }
            if (p.isCloud) CloudActions(p, p.deleteKey in state.cloudDeleted) { vm.toggleCloudDeleted(p) }
            if (state.features.smartAi && !p.isVideo) SmartDetails(p, state, vm)
        }
    }
}

/** Pinch or double-tap to zoom; when not zoomed, swipes go to the pager to move between photos. */
@Composable
private fun ZoomablePhoto(p: Photo) {
    var scale by remember(p.id) { mutableFloatStateOf(1f) }
    var offset by remember(p.id) { mutableStateOf(Offset.Zero) }
    Box(
        Modifier.fillMaxSize().clipToBounds()
            .pointerInput(p.id) {
                detectTapGestures(onDoubleTap = {
                    if (scale > 1f) { scale = 1f; offset = Offset.Zero } else scale = 2.5f
                })
            }
            .pointerInput(p.id) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    do {
                        val event = awaitPointerEvent()
                        if (event.changes.size > 1 || scale > 1f) {
                            scale = (scale * event.calculateZoom()).coerceIn(1f, 5f)
                            offset = if (scale <= 1f) Offset.Zero else offset + event.calculatePan()
                            event.changes.forEach { if (it.positionChanged()) it.consume() }
                        }
                    } while (event.changes.any { it.pressed })
                }
            },
    ) {
        Thumb(
            p,
            Modifier.fillMaxSize().graphicsLayer(scaleX = scale, scaleY = scale, translationX = offset.x, translationY = offset.y),
            ContentScale.Fit,
        )
    }
}

/** Things the screens ask the Activity to do (pickers, browser sign-in, sharing a file). */
class AppActions(
    val addFolder: () -> Unit = {},
    val pickFiles: () -> Unit = {},
    val connect: (RemoteCloud) -> Unit = {},
    val shareFile: (java.io.File) -> Unit = {},
    val openFamilyList: () -> Unit = {},
)

/** Other clouds: Dropbox / OneDrive sign-in, plus folders and files from any app's storage. */
@Composable
private fun CloudsPanel(state: UiState, vm: AppViewModel, actions: AppActions) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Other clouds", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            val direct = RemoteCloud.entries.filter { it.available }
            if (direct.isNotEmpty()) {
                Text("Connect directly (reads the whole cloud; deleting moves files to that cloud's trash):", style = MaterialTheme.typography.bodySmall)
                direct.forEach { c ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(c.label, Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
                        if (c in state.connected) {
                            Text("Connected ✓", color = Green)
                            TextButton(onClick = { vm.disconnect(c) }) { Text("Disconnect") }
                        } else Button(onClick = { actions.connect(c) }) { Text("Connect") }
                    }
                }
                HorizontalDivider()
            }
            Text(
                "Add folders or photos from Google Drive, OneDrive, Dropbox, an SD card or a USB drive. " +
                    "Android's file picker shows every place your apps make available.",
                style = MaterialTheme.typography.bodySmall,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = actions.addFolder) { Text("Add a folder") }
                OutlinedButton(onClick = actions.pickFiles) { Text("Pick photos") }
            }
            Text(
                "Tip: Google Drive lets apps open single files but not whole folders; pick photos from it instead.",
                style = MaterialTheme.typography.bodySmall,
            )
            state.folders.forEach { e ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text((if (e.isFolder) "📁 " else "🖼 ") + e.label, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    TextButton(onClick = { vm.removeFolder(e) }) { Text("Remove") }
                }
            }
        }
    }
}

/** Family cleanup: share a list of forwards, or open one a family member sent. */
@Composable
private fun FamilyCard(state: UiState, vm: AppViewModel, actions: AppActions) {
    val forwards = state.photos.filter { it.source == PhotoSource.WHATSAPP && !it.isVideo }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Family cleanup", fontWeight = FontWeight.SemiBold)
            Text(
                "The same forwards and memes fill everyone's phone. Share a list of yours (just fingerprints, no photos) " +
                    "in the family group; anyone with Photo Tidy can open it and clear the same ones.",
                style = MaterialTheme.typography.bodySmall,
            )
            state.familyBusy?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    enabled = forwards.isNotEmpty() && state.familyBusy == null,
                    onClick = { vm.shareFamilyList(forwards, actions.shareFile) },
                ) { Text("Share my forwards list (${forwards.size})") }
                OutlinedButton(enabled = state.familyBusy == null, onClick = actions.openFamilyList) { Text("Open a family list") }
            }
        }
    }
}

@Composable
private fun FamilyScreen(state: UiState, vm: AppViewModel, ask: (Confirm) -> Unit) {
    val photos = state.familyMatches
    val deletable = photos.filter { !it.isCloud }
    Column(Modifier.fillMaxSize()) {
        LazyVerticalGrid(
            modifier = Modifier.weight(1f),
            columns = GridCells.Adaptive(100.dp),
            contentPadding = PaddingValues(6.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Text(
                    state.familyBusy ?: if (photos.isEmpty()) "None of the shared forwards are in ${state.library.label}."
                    else "${photos.size} of the shared forwards are in ${state.library.label} · ${bytes(photos.sumOf { it.size })}",
                    modifier = Modifier.padding(6.dp),
                )
            }
            items(photos, key = { it.id }) { p ->
                Thumb(p, Modifier.aspectRatio(1f).clickable { vm.open(Screen.Viewer(p, photos)) })
            }
        }
        if (deletable.isNotEmpty() && state.familyBusy == null) ActionBar("${deletable.size} photos · ${bytes(deletable.sumOf { it.size })}") {
            Button(
                colors = ButtonDefaults.buttonColors(containerColor = Danger),
                onClick = {
                    ask(Confirm("Delete ${deletable.size} shared forwards?", whereTheyGo(deletable), "Delete", true) { vm.trash(deletable) })
                },
            ) { Text("Delete all") }
        }
    }
}

/** What happens to deleted photos, depending on where they are. */
private fun whereTheyGo(photos: List<Photo>): String {
    val parts = ArrayList<String>()
    if (photos.any { it.isDevice }) parts += "Phone photos go to the phone's trash (restorable for about 30 days); Android will ask you to confirm."
    if (photos.any { it.isDocument || it.isRemote }) parts += "Cloud files are deleted in that cloud (most keep them in their own trash for a while)."
    if (photos.any { it.isCloud }) parts += "Google Photos copies must be deleted in Google Photos itself."
    return "This frees about ${bytes(photos.sumOf { it.size })}. " + parts.joinToString(" ")
}

/** "You've freed 4.2 GB": the running total that makes tidying feel worth it. */
@Composable
private fun SpaceSavedCard(state: UiState) {
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = Green)) {
        Column(Modifier.padding(16.dp)) {
            Text("You've freed ${bytes(state.stats.freedBytes)}", color = Color.White,
                style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Text("${state.stats.freedPhotos} photos cleared with Photo Tidy", color = Color.White,
                style = MaterialTheme.typography.bodyMedium)
        }
    }
}

/** Search by what's in the photo or the words in it, e.g. "dog", "receipt", "passport". */
@Composable
private fun SearchBox(vm: AppViewModel) {
    var q by rememberSaveable { mutableStateOf("") }
    OutlinedTextField(
        value = q,
        onValueChange = { q = it },
        modifier = Modifier.fillMaxWidth(),
        singleLine = true,
        label = { Text("Search photos") },
        placeholder = { Text("dog, receipt, passport, beach…") },
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { if (q.isNotBlank()) vm.open(Screen.Search(q.trim())) }),
        trailingIcon = {
            TextButton(onClick = { if (q.isNotBlank()) vm.open(Screen.Search(q.trim())) }, enabled = q.isNotBlank()) { Text("Search") }
        },
    )
}

@Composable
private fun SearchScreen(state: UiState, query: String, vm: AppViewModel) {
    val photos = remember(query, state.result, state.descriptions) { state.search(query) }
    LazyVerticalGrid(
        columns = GridCells.Adaptive(100.dp),
        contentPadding = PaddingValues(6.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Text(
                if (photos.isEmpty()) "No photos match \u201c$query\u201d. Search looks at what's in each photo and the words in it, found on this phone."
                else "${photos.size} photos match \u201c$query\u201d",
                modifier = Modifier.padding(6.dp),
            )
        }
        items(photos, key = { it.id }) { p ->
            Thumb(p, Modifier.aspectRatio(1f).clickable { vm.open(Screen.Viewer(p, photos)) })
        }
    }
}

/** What on-phone AI saw in the photo, and a Gemini Nano description where the phone supports it. */
@Composable
private fun SmartDetails(p: Photo, state: UiState, vm: AppViewModel) {
    Column(Modifier.padding(horizontal = 12.dp, vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        state.result?.smart?.get(p.id)?.let { info ->
            if (info.labels.isNotEmpty()) Text("Looks like: " + info.labels.joinToString(", "), style = MaterialTheme.typography.bodySmall)
        }
        val desc = state.descriptions[p.id]
        when {
            desc != null -> Text("✨ $desc", style = MaterialTheme.typography.bodyMedium)
            state.describing == p.id -> Text("✨ Gemini Nano is looking at this photo…", style = MaterialTheme.typography.bodySmall)
            state.nano == Nano.Status.READY ->
                TextButton(onClick = { vm.describe(p) }, enabled = state.describing == null) { Text("✨ Describe this photo (Gemini Nano)") }
            state.nano == Nano.Status.DOWNLOADABLE ->
                TextButton(onClick = { vm.downloadNano() }) { Text("✨ Get Gemini Nano to describe photos (one-time download)") }
            state.nano == Nano.Status.DOWNLOADING ->
                Text("Gemini Nano is downloading…", style = MaterialTheme.typography.bodySmall)
            else -> {}
        }
    }
}

/** Tells people smart features are on and that they run only on the phone. */
@Composable
private fun SmartNotice(state: UiState, vm: AppViewModel) {
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = Color(0xFFE8F5E9))) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text("✨ Smart features on: AI runs on this phone", fontWeight = FontWeight.SemiBold)
            Text(
                "Photos are sorted into smart albums and text is read on your phone by Google ML Kit. Your photos never leave your phone.",
                style = MaterialTheme.typography.bodySmall,
            )
            val nanoText = when (state.nano) {
                Nano.Status.READY -> "Gemini Nano: ready. Open a photo to have it described."
                Nano.Status.DOWNLOADABLE -> "Gemini Nano: your phone supports it; it needs a one-time download."
                Nano.Status.DOWNLOADING -> "Gemini Nano: downloading…"
                Nano.Status.CHECKING -> "Gemini Nano: checking…"
                Nano.Status.UNAVAILABLE -> "Gemini Nano isn't available on this phone, so basic on-phone AI is used."
            }
            Text(nanoText, style = MaterialTheme.typography.bodySmall)
            if (state.nano == Nano.Status.DOWNLOADABLE) TextButton(onClick = { vm.downloadNano() }) { Text("Download Gemini Nano") }
        }
    }
}

// ---------------------------------------------------------------- One smart album

@Composable
private fun SmartScreen(state: UiState, album: SmartAlbum, vm: AppViewModel, ask: (Confirm) -> Unit) {
    val photos = state.smartAlbums[album].orEmpty()
    val target = album.relativePath
    val notMoved = photos.filterNot { it.relativePath.equals(target, ignoreCase = true) }
    Column(Modifier.fillMaxSize()) {
        LazyVerticalGrid(
            modifier = Modifier.weight(1f),
            columns = GridCells.Adaptive(100.dp),
            contentPadding = PaddingValues(6.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Column(Modifier.padding(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("${photos.size} photos · ${bytes(photos.sumOf { it.size })}")
                    Text(
                        if (state.isCloud) "Sorted by on-phone AI from the Google Photos copies read so far. Tap a photo to see it."
                        else "Sorted by on-phone AI. Moving them puts them in the folder ${target.trimEnd('/')}, which shows up as its own album.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
            items(photos, key = { it.id }) { p ->
                Thumb(p, Modifier.aspectRatio(1f).clickable { vm.open(Screen.Viewer(p, photos)) })
            }
        }
        if (state.canMove && notMoved.isNotEmpty()) {
            ActionBar("${notMoved.size} not in the album folder yet") {
                Button(onClick = {
                    ask(Confirm(
                        "Move ${notMoved.size} photos to ${target.trimEnd('/')}?",
                        "Nothing is deleted; the photos just change folder. Android will ask you to allow this.",
                        "Move", false,
                    ) { vm.moveTo(notMoved, target) })
                }) { Text("Move into \"${album.folderName}\" album") }
            }
        }
    }
}

// ---------------------------------------------------------------- Google Photos (Takeout)

@Composable
private fun ScanProgressView(state: UiState) {
    val p = state.progress
    Text("${p.phase}… ${if (p.total > 0) "${p.done} / ${p.total}" else ""}")
    if (p.total > 0) LinearProgressIndicator(progress = { p.done.toFloat() / p.total }, modifier = Modifier.fillMaxWidth())
    else LinearProgressIndicator(Modifier.fillMaxWidth())
    Text(
        "You can leave the app: the scan keeps going and a notification shows when it's done.",
        style = MaterialTheme.typography.bodySmall,
    )
}

private enum class PassMode(val label: String) { BATCH("Newest first, in batches"), DATES("Date range"), ALL("Everything") }

@Composable
private fun TakeoutPanel(state: UiState, vm: AppViewModel, onPickTakeout: () -> Unit) {
    val uri = LocalUriHandler.current
    var mode by rememberSaveable { mutableStateOf(PassMode.BATCH) }
    var batch by rememberSaveable { mutableStateOf(2000) }
    val thisYear = remember { java.util.Calendar.getInstance().get(java.util.Calendar.YEAR) }
    var fromYear by rememberSaveable { mutableStateOf(thisYear) }
    var fromMonth by rememberSaveable { mutableStateOf(1) }
    var toYear by rememberSaveable { mutableStateOf(thisYear) }
    var toMonth by rememberSaveable { mutableStateOf(12) }

    var open by rememberSaveable { mutableStateOf(state.takeoutRead > 0 || state.takeoutFiles.isNotEmpty()) }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth().clickable { open = !open }, verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Whole library (Google Takeout)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(
                        "For checking everything at once, with a direct link to each extra copy.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                Text(if (open) "▲" else "▼", color = Green)
            }
            if (!open) return@Column
            Text("1. Export", fontWeight = FontWeight.SemiBold)
            Text(
                "In Takeout choose only Google Photos. To export less, press \"All photo albums included\" and tick just the " +
                    "\"Photos from 2024\"-style folders you want. Pick \"Add to Drive\" or download the .zip files to this phone.",
                style = MaterialTheme.typography.bodySmall,
            )
            OutlinedButton(onClick = { uri.openUri("https://takeout.google.com/settings/takeout/custom/photos") }) {
                Text("Open Google Takeout")
            }
            Text("2. Choose the .zip files", fontWeight = FontWeight.SemiBold)
            if (state.takeoutFiles.isEmpty()) Text("No files chosen yet.", style = MaterialTheme.typography.bodySmall)
            state.takeoutFiles.forEach { (_, name) -> Text("• $name", style = MaterialTheme.typography.bodySmall) }
            OutlinedButton(onClick = onPickTakeout, enabled = !state.scanning) {
                Text(if (state.takeoutFiles.isEmpty()) "Choose Takeout files" else "Change files")
            }

            Text("3. Read photos", fontWeight = FontWeight.SemiBold)
            Text(
                buildString {
                    append("Read so far: ${state.takeoutRead} photos.")
                    if (state.takeoutLeft >= 0) append(" Still to read in these files: ${state.takeoutLeft}.")
                },
                style = MaterialTheme.typography.bodySmall,
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PassMode.entries.forEach { m ->
                    Choice(mode == m, { mode = m }, m.label)
                }
            }
            when (mode) {
                PassMode.BATCH -> {
                    Text(
                        "Reads the newest photos not read yet. Next time it carries on where it stopped.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(500, 2000, 5000, 10000).forEach { n ->
                            Choice(batch == n, { batch = n }, "%,d".format(n))
                        }
                    }
                }
                PassMode.DATES -> {
                    Text("Only photos taken in this period (not read before).", style = MaterialTheme.typography.bodySmall)
                    MonthPicker("From", fromYear, fromMonth, thisYear) { y, m -> fromYear = y; fromMonth = m }
                    MonthPicker("To", toYear, toMonth, thisYear) { y, m -> toYear = y; toMonth = m }
                }
                PassMode.ALL -> Text(
                    "Reads every photo not read yet. For a big library this can take an hour or more.",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            Text(
                "Duplicates are always looked for across everything read so far, not just this pass.",
                style = MaterialTheme.typography.bodySmall,
            )
            if (state.scanningThis) {
                ScanProgressView(state)
            } else {
                Button(
                    enabled = state.takeoutFiles.isNotEmpty() && !state.scanning,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        val plan = when (mode) {
                            PassMode.ALL -> TakeoutPlan.All
                            PassMode.BATCH -> TakeoutPlan.NextBatch(batch)
                            PassMode.DATES -> {
                                val from = java.util.Calendar.getInstance().apply { clear(); set(fromYear, fromMonth - 1, 1) }.timeInMillis
                                val to = java.util.Calendar.getInstance().apply {
                                    clear(); set(toYear, toMonth - 1, 1); add(java.util.Calendar.MONTH, 1)
                                }.timeInMillis - 1
                                TakeoutPlan.Dates(minOf(from, to), maxOf(from, to))
                            }
                        }
                        vm.scanTakeout(plan)
                    },
                ) { Text("Read and find duplicates") }
            }
            if (state.takeoutRead > 0 && !state.scanning) {
                TextButton(onClick = { vm.resetTakeout() }) { Text("Start over (forget what was read)") }
            }
        }
    }
}

@Composable
private fun MonthPicker(label: String, year: Int, month: Int, maxYear: Int, onChange: (Int, Int) -> Unit) {
    val months = remember { java.text.DateFormatSymbols().shortMonths.take(12) }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, modifier = Modifier.width(44.dp))
        TextButton(onClick = { onChange(year, if (month == 1) 12 else month - 1) }) { Text("‹") }
        Text(months[month - 1], modifier = Modifier.width(40.dp))
        TextButton(onClick = { onChange(year, if (month == 12) 1 else month + 1) }) { Text("›") }
        TextButton(onClick = { onChange((year - 1).coerceAtLeast(2000), month) }) { Text("‹") }
        Text("$year")
        TextButton(onClick = { onChange((year + 1).coerceAtMost(maxYear), month) }) { Text("›") }
    }
}

// ---------------------------------------------------------------- Shared thumbnail (photos and videos)

@Composable
private fun Thumb(p: Photo, modifier: Modifier, scale: ContentScale = ContentScale.Crop) {
    // Grey placeholder shows while the image loads, so the grid never flashes blank (skeleton).
    Box(modifier.background(Color(0x1F808080))) {
        if (p.uri != android.net.Uri.EMPTY) AsyncImage(
            model = p.uri, contentDescription = p.name, contentScale = scale, modifier = Modifier.fillMaxSize(),
        ) else Box(Modifier.fillMaxSize().background(Color(0xFF333333)))
        if (p.isVideo) Text(
            "▶ " + if (p.durationMs > 0) "%d:%02d".format(p.durationMs / 60000, p.durationMs / 1000 % 60) else "video",
            color = Color.White, style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.align(Alignment.TopStart).background(Color(0x99000000)).padding(2.dp),
        )
    }
}

// ---------------------------------------------------------------- Suggestions

@Composable
private fun SuggestionsScreen(state: UiState, kind: Suggestion, vm: AppViewModel, ask: (Confirm) -> Unit) {
    val photos = state.suggestions[kind].orEmpty()
    var selected by rememberSaveable(kind) { mutableStateOf(setOf<Long>()) }
    val haptic = LocalHapticFeedback.current
    val chosen = photos.filter { it.id in selected }
    Column(Modifier.fillMaxSize()) {
    LazyVerticalGrid(
        modifier = Modifier.weight(1f),
        columns = GridCells.Adaptive(110.dp),
        contentPadding = PaddingValues(6.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Column(Modifier.padding(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(kind.description, style = MaterialTheme.typography.bodySmall)
                Text("${photos.size} photos · ${bytes(photos.sumOf { it.size })}. Tap photos to select; press and hold (or ⤢) to view.")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = { selected = photos.map { it.id }.toSet() }) { Text("Select all") }
                    TextButton(onClick = { selected = emptySet() }, enabled = selected.isNotEmpty()) { Text("Clear") }
                }
                if (state.isCloud) {
                    Text(
                        "Open a photo (⤢) to delete it in Google Photos, then tick \"Deleted\".",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        }
        items(photos, key = { it.id }) { p ->
            val on = p.id in selected
            Box(
                Modifier.aspectRatio(1f)
                    .border(if (on) 3.dp else 0.dp, if (on) Danger else Color.Transparent)
                    .combinedClickable(
                        onClick = { selected = if (on) selected - p.id else selected + p.id },
                        onLongClick = { haptic.performHapticFeedback(HapticFeedbackType.LongPress); vm.open(Screen.Viewer(p, photos)) },
                    ),
            ) {
                Thumb(p, Modifier.fillMaxSize())
                if (on) Icon(
                    Icons.Filled.CheckCircle, contentDescription = "Selected", tint = Danger,
                    modifier = Modifier.align(Alignment.TopEnd).padding(3.dp).background(Color.White, MaterialTheme.shapes.extraLarge),
                )
                Text(
                    "⤢", color = Color.White,
                    modifier = Modifier.align(Alignment.BottomEnd).background(Color(0x99000000))
                        .clickable { vm.open(Screen.Viewer(p, photos)) }.padding(horizontal = 8.dp, vertical = 2.dp),
                )
            }
        }
    }
    if (!state.isCloud) ActionBar(if (chosen.isEmpty()) "Tap photos to select" else "${chosen.size} selected · ${bytes(chosen.sumOf { it.size })}") {
                    if (state.canMove) OutlinedButton(enabled = chosen.isNotEmpty(), onClick = {
                        ask(Confirm(
                            "Move ${chosen.size} photo(s) to \"To delete\"?",
                            "They go to Pictures/To delete to delete later. Android will ask you to allow this.",
                            "Move", false,
                        ) { vm.moveTo(chosen, PhotoSource.TO_DELETE_PATH); selected = emptySet() })
                    }) { Text("Move to \"To delete\"") }
                    Button(
                        enabled = chosen.isNotEmpty(),
                        colors = ButtonDefaults.buttonColors(containerColor = Danger),
                        onClick = {
                            ask(Confirm(
                                "Delete ${chosen.size} photo(s)?",
                                whereTheyGo(chosen),
                                "Delete", true,
                            ) { vm.trash(chosen); selected = emptySet() })
                        },
                    ) { Text("Delete selected") }
    }
    }
}

// ---------------------------------------------------------------- Storage overview

@Composable
private fun StorageScreen(state: UiState) {
    val photos = state.photos
    val total = photos.sumOf { it.size }.coerceAtLeast(1)
    val dupBytes = state.groups.sumOf { it.reclaimableBytes }
    val sugg = state.suggestions
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Text("${state.library.label}: ${photos.size} items · ${bytes(total)}", style = MaterialTheme.typography.titleMedium)
            val vids = photos.filter { it.isVideo }
            if (vids.isNotEmpty()) Text("Photos ${bytes(total - vids.sumOf { it.size })} · Videos ${bytes(vids.sumOf { it.size })}")
        }
        item {
            Card(colors = CardDefaults.cardColors(containerColor = Color(0xFFFFF3E0))) {
                Column(Modifier.padding(12.dp).fillMaxWidth()) {
                    Text("Could be freed", fontWeight = FontWeight.Bold)
                    Text("Duplicates: ${bytes(dupBytes)}")
                    sugg.forEach { (k, list) -> Text("${k.label}: ${bytes(list.sumOf { it.size })}") }
                }
            }
        }
        item { Text("By source", fontWeight = FontWeight.SemiBold) }
        items(state.bySource.entries.sortedByDescending { e -> e.value.sumOf { it.size } }, key = { "st_" + it.key.name }) { (src, list) ->
            val b = list.sumOf { it.size }
            Column {
                Row {
                    Text(src.label, Modifier.weight(1f))
                    Text("${list.size} · ${bytes(b)}", style = MaterialTheme.typography.bodySmall)
                }
                LinearProgressIndicator(progress = { b.toFloat() / total }, modifier = Modifier.fillMaxWidth().height(8.dp))
            }
        }
    }
}

// ---------------------------------------------------------------- Settings

@Composable
private fun SettingsScreen(state: UiState, vm: AppViewModel, onSignOut: () -> Unit) {
    val f = state.features
    val set: ((Features) -> Features) -> Unit = { vm.updateFeatures(it) }
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        item {
            Text("Account", style = MaterialTheme.typography.titleMedium)
            if (state.account != null) {
                Text(listOfNotNull(state.accountName, state.account).joinToString(" · "))
                TextButton(onClick = onSignOut) { Text("Sign out") }
            } else Text("Not signed in (test build).", style = MaterialTheme.typography.bodySmall)
            HorizontalDivider()
        }
        item { Text("Features", style = MaterialTheme.typography.titleMedium) }
        item {
            SettingSwitch("Suggestions to clear", "Show photos you may want to delete, below the duplicates.", f.suggestions) { v -> set { it.copy(suggestions = v) } }
        }
        if (f.suggestions) {
            item { SettingSwitch("  Blurry and dark photos", null, f.blurryDark) { v -> set { it.copy(blurryDark = v) } } }
            item {
                SettingSwitch("  Old screenshots", "Older than ${f.screenshotDays} days.", f.oldScreenshots) { v -> set { it.copy(oldScreenshots = v) } }
            }
            if (f.oldScreenshots) item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(start = 16.dp)) {
                    listOf(7, 30, 90, 365).forEach { d ->
                        Choice(f.screenshotDays == d, { set { it.copy(screenshotDays = d) } }, "${d}d")
                    }
                }
            }
            item { SettingSwitch("  WhatsApp forwards and memes", "Images received on WhatsApp.", f.whatsappForwards) { v -> set { it.copy(whatsappForwards = v) } } }
        }
        item { HorizontalDivider() }
        item {
            SettingSwitch(
                "Smart features (on-phone AI)",
                "Smart albums, reading text so different screenshots aren't called copies, and Gemini Nano photo descriptions " +
                    "on phones that have it. Runs only on this phone with Google ML Kit; your photos are never uploaded.",
                f.smartAi,
            ) { v -> set { it.copy(smartAi = v) } }
        }
        item {
            SettingSwitch(
                "Monthly reminder", "Once a month, a reminder to tidy up, with the space you've freed so far.",
                f.monthlyReminder,
            ) { v -> set { it.copy(monthlyReminder = v) } }
        }
        item {
            SettingSwitch("Best shot from bursts", "In look-alike sets, suggest keeping the sharpest photo instead of the biggest.", f.bestShot) { v -> set { it.copy(bestShot = v) } }
        }
        item {
            SettingSwitch("Duplicate videos", "Also look for duplicate videos. Scans take longer.", f.videos) { v -> set { it.copy(videos = v) } }
        }
        item {
            SettingSwitch("Storage overview", "Show how much space each source uses.", f.storageOverview) { v -> set { it.copy(storageOverview = v) } }
        }
        item {
            SettingSwitch(
                "Weekly check", "Once a week, while charging, check this phone and notify you if duplicates take up space. " +
                    "(Google Photos needs a new Takeout export, so it isn't checked automatically.)",
                f.weeklyScan,
            ) { v -> set { it.copy(weeklyScan = v) } }
        }
        item { Text("Changes apply to the next scan; use ⟳ to scan again.", style = MaterialTheme.typography.bodySmall) }
    }
}

@Composable
private fun SettingSwitch(title: String, text: String?, on: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().clickable { onChange(!on) }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.SemiBold)
            text?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
        }
        Switch(checked = on, onCheckedChange = onChange)
    }
}

// ---------------------------------------------------------------- Sign in

@Composable
private fun SignInScreen(state: UiState, onSignIn: () -> Unit, onSkip: () -> Unit) {
    Column(
        Modifier.fillMaxSize().background(Color(0xFFF1F8E9)).padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("Photo Tidy", style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold, color = Green)
        Spacer(Modifier.height(8.dp))
        Text("Find duplicate photos and sort them by source.", style = MaterialTheme.typography.bodyLarge)
        Spacer(Modifier.height(32.dp))
        Button(onClick = onSignIn, modifier = Modifier.fillMaxWidth()) { Text("Sign in with Google") }
        Spacer(Modifier.height(8.dp))
        Text(
            "Uses the Google account already on this phone. Your name and email stay on this phone; your photos are never uploaded.",
            style = MaterialTheme.typography.bodySmall,
        )
        state.signInError?.let {
            Spacer(Modifier.height(12.dp))
            Text(it, color = Danger)
        }
        if (com.phototidy.app.BuildConfig.GOOGLE_WEB_CLIENT_ID.isBlank()) {
            Spacer(Modifier.height(16.dp))
            TextButton(onClick = onSkip) { Text("Continue without signing in (test build)") }
        }
    }
}

/** Option chip: the chosen one is filled green with a tick, the others are plain. */
@Composable
private fun Choice(selected: Boolean, onClick: () -> Unit, text: String, enabled: Boolean = true) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        enabled = enabled,
        label = { Text(text, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal) },
        leadingIcon = if (selected) {
            { Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(18.dp)) }
        } else null,
        colors = FilterChipDefaults.filterChipColors(
            containerColor = Color.White,
            labelColor = Color(0xFF555555),
            selectedContainerColor = Green,
            selectedLabelColor = Color.White,
            selectedLeadingIconColor = Color.White,
        ),
        border = FilterChipDefaults.filterChipBorder(
            enabled = enabled, selected = selected,
            borderColor = Color(0xFFCCCCCC), selectedBorderColor = Green,
        ),
    )
}

// ---------------------------------------------------------------- Google Photos picker

@Composable
private fun PickerPanel(state: UiState, vm: AppViewModel, onPickPhotos: () -> Unit) {
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = Color(0xFFE8F5E9))) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Google Photos", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text(
                "Choose photos in Google Photos (up to 2,000 at a time, for example a whole month) and the app looks for " +
                    "duplicates among everything you've picked so far. Google doesn't let apps delete, so you delete the extras in Google Photos.",
                style = MaterialTheme.typography.bodySmall,
            )
            if (state.pickedCount > 0) Text("Picked so far: ${state.pickedCount} photos.", style = MaterialTheme.typography.bodySmall)
            if (state.scanningThis) {
                ScanProgressView(state)
            } else {
                Button(
                    onClick = onPickPhotos,
                    enabled = !state.scanning && !state.pickerBusy,
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(if (state.pickerBusy) "Opening Google Photos…" else "Choose photos in Google Photos") }
                Text(
                    "Tip: pick about a month at a time; next time pick the month before. Duplicates are found across all your picks.",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            if (state.pickedCount > 0 && !state.scanning) {
                TextButton(onClick = { vm.forgetPicked() }) { Text("Forget picked photos") }
            }
        }
    }
}

/** Bar pinned to the bottom of the screen, so the actions stay in reach while scrolling. */
/**
 * Google Photos can't be changed by apps, so instead of a missing Delete button
 * this bar says why and offers the two ways forward.
 */
@Composable
private fun GooglePhotosBar(vm: AppViewModel) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    ActionBar("No Delete button here: Google doesn't let any app delete from Google Photos. Delete the extras in Google Photos, or switch to This phone to delete directly.") {
        OutlinedButton(onClick = {
            val launch = ctx.packageManager.getLaunchIntentForPackage("com.google.android.apps.photos")
                ?: android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse("https://photos.google.com"))
            runCatching { ctx.startActivity(launch.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }
        }) { Text("Open Google Photos") }
        Button(onClick = {
            vm.setLibrary(com.phototidy.app.data.Library.DEVICE)
        }) { Text("Switch to This phone") }
    }
}

@Composable
private fun ActionBar(summary: String, buttons: @Composable () -> Unit) {
    Surface(shadowElevation = 8.dp, color = Color.White, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
            Text(summary, style = MaterialTheme.typography.labelMedium, color = Color(0xFF555555))
            Spacer(Modifier.height(4.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { buttons() }
        }
    }
}
