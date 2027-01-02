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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.purrs.app.BuildConfig
import com.purrs.app.data.AppearanceActions
import com.purrs.app.data.BlockedEntry
import com.purrs.app.data.StorageMediaActions
import com.purrs.app.data.UserPreferences
import com.purrs.app.ui.theme.PurrsThemeTokens
import com.purrs.app.update.UpdateState
import kotlinx.coroutines.CancellationException

@Composable
fun AppSettingsDialog(
    feedHandle: String,
    preferences: UserPreferences,
    storageActions: StorageMediaActions,
    appearanceActions: AppearanceActions,
    blockedUsers: List<BlockedEntry>,
    onUnblockUser: (BlockedEntry) -> Unit,
    updateState: UpdateState,
    onCheckForUpdates: () -> Unit,
    onSignOut: () -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = PurrsThemeTokens.colors
    var showSignOutConfirm by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        try {
            storageActions.onRefreshStorageUsage()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            // Non-fatal storage readout refresh
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 28.dp)
                .heightIn(max = 640.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(colors.surface)
                .border(BorderStroke(1.dp, colors.borderStrong), RoundedCornerShape(14.dp)),
        ) {
            // Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 8.dp, top = 10.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "App Settings",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = colors.text,
                )
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.size(34.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Close app settings",
                        tint = colors.textMuted,
                        modifier = Modifier.size(19.dp),
                    )
                }
            }
            HorizontalDivider(thickness = 1.dp, color = colors.border)

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
            ) {
                // 1. Account
                DrawerSectionLabel("Account")
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                        Text(
                            text = if (feedHandle.isNotBlank()) "@$feedHandle" else "Signed in",
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                            color = colors.text,
                        )
                        Text(
                            text = "Syncs your room list across devices",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.textMuted,
                        )
                    }
                    FlatChipButton(
                        label = "Sign out",
                        primary = false,
                        onClick = { showSignOutConfirm = true },
                    )
                }
                HairlineDivider()

                // 2. Appearance
                DrawerSectionLabel("Appearance")
                DrawerAppearanceSection(
                    preferences = preferences,
                    onSelectExperienceMode = appearanceActions.onSelectExperienceMode,
                    onSetLargeText = appearanceActions.onSetLargeText,
                    onSetDarkMode = appearanceActions.onSetDarkMode,
                    onSetAccent = appearanceActions.onSetAccent,
                    onSetCompactMode = appearanceActions.onSetCompactMode,
                )
                HairlineDivider()

                // 3. Storage & Media
                DrawerSectionLabel("Storage & Media")
                DrawerStorageMediaSection(
                    preferences = preferences,
                    storageUsage = storageActions.storageUsage,
                    onSetAutoSaveMedia = storageActions.onSetAutoSaveMedia,
                    onSetSaveVideosWifiOnly = storageActions.onSetSaveVideosWifiOnly,
                )
                HairlineDivider()

                // 4. Blocked Users
                DrawerSectionLabel("Blocked Users")
                if (blockedUsers.isEmpty()) {
                    Text(
                        text = "No blocked users.",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textMuted,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                    )
                } else {
                    blockedUsers.forEach { entry ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = entry.label,
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.text,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            FlatChipButton(
                                label = "Unblock",
                                primary = false,
                                onClick = { onUnblockUser(entry) },
                            )
                        }
                    }
                }
                HairlineDivider()

                // 5. App Update & Version
                DrawerSectionLabel("About & Updates")
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                        Text(
                            text = "App Version",
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.text,
                        )
                        Text(
                            text = "v${BuildConfig.VERSION_NAME} (#${BuildConfig.VERSION_CODE})",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.textMuted,
                        )
                    }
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
                        onClick = onCheckForUpdates,
                    )
                }

                val updateNote = when (updateState) {
                    is UpdateState.UpToDate -> "You're on the latest version."
                    is UpdateState.Error -> updateState.message
                    else -> null
                }
                if (!updateNote.isNullOrBlank()) {
                    Text(
                        text = updateNote,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (updateState is UpdateState.Error) colors.error else colors.textMuted,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                    )
                }

                Spacer(modifier = Modifier.size(12.dp))
            }
        }
    }

    if (showSignOutConfirm) {
        Dialog(onDismissRequest = { showSignOutConfirm = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(colors.surface)
                    .border(BorderStroke(1.dp, colors.borderStrong), RoundedCornerShape(14.dp))
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = if (feedHandle.isNotBlank()) "Sign out of @$feedHandle?" else "Sign out?",
                    color = colors.text,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = "Your saved room codes will remain on this device.",
                    color = colors.textMuted,
                    fontSize = 13.sp,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { showSignOutConfirm = false }
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                    ) {
                        Text(
                            text = "Cancel",
                            color = colors.textMuted,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                    Button(
                        onClick = {
                            showSignOutConfirm = false
                            onDismiss()
                            onSignOut()
                        },
                        shape = RoundedCornerShape(10.dp),
                        elevation = ButtonDefaults.buttonElevation(0.dp, 0.dp, 0.dp, 0.dp, 0.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.error,
                            contentColor = Color.White,
                        ),
                    ) {
                        Text(
                            text = "Sign out",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }
        }
    }
}

private val REPORT_REASONS = listOf(
    "Spam or scam",
    "Harassment or abuse",
    "Inappropriate content",
    "Other",
)

@Composable
internal fun ReportReasonDialog(
    targetLabel: String,
    isGroup: Boolean,
    onDismiss: () -> Unit,
    onSubmit: (String) -> Unit,
) {
    val colors = PurrsThemeTokens.colors
    var selectedReason by remember { mutableStateOf(REPORT_REASONS.first()) }
    var extraNote by remember { mutableStateOf("") }

    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(colors.surface)
                .border(BorderStroke(1.dp, colors.borderStrong), RoundedCornerShape(14.dp))
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = if (isGroup) "Report group" else "Report $targetLabel",
                color = colors.text,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = "Select a reason for reporting:",
                color = colors.textMuted,
                fontSize = 13.sp,
            )

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                REPORT_REASONS.forEach { reason ->
                    val selected = selectedReason == reason
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (selected) colors.surfaceSubtle else colors.surface)
                            .border(
                                BorderStroke(1.dp, if (selected) colors.accent else colors.border),
                                RoundedCornerShape(10.dp),
                            )
                            .clickable { selectedReason = reason }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = reason,
                            color = colors.text,
                            fontSize = 13.sp,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                        )
                    }
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(colors.surfaceSubtle)
                    .border(BorderStroke(1.dp, colors.border), RoundedCornerShape(10.dp))
                    .padding(horizontal = 12.dp, vertical = 10.dp),
            ) {
                BasicTextField(
                    value = extraNote,
                    onValueChange = { extraNote = it.take(180) },
                    singleLine = false,
                    maxLines = 3,
                    textStyle = MaterialTheme.typography.bodySmall.copy(color = colors.text, fontSize = 13.sp),
                    cursorBrush = SolidColor(colors.accent),
                    modifier = Modifier.fillMaxWidth(),
                    decorationBox = { inner ->
                        if (extraNote.isEmpty()) {
                            Text(
                                text = "Optional details…",
                                color = colors.textMuted,
                                fontSize = 13.sp,
                            )
                        }
                        inner()
                    },
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(onClick = onDismiss)
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                ) {
                    Text(
                        text = "Cancel",
                        color = colors.textMuted,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
                Button(
                    onClick = {
                        val note = extraNote.trim()
                        val fullReason = if (note.isNotEmpty()) "$selectedReason: $note" else selectedReason
                        onSubmit(fullReason)
                    },
                    shape = RoundedCornerShape(10.dp),
                    elevation = ButtonDefaults.buttonElevation(0.dp, 0.dp, 0.dp, 0.dp, 0.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.error,
                        contentColor = Color.White,
                    ),
                ) {
                    Text(
                        text = "Submit Report",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }
    }
}
