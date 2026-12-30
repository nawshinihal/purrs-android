package com.purrs.app.ui.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.purrs.app.data.ExperienceMode
import com.purrs.app.ui.theme.PurrsThemeTokens
import com.purrs.app.ui.viewmodel.GateStep
import com.purrs.app.ui.viewmodel.PurrsUiState
import kotlin.math.roundToInt

@Composable
fun GateScreen(
    state: PurrsUiState,
    onSelectExperienceMode: (ExperienceMode) -> Unit,
    onSecretCodeChanged: (String) -> Unit,
    onSubmitSecretCode: () -> Unit,
    onInitialChanged: (String) -> Unit,
    onDisplayNameChanged: (String) -> Unit,
    onStayLoggedInChanged: (Boolean) -> Unit,
    onSubmitInitial: () -> Unit,
    onSubmitDisplayName: () -> Unit,
    onSwitchToClassicInitial: () -> Unit,
    onSwitchToDisplayName: () -> Unit,
    onBackToCode: () -> Unit,
    onBackToModeChoice: () -> Unit,
    onCancelJoinAnotherRoom: () -> Unit,
) {
    val colors = PurrsThemeTokens.colors
    val isComfort = state.preferences.isComfortMode
    val shakeOffset = remember { Animatable(0f) }

    LaunchedEffect(state.gateShakeNonce) {
        if (state.gateShakeNonce > 0) {
            for (target in listOf(-10f, 10f, -6f, 6f, 0f)) {
                shakeOffset.animateTo(target, animationSpec = tween(durationMillis = 48))
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.bg)
            .systemBarsPadding()
            .imePadding()
            .padding(horizontal = 24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 380.dp)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .offset { IntOffset(shakeOffset.value.roundToInt(), 0) },
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            when (state.gateStep) {
                GateStep.MODE_CHOICE -> {
                    ModeChoiceStep(
                        onSelectMode = onSelectExperienceMode,
                    )
                }

                GateStep.CODE -> {
                    SecretCodeStep(
                        code = state.secretCodeInput,
                        isUnlocking = state.isUnlocking,
                        isComfort = isComfort,
                        isJoiningAnotherRoom = state.isJoiningAnotherRoom,
                        error = state.gateError,
                        onCodeChanged = onSecretCodeChanged,
                        onSubmit = onSubmitSecretCode,
                        onBackToModeChoice = onBackToModeChoice,
                        onCancelJoinAnotherRoom = onCancelJoinAnotherRoom,
                    )
                }

                GateStep.INITIAL -> {
                    InitialStep(
                        initial = state.initialInput,
                        stayLoggedIn = state.stayLoggedIn,
                        isComfort = isComfort,
                        error = state.gateError,
                        onInitialChanged = onInitialChanged,
                        onStayLoggedInChanged = onStayLoggedInChanged,
                        onSubmit = onSubmitInitial,
                        onUseDisplayName = onSwitchToDisplayName,
                        onBack = onBackToCode,
                    )
                }

                GateStep.DISPLAY_NAME -> {
                    DisplayNameStep(
                        displayName = state.displayNameInput,
                        stayLoggedIn = state.stayLoggedIn,
                        isComfort = isComfort,
                        error = state.gateError,
                        onDisplayNameChanged = onDisplayNameChanged,
                        onStayLoggedInChanged = onStayLoggedInChanged,
                        onSubmit = onSubmitDisplayName,
                        onUseClassicInitial = onSwitchToClassicInitial,
                        onBack = onBackToCode,
                    )
                }
            }
        }
    }
}

@Composable
private fun ModeChoiceStep(
    onSelectMode: (ExperienceMode) -> Unit,
) {
    val colors = PurrsThemeTokens.colors

    Text(
        text = "Welcome to Purrs",
        style = MaterialTheme.typography.titleMedium.copy(fontSize = 22.sp),
        color = colors.text,
    )
    Text(
        text = "Choose how you'd like Purrs to look and feel. You can switch anytime in Settings.",
        style = MaterialTheme.typography.bodyMedium,
        color = colors.textMuted,
    )

    Spacer(modifier = Modifier.height(4.dp))

    ExperienceModeCard(
        title = "Classic (Young)",
        badge = "Modern · Compact",
        description = "Dark & sage themes, compact layout, double-tap \"Purrs\" panic exit, moods, games, stickers, GIFs & voice notes.",
        onClick = { onSelectMode(ExperienceMode.CLASSIC) },
    )

    ExperienceModeCard(
        title = "Comfort (Old)",
        badge = "Warm Light · Larger Text",
        description = "Soft cream light mode, larger high-contrast text, bigger buttons, and accidental panic-exit disabled — with all photos, stickers, GIFs & voice notes included.",
        onClick = { onSelectMode(ExperienceMode.COMFORT) },
    )
}

@Composable
private fun ExperienceModeCard(
    title: String,
    badge: String,
    description: String,
    onClick: () -> Unit,
) {
    val colors = PurrsThemeTokens.colors
    val shape = RoundedCornerShape(14.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(colors.surface)
            .border(BorderStroke(1.dp, colors.borderStrong), shape)
            .clickable(onClick = onClick)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = colors.text,
            )
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(colors.surfaceSubtle)
                    .border(BorderStroke(1.dp, colors.border), RoundedCornerShape(8.dp))
                    .padding(horizontal = 8.dp, vertical = 3.dp),
            ) {
                Text(
                    text = badge,
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.textMuted,
                )
            }
        }
        Text(
            text = description,
            style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp, lineHeight = 18.sp),
            color = colors.textMuted,
        )
    }
}

@Composable
private fun SecretCodeStep(
    code: String,
    isUnlocking: Boolean,
    isComfort: Boolean,
    isJoiningAnotherRoom: Boolean,
    error: String?,
    onCodeChanged: (String) -> Unit,
    onSubmit: () -> Unit,
    onBackToModeChoice: () -> Unit,
    onCancelJoinAnotherRoom: () -> Unit,
) {
    val colors = PurrsThemeTokens.colors
    var showCode by remember { mutableStateOf(false) }
    var focused by remember { mutableStateOf(false) }
    val fieldHeight = if (isComfort) 54.dp else 46.dp

    Text(
        text = if (isJoiningAnotherRoom) "Join Another Room" else "Secret Code",
        style = MaterialTheme.typography.labelMedium.copy(
            fontSize = if (isComfort) 15.sp else 13.5.sp,
            fontWeight = FontWeight.Medium,
            letterSpacing = 0.2.sp,
        ),
        color = colors.textMuted,
    )

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .weight(1f)
                .height(fieldHeight)
                .clip(RoundedCornerShape(8.dp))
                .background(colors.surface)
                .border(
                    width = 1.dp,
                    color = if (focused) colors.accent else colors.borderStrong,
                    shape = RoundedCornerShape(8.dp),
                )
                .padding(start = 14.dp, end = 4.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                    if (code.isEmpty()) {
                        Text(
                            text = "Enter secret code",
                            style = MaterialTheme.typography.bodyLarge,
                            color = colors.placeholder,
                        )
                    }
                    BasicTextField(
                        value = code,
                        onValueChange = onCodeChanged,
                        enabled = !isUnlocking,
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.text),
                        cursorBrush = SolidColor(colors.accent),
                        visualTransformation = if (showCode) VisualTransformation.None else PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(
                            capitalization = KeyboardCapitalization.None,
                            keyboardType = KeyboardType.Password,
                            autoCorrectEnabled = false,
                            imeAction = ImeAction.Next,
                        ),
                        keyboardActions = KeyboardActions(onNext = { onSubmit() }),
                        modifier = Modifier
                            .fillMaxWidth()
                            .onFocusChanged { focused = it.isFocused },
                    )
                }

                IconButton(
                    onClick = { showCode = !showCode },
                    modifier = Modifier.size(if (isComfort) 42.dp else 34.dp),
                ) {
                    Icon(
                        imageVector = if (showCode) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                        contentDescription = if (showCode) "Hide code" else "Show code",
                        tint = colors.textMuted,
                        modifier = Modifier.size(if (isComfort) 21.dp else 18.dp),
                    )
                }
            }
        }

        Button(
            onClick = onSubmit,
            enabled = !isUnlocking && code.isNotBlank(),
            shape = RoundedCornerShape(8.dp),
            elevation = ButtonDefaults.buttonElevation(0.dp, 0.dp, 0.dp, 0.dp, 0.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = colors.accent,
                contentColor = colors.accentFg,
                disabledContainerColor = colors.borderStrong,
                disabledContentColor = colors.surface,
            ),
            modifier = Modifier.height(fieldHeight),
        ) {
            if (isUnlocking) {
                CircularProgressIndicator(
                    modifier = Modifier.size(16.dp),
                    strokeWidth = 2.dp,
                    color = colors.accentFg,
                )
            } else {
                Text(
                    text = "Open",
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontSize = if (isComfort) 15.5.sp else 14.sp,
                    ),
                )
            }
        }
    }

    if (!error.isNullOrEmpty()) {
        Text(
            text = error,
            style = MaterialTheme.typography.bodySmall,
            color = colors.error,
        )
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (isJoiningAnotherRoom) {
            SmallOutlineAction(
                label = "Back to chat",
                onClick = onCancelJoinAnotherRoom,
            )
        } else {
            SmallOutlineAction(
                label = if (isComfort) "Mode: Comfort · Change" else "Mode: Classic · Change",
                onClick = onBackToModeChoice,
            )
        }
    }
}

@Composable
private fun InitialStep(
    initial: String,
    stayLoggedIn: Boolean,
    isComfort: Boolean,
    error: String?,
    onInitialChanged: (String) -> Unit,
    onStayLoggedInChanged: (Boolean) -> Unit,
    onSubmit: () -> Unit,
    onUseDisplayName: () -> Unit,
    onBack: () -> Unit,
) {
    val colors = PurrsThemeTokens.colors
    var focused by remember { mutableStateOf(false) }
    val fieldHeight = if (isComfort) 54.dp else 46.dp

    Text(
        text = "Initial",
        style = MaterialTheme.typography.labelMedium.copy(
            fontSize = if (isComfort) 15.sp else 13.5.sp,
            fontWeight = FontWeight.Medium,
        ),
        color = colors.textMuted,
    )

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .weight(1f)
                .height(fieldHeight)
                .clip(RoundedCornerShape(8.dp))
                .background(colors.surface)
                .border(
                    width = 1.dp,
                    color = if (focused) colors.accent else colors.borderStrong,
                    shape = RoundedCornerShape(8.dp),
                )
                .padding(horizontal = 14.dp),
            contentAlignment = Alignment.Center,
        ) {
            if (initial.isEmpty()) {
                Text(
                    text = "T / H",
                    style = MaterialTheme.typography.bodyLarge.copy(letterSpacing = 1.5.sp),
                    color = colors.placeholder,
                )
            }
            BasicTextField(
                value = initial,
                onValueChange = onInitialChanged,
                singleLine = true,
                textStyle = TextStyle(
                    color = colors.text,
                    fontSize = if (isComfort) 18.sp else 16.sp,
                    fontWeight = FontWeight.Medium,
                    textAlign = TextAlign.Center,
                    letterSpacing = 1.5.sp,
                ),
                cursorBrush = SolidColor(colors.accent),
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.Characters,
                    autoCorrectEnabled = false,
                    imeAction = ImeAction.Go,
                ),
                keyboardActions = KeyboardActions(onGo = { onSubmit() }),
                modifier = Modifier
                    .fillMaxWidth()
                    .onFocusChanged { focused = it.isFocused },
            )
        }

        Button(
            onClick = onSubmit,
            shape = RoundedCornerShape(8.dp),
            elevation = ButtonDefaults.buttonElevation(0.dp, 0.dp, 0.dp, 0.dp, 0.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = colors.accent,
                contentColor = colors.accentFg,
            ),
            modifier = Modifier.height(fieldHeight),
        ) {
            Text(
                text = "Enter",
                style = MaterialTheme.typography.labelMedium.copy(
                    fontSize = if (isComfort) 15.5.sp else 14.sp,
                ),
            )
        }
    }

    StayLoggedInRow(
        stayLoggedIn = stayLoggedIn,
        onStayLoggedInChanged = onStayLoggedInChanged,
    )

    if (!error.isNullOrEmpty()) {
        Text(
            text = error,
            style = MaterialTheme.typography.bodySmall,
            color = colors.error,
        )
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        SmallOutlineAction(label = "Change code", onClick = onBack)
        SmallOutlineAction(label = "Use display name", onClick = onUseDisplayName)
    }
}

@Composable
private fun DisplayNameStep(
    displayName: String,
    stayLoggedIn: Boolean,
    isComfort: Boolean,
    error: String?,
    onDisplayNameChanged: (String) -> Unit,
    onStayLoggedInChanged: (Boolean) -> Unit,
    onSubmit: () -> Unit,
    onUseClassicInitial: () -> Unit,
    onBack: () -> Unit,
) {
    val colors = PurrsThemeTokens.colors
    var focused by remember { mutableStateOf(false) }
    val fieldHeight = if (isComfort) 54.dp else 46.dp

    Text(
        text = "Your Display Name",
        style = MaterialTheme.typography.labelMedium.copy(
            fontSize = if (isComfort) 15.sp else 13.5.sp,
            fontWeight = FontWeight.Medium,
        ),
        color = colors.textMuted,
    )

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .weight(1f)
                .height(fieldHeight)
                .clip(RoundedCornerShape(8.dp))
                .background(colors.surface)
                .border(
                    width = 1.dp,
                    color = if (focused) colors.accent else colors.borderStrong,
                    shape = RoundedCornerShape(8.dp),
                )
                .padding(horizontal = 14.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            if (displayName.isEmpty()) {
                Text(
                    text = "e.g. Mom, Dad, Nawshin",
                    style = MaterialTheme.typography.bodyLarge,
                    color = colors.placeholder,
                )
            }
            BasicTextField(
                value = displayName,
                onValueChange = onDisplayNameChanged,
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.text),
                cursorBrush = SolidColor(colors.accent),
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.Words,
                    autoCorrectEnabled = false,
                    imeAction = ImeAction.Go,
                ),
                keyboardActions = KeyboardActions(onGo = { onSubmit() }),
                modifier = Modifier
                    .fillMaxWidth()
                    .onFocusChanged { focused = it.isFocused },
            )
        }

        Button(
            onClick = onSubmit,
            enabled = displayName.isNotBlank(),
            shape = RoundedCornerShape(8.dp),
            elevation = ButtonDefaults.buttonElevation(0.dp, 0.dp, 0.dp, 0.dp, 0.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = colors.accent,
                contentColor = colors.accentFg,
                disabledContainerColor = colors.borderStrong,
                disabledContentColor = colors.surface,
            ),
            modifier = Modifier.height(fieldHeight),
        ) {
            Text(
                text = "Enter",
                style = MaterialTheme.typography.labelMedium.copy(
                    fontSize = if (isComfort) 15.5.sp else 14.sp,
                ),
            )
        }
    }

    StayLoggedInRow(
        stayLoggedIn = stayLoggedIn,
        onStayLoggedInChanged = onStayLoggedInChanged,
    )

    if (!error.isNullOrEmpty()) {
        Text(
            text = error,
            style = MaterialTheme.typography.bodySmall,
            color = colors.error,
        )
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        SmallOutlineAction(label = "Change code", onClick = onBack)
        SmallOutlineAction(label = "Room 1 (T / H)", onClick = onUseClassicInitial)
    }
}

@Composable
private fun StayLoggedInRow(
    stayLoggedIn: Boolean,
    onStayLoggedInChanged: (Boolean) -> Unit,
) {
    val colors = PurrsThemeTokens.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(6.dp))
            .clickable { onStayLoggedInChanged(!stayLoggedIn) }
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(
            checked = stayLoggedIn,
            onCheckedChange = onStayLoggedInChanged,
            colors = CheckboxDefaults.colors(
                checkedColor = colors.accent,
                uncheckedColor = colors.borderStrong,
                checkmarkColor = colors.accentFg,
            ),
            modifier = Modifier.size(22.dp),
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = "Stay logged in on this device",
            style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.5.sp),
            color = colors.textMuted,
        )
    }
}

@Composable
private fun SmallOutlineAction(
    label: String,
    onClick: () -> Unit,
) {
    val colors = PurrsThemeTokens.colors
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .border(BorderStroke(1.dp, colors.border), RoundedCornerShape(6.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 7.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = colors.textMuted,
        )
    }
}
