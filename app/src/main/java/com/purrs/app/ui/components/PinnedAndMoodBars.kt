package com.purrs.app.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.purrs.app.data.PinnedItem
import com.purrs.app.data.PurrsConstants
import com.purrs.app.ui.theme.PurrsThemeTokens

/**
 * Slim 1-line collapsible pinned message bar (up to 10 pins) directly below the top header.
 * Tapping expands a dropdown list of all pinned messages with tap-to-jump and quick unpin.
 */
@Composable
fun PinnedMessagesBar(
    pinnedItems: List<PinnedItem>,
    onSelectPin: (PinnedItem) -> Unit,
    onUnpin: (PinnedItem) -> Unit,
) {
    if (pinnedItems.isEmpty()) return

    val colors = PurrsThemeTokens.colors
    var expanded by remember { mutableStateOf(false) }
    val chevronRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = tween(180),
        label = "pin_chevron",
    )
    val latestPin = pinnedItems.firstOrNull() ?: return

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(colors.surface),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { expanded = !expanded }
                .padding(horizontal = 14.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = "📌 ${pinnedItems.size}/${PurrsConstants.MAX_PINNED_MESSAGES}",
                style = MaterialTheme.typography.labelSmall.copy(
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 11.5.sp,
                ),
                color = colors.accent,
            )

            Text(
                text = latestPin.text,
                style = MaterialTheme.typography.bodySmall,
                color = colors.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )

            Icon(
                imageVector = Icons.Rounded.KeyboardArrowDown,
                contentDescription = if (expanded) "Collapse pinned messages" else "Expand pinned messages",
                tint = colors.textMuted,
                modifier = Modifier
                    .size(18.dp)
                    .rotate(chevronRotation),
            )
        }

        AnimatedVisibility(
            visible = expanded,
            enter = expandVertically(tween(180)) + fadeIn(tween(140)),
            exit = shrinkVertically(tween(160)) + fadeOut(tween(120)),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(colors.surfaceSubtle)
                    .heightIn(max = 220.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                HorizontalDivider(thickness = 1.dp, color = colors.border)
                pinnedItems.forEachIndexed { idx, pin ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                expanded = false
                                onSelectPin(pin)
                            }
                            .padding(start = 14.dp, end = 6.dp, top = 7.dp, bottom = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = "${idx + 1}.",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = colors.textMuted,
                        )
                        Text(
                            text = pin.text,
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.text,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        IconButton(
                            onClick = { onUnpin(pin) },
                            modifier = Modifier.size(28.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Unpin message",
                                tint = colors.textMuted,
                                modifier = Modifier.size(15.dp),
                            )
                        }
                    }
                    if (idx < pinnedItems.lastIndex) {
                        HorizontalDivider(thickness = 1.dp, color = colors.border.copy(alpha = 0.6f))
                    }
                }
            }
        }

        HorizontalDivider(thickness = 1.dp, color = colors.border)
    }
}

/**
 * Slim, low-profile mood bar showing both users' current moods.
 * Tapping smoothly expands a compact 1-tap mood picker row and collapses automatically after selection.
 */
@Composable
fun ExpandableMoodBar(
    activeSender: String,
    myMood: String,
    otherMood: String,
    allMoods: Map<String, String> = emptyMap(),
    knownMembers: Set<String> = emptySet(),
    nicknames: Map<String, String> = emptyMap(),
    isGroupRoom: Boolean = false,
    onSelectMood: (String) -> Unit,
) {
    val colors = PurrsThemeTokens.colors
    var expanded by remember { mutableStateOf(false) }
    val myInitial = PurrsConstants.displayName(activeSender, nicknames)
    val realOtherMembers = remember(knownMembers, activeSender) {
        knownMembers.filter { it.isNotBlank() && !it.equals(activeSender, ignoreCase = true) }
    }
    val activePartnerMoods = remember(allMoods, activeSender, realOtherMembers) {
        allMoods.entries.filter { (senderKey, moodValue) ->
            moodValue.isNotBlank() &&
                !senderKey.equals(activeSender, ignoreCase = true) &&
                realOtherMembers.any { member -> member.equals(senderKey, ignoreCase = true) }
        }
    }
    val chevronRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = tween(160),
        label = "mood_chevron",
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(colors.surface),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { expanded = !expanded }
                .padding(horizontal = 14.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f),
            ) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (myMood.isNotEmpty()) colors.iconActiveBg else colors.surfaceSubtle)
                        .border(
                            width = 1.dp,
                            color = if (expanded) colors.accent else colors.border,
                            shape = RoundedCornerShape(8.dp),
                        )
                        .padding(horizontal = 8.dp, vertical = 3.dp),
                ) {
                    Text(
                        text = if (myMood.isNotEmpty()) "$myInitial: $myMood" else "$myInitial: + mood",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 11.5.sp,
                            fontWeight = if (myMood.isNotEmpty()) FontWeight.Medium else FontWeight.Normal,
                        ),
                        color = if (myMood.isNotEmpty()) colors.text else colors.textMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                if (activePartnerMoods.isNotEmpty()) {
                    Text(
                        text = "·",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.textMuted,
                    )

                    val partnerMoodSummary = if (isGroupRoom) {
                        activePartnerMoods.joinToString(" · ") { (k, v) ->
                            "${PurrsConstants.displayName(k, nicknames)}: $v"
                        }
                    } else {
                        val firstPartner = activePartnerMoods.firstOrNull()
                        if (firstPartner != null) {
                            "${PurrsConstants.displayName(firstPartner.key, nicknames)}: ${firstPartner.value}"
                        } else {
                            ""
                        }
                    }

                    if (partnerMoodSummary.isNotEmpty()) {
                        Text(
                            text = partnerMoodSummary,
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.5.sp),
                            color = colors.text,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.width(6.dp))
            Icon(
                imageVector = Icons.Rounded.KeyboardArrowDown,
                contentDescription = if (expanded) "Collapse mood picker" else "Pick mood",
                tint = colors.textMuted,
                modifier = Modifier
                    .size(16.dp)
                    .rotate(chevronRotation),
            )
        }

        AnimatedVisibility(
            visible = expanded,
            enter = expandVertically(tween(160)) + fadeIn(tween(120)),
            exit = shrinkVertically(tween(150)) + fadeOut(tween(110)),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(colors.surfaceSubtle),
            ) {
                HorizontalDivider(thickness = 1.dp, color = colors.border)
                LazyRow(
                    modifier = Modifier.fillMaxWidth(),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    items(PurrsConstants.MOOD_PRESETS, key = { it }) { preset ->
                        val isSelected = myMood == preset
                        val shape = RoundedCornerShape(8.dp)
                        Box(
                            modifier = Modifier
                                .clip(shape)
                                .background(if (isSelected) colors.accent else colors.surface)
                                .border(
                                    width = 1.dp,
                                    color = if (isSelected) colors.accent else colors.borderStrong,
                                    shape = shape,
                                )
                                .clickable {
                                    expanded = false
                                    onSelectMood(preset)
                                }
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = preset,
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 12.5.sp),
                                color = if (isSelected) colors.accentFg else colors.text,
                                maxLines = 1,
                            )
                        }
                    }

                    if (myMood.isNotEmpty()) {
                        item(key = "clear_mood") {
                            val shape = RoundedCornerShape(8.dp)
                            Box(
                                modifier = Modifier
                                    .clip(shape)
                                    .background(colors.surface)
                                    .border(BorderStroke(1.dp, colors.borderStrong), shape)
                                    .clickable {
                                        expanded = false
                                        onSelectMood("")
                                    }
                                    .padding(horizontal = 10.dp, vertical = 6.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = "Clear",
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 12.5.sp),
                                    color = colors.textMuted,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }
            }
        }

        HorizontalDivider(thickness = 1.dp, color = colors.border)
    }
}
