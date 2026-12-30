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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.purrs.app.BuildConfig
import com.purrs.app.data.ExperienceMode
import com.purrs.app.data.PurrsAccent
import com.purrs.app.data.PurrsConstants
import com.purrs.app.data.SavedRoom
import com.purrs.app.data.UserPreferences
import com.purrs.app.ui.theme.PurrsThemeTokens
import com.purrs.app.update.UpdateState

@Composable
fun SettingsDialog(
    preferences: UserPreferences,
    activeSender: String,
    activeRoomHash: String,
    savedRooms: List<SavedRoom>,
    serverRoomId: String,
    roomHashPrefix: String,
    codeLength: Int,
    connectionStatus: String,
    lastSyncSummary: String,
    lastSyncError: String?,
    updateState: UpdateState,
    onDismiss: () -> Unit,
    onSelectExperienceMode: (ExperienceMode) -> Unit,
    onSetDarkMode: (Boolean) -> Unit,
    onSetAccent: (PurrsAccent) -> Unit,
    onSetCompactMode: (Boolean) -> Unit,
    onSetLargeText: (Boolean) -> Unit,
    onSwitchRoom: (SavedRoom) -> Unit,
    onJoinAnotherRoom: () -> Unit,
    onReconnectAndSync: () -> Unit,
    onCheckForUpdates: () -> Unit,
    onShowToast: (String) -> Unit,
    onLogout: () -> Unit,
    onPanicExit: () -> Unit,
) {
    val colors = PurrsThemeTokens.colors
    val clipboard = LocalClipboardManager.current

    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(colors.surface)
                .border(BorderStroke(1.dp, colors.borderStrong), RoundedCornerShape(14.dp))
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = "Experience & Appearance",
                style = MaterialTheme.typography.labelMedium,
                color = colors.textMuted,
            )

            // Experience Mode toggle: Classic (Young) | Comfort (Old)
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(text = "Mode", style = MaterialTheme.typography.bodyMedium, color = colors.text)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FlatChipButton(
                        label = "Classic",
                        primary = !preferences.isComfortMode,
                        onClick = { onSelectExperienceMode(ExperienceMode.CLASSIC) },
                    )
                    FlatChipButton(
                        label = "Comfort",
                        primary = preferences.isComfortMode,
                        onClick = { onSelectExperienceMode(ExperienceMode.COMFORT) },
                    )
                }
            }

            // Text Size toggle: Normal | Large (especially helpful in Comfort mode: 16.5sp vs 18.5sp)
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(text = "Text Size", style = MaterialTheme.typography.bodyMedium, color = colors.text)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FlatChipButton(
                        label = "Normal",
                        primary = !preferences.largeText,
                        onClick = { onSetLargeText(false) },
                    )
                    FlatChipButton(
                        label = "Large",
                        primary = preferences.largeText,
                        onClick = { onSetLargeText(true) },
                    )
                }
            }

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

            // Discreet Device-Local Room Switcher (never reveals rooms not unlocked on this device)
            Text(
                text = "Rooms (This Device)",
                style = MaterialTheme.typography.labelMedium,
                color = colors.textMuted,
            )

            if (savedRooms.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    savedRooms.forEach { room ->
                        val isActive = room.roomHash == activeRoomHash
                        val roomLabel = if (room.isLegacyRoom) {
                            "Room 1 · ${PurrsConstants.senderInitial(room.sender)}"
                        } else {
                            "Room #${room.roomHash.take(6)} · ${PurrsConstants.senderInitial(room.sender)}"
                        }
                        val shape = RoundedCornerShape(8.dp)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(shape)
                                .background(if (isActive) colors.iconActiveBg else colors.surfaceSubtle)
                                .border(
                                    width = 1.dp,
                                    color = if (isActive) colors.accent else colors.border,
                                    shape = shape,
                                )
                                .clickable(enabled = !isActive) {
                                    onDismiss()
                                    onSwitchRoom(room)
                                }
                                .padding(horizontal = 12.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = roomLabel,
                                style = MaterialTheme.typography.bodySmall.copy(
                                    fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Normal,
                                ),
                                color = colors.text,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                text = if (isActive) "Active" else "Switch",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isActive) colors.accent else colors.textMuted,
                            )
                        }
                    }
                }
            }

            FlatChipButton(
                label = "+ Join Another Room",
                primary = false,
                onClick = {
                    onDismiss()
                    onJoinAnotherRoom()
                },
                modifier = Modifier.fillMaxWidth(),
            )

            HorizontalDivider(thickness = 1.dp, color = colors.border)

            Text(
                text = "Connection & Diagnostics",
                style = MaterialTheme.typography.labelMedium,
                color = colors.textMuted,
            )

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(colors.surfaceSubtle)
                    .border(BorderStroke(1.dp, colors.border), RoundedCornerShape(8.dp))
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                DiagnosticLine(label = "Server", value = BuildConfig.PURRS_BASE_URL)
                DiagnosticLine(
                    label = "Role",
                    value = "${PurrsConstants.senderInitial(activeSender)} ($activeSender) · $connectionStatus",
                )
                DiagnosticLine(
                    label = "room_id",
                    value = serverRoomId.ifEmpty { "—" },
                    mono = true,
                )
                DiagnosticLine(
                    label = "codeHash",
                    value = "${roomHashPrefix.ifEmpty { "—" }}… (code len=$codeLength)",
                    mono = true,
                )
                DiagnosticLine(label = "Last sync", value = lastSyncSummary)
                DiagnosticLine(
                    label = "Last error",
                    value = lastSyncError ?: "None",
                    isError = lastSyncError != null,
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FlatChipButton(
                    label = "Copy Info",
                    primary = false,
                    onClick = {
                        val summary = buildString {
                            appendLine("server=${BuildConfig.PURRS_BASE_URL}")
                            appendLine("role=${PurrsConstants.senderInitial(activeSender)} ($activeSender)")
                            appendLine("status=$connectionStatus")
                            appendLine("room_id=${serverRoomId.ifEmpty { "none" }}")
                            appendLine("codeHash=${roomHashPrefix}… (len=$codeLength)")
                            appendLine("lastSync=$lastSyncSummary")
                            append("lastError=${lastSyncError ?: "none"}")
                        }
                        clipboard.setText(AnnotatedString(summary))
                        onShowToast("Diagnostics copied")
                    },
                    modifier = Modifier.weight(1f),
                )
                FlatChipButton(
                    label = "Sync Now",
                    primary = true,
                    onClick = {
                        onDismiss()
                        onReconnectAndSync()
                    },
                    modifier = Modifier.weight(1f),
                )
            }

            HorizontalDivider(thickness = 1.dp, color = colors.border)

            Text(
                text = "App Update",
                style = MaterialTheme.typography.labelMedium,
                color = colors.textMuted,
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "v${BuildConfig.VERSION_NAME} (#${BuildConfig.VERSION_CODE})",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textMuted,
                )
                val updateLabel = when (updateState) {
                    is UpdateState.Checking -> "Checking…"
                    is UpdateState.Downloading -> "Downloading…"
                    is UpdateState.Available -> "Update v${updateState.info.versionName}"
                    is UpdateState.ReadyToInstall -> "Install v${updateState.info.versionName}"
                    else -> "Check for Updates"
                }
                FlatChipButton(
                    label = updateLabel,
                    primary = updateState is UpdateState.Available || updateState is UpdateState.ReadyToInstall,
                    onClick = {
                        onDismiss()
                        onCheckForUpdates()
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

            if (preferences.isComfortMode) {
                Text(
                    text = "Double-tap \"Purrs\" panic exit is disabled in Comfort mode to prevent accidental lockouts.",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.textMuted,
                )
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(colors.error.copy(alpha = 0.10f))
                        .border(BorderStroke(1.dp, colors.error), RoundedCornerShape(8.dp))
                        .clickable {
                            onDismiss()
                            onPanicExit()
                        }
                        .padding(vertical = 10.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "Panic Exit (Wipe & Close)",
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.error,
                    )
                }
            }

            Spacer(modifier = Modifier.height(2.dp))
        }
    }
}

@Composable
private fun DiagnosticLine(
    label: String,
    value: String,
    mono: Boolean = false,
    isError: Boolean = false,
) {
    val colors = PurrsThemeTokens.colors
    Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
            color = colors.textMuted,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall.copy(
                fontSize = 11.5.sp,
                fontFamily = if (mono) FontFamily.Monospace else FontFamily.SansSerif,
            ),
            color = if (isError) colors.error else colors.text,
        )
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
