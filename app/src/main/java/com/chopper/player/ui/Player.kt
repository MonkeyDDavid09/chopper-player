package com.chopper.player.ui

import android.app.Activity
import android.app.PictureInPictureParams
import android.content.Context
import android.media.AudioManager
import android.net.Uri
import android.util.Rational
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.WindowManager
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.chopper.player.data.MediaItem
import com.chopper.player.data.Store
import com.chopper.player.data.SubtitleClient
import com.chopper.player.data.SubtitleResult
import dev.jdtech.mpv.MPVLib
import dev.jdtech.mpv.MpvStream
import dev.jdtech.mpv.getPropertyNode
import dev.jdtech.mpv.registerStreamProtocol
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileNotFoundException
import kotlin.math.abs

data class TrackInfo(val id: Long, val type: String, val label: String, val selected: Boolean)

/**
 * Copy the system Roboto font into app files so mpv/libass can always load it through
 * `sub-fonts-dir`. The default subtitle font name ("sans-serif") can match any random
 * font on Android, including fonts with missing space or apostrophe glyphs (words run
 * together). Returns the fonts directory, or null when no Roboto file was found.
 */
private fun prepareSubtitleFonts(context: Context): String? {
    val dir = File(context.filesDir, "subfonts")
    val font = File(dir, "Roboto-Regular.ttf")
    if (!font.exists() || font.length() == 0L) {
        val sources = listOf(
            "/system/fonts/Roboto-Regular.ttf",
            "/product/fonts/Roboto-Regular.ttf",
            "/system/fonts/RobotoStatic-Regular.ttf",
        )
        for (src in sources) {
            val copied = runCatching {
                val input = File(src)
                if (!input.exists()) return@runCatching false
                dir.mkdirs()
                input.inputStream().use { i -> font.outputStream().use { o -> i.copyTo(o) } }
                true
            }.getOrDefault(false)
            if (copied) break
        }
    }
    return if (font.exists() && font.length() > 0L) dir.absolutePath else null
}

@Composable
fun PlayerScreen(
    item: MediaItem,
    nextItem: MediaItem?,
    store: Store,
    subtitleClient: SubtitleClient,
    inPip: Boolean,
    onBack: () -> Unit,
    onNext: () -> Unit,
    onProgress: (MediaItem, Long, Long, Boolean) -> Unit,
) {
    val context = LocalContext.current
    val activity = context as? Activity
    val scope = rememberCoroutineScope()
    val audioManager = remember { context.getSystemService(Context.AUDIO_SERVICE) as AudioManager }

    var mpv by remember { mutableStateOf<MPVLib?>(null) }
    var fileLoaded by remember { mutableStateOf(false) }
    var errorText by remember { mutableStateOf<String?>(null) }
    var paused by remember { mutableStateOf(false) }
    var positionMs by remember { mutableLongStateOf(item.progressMs) }
    var durationMs by remember { mutableLongStateOf(item.durationMs) }
    var controlsVisible by remember { mutableStateOf(true) }
    var locked by remember { mutableStateOf(false) }
    var speed by remember { mutableFloatStateOf(store.defaultSpeed) }
    var indicator by remember { mutableStateOf<String?>(null) }
    var seekPreviewMs by remember { mutableStateOf<Long?>(null) }
    var showSpeed by remember { mutableStateOf(false) }
    var trackDialog by remember { mutableStateOf<String?>(null) } // "audio" | "sub"
    var tracks by remember { mutableStateOf<List<TrackInfo>>(emptyList()) }
    var showSubMenu by remember { mutableStateOf(false) }
    var subDelay by remember { mutableFloatStateOf(store.subDelay) }
    var subScale by remember { mutableFloatStateOf(store.subScale) }
    var subsVisible by remember { mutableStateOf(store.subVisible) }
    var audioDelay by remember { mutableFloatStateOf(store.audioDelay) }
    var aspectIndex by remember { mutableIntStateOf(store.defaultAspect.coerceIn(0, 4)) }
    val aspects = listOf("Auto" to "-1", "16:9" to "16:9", "4:3" to "4:3", "21:9" to "21:9", "Fill" to "fill")
    val seekStepMs = store.seekStepSec * 1000L
    var showSubtitleDownload by remember { mutableStateOf(false) }
    var subtitleResults by remember { mutableStateOf<List<SubtitleResult>>(emptyList()) }
    var subtitleStatus by remember { mutableStateOf<String?>(null) }
    var subtitleSearching by remember { mutableStateOf(false) }

    fun showIndicator(text: String) { indicator = text }
    LaunchedEffect(indicator) {
        if (indicator != null) { delay(900); indicator = null }
    }
    LaunchedEffect(controlsVisible, paused, locked) {
        if (controlsVisible && !paused && !locked) {
            delay(3500); controlsVisible = false
        }
    }

    fun saveProgress(watched: Boolean = false) {
        if (durationMs > 0) onProgress(item, positionMs, durationMs, watched || item.watched)
    }

    fun applyAspect(index: Int, instance: MPVLib?) {
        val value = aspects[index.coerceIn(0, aspects.lastIndex)].second
        if (value == "fill") {
            instance?.setPropertyString("video-aspect-override", "-1")
            instance?.setPropertyDouble("panscan", 1.0)
        } else {
            instance?.setPropertyDouble("panscan", 0.0)
            instance?.setPropertyString("video-aspect-override", value)
        }
    }

    // Create mpv once per item (parent keys this composable by item id).
    DisposableEffect(item.id) {
        val instance = MPVLib.create(context.applicationContext)
        if (instance == null) {
            errorText = "Player engine failed to start on this device."
        } else {
            instance.setOptionString("gpu-context", "android")
            instance.setOptionString("hwdec", if (store.hwdec) "mediacodec" else "no")
            instance.setOptionString("deband", if (store.deband) "yes" else "no")
            if (store.audioLanguage != "auto") {
                instance.setOptionString("alang", store.audioLanguage)
            }
            instance.setOptionString("sub-scale", subScale.toString())
            instance.setOptionString("sub-delay", subDelay.toString())
            instance.setOptionString("sub-visibility", if (subsVisible) "yes" else "no")
            instance.setOptionString("speed", speed.toString())
            instance.setOptionString("vo", "gpu")
            instance.setOptionString("force-window", "no")
            instance.setOptionString("idle", "once")
            instance.setOptionString("keep-open", "no")
            instance.setOptionString("sub-auto", "no")
            // Use Roboto for subtitles instead of the default "sans-serif" (see helper above).
            instance.setOptionString("sub-font", "Roboto")
            prepareSubtitleFonts(context)?.let { dir ->
                instance.setOptionString("sub-fonts-dir", dir)
            }
            instance.setOptionString("cache", "yes")
            instance.setOptionString("demuxer-max-bytes", "64MiB")
            instance.init()
            runCatching { instance.setPropertyDouble("volume", store.defaultVolume.toDouble()) }
            runCatching { instance.setPropertyDouble("audio-delay", audioDelay.toDouble()) }
            if (store.keepScreenOn) {
                runCatching { activity?.window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
            }
            // Seekable SAF access without copying the file.
            runCatching {
                instance.registerStreamProtocol("local") { uri ->
                    val real = Uri.parse(uri.removePrefix("local://"))
                    val pfd = context.contentResolver.openFileDescriptor(real, "r")
                        ?: throw FileNotFoundException(uri)
                    val input = FileInputStream(pfd.fileDescriptor)
                    val channel = input.channel
                    object : MpvStream {
                        override fun read(buffer: ByteArray, offset: Int, length: Int): Int =
                            input.read(buffer, offset, length)
                        override fun seek(position: Long): Long {
                            channel.position(position); return position
                        }
                        override fun size(): Long = try { channel.size() } catch (e: Exception) { -1 }
                        override fun close() {
                            runCatching { input.close() }; runCatching { pfd.close() }
                        }
                    }
                }
            }
            instance.addObserver(object : MPVLib.EventObserver {
                override fun event(eventId: Int) {
                    if (eventId == MPVLib.MpvEvent.MPV_EVENT_FILE_LOADED) {
                        scope.launch(Dispatchers.Main) {
                            fileLoaded = true
                            applyAspect(aspectIndex, instance)
                            val dur = instance.getPropertyDouble("duration")
                            if (dur != null && dur > 0) durationMs = (dur * 1000).toLong()
                            // Resume
                            if (item.progressMs > 5_000 &&
                                (durationMs == 0L || item.progressMs < durationMs - 10_000)
                            ) {
                                instance.command(arrayOf("seek", (item.progressMs / 1000.0).toString(), "absolute"))
                            }
                            // External / downloaded subtitles
                            item.downloadedSubtitlePath?.let { path ->
                                if (File(path).exists()) {
                                    instance.command(arrayOf("sub-add", path, "select"))
                                }
                            } ?: item.subtitleUri?.let { sub ->
                                instance.command(arrayOf("sub-add", "local://$sub", "select"))
                            }
                        }
                    }
                }
                override fun eventEndFile(reason: Int, error: Int) {
                    scope.launch(Dispatchers.Main) {
                        when (reason) {
                            MPVLib.MpvEndFileReason.MPV_END_FILE_REASON_EOF -> {
                                onProgress(item, durationMs, durationMs, true)
                                if (nextItem != null && store.autoplayNext) onNext() else onBack()
                            }
                            MPVLib.MpvEndFileReason.MPV_END_FILE_REASON_ERROR -> {
                                errorText = "Could not play this file (mpv error $error). " +
                                    "The file may be damaged or use an unsupported codec."
                            }
                        }
                    }
                }
            })
            mpv = instance
        }
        onDispose {
            saveProgress()
            runCatching { activity?.window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
            runCatching { instance?.destroy() }
            mpv = null
        }
    }

    // Pause when backgrounded (not in PiP).
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE && activity?.isInPictureInPictureMode != true) {
                mpv?.setPropertyBoolean("pause", true)
                paused = true
                saveProgress()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // Position polling + periodic progress save.
    LaunchedEffect(mpv, fileLoaded) {
        var ticks = 0
        while (true) {
            delay(500)
            val instance = mpv ?: continue
            instance.getPropertyDouble("time-pos")?.let { positionMs = (it * 1000).toLong() }
            instance.getPropertyDouble("duration")?.let {
                if (it > 0) durationMs = (it * 1000).toLong()
            }
            instance.getPropertyBoolean("pause")?.let { paused = it }
            if (++ticks % 20 == 0) saveProgress()
        }
    }

    fun seekTo(ms: Long) {
        val target = ms.coerceIn(0, if (durationMs > 0) durationMs else ms)
        mpv?.command(arrayOf("seek", (target / 1000.0).toString(), "absolute"))
        positionMs = target
    }
    fun togglePause() {
        val next = !paused
        mpv?.setPropertyBoolean("pause", next)
        paused = next
        if (next) saveProgress()
    }
    fun loadTracks() {
        val instance = mpv ?: return
        tracks = runCatching {
            instance.getPropertyNode("track-list").list.orEmpty().mapNotNull { t ->
                val id = t["id"]?.long ?: return@mapNotNull null
                val type = t["type"]?.string ?: return@mapNotNull null
                val label = listOfNotNull(
                    t["title"]?.string?.ifBlank { null },
                    t["lang"]?.string?.uppercase()?.ifBlank { null },
                    t["codec"]?.string?.uppercase()?.ifBlank { null },
                    if (t["external"]?.boolean == true) "external" else null,
                ).joinToString(" · ").ifBlank { "Track $id" }
                TrackInfo(id, type, label, t["selected"]?.boolean == true)
            }
        }.getOrDefault(emptyList())
    }

    Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
        AndroidView(
            factory = { ctx ->
                SurfaceView(ctx).apply {
                    holder.addCallback(object : SurfaceHolder.Callback {
                        override fun surfaceCreated(holder: SurfaceHolder) {
                            val instance = mpv ?: return
                            instance.attachSurface(holder.surface)
                            instance.setOptionString("force-window", "yes")
                            if (!fileLoaded) {
                                instance.command(arrayOf("loadfile", "local://${item.id}"))
                            } else {
                                instance.setPropertyString("vo", "gpu")
                            }
                        }
                        override fun surfaceChanged(holder: SurfaceHolder, format: Int, w: Int, h: Int) {
                            mpv?.setPropertyString("android-surface-size", "${w}x$h")
                        }
                        override fun surfaceDestroyed(holder: SurfaceHolder) {
                            val instance = mpv ?: return
                            runCatching {
                                instance.setPropertyString("vo", "null")
                                instance.setOptionString("force-window", "no")
                                instance.detachSurface()
                            }
                        }
                    })
                }
            },
            modifier = Modifier.fillMaxSize(),
        )

        // Gesture layer
        if (!inPip) {
            Box(
                modifier = Modifier.fillMaxSize()
                    .pointerInput(locked) {
                        detectTapGestures(
                            onTap = { controlsVisible = !controlsVisible },
                            onDoubleTap = { offset ->
                                if (!locked) {
                                    if (offset.x < size.width / 2) {
                                        seekTo(positionMs - seekStepMs); showIndicator("-${seekStepMs / 1000}s")
                                    } else {
                                        seekTo(positionMs + seekStepMs); showIndicator("+${seekStepMs / 1000}s")
                                    }
                                }
                            },
                            onLongPress = {
                                if (!locked) {
                                    mpv?.setPropertyDouble("speed", 2.0); showIndicator("2×")
                                }
                            },
                            onPress = {
                                tryAwaitRelease()
                                if (!locked) mpv?.setPropertyDouble("speed", speed.toDouble())
                            },
                        )
                    }
                    .pointerInput(locked, durationMs) {
                        var startX = 0f; var startY = 0f
                        var totalX = 0f; var totalY = 0f
                        var horizontal: Boolean? = null
                        var startPos = 0L
                        var startBrightness = 0.5f
                        var startVolume = 0
                        detectDragGestures(
                            onDragStart = { offset ->
                                startX = offset.x; startY = offset.y
                                totalX = 0f; totalY = 0f; horizontal = null
                                startPos = positionMs
                                val lp = activity?.window?.attributes
                                startBrightness = if (lp != null && lp.screenBrightness >= 0) {
                                    lp.screenBrightness
                                } else 0.5f
                                startVolume = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
                            },
                            onDrag = { change, dragAmount ->
                                if (locked) return@detectDragGestures
                                change.consume()
                                totalX += dragAmount.x; totalY += dragAmount.y
                                if (horizontal == null && (abs(totalX) > 24 || abs(totalY) > 24)) {
                                    horizontal = abs(totalX) > abs(totalY)
                                }
                                when (horizontal) {
                                    true -> {
                                        val deltaMs = (totalX / size.width * 90_000).toLong()
                                        seekPreviewMs = (startPos + deltaMs)
                                            .coerceIn(0, if (durationMs > 0) durationMs else Long.MAX_VALUE)
                                        showIndicator(
                                            "${if (deltaMs >= 0) "+" else ""}${deltaMs / 1000}s  ${formatDuration(seekPreviewMs!!)}"
                                        )
                                    }
                                    false -> {
                                        val fraction = -totalY / size.height
                                        if (startX < size.width / 2) {
                                            val b = (startBrightness + fraction).coerceIn(0.01f, 1f)
                                            activity?.window?.attributes =
                                                activity.window.attributes.apply { screenBrightness = b }
                                            showIndicator("Brightness ${(b * 100).toInt()}%")
                                        } else {
                                            val max = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
                                            val v = (startVolume + fraction * max).toInt().coerceIn(0, max)
                                            audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, v, 0)
                                            showIndicator("Volume ${(v * 100 / max.coerceAtLeast(1))}%")
                                        }
                                    }
                                    null -> Unit
                                }
                            },
                            onDragEnd = {
                                if (!locked && horizontal == true) {
                                    seekPreviewMs?.let { seekTo(it) }
                                }
                                seekPreviewMs = null
                            },
                            onDragCancel = { seekPreviewMs = null },
                        )
                    }
            )
        }

        // Centre indicator / loading / error
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            when {
                errorText != null -> Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.padding(24.dp),
                ) {
                    Text(errorText!!, color = Color.White, fontSize = 15.sp)
                    Spacer(Modifier.height(16.dp))
                    Button(onClick = onBack) { Text("Go back") }
                }
                !fileLoaded -> CircularProgressIndicator(color = Color.White)
                indicator != null -> Box(
                    modifier = Modifier.background(Color(0xAA000000), RoundedCornerShape(12.dp))
                        .padding(horizontal = 18.dp, vertical = 10.dp)
                ) {
                    Text(indicator!!, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }

        // Locked: only unlock button
        if (locked && !inPip) {
            IconButton(
                onClick = { locked = false; controlsVisible = true },
                modifier = Modifier.align(Alignment.BottomStart).padding(20.dp)
                    .background(Color(0xAA000000), RoundedCornerShape(50)),
            ) { Icon(Icons.Default.Lock, contentDescription = "Unlock", tint = Color.White) }
        }

        // Controls
        if (controlsVisible && !locked && !inPip && errorText == null) {
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier.fillMaxWidth()
                        .background(Color(0x66000000)).padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = { saveProgress(); onBack() }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = Color.White)
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            item.displayTitle, color = Color.White, fontSize = 16.sp,
                            fontWeight = FontWeight.SemiBold, maxLines = 1,
                        )
                        val epLabel = when {
                            item.season != null && item.episode != null ->
                                "S${item.season} E${item.episode}" +
                                    (item.episodeTitle?.let { " · $it" } ?: "")
                            item.episode != null -> "Episode ${item.episode}"
                            else -> item.fileName
                        }
                        Text(epLabel, color = Color(0xFFCCCCCC), fontSize = 12.sp, maxLines = 1)
                    }
                    IconButton(onClick = { locked = true }) {
                        Icon(Icons.Default.LockOpen, "Lock controls", tint = Color.White)
                    }
                    IconButton(onClick = {
                        saveProgress()
                        runCatching {
                            activity?.enterPictureInPictureMode(
                                PictureInPictureParams.Builder()
                                    .setAspectRatio(Rational(16, 9)).build()
                            )
                        }
                    }) { Icon(Icons.Default.PictureInPictureAlt, "Picture in picture", tint = Color.White) }
                }

                Spacer(Modifier.weight(1f))

                Column(
                    modifier = Modifier.fillMaxWidth().background(Color(0x66000000))
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(formatDuration(seekPreviewMs ?: positionMs), color = Color.White, fontSize = 13.sp)
                        Slider(
                            value = (seekPreviewMs ?: positionMs).toFloat(),
                            onValueChange = { seekPreviewMs = it.toLong() },
                            onValueChangeFinished = {
                                seekPreviewMs?.let { seekTo(it) }; seekPreviewMs = null
                            },
                            valueRange = 0f..durationMs.coerceAtLeast(1).toFloat(),
                            modifier = Modifier.weight(1f).padding(horizontal = 10.dp),
                            colors = SliderDefaults.colors(
                                thumbColor = MaterialTheme.colorScheme.primary,
                                activeTrackColor = MaterialTheme.colorScheme.primary,
                            ),
                        )
                        Text(formatDuration(durationMs), color = Color.White, fontSize = 13.sp)
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconButton(onClick = { seekTo(positionMs - seekStepMs) }) {
                            Icon(
                                when (seekStepMs) {
                                    5_000L -> Icons.Default.Replay5
                                    15_000L, 30_000L -> Icons.Default.Replay30
                                    else -> Icons.Default.Replay10
                                },
                                "Back ${seekStepMs / 1000} seconds", tint = Color.White,
                            )
                        }
                        IconButton(onClick = { togglePause() }, modifier = Modifier.size(56.dp)) {
                            Icon(
                                if (paused) Icons.Default.PlayArrow else Icons.Default.Pause,
                                if (paused) "Play" else "Pause",
                                tint = Color.White, modifier = Modifier.size(40.dp),
                            )
                        }
                        IconButton(onClick = { seekTo(positionMs + seekStepMs) }) {
                            Icon(
                                when (seekStepMs) {
                                    5_000L -> Icons.Default.Forward5
                                    15_000L, 30_000L -> Icons.Default.Forward30
                                    else -> Icons.Default.Forward10
                                },
                                "Forward ${seekStepMs / 1000} seconds", tint = Color.White,
                            )
                        }
                        TextButton(onClick = { showSpeed = true }) {
                            Text("${speed}×", color = Color.White, fontWeight = FontWeight.Bold)
                        }
                        IconButton(onClick = { loadTracks(); trackDialog = "audio" }) {
                            Icon(Icons.Default.MusicNote, "Audio tracks", tint = Color.White)
                        }
                        IconButton(onClick = { showSubMenu = true }) {
                            Icon(Icons.Default.Subtitles, "Subtitles", tint = Color.White)
                        }
                        IconButton(onClick = {
                            aspectIndex = (aspectIndex + 1) % aspects.size
                            applyAspect(aspectIndex, mpv)
                            showIndicator("Aspect: ${aspects[aspectIndex].first}")
                        }) { Icon(Icons.Default.AspectRatio, "Aspect ratio", tint = Color.White) }
                        if (nextItem != null) {
                            IconButton(onClick = { saveProgress(); onNext() }) {
                                Icon(Icons.Default.SkipNext, "Next episode", tint = Color.White)
                            }
                        }
                    }
                }
            }
        }
    }

    if (showSpeed) {
        AlertDialog(
            onDismissRequest = { showSpeed = false },
            title = { Text("Playback speed") },
            text = {
                Column {
                    listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f).forEach { s ->
                        Row(
                            modifier = Modifier.fillMaxWidth().clickable {
                                speed = s
                                mpv?.setPropertyDouble("speed", s.toDouble())
                                showSpeed = false
                            }.padding(vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(selected = speed == s, onClick = null)
                            Text("  ${s}×")
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showSpeed = false }) { Text("Close") } },
        )
    }

    trackDialog?.let { kind ->
        val list = tracks.filter { it.type == if (kind == "audio") "audio" else "sub" }
        AlertDialog(
            onDismissRequest = { trackDialog = null },
            title = { Text(if (kind == "audio") "Audio track" else "Subtitle track") },
            text = {
                Column {
                    if (kind == "audio") {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Delay ${"%.1f".format(audioDelay)}s", modifier = Modifier.weight(1f))
                            OutlinedButton(onClick = {
                                audioDelay = "%.1f".format(audioDelay - 0.1f).toFloatOrNull() ?: 0f
                                mpv?.setPropertyDouble("audio-delay", audioDelay.toDouble())
                            }) { Text("-0.1") }
                            Spacer(Modifier.width(8.dp))
                            OutlinedButton(onClick = {
                                audioDelay = "%.1f".format(audioDelay + 0.1f).toFloatOrNull() ?: 0f
                                mpv?.setPropertyDouble("audio-delay", audioDelay.toDouble())
                            }) { Text("+0.1") }
                        }
                        Spacer(Modifier.height(6.dp))
                    }
                    if (kind == "sub") {
                        Row(
                            modifier = Modifier.fillMaxWidth().clickable {
                                mpv?.setPropertyString("sid", "no"); trackDialog = null
                            }.padding(vertical = 10.dp)
                        ) { Text("Off") }
                    }
                    if (list.isEmpty()) {
                        Text("No ${if (kind == "audio") "audio" else "subtitle"} tracks in this file.")
                    }
                    list.forEach { track ->
                        Row(
                            modifier = Modifier.fillMaxWidth().clickable {
                                if (kind == "audio") mpv?.setPropertyInt("aid", track.id.toInt())
                                else mpv?.setPropertyInt("sid", track.id.toInt())
                                trackDialog = null
                            }.padding(vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(selected = track.selected, onClick = null)
                            Text("  ${track.label}")
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { trackDialog = null }) { Text("Close") } },
        )
    }

    if (showSubMenu) {
        AlertDialog(
            onDismissRequest = { showSubMenu = false },
            title = { Text("Subtitles") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Show subtitles", modifier = Modifier.weight(1f))
                        Switch(checked = subsVisible, onCheckedChange = {
                            subsVisible = it
                            mpv?.setPropertyString("sub-visibility", if (it) "yes" else "no")
                        })
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Delay ${"%.1f".format(subDelay)}s", modifier = Modifier.weight(1f))
                        OutlinedButton(onClick = {
                            subDelay -= 0.1f; mpv?.setPropertyDouble("sub-delay", subDelay.toDouble())
                        }) { Text("-0.1") }
                        Spacer(Modifier.width(8.dp))
                        OutlinedButton(onClick = {
                            subDelay += 0.1f; mpv?.setPropertyDouble("sub-delay", subDelay.toDouble())
                        }) { Text("+0.1") }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Size ${"%.1f".format(subScale)}×", modifier = Modifier.weight(1f))
                        OutlinedButton(onClick = {
                            subScale = (subScale - 0.1f).coerceAtLeast(0.4f)
                            mpv?.setPropertyDouble("sub-scale", subScale.toDouble())
                        }) { Text("Smaller") }
                        Spacer(Modifier.width(8.dp))
                        OutlinedButton(onClick = {
                            subScale = (subScale + 0.1f).coerceAtMost(2.5f)
                            mpv?.setPropertyDouble("sub-scale", subScale.toDouble())
                        }) { Text("Bigger") }
                    }
                    OutlinedButton(
                        onClick = { loadTracks(); showSubMenu = false; trackDialog = "sub" },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("Choose subtitle track") }
                    Button(
                        onClick = {
                            showSubMenu = false
                            showSubtitleDownload = true
                            subtitleSearching = true
                            subtitleStatus = null
                            scope.launch {
                                val results = withContext(Dispatchers.IO) {
                                    subtitleClient.search(item, store.subtitleLanguage)
                                }
                                subtitleResults = results
                                subtitleSearching = false
                                if (results.isEmpty()) {
                                    subtitleStatus = "No subtitles found online for this title/language. " +
                                        "For movies, add an OpenSubtitles API key in Settings."
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("Download subtitles online") }
                }
            },
            confirmButton = { TextButton(onClick = { showSubMenu = false }) { Text("Close") } },
        )
    }

    if (showSubtitleDownload) {
        Dialog(onDismissRequest = { showSubtitleDownload = false }) {
            Surface(shape = RoundedCornerShape(16.dp)) {
                Column(modifier = Modifier.padding(20.dp)) {
                    Text("Online subtitles", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Language: ${store.subtitleLanguage.uppercase()} (change in Settings)",
                        fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(12.dp))
                    when {
                        subtitleSearching -> Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(modifier = Modifier.size(20.dp))
                            Text("  Searching…")
                        }
                        subtitleStatus != null && subtitleResults.isEmpty() ->
                            Text(subtitleStatus!!, fontSize = 14.sp)
                        else -> LazyColumn(modifier = Modifier.heightIn(max = 380.dp)) {
                            items(subtitleResults) { result ->
                                Column(
                                    modifier = Modifier.fillMaxWidth().clickable {
                                        subtitleStatus = "Downloading…"
                                        scope.launch {
                                            val file = withContext(Dispatchers.IO) {
                                                subtitleClient.download(
                                                    result,
                                                    File(context.filesDir, "subtitles"),
                                                    item.displayTitle,
                                                )
                                            }
                                            if (file != null) {
                                                item.downloadedSubtitlePath = file.absolutePath
                                                mpv?.command(arrayOf("sub-add", file.absolutePath, "select"))
                                                subtitleStatus = "Subtitle loaded ✓"
                                                showIndicator("Subtitles loaded")
                                                delay(600)
                                                showSubtitleDownload = false
                                            } else {
                                                subtitleStatus = if (result.provider == "OpenSubtitles") {
                                                    "Download needs your OpenSubtitles API key in Settings."
                                                } else "Download failed. Check connection and retry."
                                            }
                                        }
                                    }.padding(vertical = 10.dp)
                                ) {
                                    Text(result.label, fontSize = 14.sp, maxLines = 2)
                                    Text(
                                        "${result.provider} · ${result.language} · ${result.downloads} downloads",
                                        fontSize = 12.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                HorizontalDivider()
                            }
                        }
                    }
                    subtitleStatus?.let {
                        if (subtitleResults.isNotEmpty()) {
                            Spacer(Modifier.height(8.dp)); Text(it, fontSize = 13.sp)
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    TextButton(
                        onClick = { showSubtitleDownload = false },
                        modifier = Modifier.align(Alignment.End),
                    ) { Text("Close") }
                }
            }
        }
    }
}
