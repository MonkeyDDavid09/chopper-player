package com.chopper.player.ui

import android.app.Activity
import android.app.PictureInPictureParams
import android.content.Context
import android.content.pm.ActivityInfo
import android.media.AudioManager
import android.net.Uri
import android.util.Rational
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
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
    var boostSpeed by remember { mutableIntStateOf(0) } // 0 = normal, 2/3/4 = hold-to-boost
    val speedOptions = listOf(0.25f, 0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f, 2.5f, 3f, 4f)
    fun speedLabel(s: Float): String =
        "${if (s == s.toInt().toFloat()) s.toInt().toString() else s.toString()}×"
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
    var rotation by remember { mutableIntStateOf(0) }
    var loopOn by remember { mutableStateOf(false) }
    val seekStepMs = store.seekStepSec * 1000L
    val originalOrientation = remember {
        activity?.requestedOrientation ?: ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
    }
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

    // Back gesture / button leaves the player (saves progress first).
    BackHandler(enabled = !inPip) {
        saveProgress()
        onBack()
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
            runCatching { activity?.requestedOrientation = originalOrientation }
            runCatching { instance?.destroy() }
            mpv = null
        }
    }

    // Keep the screen awake only while playing and only if the user turned the option on.
    LaunchedEffect(paused, inPip) {
        if (store.keepScreenOn && !paused) {
            runCatching { activity?.window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
        } else {
            runCatching { activity?.window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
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

    // Position polling + periodic progress save + screen orientation that matches the video.
    var orientationApplied by remember { mutableStateOf(false) }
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
            if (fileLoaded && !orientationApplied) {
                fun dim(name: String): Int? = runCatching {
                    instance.getPropertyString(name)?.trim()?.toDoubleOrNull()?.toInt()
                }.getOrNull()?.takeIf { it > 0 }
                val w = dim("video-params/w") ?: dim("dwidth")
                val h = dim("video-params/h") ?: dim("dheight")
                if (w != null && h != null) {
                    val rotate = runCatching { instance.getPropertyInt("video-params/rotate") }
                        .getOrNull() ?: 0
                    val landscape = if (rotate % 180 != 0) h > w else w > h
                    orientationApplied = true
                    if (!inPip) {
                        runCatching {
                            activity?.requestedOrientation = if (landscape) {
                                ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                            } else {
                                ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
                            }
                        }
                    }
                }
            }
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
                        if (!locked) {
                            detectTapGestures(
                                onTap = { controlsVisible = !controlsVisible },
                                onDoubleTap = { offset ->
                                    // Centre third = play/pause. Left / right third = seek jump.
                                    val w = size.width.toFloat()
                                    when {
                                        store.doubleTapPlayPause && offset.x < w / 3f -> {
                                            seekTo(positionMs - seekStepMs)
                                            showIndicator("-${seekStepMs / 1000}s")
                                        }
                                        store.doubleTapPlayPause && offset.x > w * 2f / 3f -> {
                                            seekTo(positionMs + seekStepMs)
                                            showIndicator("+${seekStepMs / 1000}s")
                                        }
                                        else -> {
                                            val willPause = !paused
                                            togglePause()
                                            showIndicator(if (willPause) "Paused" else "Playing")
                                        }
                                    }
                                },
                                onLongPress = {
                                    // Hold = 2× speed. Keep holding and swipe right = 3×, further right = 4×.
                                    boostSpeed = 2
                                    mpv?.setPropertyDouble("speed", 2.0)
                                    showIndicator("2× · swipe right for 4×")
                                },
                                onPress = {
                                    try {
                                        tryAwaitRelease()
                                    } finally {
                                        if (boostSpeed > 0) {
                                            boostSpeed = 0
                                            mpv?.setPropertyDouble("speed", speed.toDouble())
                                            showIndicator(speedLabel(speed))
                                        }
                                    }
                                },
                            )
                        }
                    }
                    // While holding, track the finger and change 2× to 3× / 4× on a right swipe.
                    .pointerInput(locked) {
                        if (locked) return@pointerInput
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            val originX = down.position.x
                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                if (!change.pressed) break
                                if (boostSpeed > 0) {
                                    val dx = change.position.x - originX
                                    val target = when {
                                        dx > size.width * 0.45f -> 4
                                        dx > size.width * 0.20f -> 3
                                        else -> 2
                                    }
                                    if (target != boostSpeed) {
                                        boostSpeed = target
                                        mpv?.setPropertyDouble("speed", target.toDouble())
                                        showIndicator("$target×")
                                    }
                                }
                            }
                        }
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
                                if (locked || boostSpeed > 0) return@detectDragGestures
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
                                if (!locked && boostSpeed == 0 && horizontal == true) {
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
                indicator != null -> GlassSurface(shape = RoundedCornerShape(16.dp)) {
                    Text(
                        indicator!!, color = Color.White, fontSize = 17.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 11.dp),
                    )
                }
            }
        }

        // Locked: only unlock button
        if (locked && !inPip) {
            GlassIconButton(
                onClick = { locked = false; controlsVisible = true },
                icon = Icons.Default.Lock,
                contentDescription = "Unlock",
                modifier = Modifier.align(Alignment.BottomStart).padding(20.dp),
                size = 52.dp,
            )
        }

        // Glass controls overlay
        if (controlsVisible && !locked && !inPip && errorText == null) {
            Box(modifier = Modifier.fillMaxSize().background(Color(0x4D000000))) {
                Row(
                    modifier = Modifier.fillMaxWidth().align(Alignment.TopCenter)
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = { saveProgress(); onBack() }, modifier = Modifier.size(40.dp)) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back",
                            tint = Color.White, modifier = Modifier.size(22.dp),
                        )
                    }
                    Spacer(Modifier.width(4.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            item.displayTitle, color = Color.White, fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold, maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        val epLabel = when {
                            item.season != null && item.episode != null ->
                                "S${item.season} E${item.episode}" +
                                    (item.episodeTitle?.let { " · $it" } ?: "")
                            item.episode != null -> "Episode ${item.episode}"
                            else -> item.fileName
                        }
                        Text(
                            epLabel, color = Color(0xFFCCCCCC), fontSize = 11.sp,
                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Spacer(Modifier.width(4.dp))
                    IconButton(
                        onClick = {
                            saveProgress()
                            runCatching {
                                activity?.enterPictureInPictureMode(
                                    PictureInPictureParams.Builder()
                                        .setAspectRatio(Rational(16, 9)).build()
                                )
                            }
                        },
                        modifier = Modifier.size(40.dp),
                    ) {
                        Icon(
                            Icons.Default.PictureInPictureAlt,
                            contentDescription = "Picture in picture",
                            tint = Color.White, modifier = Modifier.size(22.dp),
                        )
                    }
                }

                // Centre: small play/pause only.
                Box(
                    modifier = Modifier.align(Alignment.Center).size(64.dp)
                        .clip(CircleShape).clickable { togglePause() },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        if (paused) Icons.Default.PlayArrow else Icons.Default.Pause,
                        contentDescription = if (paused) "Play" else "Pause",
                        tint = Color.White, modifier = Modifier.size(44.dp),
                    )
                }

                // Bottom: compact row of small icon buttons above the seek bar.
                Column(
                    modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                        .padding(horizontal = 6.dp, vertical = 6.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .background(Color(0x990A0D12))
                        .border(1.dp, GlassBorder, RoundedCornerShape(18.dp))
                        .padding(vertical = 4.dp),
                ) {
                    LazyRow(
                        modifier = Modifier.fillMaxWidth(),
                        contentPadding = PaddingValues(horizontal = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        item {
                            PlayerIconButton(
                                icon = when (seekStepMs) {
                                    5_000L -> Icons.Default.Replay5
                                    15_000L, 30_000L -> Icons.Default.Replay30
                                    else -> Icons.Default.Replay10
                                },
                                contentDescription = "Back ${seekStepMs / 1000} seconds",
                            ) { seekTo(positionMs - seekStepMs) }
                        }
                        item {
                            PlayerIconButton(
                                icon = when (seekStepMs) {
                                    5_000L -> Icons.Default.Forward5
                                    15_000L, 30_000L -> Icons.Default.Forward30
                                    else -> Icons.Default.Forward10
                                },
                                contentDescription = "Forward ${seekStepMs / 1000} seconds",
                            ) { seekTo(positionMs + seekStepMs) }
                        }
                        item {
                            PlayerIconButton(
                                icon = Icons.Default.Headset,
                                contentDescription = "Audio track",
                            ) { loadTracks(); trackDialog = "audio" }
                        }
                        item {
                            PlayerIconButton(
                                icon = Icons.Default.Subtitles,
                                contentDescription = "Subtitles",
                            ) { showSubMenu = true }
                        }
                        item {
                            PlayerTextButton(
                                text = speedLabel(speed),
                                contentDescription = "Playback speed",
                            ) { showSpeed = true }
                        }
                        item {
                            PlayerIconButton(
                                icon = Icons.Default.AspectRatio,
                                contentDescription = "Aspect ratio",
                            ) {
                                aspectIndex = (aspectIndex + 1) % aspects.size
                                applyAspect(aspectIndex, mpv)
                                showIndicator("Aspect: ${aspects[aspectIndex].first}")
                            }
                        }
                        item {
                            PlayerIconButton(
                                icon = Icons.Default.LockOpen,
                                contentDescription = "Lock controls",
                            ) { locked = true; controlsVisible = true }
                        }
                        item {
                            PlayerIconButton(
                                icon = Icons.Default.ScreenRotation,
                                contentDescription = "Rotate video",
                            ) {
                                rotation = (rotation + 90) % 360
                                mpv?.setPropertyInt("video-rotate", rotation)
                                showIndicator("Rotate: $rotation°")
                            }
                        }
                        item {
                            PlayerIconButton(
                                icon = Icons.Default.Loop,
                                contentDescription = "Loop this file",
                                active = loopOn,
                            ) {
                                loopOn = !loopOn
                                mpv?.setPropertyString("loop-file", if (loopOn) "inf" else "no")
                                showIndicator(if (loopOn) "Loop on" else "Loop off")
                            }
                        }
                        if (nextItem != null) {
                            item {
                                PlayerIconButton(
                                    icon = Icons.Default.SkipNext,
                                    contentDescription = "Next video",
                                ) { saveProgress(); onNext() }
                            }
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            formatDuration(seekPreviewMs ?: positionMs),
                            color = Color.White, fontSize = 12.sp,
                        )
                        SeekBar(
                            positionMs = positionMs,
                            durationMs = durationMs,
                            onPreview = { seekPreviewMs = it },
                            onSeek = { seekTo(it) },
                            modifier = Modifier.weight(1f).padding(horizontal = 10.dp),
                        )
                        Text(
                            "-" + formatDuration(
                                (durationMs - (seekPreviewMs ?: positionMs)).coerceAtLeast(0)
                            ),
                            color = Color.White, fontSize = 12.sp,
                        )
                    }
                }
            }
        }
    }

    if (showSpeed) {
        val accent = MaterialTheme.colorScheme.primary
        GlassDialog(title = "Playback speed", onDismiss = { showSpeed = false }) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                speedOptions.chunked(3).forEach { rowSpeeds ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        rowSpeeds.forEach { s ->
                            val selected = speed == s
                            Box(
                                modifier = Modifier.weight(1f).height(44.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(
                                        if (selected) accent.copy(alpha = 0.20f) else Color(0x14FFFFFF)
                                    )
                                    .border(
                                        1.dp,
                                        if (selected) accent else Color(0x1FFFFFFF),
                                        RoundedCornerShape(14.dp),
                                    )
                                    .clickable {
                                        speed = s
                                        mpv?.setPropertyDouble("speed", s.toDouble())
                                        showSpeed = false
                                    },
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    speedLabel(s),
                                    color = Color.White,
                                    fontSize = 15.sp,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                )
                            }
                        }
                        repeat(3 - rowSpeeds.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
                Spacer(Modifier.height(2.dp))
                Text(
                    "Hold the video for 2×. Keep holding and swipe right for 3× or 4×.",
                    color = Color(0xFF9FB0C9), fontSize = 12.sp,
                )
            }
        }
    }

    trackDialog?.let { kind ->
        val list = tracks.filter { it.type == if (kind == "audio") "audio" else "sub" }
        GlassDialog(
            title = if (kind == "audio") "Audio track" else "Subtitle track",
            onDismiss = { trackDialog = null },
        ) {
            Column(
                modifier = Modifier.heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (kind == "audio") {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            "Audio delay", color = Color(0xFF9FB0C9), fontSize = 13.sp,
                            modifier = Modifier.weight(1f),
                        )
                        GlassPillButton("-0.1") {
                            audioDelay = "%.1f".format(audioDelay - 0.1f).toFloatOrNull() ?: 0f
                            mpv?.setPropertyDouble("audio-delay", audioDelay.toDouble())
                        }
                        Spacer(Modifier.width(8.dp))
                        Text(
                            "${"%.1f".format(audioDelay)}s", color = Color.White, fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 8.dp),
                        )
                        Spacer(Modifier.width(4.dp))
                        GlassPillButton("+0.1") {
                            audioDelay = "%.1f".format(audioDelay + 0.1f).toFloatOrNull() ?: 0f
                            mpv?.setPropertyDouble("audio-delay", audioDelay.toDouble())
                        }
                    }
                    Spacer(Modifier.height(2.dp))
                }
                if (kind == "sub") {
                    TrackRow(
                        label = "Off",
                        selected = list.none { it.selected } && subsVisible,
                        onClick = { mpv?.setPropertyString("sid", "no"); trackDialog = null },
                    )
                }
                if (list.isEmpty()) {
                    Text(
                        "No ${if (kind == "audio") "audio" else "subtitle"} tracks in this file.",
                        color = Color(0xFF9FB0C9), fontSize = 13.sp,
                        modifier = Modifier.padding(vertical = 6.dp),
                    )
                }
                list.forEach { track ->
                    TrackRow(
                        label = track.label,
                        selected = track.selected,
                        onClick = {
                            if (kind == "audio") mpv?.setPropertyInt("aid", track.id.toInt())
                            else mpv?.setPropertyInt("sid", track.id.toInt())
                            trackDialog = null
                        },
                    )
                }
            }
        }
    }

    if (showSubMenu) {
        GlassDialog(title = "Subtitles", onDismiss = { showSubMenu = false }) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Show subtitles", modifier = Modifier.weight(1f), color = Color.White, fontSize = 14.sp)
                    Switch(checked = subsVisible, onCheckedChange = {
                        subsVisible = it
                        mpv?.setPropertyString("sub-visibility", if (it) "yes" else "no")
                    })
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "Delay", color = Color(0xFF9FB0C9), fontSize = 13.sp,
                        modifier = Modifier.weight(1f),
                    )
                    GlassPillButton("-0.1") {
                        subDelay -= 0.1f; mpv?.setPropertyDouble("sub-delay", subDelay.toDouble())
                    }
                    Text(
                        "${"%.1f".format(subDelay)}s", color = Color.White, fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 8.dp),
                    )
                    GlassPillButton("+0.1") {
                        subDelay += 0.1f; mpv?.setPropertyDouble("sub-delay", subDelay.toDouble())
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "Size", color = Color(0xFF9FB0C9), fontSize = 13.sp,
                        modifier = Modifier.weight(1f),
                    )
                    GlassPillButton("Smaller") {
                        subScale = (subScale - 0.1f).coerceAtLeast(0.4f)
                        mpv?.setPropertyDouble("sub-scale", subScale.toDouble())
                    }
                    Text(
                        "${"%.1f".format(subScale)}×", color = Color.White, fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 8.dp),
                    )
                    GlassPillButton("Bigger") {
                        subScale = (subScale + 0.1f).coerceAtMost(2.5f)
                        mpv?.setPropertyDouble("sub-scale", subScale.toDouble())
                    }
                }
                Spacer(Modifier.height(2.dp))
                Row(
                    modifier = Modifier.fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color(0x1FFFFFFF))
                        .border(1.dp, GlassBorder, RoundedCornerShape(14.dp))
                        .clickable { loadTracks(); showSubMenu = false; trackDialog = "sub" }
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        Icons.Default.List, contentDescription = null,
                        tint = Color.White, modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(10.dp))
                    Text("Choose subtitle track", color = Color.White, fontSize = 14.sp)
                }
                Row(
                    modifier = Modifier.fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(MaterialTheme.colorScheme.primary)
                        .clickable {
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
                        }
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        Icons.Default.CloudDownload, contentDescription = null,
                        tint = Color.White, modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        "Download subtitles online", color = Color.White, fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }
    }

    if (showSubtitleDownload) {
        GlassDialog(title = "Online subtitles", onDismiss = { showSubtitleDownload = false }) {
            Text(
                "Language: ${store.subtitleLanguage.uppercase()} (change in Settings)",
                fontSize = 12.sp, color = Color(0xFF9FB0C9),
            )
            Spacer(Modifier.height(10.dp))
            when {
                subtitleSearching -> Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp), strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Spacer(Modifier.width(10.dp))
                    Text("Searching…", color = Color.White, fontSize = 14.sp)
                }
                subtitleStatus != null && subtitleResults.isEmpty() ->
                    Text(subtitleStatus!!, fontSize = 14.sp, color = Color.White)
                else -> LazyColumn(
                    modifier = Modifier.heightIn(max = 360.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    items(subtitleResults) { result ->
                        Column(
                            modifier = Modifier.fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(Color(0x14FFFFFF))
                                .border(1.dp, Color(0x1FFFFFFF), RoundedCornerShape(14.dp))
                                .clickable {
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
                                }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                        ) {
                            Text(
                                result.label, fontSize = 14.sp, maxLines = 2,
                                color = Color.White, fontWeight = FontWeight.Medium,
                            )
                            Text(
                                "${result.provider} · ${result.language} · ${result.downloads} downloads",
                                fontSize = 12.sp, color = Color(0xFF8FA1BC),
                            )
                        }
                    }
                }
            }
            subtitleStatus?.let {
                if (subtitleResults.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    Text(it, fontSize = 13.sp, color = Color.White)
                }
            }
        }
    }
}

/** Thick custom seek bar: tap to seek, drag to scrub. */
@Composable
private fun SeekBar(
    positionMs: Long,
    durationMs: Long,
    onPreview: (Long?) -> Unit,
    onSeek: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    var dragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(0f) }
    val fraction = if (dragging) dragFraction
    else if (durationMs > 0) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f
    val accent = MaterialTheme.colorScheme.primary
    BoxWithConstraints(
        modifier = modifier.height(34.dp)
            .pointerInput(durationMs) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    if (durationMs <= 0) return@awaitEachGesture
                    dragging = true
                    dragFraction = (down.position.x / size.width).coerceIn(0f, 1f)
                    onPreview((dragFraction * durationMs).toLong())
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) break
                        if (change.positionChanged()) {
                            change.consume()
                            dragFraction = (change.position.x / size.width).coerceIn(0f, 1f)
                            onPreview((dragFraction * durationMs).toLong())
                        }
                    }
                    if (dragging) onSeek((dragFraction * durationMs).toLong())
                    dragging = false
                    onPreview(null)
                }
            },
        contentAlignment = Alignment.CenterStart,
    ) {
        val thumb = 16.dp
        Box(
            modifier = Modifier.fillMaxWidth().height(6.dp)
                .clip(RoundedCornerShape(50)).background(Color(0x59FFFFFF))
        )
        Box(
            modifier = Modifier.fillMaxWidth(fraction).height(6.dp)
                .clip(RoundedCornerShape(50)).background(accent)
        )
        Box(
            modifier = Modifier.offset(x = (maxWidth - thumb) * fraction).size(thumb)
                .clip(CircleShape).background(accent)
                .border(2.dp, Color.White, CircleShape)
        )
    }
}

@Composable
private fun PlayerIconButton(
    icon: ImageVector,
    contentDescription: String,
    active: Boolean = false,
    onClick: () -> Unit,
) {
    val accent = MaterialTheme.colorScheme.primary
    Box(
        modifier = Modifier.size(40.dp).clip(RoundedCornerShape(10.dp))
            .background(if (active) accent.copy(alpha = 0.25f) else Color.Transparent)
            .clickable { onClick() },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            icon, contentDescription = contentDescription,
            tint = if (active) accent else Color.White,
            modifier = Modifier.size(22.dp),
        )
    }
}

@Composable
private fun PlayerTextButton(
    text: String,
    contentDescription: String,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier.size(40.dp).clip(RoundedCornerShape(10.dp))
            .clickable { onClick() },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text, color = Color.White, fontSize = 13.sp,
            fontWeight = FontWeight.Bold, maxLines = 1,
        )
    }
}

@Composable
private fun TrackRow(label: String, selected: Boolean, onClick: () -> Unit) {
    val accent = MaterialTheme.colorScheme.primary
    Row(
        modifier = Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(if (selected) accent.copy(alpha = 0.20f) else Color(0x14FFFFFF))
            .border(1.dp, if (selected) accent else Color(0x1FFFFFFF), RoundedCornerShape(14.dp))
            .clickable { onClick() }
            .padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            label,
            color = Color.White,
            fontSize = 14.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            modifier = Modifier.weight(1f),
        )
        if (selected) {
            Icon(
                Icons.Default.Check, contentDescription = "Selected",
                tint = accent, modifier = Modifier.size(18.dp),
            )
        }
    }
}
