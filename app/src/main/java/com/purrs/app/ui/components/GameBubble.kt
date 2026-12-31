package com.purrs.app.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.purrs.app.data.ChatMessage
import com.purrs.app.data.GameStateData
import com.purrs.app.data.PurrsConstants
import com.purrs.app.data.QueensEngine
import com.purrs.app.data.TangoEngine
import com.purrs.app.ui.theme.PurrsThemeTokens
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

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
    onQueensSolved: (Long) -> Unit,
    onNewQueensBoard: () -> Unit,
    onSetHangmanWord: (String, String) -> Unit = { _, _ -> },
    onGuessHangmanLetter: (Char) -> Unit = {},
    onNextHangmanRound: () -> Unit = {},
    onTangoSolved: (Long) -> Unit = {},
    onNewTangoBoard: () -> Unit = {},
) {
    val state = message.gameState ?: GameStateData()
    when (PurrsConstants.normalizeGameType(message.game)) {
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
        "queens" -> QueensGameCard(
            messageId = message.id,
            state = state,
            activeSender = activeSender,
            nicknames = nicknames,
            enabled = !message.isOptimistic,
            onSolved = onQueensSolved,
            onNewBoard = onNewQueensBoard,
        )
        "hangman" -> HangmanGameCard(
            state = state,
            activeSender = activeSender,
            nicknames = nicknames,
            enabled = !message.isOptimistic,
            onSetWord = onSetHangmanWord,
            onGuessLetter = onGuessHangmanLetter,
            onNextRound = onNextHangmanRound,
        )
        "tango" -> TangoGameCard(
            messageId = message.id,
            state = state,
            activeSender = activeSender,
            nicknames = nicknames,
            enabled = !message.isOptimistic,
            onSolved = onTangoSolved,
            onNewBoard = onNewTangoBoard,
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
    val turn = state.tttTurn.ifBlank { "me" }
    val winner = state.tttWinner
    val winSet = PurrsConstants.getTttWinLine(board)?.toSet() ?: emptySet()

    val statusText = when {
        winner == "draw" -> "Draw!"
        winner.isNotEmpty() -> "${PurrsConstants.displayName(winner, nicknames)} wins!"
        else -> {
            val mark = when (turn) {
                "me" -> "X"
                "him" -> "O"
                else -> if (board.count { it != '_' } % 2 == 0) "X" else "O"
            }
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
 * Guess My Answer — shared poll-like prompt card with encrypted simultaneous lock-in & reveal.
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
    val myName = gmaFriendlyName(activeSender, nicknames, isSelf = true)
    val otherName = gmaFriendlyName(otherSenderKey, nicknames, isSelf = false)
    val hasMyAnswer = !myAnswer.isNullOrBlank()
    val hasOtherAnswer = !otherAnswer.isNullOrBlank()
    val revealed = hasMyAnswer && hasOtherAnswer

    var inputText by remember(state.gmaRound, state.gmaPromptIdx) { mutableStateOf("") }

    fun submitDraft() {
        val trimmed = inputText.trim()
        if (trimmed.isNotEmpty() && enabled) {
            onLockAnswer(trimmed)
            inputText = ""
        }
    }

    Column(
        modifier = Modifier.widthIn(min = 236.dp, max = 272.dp),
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
            Text(
                text = if (isMatch) "Match" else "No match",
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                color = if (isMatch) colors.accent else colors.textMuted,
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Min)
                    .clip(RoundedCornerShape(8.dp))
                    .background(colors.surface)
                    .border(BorderStroke(1.dp, colors.border), RoundedCornerShape(8.dp))
                    .padding(10.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                GmaRevealColumn(
                    name = myName,
                    answer = myAnswer,
                    modifier = Modifier.weight(1f),
                )
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .width(1.dp)
                        .background(colors.border),
                )
                GmaRevealColumn(
                    name = otherName,
                    answer = otherAnswer,
                    modifier = Modifier.weight(1f),
                )
            }

            if (enabled) {
                FlatChipButton(
                    label = "Next Prompt",
                    primary = false,
                    onClick = onNextPrompt,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        } else if (!hasMyAnswer) {
            Text(
                text = if (hasOtherAnswer) {
                    "$otherName locked their answer — your turn"
                } else {
                    "Lock in your answer secretly"
                },
                style = MaterialTheme.typography.labelSmall.copy(
                    fontWeight = if (hasOtherAnswer) FontWeight.Medium else FontWeight.Normal,
                ),
                color = if (hasOtherAnswer) colors.accent else colors.textMuted,
            )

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
                            text = "Type your answer…",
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
                text = "You locked your answer — waiting for $otherName",
                style = MaterialTheme.typography.labelSmall,
                color = colors.textMuted,
            )
        }
    }
}

private fun gmaFriendlyName(
    senderKey: String,
    nicknames: Map<String, String>,
    isSelf: Boolean,
): String {
    return try {
        val nick = nicknames[senderKey]?.trim()
        if (!nick.isNullOrEmpty()) return nick
        if (senderKey.isNotBlank() && !PurrsConstants.isLegacyTwoUserSender(senderKey)) {
            return senderKey.trim()
        }
        if (isSelf) "You" else "Partner"
    } catch (_: Throwable) {
        if (isSelf) "You" else "Partner"
    }
}

@Composable
private fun GmaRevealColumn(
    name: String,
    answer: String,
    modifier: Modifier = Modifier,
) {
    val colors = PurrsThemeTokens.colors
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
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

private data class QueensSnapshot(
    val crowns: Set<Int>,
    val manualX: Set<Int>,
)

/**
 * Queens — 6x6 colored-region logic puzzle with shared seed race, Easy Mode auto-X,
 * conflict highlighting, Undo, Clear, live timer, and New Board.
 * Lazy-composed only when a "queens" game message is rendered.
 */
@Composable
private fun QueensGameCard(
    messageId: String,
    state: GameStateData,
    activeSender: String,
    nicknames: Map<String, String>,
    enabled: Boolean,
    onSolved: (Long) -> Unit,
    onNewBoard: () -> Unit,
) {
    val colors = PurrsThemeTokens.colors
    val board = remember(state.queensSeed) {
        try {
            QueensEngine.generateBoard(state.queensSeed)
        } catch (_: Throwable) {
            QueensEngine.fallbackBoard(state.queensSeed)
        }
    }
    val n = board.size

    var crowns by remember(messageId, state.queensSeed, state.queensRound) { mutableStateOf(emptySet<Int>()) }
    var manualX by remember(messageId, state.queensSeed, state.queensRound) { mutableStateOf(emptySet<Int>()) }
    val undoStack = remember(messageId, state.queensSeed, state.queensRound) {
        mutableStateListOf<QueensSnapshot>()
    }
    var easyMode by remember(messageId) { mutableStateOf(true) }
    var startedAtMs by remember(messageId, state.queensSeed, state.queensRound) { mutableLongStateOf(0L) }
    var elapsedMs by remember(messageId, state.queensSeed, state.queensRound) { mutableLongStateOf(0L) }
    var solvedLocally by remember(messageId, state.queensSeed, state.queensRound) { mutableStateOf(false) }

    val myRecordedTime = state.queensTimes[activeSender]
    val isFinished = solvedLocally || (myRecordedTime != null && myRecordedTime > 0L)

    // Tick timer once player makes first move until solved
    LaunchedEffect(startedAtMs, isFinished) {
        if (startedAtMs <= 0L || isFinished) return@LaunchedEffect
        while (isActive && !isFinished) {
            elapsedMs = (System.currentTimeMillis() - startedAtMs).coerceAtLeast(0L)
            delay(250L)
        }
    }

    val autoExcluded = remember(board, crowns, easyMode) {
        if (easyMode) {
            try {
                QueensEngine.computeAutoExcluded(board, crowns)
            } catch (_: Throwable) {
                emptySet()
            }
        } else {
            emptySet()
        }
    }
    val conflicts = remember(board, crowns) {
        try {
            QueensEngine.computeConflicts(board, crowns)
        } catch (_: Throwable) {
            emptySet()
        }
    }

    // Distinct, readable flat colored-region palette tailored to Light and Dark mode
    val regionColors = remember(colors.isDark) {
        if (colors.isDark) {
            listOf(
                Color(0xFF35634B), // emerald sage
                Color(0xFF7A3E4D), // berry rose
                Color(0xFF785E2B), // warm ochre
                Color(0xFF325478), // steel blue
                Color(0xFF5A437A), // muted violet
                Color(0xFF7A4B31), // terracotta
                Color(0xFF2E666B), // deep teal
            )
        } else {
            listOf(
                Color(0xFFA8D5B8), // crisp sage green
                Color(0xFFF0B3C0), // clear rose pink
                Color(0xFFF4D489), // warm honey amber
                Color(0xFFA8CCF0), // clear sky blue
                Color(0xFFCBB6EC), // clear lavender
                Color(0xFFF2BC94), // warm apricot
                Color(0xFF9EDADA), // clear aqua teal
            )
        }
    }
    val sameRegionEdgeColor = remember(colors.isDark) {
        if (colors.isDark) Color(0x38FFFFFF) else Color(0x302C2B28)
    }
    val diffRegionEdgeColor = remember(colors.isDark) {
        if (colors.isDark) Color(0xCCE6E3DC) else Color(0xCC2C2B28)
    }

    fun pushUndo() {
        if (undoStack.size >= 60) undoStack.removeAt(0)
        undoStack.add(QueensSnapshot(crowns = crowns, manualX = manualX))
    }

    fun handleTapCell(idx: Int) {
        try {
            if (!enabled || isFinished) return
            if (startedAtMs == 0L) {
                startedAtMs = System.currentTimeMillis()
            }
            pushUndo()

            val isCrown = idx in crowns
            val isManualX = idx in manualX
            val isAutoX = idx in autoExcluded

            // Tap cycle: Empty -> X (manual) -> Crown -> Empty
            // If Easy Mode auto-X is shown on a cell: tapping cycles Auto-X -> Crown -> Empty
            when {
                isCrown -> {
                    crowns = crowns - idx
                }

                isManualX -> {
                    manualX = manualX - idx
                    crowns = crowns + idx
                }

                isAutoX -> {
                    crowns = crowns + idx
                }

                else -> {
                    manualX = manualX + idx
                }
            }

            if (QueensEngine.isSolved(board, crowns)) {
                val finalMs = (System.currentTimeMillis() - startedAtMs).coerceAtLeast(1000L)
                elapsedMs = finalMs
                solvedLocally = true
                onSolved(finalMs)
            }
        } catch (_: Throwable) {
            // Keep UI stable if board interaction fails unexpectedly
        }
    }

    val displayTimeMs = myRecordedTime ?: elapsedMs

    Column(
        modifier = Modifier.widthIn(min = 240.dp, max = 264.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Queens #${state.queensRound}",
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = colors.text,
            )
            Text(
                text = if (isFinished) {
                    "Solved · ${QueensEngine.formatSolveTime(displayTimeMs)}"
                } else {
                    QueensEngine.formatSolveTime(displayTimeMs)
                },
                style = MaterialTheme.typography.labelSmall.copy(
                    fontFeatureSettings = "tnum",
                    fontWeight = if (isFinished) FontWeight.SemiBold else FontWeight.Normal,
                ),
                color = if (isFinished) colors.accent else colors.textMuted,
            )
        }

        // Easy Mode toggle + Undo + Clear bar
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val easyShape = RoundedCornerShape(6.dp)
            Box(
                modifier = Modifier
                    .clip(easyShape)
                    .background(if (easyMode) colors.iconActiveBg else colors.surface)
                    .border(
                        width = 1.dp,
                        color = if (easyMode) colors.accent else colors.border,
                        shape = easyShape,
                    )
                    .clickable(enabled = !isFinished) { easyMode = !easyMode }
                    .padding(horizontal = 8.dp, vertical = 4.dp),
            ) {
                Text(
                    text = if (easyMode) "Auto-X: On" else "Auto-X: Off",
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                    color = if (easyMode) colors.accent else colors.textMuted,
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Undo",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                    color = if (undoStack.isNotEmpty() && !isFinished) colors.text else colors.textMuted.copy(alpha = 0.45f),
                    modifier = Modifier
                        .clickable(enabled = undoStack.isNotEmpty() && !isFinished) {
                            if (undoStack.isNotEmpty()) {
                                val prev = undoStack.removeAt(undoStack.lastIndex)
                                crowns = prev.crowns
                                manualX = prev.manualX
                            }
                        }
                        .padding(horizontal = 4.dp, vertical = 4.dp),
                )
                Text(
                    text = "Clear",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                    color = if ((crowns.isNotEmpty() || manualX.isNotEmpty()) && !isFinished) colors.text else colors.textMuted.copy(alpha = 0.45f),
                    modifier = Modifier
                        .clickable(enabled = (crowns.isNotEmpty() || manualX.isNotEmpty()) && !isFinished) {
                            pushUndo()
                            crowns = emptySet()
                            manualX = emptySet()
                        }
                        .padding(horizontal = 4.dp, vertical = 4.dp),
                )
            }
        }

        // 6x6 colored-region grid with crisp inter-region boundaries
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .border(BorderStroke(1.5.dp, diffRegionEdgeColor), RoundedCornerShape(8.dp)),
        ) {
            for (r in 0 until n) {
                Row(modifier = Modifier.fillMaxWidth()) {
                    for (c in 0 until n) {
                        val idx = r * n + c
                        val regId = board.regions.getOrElse(idx) { 0 }.coerceAtLeast(0)
                        val bgColor = regionColors[regId % regionColors.size]
                        val isCrown = idx in crowns
                        val isConflict = idx in conflicts
                        val isManualX = idx in manualX
                        val isAutoX = idx in autoExcluded

                        val diffTop = r > 0 && board.regions.getOrElse((r - 1) * n + c) { regId } != regId
                        val diffBottom = r < n - 1 && board.regions.getOrElse((r + 1) * n + c) { regId } != regId
                        val diffLeft = c > 0 && board.regions.getOrElse(r * n + (c - 1)) { regId } != regId
                        val diffRight = c < n - 1 && board.regions.getOrElse(r * n + (c + 1)) { regId } != regId

                        val cellBg = if (isConflict) {
                            colors.error.copy(alpha = if (colors.isDark) 0.55f else 0.36f)
                        } else {
                            bgColor
                        }

                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .aspectRatio(1f)
                                .background(cellBg)
                                .drawWithContent {
                                    drawContent()
                                    val thinPx = 0.35.dp.toPx()
                                    val regionPx = 1.dp.toPx()
                                    val w = size.width
                                    val h = size.height
                                    if (r > 0) {
                                        val sw = if (diffTop) regionPx else thinPx
                                        drawLine(
                                            color = if (diffTop) diffRegionEdgeColor else sameRegionEdgeColor,
                                            start = Offset(0f, sw / 2f),
                                            end = Offset(w, sw / 2f),
                                            strokeWidth = sw,
                                        )
                                    }
                                    if (r < n - 1) {
                                        val sw = if (diffBottom) regionPx else thinPx
                                        drawLine(
                                            color = if (diffBottom) diffRegionEdgeColor else sameRegionEdgeColor,
                                            start = Offset(0f, h - sw / 2f),
                                            end = Offset(w, h - sw / 2f),
                                            strokeWidth = sw,
                                        )
                                    }
                                    if (c > 0) {
                                        val sw = if (diffLeft) regionPx else thinPx
                                        drawLine(
                                            color = if (diffLeft) diffRegionEdgeColor else sameRegionEdgeColor,
                                            start = Offset(sw / 2f, 0f),
                                            end = Offset(sw / 2f, h),
                                            strokeWidth = sw,
                                        )
                                    }
                                    if (c < n - 1) {
                                        val sw = if (diffRight) regionPx else thinPx
                                        drawLine(
                                            color = if (diffRight) diffRegionEdgeColor else sameRegionEdgeColor,
                                            start = Offset(w - sw / 2f, 0f),
                                            end = Offset(w - sw / 2f, h),
                                            strokeWidth = sw,
                                        )
                                    }
                                }
                                .then(
                                    if (isConflict) {
                                        Modifier.border(width = 1.5.dp, color = colors.error)
                                    } else {
                                        Modifier
                                    }
                                )
                                .clickable(enabled = enabled && !isFinished) {
                                    handleTapCell(idx)
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            when {
                                isCrown -> Text(
                                    text = "♛",
                                    fontSize = 18.sp,
                                    color = if (isConflict) colors.error else colors.text,
                                    textAlign = TextAlign.Center,
                                )

                                isManualX -> Text(
                                    text = "×",
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = colors.text.copy(alpha = 0.85f),
                                )

                                isAutoX -> Text(
                                    text = "×",
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Normal,
                                    color = colors.text.copy(alpha = 0.42f),
                                )
                            }
                        }
                    }
                }
            }
        }

        // Conflict hint or race scoreboard
        if (conflicts.isNotEmpty()) {
            Text(
                text = "Conflict: crowns cannot share a row, column, color, or touch.",
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                color = colors.error,
            )
        } else if (state.queensTimes.isNotEmpty()) {
            val boardLine = state.queensTimes.entries
                .sortedBy { it.value }
                .joinToString(" · ") { (who, ms) ->
                    "${PurrsConstants.displayName(who, nicknames)}: ${QueensEngine.formatSolveTime(ms)}"
                }
            Text(
                text = boardLine,
                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                color = colors.textMuted,
            )
        }

        if (enabled) {
            FlatChipButton(
                label = "New Board",
                primary = false,
                onClick = onNewBoard,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

private val HANGMAN_KEY_ROWS: List<String> by lazy {
    listOf("ABCDEFGHI", "JKLMNOPQR", "STUVWXYZ")
}

/**
 * Hangman — flat 2-player word guess card with underscores, crossed-out wrong letters,
 * and a simple dot counter for tries left (no stick-figure drawing).
 * Lazy-composed only when a "hangman" game message is rendered.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HangmanGameCard(
    state: GameStateData,
    activeSender: String,
    nicknames: Map<String, String>,
    enabled: Boolean,
    onSetWord: (String, String) -> Unit,
    onGuessLetter: (Char) -> Unit,
    onNextRound: () -> Unit,
) {
    val colors = PurrsThemeTokens.colors
    val setter = state.hangmanSetter.ifBlank { "me" }
    val isSetter = activeSender == setter
    val setterName = gmaFriendlyName(setter, nicknames, isSelf = isSetter)
    val otherKey = PurrsConstants.otherSender(setter)
    val guesserName = if (!isSetter) {
        gmaFriendlyName(activeSender, nicknames, isSelf = true)
    } else {
        gmaFriendlyName(otherKey, nicknames, isSelf = false)
    }

    val wordRaw = state.hangmanWord.trim()
    val wordUpper = wordRaw.uppercase()
    val targetLetters = remember(wordUpper) { wordUpper.filter { it in 'A'..'Z' }.toSet() }
    val guessedSet = remember(state.hangmanGuessed) {
        state.hangmanGuessed.uppercase().filter { it in 'A'..'Z' }.toSet()
    }
    val wrongLetters = remember(targetLetters, guessedSet) {
        guessedSet.filter { it !in targetLetters }.sorted()
    }
    val maxWrong = state.hangmanMaxWrong.coerceIn(3, 10)
    val wrongCount = wrongLetters.size
    val triesLeft = (maxWrong - wrongCount).coerceAtLeast(0)
    val hasWord = targetLetters.isNotEmpty()
    val isWon = hasWord && targetLetters.all { it in guessedSet }
    val isLost = hasWord && !isWon && wrongCount >= maxWrong
    val isOver = isWon || isLost

    var wordDraft by remember(state.hangmanRound, setter) { mutableStateOf("") }
    var hintDraft by remember(state.hangmanRound, setter) { mutableStateOf("") }

    fun submitSecretWord() {
        val cleanWord = wordDraft.trim()
        val letterCount = cleanWord.count { it.isLetter() }
        if (letterCount >= 2 && enabled) {
            onSetWord(cleanWord, hintDraft.trim())
            wordDraft = ""
            hintDraft = ""
        }
    }

    Column(
        modifier = Modifier.widthIn(min = 240.dp, max = 272.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Hangman",
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = colors.text,
            )
            Text(
                text = "#${state.hangmanRound}",
                style = MaterialTheme.typography.labelSmall,
                color = colors.textMuted,
            )
        }

        if (!hasWord) {
            if (isSetter) {
                Text(
                    text = "Set a secret word or phrase",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.textMuted,
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(colors.surface)
                        .border(BorderStroke(1.dp, colors.borderStrong), RoundedCornerShape(8.dp))
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                ) {
                    if (wordDraft.isEmpty()) {
                        Text(
                            text = "Secret word or phrase…",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.placeholder,
                        )
                    }
                    BasicTextField(
                        value = wordDraft,
                        onValueChange = { next ->
                            wordDraft = next.filter { it.isLetter() || it == ' ' || it == '\'' || it == '-' }.take(28)
                        },
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodySmall.copy(color = colors.text),
                        cursorBrush = SolidColor(colors.accent),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(colors.surface)
                        .border(BorderStroke(1.dp, colors.border), RoundedCornerShape(8.dp))
                        .padding(horizontal = 10.dp, vertical = 7.dp),
                ) {
                    if (hintDraft.isEmpty()) {
                        Text(
                            text = "Optional short hint…",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.placeholder,
                        )
                    }
                    BasicTextField(
                        value = hintDraft,
                        onValueChange = { hintDraft = it.take(40) },
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodySmall.copy(color = colors.text),
                        cursorBrush = SolidColor(colors.accent),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { submitSecretWord() }),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                val canStart = wordDraft.count { it.isLetter() } >= 2
                FlatChipButton(
                    label = "Start Round",
                    primary = canStart,
                    onClick = { submitSecretWord() },
                    modifier = Modifier.fillMaxWidth(),
                )
            } else {
                Text(
                    text = "Waiting for $setterName to set a secret word…",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.textMuted,
                )
            }
        } else {
            // Simple dot counter for tries left (no stick-figure drawing)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    for (i in 0 until maxWrong) {
                        val remaining = i < triesLeft
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(if (remaining) colors.accent else Color.Transparent)
                                .border(
                                    width = 1.dp,
                                    color = if (remaining) colors.accent else colors.borderStrong,
                                    shape = CircleShape,
                                ),
                        )
                    }
                }
                Text(
                    text = "$triesLeft ${if (triesLeft == 1) "try" else "tries"} left",
                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                    color = if (triesLeft <= 1 && !isWon) colors.error else colors.textMuted,
                )
            }

            if (state.hangmanHint.isNotBlank()) {
                Text(
                    text = "Hint: ${state.hangmanHint}",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.textMuted,
                )
            }

            // Word / phrase with flat underscore slots
            val words = remember(wordUpper) { wordUpper.split(Regex("\\s+")).filter { it.isNotEmpty() } }
            FlowRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(colors.surface)
                    .border(BorderStroke(1.dp, colors.border), RoundedCornerShape(8.dp))
                    .padding(horizontal = 10.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                words.forEach { segment ->
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        segment.forEach { ch ->
                            val isLetter = ch in 'A'..'Z'
                            val reveal = !isLetter || ch in guessedSet || isOver
                            val missed = isLetter && isLost && ch !in guessedSet
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier.width(if (isLetter) 16.dp else 8.dp),
                            ) {
                                Text(
                                    text = if (reveal) ch.toString() else " ",
                                    style = MaterialTheme.typography.bodyMedium.copy(
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 15.sp,
                                    ),
                                    color = if (missed) colors.error else colors.text,
                                    textAlign = TextAlign.Center,
                                )
                                if (isLetter) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(1.5.dp)
                                            .background(
                                                if (reveal && !missed) colors.border else colors.borderStrong
                                            ),
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Crossed-out wrong letters
            if (wrongLetters.isNotEmpty()) {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = "Wrong:",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.textMuted,
                    )
                    wrongLetters.forEach { ch ->
                        Text(
                            text = ch.toString(),
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.Medium,
                                textDecoration = TextDecoration.LineThrough,
                            ),
                            color = colors.error,
                        )
                    }
                }
            }

            when {
                isWon -> {
                    Text(
                        text = "$guesserName solved it!",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = colors.accent,
                    )
                }

                isLost -> {
                    Text(
                        text = "Out of tries · Word: $wordUpper",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = colors.error,
                    )
                }

                isSetter -> {
                    Text(
                        text = "Your word: $wordUpper · Waiting for $guesserName",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.textMuted,
                    )
                }

                else -> {
                    // Compact flat A–Z letter picker for guesser
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        HANGMAN_KEY_ROWS.forEach { rowStr ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(3.dp),
                            ) {
                                rowStr.forEach { ch ->
                                    val isGuessed = ch in guessedSet
                                    val isWrong = isGuessed && ch !in targetLetters
                                    val isRight = isGuessed && ch in targetLetters
                                    val keyShape = RoundedCornerShape(6.dp)
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(28.dp)
                                            .clip(keyShape)
                                            .background(
                                                when {
                                                    isRight -> colors.iconActiveBg
                                                    isWrong -> colors.surfaceSubtle
                                                    else -> colors.surface
                                                }
                                            )
                                            .border(
                                                width = 1.dp,
                                                color = when {
                                                    isRight -> colors.accent
                                                    isWrong -> colors.border
                                                    else -> colors.borderStrong
                                                },
                                                shape = keyShape,
                                            )
                                            .clickable(enabled = enabled && !isGuessed) {
                                                onGuessLetter(ch)
                                            },
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text(
                                            text = ch.toString(),
                                            style = MaterialTheme.typography.labelSmall.copy(
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.Medium,
                                                textDecoration = if (isWrong) TextDecoration.LineThrough else TextDecoration.None,
                                            ),
                                            color = when {
                                                isRight -> colors.accent
                                                isWrong -> colors.textMuted.copy(alpha = 0.45f)
                                                else -> colors.text
                                            },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (isOver && enabled) {
                FlatChipButton(
                    label = "Next Round",
                    primary = false,
                    onClick = onNextRound,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

/**
 * Tango — 6x6 Sun & Moon logic race matching Queens race style:
 * equal 3 suns & 3 moons per row/column, no 3 in a row, '=' and '×' edge constraints,
 * flat geometric icons, Undo/Clear, live timer, and shared race scoreboard.
 * Lazy-composed only when a "tango" game message is rendered.
 */
@Composable
private fun TangoGameCard(
    messageId: String,
    state: GameStateData,
    activeSender: String,
    nicknames: Map<String, String>,
    enabled: Boolean,
    onSolved: (Long) -> Unit,
    onNewBoard: () -> Unit,
) {
    val colors = PurrsThemeTokens.colors
    val density = LocalDensity.current
    val board = remember(state.tangoSeed) {
        try {
            TangoEngine.generateBoard(state.tangoSeed)
        } catch (_: Throwable) {
            TangoEngine.fallbackBoard(state.tangoSeed)
        }
    }
    val n = board.size

    var cells by remember(messageId, state.tangoSeed, state.tangoRound) {
        mutableStateOf(board.givens.copyOf())
    }
    val undoStack = remember(messageId, state.tangoSeed, state.tangoRound) {
        mutableStateListOf<IntArray>()
    }
    var startedAtMs by remember(messageId, state.tangoSeed, state.tangoRound) { mutableLongStateOf(0L) }
    var elapsedMs by remember(messageId, state.tangoSeed, state.tangoRound) { mutableLongStateOf(0L) }
    var solvedLocally by remember(messageId, state.tangoSeed, state.tangoRound) { mutableStateOf(false) }
    var gridSize by remember { mutableStateOf(IntSize.Zero) }

    val myRecordedTime = state.tangoTimes[activeSender]
    val isFinished = solvedLocally || (myRecordedTime != null && myRecordedTime > 0L)

    LaunchedEffect(startedAtMs, isFinished) {
        if (startedAtMs <= 0L || isFinished) return@LaunchedEffect
        while (isActive && !isFinished) {
            elapsedMs = (System.currentTimeMillis() - startedAtMs).coerceAtLeast(0L)
            delay(250L)
        }
    }

    val conflictResult = remember(board, cells) {
        try {
            TangoEngine.computeConflicts(board, cells)
        } catch (_: Throwable) {
            com.purrs.app.data.TangoConflictResult()
        }
    }

    val hasPlayerMoves = remember(board, cells) {
        cells.indices.any { idx -> board.givens.getOrElse(idx) { 0 } == 0 && cells[idx] != 0 }
    }

    val sunColor = if (colors.isDark) Color(0xFFF0B354) else Color(0xFFD98A2B)
    val moonColor = if (colors.isDark) Color(0xFF8FAFD9) else Color(0xFF4A658A)

    fun handleTapCell(idx: Int) {
        try {
            if (!enabled || isFinished) return
            if (board.givens.getOrElse(idx) { 0 } != TangoEngine.EMPTY) return
            if (startedAtMs == 0L) {
                startedAtMs = System.currentTimeMillis()
            }
            if (undoStack.size >= 60) undoStack.removeAt(0)
            undoStack.add(cells.copyOf())

            val next = cells.copyOf()
            next[idx] = when (next[idx]) {
                TangoEngine.EMPTY -> TangoEngine.SUN
                TangoEngine.SUN -> TangoEngine.MOON
                else -> TangoEngine.EMPTY
            }
            cells = next

            if (TangoEngine.isSolved(board, next)) {
                val finalMs = (System.currentTimeMillis() - startedAtMs).coerceAtLeast(1000L)
                elapsedMs = finalMs
                solvedLocally = true
                onSolved(finalMs)
            }
        } catch (_: Throwable) {
            // Keep UI stable on unexpected board error
        }
    }

    val displayTimeMs = myRecordedTime ?: elapsedMs

    Column(
        modifier = Modifier.widthIn(min = 240.dp, max = 264.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Tango #${state.tangoRound}",
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = colors.text,
            )
            Text(
                text = if (isFinished) {
                    "Solved · ${TangoEngine.formatSolveTime(displayTimeMs)}"
                } else {
                    TangoEngine.formatSolveTime(displayTimeMs)
                },
                style = MaterialTheme.typography.labelSmall.copy(
                    fontFeatureSettings = "tnum",
                    fontWeight = if (isFinished) FontWeight.SemiBold else FontWeight.Normal,
                ),
                color = if (isFinished) colors.accent else colors.textMuted,
            )
        }

        // Legend + Undo + Clear bar
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "= match · × opposite",
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                color = colors.textMuted,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Undo",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                    color = if (undoStack.isNotEmpty() && !isFinished) colors.text else colors.textMuted.copy(alpha = 0.45f),
                    modifier = Modifier
                        .clickable(enabled = undoStack.isNotEmpty() && !isFinished) {
                            if (undoStack.isNotEmpty()) {
                                cells = undoStack.removeAt(undoStack.lastIndex)
                            }
                        }
                        .padding(horizontal = 4.dp, vertical = 4.dp),
                )
                Text(
                    text = "Clear",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                    color = if (hasPlayerMoves && !isFinished) colors.text else colors.textMuted.copy(alpha = 0.45f),
                    modifier = Modifier
                        .clickable(enabled = hasPlayerMoves && !isFinished) {
                            if (undoStack.size >= 60) undoStack.removeAt(0)
                            undoStack.add(cells.copyOf())
                            cells = board.givens.copyOf()
                        }
                        .padding(horizontal = 4.dp, vertical = 4.dp),
                )
            }
        }

        // 6x6 Sun & Moon board + edge '=' / '×' constraints overlay
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(RoundedCornerShape(8.dp))
                .border(BorderStroke(1.dp, colors.borderStrong), RoundedCornerShape(8.dp))
                .onSizeChanged { gridSize = it },
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                for (r in 0 until n) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                    ) {
                        for (c in 0 until n) {
                            val idx = r * n + c
                            val value = cells.getOrElse(idx) { TangoEngine.EMPTY }
                            val isLocked = board.givens.getOrElse(idx) { TangoEngine.EMPTY } != TangoEngine.EMPTY
                            val isConflict = idx in conflictResult.conflictCells

                            val cellBg = when {
                                isConflict -> colors.error.copy(alpha = if (colors.isDark) 0.36f else 0.22f)
                                isLocked -> colors.surfaceSubtle
                                else -> colors.surface
                            }

                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                                    .background(cellBg)
                                    .border(
                                        width = if (isConflict) 1.dp else 0.5.dp,
                                        color = if (isConflict) colors.error else colors.border,
                                    )
                                    .clickable(enabled = enabled && !isFinished && !isLocked) {
                                        handleTapCell(idx)
                                    },
                                contentAlignment = Alignment.Center,
                            ) {
                                when (value) {
                                    TangoEngine.SUN -> TangoSunIcon(
                                        color = sunColor,
                                        modifier = Modifier.size(19.dp),
                                    )

                                    TangoEngine.MOON -> TangoMoonIcon(
                                        color = moonColor,
                                        cutoutColor = cellBg,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (gridSize.width > 0 && gridSize.height > 0) {
                val cellW = gridSize.width.toFloat() / n
                val cellH = gridSize.height.toFloat() / n
                val badgeDp = 15.dp
                val badgePx = with(density) { badgeDp.toPx() }

                // Horizontal '=' / '×' constraints between (r, c) and (r, c + 1)
                for (r in 0 until n) {
                    for (c in 0 until n - 1) {
                        val eIdx = r * (n - 1) + c
                        val sign = board.hSigns.getOrElse(eIdx) { TangoEngine.SIGN_NONE }
                        if (sign == TangoEngine.SIGN_NONE) continue
                        val cx = (c + 1) * cellW
                        val cy = (r + 0.5f) * cellH
                        TangoSignBadge(
                            symbol = if (sign == TangoEngine.SIGN_EQ) "=" else "×",
                            isConflict = eIdx in conflictResult.conflictHSigns,
                            modifier = Modifier
                                .offset {
                                    IntOffset(
                                        (cx - badgePx / 2f).roundToInt(),
                                        (cy - badgePx / 2f).roundToInt(),
                                    )
                                }
                                .size(badgeDp),
                        )
                    }
                }

                // Vertical '=' / '×' constraints between (r, c) and (r + 1, c)
                for (r in 0 until n - 1) {
                    for (c in 0 until n) {
                        val eIdx = r * n + c
                        val sign = board.vSigns.getOrElse(eIdx) { TangoEngine.SIGN_NONE }
                        if (sign == TangoEngine.SIGN_NONE) continue
                        val cx = (c + 0.5f) * cellW
                        val cy = (r + 1) * cellH
                        TangoSignBadge(
                            symbol = if (sign == TangoEngine.SIGN_EQ) "=" else "×",
                            isConflict = eIdx in conflictResult.conflictVSigns,
                            modifier = Modifier
                                .offset {
                                    IntOffset(
                                        (cx - badgePx / 2f).roundToInt(),
                                        (cy - badgePx / 2f).roundToInt(),
                                    )
                                }
                                .size(badgeDp),
                        )
                    }
                }
            }
        }

        if (conflictResult.hint != null) {
            Text(
                text = conflictResult.hint,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                color = colors.error,
            )
        } else if (state.tangoTimes.isNotEmpty()) {
            val boardLine = state.tangoTimes.entries
                .sortedBy { it.value }
                .joinToString(" · ") { (who, ms) ->
                    "${gmaFriendlyName(who, nicknames, isSelf = who == activeSender)}: ${TangoEngine.formatSolveTime(ms)}"
                }
            Text(
                text = boardLine,
                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                color = colors.textMuted,
            )
        }

        if (enabled) {
            FlatChipButton(
                label = "New Board",
                primary = false,
                onClick = onNewBoard,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun TangoSunIcon(
    color: Color,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        val cx = size.width / 2f
        val cy = size.height / 2f
        val minDim = minOf(size.width, size.height)
        val coreR = minDim * 0.25f
        val innerRay = minDim * 0.36f
        val outerRay = minDim * 0.47f
        val strokeW = (minDim * 0.085f).coerceAtLeast(1.5f)
        drawCircle(color = color, radius = coreR, center = Offset(cx, cy))
        for (i in 0 until 8) {
            val angle = i * (PI / 4.0)
            val cosA = cos(angle).toFloat()
            val sinA = sin(angle).toFloat()
            drawLine(
                color = color,
                start = Offset(cx + cosA * innerRay, cy + sinA * innerRay),
                end = Offset(cx + cosA * outerRay, cy + sinA * outerRay),
                strokeWidth = strokeW,
                cap = StrokeCap.Round,
            )
        }
    }
}

@Composable
private fun TangoMoonIcon(
    color: Color,
    cutoutColor: Color,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        val cx = size.width / 2f
        val cy = size.height / 2f
        val r = minOf(size.width, size.height) * 0.42f
        drawCircle(color = color, radius = r, center = Offset(cx, cy))
        drawCircle(
            color = cutoutColor,
            radius = r * 0.82f,
            center = Offset(cx + r * 0.42f, cy - r * 0.22f),
        )
    }
}

@Composable
private fun TangoSignBadge(
    symbol: String,
    isConflict: Boolean,
    modifier: Modifier = Modifier,
) {
    val colors = PurrsThemeTokens.colors
    Box(
        modifier = modifier
            .clip(CircleShape)
            .background(if (isConflict) colors.error else colors.surface)
            .border(
                width = 1.dp,
                color = if (isConflict) colors.error else colors.borderStrong,
                shape = CircleShape,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = symbol,
            fontSize = 10.sp,
            lineHeight = 10.sp,
            fontWeight = FontWeight.Bold,
            color = if (isConflict) colors.accentFg else colors.text,
            textAlign = TextAlign.Center,
        )
    }
}
