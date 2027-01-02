package com.purrs.app.data

import javax.crypto.SecretKey

data class ReplySnapshot(
    val id: String,
    val sender: String, // "me" or "him"
    val text: String,
)

data class GameStateData(
    val tttBoard: String = "_________",
    val tttTurn: String = "me",
    val tttWinner: String = "",
    val rpsRound: Int = 1,
    val rpsDecoded: Map<String, String> = emptyMap(), // "me"/"him" -> "rock"|"paper"|"scissors"
    // Connect Four (6 rows x 7 cols = 42 chars: '_', '1' = p1, '2' = p2)
    val c4Board: String = "__________________________________________",
    val c4Turn: String = "me",
    val c4P1: String = "me",
    val c4Winner: String = "",
    // Guess My Answer
    val gmaPromptIdx: Int = 0,
    val gmaRound: Int = 1,
    val gmaAnswers: Map<String, String> = emptyMap(),
    val gmaUpdatedAt: Long = 0L,
    // Queens shared puzzle race
    val queensSeed: Long = 1001L,
    val queensRound: Int = 1,
    val queensTimes: Map<String, Long> = emptyMap(), // sender -> solveTimeMs
    // Hangman 2-player word guess
    val hangmanRound: Int = 1,
    val hangmanSetter: String = "me",
    val hangmanWord: String = "",
    val hangmanHint: String = "",
    val hangmanGuessed: String = "",
    val hangmanMaxWrong: Int = 6,
    val hangmanUpdatedAt: Long = 0L,
    // Tango 6x6 Sun & Moon logic race
    val tangoSeed: Long = 2001L,
    val tangoRound: Int = 1,
    val tangoTimes: Map<String, Long> = emptyMap(), // sender -> solveTimeMs
    val rawStateJson: String? = null,
)

data class ChatMessage(
    val id: String,
    val sender: String, // "me" (T) or "him" (H)
    val type: String, // "text", "image", "sticker", "voice", "video", "file", "game", "gif-mood"
    val text: String = "",
    val replyTo: ReplySnapshot? = null,
    val mediaKey: String? = null,
    val iv: String = "",
    val mimeType: String? = null,
    val fileName: String? = null,
    val fileSize: Long = 0L,
    val durationSec: Int = 0,
    val game: String = "", // "ttt" or "rps"
    val gameState: GameStateData? = null,
    val reactions: Map<String, String> = emptyMap(), // sender -> reactionKey
    val ts: Long = System.currentTimeMillis(),
    val edited: Boolean = false,
    val isOptimistic: Boolean = false,
    val sendFailed: Boolean = false,
    val localMediaPath: String? = null,
    val isSavedOnDevice: Boolean = false,
    val isMediaExpired: Boolean = false,
    val decryptError: String? = null,
)

data class SavedSticker(
    val id: String,
    val mediaKey: String,
    val iv: String,
    val mimeType: String,
    val label: String, // "sticker" or "gif"
    val createdAt: Long = 0L,
    val isOptimistic: Boolean = false,
    val localMediaPath: String? = null,
    val decryptError: String? = null,
)

data class PinnedItem(
    val id: String,
    val text: String,
    val by: String,
    val createdAt: Long = 0L,
    val messageId: String? = null,
)

enum class ExperienceMode(val key: String, val label: String) {
    CLASSIC("classic", "Classic"),
    COMFORT("comfort", "Comfort"),
}

data class CloudStorageUsage(
    val usedBytes: Long = 0L,
    val maxBytes: Long = 10L * 1024L * 1024L * 1024L,
    val usedGb: Double = 0.0,
    val maxGb: Double = 10.0,
    val percent: Double = 0.0,
    val expiryDays: Int = 7,
) {
    val fraction: Float
        get() = if (maxBytes > 0L) {
            val raw = (usedBytes.toDouble() / maxBytes.toDouble()).toFloat()
            if (raw.isFinite()) raw.coerceIn(0f, 1f) else 0f
        } else {
            0f
        }

    val isNearLimit: Boolean
        get() = fraction >= 0.85f
}

data class StorageMediaActions(
    val storageUsage: CloudStorageUsage? = null,
    val onSetAutoSaveMedia: (Boolean) -> Unit = {},
    val onSetSaveVideosWifiOnly: (Boolean) -> Unit = {},
    val onRefreshStorageUsage: () -> Unit = {},
)

data class AppearanceActions(
    val onSelectExperienceMode: (ExperienceMode) -> Unit,
    val onSetDarkMode: (Boolean) -> Unit,
    val onSetAccent: (PurrsAccent) -> Unit,
    val onSetCompactMode: (Boolean) -> Unit,
    val onSetLargeText: (Boolean) -> Unit,
)

data class RoomSwitcherActions(
    val onRefreshRoomUnread: () -> Unit,
    val onSwitchRoom: (SavedRoom) -> Unit,
    val onJoinAnotherRoom: () -> Unit,
    val onCreateGroup: (groupName: String, secretCode: String, displayName: String) -> Unit,
    val onJoinGroup: (secretCode: String, displayName: String) -> Unit,
    val onAddGroupMember: (memberName: String, memberId: String) -> Unit = { _, _ -> },
    val onCheckRoomCodeAvailable: suspend (secretCode: String) -> Boolean? = { null },
    val onCheckHandleExists: suspend (handle: String) -> Boolean? = { null },
    val promotedAdminIds: Set<String> = emptySet(),
    val onPromoteGroupMember: (GroupMember) -> Unit = {},
    val onDemoteGroupMember: (GroupMember) -> Unit = {},
    val onBackToRoomsList: () -> Unit = {},
    val onReportRoom: (targetLabel: String, reason: String) -> Unit = { _, _ -> },
)

data class BlockedEntry(
    val id: String,
    val label: String,
    val roomCode: String = "",
    val blockedAt: Long = System.currentTimeMillis(),
)

data class GroupMember(
    val id: String,
    val name: String,
    val joinedAt: Long = 0L,
)

data class FeedUser(
    val id: String,
    val handle: String,
    val displayName: String,
    val avatarUrl: String? = null,
    val hasRecoveryPhone: Boolean = false,
)

data class FeedAuthResult(
    val token: String,
    val user: FeedUser,
)

data class FeedPost(
    val id: String,
    val authorId: String,
    val authorName: String,
    val authorHandle: String = "",
    val caption: String = "",
    val mediaUrl: String? = null,
    val mediaType: String? = null,
    val reactionCounts: Map<String, Int> = emptyMap(),
    val myReaction: String? = null,
    val commentCount: Int = 0,
    val createdAt: Long = 0L,
)

data class MyRoomSummary(
    val roomId: String,
    val roomCode: String,
    val codeHash: String,
    val status: String = "active",
    val joinedAt: Long = 0L,
    val isGroup: Boolean = false,
    val groupName: String = "",
    val creatorId: String = "",
    val adminId: String = "",
    val isAdmin: Boolean = false,
    val onlineCount: Int = 0,
    val members: List<GroupMember> = emptyList(),
)

data class SavedRoom(
    val secretCode: String,
    val roomHash: String,
    val sender: String,
    val displayName: String = "",
    val partnerLabel: String = "",
    val isLegacyRoom: Boolean = false,
    val isGroup: Boolean = false,
    val groupName: String = "",
    val lastUsedAt: Long = System.currentTimeMillis(),
)

data class RoomSnapshot(
    val roomId: String,
    val otherLastSeen: Long,
    val otherOnline: Boolean,
    val otherPresenceLastSeen: Long,
    val messages: List<ChatMessage>,
    val stickers: List<SavedSticker>,
    val myMood: String = "",
    val otherMood: String = "",
    val allMoods: Map<String, String> = emptyMap(),
    val nicknames: Map<String, String> = emptyMap(),
    val onlineMembers: List<String> = emptyList(),
    val memberLastSeen: Map<String, Long> = emptyMap(),
    val pinnedItems: List<PinnedItem> = emptyList(),
    val isGroup: Boolean = false,
    val groupName: String = "",
    val creatorId: String = "",
    val adminId: String = "",
    val adminIds: List<String> = emptyList(),
    val isAdmin: Boolean? = null,
    val groupMembers: List<GroupMember> = emptyList(),
    val decryptErrorCount: Int = 0,
    val lastDecryptError: String? = null,
)

data class ActiveSession(
    val secretCode: String,
    val roomHash: String,
    val encryptionKey: SecretKey,
    val activeSender: String, // "me", "him", or display name in non-legacy rooms
    val displayName: String = "",
)

enum class PurrsAccent(val key: String, val label: String) {
    SLATE("slate", "Slate"),
    SAGE("sage", "Sage"),
    ROSE("rose", "Rose"),
    LAVENDER("lavender", "Lavender"),
}

data class ReactionOption(
    val key: String,
    val emoji: String,
    val label: String,
)

object PurrsConstants {
    const val MAX_VOICE_SECONDS = 20
    const val MAX_IMAGE_DIM = 512
    const val MAX_IMAGE_BYTES = 25L * 1024L * 1024L // 25 MB (gallery & camera photos)
    const val MAX_VIDEO_BYTES = 150L * 1024L * 1024L // 150 MB (gallery & camera videos)
    const val MAX_DOCUMENT_BYTES = 100L * 1024L * 1024L // 100 MB (documents)
    const val MAX_ATTACHMENT_BYTES = MAX_DOCUMENT_BYTES
    const val MAX_PINNED_MESSAGES = 10
    const val TYPING_TIMEOUT_MS = 2500L
    const val GROUP_WINDOW_MS = 120_000L

    val MOOD_PRESETS = listOf(
        "😊 happy",
        "😴 sleepy",
        "🍜 hungry",
        "🥰 loving",
        "😌 calm",
        "🤣 laughing",
        "😔 sad",
        "🥺 missing u",
        "💻 working",
        "🎧 chill",
        "⚡ busy",
    )

    val GMA_PROMPTS: List<String> by lazy {
        listOf(
            "Ideal midnight snack?",
            "Dream weekend getaway?",
            "Go-to comfort movie?",
            "Coffee or tea order?",
            "Best season of the year?",
            "Favorite way to unwind?",
            "Pizza topping you can't skip?",
            "Morning person or night owl?",
            "Favorite dessert ever?",
            "Rainy day activity?",
            "City trip or nature cabin?",
            "Song you never skip?",
            "Superpower you'd pick first?",
            "Best breakfast food?",
            "Dream pet besides a cat?",
            "Favorite ice cream flavor?",
            "Comfort TV show to rewatch?",
            "First thing you'd buy if rich?",
            "Favorite smell?",
            "Best holiday of the year?",
        )
    }

    val REACTIONS = listOf(
        ReactionOption("love", "❤️", "Love"),
        ReactionOption("wow", "😮", "Wow"),
        ReactionOption("laugh", "😂", "Laugh"),
        ReactionOption("sad", "😢", "Sad"),
    )

    val REACTION_EMOJI_MAP: Map<String, String> = REACTIONS.associate { it.key to it.emoji }

    val QUICK_EMOJIS = listOf(
        "😊", "😂", "🥺", "🥰", "😍", "😭", "😮",
        "😅", "😘", "🤗", "😡", "🤔", "😴", "😉",
        "❤️", "💔", "💕", "🫶", "✨", "🔥", "👍",
        "👎", "🙏", "👀", "🐱", "🐾", "🌙", "☕",
    )

    val EMOJI_STICKERS = listOf(
        "🥺", "❤️‍🔥", "😂", "😍",
        "😭", "🫶", "🐱", "🐾",
        "😴", "🥳", "🤯", "🤗",
        "😘", "🔥", "🌙", "💐",
    )

    val VOICE_WAVE_HEIGHTS = listOf(
        0.35f, 0.65f, 0.90f, 0.50f, 0.80f, 1.00f, 0.60f,
        0.45f, 0.85f, 0.70f, 0.95f, 0.55f, 0.75f, 0.40f,
    )

    val TTT_LINES = listOf(
        intArrayOf(0, 1, 2),
        intArrayOf(3, 4, 5),
        intArrayOf(6, 7, 8),
        intArrayOf(0, 3, 6),
        intArrayOf(1, 4, 7),
        intArrayOf(2, 5, 8),
        intArrayOf(0, 4, 8),
        intArrayOf(2, 4, 6),
    )

    val RPS_OPTIONS = listOf(
        ReactionOption("rock", "🪨", "Rock"),
        ReactionOption("paper", "📄", "Paper"),
        ReactionOption("scissors", "✂️", "Scissors"),
    )

    val RPS_EMOJI_MAP = mapOf(
        "rock" to "🪨",
        "paper" to "📄",
        "scissors" to "✂️",
    )

    val PURR_PARTICLE_GLYPHS = listOf("🐾", "💕", "🐾", "💕", "🐾", "🐾", "💕", "🐾")

    fun getTttWinLine(board: String): IntArray? {
        if (board.length != 9) return null
        for (line in TTT_LINES) {
            val a = board[line[0]]
            if (a != '_' && a == board[line[1]] && a == board[line[2]]) {
                return line
            }
        }
        return null
    }

    fun getC4WinCells(board: String): Set<Int> {
        if (board.length != 42) return emptySet()
        val rows = 6
        val cols = 7
        val dirs = arrayOf(
            intArrayOf(0, 1),
            intArrayOf(1, 0),
            intArrayOf(1, 1),
            intArrayOf(1, -1),
        )
        for (r in 0 until rows) {
            for (c in 0 until cols) {
                val ch = board[r * cols + c]
                if (ch == '_') continue
                for (d in dirs) {
                    val cells = HashSet<Int>(4)
                    cells.add(r * cols + c)
                    var ok = true
                    for (step in 1..3) {
                        val nr = r + d[0] * step
                        val nc = c + d[1] * step
                        if (nr !in 0 until rows || nc !in 0 until cols || board[nr * cols + nc] != ch) {
                            ok = false
                            break
                        }
                        cells.add(nr * cols + nc)
                    }
                    if (ok) return cells
                }
            }
        }
        return emptySet()
    }

    fun getRpsWinner(meChoice: String, himChoice: String): String {
        if (meChoice == himChoice) return "draw"
        return if (
            (meChoice == "rock" && himChoice == "scissors") ||
            (meChoice == "paper" && himChoice == "rock") ||
            (meChoice == "scissors" && himChoice == "paper")
        ) {
            "me"
        } else {
            "him"
        }
    }

    fun otherSender(activeSender: String): String = when (activeSender) {
        "me" -> "him"
        "him" -> "me"
        else -> ""
    }

    fun isLegacyTwoUserSender(sender: String): Boolean = sender == "me" || sender == "him"

    fun senderInitial(sender: String): String = when (sender) {
        "me" -> "T"
        "him" -> "H"
        else -> sender.trim().ifEmpty { "?" }
    }

    fun displayName(sender: String, nicknames: Map<String, String>): String {
        val nick = nicknames[sender]?.trim()
        return if (!nick.isNullOrEmpty()) nick else senderInitial(sender)
    }

    fun normalizeGameType(raw: String?): String = when (raw?.trim()?.lowercase()) {
        "ttt", "tictactoe", "tic_tac_toe" -> "ttt"
        "rps" -> "rps"
        "c4", "connect4", "connect_four" -> "c4"
        "gma", "guess_my_answer", "guessmyanswer" -> "gma"
        "queens" -> "queens"
        "hangman" -> "hangman"
        "tango" -> "tango"
        else -> ""
    }

    fun messagePreviewLabel(msg: ChatMessage): String = when (msg.type) {
        "image" -> if (msg.mimeType == "image/gif") "[GIF]" else "[Image]"
        "doodle" -> "[Doodle]"
        "gif-mood" -> "[GIF]"
        "sticker" -> "[Sticker]"
        "voice" -> "[Voice note]"
        "video" -> "[Video]"
        "file" -> msg.fileName?.takeIf { it.isNotBlank() }?.let { "📄 $it" } ?: "[Document]"
        "game" -> when (normalizeGameType(msg.game)) {
            "rps" -> "[Rock Paper Scissors]"
            "c4" -> "[Connect Four]"
            "gma" -> "[Guess My Answer]"
            "queens" -> "[Queens]"
            "hangman" -> "[Hangman]"
            "tango" -> "[Tango]"
            else -> "[Tic-Tac-Toe]"
        }
        else -> msg.text.replace(Regex("\\s+"), " ").trim().take(110)
    }
}
