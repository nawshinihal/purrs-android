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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.purrs.app.ui.theme.PurrsThemeTokens
import com.purrs.app.ui.viewmodel.PurrsUiState
import kotlin.math.roundToInt

@Composable
fun GateScreen(
    state: PurrsUiState,
    onSecretCodeChanged: (String) -> Unit,
    onDisplayNameChanged: (String) -> Unit,
    onStayLoggedInChanged: (Boolean) -> Unit,
    onSubmitGate: () -> Unit,
    onCancelJoinAnotherRoom: () -> Unit,
) {
    val colors = PurrsThemeTokens.colors
    val isComfort = state.preferences.isComfortMode
    val shakeOffset = remember { Animatable(0f) }
    val displayNameFocusRequester = remember { FocusRequester() }
    var showCode by remember { mutableStateOf(false) }
    var codeFocused by remember { mutableStateOf(false) }
    var nameFocused by remember { mutableStateOf(false) }
    val fieldHeight = if (isComfort) 54.dp else 46.dp
    val canSubmit = !state.isUnlocking &&
        state.secretCodeInput.isNotBlank() &&
        state.displayNameInput.isNotBlank()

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
            if (state.isJoiningAnotherRoom) {
                Text(
                    text = "Join Another Room",
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.text,
                )
            }

            // Secret Code field
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Secret Code",
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontSize = if (isComfort) 15.sp else 13.5.sp,
                        fontWeight = FontWeight.Medium,
                        letterSpacing = 0.2.sp,
                    ),
                    color = colors.textMuted,
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(fieldHeight)
                        .clip(RoundedCornerShape(8.dp))
                        .background(colors.surface)
                        .border(
                            width = 1.dp,
                            color = if (codeFocused) colors.accent else colors.borderStrong,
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
                            if (state.secretCodeInput.isEmpty()) {
                                Text(
                                    text = "Enter secret code",
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = colors.placeholder,
                                )
                            }
                            BasicTextField(
                                value = state.secretCodeInput,
                                onValueChange = onSecretCodeChanged,
                                enabled = !state.isUnlocking,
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
                                keyboardActions = KeyboardActions(
                                    onNext = { displayNameFocusRequester.requestFocus() },
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .onFocusChanged { codeFocused = it.isFocused },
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
            }

            // Display Name field
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Display Name",
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontSize = if (isComfort) 15.sp else 13.5.sp,
                        fontWeight = FontWeight.Medium,
                        letterSpacing = 0.2.sp,
                    ),
                    color = colors.textMuted,
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(fieldHeight)
                        .clip(RoundedCornerShape(8.dp))
                        .background(colors.surface)
                        .border(
                            width = 1.dp,
                            color = if (nameFocused) colors.accent else colors.borderStrong,
                            shape = RoundedCornerShape(8.dp),
                        )
                        .padding(horizontal = 14.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    if (state.displayNameInput.isEmpty()) {
                        Text(
                            text = "e.g. Mom, Dad, Nawshin",
                            style = MaterialTheme.typography.bodyLarge,
                            color = colors.placeholder,
                        )
                    }
                    BasicTextField(
                        value = state.displayNameInput,
                        onValueChange = onDisplayNameChanged,
                        enabled = !state.isUnlocking,
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.text),
                        cursorBrush = SolidColor(colors.accent),
                        keyboardOptions = KeyboardOptions(
                            capitalization = KeyboardCapitalization.Words,
                            autoCorrectEnabled = false,
                            imeAction = ImeAction.Go,
                        ),
                        keyboardActions = KeyboardActions(onGo = { onSubmitGate() }),
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(displayNameFocusRequester)
                            .onFocusChanged { nameFocused = it.isFocused },
                    )
                }
            }

            StayLoggedInRow(
                stayLoggedIn = state.stayLoggedIn,
                onStayLoggedInChanged = onStayLoggedInChanged,
            )

            Button(
                onClick = onSubmitGate,
                enabled = canSubmit,
                shape = RoundedCornerShape(8.dp),
                elevation = ButtonDefaults.buttonElevation(0.dp, 0.dp, 0.dp, 0.dp, 0.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.accent,
                    contentColor = colors.accentFg,
                    disabledContainerColor = colors.borderStrong,
                    disabledContentColor = colors.surface,
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(fieldHeight),
            ) {
                if (state.isUnlocking) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = colors.accentFg,
                    )
                } else {
                    Text(
                        text = "Enter",
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontSize = if (isComfort) 15.5.sp else 14.5.sp,
                        ),
                    )
                }
            }

            if (!state.gateError.isNullOrEmpty()) {
                Text(
                    text = state.gateError,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.error,
                )
            }

            if (state.isJoiningAnotherRoom) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    SmallOutlineAction(
                        label = "Back to chat",
                        enabled = !state.isUnlocking,
                        onClick = onCancelJoinAnotherRoom,
                    )
                }
            }
        }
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
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val colors = PurrsThemeTokens.colors
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .border(BorderStroke(1.dp, colors.border), RoundedCornerShape(6.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 7.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = if (enabled) colors.textMuted else colors.placeholder,
        )
    }
}
