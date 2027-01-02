package com.purrs.app.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Pets
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.purrs.app.BuildConfig
import com.purrs.app.data.FeedPost
import com.purrs.app.data.PurrsApiClient
import com.purrs.app.media.ContentCheckResult
import com.purrs.app.media.HumanContentChecker
import com.purrs.app.ui.components.FlatChipButton
import com.purrs.app.ui.theme.PurrsThemeTokens
import com.purrs.app.ui.viewmodel.PurrsUiState
import kotlinx.coroutines.CancellationException

private val PET_FEED_REACTIONS = listOf(
    "support" to "🐾",
    "love" to "❤️",
    "funny" to "😂",
    "shock" to "😮",
    "sad" to "🥺",
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PetFeedScreen(
    state: PurrsUiState,
    onBack: () -> Unit,
    onRefreshFeed: () -> Unit,
    onSubmitPost: (imageUri: Uri, caption: String) -> Unit,
    onClearPostFeedback: () -> Unit,
    onReactPost: (postId: String, reactionType: String) -> Unit,
    onReportPost: (postId: String) -> Unit,
    onDeletePost: (postId: String) -> Unit,
) {
    val colors = PurrsThemeTokens.colors
    val isComfort = state.preferences.isComfortMode
    val myUserId = state.feedUser?.id.orEmpty()

    var showCreatePostDialog by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        onRefreshFeed()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.bg)
            .systemBarsPadding(),
    ) {
        // Flat, matte top header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(colors.surface)
                .padding(start = 6.dp, end = 14.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.weight(1f),
            ) {
                IconButton(onClick = onBack) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "Back to rooms",
                        tint = colors.text,
                        modifier = Modifier.size(20.dp),
                    )
                }
                Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                    Text(
                        text = "Feed",
                        color = colors.text,
                        fontSize = if (isComfort) 20.sp else 18.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "No humans · pets, tech, cars & more",
                        color = colors.textMuted,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                IconButton(
                    onClick = onRefreshFeed,
                    enabled = !state.isLoadingFeed,
                    modifier = Modifier.size(34.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = "Refresh feed",
                        tint = colors.textMuted,
                        modifier = Modifier.size(19.dp),
                    )
                }
                FlatChipButton(
                    label = "+ Post",
                    primary = true,
                    onClick = {
                        onClearPostFeedback()
                        showCreatePostDialog = true
                    },
                )
            }
        }

        // 1dp hairline divider
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(colors.border),
        )

        // Inline feed load error banner
        val feedErr = state.feedError
        if (!feedErr.isNullOrBlank()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(colors.surface)
                    .border(BorderStroke(1.dp, colors.error.copy(alpha = 0.5f)), RoundedCornerShape(10.dp))
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = feedErr,
                    color = colors.error,
                    fontSize = 13.sp,
                    modifier = Modifier.weight(1f),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Retry",
                    color = colors.text,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .clickable(onClick = onRefreshFeed)
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                )
            }
        }

        PullToRefreshBox(
            isRefreshing = state.isLoadingFeed,
            onRefresh = onRefreshFeed,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
        ) {
            if (state.isLoadingFeed && state.feedPosts.isEmpty()) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator(
                        color = colors.accent,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(26.dp),
                    )
                }
            } else if (state.feedPosts.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 24.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(colors.surface)
                            .border(BorderStroke(1.dp, colors.border), RoundedCornerShape(12.dp))
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Pets,
                            contentDescription = null,
                            tint = colors.textMuted,
                            modifier = Modifier.size(28.dp),
                        )
                        Text(
                            text = "No posts yet",
                            color = colors.text,
                            fontSize = if (isComfort) 17.sp else 15.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = "Share anything except humans — pets, tech, gadgets, writings, cars, plants, and more.",
                            color = colors.textMuted,
                            fontSize = if (isComfort) 14.sp else 13.sp,
                            lineHeight = 19.sp,
                        )
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(
                        items = state.feedPosts,
                        key = { it.id },
                    ) { post ->
                        PetFeedPostCard(
                            post = post,
                            isOwnPost = myUserId.isNotBlank() && post.authorId.equals(myUserId, ignoreCase = true),
                            isComfort = isComfort,
                            onReact = { reactionType -> onReactPost(post.id, reactionType) },
                            onReport = { onReportPost(post.id) },
                            onDelete = { onDeletePost(post.id) },
                        )
                    }
                }
            }
        }
    }

    if (showCreatePostDialog) {
        CreatePetPostDialog(
            isPosting = state.isPostingFeed,
            statusMessage = state.feedPostStatus,
            errorMessage = state.feedPostError,
            successNonce = state.feedPostSuccessNonce,
            onDismiss = {
                if (!state.isPostingFeed) {
                    onClearPostFeedback()
                    showCreatePostDialog = false
                }
            },
            onSuccess = {
                showCreatePostDialog = false
            },
            onSubmit = onSubmitPost,
        )
    }
}

@Composable
private fun PetFeedPostCard(
    post: FeedPost,
    isOwnPost: Boolean,
    isComfort: Boolean,
    onReact: (String) -> Unit,
    onReport: () -> Unit,
    onDelete: () -> Unit,
) {
    val colors = PurrsThemeTokens.colors
    val context = LocalContext.current
    var menuExpanded by remember(post.id) { mutableStateOf(false) }

    val displayAuthor = post.authorName.ifBlank { post.authorHandle.ifBlank { "Member" } }
    val initial = displayAuthor.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "P"

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(colors.surface)
            .border(BorderStroke(1.dp, colors.border), RoundedCornerShape(12.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // Author header
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.weight(1f),
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(colors.surfaceSubtle)
                        .border(BorderStroke(1.dp, colors.border), CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = initial,
                        color = colors.text,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                    Text(
                        text = displayAuthor,
                        color = colors.text,
                        fontSize = if (isComfort) 15.sp else 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (post.authorHandle.isNotBlank()) {
                        Text(
                            text = "@${post.authorHandle}",
                            color = colors.textMuted,
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            Box {
                IconButton(
                    onClick = { menuExpanded = true },
                    modifier = Modifier.size(30.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.MoreVert,
                        contentDescription = "Post options",
                        tint = colors.textMuted,
                        modifier = Modifier.size(18.dp),
                    )
                }
                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false },
                    containerColor = colors.surface,
                    tonalElevation = 0.dp,
                    shadowElevation = 0.dp,
                    border = BorderStroke(1.dp, colors.borderStrong),
                ) {
                    if (isOwnPost) {
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = "Delete post",
                                    color = colors.error,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Medium,
                                )
                            },
                            onClick = {
                                menuExpanded = false
                                onDelete()
                            },
                        )
                    } else {
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = "Report post",
                                    color = colors.error,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Medium,
                                )
                            },
                            onClick = {
                                menuExpanded = false
                                onReport()
                            },
                        )
                    }
                }
            }
        }

        // Photo
        val mediaUrl = post.mediaUrl
        if (!mediaUrl.isNullOrBlank()) {
            val resolvedUrl = if (mediaUrl.startsWith("/")) {
                "${BuildConfig.PURRS_BASE_URL}$mediaUrl"
            } else {
                mediaUrl
            }
            val request = remember(resolvedUrl) {
                val builder = ImageRequest.Builder(context)
                    .data(resolvedUrl)
                if (resolvedUrl.contains("/api/media/")) {
                    builder.addHeader("X-Room-Key", PurrsApiClient.FEED_MEDIA_CODE_HASH)
                }
                builder.build()
            }
            AsyncImage(
                model = request,
                contentDescription = post.caption.ifBlank { "Feed photo" },
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(4f / 3f)
                    .clip(RoundedCornerShape(10.dp))
                    .background(colors.surfaceSubtle)
                    .border(BorderStroke(1.dp, colors.border), RoundedCornerShape(10.dp)),
            )
        }

        // Caption
        if (post.caption.isNotBlank()) {
            Text(
                text = post.caption,
                color = colors.text,
                fontSize = if (isComfort) 15.sp else 14.sp,
                lineHeight = 20.sp,
            )
        }

        // Flat reaction pills
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PET_FEED_REACTIONS.forEach { (key, emoji) ->
                val count = post.reactionCounts[key] ?: 0
                val selected = post.myReaction == key
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (selected) colors.surfaceSubtle else colors.bg)
                        .border(
                            BorderStroke(1.dp, if (selected) colors.accent else colors.border),
                            RoundedCornerShape(8.dp),
                        )
                        .clickable { onReact(key) }
                        .padding(horizontal = 8.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(text = emoji, fontSize = 13.sp)
                    if (count > 0) {
                        Text(
                            text = count.toString(),
                            color = if (selected) colors.text else colors.textMuted,
                            fontSize = 12.sp,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CreatePetPostDialog(
    isPosting: Boolean,
    statusMessage: String?,
    errorMessage: String?,
    successNonce: Int,
    onDismiss: () -> Unit,
    onSuccess: () -> Unit,
    onSubmit: (imageUri: Uri, caption: String) -> Unit,
) {
    val colors = PurrsThemeTokens.colors
    val context = LocalContext.current
    var pickedUri by remember { mutableStateOf<Uri?>(null) }
    var caption by remember { mutableStateOf("") }
    var hasSubmitted by remember { mutableStateOf(false) }
    var isAnalyzing by remember { mutableStateOf(false) }
    var analysisResult by remember { mutableStateOf<ContentCheckResult?>(null) }
    val initialSuccessNonce = remember { successNonce }

    LaunchedEffect(successNonce) {
        if (hasSubmitted && successNonce > initialSuccessNonce) {
            onSuccess()
        }
    }

    LaunchedEffect(pickedUri) {
        val uri = pickedUri
        if (uri == null) {
            isAnalyzing = false
            analysisResult = null
            return@LaunchedEffect
        }
        isAnalyzing = true
        analysisResult = null
        val result = try {
            HumanContentChecker.analyzeImage(context, uri)
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            ContentCheckResult(allowed = false, reason = t.message ?: "Unable to analyze photo.")
        }
        if (pickedUri == uri) {
            isAnalyzing = false
            analysisResult = result
        }
    }

    val pickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri != null) {
            pickedUri = uri
        }
    }

    val effectiveError = errorMessage ?: analysisResult?.takeIf { !it.allowed }?.reason
    val canSubmit = !isPosting && !isAnalyzing && pickedUri != null && (analysisResult?.allowed == true)

    Dialog(onDismissRequest = { if (!isPosting) onDismiss() }) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(colors.surface)
                .border(BorderStroke(1.dp, colors.borderStrong), RoundedCornerShape(14.dp))
                .verticalScroll(rememberScrollState())
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = "New Post",
                color = colors.text,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = "Pets, tech, gadgets, writings, cars, plants & more. Photos are checked on-device with ML Kit — no humans allowed.",
                color = colors.textMuted,
                fontSize = 12.5.sp,
                lineHeight = 18.sp,
            )

            val selected = pickedUri
            if (selected != null) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 210.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(colors.surfaceSubtle)
                        .border(BorderStroke(1.dp, colors.border), RoundedCornerShape(10.dp))
                        .clickable(enabled = !isPosting) {
                            pickerLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        },
                ) {
                    AsyncImage(
                        model = selected,
                        contentDescription = "Selected photo",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(4f / 3f),
                    )
                }
            } else {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(colors.surfaceSubtle)
                        .border(BorderStroke(1.dp, colors.borderStrong), RoundedCornerShape(10.dp))
                        .clickable(enabled = !isPosting) {
                            pickerLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        }
                        .padding(horizontal = 14.dp, vertical = 18.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AddPhotoAlternate,
                        contentDescription = "Choose photo",
                        tint = colors.textMuted,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Choose photo",
                        color = colors.text,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }

            // Cover/printed face exception subtle note
            val checked = analysisResult
            if (checked != null && checked.allowed && checked.coverFaceOverride) {
                Text(
                    text = "Allowed · detected printed/cover face",
                    color = colors.textMuted,
                    fontSize = 11.5.sp,
                )
            }

            // Auto-suggested #tag chips from ML Kit Image Labeling
            if (checked != null && checked.allowed && checked.suggestedTags.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "Suggested tags",
                        color = colors.textMuted,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Medium,
                    )
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        items(checked.suggestedTags, key = { it }) { tag ->
                            val hashTag = "#$tag"
                            val isApplied = caption.contains(hashTag, ignoreCase = true)
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(if (isApplied) colors.surfaceSubtle else colors.bg)
                                    .border(
                                        BorderStroke(1.dp, if (isApplied) colors.accent else colors.border),
                                        RoundedCornerShape(8.dp),
                                    )
                                    .clickable(enabled = !isPosting) {
                                        caption = if (isApplied) {
                                            caption.replace(Regex("(?i)\\s*#${Regex.escape(tag)}\\b"), "").trim()
                                        } else {
                                            if (caption.isBlank()) hashTag else "${caption.trim()} $hashTag"
                                        }.take(300)
                                    }
                                    .padding(horizontal = 9.dp, vertical = 5.dp),
                            ) {
                                Text(
                                    text = hashTag,
                                    color = if (isApplied) colors.text else colors.textMuted,
                                    fontSize = 12.sp,
                                    fontWeight = if (isApplied) FontWeight.SemiBold else FontWeight.Normal,
                                )
                            }
                        }
                    }
                }
            }

            // OCR detected text preview + append button
            val ocrSnippet = checked?.takeIf { it.allowed }?.extractedText
            if (!ocrSnippet.isNullOrBlank()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(colors.bg)
                        .border(BorderStroke(1.dp, colors.border), RoundedCornerShape(8.dp))
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = "Detected text",
                            color = colors.textMuted,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                        )
                        Text(
                            text = ocrSnippet,
                            color = colors.text,
                            fontSize = 12.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "+ Append",
                        color = colors.accent,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .clickable(enabled = !isPosting) {
                                caption = if (caption.isBlank()) {
                                    ocrSnippet
                                } else {
                                    "${caption.trim()}\n$ocrSnippet"
                                }.take(300)
                            }
                            .padding(horizontal = 6.dp, vertical = 4.dp),
                    )
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(colors.surfaceSubtle)
                    .border(BorderStroke(1.dp, colors.border), RoundedCornerShape(10.dp))
                    .padding(horizontal = 12.dp, vertical = 10.dp),
            ) {
                BasicTextField(
                    value = caption,
                    onValueChange = { caption = it.take(300) },
                    enabled = !isPosting,
                    singleLine = false,
                    maxLines = 3,
                    textStyle = MaterialTheme.typography.bodySmall.copy(color = colors.text, fontSize = 13.5.sp),
                    cursorBrush = SolidColor(colors.accent),
                    modifier = Modifier.fillMaxWidth(),
                    decorationBox = { inner ->
                        if (caption.isEmpty()) {
                            Text(
                                text = "Add a caption (optional)…",
                                color = colors.textMuted,
                                fontSize = 13.5.sp,
                            )
                        }
                        inner()
                    },
                )
            }

            val activeStatus = statusMessage ?: if (isAnalyzing) "Analyzing photo on-device…" else null
            if (!activeStatus.isNullOrBlank()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    CircularProgressIndicator(
                        color = colors.accent,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(15.dp),
                    )
                    Text(
                        text = activeStatus,
                        color = colors.textMuted,
                        fontSize = 12.5.sp,
                    )
                }
            }

            if (!effectiveError.isNullOrBlank()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(colors.bg)
                        .border(BorderStroke(1.dp, colors.error.copy(alpha = 0.6f)), RoundedCornerShape(8.dp))
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                ) {
                    Text(
                        text = effectiveError,
                        color = colors.error,
                        fontSize = 12.5.sp,
                        lineHeight = 17.sp,
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(enabled = !isPosting, onClick = onDismiss)
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                ) {
                    Text(
                        text = "Cancel",
                        color = colors.textMuted,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
                Button(
                    onClick = {
                        val uri = pickedUri ?: return@Button
                        hasSubmitted = true
                        onSubmit(uri, caption.trim())
                    },
                    enabled = canSubmit,
                    shape = RoundedCornerShape(10.dp),
                    elevation = ButtonDefaults.buttonElevation(0.dp, 0.dp, 0.dp, 0.dp, 0.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.accent,
                        contentColor = colors.accentFg,
                        disabledContainerColor = colors.surfaceSubtle,
                        disabledContentColor = colors.textMuted,
                    ),
                ) {
                    Text(
                        text = if (isPosting) "Posting…" else "Post",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }
    }
}
