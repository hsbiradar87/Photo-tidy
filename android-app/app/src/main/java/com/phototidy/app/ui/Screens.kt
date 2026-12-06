@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.phototidy.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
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
import coil.compose.AsyncImage
import com.phototidy.app.data.DuplicateGroup
import com.phototidy.app.data.DuplicateKind
import com.phototidy.app.data.Photo
import com.phototidy.app.data.TakeoutPlan
import com.phototidy.app.data.Library
import com.phototidy.app.data.PhotoSource
import com.phototidy.app.data.Strictness

private val Green = Color(0xFF2E7D32)
private val Danger = Color(0xFFC62828)

/** A pending "are you sure?" question inside the app, shown before Android's own dialog. */
private data class Confirm(val title: String, val text: String, val button: String, val danger: Boolean, val action: () -> Unit)

@Composable
fun PhotoTidyApp(vm: AppViewModel, onAskPermission: () -> Unit, onPickTakeout: () -> Unit) {
    val state by vm.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    var confirm by remember { mutableStateOf<Confirm?>(null) }
    val ask: (Confirm) -> Unit = { confirm = it }

    LaunchedEffect(state.message) {
        state.message?.let { snackbar.showSnackbar(it); vm.clearMessage() }
    }

    MaterialTheme(colorScheme = lightColorScheme(primary = Green)) {
        val screen = state.screen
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
                        if (state.scanned && !state.scanning && (!state.isCloud || state.takeoutRead > 0)) IconButton(
                            onClick = { if (state.isCloud) vm.regroupTakeout() else vm.scan() },
                        ) {
                            Icon(Icons.Filled.Refresh, contentDescription = "Scan again")
                        }
                    },
                )
            },
        ) { pad ->
            Box(Modifier.padding(pad).fillMaxSize()) {
                when (screen) {
                    Screen.Home -> HomeScreen(state, vm, onAskPermission, onPickTakeout)
                    Screen.Duplicates -> DuplicatesScreen(state, vm, ask)
                    is Screen.Group -> GroupScreen(state, screen.groupId, vm, ask)
                    is Screen.Source -> SourceScreen(state, screen.source, vm, ask)
                    is Screen.Viewer -> ViewerScreen(screen.photo)
                }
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

private fun titleFor(s: Screen, st: UiState) = when (s) {
    Screen.Home -> "Photo Tidy"
    Screen.Duplicates -> "Duplicates (${st.groups.size} sets)"
    is Screen.Group -> "Compare"
    is Screen.Source -> s.source.label
    is Screen.Viewer -> s.photo.name
}

// ---------------------------------------------------------------- Home

@Composable
private fun HomeScreen(state: UiState, vm: AppViewModel, onAskPermission: () -> Unit, onPickTakeout: () -> Unit) {
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Library:", fontWeight = FontWeight.SemiBold)
                Library.entries.forEach { l ->
                    FilterChip(selected = state.library == l, onClick = { vm.setLibrary(l) }, label = { Text(l.label) })
                }
            }
        }
        if (state.scanning && !state.scanningThis) {
            item {
                Text(
                    "A scan of ${state.progress.library?.label} is running in the background.",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }

        if (state.isCloud) {
            item { TakeoutPanel(state, vm, onPickTakeout) }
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
                            FilterChip(
                                selected = state.strictness == s,
                                onClick = { vm.setStrictness(s) },
                                label = { Text(s.label) },
                                enabled = !state.scanning,
                            )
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
                        Button(onClick = { vm.scan() }, enabled = !state.scanning, modifier = Modifier.fillMaxWidth()) {
                            Text(if (state.scanned) "Scan again" else "Scan my photos")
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
                            val done = state.groups.sumOf { g -> g.photos.drop(1).count { it.webUrl in state.cloudDeleted } }
                            Text("${state.groups.size} sets, $extras extra photos, about ${bytes(bytesFree)} to free")
                            Text("$done of $extras extras ticked as deleted in Google Photos")
                            Text("Tap to review →", color = Green)
                        } else {
                            val exact = state.groups.count { it.kind == DuplicateKind.EXACT }
                            Text("${state.groups.size} sets ($exact exact copies, ${state.groups.size - exact} look-alikes)")
                            Text("$extras extra photos, about ${bytes(bytesFree)} could be freed")
                            Text("Tap to review →", color = Green)
                        }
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
                        AsyncImage(
                            model = list.first().uri, contentDescription = null,
                            contentScale = ContentScale.Crop, modifier = Modifier.size(56.dp),
                        )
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
                    val done = extras.count { it.webUrl in state.cloudDeleted }
                    Text(
                        "Google doesn't let apps delete from Google Photos, so open each extra there and delete it, then tick it here. $done of ${extras.size} done.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                } else FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = {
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
                                "This frees about ${bytes(extras.sumOf { it.size })}. They go to the phone's trash, where they can be restored for about 30 days. Android will ask you to confirm.",
                                "Delete", true,
                            ) { vm.trash(extras) })
                        },
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = Danger),
                        border = BorderStroke(1.dp, Danger),
                    ) { Text("Delete all extras") }
                }
            }
        }
        LazyColumn(contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(state.groups, key = { it.id }) { g -> GroupRow(g, state.cloudDeleted) { vm.open(Screen.Group(g.id)) } }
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
                        AsyncImage(
                            model = p.uri, contentDescription = p.name,
                            contentScale = ContentScale.Crop, modifier = Modifier.size(88.dp),
                        )
                        if (p.id == g.photos[0].id) KeepMark(Modifier.align(Alignment.TopEnd))
                        else if (p.webUrl != null && p.webUrl in deleted) Text(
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
        Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(if (state.scanning) "Updating…" else "This set is sorted out. 🎉")
            if (!state.scanning) Button(onClick = { vm.back() }) { Text("Back to the list") }
        }
        return
    }
    var keep by remember(groupId) { mutableStateOf(setOf(group.photos[0].id)) }
    val others = group.photos.filter { it.id !in keep }

    LazyVerticalGrid(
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
                ) else FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(enabled = others.isNotEmpty(), onClick = {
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
                                "They go to the phone's trash (restorable for about 30 days). Android will ask you to confirm.",
                                "Delete", true,
                            ) { vm.trash(others) })
                        },
                    ) { Text("Delete others") }
                }
            }
        }
        items(group.photos, key = { it.id }) { p ->
            val kept = p.id in keep
            Card(
                border = if (kept) BorderStroke(3.dp, Green) else null,
                colors = CardDefaults.cardColors(containerColor = if (kept) Color(0xFFE8F5E9) else Color(0xFFF5F5F5)),
            ) {
                Box {
                    AsyncImage(
                        model = p.uri, contentDescription = p.name, contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxWidth().aspectRatio(0.8f).background(Color.Black)
                            .clickable { vm.open(Screen.Viewer(p)) },
                    )
                    IconButton(
                        onClick = { keep = if (kept) keep - p.id else keep + p.id },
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
                if (p.isCloud && !kept) CloudActions(p, p.webUrl in state.cloudDeleted) { vm.toggleCloudDeleted(p) }
            }
        }
    }
}

/** "Open in Google Photos" + "Deleted" tick for a photo from the Google Photos library. */
@Composable
private fun CloudActions(p: Photo, deleted: Boolean, onToggle: () -> Unit) {
    val uri = LocalUriHandler.current
    Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        TextButton(onClick = { p.webUrl?.let { uri.openUri(it) } }) { Text("Open in Google Photos", color = Danger) }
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

    LazyVerticalGrid(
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
                } else if (notSorted.isEmpty()) {
                    Text("All of these are already in the folder ${target.trimEnd('/')}.", style = MaterialTheme.typography.bodySmall)
                } else {
                    Text(
                        "Sorting moves them into the folder ${target.trimEnd('/')}. It shows up as its own album in your gallery and in Google Photos under \"Photos on device\".",
                        style = MaterialTheme.typography.bodySmall,
                    )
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
        items(photos, key = { it.id }) { p ->
            AsyncImage(
                model = p.uri, contentDescription = p.name, contentScale = ContentScale.Crop,
                modifier = Modifier.aspectRatio(1f).clickable { vm.open(Screen.Viewer(p)) },
            )
        }
    }
}

// ---------------------------------------------------------------- Full-size view

@Composable
private fun ViewerScreen(p: Photo) {
    Column(Modifier.fillMaxSize().background(Color.Black)) {
        AsyncImage(
            model = p.uri, contentDescription = p.name, contentScale = ContentScale.Fit,
            modifier = Modifier.weight(1f).fillMaxWidth(),
        )
        Card(Modifier.fillMaxWidth()) {
            PhotoDetails(p, Modifier.padding(12.dp))
            p.webUrl?.let { url ->
                val uri = LocalUriHandler.current
                TextButton(onClick = { uri.openUri(url) }, modifier = Modifier.padding(horizontal = 4.dp)) { Text("Open in Google Photos") }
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
    var mode by remember { mutableStateOf(PassMode.BATCH) }
    var batch by remember { mutableStateOf(2000) }
    val thisYear = remember { java.util.Calendar.getInstance().get(java.util.Calendar.YEAR) }
    var fromYear by remember { mutableStateOf(thisYear) }
    var fromMonth by remember { mutableStateOf(1) }
    var toYear by remember { mutableStateOf(thisYear) }
    var toMonth by remember { mutableStateOf(12) }

    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Google Photos", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text(
                "Google doesn't let apps scan your Google Photos directly, so the app reads a Google Takeout export. " +
                    "Nothing is uploaded or changed in Google Photos.",
                style = MaterialTheme.typography.bodySmall,
            )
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
                    FilterChip(selected = mode == m, onClick = { mode = m }, label = { Text(m.label) })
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
                            FilterChip(selected = batch == n, onClick = { batch = n }, label = { Text("%,d".format(n)) })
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
