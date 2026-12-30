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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.purrs.app.data.ChatMessage
import com.purrs.app.data.GameStateData
import com.purrs.app.data.PurrsConstants
import com.purrs.app.data.QueensEngine
import com.purrs.app.ui.theme.PurrsThemeTokens
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

@Composable
fun GameBubbleContent(
    message: ChatMessage,
    activeSender: String,
    nicknames: Map<String, String> = emptyMap(),
    onPlayRpsChoice: (String) -> Unit,
    onResetRps: () -> Unit,
    onPlayC4Column: (Int) -> Unit,
    onResetC4: () -> Unit,
    onSubmitGmaAnswer: (String) -> Unit,
    onNextGmaPrompt: () -> Unit,
    onQueensSolved: (Long) -> Unit,
    onNewQueensBoard: () -> Unit,
) {
    val state = message.gameState ?: GameStateData()
    val enabled = !message.isOptimistic
    when (message.game) {
        "rps" -> RpsGameCard(
            state = state,
            activeSender = activeSender,
            nicknames = nicknames,
            enabled = enabled,
            onPlayChoice = onPlayRpsChoice,
            onReset = onResetRps,
        )

        "c4" -> ConnectFourGameCard(
            state = state,
            activeSender = activeSender,
            nicknames = nicknames,
            enabled = enabled,
            onDropColumn = onPlayC4Column,
            onReset = onResetC4,
        )

        "gma" -> GuessMyAnswerCard(
            state = state,
            activeSender = activeSender,
            nicknames = nicknames,
            enabled = enabled,
            onLockAnswer = onSubmitGmaAnswer,
            onNextPrompt = onNextGmaPrompt,
        )

        "queens" -> QueensGameCard(
            messageId = message.id,
            state = state,
            activeSender = activeSender,
            nicknames = nicknames,
            enabled = enabled,
            onSolved = onQueensSolved,
            onNewBoard = onNewQueensBoard,
        )

        else -> {
            // Graceful read-only fallback for any archived legacy Tic-Tac-Toe messages in history
            LegacyTttReadOnlyCard(state = state, nicknames = nicknames)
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
    val myPicked = !rps[activeSender].isNullOrEmpty()
    val otherKey = PurrsConstants.otherSender(activeSender)
    val otherName = if (otherKey.isNotEmpty()) PurrsConstants.displayName(otherKey, nicknames) else "Other"

    val bothPicked = if (otherKey.isNotEmpty()) (hasMe && hasHim) else (rps.size >= 2)
    val statusText = when {
        !mePick.isNullOrEmpty() && !himPick.isNullOrEmpty() -> {
            val w = PurrsConstants.getRpsWinner(mePick, himPick)
            if (w == "draw") "Draw" else "${PurrsConstants.displayName(w, nicknames)} wins"
        }
        bothPicked -> "Revealed"
        myPicked -> "Waiting for $otherName…"
        rps.isNotEmpty() -> "$otherName picked · Your turn"
        else -> "Pick your move"
    }

    Column(
        modifier = Modifier.widthIn(min = 212.dp, max = 256.dp),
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

        if (bothPicked) {
            val entries = if (!mePick.isNullOrEmpty() && !himPick.isNullOrEmpty()) {
                listOf("me" to mePick, "him" to himPick)
            } else {
                rps.entries.take(2).map { it.key to it.value }
            }
            if (entries.size >= 2) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(colors.surface)
                        .border(BorderStroke(1.dp, colors.border), RoundedCornerShape(8.dp))
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RpsRevealSide(
                        label = PurrsConstants.displayName(entries[0].first, nicknames),
                        emoji = PurrsConstants.RPS_EMOJI_MAP[entries[0].second] ?: "?",
                    )
                    Text(
                        text = "vs",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.textMuted,
                    )
                    RpsRevealSide(
                        label = PurrsConstants.displayName(entries[1].first, nicknames),
                        emoji = PurrsConstants.RPS_EMOJI_MAP[entries[1].second] ?: "?",
                    )
                }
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
                    val shape = RoundedCornerShape(8.dp)
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(46.dp)
                            .clip(shape)
                            .background(colors.surface)
                            .border(BorderStroke(1.dp, colors.borderStrong), shape)
                            .clickable(enabled = enabled) { onPlayChoice(opt.key) },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(text = opt.emoji, fontSize = 23.sp)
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
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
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
    val board = if (state.c4Board.length == 42) state.c4Board else "_".repeat(42)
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
 * Guess My Answer — secret answer lock-in + reveal match card + Next Prompt.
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
    val safePromptIdx = if (prompts.isEmpty()) 0 else {
        ((state.gmaPromptIdx % prompts.size) + prompts.size) % prompts.size
    }
    val prompt = prompts.getOrElse(safePromptIdx) { "Guess my answer" }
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
    val otherName = if (otherSenderKey.isNotEmpty()) PurrsConstants.displayName(otherSenderKey, nicknames) else "Other"
    val revealed = !myAnswer.isNullOrBlank() && !otherAnswer.isNullOrBlank()

    var inputText by remember(state.gmaRound, state.gmaPromptIdx) { mutableStateOf("") }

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

        if (revealed && !myAnswer.isNullOrBlank() && !otherAnswer.isNullOrBlank()) {
            val isMatch = myAnswer.trim().equals(otherAnswer.trim(), ignoreCase = true)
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
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }

            FlatChipButton(
                label = "Lock Answer",
                primary = inputText.isNotBlank(),
                onClick = {
                    val trimmed = inputText.trim()
                    if (trimmed.isNotEmpty() && enabled) {
                        onLockAnswer(trimmed)
                        inputText = ""
                    }
                },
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

private data class QueensSnapshot(
    val crowns: Set<Int>,
    val manualX: Set<Int>,
)

/**
 * Queens — 6x6 colored-region logic puzzle with shared seed race, Easy Mode auto-X,
 * conflict highlighting, Undo, Clear, live timer, and New Board.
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
        runCatching { QueensEngine.generateBoard(state.queensSeed) }
            .getOrElse { QueensEngine.fallbackBoard(state.queensSeed) }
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
        if (easyMode) QueensEngine.computeAutoExcluded(board, crowns) else emptySet()
    }
    val conflicts = remember(board, crowns) { QueensEngine.computeConflicts(board, crowns) }

    // Soft/muted colored-region palette tailored to Light and Dark mode
    val regionColors = remember(colors.isDark) {
        if (colors.isDark) {
            listOf(
                Color(0xFF2B3B33), // muted sage
                Color(0xFF3E2D33), // dusty rose
                Color(0xFF3C3526), // warm ochre
                Color(0xFF293544), // slate blue
                Color(0xFF342E44), // soft lavender
                Color(0xFF3F3128), // warm clay
                Color(0xFF293B3D), // muted teal
            )
        } else {
            listOf(
                Color(0xFFDCEAE0), // soft sage
                Color(0xFFF3DFE4), // dusty rose
                Color(0xFFF4EAD2), // soft sand/amber
                Color(0xFFDCE6F2), // muted slate blue
                Color(0xFFE7E1F4), // soft lavender
                Color(0xFFF2E2D5), // warm peach/clay
                Color(0xFFD9ECEC), // soft mist teal
            )
        }
    }

    fun pushUndo() {
        if (undoStack.size >= 60) undoStack.removeAt(0)
        undoStack.add(QueensSnapshot(crowns = crowns, manualX = manualX))
    }

    fun handleTapCell(idx: Int) {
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
                // Removing a crown clears ONLY auto-X derived from that crown automatically
                // because autoExcluded recomputes from remaining crowns while manualX stays untouched.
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
                            val prev = undoStack.removeAt(undoStack.lastIndex)
                            crowns = prev.crowns
                            manualX = prev.manualX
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

        // 6x6 colored-region grid
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .border(BorderStroke(1.dp, colors.borderStrong), RoundedCornerShape(8.dp)),
        ) {
            for (r in 0 until n) {
                Row(modifier = Modifier.fillMaxWidth()) {
                    for (c in 0 until n) {
                        val idx = r * n + c
                        val regId = if (idx in board.regions.indices) board.regions[idx].coerceAtLeast(0) else 0
                        val bgColor = regionColors[regId % regionColors.size]
                        val isCrown = idx in crowns
                        val isConflict = idx in conflicts
                        val isManualX = idx in manualX
                        val isAutoX = idx in autoExcluded

                        val cellBg = if (isConflict) {
                            colors.error.copy(alpha = if (colors.isDark) 0.42f else 0.28f)
                        } else {
                            bgColor
                        }

                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .aspectRatio(1f)
                                .background(cellBg)
                                .border(
                                    width = if (isConflict) 1.5.dp else 0.5.dp,
                                    color = if (isConflict) colors.error else colors.borderStrong.copy(alpha = 0.55f),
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
                                    color = colors.text.copy(alpha = 0.78f),
                                )

                                isAutoX -> Text(
                                    text = "×",
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Normal,
                                    color = colors.textMuted.copy(alpha = 0.45f),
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

@Composable
private fun LegacyTttReadOnlyCard(
    state: GameStateData,
    nicknames: Map<String, String>,
) {
    val colors = PurrsThemeTokens.colors
    val winner = state.tttWinner
    val status = when {
        winner == "draw" -> "Draw"
        winner.isNotEmpty() -> "${PurrsConstants.displayName(winner, nicknames)} won"
        else -> "Finished"
    }
    Text(
        text = "Tic-Tac-Toe · $status",
        style = MaterialTheme.typography.bodySmall,
        color = colors.textMuted,
    )
}
