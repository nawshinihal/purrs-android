package com.purrs.app.ui.components

import android.graphics.Bitmap
import android.graphics.ColorSpace
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.purrs.app.media.EncryptedMediaRequest
import com.purrs.app.ui.viewmodel.LightboxMedia
import java.io.File

@Composable
fun ImageLightbox(
    media: LightboxMedia,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val model: Any? = remember(media) {
        val local = media.localMediaPath?.let { File(it) }?.takeIf { it.exists() }
        when {
            local != null -> local
            media.mediaKey != null && media.iv.isNotEmpty() -> EncryptedMediaRequest(
                mediaKey = media.mediaKey,
                iv = media.iv,
                mimeType = media.mimeType,
            )
            else -> null
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xEB141413))
                .clickable(onClick = onDismiss)
                .statusBarsPadding()
                .padding(16.dp),
        ) {
            if (model != null) {
                val isGif = remember(media.mimeType, media.localMediaPath) {
                    media.mimeType?.contains("gif", ignoreCase = true) == true ||
                        media.localMediaPath?.endsWith(".gif", ignoreCase = true) == true
                }
                val request = remember(model, isGif) {
                    ImageRequest.Builder(context)
                        .data(model)
                        .allowHardware(false)
                        .crossfade(false)
                        .apply {
                            if (!isGif) {
                                bitmapConfig(Bitmap.Config.ARGB_8888)
                                colorSpace(ColorSpace.get(ColorSpace.Named.SRGB))
                            }
                        }
                        .build()
                }
                AsyncImage(
                    model = request,
                    contentDescription = "Full image preview",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .align(Alignment.Center),
                )
            }

            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(Color(0x55FFFFFF))
                    .clickable(onClick = onDismiss),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "Close preview",
                    tint = Color.White,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}
