package com.purrs.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.purrs.app.data.PurrsAccent
import com.purrs.app.data.PurrsConstants
import com.purrs.app.data.UserPreferences
import com.purrs.app.ui.theme.PurrsThemeTokens

@Composable
fun SettingsDialog(
    preferences: UserPreferences,
    activeSender: String,
    serverRoomId: String,
    roomHashPrefix: String,
    connectionStatus: String,
    onDismiss: () -> Unit,
    onSetDarkMode: (Boolean) -> Unit,
    onSetAccent: (PurrsAccent) -> Unit,
    onSetCompactMode: (Boolean) -> Unit,
    onReconnectAndSync: () -> Unit,
    onLogout: () -> Unit,
) {
    val colors = PurrsThemeTokens.colors

    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(colors.surface)
                .border(BorderStroke(1.dp, colors.borderStrong), RoundedCornerShape(14.dp))
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = "Appearance",
                style = MaterialTheme.typography.labelMedium,
                color = colors.textMuted,
            )

            // Light / Dark toggle
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(text = "Theme", style = MaterialTheme.typography.bodyMedium, color = colors.text)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FlatChipButton(
                        label = "Light",
                        primary = !preferences.darkMode,
                        onClick = { onSetDarkMode(false) },
                    )
                    FlatChipButton(
                        label = "Dark",
                        primary = preferences.darkMode,
                        onClick = { onSetDarkMode(true) },
                    )
                }
            }

            // Accent swatches
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(text = "Accent", style = MaterialTheme.typography.bodyMedium, color = colors.text)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    AccentSwatch(
                        color = Color(0xFF3D3B37),
                        selected = preferences.accent == PurrsAccent.SLATE,
                        onClick = { onSetAccent(PurrsAccent.SLATE) },
                    )
                    AccentSwatch(
                        color = Color(0xFF4D6B57),
                        selected = preferences.accent == PurrsAccent.SAGE,
                        onClick = { onSetAccent(PurrsAccent.SAGE) },
                    )
                    AccentSwatch(
                        color = Color(0xFF7F545D),
                        selected = preferences.accent == PurrsAccent.ROSE,
                        onClick = { onSetAccent(PurrsAccent.ROSE) },
                    )
                    AccentSwatch(
                        color = Color(0xFF61577A),
                        selected = preferences.accent == PurrsAccent.LAVENDER,
                        onClick = { onSetAccent(PurrsAccent.LAVENDER) },
                    )
                }
            }

            // Cozy / Compact toggle
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(text = "Spacing", style = MaterialTheme.typography.bodyMedium, color = colors.text)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FlatChipButton(
                        label = "Cozy",
                        primary = !preferences.compactMode,
                        onClick = { onSetCompactMode(false) },
                    )
                    FlatChipButton(
                        label = "Compact",
                        primary = preferences.compactMode,
                        onClick = { onSetCompactMode(true) },
                    )
                }
            }

            HorizontalDivider(thickness = 1.dp, color = colors.border)

            Text(
                text = "Connection",
                style = MaterialTheme.typography.labelMedium,
                color = colors.textMuted,
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "${PurrsConstants.senderInitial(activeSender)} · $connectionStatus",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.text,
                    )
                    Text(
                        text = "Room ${serverRoomId.take(8).ifEmpty { "—" }} · Hash #$roomHashPrefix",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.textMuted,
                    )
                }
                FlatChipButton(
                    label = "Sync",
                    primary = false,
                    onClick = {
                        onDismiss()
                        onReconnectAndSync()
                    },
                )
            }

            HorizontalDivider(thickness = 1.dp, color = colors.border)

            Text(
                text = "Security",
                style = MaterialTheme.typography.labelMedium,
                color = colors.textMuted,
            )

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .border(BorderStroke(1.dp, colors.error.copy(alpha = 0.5f)), RoundedCornerShape(8.dp))
                    .clickable {
                        onDismiss()
                        onLogout()
                    }
                    .padding(vertical = 10.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "Log Out (Forget Device)",
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.error,
                )
            }

            Spacer(modifier = Modifier.height(2.dp))
        }
    }
}

@Composable
private fun AccentSwatch(
    color: Color,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val colors = PurrsThemeTokens.colors
    Box(
        modifier = Modifier
            .size(26.dp)
            .clip(CircleShape)
            .border(
                width = if (selected) 2.dp else 1.dp,
                color = if (selected) colors.text else colors.borderStrong,
                shape = CircleShape,
            )
            .padding(3.dp)
            .clip(CircleShape)
            .background(color)
            .clickable(onClick = onClick),
    )
}
