package com.chopper.player.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.chopper.player.data.Updater
import java.io.File

/** Dialog: shows a new version, downloads the APK in the app, then opens the installer. */
@Composable
fun UpdateDialog(controller: LibraryController, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val update = controller.update
    var permissionAsked by remember { mutableStateOf(false) }

    // When the download finishes and install permission is already granted, open the installer.
    LaunchedEffect(controller.updateApkPath) {
        val path = controller.updateApkPath
        if (path != null && !controller.updateInstallLaunched && Updater.canInstall(context)) {
            controller.markInstallLaunched()
            Updater.install(context, File(path))
        }
    }

    GlassDialog(
        title = if (update != null) "Update ${update.version}" else "Updates",
        onDismiss = onDismiss,
    ) {
        when {
            controller.updateChecking && update == null -> Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(vertical = 10.dp),
            ) {
                CircularProgressIndicator(
                    modifier = Modifier.size(20.dp), strokeWidth = 2.dp,
                    color = MaterialTheme.colorScheme.primary,
                )
                Spacer(Modifier.size(12.dp))
                Text("Checking for updates…", color = Color.White, fontSize = 14.sp)
            }

            update == null -> Column {
                Text(
                    controller.updateError ?: "You already have the latest version.",
                    color = Color(0xFFD6DEEA), fontSize = 14.sp,
                )
                Spacer(Modifier.height(12.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = { controller.checkForUpdate(silent = false) }) {
                        Text("Check again")
                    }
                }
            }

            else -> Column {
                Text(
                    "Installed: v${controller.currentVersion()}" +
                        if (update.sizeBytes > 0) "  ·  ${formatSize(update.sizeBytes)}" else "",
                    color = Color(0xFF9FB0C9), fontSize = 12.sp,
                )
                if (update.notes.isNotBlank()) {
                    Spacer(Modifier.height(10.dp))
                    Box(
                        modifier = Modifier.fillMaxWidth().heightIn(max = 180.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color(0x14FFFFFF))
                            .border(1.dp, GlassBorder, RoundedCornerShape(14.dp))
                            .verticalScroll(rememberScrollState())
                            .padding(12.dp),
                    ) {
                        Text(
                            update.notes, color = Color(0xFFD6DEEA), fontSize = 13.sp,
                            maxLines = 30, overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Spacer(Modifier.height(14.dp))

                val apkPath = controller.updateApkPath
                when {
                    controller.updateDownloading -> Column {
                        LinearProgressIndicator(
                            progress = { controller.updateProgress },
                            modifier = Modifier.fillMaxWidth().height(6.dp)
                                .clip(RoundedCornerShape(50)),
                            color = MaterialTheme.colorScheme.primary,
                            trackColor = Color(0x33FFFFFF),
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "Downloading… ${(controller.updateProgress * 100).toInt()}%",
                            color = Color(0xFFD6DEEA), fontSize = 13.sp,
                        )
                    }

                    apkPath != null -> Column {
                        Button(
                            onClick = {
                                if (!Updater.canInstall(context)) {
                                    permissionAsked = true
                                    Updater.openInstallSettings(context)
                                } else {
                                    Updater.install(context, File(apkPath))
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(if (permissionAsked) "Open install settings" else "Install update")
                        }
                        if (permissionAsked) {
                            Spacer(Modifier.height(8.dp))
                            Text(
                                "Allow installs from Chopper Player on the next screen, " +
                                    "then come back and tap Install update.",
                                color = Color(0xFF9FB0C9), fontSize = 12.sp,
                            )
                        }
                    }

                    else -> Button(
                        onClick = {
                            if (!Updater.canInstall(context)) {
                                permissionAsked = true
                                Updater.openInstallSettings(context)
                            }
                            controller.downloadUpdate()
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("Download and install")
                    }
                }

                controller.updateError?.let { err ->
                    Spacer(Modifier.height(8.dp))
                    Text(err, color = Color(0xFFFF8A80), fontSize = 12.sp)
                }

                Spacer(Modifier.height(4.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onDismiss) { Text("Later") }
                }
            }
        }
    }
}

/** Compact banner shown on Home when a new version is ready. */
@Composable
fun UpdateBanner(version: String, onClick: () -> Unit, onDismiss: () -> Unit) {
    GlassSurface(
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp).fillMaxWidth()
            .clip(RoundedCornerShape(16.dp)),
        shape = RoundedCornerShape(16.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 14.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier.size(8.dp).clip(RoundedCornerShape(50))
                    .background(MaterialTheme.colorScheme.primary)
            )
            Spacer(Modifier.size(10.dp))
            Text(
                "Update $version is ready",
                color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = onClick) { Text("Get") }
            TextButton(onClick = onDismiss) { Text("Later", color = Color(0xFF9FB0C9)) }
        }
    }
}
