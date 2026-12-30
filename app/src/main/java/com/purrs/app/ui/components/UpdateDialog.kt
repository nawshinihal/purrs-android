package com.purrs.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.purrs.app.BuildConfig
import com.purrs.app.ui.theme.PurrsThemeTokens
import com.purrs.app.update.UpdateState
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun UpdateBanner(
    versionName: String,
    onClick: () -> Unit,
) {
    val colors = PurrsThemeTokens.colors
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(colors.surfaceSubtle)
                .clickable(onClick = onClick)
                .padding(horizontal = 14.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Update available: v$versionName",
                style = MaterialTheme.typography.labelMedium,
                color = colors.text,
            )
            Text(
                text = "Update",
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = colors.accent,
            )
        }
        HorizontalDivider(thickness = 1.dp, color = colors.border)
    }
}

@Composable
fun UpdateDialog(
    updateState: UpdateState,
    onDismiss: () -> Unit,
    onStartDownload: () -> Unit,
    onInstallReadyApk: () -> Unit,
) {
    val colors = PurrsThemeTokens.colors
    val isDownloading = updateState is UpdateState.Downloading

    Dialog(
        onDismissRequest = {
            if (!isDownloading) onDismiss()
        },
    ) {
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
                text = "Update Available",
                style = MaterialTheme.typography.titleMedium,
                color = colors.text,
            )

            when (updateState) {
                is UpdateState.Available -> {
                    Text(
                        text = "A new Purrs build (v${updateState.info.versionName}) is ready. Current version is v${BuildConfig.VERSION_NAME}.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.textMuted,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        FlatChipButton(
                            label = "Later",
                            primary = false,
                            onClick = onDismiss,
                            modifier = Modifier.weight(1f),
                        )
                        FlatChipButton(
                            label = "Update Now",
                            primary = true,
                            onClick = onStartDownload,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }

                is UpdateState.Downloading -> {
                    val progressLabel = if (updateState.totalBytes > 0L) {
                        val pct = (updateState.progress * 100f).roundToInt().coerceIn(0, 100)
                        "${formatMb(updateState.downloadedBytes)} / ${formatMb(updateState.totalBytes)} MB ($pct%)"
                    } else {
                        "${formatMb(updateState.downloadedBytes)} MB downloaded…"
                    }
                    Text(
                        text = "Downloading v${updateState.info.versionName}…",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.text,
                    )
                    if (updateState.progress >= 0f) {
                        LinearProgressIndicator(
                            progress = { updateState.progress.coerceIn(0f, 1f) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(3.dp)),
                            color = colors.accent,
                            trackColor = colors.border,
                        )
                    } else {
                        LinearProgressIndicator(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(3.dp)),
                            color = colors.accent,
                            trackColor = colors.border,
                        )
                    }
                    Text(
                        text = progressLabel,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 11.5.sp,
                            fontFeatureSettings = "tnum",
                        ),
                        color = colors.textMuted,
                    )
                }

                is UpdateState.ReadyToInstall -> {
                    Text(
                        text = "v${updateState.info.versionName} is downloaded and ready to install.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.textMuted,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        FlatChipButton(
                            label = "Later",
                            primary = false,
                            onClick = onDismiss,
                            modifier = Modifier.weight(1f),
                        )
                        FlatChipButton(
                            label = "Install Now",
                            primary = true,
                            onClick = onInstallReadyApk,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }

                is UpdateState.Error -> {
                    Text(
                        text = updateState.message,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.error,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        FlatChipButton(
                            label = "Close",
                            primary = false,
                            onClick = onDismiss,
                            modifier = Modifier.weight(1f),
                        )
                        if (updateState.info != null) {
                            FlatChipButton(
                                label = "Retry",
                                primary = true,
                                onClick = onStartDownload,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }

                else -> {
                    FlatChipButton(
                        label = "Close",
                        primary = false,
                        onClick = onDismiss,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
}

private fun formatMb(bytes: Long): String {
    val mb = bytes.toDouble() / (1024.0 * 1024.0)
    return String.format(Locale.US, "%.1f", mb)
}
