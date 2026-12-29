package com.purrs.app.data

import javax.crypto.SecretKey

data class ReplySnapshot(
    val id: String,
    val sender: String, // "me" or "him"
    val text: String,
)

data class ChatMessage(
    val id: String,
    val sender: String, // "me" (T) or "him" (H)
    val type: String, // "text", "image", "sticker", "voice", "game", "gif-mood"
    val text: String = "",
    val replyTo: ReplySnapshot? = null,
    val mediaKey: String? = null,
    val iv: String = "",
    val mimeType: String? = null,
    val durationSec: Int = 0,
    val reactions: Map<String, String> = emptyMap(), // sender -> reactionKey
    val ts: Long = System.currentTimeMillis(),
    val edited: Boolean = false,
    val isOptimistic: Boolean = false,
    val localMediaPath: String? = null,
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

data class RoomSnapshot(
    val roomId: String,
    val otherLastSeen: Long,
    val otherOnline: Boolean,
    val otherPresenceLastSeen: Long,
    val messages: List<ChatMessage>,
    val stickers: List<SavedSticker>,
    val decryptErrorCount: Int = 0,
    val lastDecryptError: String? = null,
)

data class ActiveSession(
    val secretCode: String,
    val roomHash: String,
    val encryptionKey: SecretKey,
    val activeSender: String, // "me" or "him"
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
    const val TYPING_TIMEOUT_MS = 2500L
    const val GROUP_WINDOW_MS = 120_000L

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

    fun otherSender(activeSender: String): String = if (activeSender == "me") "him" else "me"

    fun senderInitial(sender: String): String = if (sender == "me") "T" else "H"

    fun messagePreviewLabel(msg: ChatMessage): String = when (msg.type) {
        "image" -> if (msg.mimeType == "image/gif") "[GIF]" else "[Image]"
        "gif-mood" -> "[GIF]"
        "sticker" -> "[Sticker]"
        "voice" -> "[Voice note]"
        "game" -> "[Game]"
        else -> msg.text.replace(Regex("\\s+"), " ").trim().take(110)
    }
}
