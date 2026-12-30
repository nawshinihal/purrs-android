package com.purrs.app.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.purrs.app.data.ChatMessage
import com.purrs.app.data.GameStateData
import com.purrs.app.data.PurrsConstants
import com.purrs.app.ui.theme.PurrsThemeTokens

@Composable
fun GameBubbleContent(
    message: ChatMessage,
    activeSender: String,
    nicknames: Map<String, String> = emptyMap(),
    onPlayTttCell: (Int) -> Unit,
    onResetTtt: () -> Unit,
    onPlayRpsChoice: (String) -> Unit,
    onResetRps: () -> Unit,
    onPlayC4Column: (Int) -> Unit,
    onResetC4: () -> Unit,
    onSubmitGmaAnswer: (String) -> Unit,
    onNextGmaPrompt: () -> Unit,
) {
    val state = message.gameState ?: GameStateData()
    when (message.game) {
        "rps" -> RpsGameCard(
            state = state,
            activeSender = activeSender,
            nicknames = nicknames,
            enabled = !message.isOptimistic,
            onPlayChoice = onPlayRpsChoice,
            onReset = onResetRps,
        )
        "c4" -> ConnectFourGameCard(
            state = state,
            activeSender = activeSender,
            nicknames = nicknames,
            enabled = !message.isOptimistic,
            onDropColumn = onPlayC4Column,
            onReset = onResetC4,
        )
        "gma" -> GuessMyAnswerCard(
            state = state,
            activeSender = activeSender,
            nicknames = nicknames,
            enabled = !message.isOptimistic,
            onLockAnswer = onSubmitGmaAnswer,
            onNextPrompt = onNextGmaPrompt,
        )
        else -> TttGameCard(
            state = state,
            activeSender = activeSender,
            nicknames = nicknames,
            enabled = !message.isOptimistic,
            onPlayCell = onPlayTttCell,
            onReset = onResetTtt,
        )
    }
}

@Composable
private fun TttGameCard(
    state: GameStateData,
    activeSender: String,
    nicknames: Map<String, String>,
    enabled: Boolean,
    onPlayCell: (Int) -> Unit,
    onReset: () -> Unit,
) {
    val colors = PurrsThemeTokens.colors
    val board = if (state.tttBoard.length == 9) state.tttBoard else "_________"
    val turn = if (state.tttTurn == "him") "him" else "me"
    val winner = state.tttWinner
    val winSet = PurrsConstants.getTttWinLine(board)?.toSet() ?: emptySet()

    val statusText = when {
        winner == "draw" -> "Draw!"
        winner == "me" || winner == "him" -> "${PurrsConstants.displayName(winner, nicknames)} wins!"
        else -> {
            val mark = if (turn == "me") "X" else "O"
            "${PurrsConstants.displayName(turn, nicknames)}'s turn ($mark)"
        }
    }

    Column(
        modifier = Modifier.widthIn(min = 196.dp, max = 236.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Tic-Tac-Toe",
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = colors.text,
            )
            Text(
                text = statusText,
                style = MaterialTheme.typography.labelSmall,
                color = colors.textMuted,
            )
        }

        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            for (row in 0 until 3) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                ) {
                    for (col in 0 until 3) {
                        val idx = row * 3 + col
                        val ch = board[idx]
                        val isWinCell = idx in winSet
                        val canTap = enabled && winner.isEmpty() && turn == activeSender && ch == '_'
                        val cellShape = RoundedCornerShape(8.dp)

                        Box(
                            modifier = Modifier
                                .size(54.dp)
                                .clip(cellShape)
                                .background(
                                    when {
                                        isWinCell -> colors.accent
                                        else -> colors.surface
                                    }
                                )
                                .border(
                                    BorderStroke(1.dp, if (isWinCell) colors.accent else colors.borderStrong),
                                    cellShape,
                                )
                                .clickable(enabled = canTap) { onPlayCell(idx) },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = if (ch == '_') "" else ch.toString(),
                                fontSize = 20.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (isWinCell) colors.accentFg else colors.text,
                            )
                        }
                    }
                }
            }
        }

        if (winner.isNotEmpty() && enabled) {
            FlatChipButton(
                label = "Rematch",
                primary = false,
                onClick = onReset,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun RpsGameCard(
    state: GameStateData,
    activeSender: String,
    nicknames: Map<String, String>,
    enabled: Boolean,
    onPlayChoice: (String) -> Unit,
    onReset: () -> Unit,
) {
    val colors = PurrsThemeTokens.colors
    val rps = state.rpsDecoded
    val mePick = rps["me"]
    val himPick = rps["him"]
    val hasMe = !mePick.isNullOrEmpty()
    val hasHim = !himPick.isNullOrEmpty()
    val myPicked = if (activeSender == "me") hasMe else hasHim
    val otherPicked = if (activeSender == "me") hasHim else hasMe
    val otherInit = PurrsConstants.displayName(PurrsConstants.otherSender(activeSender), nicknames)

    val statusText = when {
        hasMe && hasHim -> {
            val w = PurrsConstants.getRpsWinner(mePick!!, himPick!!)
            if (w == "draw") "Draw!" else "${PurrsConstants.displayName(w, nicknames)} wins!"
        }
        myPicked -> "Waiting for $otherInit…"
        otherPicked -> "$otherInit picked · Your turn"
        else -> "Pick your move"
    }

    Column(
        modifier = Modifier.widthIn(min = 206.dp, max = 248.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Rock Paper Scissors",
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = colors.text,
            )
            Text(
                text = statusText,
                style = MaterialTheme.typography.labelSmall,
                color = colors.textMuted,
            )
        }

        if (hasMe && hasHim) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(colors.surface)
                    .border(BorderStroke(1.dp, colors.border), RoundedCornerShape(10.dp))
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RpsRevealSide(label = PurrsConstants.displayName("me", nicknames), emoji = PurrsConstants.RPS_EMOJI_MAP[mePick] ?: "?")
                Text(
                    text = "vs",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.textMuted,
                )
                RpsRevealSide(label = PurrsConstants.displayName("him", nicknames), emoji = PurrsConstants.RPS_EMOJI_MAP[himPick] ?: "?")
            }

            if (enabled) {
                FlatChipButton(
                    label = "Rematch",
                    primary = false,
                    onClick = onReset,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        } else if (!myPicked) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                PurrsConstants.RPS_OPTIONS.forEach { opt ->
                    val shape = RoundedCornerShape(10.dp)
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .clip(shape)
                            .background(colors.surface)
                            .border(BorderStroke(1.dp, colors.borderStrong), shape)
                            .clickable(enabled = enabled) { onPlayChoice(opt.key) },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(text = opt.emoji, fontSize = 24.sp)
                    }
                }
            }
        } else {
            Spacer(modifier = Modifier.height(2.dp))
        }
    }
}

@Composable
private fun RpsRevealSide(label: String, emoji: String) {
    val colors = PurrsThemeTokens.colors
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
            color = colors.textMuted,
        )
        Text(text = emoji, fontSize = 26.sp)
    }
}

/**
 * Connect Four — 6x7 flat grid, turn-based sync, win/draw detection, Rematch.
 */
@Composable
private fun ConnectFourGameCard(
    state: GameStateData,
    activeSender: String,
    nicknames: Map<String, String>,
    enabled: Boolean,
    onDropColumn: (Int) -> Unit,
    onReset: () -> Unit,
) {
    val colors = PurrsThemeTokens.colors
    val board = if (state.c4Board.length == 42) state.c4Board else "__________________________________________"
    val turn = state.c4Turn
    val winner = state.c4Winner
    val winCells = remember(board) { PurrsConstants.getC4WinCells(board) }

    val disc1Color = if (colors.isDark) Color(0xFFD97972) else Color(0xFFC85A53)
    val disc2Color = if (colors.isDark) Color(0xFFE0BA64) else Color(0xFFD49B38)

    val statusText = when {
        winner == "draw" -> "Draw"
        winner.isNotEmpty() -> "${PurrsConstants.displayName(winner, nicknames)} wins"
        else -> "${PurrsConstants.displayName(turn, nicknames)}'s turn"
    }

    val isMyTurn = enabled && winner.isEmpty() && turn == activeSender

    Column(
        modifier = Modifier.widthIn(min = 232.dp, max = 264.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Connect Four",
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = colors.text,
            )
            Text(
                text = statusText,
                style = MaterialTheme.typography.labelSmall,
                color = if (winner.isNotEmpty()) colors.accent else colors.textMuted,
            )
        }

        // 6x7 flat grid — tapping any column drops into its lowest empty cell
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .background(colors.surface)
                .border(BorderStroke(1.dp, colors.borderStrong), RoundedCornerShape(8.dp))
                .padding(6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            for (r in 0 until 6) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    for (c in 0 until 7) {
                        val idx = r * 7 + c
                        val ch = board[idx]
                        val isWin = idx in winCells
                        val colHasSpace = board[c] == '_'
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .aspectRatio(1f)
                                .clip(CircleShape)
                                .background(
                                    when (ch) {
                                        '1' -> disc1Color
                                        '2' -> disc2Color
                                        else -> colors.bg
                                    }
                                )
                                .border(
                                    width = if (isWin) 2.dp else 1.dp,
                                    color = when {
                                        isWin -> colors.text
                                        ch == '_' -> colors.border
                                        else -> Color.Transparent
                                    },
                                    shape = CircleShape,
                                )
                                .clickable(enabled = isMyTurn && colHasSpace) {
                                    onDropColumn(c)
                                },
                        )
                    }
                }
            }
        }

        if (winner.isNotEmpty() && enabled) {
            FlatChipButton(
                label = "Rematch",
                primary = false,
                onClick = onReset,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

/**
 * Guess My Answer — shared prompt card with encrypted simultaneous lock-in & reveal.
 * Lazy-composed only when a "gma" game message is rendered.
 */
@Composable
private fun GuessMyAnswerCard(
    state: GameStateData,
    activeSender: String,
    nicknames: Map<String, String>,
    enabled: Boolean,
    onLockAnswer: (String) -> Unit,
    onNextPrompt: () -> Unit,
) {
    val colors = PurrsThemeTokens.colors
    val prompts = PurrsConstants.GMA_PROMPTS
    val safeIdx = if (prompts.isNotEmpty()) Math.floorMod(state.gmaPromptIdx, prompts.size) else 0
    val prompt = prompts.getOrNull(safeIdx) ?: "Guess my answer"
    val answers = state.gmaAnswers
    val myAnswer = answers[activeSender]
    val otherKey = PurrsConstants.otherSender(activeSender)
    val otherAnswer = if (otherKey.isNotEmpty()) {
        answers[otherKey]
    } else {
        answers.entries.firstOrNull { it.key != activeSender }?.value
    }
    val otherSenderKey = if (otherKey.isNotEmpty()) {
        otherKey
    } else {
        answers.keys.firstOrNull { it != activeSender } ?: ""
    }
    val otherName = if (otherSenderKey.isNotEmpty()) {
        PurrsConstants.displayName(otherSenderKey, nicknames)
    } else {
        "Other"
    }
    val revealed = !myAnswer.isNullOrBlank() && !otherAnswer.isNullOrBlank()

    var inputText by remember(state.gmaRound, state.gmaPromptIdx) { mutableStateOf("") }

    fun submitDraft() {
        val trimmed = inputText.trim()
        if (trimmed.isNotEmpty() && enabled) {
            onLockAnswer(trimmed)
            inputText = ""
        }
    }

    Column(
        modifier = Modifier.widthIn(min = 228.dp, max = 264.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Guess My Answer",
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = colors.text,
            )
            Text(
                text = "#${state.gmaRound}",
                style = MaterialTheme.typography.labelSmall,
                color = colors.textMuted,
            )
        }

        Text(
            text = prompt,
            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
            color = colors.text,
        )

        if (revealed) {
            val isMatch = myAnswer!!.trim().equals(otherAnswer!!.trim(), ignoreCase = true)
            AnimatedVisibility(
                visible = true,
                enter = fadeIn(tween(200, easing = FastOutSlowInEasing)),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(colors.surface)
                        .border(BorderStroke(1.dp, colors.border), RoundedCornerShape(8.dp))
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = if (isMatch) "Exact match!" else "Revealed",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = if (isMatch) colors.accent else colors.textMuted,
                    )
                    GmaRevealLine(
                        name = PurrsConstants.displayName(activeSender, nicknames),
                        answer = myAnswer,
                    )
                    HorizontalDivider(thickness = 1.dp, color = colors.border)
                    GmaRevealLine(
                        name = otherName,
                        answer = otherAnswer,
                    )
                }
            }

            if (enabled) {
                FlatChipButton(
                    label = "Next Prompt",
                    primary = false,
                    onClick = onNextPrompt,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        } else if (myAnswer.isNullOrBlank()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(colors.surface)
                    .border(BorderStroke(1.dp, colors.borderStrong), RoundedCornerShape(8.dp))
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(modifier = Modifier.weight(1f)) {
                    if (inputText.isEmpty()) {
                        Text(
                            text = "Lock in your answer…",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.placeholder,
                        )
                    }
                    BasicTextField(
                        value = inputText,
                        onValueChange = { inputText = it.take(80) },
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodySmall.copy(color = colors.text),
                        cursorBrush = SolidColor(colors.accent),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { submitDraft() }),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }

            FlatChipButton(
                label = "Lock Answer",
                primary = inputText.isNotBlank(),
                onClick = { submitDraft() },
                modifier = Modifier.fillMaxWidth(),
            )
        } else {
            Text(
                text = "Locked in · Waiting for $otherName…",
                style = MaterialTheme.typography.labelSmall,
                color = colors.textMuted,
            )
        }
    }
}

@Composable
private fun GmaRevealLine(name: String, answer: String) {
    val colors = PurrsThemeTokens.colors
    Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
        Text(
            text = name,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
            color = colors.textMuted,
        )
        Text(
            text = answer,
            style = MaterialTheme.typography.bodySmall,
            color = colors.text,
        )
    }
}
