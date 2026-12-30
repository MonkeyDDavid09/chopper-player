package com.chopper.player.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.chopper.player.data.MediaGroup
import com.chopper.player.data.MediaItem
import com.chopper.player.data.MediaType
import kotlinx.coroutines.launch

enum class Tab(val label: String) {
    HOME("Home"), MOVIES("Movies"), SHOWS("Shows"), ANIME("Anime"),
    FOLDERS("Folders"), SETTINGS("Settings")
}

@Composable
fun ChopperRoot(controller: LibraryController, inPip: Boolean, externalItem: MediaItem?) {
    val scope = rememberCoroutineScope()
    var tab by remember { mutableStateOf(Tab.HOME) }
    var selectedGroupKey by remember { mutableStateOf<String?>(null) }
    var playingId by remember { mutableStateOf<String?>(null) }
    var externalPlaying by remember { mutableStateOf<MediaItem?>(null) }
    var searchQuery by remember { mutableStateOf("") }
    var showEditHome by remember { mutableStateOf(false) }
    var showLicenses by remember { mutableStateOf(false) }

    LaunchedEffect(externalItem?.id) {
        if (externalItem != null) externalPlaying = externalItem
    }
    LaunchedEffect(Unit) {
        controller.loadCached()
        if (controller.store.folderUri != null) controller.refresh(scope)
    }

    val folderPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { uri: Uri? ->
        if (uri != null) controller.onFolderPicked(scope, uri)
    }

    // Player takes over the whole screen.
    val playingItem = externalPlaying ?: controller.items.firstOrNull { it.id == playingId }
    if (playingItem != null) {
        val group = controller.groups().firstOrNull { g -> g.items.any { it.id == playingItem.id } }
        val episodes = group?.sortedEpisodes ?: listOf(playingItem)
        val index = episodes.indexOfFirst { it.id == playingItem.id }
        val next = episodes.getOrNull(index + 1)
        key(playingItem.id) {
            PlayerScreen(
                item = playingItem,
                nextItem = next,
                store = controller.store,
                subtitleClient = controller.subtitleClient,
                inPip = inPip,
                onBack = { playingId = null; externalPlaying = null },
                onNext = { if (next != null) playingId = next.id },
                onProgress = { item, pos, dur, watched ->
                    controller.updateProgress(item, pos, dur, watched)
                },
            )
        }
        return
    }

    val version = controller.version // read to recompose on library changes
    val groups = remember(version, controller.items) { controller.groups() }
    val selectedGroup = groups.firstOrNull { it.key == selectedGroupKey }

    Scaffold(
        bottomBar = {
            if (selectedGroup == null) {
                NavigationBar(containerColor = Color(0xFF10151F)) {
                    Tab.entries.forEach { t ->
                        NavigationBarItem(
                            selected = tab == t,
                            onClick = { tab = t; searchQuery = "" },
                            icon = {
                                Icon(
                                    when (t) {
                                        Tab.HOME -> Icons.Default.Home
                                        Tab.MOVIES -> Icons.Default.Movie
                                        Tab.SHOWS -> Icons.Default.Tv
                                        Tab.ANIME -> Icons.Default.Animation
                                        Tab.FOLDERS -> Icons.Default.Folder
                                        Tab.SETTINGS -> Icons.Default.Settings
                                    },
                                    contentDescription = t.label,
                                )
                            },
                            label = { Text(t.label, fontSize = 11.sp) },
                        )
                    }
                }
            }
        },
        containerColor = Color(0xFF0B0E14),
    ) { padding ->
        Box(modifier = Modifier.padding(padding).fillMaxSize()) {
            when {
                showLicenses -> LicensesScreen(onBack = { showLicenses = false })
                showEditHome -> EditHomeScreen(
                    controller = controller,
                    onBack = { showEditHome = false },
                )
                selectedGroup != null -> DetailScreen(
                    controller = controller,
                    group = selectedGroup,
                    onBack = { selectedGroupKey = null },
                    onPlay = { playingId = it.id },
                )
                tab == Tab.HOME -> HomeScreen(
                    controller = controller,
                    groups = groups,
                    searchQuery = searchQuery,
                    onSearchChange = { searchQuery = it },
                    onGroupClick = { selectedGroupKey = it.key },
                    onPlay = { playingId = it.id },
                    onPickFolder = { folderPicker.launch(null) },
                    onEditHome = { showEditHome = true },
                )
                tab == Tab.MOVIES || tab == Tab.SHOWS || tab == Tab.ANIME -> LibraryGridScreen(
                    title = tab.label,
                    groups = groups.filter {
                        when (tab) {
                            Tab.MOVIES -> it.type == MediaType.MOVIE
                            Tab.SHOWS -> it.type == MediaType.SHOW
                            else -> it.type == MediaType.ANIME
                        }
                    },
                    posterScale = controller.store.posterScale,
                    onGroupClick = { selectedGroupKey = it.key },
                    emptyText = "No ${tab.label.lowercase()} yet. " +
                        "Add files to your folder and tap refresh on Home.",
                )
                tab == Tab.FOLDERS -> FoldersScreen(
                    controller = controller,
                    onPickFolder = { folderPicker.launch(null) },
                    onPlay = { playingId = it.id },
                    onGroupClick = { selectedGroupKey = it.key },
                )
                tab == Tab.SETTINGS -> SettingsScreen(
                    controller = controller,
                    onPickFolder = { folderPicker.launch(null) },
                    onLicenses = { showLicenses = true },
                )
            }

            // Status toast
            controller.status?.let { status ->
                Surface(
                    modifier = Modifier.align(Alignment.BottomCenter)
                        .padding(horizontal = 16.dp, vertical = 12.dp)
                        .clickable { controller.updateStatus(null) },
                    shape = RoundedCornerShape(12.dp),
                    color = Color(0xFF1E293B),
                    shadowElevation = 6.dp,
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (controller.busy) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp), strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            Spacer(Modifier.width(10.dp))
                        }
                        Text(status, color = Color.White, fontSize = 13.sp)
                    }
                }
                LaunchedEffect(status, controller.busy) {
                    if (!controller.busy) {
                        kotlinx.coroutines.delay(6000)
                        if (controller.status == status) controller.updateStatus(null)
                    }
                }
            }
        }
    }
}

@Composable
fun HomeScreen(
    controller: LibraryController,
    groups: List<MediaGroup>,
    searchQuery: String,
    onSearchChange: (String) -> Unit,
    onGroupClick: (MediaGroup) -> Unit,
    onPlay: (MediaItem) -> Unit,
    onPickFolder: () -> Unit,
    onEditHome: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var searchOpen by remember { mutableStateOf(false) }
    val sections = remember(controller.version) { controller.store.homeSections() }
    val posterScale = controller.store.posterScale

    fun sectionGroups(id: String): List<MediaGroup> = when (id) {
        "continue" -> groups.filter { it.continueItem != null }
            .sortedByDescending { it.continueItem!!.progressMs }
        "recent" -> groups.sortedByDescending { it.latestAdded }.take(30)
        "movies" -> groups.filter { it.type == MediaType.MOVIE }.sortedBy { it.title.lowercase() }
        "shows" -> groups.filter { it.type == MediaType.SHOW }.sortedBy { it.title.lowercase() }
        "anime" -> groups.filter { it.type == MediaType.ANIME }.sortedBy { it.title.lowercase() }
        "unmatched" -> groups.filter { g -> g.items.any { !it.isMatched } }
        else -> emptyList()
    }

    LazyColumn(modifier = Modifier.fillMaxSize()) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    Icons.Default.PlayCircle, contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(30.dp),
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    "Chopper Player", color = Color.White, fontSize = 21.sp,
                    fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f),
                )
                IconButton(onClick = { searchOpen = !searchOpen; if (!searchOpen) onSearchChange("") }) {
                    Icon(Icons.Default.Search, "Search library", tint = Color.White)
                }
                IconButton(onClick = onEditHome) {
                    Icon(Icons.Default.Tune, "Edit home screen", tint = Color.White)
                }
                IconButton(onClick = { controller.refresh(scope) }) {
                    Icon(Icons.Default.Refresh, "Rescan folder", tint = Color.White)
                }
            }
            if (searchOpen) {
                OutlinedTextField(
                    value = searchQuery, onValueChange = onSearchChange,
                    placeholder = { Text("Search movies, shows, anime…") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = Color.White, unfocusedTextColor = Color.White,
                    ),
                )
                Spacer(Modifier.height(12.dp))
            }
        }

        if (controller.items.isEmpty() && !controller.busy) {
            item {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Icon(
                        Icons.Default.VideoLibrary, contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(64.dp),
                    )
                    Spacer(Modifier.height(16.dp))
                    Text(
                        "Your local library, beautifully scraped",
                        color = Color.White, fontSize = 19.sp, fontWeight = FontWeight.Bold,
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "Pick the folder where your videos live — even if everything is in one folder. " +
                            "Chopper Player recognises each file by its filename, fetches posters and " +
                            "details, and plays MKV and everything else with the mpv engine.",
                        color = Color(0xFF9FB0C9), fontSize = 14.sp,
                    )
                    Spacer(Modifier.height(20.dp))
                    Button(onClick = onPickFolder) {
                        Icon(Icons.Default.FolderOpen, contentDescription = null)
                        Text("  Pick videos folder")
                    }
                }
            }
            return@LazyColumn
        }

        if (searchQuery.isNotBlank()) {
            val results = groups.filter {
                it.title.contains(searchQuery, ignoreCase = true) ||
                    it.items.any { item -> item.fileName.contains(searchQuery, ignoreCase = true) }
            }
            item {
                Text(
                    "${results.size} results", color = Color.White, fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
            items(results.chunked(3)) { row ->
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    row.forEach { group ->
                        PosterCard(
                            group = group, width = 108.dp * posterScale,
                            modifier = Modifier.weight(1f),
                            onClick = { onGroupClick(group) },
                        )
                    }
                    repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
            return@LazyColumn
        }

        // Hero: continue watching or most recent, with backdrop.
        val hero = sectionGroups("continue").firstOrNull() ?: sectionGroups("recent").firstOrNull()
        if (hero != null) {
            item {
                Box(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)
                        .height(210.dp).clip(RoundedCornerShape(18.dp))
                        .clickable { onGroupClick(hero) }
                ) {
                    PosterImage(
                        url = hero.backdropUrl ?: hero.posterUrl, title = hero.title,
                        modifier = Modifier.fillMaxSize(), maxWidth = 900,
                    )
                    Box(
                        modifier = Modifier.fillMaxSize().background(
                            Brush.verticalGradient(
                                listOf(Color.Transparent, Color(0xDD000000)),
                                startY = 120f,
                            )
                        )
                    )
                    Column(
                        modifier = Modifier.align(Alignment.BottomStart).padding(16.dp)
                    ) {
                        Text(
                            hero.title, color = Color.White, fontSize = 22.sp,
                            fontWeight = FontWeight.Bold, maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            listOfNotNull(
                                hero.year?.toString(),
                                hero.rating?.let { "★ %.1f".format(it) },
                                if (hero.isShow) "${hero.episodeCount} episodes" else null,
                            ).joinToString(" · "),
                            color = Color(0xFFD6DEEA), fontSize = 13.sp,
                        )
                        Spacer(Modifier.height(10.dp))
                        Button(onClick = {
                            val target = hero.continueItem ?: hero.sortedEpisodes.first()
                            onPlay(target)
                        }) {
                            Icon(Icons.Default.PlayArrow, contentDescription = null)
                            Text(if (hero.continueItem != null) "  Resume" else "  Play")
                        }
                    }
                }
                Spacer(Modifier.height(18.dp))
            }
        }

        sections.filter { it.visible }.forEach { section ->
            val sectionItems = sectionGroups(section.id)
            if (sectionItems.isNotEmpty()) {
                item {
                    Text(
                        section.title, color = Color.White, fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    )
                }
                item {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        items(sectionItems, key = { it.key }) { group ->
                            PosterCard(
                                group = group, width = 118.dp * posterScale,
                                onClick = { onGroupClick(group) },
                            )
                        }
                    }
                    Spacer(Modifier.height(14.dp))
                }
            }
        }
        item { Spacer(Modifier.height(24.dp)) }
    }
}

@Composable
fun PosterCard(
    group: MediaGroup,
    width: androidx.compose.ui.unit.Dp,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Column(modifier = modifier.width(width).clickable { onClick() }) {
        Box(
            modifier = Modifier.fillMaxWidth().aspectRatio(2f / 3f)
                .clip(RoundedCornerShape(12.dp))
        ) {
            PosterImage(url = group.posterUrl, title = group.title, modifier = Modifier.fillMaxSize())
            if (group.watchedCount > 0 && group.watchedCount == group.episodeCount) {
                Box(
                    modifier = Modifier.align(Alignment.TopEnd).padding(6.dp)
                        .background(Color(0xCC000000), RoundedCornerShape(50)).padding(4.dp)
                ) {
                    Icon(
                        Icons.Default.Check, contentDescription = "Watched",
                        tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(14.dp),
                    )
                }
            }
            val continueItem = group.continueItem
            if (continueItem != null) {
                LinearProgressIndicator(
                    progress = { continueItem.progressFraction },
                    modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(4.dp),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = Color(0x66000000),
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            group.title, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
            maxLines = 2, overflow = TextOverflow.Ellipsis,
        )
        Text(
            listOfNotNull(
                group.year?.toString(),
                group.rating?.let { "★ %.1f".format(it) },
                if (group.isShow) "${group.episodeCount} ep" else null,
            ).joinToString(" · "),
            color = Color(0xFF8FA1BC), fontSize = 11.sp, maxLines = 1,
        )
    }
}

@Composable
fun LibraryGridScreen(
    title: String,
    groups: List<MediaGroup>,
    posterScale: Float,
    onGroupClick: (MediaGroup) -> Unit,
    emptyText: String,
) {
    var sort by remember { mutableStateOf("Title") }
    val sorted = when (sort) {
        "Year" -> groups.sortedByDescending { it.year ?: 0 }
        "Rating" -> groups.sortedByDescending { it.rating ?: 0.0 }
        "Recent" -> groups.sortedByDescending { it.latestAdded }
        else -> groups.sortedBy { it.title.lowercase() }
    }
    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                title, color = Color.White, fontSize = 21.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f),
            )
            Text("${groups.size}", color = Color(0xFF8FA1BC), fontSize = 14.sp)
        }
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(listOf("Title", "Year", "Rating", "Recent")) { option ->
                FilterChip(
                    selected = sort == option,
                    onClick = { sort = option },
                    label = { Text(option) },
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        if (sorted.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
                Text(emptyText, color = Color(0xFF9FB0C9), fontSize = 14.sp)
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 118.dp * posterScale),
                contentPadding = PaddingValues(16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                gridItems(sorted, key = { it.key }) { group ->
                    PosterCard(
                        group = group, width = 118.dp * posterScale,
                        modifier = Modifier.fillMaxWidth(),
                        onClick = { onGroupClick(group) },
                    )
                }
            }
        }
    }
}
