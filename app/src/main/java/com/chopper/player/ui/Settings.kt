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
private fun ToggleRow(
    title: String,
    subtitle: String? = null,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().clickable { onChange(!checked) }.padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, color = Color(0xFFD6DEEA), fontSize = 14.sp)
            if (subtitle != null) Text(subtitle, color = Color(0xFF8FA1BC), fontSize = 12.sp)
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun OptionRow(
    title: String,
    options: List<Pair<String, String>>,
    selected: String,
    onSelect: (String) -> Unit,
) {
    Text(title, color = Color(0xFFD6DEEA), fontSize = 14.sp)
    Spacer(Modifier.height(8.dp))
    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(options) { (value, label) ->
            FilterChip(
                selected = selected == value,
                onClick = { onSelect(value) },
                label = { Text(label) },
            )
        }
    }
}

@Composable
private fun SliderRow(
    title: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    label: String,
    onChange: (Float) -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(title, color = Color(0xFFD6DEEA), fontSize = 14.sp, modifier = Modifier.weight(1f))
        Text(label, color = Color(0xFF8FA1BC), fontSize = 13.sp)
    }
    Slider(value = value, onValueChange = onChange, valueRange = range, modifier = Modifier.fillMaxWidth())
}

@Composable
fun EditHomeScreen(controller: LibraryController, onBack: () -> Unit) {
    var sections by remember { mutableStateOf(controller.store.homeSections()) }
    var posterScale by remember { mutableFloatStateOf(controller.store.posterScale) }
    var showHero by remember { mutableStateOf(controller.store.showHero) }
    var showRatings by remember { mutableStateOf(controller.store.showRatings) }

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
                GlassIconButton(
                    onClick = onBack,
                    icon = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Back",
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    "Edit home screen", color = Color.White, fontSize = 21.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
            Text(
                "Reorder sections, rename them, or hide the ones you don't use. " +
                    "Changes apply instantly and are saved on this device.",
                color = Color(0xFF9FB0C9), fontSize = 13.sp,
                modifier = Modifier.padding(horizontal = 16.dp),
            )
            Spacer(Modifier.height(12.dp))
            GlassSurface(
                modifier = Modifier.padding(horizontal = 16.dp).fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
            ) {
                Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
                    ToggleRow(
                        title = "Show featured banner",
                        subtitle = "Large Continue Watching / recent card at the top of Home",
                        checked = showHero,
                    ) { checked ->
                        showHero = checked
                        controller.store.showHero = checked
                        controller.bump()
                    }
                    ToggleRow(
                        title = "Show ratings on posters",
                        subtitle = "Show the ★ score under each poster",
                        checked = showRatings,
                    ) { checked ->
                        showRatings = checked
                        controller.store.showRatings = checked
                        controller.bump()
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
        }
        itemsIndexed(sections, key = { _, s -> s.id }) { index, section ->
            GlassSurface(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 5.dp).fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Default.DragHandle, contentDescription = null, tint = Color(0xFF7A8AA3))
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
                            com.chopper.player.data.HomeSection("unmatched", "Others"),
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
    onEditHome: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var subLang by remember { mutableStateOf(controller.store.subtitleLanguage) }
    var audioLang by remember { mutableStateOf(controller.store.audioLanguage) }
    var audioDelay by remember { mutableFloatStateOf(controller.store.audioDelay) }
    var volume by remember { mutableIntStateOf(controller.store.defaultVolume) }
    var hwdec by remember { mutableStateOf(controller.store.hwdec) }
    var defaultAspect by remember { mutableIntStateOf(controller.store.defaultAspect) }
    var deband by remember { mutableStateOf(controller.store.deband) }
    var subScale by remember { mutableFloatStateOf(controller.store.subScale) }
    var subDelay by remember { mutableFloatStateOf(controller.store.subDelay) }
    var subVisible by remember { mutableStateOf(controller.store.subVisible) }
    var defaultSpeed by remember { mutableFloatStateOf(controller.store.defaultSpeed) }
    var seekStep by remember { mutableIntStateOf(controller.store.seekStepSec) }
    var autoplayNext by remember { mutableStateOf(controller.store.autoplayNext) }
    var keepScreenOn by remember { mutableStateOf(controller.store.keepScreenOn) }
    var doubleTapPlayPause by remember { mutableStateOf(controller.store.doubleTapPlayPause) }
    var autoSkipIntro by remember { mutableStateOf(controller.store.autoSkipIntro) }
    var autoSkipOutro by remember { mutableStateOf(controller.store.autoSkipOutro) }
    var showHero by remember { mutableStateOf(controller.store.showHero) }
    var showRatings by remember { mutableStateOf(controller.store.showRatings) }
    var navLabels by remember { mutableStateOf(controller.store.navLabels) }
    var posterScale by remember { mutableFloatStateOf(controller.store.posterScale) }
    var showUpdateDialog by remember { mutableStateOf(false) }

    LazyColumn(modifier = Modifier.fillMaxSize()) {
        item {
            Text(
                "Settings", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            )
        }
        item {
            SettingsCard(title = "Library") {
                val folders = controller.store.folders()
                Text(
                    "Folders: ${folders.size} · ${controller.items.size} videos\n" +
                        folders.joinToString("\n") { "• ${it.label}" }.ifBlank { "No folder picked yet" },
                    color = Color(0xFFD6DEEA), fontSize = 14.sp,
                )
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Button(onClick = onPickFolder, modifier = Modifier.weight(1f)) {
                        Text("Add folder", maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = { controller.refresh(scope) },
                        enabled = controller.store.folderUri != null && !controller.busy,
                        modifier = Modifier.weight(1f),
                    ) { Text("Rescan", maxLines = 1) }
                }
                Spacer(Modifier.height(8.dp))
                OutlinedButton(
                    onClick = { controller.refresh(scope, forceRescrape = true) },
                    enabled = controller.store.folderUri != null && !controller.busy,
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Re-scrape all metadata", maxLines = 1) }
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
            SettingsCard(title = "Audio") {
                OptionRow(
                    title = "Preferred audio language",
                    options = listOf(
                        "auto" to "Auto", "en" to "English", "hi" to "Hindi",
                        "ja" to "Japanese", "ko" to "Korean", "ta" to "Tamil",
                        "te" to "Telugu", "es" to "Spanish", "fr" to "French",
                    ),
                    selected = audioLang,
                ) { value ->
                    audioLang = value
                    controller.store.audioLanguage = value
                }
                Spacer(Modifier.height(14.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Default volume", color = Color(0xFFD6DEEA), fontSize = 14.sp, modifier = Modifier.weight(1f))
                    Text("$volume%", color = Color(0xFF8FA1BC), fontSize = 13.sp)
                }
                Slider(
                    value = volume.toFloat(),
                    onValueChange = {
                        volume = it.toInt()
                        controller.store.defaultVolume = volume
                    },
                    valueRange = 20f..100f,
                    modifier = Modifier.fillMaxWidth(),
                )
                SliderRow(
                    title = "Audio delay",
                    value = audioDelay,
                    range = -2f..2f,
                    label = "%.1fs".format(audioDelay),
                ) {
                    audioDelay = "%.1f".format(it).toFloatOrNull() ?: 0f
                    controller.store.audioDelay = audioDelay
                }
                Text(
                    "Applied when a video starts. Audio delay can also be changed live from the audio track menu.",
                    color = Color(0xFF8FA1BC), fontSize = 12.sp,
                )
            }
        }
        item {
            SettingsCard(title = "Video") {
                ToggleRow(
                    title = "Hardware decoding",
                    subtitle = "Use the device chip for smooth playback. Turn off if videos show glitches.",
                    checked = hwdec,
                ) { checked ->
                    hwdec = checked
                    controller.store.hwdec = checked
                }
                Spacer(Modifier.height(8.dp))
                OptionRow(
                    title = "Default aspect ratio",
                    options = listOf(
                        "0" to "Auto", "1" to "16:9", "2" to "4:3", "3" to "21:9", "4" to "Fill",
                    ),
                    selected = defaultAspect.toString(),
                ) { value ->
                    defaultAspect = value.toIntOrNull() ?: 0
                    controller.store.defaultAspect = defaultAspect
                }
                Spacer(Modifier.height(8.dp))
                ToggleRow(
                    title = "Deband (smooth gradients)",
                    subtitle = "Reduces colour banding. Uses a little more battery.",
                    checked = deband,
                ) { checked ->
                    deband = checked
                    controller.store.deband = checked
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
                Spacer(Modifier.height(12.dp))
                ToggleRow(
                    title = "Show subtitles by default",
                    checked = subVisible,
                ) { checked ->
                    subVisible = checked
                    controller.store.subVisible = checked
                }
                SliderRow(
                    title = "Subtitle size",
                    value = subScale,
                    range = 0.6f..2.2f,
                    label = "%.1f×".format(subScale),
                ) {
                    subScale = "%.1f".format(it).toFloatOrNull() ?: 1f
                    controller.store.subScale = subScale
                }
                SliderRow(
                    title = "Subtitle delay",
                    value = subDelay,
                    range = -3f..3f,
                    label = "%.1fs".format(subDelay),
                ) {
                    subDelay = "%.1f".format(it).toFloatOrNull() ?: 0f
                    controller.store.subDelay = subDelay
                }
            }
        }
        item {
            SettingsCard(title = "Player") {
                OptionRow(
                    title = "Default playback speed",
                    options = listOf(
                        "0.25" to "0.25×", "0.5" to "0.5×", "0.75" to "0.75×", "1.0" to "1×",
                        "1.25" to "1.25×", "1.5" to "1.5×", "1.75" to "1.75×",
                        "2.0" to "2×", "2.5" to "2.5×", "3.0" to "3×", "4.0" to "4×",
                    ),
                    selected = defaultSpeed.toString(),
                ) { value ->
                    defaultSpeed = value.toFloatOrNull() ?: 1f
                    controller.store.defaultSpeed = defaultSpeed
                }
                Spacer(Modifier.height(14.dp))
                OptionRow(
                    title = "Seek step (buttons and swipe seek)",
                    options = listOf("5" to "5s", "10" to "10s", "15" to "15s", "30" to "30s"),
                    selected = seekStep.toString(),
                ) { value ->
                    seekStep = value.toIntOrNull() ?: 10
                    controller.store.seekStepSec = seekStep
                }
                Spacer(Modifier.height(8.dp))
                ToggleRow(
                    title = "Double tap: centre play/pause, sides seek",
                    subtitle = "Centre third toggles play/pause; left/right third jumps back/forward. Turn off for play/pause everywhere.",
                    checked = doubleTapPlayPause,
                ) { checked ->
                    doubleTapPlayPause = checked
                    controller.store.doubleTapPlayPause = checked
                }
                ToggleRow(
                    title = "Auto skip intro",
                    subtitle = "Jump past the intro when it starts. Times come from TheIntroDB (theintrodb.org).",
                    checked = autoSkipIntro,
                ) { checked ->
                    autoSkipIntro = checked
                    controller.store.autoSkipIntro = checked
                }
                ToggleRow(
                    title = "Auto skip outro",
                    subtitle = "Jump past the end credits to the next episode or the end.",
                    checked = autoSkipOutro,
                ) { checked ->
                    autoSkipOutro = checked
                    controller.store.autoSkipOutro = checked
                }
                ToggleRow(
                    title = "Autoplay next episode",
                    subtitle = "Start the next episode when one finishes",
                    checked = autoplayNext,
                ) { checked ->
                    autoplayNext = checked
                    controller.store.autoplayNext = checked
                }
                ToggleRow(
                    title = "Keep screen on while playing",
                    subtitle = "Off by default so the screen sleeps like normal",
                    checked = keepScreenOn,
                ) { checked ->
                    keepScreenOn = checked
                    controller.store.keepScreenOn = checked
                }
            }
        }
        item {
            SettingsCard(title = "Home & customisation") {
                ToggleRow(
                    title = "Show featured banner",
                    subtitle = "Large Continue Watching / recent card at the top of Home",
                    checked = showHero,
                ) { checked ->
                    showHero = checked
                    controller.store.showHero = checked
                    controller.bump()
                }
                ToggleRow(
                    title = "Show ratings on posters",
                    checked = showRatings,
                ) { checked ->
                    showRatings = checked
                    controller.store.showRatings = checked
                    controller.bump()
                }
                Spacer(Modifier.height(6.dp))
                OutlinedButton(onClick = onEditHome) {
                    Icon(Icons.Default.Tune, contentDescription = null)
                    Text("  Edit home sections")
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
                Spacer(Modifier.height(14.dp))
                SliderRow(
                    title = "Poster size",
                    value = posterScale,
                    range = 0.75f..1.4f,
                    label = "%.2f×".format(posterScale),
                ) {
                    posterScale = it
                    controller.store.posterScale = it
                    controller.bump()
                }
                ToggleRow(
                    title = "Show bottom bar labels",
                    subtitle = "Show text under Home, Folders and Settings icons",
                    checked = navLabels,
                ) { checked ->
                    navLabels = checked
                    controller.store.navLabels = checked
                    controller.bump()
                }
            }
        }
        item {
            SettingsCard(title = "Updates") {
                Text(
                    "Installed version: v${controller.currentVersion()}",
                    color = Color(0xFFD6DEEA), fontSize = 14.sp,
                )
                controller.update?.let { upd ->
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "New version available: ${upd.version}",
                        color = MaterialTheme.colorScheme.primary,
                        fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                    )
                }
                controller.updateError?.let { err ->
                    Spacer(Modifier.height(4.dp))
                    Text(err, color = Color(0xFF8FA1BC), fontSize = 12.sp)
                }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = {
                            showUpdateDialog = true
                            controller.checkForUpdate(silent = false)
                        },
                        enabled = !controller.updateChecking,
                    ) {
                        Text(if (controller.updateChecking) "Checking…" else "Check for updates")
                    }
                    if (controller.update != null) {
                        OutlinedButton(onClick = { showUpdateDialog = true }) { Text("Update now") }
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    "Updates open in your browser, where you download and install the APK. " +
                        "The app also checks quietly when it opens.",
                    color = Color(0xFF8FA1BC), fontSize = 12.sp,
                )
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
                    "Chopper Player v0.2.9-alpha · Local files only · mpv engine\n" +
                        "Alpha build — report anything that breaks on your device.",
                    color = Color(0xFF8FA1BC), fontSize = 12.sp,
                )
            }
            Spacer(Modifier.height(28.dp))
        }
    }

    if (showUpdateDialog) {
        UpdateDialog(controller = controller, onDismiss = { showUpdateDialog = false })
    }
}

@Composable
private fun SettingsCard(title: String, content: @Composable ColumnScope.() -> Unit) {
    GlassSurface(
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp).fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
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
                GlassIconButton(
                    onClick = onBack,
                    icon = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Back",
                )
                Spacer(Modifier.width(10.dp))
                Text("Licenses & credits", color = Color.White, fontSize = 21.sp, fontWeight = FontWeight.Bold)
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
                • TheIntroDB — community intro/outro skip times, no key.
                  https://theintrodb.org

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
