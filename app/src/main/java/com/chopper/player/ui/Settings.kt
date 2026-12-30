package com.chopper.player.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch

@Composable
fun EditHomeScreen(controller: LibraryController, onBack: () -> Unit) {
    var sections by remember { mutableStateOf(controller.store.homeSections()) }
    var posterScale by remember { mutableFloatStateOf(controller.store.posterScale) }

    fun persist() {
        controller.store.saveHomeSections(sections)
        controller.bump()
    }

    LazyColumn(modifier = Modifier.fillMaxSize()) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = Color.White)
                }
                Text(
                    "Edit home screen", color = Color.White, fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
            Text(
                "Reorder sections, rename them, or hide the ones you don't use. " +
                    "Changes apply instantly and are saved on this device.",
                color = Color(0xFF9FB0C9), fontSize = 13.sp,
                modifier = Modifier.padding(horizontal = 16.dp),
            )
            Spacer(Modifier.height(16.dp))
        }
        itemsIndexed(sections, key = { _, s -> s.id }) { index, section ->
            Surface(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 5.dp).fillMaxWidth(),
                shape = RoundedCornerShape(14.dp), color = Color(0xFF141B28),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Default.DragHandle, contentDescription = null, tint = Color(0xFF5F718C))
                    Spacer(Modifier.width(8.dp))
                    OutlinedTextField(
                        value = section.title,
                        onValueChange = { newTitle ->
                            sections = sections.mapIndexed { i, s ->
                                if (i == index) s.copy(title = newTitle) else s
                            }
                            persist()
                        },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = Color.White, unfocusedTextColor = Color.White,
                        ),
                    )
                    IconButton(
                        onClick = {
                            if (index > 0) {
                                sections = sections.toMutableList().apply {
                                    val item = removeAt(index); add(index - 1, item)
                                }
                                persist()
                            }
                        },
                        enabled = index > 0,
                    ) { Icon(Icons.Default.ArrowUpward, "Move up", tint = Color.White) }
                    IconButton(
                        onClick = {
                            if (index < sections.lastIndex) {
                                sections = sections.toMutableList().apply {
                                    val item = removeAt(index); add(index + 1, item)
                                }
                                persist()
                            }
                        },
                        enabled = index < sections.lastIndex,
                    ) { Icon(Icons.Default.ArrowDownward, "Move down", tint = Color.White) }
                    Switch(
                        checked = section.visible,
                        onCheckedChange = { visible ->
                            sections = sections.mapIndexed { i, s ->
                                if (i == index) s.copy(visible = visible) else s
                            }
                            persist()
                        },
                    )
                }
            }
        }
        item {
            Spacer(Modifier.height(20.dp))
            Text(
                "Poster size", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 16.dp),
            )
            Slider(
                value = posterScale,
                onValueChange = {
                    posterScale = it
                    controller.store.posterScale = it
                    controller.bump()
                },
                valueRange = 0.75f..1.4f,
                modifier = Modifier.padding(horizontal = 16.dp),
            )
            Row(
                modifier = Modifier.padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedButton(onClick = {
                    controller.store.saveHomeSections(
                        listOf(
                            com.chopper.player.data.HomeSection("continue", "Continue Watching"),
                            com.chopper.player.data.HomeSection("recent", "Recently Added"),
                            com.chopper.player.data.HomeSection("movies", "Movies"),
                            com.chopper.player.data.HomeSection("shows", "Shows"),
                            com.chopper.player.data.HomeSection("anime", "Anime"),
                            com.chopper.player.data.HomeSection("unmatched", "Needs Fixing"),
                        )
                    )
                    sections = controller.store.homeSections()
                    posterScale = 1f
                    controller.store.posterScale = 1f
                    controller.bump()
                    controller.updateStatus("Home screen reset to default.")
                }) { Text("Reset home to default") }
                Button(onClick = onBack) { Text("Done") }
            }
            Spacer(Modifier.height(28.dp))
        }
    }
}

@Composable
private fun KeyField(
    label: String,
    hint: String,
    initial: String,
    onSave: (String) -> Unit,
) {
    var value by remember(initial) { mutableStateOf(initial) }
    var visible by remember { mutableStateOf(false) }
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(label, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
        Text(hint, color = Color(0xFF8FA1BC), fontSize = 12.sp)
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = value, onValueChange = { value = it },
                singleLine = true,
                visualTransformation = if (visible) {
                    androidx.compose.ui.text.input.VisualTransformation.None
                } else PasswordVisualTransformation(),
                placeholder = { Text("Paste key (optional)") },
                modifier = Modifier.weight(1f),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = Color.White, unfocusedTextColor = Color.White,
                ),
                trailingIcon = {
                    IconButton(onClick = { visible = !visible }) {
                        Icon(
                            if (visible) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                            contentDescription = "Show or hide key",
                        )
                    }
                },
            )
            Spacer(Modifier.width(8.dp))
            Button(onClick = { onSave(value.trim()) }) { Text("Save") }
        }
    }
}

@Composable
fun SettingsScreen(
    controller: LibraryController,
    onPickFolder: () -> Unit,
    onLicenses: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var subLang by remember { mutableStateOf(controller.store.subtitleLanguage) }

    LazyColumn(modifier = Modifier.fillMaxSize()) {
        item {
            Text(
                "Settings", color = Color.White, fontSize = 21.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            )
        }
        item {
            SettingsCard(title = "Library") {
                Text(
                    "Folder: ${controller.store.folderLabel ?: "none picked"} · " +
                        "${controller.items.size} videos",
                    color = Color(0xFFD6DEEA), fontSize = 14.sp,
                )
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(onClick = onPickFolder) { Text("Pick folder") }
                    OutlinedButton(
                        onClick = { controller.refresh(scope) },
                        enabled = controller.store.folderUri != null && !controller.busy,
                    ) { Text("Rescan") }
                }
                Spacer(Modifier.height(8.dp))
                OutlinedButton(
                    onClick = { controller.refresh(scope, forceRescrape = true) },
                    enabled = controller.store.folderUri != null && !controller.busy,
                ) { Text("Re-scrape all metadata") }
                Text(
                    "Re-scrape keeps your manual fixes and watched progress.",
                    color = Color(0xFF8FA1BC), fontSize = 12.sp,
                )
            }
        }
        item {
            SettingsCard(title = "Optional API keys") {
                Text(
                    "The app works without any keys (TVMaze + AniList/Kitsu + Wikipedia). " +
                        "Keys are stored encrypted on this device only — never baked into the app.",
                    color = Color(0xFF8FA1BC), fontSize = 12.sp,
                )
                Spacer(Modifier.height(14.dp))
                KeyField(
                    label = "TMDB API read token",
                    hint = "Best movie posters/backdrops/ratings. Free from themoviedb.org settings.",
                    initial = controller.store.secrets.get("tmdb_key"),
                ) {
                    controller.store.secrets.put("tmdb_key", it)
                    controller.updateStatus(
                        if (it.isBlank()) "TMDB key removed." else "TMDB key saved. Re-scrape to apply."
                    )
                }
                Spacer(Modifier.height(18.dp))
                KeyField(
                    label = "Gemini AI key",
                    hint = "Only for hard/unmatched filenames. AI suggests, database verifies.",
                    initial = controller.store.secrets.get("gemini_key"),
                ) {
                    controller.store.secrets.put("gemini_key", it)
                    controller.updateStatus(
                        if (it.isBlank()) "Gemini key removed." else "Gemini key saved."
                    )
                }
                Spacer(Modifier.height(18.dp))
                KeyField(
                    label = "OpenSubtitles API key",
                    hint = "Needed to download movie subtitles from OpenSubtitles. " +
                        "TV episode subtitles work without a key.",
                    initial = controller.store.secrets.get("opensubtitles_key"),
                ) {
                    controller.store.secrets.put("opensubtitles_key", it)
                    controller.updateStatus(
                        if (it.isBlank()) "OpenSubtitles key removed." else "OpenSubtitles key saved."
                    )
                }
            }
        }
        item {
            SettingsCard(title = "Subtitles") {
                Text("Preferred download language", color = Color(0xFFD6DEEA), fontSize = 14.sp)
                Spacer(Modifier.height(8.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(listOf("en" to "English", "hi" to "Hindi", "ja" to "Japanese", "ko" to "Korean")) { (code, label) ->
                        FilterChip(
                            selected = subLang == code,
                            onClick = {
                                subLang = code
                                controller.store.subtitleLanguage = code
                            },
                            label = { Text(label) },
                        )
                    }
                }
            }
        }
        item {
            SettingsCard(title = "Appearance") {
                Text("Accent colour", color = Color(0xFFD6DEEA), fontSize = 14.sp)
                Spacer(Modifier.height(10.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    items(AccentChoices.entries.toList()) { (name, color) ->
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Box(
                                modifier = Modifier.size(44.dp).clip(CircleShape)
                                    .background(color)
                                    .clickable { controller.updateAccent(name) },
                                contentAlignment = Alignment.Center,
                            ) {
                                if (controller.accent == name) {
                                    Icon(Icons.Default.Check, contentDescription = name, tint = Color.White)
                                }
                            }
                            Text(name, color = Color(0xFFD6DEEA), fontSize = 11.sp)
                        }
                    }
                }
            }
        }
        item {
            SettingsCard(title = "Storage & about") {
                OutlinedButton(onClick = {
                    PosterCache.clearDisk(context)
                    controller.updateStatus("Poster cache cleared. Posters will re-download when needed.")
                    controller.bump()
                }) { Text("Clear poster cache") }
                Spacer(Modifier.height(10.dp))
                OutlinedButton(onClick = onLicenses) { Text("Licenses & credits") }
                Spacer(Modifier.height(12.dp))
                Text(
                    "Chopper Player v0.1.0-alpha · Local files only · mpv engine\n" +
                        "Alpha build — report anything that breaks on your device.",
                    color = Color(0xFF8FA1BC), fontSize = 12.sp,
                )
            }
            Spacer(Modifier.height(28.dp))
        }
    }
}

@Composable
private fun SettingsCard(title: String, content: @Composable ColumnScope.() -> Unit) {
    Surface(
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp).fillMaxWidth(),
        shape = RoundedCornerShape(16.dp), color = Color(0xFF141B28),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(title, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(12.dp))
            content()
        }
    }
}

@Composable
fun LicensesScreen(onBack: () -> Unit) {
    LazyColumn(modifier = Modifier.fillMaxSize()) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = Color.White)
                }
                Text("Licenses & credits", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            }
        }
        item {
            val text = """
                Chopper Player is a personal alpha app for playing your own local files.

                Playback engine
                • libmpv-android (io.github.midasvo:libmpv) — mpv 0.42, FFmpeg 9.1,
                  libplacebo, libass, dav1d. The bundled engine is licensed under
                  GPL-3.0-or-later. Corresponding source:
                  https://github.com/midasvo/libmpv-android/releases
                  mpv: https://mpv.io · FFmpeg: https://ffmpeg.org

                Metadata sources
                • TVMaze — show/episode data and images, CC BY-SA.
                  https://www.tvmaze.com
                • AniList — anime data and artwork. https://anilist.co
                • Kitsu — anime fallback data. https://kitsu.io
                • Wikipedia/Wikimedia — movie summaries/posters fallback, CC BY-SA.
                • TMDB — only if you add your own API token. This product uses the
                  TMDB API but is not endorsed or certified by TMDB.
                • iTunes Search API — opportunistic artwork/description only.

                Subtitles
                • Gestdown (Addic7ed-sourced) for TV episodes.
                • OpenSubtitles — only with your own API key.

                Optional AI
                • Google Gemini — only with your own key, only filenames are sent,
                  never video files.

                All trademarks and artwork belong to their respective owners.
                No VidHub code, assets, logo or branding are used.
            """.trimIndent()
            Text(
                text, color = Color(0xFFD6DEEA), fontSize = 14.sp,
                modifier = Modifier.padding(horizontal = 16.dp),
            )
            Spacer(Modifier.height(28.dp))
        }
    }
}
