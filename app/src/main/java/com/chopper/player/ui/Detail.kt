package com.chopper.player.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.chopper.player.data.MatchCandidate
import com.chopper.player.data.MediaGroup
import com.chopper.player.data.MediaItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun DetailScreen(
    controller: LibraryController,
    group: MediaGroup,
    onBack: () -> Unit,
    onPlay: (MediaItem) -> Unit,
) {
    val first = group.first
    var fixItem by remember { mutableStateOf<MediaItem?>(null) }
    val resume = group.continueItem
    val playTarget = resume ?: group.sortedEpisodes.firstOrNull { !it.watched }
        ?: group.sortedEpisodes.first()

    LazyColumn(modifier = Modifier.fillMaxSize()) {
        item {
            Box(modifier = Modifier.fillMaxWidth().height(260.dp)) {
                PosterImage(
                    url = group.backdropUrl ?: group.posterUrl, title = group.title,
                    modifier = Modifier.fillMaxSize(), maxWidth = 1000,
                )
                Box(
                    modifier = Modifier.fillMaxSize().background(
                        Brush.verticalGradient(listOf(Color(0x55000000), Color(0xFF0B0E14)), startY = 200f)
                    )
                )
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.align(Alignment.TopStart).padding(10.dp)
                        .background(Color(0x88000000), RoundedCornerShape(50)),
                ) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = Color.White) }
            }
            Row(modifier = Modifier.padding(horizontal = 16.dp)) {
                Box(
                    modifier = Modifier.width(110.dp).aspectRatio(2f / 3f)
                        .clip(RoundedCornerShape(12.dp))
                ) {
                    PosterImage(url = group.posterUrl, title = group.title, modifier = Modifier.fillMaxSize())
                }
                Spacer(Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(group.title, color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        listOfNotNull(
                            group.year?.toString(),
                            first.type.name.lowercase().replaceFirstChar { it.uppercase() },
                            first.rating?.let { "★ %.1f".format(it) },
                            first.runtimeMin?.let { "$it min" },
                            if (group.isShow) "${group.episodeCount} episodes" else null,
                            first.matchSource?.let { "via $it" },
                        ).joinToString(" · "),
                        color = Color(0xFF9FB0C9), fontSize = 13.sp,
                    )
                    if (first.genres.isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        Text(first.genres.joinToString(" · "), color = Color(0xFFD6DEEA), fontSize = 13.sp)
                    }
                    if (!first.isMatched) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "Not matched yet — poster/details may be missing. Use Fix match.",
                            color = MaterialTheme.colorScheme.primary, fontSize = 13.sp,
                        )
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
            Row(
                modifier = Modifier.padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Button(onClick = { onPlay(playTarget) }, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Default.PlayArrow, contentDescription = null)
                    Text(
                        when {
                            resume != null && resume.season != null ->
                                "  Resume S${resume.season} E${resume.episode}"
                            resume != null -> "  Resume"
                            group.isShow -> "  Play"
                            else -> "  Play"
                        }
                    )
                }
                OutlinedButton(onClick = { fixItem = playTarget }) {
                    Icon(Icons.Default.Build, contentDescription = null)
                    Text("  Fix match")
                }
                IconButton(onClick = {
                    val allWatched = group.items.all { it.watched }
                    group.items.forEach { it.watched = !allWatched }
                    controller.save(); controller.bump()
                }) {
                    Icon(
                        if (group.items.all { it.watched }) Icons.Default.CheckCircle
                        else Icons.Default.RadioButtonUnchecked,
                        contentDescription = "Toggle watched",
                        tint = Color.White,
                    )
                }
            }
            first.overview?.let { overview ->
                Spacer(Modifier.height(16.dp))
                Text(
                    overview, color = Color(0xFFD6DEEA), fontSize = 14.sp,
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
            }
            Spacer(Modifier.height(20.dp))
            Text(
                if (group.isShow) "Episodes" else "Files",
                color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 16.dp),
            )
            Spacer(Modifier.height(8.dp))
        }

        items(group.sortedEpisodes, key = { it.id }) { item ->
            Row(
                modifier = Modifier.fillMaxWidth().clickable { onPlay(item) }
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier.width(96.dp).aspectRatio(16f / 9f)
                        .clip(RoundedCornerShape(8.dp))
                ) {
                    PosterImage(
                        url = item.stillUrl ?: group.backdropUrl ?: group.posterUrl,
                        title = item.episodeTitle ?: group.title,
                        modifier = Modifier.fillMaxSize(), maxWidth = 400,
                    )
                    if (item.progressFraction > 0f && !item.watched) {
                        LinearProgressIndicator(
                            progress = { item.progressFraction },
                            modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(3.dp),
                            color = MaterialTheme.colorScheme.primary,
                            trackColor = Color(0x66000000),
                        )
                    }
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    val epLabel = when {
                        item.season != null && item.episode != null ->
                            "S${item.season} E${item.episode}" +
                                (item.parsed.episodeEnd?.let { "-E$it" } ?: "")
                        item.episode != null -> "Episode ${item.episode}"
                        else -> item.parsed.quality ?: "Video"
                    }
                    Text(
                        listOfNotNull(epLabel, item.episodeTitle).joinToString(" · "),
                        color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                        maxLines = 2, overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        listOfNotNull(
                            item.parsed.quality,
                            item.parsed.languages.joinToString("/").ifBlank { null },
                            formatSize(item.sizeBytes).ifBlank { null },
                            if (item.durationMs > 0) formatDuration(item.durationMs) else null,
                            if (item.watched) "Watched" else null,
                            if (!item.isMatched) "Unmatched" else null,
                        ).joinToString(" · "),
                        color = Color(0xFF8FA1BC), fontSize = 12.sp, maxLines = 1,
                    )
                    Text(
                        item.fileName, color = Color(0xFF5F718C), fontSize = 11.sp,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
                IconButton(onClick = { fixItem = item }) {
                    Icon(Icons.Default.Build, "Fix match for this file", tint = Color(0xFF9FB0C9))
                }
                IconButton(onClick = { controller.toggleWatched(item) }) {
                    Icon(
                        if (item.watched) Icons.Default.CheckCircle
                        else Icons.Default.RadioButtonUnchecked,
                        contentDescription = "Toggle watched",
                        tint = if (item.watched) MaterialTheme.colorScheme.primary else Color(0xFF9FB0C9),
                    )
                }
            }
            HorizontalDivider(
                color = Color(0xFF1A2130),
                modifier = Modifier.padding(horizontal = 16.dp),
            )
        }
        item { Spacer(Modifier.height(28.dp)) }
    }

    fixItem?.let { item ->
        FixMatchDialog(
            controller = controller,
            item = item,
            onDismiss = { fixItem = null },
        )
    }
}

@Composable
fun FixMatchDialog(
    controller: LibraryController,
    item: MediaItem,
    onDismiss: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var query by remember(item.id) { mutableStateOf(item.parsed.title) }
    var results by remember { mutableStateOf<List<MatchCandidate>>(emptyList()) }
    var searching by remember { mutableStateOf(false) }
    var searched by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf<MatchCandidate?>(null) }
    var targetSeason by remember(item.id) {
        mutableStateOf((item.season ?: 1).toString())
    }
    var targetEpisode by remember(item.id) {
        mutableStateOf((item.episode ?: 1).toString())
    }
    val siblings = remember(controller.version, item.id) {
        controller.scraper.siblingCount(controller.items, item)
    }

    fun doSearch() {
        searching = true; searched = true; selected = null
        scope.launch {
            results = withContext(Dispatchers.IO) {
                controller.metadata.searchAll(query, item.parsed.year, item.parsed.isEpisode)
            }
            searching = false
        }
    }
    LaunchedEffect(item.id) { doSearch() }

    fun apply(candidate: MatchCandidate, toSiblings: Boolean) {
        val seasonOffset = if (item.parsed.isEpisode) {
            (targetSeason.toIntOrNull() ?: (item.season ?: 1)) - (item.parsed.season ?: 1)
        } else 0
        val episodeOffset = if (item.parsed.isEpisode) {
            (targetEpisode.toIntOrNull() ?: (item.episode ?: 1)) -
                (item.parsed.episode ?: item.parsed.absoluteEpisode ?: 1)
        } else 0
        scope.launch {
            val changed = withContext(Dispatchers.IO) {
                controller.scraper.manualFix(
                    controller.items, item, candidate, toSiblings, seasonOffset, episodeOffset
                )
            }
            controller.save(); controller.bump()
            controller.updateStatus(
                if (changed > 1) "Fixed $changed files as ${candidate.title}. Pattern remembered."
                else "Fixed as ${candidate.title}. Pattern remembered for future files."
            )
            onDismiss()
        }
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(20.dp)) {
                Text("Fix match", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(4.dp))
                Text(
                    item.fileName, fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2,
                )
                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = query, onValueChange = { query = it },
                        label = { Text("Title to search") }, singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(8.dp))
                    Button(onClick = { doSearch() }, enabled = !searching) { Text("Search") }
                }
                if (item.parsed.isEpisode) {
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedTextField(
                            value = targetSeason,
                            onValueChange = { targetSeason = it.filter { c -> c.isDigit() } },
                            label = { Text("Season") }, singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                        OutlinedTextField(
                            value = targetEpisode,
                            onValueChange = { targetEpisode = it.filter { c -> c.isDigit() } },
                            label = { Text("Episode") }, singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    Text(
                        "Correct the season/episode if numbering is offset — the same offset " +
                            "is applied to the remaining episodes.",
                        fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.height(12.dp))
                when {
                    searching -> Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(modifier = Modifier.size(20.dp))
                        Text("  Searching TMDB/TVMaze/AniList…")
                    }
                    searched && results.isEmpty() ->
                        Text("No results. Try a shorter or alternate title.")
                    else -> LazyColumn(modifier = Modifier.heightIn(max = 320.dp)) {
                        items(results) { candidate ->
                            Row(
                                modifier = Modifier.fillMaxWidth()
                                    .clickable { selected = candidate }
                                    .background(
                                        if (selected == candidate) {
                                            MaterialTheme.colorScheme.primaryContainer
                                        } else Color.Transparent,
                                        RoundedCornerShape(10.dp),
                                    )
                                    .padding(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Box(
                                    modifier = Modifier.width(44.dp).aspectRatio(2f / 3f)
                                        .clip(RoundedCornerShape(6.dp))
                                ) {
                                    PosterImage(
                                        url = candidate.posterUrl, title = candidate.title,
                                        modifier = Modifier.fillMaxSize(), maxWidth = 200,
                                    )
                                }
                                Spacer(Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        candidate.title, fontWeight = FontWeight.SemiBold,
                                        maxLines = 2, overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        listOfNotNull(
                                            candidate.year?.toString(),
                                            candidate.type.name.lowercase(),
                                            candidate.source,
                                            candidate.rating?.let { "★ %.1f".format(it) },
                                        ).joinToString(" · "),
                                        fontSize = 12.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                RadioButton(selected = selected == candidate, onClick = null)
                            }
                        }
                    }
                }
                Spacer(Modifier.height(14.dp))
                val chosen = selected
                if (siblings > 0) {
                    Button(
                        onClick = { chosen?.let { apply(it, true) } },
                        enabled = chosen != null,
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("Apply to this + $siblings remaining episodes") }
                    Spacer(Modifier.height(8.dp))
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                ) {
                    TextButton(onClick = onDismiss) { Text("Cancel") }
                    if (siblings > 0) {
                        TextButton(
                            onClick = { chosen?.let { apply(it, false) } },
                            enabled = chosen != null,
                        ) { Text("Only this file") }
                    } else {
                        Button(
                            onClick = { chosen?.let { apply(it, false) } },
                            enabled = chosen != null,
                        ) { Text("Apply") }
                    }
                }
            }
        }
    }
}

@Composable
fun FoldersScreen(
    controller: LibraryController,
    onPickFolder: () -> Unit,
    onPlay: (MediaItem) -> Unit,
    onGroupClick: (MediaGroup) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var fixItem by remember { mutableStateOf<MediaItem?>(null) }
    val groupsByItem = remember(controller.version) {
        controller.groups().flatMap { g -> g.items.map { it.id to g } }.toMap()
    }
    LazyColumn(modifier = Modifier.fillMaxSize()) {
        item {
            Text(
                "Folders", color = Color.White, fontSize = 21.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            )
            val folders = remember(controller.version) { controller.store.folders() }
            folders.forEach { folder ->
                Surface(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp).fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp), color = Color(0xFF141B28),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            Icons.Default.Folder, contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                        )
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                folder.label,
                                color = Color.White, fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                "recognised by filename only",
                                color = Color(0xFF8FA1BC), fontSize = 12.sp,
                            )
                        }
                        IconButton(onClick = { controller.removeFolder(scope, folder.uri) }) {
                            Icon(Icons.Default.Delete, "Remove folder", tint = Color(0xFF9FB0C9))
                        }
                    }
                }
            }
            if (folders.isEmpty()) {
                Surface(
                    modifier = Modifier.padding(horizontal = 16.dp).fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp), color = Color(0xFF141B28),
                ) {
                    Text(
                        "No folder picked yet",
                        color = Color(0xFF9FB0C9),
                        modifier = Modifier.padding(16.dp),
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            Surface(
                modifier = Modifier.padding(horizontal = 16.dp).fillMaxWidth(),
                shape = RoundedCornerShape(14.dp), color = Color(0xFF141B28),
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        "${folders.size} folder${if (folders.size == 1) "" else "s"} · " +
                            "${controller.items.size} videos",
                        color = Color(0xFF8FA1BC), fontSize = 12.sp,
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(onClick = onPickFolder) { Text("Add folder") }
                        OutlinedButton(
                            onClick = { controller.refresh(scope) },
                            enabled = folders.isNotEmpty() && !controller.busy,
                        ) { Text("Rescan") }
                        OutlinedButton(
                            onClick = { controller.refresh(scope, forceRescrape = true) },
                            enabled = folders.isNotEmpty() && !controller.busy,
                        ) { Text("Re-scrape all") }
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
            Text(
                "All files", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 16.dp),
            )
            Spacer(Modifier.height(8.dp))
        }
        items(controller.items.sortedBy { it.fileName.lowercase() }, key = { it.id }) { item ->
            Row(
                modifier = Modifier.fillMaxWidth().clickable { onPlay(item) }
                    .padding(horizontal = 16.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    Icons.Default.Movie, contentDescription = null,
                    tint = if (item.isMatched) Color(0xFF9FB0C9) else MaterialTheme.colorScheme.primary,
                )
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        item.fileName, color = Color.White, fontSize = 13.sp,
                        maxLines = 2, overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        listOfNotNull(
                            if (item.isMatched) "→ ${item.displayTitle}" else "Unmatched",
                            item.parsed.quality,
                            formatSize(item.sizeBytes).ifBlank { null },
                        ).joinToString(" · "),
                        color = Color(0xFF8FA1BC), fontSize = 12.sp,
                    )
                }
                IconButton(onClick = { fixItem = item }) {
                    Icon(Icons.Default.Build, "Fix match", tint = Color(0xFF9FB0C9))
                }
                groupsByItem[item.id]?.let { group ->
                    IconButton(onClick = { onGroupClick(group) }) {
                        Icon(Icons.Default.Info, "Details", tint = Color(0xFF9FB0C9))
                    }
                }
            }
            HorizontalDivider(color = Color(0xFF1A2130), modifier = Modifier.padding(horizontal = 16.dp))
        }
        item { Spacer(Modifier.height(24.dp)) }
    }
    fixItem?.let { item ->
        FixMatchDialog(controller = controller, item = item, onDismiss = { fixItem = null })
    }
}
