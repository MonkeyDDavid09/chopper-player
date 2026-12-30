package com.chopper.player

import android.app.Application
import android.content.Intent
import android.content.res.Configuration
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import com.chopper.player.data.FilenameParser
import com.chopper.player.data.MediaItem
import com.chopper.player.ui.AccentChoices
import com.chopper.player.ui.ChopperRoot
import com.chopper.player.ui.LibraryController

class ChopperApp : Application()

class MainActivity : ComponentActivity() {
    private lateinit var controller: LibraryController
    private var inPip by mutableStateOf(false)
    private var externalItem by mutableStateOf<MediaItem?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        controller = LibraryController(this)
        externalItem = itemFromIntent(intent)
        setContent {
            val accent = AccentChoices[controller.accent] ?: Color(0xFFFF7A1A)
            MaterialTheme(
                colorScheme = darkColorScheme(
                    primary = accent,
                    onPrimary = Color.White,
                    background = Color(0xFF0B0E14),
                    surface = Color(0xFF141B28),
                    onSurface = Color.White,
                    onBackground = Color.White,
                )
            ) {
                Surface(modifier = Modifier.fillMaxSize(), color = Color(0xFF0B0E14)) {
                    ChopperRoot(
                        controller = controller,
                        inPip = inPip,
                        externalItem = externalItem,
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        itemFromIntent(intent)?.let { externalItem = it }
    }

    override fun onPictureInPictureModeChanged(
        isInPictureInPictureMode: Boolean,
        newConfig: Configuration,
    ) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        inPip = isInPictureInPictureMode
    }

    private fun itemFromIntent(intent: Intent?): MediaItem? {
        if (intent?.action != Intent.ACTION_VIEW) return null
        val uri: Uri = intent.data ?: return null
        runCatching {
            contentResolver.takePersistableUriPermission(
                uri, Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
        }
        var name = uri.lastPathSegment?.substringAfterLast('/') ?: "Video"
        runCatching {
            contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        cursor.getString(0)?.let { name = it }
                    }
                }
        }
        return MediaItem(
            id = uri.toString(),
            fileName = name,
            parsed = FilenameParser.parse(name),
        )
    }
}
