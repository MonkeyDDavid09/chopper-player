package com.chopper.player.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.chopper.player.data.Credit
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
    var showAllEpisodes by remember(group.key) { mutableStateOf(false) }
    val seasons = remember(group.key, controller.version) {
        group.sortedEpisodes.mapNotNull { it.season }.distinct().sorted()
    }
    var selectedSeason by remember(group.key) { mutableIntStateOf(seasons.firstOrNull() ?: 1) }
    val activeSeason = if (seasons.contains(selectedSeason)) selectedSeason else seasons.firstOrNull() ?: 1
    val resume = group.continueItem
    val playTarget = resume ?: group.sortedEpisodes.firstOrNull { !it.watched }
        ?: group.sortedEpisodes.first()
    val seasonEpisodes = remember(group.key, controller.version, activeSeason) {
        if (seasons.isEmpty()) group.sortedEpisodes
        else group.sortedEpisodes.filter { it.season == activeSeason }
    }
    val allWatched = group.items.all { it.watched }
    val toggleAllWatched: () -> Unit = {
        group.items.forEach { it.watched = !allWatched }
        controller.save(); controller.bump()
    }

    // Tapping an episode opens its own details page first; Play from there starts the video.
    var episodeDetailId by remember(group.key) { mutableStateOf<String?>(null) }
    val episodeDetail = episodeDetailId?.let { id -> group.items.firstOrNull { it.id == id } }
    if (episodeDetail != null) {
        BackHandler { episodeDetailId = null }
        EpisodeDetailScreen(
            group = group,
            episode = episodeDetail,
            controller = controller,
            onBack = { episodeDetailId = null },
            onPlay = { onPlay(episodeDetail) },
            onFix = { fixItem = episodeDetail },
        )
        fixItem?.let { item ->
            FixMatchDialog(
                controller = controller,
                item = item,
                onDismiss = { fixItem = null },
            )
        }
        return
    }

    LazyColumn(modifier = Modifier.fillMaxSize()) {
        item {
            if (!group.backdropUrl.isNullOrBlank()) {
                // Wide 16:9 backdrop in a 16:9 box: it fits the box, so nothing is cropped away.
                Box(modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f)) {
                    PosterImage(
                        url = group.backdropUrl, title = group.title,
                        modifier = Modifier.fillMaxSize(), maxWidth = 1200,
                    )
                    Box(
                        modifier = Modifier.fillMaxSize().background(
                            Brush.verticalGradient(
                                listOf(Color(0x33000000), Color(0x55000000), Color(0xF20B0E14)),
                                startY = 0f, endY = 800f,
                            )
                        )
                    )
                    DetailHeaderButtons(
                        modifier = Modifier.align(Alignment.TopCenter),
                        onBack = onBack,
                        onFix = { fixItem = playTarget },
                        onToggleWatched = toggleAllWatched,
                        allWatched = allWatched,
                    )
                    Column(
                        modifier = Modifier.align(Alignment.BottomStart).fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 10.dp)
                    ) {
                        DetailMeta(group = group, first = first)
                    }
                }
            } else {
                // No wide backdrop: show the poster at its true shape beside the text, never cropped.
                Column(
                    modifier = Modifier.fillMaxWidth().background(
                        Brush.verticalGradient(listOf(Color(0xFF1A2540), Color(0xFF0B0E14)))
                    )
                ) {
                    DetailHeaderButtons(
                        onBack = onBack,
                        onFix = { fixItem = playTarget },
                        onToggleWatched = toggleAllWatched,
                        allWatched = allWatched,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.Bottom,
                    ) {
                        Box(
                            modifier = Modifier.width(128.dp).aspectRatio(2f / 3f)
                                .clip(RoundedCornerShape(16.dp))
                                .border(1.dp, GlassBorder, RoundedCornerShape(16.dp))
                        ) {
                            PosterImage(
                                url = group.posterUrl, title = group.title,
                                modifier = Modifier.fillMaxSize(), maxWidth = 500,
                                contentScale = ContentScale.Fit,
                            )
                        }
                        Spacer(Modifier.width(16.dp))
                        Column(modifier = Modifier.weight(1f).padding(bottom = 4.dp)) {
                            DetailMeta(group = group, first = first)
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                }
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier.weight(1f).height(58.dp)
                        .clip(RoundedCornerShape(29.dp))
                        .background(Brush.horizontalGradient(listOf(Color(0xF5FFFFFF), Color(0xCCFFFFFF))))
                        .clickable { onPlay(playTarget) },
                    contentAlignment = Alignment.Center,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Default.PlayArrow, contentDescription = null,
                            tint = Color(0xFF0B0E14), modifier = Modifier.size(26.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Column {
                            Text(
                                if (resume != null) "Resume" else "Play",
                                color = Color(0xFF0B0E14), fontSize = 16.sp,
                                fontWeight = FontWeight.Bold,
                            )
                            if (resume != null) {
                                Text(
                                    "Last: ${formatDuration(resume.progressMs)}",
                                    color = Color(0xFF3A4658), fontSize = 11.sp,
                                )
                            }
                        }
                    }
                }
                Spacer(Modifier.width(10.dp))
                GlassIconButton(
                    onClick = { fixItem = playTarget },
                    icon = Icons.Default.Build,
                    contentDescription = "Fix match",
                    size = 54.dp,
                )
            }
        }

        if (first.genres.isNotEmpty()) {
            item {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(first.genres) { genre ->
                        GlassSurface(shape = RoundedCornerShape(50)) {
                            Text(
                                genre, color = Color(0xFFD6DEEA), fontSize = 12.sp,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                            )
                        }
                    }
                }
            }
        }

        if (!first.isMatched) {
            item {
                GlassSurface(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp).fillMaxWidth()
                ) {
                    Text(
                        "Not matched yet — poster/details may be missing. Use Fix match.",
                        color = MaterialTheme.colorScheme.primary, fontSize = 13.sp,
                        modifier = Modifier.padding(14.dp),
                    )
                }
            }
        }

        first.overview?.takeIf { it.isNotBlank() }?.let { overview ->
            item {
                Text(
                    overview, color = Color(0xFFB9C4D4), fontSize = 13.sp,
                    maxLines = 6, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                )
            }
        }

        if (first.crew.isNotEmpty()) {
            item {
                DetailCreditRow(title = "Crew", items = first.crew)
            }
        }

        if (first.cast.isNotEmpty()) {
            item {
                DetailCreditRow(title = "Cast", items = first.cast)
            }
        }

        if (group.isShow) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        if (seasons.size > 1) "Season $activeSeason" else "Episodes",
                        color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = { showAllEpisodes = !showAllEpisodes }) {
                        Text(
                            if (showAllEpisodes) "Season cards" else "View all ›",
                            color = Color.White,
                        )
                    }
                }
                if (seasons.size > 1) {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(seasons) { season ->
                            FilterChip(
                                selected = season == activeSeason,
                                onClick = { selectedSeason = season },
                                label = { Text("Season $season") },
                            )
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                }
            }
            if (!showAllEpisodes) {
                item {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        items(seasonEpisodes, key = { it.id }) { episode ->
                            EpisodeCard(
                                group = group, item = episode,
                                onClick = { episodeDetailId = episode.id },
                            )
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                }
            } else {
                items(group.sortedEpisodes, key = { it.id }) { episode ->
                    EpisodeRow(
                        group = group, item = episode,
                        onClick = { episodeDetailId = episode.id },
                        onFix = { fixItem = episode },
                        onToggleWatched = { controller.toggleWatched(episode) },
                    )
                }
            }
        } else {
            item {
                Text(
                    "Files", color = Color.White, fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
            items(group.sortedEpisodes, key = { it.id }) { episode ->
                EpisodeRow(
                    group = group, item = episode,
                    onClick = { episodeDetailId = episode.id },
                    onFix = { fixItem = episode },
                    onToggleWatched = { controller.toggleWatched(episode) },
                )
            }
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
private fun DetailHeaderButtons(
    onBack: () -> Unit,
    onFix: () -> Unit,
    onToggleWatched: () -> Unit,
    allWatched: Boolean,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth().padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        GlassIconButton(
            onClick = onBack,
            icon = Icons.AutoMirrored.Filled.ArrowBack,
            contentDescription = "Back",
        )
        Spacer(Modifier.weight(1f))
        GlassIconButton(
            onClick = onFix,
            icon = Icons.Default.Build,
            contentDescription = "Fix match",
        )
        Spacer(Modifier.width(8.dp))
        GlassIconButton(
            onClick = onToggleWatched,
            icon = if (allWatched) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked,
            contentDescription = "Toggle watched",
        )
    }
}

@Composable
private fun DetailMeta(group: MediaGroup, first: MediaItem) {
    Text(
        group.title, color = Color.White, fontSize = 26.sp,
        fontWeight = FontWeight.Bold, maxLines = 2,
        overflow = TextOverflow.Ellipsis,
    )
    Spacer(Modifier.height(6.dp))
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (group.rating != null) {
            Icon(
                Icons.Default.Star, contentDescription = null,
                tint = Color(0xFFFFC107), modifier = Modifier.size(16.dp),
            )
            Text(
                " %.1f".format(group.rating), color = Color.White,
                fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
            )
            Text("  |  ", color = Color(0xFF8FA1BC), fontSize = 13.sp)
        }
        Text(
            listOfNotNull(
                group.year?.toString(),
                first.type.name.lowercase().replaceFirstChar { it.uppercase() },
                first.runtimeMin?.let { "${it}m" },
            ).joinToString(" | "),
            color = Color(0xFFD6DEEA), fontSize = 13.sp,
            maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
    }
    if (group.isShow || first.parsed.quality != null) {
        Spacer(Modifier.height(5.dp))
        Text(
            listOfNotNull(
                if (group.isShow) {
                    "${group.episodeCount} Episodes" +
                        (if (group.watchedCount > 0) " · ${group.watchedCount} watched" else "")
                } else null,
                first.parsed.quality,
                formatSize(first.sizeBytes).ifBlank { null },
                first.matchSource?.let { "via $it" },
            ).joinToString(" | "),
            color = Color(0xFF9FB0C9), fontSize = 12.sp, maxLines = 2,
        )
    }
}

@Composable
private fun DetailCreditRow(title: String, items: List<Credit>) {
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Text(
            title, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
        )
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(items) { credit ->
                CreditCard(credit)
            }
        }
    }
}

/** One person: round face photo (or initials) with name and role below. */
@Composable
private fun CreditCard(credit: Credit) {
    Column(
        modifier = Modifier.width(80.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier.size(70.dp).clip(CircleShape)
                .background(Color(0xFF1A2130))
                .border(1.dp, GlassBorder, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            if (!credit.imageUrl.isNullOrBlank()) {
                PosterImage(
                    url = credit.imageUrl, title = credit.name,
                    modifier = Modifier.fillMaxSize(), maxWidth = 200,
                )
            } else {
                Text(
                    credit.name.split(" ").filter { it.isNotBlank() }.take(2)
                        .joinToString("") { it.first().uppercase() },
                    color = Color(0xFFD6DEEA), fontSize = 20.sp, fontWeight = FontWeight.Bold,
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            credit.name, color = Color.White, fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center,
            maxLines = 2, overflow = TextOverflow.Ellipsis,
        )
        credit.role?.takeIf { it.isNotBlank() }?.let { role ->
            Text(
                role, color = Color(0xFF8FA1BC), fontSize = 11.sp,
                textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun EpisodeCard(
    group: MediaGroup,
    item: MediaItem,
    onClick: () -> Unit,
) {
    Column(
        modifier = Modifier.width(220.dp).clickable { onClick() },
    ) {
        Box(
            modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f)
                .clip(RoundedCornerShape(14.dp)),
        ) {
            PosterImage(
                url = item.stillUrl ?: group.backdropUrl ?: group.posterUrl,
                title = item.episodeTitle ?: group.title,
                modifier = Modifier.fillMaxSize(), maxWidth = 500,
            )
            if (item.progressFraction > 0f && !item.watched) {
                LinearProgressIndicator(
                    progress = { item.progressFraction },
                    modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(4.dp),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = Color(0x66000000),
                )
            }
            if (item.watched) {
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
        }
        Spacer(Modifier.height(6.dp))
        val num = item.episode ?: item.parsed.absoluteEpisode
        Text(
            listOfNotNull(num?.let { "$it." }, item.episodeTitle ?: group.title).joinToString(" "),
            color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Medium,
            maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        Text(
            listOfNotNull(
                item.parsed.quality,
                formatDuration(item.durationMs).takeIf { item.durationMs > 0 },
            ).joinToString(" · ")
                .ifBlank { if (item.watched) "Watched" else "Episode" },
            color = Color(0xFF8FA1BC), fontSize = 11.sp, maxLines = 1,
        )
    }
}

@Composable
private fun EpisodeRow(
    group: MediaGroup,
    item: MediaItem,
    onClick: () -> Unit,
    onFix: () -> Unit,
    onToggleWatched: () -> Unit,
) {
    GlassSurface(
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 5.dp).fillMaxWidth()
            .clickable { onClick() },
        shape = RoundedCornerShape(16.dp),
    ) {
        Row(
            modifier = Modifier.padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier.width(96.dp).aspectRatio(16f / 9f)
                    .clip(RoundedCornerShape(10.dp)),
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
                        formatSize(item.sizeBytes).ifBlank { null },
                        if (item.durationMs > 0) formatDuration(item.durationMs) else null,
                        if (item.watched) "Watched" else null,
                        if (!item.isMatched) "Unmatched" else null,
                    ).joinToString(" · "),
                    color = Color(0xFF8FA1BC), fontSize = 12.sp, maxLines = 1,
                )
                Text(
                    item.fileName, color = Color(0xFF7A8AA3), fontSize = 11.sp,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
            IconButton(onClick = onFix, modifier = Modifier.size(36.dp)) {
                Icon(
                    Icons.Default.Build, "Fix match", tint = Color(0xFF9FB0C9),
                    modifier = Modifier.size(18.dp),
                )
            }
            IconButton(onClick = onToggleWatched, modifier = Modifier.size(36.dp)) {
                Icon(
                    if (item.watched) Icons.Default.CheckCircle
                    else Icons.Default.RadioButtonUnchecked,
                    contentDescription = "Toggle watched",
                    tint = if (item.watched) MaterialTheme.colorScheme.primary else Color(0xFF9FB0C9),
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}

@Composable
private fun EpisodeDetailScreen(
    group: MediaGroup,
    episode: MediaItem,
    controller: LibraryController,
    onBack: () -> Unit,
    onPlay: () -> Unit,
    onFix: () -> Unit,
) {
    val first = group.first
    LaunchedEffect(controller.version) { }
    val resumable = episode.progressMs > 5_000 && !episode.watched
    LazyColumn(modifier = Modifier.fillMaxSize()) {
        item {
            Box(modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f)) {
                PosterImage(
                    url = episode.stillUrl ?: group.backdropUrl ?: group.posterUrl,
                    title = episode.episodeTitle ?: group.title,
                    modifier = Modifier.fillMaxSize(), maxWidth = 1200,
                )
                Box(
                    modifier = Modifier.fillMaxSize().background(
                        Brush.verticalGradient(
                            listOf(Color(0x33000000), Color(0x55000000), Color(0xF20B0E14)),
                            startY = 0f, endY = 800f,
                        )
                    )
                )
                Row(
                    modifier = Modifier.align(Alignment.TopCenter).fillMaxWidth().padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    GlassIconButton(
                        onClick = onBack,
                        icon = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Back",
                    )
                    Spacer(Modifier.weight(1f))
                    GlassIconButton(
                        onClick = onFix,
                        icon = Icons.Default.Build,
                        contentDescription = "Fix match",
                    )
                    Spacer(Modifier.width(8.dp))
                    GlassIconButton(
                        onClick = { controller.toggleWatched(episode) },
                        icon = if (episode.watched) Icons.Default.CheckCircle
                        else Icons.Default.RadioButtonUnchecked,
                        contentDescription = "Toggle watched",
                    )
                }
                Column(
                    modifier = Modifier.align(Alignment.BottomStart).fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp)
                ) {
                    Text(
                        group.title, color = Color(0xFFD6DEEA), fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold, maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(2.dp))
                    val heading = listOfNotNull(episodeTag(episode), episode.episodeTitle)
                        .joinToString(" · ").ifBlank { episode.displayTitle }
                    Text(
                        heading, color = Color.White, fontSize = 24.sp,
                        fontWeight = FontWeight.Bold, maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier.weight(1f).height(58.dp)
                        .clip(RoundedCornerShape(29.dp))
                        .background(Brush.horizontalGradient(listOf(Color(0xF5FFFFFF), Color(0xCCFFFFFF))))
                        .clickable { onPlay() },
                    contentAlignment = Alignment.Center,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Default.PlayArrow, contentDescription = null,
                            tint = Color(0xFF0B0E14), modifier = Modifier.size(26.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Column {
                            Text(
                                if (resumable) "Resume" else "Play",
                                color = Color(0xFF0B0E14), fontSize = 16.sp,
                                fontWeight = FontWeight.Bold,
                            )
                            if (resumable) {
                                Text(
                                    "Last: ${formatDuration(episode.progressMs)}",
                                    color = Color(0xFF3A4658), fontSize = 11.sp,
                                )
                            }
                        }
                    }
                }
            }
        }

        if (resumable && episode.progressFraction > 0f) {
            item {
                LinearProgressIndicator(
                    progress = { episode.progressFraction },
                    modifier = Modifier.padding(horizontal = 16.dp).fillMaxWidth().height(4.dp),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = Color(0x33FFFFFF),
                )
            }
        }

        item {
            GlassSurface(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp).fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    val epLabel = listOfNotNull(episodeTag(episode), episode.episodeTitle)
                        .joinToString(" · ").ifBlank { "Video" }
                    EpisodeInfoRow(
                        "Show",
                        listOfNotNull(
                            group.title,
                            group.year?.toString(),
                            group.rating?.let { "★ %.1f".format(it) },
                        ).joinToString(" · "),
                    )
                    EpisodeInfoRow("Episode", epLabel)
                    (if (episode.durationMs > 0) formatDuration(episode.durationMs)
                    else episode.runtimeMin?.let { "${it}m" })?.let { EpisodeInfoRow("Length", it) }
                    episode.parsed.quality?.let { EpisodeInfoRow("Quality", it) }
                    formatSize(episode.sizeBytes).takeIf { it.isNotBlank() }
                        ?.let { EpisodeInfoRow("Size", it) }
                    EpisodeInfoRow("Watched", if (episode.watched) "Yes" else "No")
                    episode.matchSource?.let { EpisodeInfoRow("Source", it) }
                    EpisodeInfoRow("File", episode.fileName)
                }
            }
        }

        val story = episode.overview?.takeIf { it.isNotBlank() }
            ?: first.overview?.takeIf { it.isNotBlank() }
        if (story != null) {
            item {
                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                    Text(
                        if (episode.overview.isNullOrBlank()) "About ${group.title}" else "Story",
                        color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold,
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(story, color = Color(0xFFB9C4D4), fontSize = 13.sp)
                }
            }
        }

        item { Spacer(Modifier.height(28.dp)) }
    }
}

@Composable
private fun EpisodeInfoRow(label: String, value: String) {
    Row(modifier = Modifier.fillMaxWidth()) {
        Text(
            label, color = Color(0xFF8FA1BC), fontSize = 13.sp,
            modifier = Modifier.width(78.dp),
        )
        Text(
            value, color = Color(0xFFE6ECF5), fontSize = 13.sp,
            modifier = Modifier.weight(1f),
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
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = Color(0xF2151B26),
            border = androidx.compose.foundation.BorderStroke(1.dp, GlassBorder),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.padding(20.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "Fix match", fontSize = 18.sp, fontWeight = FontWeight.Bold,
                        color = Color.White, modifier = Modifier.weight(1f),
                    )
                    GlassIconButton(
                        onClick = onDismiss, icon = Icons.Default.Close,
                        contentDescription = "Close", size = 34.dp, iconSize = 18.dp,
                    )
                }
                Spacer(Modifier.height(6.dp))
                Spacer(Modifier.height(4.dp))
                Text(
                    item.fileName, fontSize = 12.sp,
                    color = Color(0xFF9FB0C9), maxLines = 2,
                )
                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = query, onValueChange = { query = it },
                        label = { Text("Title to search") }, singleLine = true,
                        modifier = Modifier.weight(1f),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = Color.White, unfocusedTextColor = Color.White,
                        ),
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
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedTextColor = Color.White, unfocusedTextColor = Color.White,
                            ),
                        )
                        OutlinedTextField(
                            value = targetEpisode,
                            onValueChange = { targetEpisode = it.filter { c -> c.isDigit() } },
                            label = { Text("Episode") }, singleLine = true,
                            modifier = Modifier.weight(1f),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedTextColor = Color.White, unfocusedTextColor = Color.White,
                            ),
                        )
                    }
                    Text(
                        "Correct the season/episode if numbering is offset — the same offset " +
                            "is applied to the remaining episodes.",
                        fontSize = 12.sp, color = Color(0xFF8FA1BC),
                    )
                }
                Spacer(Modifier.height(12.dp))
                when {
                    searching -> Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(modifier = Modifier.size(20.dp))
                        Text("  Searching TMDB/TVMaze/AniList…", color = Color.White)
                    }
                    searched && results.isEmpty() ->
                        Text("No results. Try a shorter or alternate title.", color = Color.White)
                    else -> LazyColumn(modifier = Modifier.heightIn(max = 320.dp)) {
                        items(results) { candidate ->
                            Row(
                                modifier = Modifier.fillMaxWidth()
                                    .clickable { selected = candidate }
                                    .background(
                                        if (selected == candidate) Color(0x33FFFFFF)
                                        else Color.Transparent,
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
                                        color = Color.White,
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
                                        color = Color(0xFF8FA1BC),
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
                "Folders", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            )
            val folders = remember(controller.version) { controller.store.folders() }
            folders.forEach { folder ->
                GlassSurface(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp).fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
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
                GlassSurface(
                    modifier = Modifier.padding(horizontal = 16.dp).fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                ) {
                    Text(
                        "No folder picked yet",
                        color = Color(0xFF9FB0C9),
                        modifier = Modifier.padding(16.dp),
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            GlassSurface(
                modifier = Modifier.padding(horizontal = 16.dp).fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        "${folders.size} folder${if (folders.size == 1) "" else "s"} · " +
                            "${controller.items.size} video${if (controller.items.size == 1) "" else "s"}",
                        color = Color(0xFF8FA1BC), fontSize = 12.sp,
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Button(
                            onClick = onPickFolder,
                            modifier = Modifier.weight(1f),
                        ) { Text("Add folder", maxLines = 1) }
                        OutlinedButton(
                            onClick = { controller.refresh(scope) },
                            enabled = folders.isNotEmpty() && !controller.busy,
                            modifier = Modifier.weight(1f),
                        ) { Text("Rescan", maxLines = 1) }
                    }
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(
                        onClick = { controller.refresh(scope, forceRescrape = true) },
                        enabled = folders.isNotEmpty() && !controller.busy,
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("Re-scrape all", maxLines = 1) }
                }
            }
            Spacer(Modifier.height(16.dp))
            Text(
                "All files", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold,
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
            HorizontalDivider(color = Color(0x1FFFFFFF), modifier = Modifier.padding(horizontal = 16.dp))
        }
        item { Spacer(Modifier.height(24.dp)) }
    }
    fixItem?.let { item ->
        FixMatchDialog(controller = controller, item = item, onDismiss = { fixItem = null })
    }
}
