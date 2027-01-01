package com.chopper.player.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val speedOptions = listOf(0.25f, 0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f, 2.5f, 3f, 4f)

private fun speedLabel(s: Float): String =
    "${if (s == s.toInt().toFloat()) s.toInt().toString() else s.toString()}×"

@Composable
internal fun SpeedDialog(
    speed: Float,
    onSelect: (Float) -> Unit,
    onDismiss: () -> Unit,
) {
    val accent = MaterialTheme.colorScheme.primary
    GlassDialog(title = "Playback speed", onDismiss = onDismiss) {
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
                                .clickable { onSelect(s) },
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

@Composable
internal fun TrackDialog(
    kind: String,
    tracks: List<TrackInfo>,
    audioDelay: Float,
    subsVisible: Boolean,
    onAudioDelay: (Float) -> Unit,
    onSelectTrack: (String, Long) -> Unit,
    onDismiss: () -> Unit,
) {
    val list = tracks.filter { it.type == if (kind == "audio") "audio" else "sub" }
    GlassDialog(
        title = if (kind == "audio") "Audio track" else "Subtitle track",
        onDismiss = onDismiss,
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
                        onAudioDelay("%.1f".format(audioDelay - 0.1f).toFloatOrNull() ?: 0f)
                    }
                    Spacer(Modifier.width(8.dp))
                    Text(
                        "${"%.1f".format(audioDelay)}s", color = Color.White, fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 8.dp),
                    )
                    Spacer(Modifier.width(4.dp))
                    GlassPillButton("+0.1") {
                        onAudioDelay("%.1f".format(audioDelay + 0.1f).toFloatOrNull() ?: 0f)
                    }
                }
                Spacer(Modifier.height(2.dp))
            }
            if (kind == "sub") {
                TrackRow(
                    label = "Off",
                    selected = list.none { it.selected } && subsVisible,
                    onClick = { onSelectTrack(kind, -1L) },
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
                    onClick = { onSelectTrack(kind, track.id) },
                )
            }
        }
    }
}
