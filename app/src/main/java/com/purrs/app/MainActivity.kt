package com.purrs.app

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.purrs.app.ui.components.UpdateDialog
import com.purrs.app.ui.screens.ChatScreen
import com.purrs.app.ui.screens.GateScreen
import com.purrs.app.ui.theme.PurrsTheme
import com.purrs.app.ui.viewmodel.PurrsViewModel

class MainActivity : ComponentActivity() {

    private val viewModel: PurrsViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setContent {
            val state by viewModel.uiState.collectAsStateWithLifecycle()
            val voicePlayback by viewModel.voicePlayback.collectAsStateWithLifecycle()

            LaunchedEffect(state.preferences.darkMode) {
                if (state.preferences.darkMode) {
                    enableEdgeToEdge(
                        statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
                        navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
                    )
                } else {
                    enableEdgeToEdge(
                        statusBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
                        navigationBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
                    )
                }
            }

            PurrsTheme(
                darkMode = state.preferences.darkMode,
                accent = state.preferences.accent,
            ) {
                if (!state.isAuthenticated) {
                    GateScreen(
                        state = state,
                        onSecretCodeChanged = viewModel::onSecretCodeChanged,
                        onSubmitSecretCode = viewModel::submitSecretCode,
                        onInitialChanged = viewModel::onInitialChanged,
                        onStayLoggedInChanged = viewModel::onStayLoggedInChanged,
                        onSubmitInitial = viewModel::submitInitial,
                        onBackToCode = viewModel::backToCodeStep,
                    )
                } else {
                    ChatScreen(
                        state = state,
                        voicePlayback = voicePlayback,
                        onDraftChanged = viewModel::onDraftTextChanged,
                        onSendText = viewModel::sendDraftMessage,
                        onAppendEmoji = viewModel::appendEmojiToDraft,
                        onSendEmojiSticker = viewModel::sendEmojiSticker,
                        onSendSavedSticker = viewModel::sendSavedSticker,
                        onDeleteSavedSticker = viewModel::deleteSavedSticker,
                        onImagePicked = viewModel::onImagePicked,
                        onClearPendingImage = viewModel::clearPendingImage,
                        onSendPendingPhoto = viewModel::sendPendingPhoto,
                        onOpenStickerStudio = viewModel::openStickerStudio,
                        onCloseStickerStudio = viewModel::closeStickerStudio,
                        onSendCustomStickerBytes = viewModel::sendCustomStickerBytes,
                        onSaveCustomMediaSticker = viewModel::saveCustomMediaSticker,
                        onOpenGifStudio = viewModel::openGifStudio,
                        onCloseGifStudio = viewModel::closeGifStudio,
                        onSendEncodedGifBytes = viewModel::sendEncodedGifBytes,
                        onStartVoiceRecord = viewModel::startVoiceRecording,
                        onCancelVoiceRecord = viewModel::cancelVoiceRecording,
                        onSendVoiceRecord = viewModel::sendVoiceRecording,
                        onToggleVoicePlayback = viewModel::toggleVoicePlayback,
                        onSeekVoicePlayback = viewModel::seekVoicePlayback,
                        onReplyTo = viewModel::setReplyTarget,
                        onClearReply = viewModel::clearReplyTarget,
                        onEditMessage = viewModel::startEditMessage,
                        onCancelEdit = viewModel::cancelEditMessage,
                        onUnsendMessage = viewModel::unsendMessage,
                        onToggleReaction = viewModel::toggleReaction,
                        onTogglePinMessage = viewModel::togglePinMessage,
                        onUnpinNote = viewModel::unpinNote,
                        onUpdateMood = viewModel::updateMyMood,
                        onSendPurr = viewModel::sendPurrNudge,
                        onLaunchGame = viewModel::launchGame,
                        onPlayTttCell = viewModel::playTttMove,
                        onResetTtt = viewModel::resetTttGame,
                        onPlayRpsChoice = viewModel::playRpsChoice,
                        onResetRps = viewModel::resetRpsGame,
                        onOpenLightbox = viewModel::openLightbox,
                        onCloseLightbox = viewModel::closeLightbox,
                        onSaveLightboxImage = viewModel::saveLightboxImageToGallery,
                        onRetryLoad = viewModel::retryOpenRoom,
                        onReconnectAndSync = viewModel::reconnectAndSync,
                        onCheckForUpdates = { viewModel.checkForUpdates(manual = true) },
                        onOpenUpdateDialog = viewModel::openUpdateDialog,
                        onSetDarkMode = viewModel::setDarkMode,
                        onSetAccent = viewModel::setAccent,
                        onSetCompactMode = viewModel::setCompactMode,
                        onLogout = viewModel::logout,
                        onPanicExit = viewModel::panicExit,
                        onShowToast = viewModel::showToast,
                        onShowErrorToast = viewModel::showErrorToast,
                    )
                }

                if (state.showUpdateDialog) {
                    UpdateDialog(
                        updateState = state.updateState,
                        onDismiss = viewModel::dismissUpdateDialog,
                        onStartDownload = viewModel::startUpdateDownload,
                        onInstallReadyApk = viewModel::installReadyUpdate,
                    )
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.onAppForegroundChanged(true)
    }

    override fun onPause() {
        super.onPause()
        viewModel.onAppForegroundChanged(false)
    }
}
