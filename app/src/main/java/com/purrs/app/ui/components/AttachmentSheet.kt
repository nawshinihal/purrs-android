package com.purrs.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.purrs.app.ui.theme.PurrsThemeTokens

/**
 * WhatsApp-style attachment picker sheet opened from the paperclip icon next to the input bar.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AttachmentSheet(
    onDismiss: () -> Unit,
    onSelectGallery: () -> Unit,
    onSelectCamera: () -> Unit,
    onSelectDocument: () -> Unit,
    onSelectVideo: () -> Unit,
) {
    val colors = PurrsThemeTokens.colors
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = colors.surface,
        contentColor = colors.text,
        shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp)
                .padding(bottom = 22.dp),
        ) {
            Text(
                text = "Attach",
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                color = colors.text,
                modifier = Modifier.padding(start = 4.dp, bottom = 16.dp),
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.Top,
            ) {
                AttachmentOptionTile(
                    label = "Gallery",
                    icon = Icons.Rounded.PhotoLibrary,
                    badgeColor = Color(0xFF7B61FF),
                    modifier = Modifier.weight(1f),
                    onClick = {
                        onDismiss()
                        onSelectGallery()
                    },
                )
                AttachmentOptionTile(
                    label = "Camera",
                    icon = Icons.Rounded.PhotoCamera,
                    badgeColor = Color(0xFFE55373),
                    modifier = Modifier.weight(1f),
                    onClick = {
                        onDismiss()
                        onSelectCamera()
                    },
                )
                AttachmentOptionTile(
                    label = "Document",
                    icon = Icons.Rounded.Description,
                    badgeColor = Color(0xFF4B7BEC),
                    modifier = Modifier.weight(1f),
                    onClick = {
                        onDismiss()
                        onSelectDocument()
                    },
                )
                AttachmentOptionTile(
                    label = "Video",
                    icon = Icons.Rounded.Videocam,
                    badgeColor = Color(0xFF20A483),
                    modifier = Modifier.weight(1f),
                    onClick = {
                        onDismiss()
                        onSelectVideo()
                    },
                )
            }
        }
    }
}

@Composable
private fun AttachmentOptionTile(
    label: String,
    icon: ImageVector,
    badgeColor: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val colors = PurrsThemeTokens.colors
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp, horizontal = 4.dp),
    ) {
        Box(
            modifier = Modifier
                .size(54.dp)
                .clip(CircleShape)
                .background(badgeColor),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = Color.White,
                modifier = Modifier.size(25.dp),
            )
        }
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = colors.text,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
