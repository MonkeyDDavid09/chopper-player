package com.chopper.player.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.List
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.chopper.player.data.SubtitleResult

@Composable
internal fun SubtitleMenuDialog(
    subsVisible: Boolean,
    subDelay: Float,
    subScale: Float,
    onVisibleChange: (Boolean) -> Unit,
    onDelayChange: (Float) -> Unit,
    onScaleChange: (Float) -> Unit,
    onChooseTrack: () -> Unit,
    onSearchOnline: () -> Unit,
    onDismiss: () -> Unit,
) {
    GlassDialog(title = "Subtitles", onDismiss = onDismiss) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Show subtitles", modifier = Modifier.weight(1f), color = Color.White, fontSize = 14.sp)
                Switch(checked = subsVisible, onCheckedChange = onVisibleChange)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Delay", color = Color(0xFF9FB0C9), fontSize = 13.sp,
                    modifier = Modifier.weight(1f),
                )
                GlassPillButton("-0.1") { onDelayChange(subDelay - 0.1f) }
                Text(
                    "${"%.1f".format(subDelay)}s", color = Color.White, fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 8.dp),
                )
                GlassPillButton("+0.1") { onDelayChange(subDelay + 0.1f) }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Size", color = Color(0xFF9FB0C9), fontSize = 13.sp,
                    modifier = Modifier.weight(1f),
                )
                GlassPillButton("Smaller") { onScaleChange((subScale - 0.1f).coerceAtLeast(0.4f)) }
                Text(
                    "${"%.1f".format(subScale)}×", color = Color.White, fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 8.dp),
                )
                GlassPillButton("Bigger") { onScaleChange((subScale + 0.1f).coerceAtMost(2.5f)) }
            }
            Spacer(Modifier.height(2.dp))
            Row(
                modifier = Modifier.fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color(0x1FFFFFFF))
                    .border(1.dp, GlassBorder, RoundedCornerShape(14.dp))
                    .clickable { onChooseTrack() }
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
                    .clickable { onSearchOnline() }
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

@Composable
internal fun SubtitleDownloadDialog(
    searching: Boolean,
    status: String?,
    results: List<SubtitleResult>,
    language: String,
    onDownload: (SubtitleResult) -> Unit,
    onDismiss: () -> Unit,
) {
    GlassDialog(title = "Online subtitles", onDismiss = onDismiss) {
        Text(
            "Language: ${language.uppercase()} (change in Settings)",
            fontSize = 12.sp, color = Color(0xFF9FB0C9),
        )
        Spacer(Modifier.height(10.dp))
        when {
            searching -> Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(
                    modifier = Modifier.size(20.dp), strokeWidth = 2.dp,
                    color = MaterialTheme.colorScheme.primary,
                )
                Spacer(Modifier.width(10.dp))
                Text("Searching…", color = Color.White, fontSize = 14.sp)
            }
            status != null && results.isEmpty() ->
                Text(status, fontSize = 14.sp, color = Color.White)
            else -> LazyColumn(
                modifier = Modifier.heightIn(max = 360.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                items(results) { result ->
                    Column(
                        modifier = Modifier.fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color(0x14FFFFFF))
                            .border(1.dp, Color(0x1FFFFFFF), RoundedCornerShape(14.dp))
                            .clickable { onDownload(result) }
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
        status?.let {
            if (results.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                Text(it, fontSize = 13.sp, color = Color.White)
            }
        }
    }
}
