package com.purrs.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.purrs.app.ui.theme.PurrsThemeTokens
import com.purrs.app.ui.viewmodel.PurrsUiState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

private enum class AuthTab(val label: String) {
    LOGIN("Login"),
    REGISTER("Register"),
    RESET_PIN("Reset PIN"),
}

private sealed interface HandleAvailability {
    data object Idle : HandleAvailability
    data class Checking(val handle: String) : HandleAvailability
    data class Available(val handle: String) : HandleAvailability
    data class Taken(val handle: String) : HandleAvailability
}

private val HANDLE_REGEX = Regex("^[a-zA-Z0-9_.-]{3,30}$")

@Composable
fun AuthScreen(
    state: PurrsUiState,
    onCheckHandleAvailable: suspend (String) -> Boolean?,
    onLogin: (handle: String, pin: String) -> Unit,
    onRegister: (handle: String, displayName: String, pin: String, recoveryPhone: String) -> Unit,
    onResetPin: (handle: String, recoveryPhone: String, newPin: String) -> Unit,
    onClearFeedback: () -> Unit,
) {
    val colors = PurrsThemeTokens.colors
    val isComfort = state.preferences.isComfortMode
    val fieldHeight = if (isComfort) 54.dp else 46.dp
    val availableGreen = if (colors.isDark) Color(0xFFA6C4B0) else Color(0xFF4D6B57)

    var activeTab by remember { mutableStateOf(AuthTab.LOGIN) }
    var handle by remember { mutableStateOf("") }
    var displayName by remember { mutableStateOf("") }
    var pin by remember { mutableStateOf("") }
    var recoveryPhone by remember { mutableStateOf("") }
    var showPin by remember { mutableStateOf(false) }
    var localError by remember { mutableStateOf<String?>(null) }
    var handleAvailability by remember { mutableStateOf<HandleAvailability>(HandleAvailability.Idle) }
    val initialResetNonce = remember { state.authResetSuccessNonce }

    LaunchedEffect(state.authResetSuccessNonce) {
        if (state.authResetSuccessNonce > initialResetNonce) {
            pin = ""
            recoveryPhone = ""
            localError = null
            activeTab = AuthTab.LOGIN
        }
    }

    LaunchedEffect(handle, activeTab) {
        if (activeTab != AuthTab.REGISTER) {
            handleAvailability = HandleAvailability.Idle
            return@LaunchedEffect
        }
        val clean = handle.trim().removePrefix("@")
        if (clean.length < 3 || !HANDLE_REGEX.matches(clean)) {
            handleAvailability = HandleAvailability.Idle
            return@LaunchedEffect
        }
        handleAvailability = HandleAvailability.Checking(clean)
        delay(400L)
        val available = try {
            onCheckHandleAvailable(clean)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            null
        }
        if (handle.trim().removePrefix("@") == clean && activeTab == AuthTab.REGISTER) {
            handleAvailability = when (available) {
                true -> HandleAvailability.Available(clean)
                false -> HandleAvailability.Taken(clean)
                null -> HandleAvailability.Idle
            }
        }
    }

    val cleanHandle = handle.trim().removePrefix("@")
    val isHandleTaken = activeTab == AuthTab.REGISTER && handleAvailability is HandleAvailability.Taken
    val displayError = localError ?: state.authError
    val canSubmit = !state.isAuthLoading && when (activeTab) {
        AuthTab.LOGIN -> cleanHandle.isNotEmpty() && pin.length == 6
        AuthTab.REGISTER -> cleanHandle.isNotEmpty() &&
            displayName.trim().isNotEmpty() &&
            pin.length == 6 &&
            recoveryPhone.filter { it.isDigit() }.length >= 7 &&
            !isHandleTaken
        AuthTab.RESET_PIN -> cleanHandle.isNotEmpty() &&
            recoveryPhone.filter { it.isDigit() }.length >= 7 &&
            pin.length == 6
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
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = "Purrs",
                style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.SemiBold),
                color = colors.text,
            )

            // Flat segmented tab row (Login | Register | Reset PIN)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(colors.surface)
                    .border(BorderStroke(1.dp, colors.borderStrong), RoundedCornerShape(8.dp))
                    .padding(3.dp),
                horizontalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                AuthTab.entries.forEach { tab ->
                    val selected = tab == activeTab
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(6.dp))
                            .background(if (selected) colors.accent else Color.Transparent)
                            .clickable(enabled = !state.isAuthLoading) {
                                activeTab = tab
                                localError = null
                                onClearFeedback()
                            }
                            .padding(vertical = 8.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = tab.label,
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontSize = if (isComfort) 13.5.sp else 12.5.sp,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                            ),
                            color = if (selected) colors.accentFg else colors.textMuted,
                            maxLines = 1,
                        )
                    }
                }
            }

            // @handle field
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                AuthInputField(
                    label = "@handle",
                    value = handle,
                    placeholder = "e.g. nawshin",
                    enabled = !state.isAuthLoading,
                    fieldHeight = fieldHeight,
                    isComfort = isComfort,
                    keyboardType = KeyboardType.Ascii,
                    imeAction = ImeAction.Next,
                    prefix = "@",
                    onValueChange = { raw ->
                        handle = raw.removePrefix("@").filter { ch ->
                            ch.isLetterOrDigit() || ch == '_' || ch == '.' || ch == '-'
                        }.take(30)
                        localError = null
                        onClearFeedback()
                    },
                )

                if (activeTab == AuthTab.REGISTER) {
                    when (val status = handleAvailability) {
                        is HandleAvailability.Checking -> {
                            Text(
                                text = "Checking handle...",
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.textMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        is HandleAvailability.Available -> {
                            Text(
                                text = "@${status.handle} is available",
                                style = MaterialTheme.typography.labelSmall,
                                color = availableGreen,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        is HandleAvailability.Taken -> {
                            Text(
                                text = "@${status.handle} is already taken",
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.error,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        HandleAvailability.Idle -> Unit
                    }
                }
            }

            // Display name (Register only)
            if (activeTab == AuthTab.REGISTER) {
                AuthInputField(
                    label = "Display Name",
                    value = displayName,
                    placeholder = "e.g. Nawshin",
                    enabled = !state.isAuthLoading,
                    fieldHeight = fieldHeight,
                    isComfort = isComfort,
                    keyboardType = KeyboardType.Text,
                    capitalization = KeyboardCapitalization.Words,
                    imeAction = ImeAction.Next,
                    onValueChange = {
                        displayName = it.take(48)
                        localError = null
                        onClearFeedback()
                    },
                )
            }

            // Recovery phone (Register & Reset PIN)
            if (activeTab == AuthTab.REGISTER || activeTab == AuthTab.RESET_PIN) {
                AuthInputField(
                    label = "Recovery Phone",
                    value = recoveryPhone,
                    placeholder = "Digits only or +country code",
                    enabled = !state.isAuthLoading,
                    fieldHeight = fieldHeight,
                    isComfort = isComfort,
                    keyboardType = KeyboardType.Phone,
                    imeAction = ImeAction.Next,
                    onValueChange = { raw ->
                        recoveryPhone = raw.filter { it.isDigit() || it == '+' || it == '-' || it == ' ' }.take(20)
                        localError = null
                        onClearFeedback()
                    },
                )
            }

            // 6-digit PIN (numeric keypad, masked)
            AuthInputField(
                label = if (activeTab == AuthTab.RESET_PIN) "New 6-digit PIN" else "6-digit PIN",
                value = pin,
                placeholder = "••••••",
                enabled = !state.isAuthLoading,
                fieldHeight = fieldHeight,
                isComfort = isComfort,
                keyboardType = KeyboardType.NumberPassword,
                imeAction = ImeAction.Done,
                visualTransformation = if (showPin) VisualTransformation.None else PasswordVisualTransformation(),
                trailing = {
                    IconButton(
                        onClick = { showPin = !showPin },
                        modifier = Modifier.size(if (isComfort) 42.dp else 34.dp),
                    ) {
                        Icon(
                            imageVector = if (showPin) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                            contentDescription = if (showPin) "Hide PIN" else "Show PIN",
                            tint = colors.textMuted,
                            modifier = Modifier.size(if (isComfort) 21.dp else 18.dp),
                        )
                    }
                },
                onValueChange = { raw ->
                    pin = raw.filter { it.isDigit() }.take(6)
                    localError = null
                    onClearFeedback()
                },
            )

            Button(
                onClick = {
                    val h = handle.trim().removePrefix("@")
                    val phoneDigits = recoveryPhone.filter { it.isDigit() }
                    when {
                        !HANDLE_REGEX.matches(h) -> {
                            localError = "Handle must be 3–30 letters, numbers, '_', '.', or '-'."
                        }
                        pin.length != 6 -> {
                            localError = "PIN must be exactly 6 digits."
                        }
                        activeTab == AuthTab.REGISTER && displayName.trim().isEmpty() -> {
                            localError = "Please enter your display name."
                        }
                        (activeTab == AuthTab.REGISTER || activeTab == AuthTab.RESET_PIN) &&
                            (phoneDigits.length < 7 || phoneDigits.length > 15) -> {
                            localError = "Enter a valid recovery phone (7–15 digits)."
                        }
                        isHandleTaken -> {
                            localError = "@$h is already taken."
                        }
                        else -> {
                            localError = null
                            when (activeTab) {
                                AuthTab.LOGIN -> onLogin(h, pin)
                                AuthTab.REGISTER -> onRegister(h, displayName.trim(), pin, phoneDigits)
                                AuthTab.RESET_PIN -> onResetPin(h, phoneDigits, pin)
                            }
                        }
                    }
                },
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
                if (state.isAuthLoading) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = colors.accentFg,
                    )
                } else {
                    Text(
                        text = when (activeTab) {
                            AuthTab.LOGIN -> "Sign In"
                            AuthTab.REGISTER -> "Create Account"
                            AuthTab.RESET_PIN -> "Reset PIN"
                        },
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontSize = if (isComfort) 15.5.sp else 14.5.sp,
                        ),
                    )
                }
            }

            if (!displayError.isNullOrBlank()) {
                Text(
                    text = displayError,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.error,
                )
            } else if (!state.authSuccessMessage.isNullOrBlank()) {
                Text(
                    text = state.authSuccessMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = availableGreen,
                )
            }
        }
    }
}

@Composable
private fun AuthInputField(
    label: String,
    value: String,
    placeholder: String,
    enabled: Boolean,
    fieldHeight: androidx.compose.ui.unit.Dp,
    isComfort: Boolean,
    keyboardType: KeyboardType,
    imeAction: ImeAction,
    capitalization: KeyboardCapitalization = KeyboardCapitalization.None,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    prefix: String? = null,
    trailing: (@Composable () -> Unit)? = null,
    onValueChange: (String) -> Unit,
) {
    val colors = PurrsThemeTokens.colors
    var focused by remember { mutableStateOf(false) }

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = label,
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
                    color = if (focused) colors.accent else colors.borderStrong,
                    shape = RoundedCornerShape(8.dp),
                )
                .padding(start = 14.dp, end = if (trailing != null) 4.dp else 14.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (prefix != null) {
                    Text(
                        text = prefix,
                        style = MaterialTheme.typography.bodyLarge,
                        color = colors.textMuted,
                    )
                }
                Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                    if (value.isEmpty()) {
                        Text(
                            text = placeholder,
                            style = MaterialTheme.typography.bodyLarge,
                            color = colors.placeholder,
                        )
                    }
                    BasicTextField(
                        value = value,
                        onValueChange = onValueChange,
                        enabled = enabled,
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.text),
                        cursorBrush = SolidColor(colors.accent),
                        visualTransformation = visualTransformation,
                        keyboardOptions = KeyboardOptions(
                            capitalization = capitalization,
                            keyboardType = keyboardType,
                            autoCorrectEnabled = false,
                            imeAction = imeAction,
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .onFocusChanged { focused = it.isFocused },
                    )
                }
                trailing?.invoke()
            }
        }
    }
}
