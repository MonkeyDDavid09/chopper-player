package com.chopper.player.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.chopper.player.data.MediaItem

/** The glass controls overlay shown while the user is tapping around in the player. */
@Composable
internal fun PlayerControls(
    item: MediaItem,
    paused: Boolean,
    positionMs: Long,
    durationMs: Long,
    seekPreviewMs: Long?,
    seekStepMs: Long,
    speedLabel: String,
    loopOn: Boolean,
    hasNext: Boolean,
    onBack: () -> Unit,
    onPip: () -> Unit,
    onTogglePause: () -> Unit,
    onSeekBy: (Long) -> Unit,
    onAudioTracks: () -> Unit,
    onSubMenu: () -> Unit,
    onSpeedMenu: () -> Unit,
    onAspectCycle: () -> Unit,
    onLock: () -> Unit,
    onRotate: () -> Unit,
    onLoopToggle: () -> Unit,
    onNext: () -> Unit,
    onSeekPreview: (Long?) -> Unit,
    onSeek: (Long) -> Unit,
) {
    Box(modifier = Modifier.fillMaxSize().background(Color(0x4D000000))) {
        Row(
            modifier = Modifier.fillMaxWidth().align(Alignment.TopCenter)
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack, modifier = Modifier.size(40.dp)) {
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
            IconButton(onClick = onPip, modifier = Modifier.size(40.dp)) {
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
                .clip(CircleShape).clickable { onTogglePause() },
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
                    ) { onSeekBy(-seekStepMs) }
                }
                item {
                    PlayerIconButton(
                        icon = when (seekStepMs) {
                            5_000L -> Icons.Default.Forward5
                            15_000L, 30_000L -> Icons.Default.Forward30
                            else -> Icons.Default.Forward10
                        },
                        contentDescription = "Forward ${seekStepMs / 1000} seconds",
                    ) { onSeekBy(seekStepMs) }
                }
                item {
                    PlayerIconButton(
                        icon = Icons.Default.Headset,
                        contentDescription = "Audio track",
                    ) { onAudioTracks() }
                }
                item {
                    PlayerIconButton(
                        icon = Icons.Default.Subtitles,
                        contentDescription = "Subtitles",
                    ) { onSubMenu() }
                }
                item {
                    PlayerTextButton(
                        text = speedLabel,
                        contentDescription = "Playback speed",
                    ) { onSpeedMenu() }
                }
                item {
                    PlayerIconButton(
                        icon = Icons.Default.AspectRatio,
                        contentDescription = "Aspect ratio",
                    ) { onAspectCycle() }
                }
                item {
                    PlayerIconButton(
                        icon = Icons.Default.LockOpen,
                        contentDescription = "Lock controls",
                    ) { onLock() }
                }
                item {
                    PlayerIconButton(
                        icon = Icons.Default.ScreenRotation,
                        contentDescription = "Rotate video",
                    ) { onRotate() }
                }
                item {
                    PlayerIconButton(
                        icon = Icons.Default.Loop,
                        contentDescription = "Loop this file",
                        active = loopOn,
                    ) { onLoopToggle() }
                }
                if (hasNext) {
                    item {
                        PlayerIconButton(
                            icon = Icons.Default.SkipNext,
                            contentDescription = "Next video",
                        ) { onNext() }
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
                    onPreview = onSeekPreview,
                    onSeek = onSeek,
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
