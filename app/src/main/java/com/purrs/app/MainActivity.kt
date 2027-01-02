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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.purrs.app.data.AppearanceActions
import com.purrs.app.data.CrashRecorder
import com.purrs.app.data.RoomSwitcherActions
import com.purrs.app.data.StorageMediaActions
import com.purrs.app.ui.components.CrashTraceDialog
import com.purrs.app.ui.components.UpdateDialog
import com.purrs.app.ui.screens.AuthScreen
import com.purrs.app.ui.screens.ChatScreen
import com.purrs.app.ui.screens.GateScreen
import com.purrs.app.ui.screens.PetFeedScreen
import com.purrs.app.ui.screens.RoomsListScreen
import com.purrs.app.ui.screens.WelcomeScreen
import com.purrs.app.ui.theme.PurrsTheme
import com.purrs.app.ui.viewmodel.PurrsViewModel

class MainActivity : ComponentActivity() {

    private val viewModel: PurrsViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        CrashRecorder.install(this)
        enableEdgeToEdge()

        setContent {
            val state by viewModel.uiState.collectAsStateWithLifecycle()
            val voicePlayback by viewModel.voicePlayback.collectAsStateWithLifecycle()
            var lastCrashTrace by remember {
                mutableStateOf(CrashRecorder.readLastCrashTrace(applicationContext))
            }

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
                experienceMode = state.preferences.effectiveMode,
                largeText = state.preferences.largeText,
            ) {
                if (!state.isAuthenticated) {
                    if (state.showWelcome) {
                        WelcomeScreen(
                            onContinue = viewModel::completeWelcome,
                        )
                    } else if (!state.isFeedSignedIn) {
                        AuthScreen(
                            state = state,
                            onCheckHandleAvailable = viewModel::checkFeedHandleAvailable,
                            onLogin = viewModel::loginFeedUser,
                            onRegister = viewModel::registerFeedUser,
                            onResetPin = viewModel::resetFeedPin,
                            onClearFeedback = viewModel::clearAuthFeedback,
                        )
                    } else if (state.showGateScreen) {
                        GateScreen(
                            state = state,
                            onSecretCodeChanged = viewModel::onSecretCodeChanged,
                            onDisplayNameChanged = viewModel::onDisplayNameChanged,
                            onStayLoggedInChanged = viewModel::onStayLoggedInChanged,
                            onSubmitGate = viewModel::submitGate,
                            onCancelJoinAnotherRoom = viewModel::cancelJoinAnotherRoom,
                        )
                    } else if (state.showPetFeedScreen) {
                        PetFeedScreen(
                            state = state,
                            onBack = viewModel::closePetFeed,
                            onRefreshFeed = viewModel::fetchFeedPosts,
                            onSubmitPost = viewModel::submitPetFeedPost,
                            onClearPostFeedback = viewModel::clearFeedPostFeedback,
                            onReactPost = viewModel::reactToFeedPost,
                            onReportPost = viewModel::reportFeedPost,
                            onDeletePost = viewModel::deleteFeedPost,
                        )
                    } else {
                        RoomsListScreen(
                            state = state,
                            onRefreshRooms = viewModel::fetchMyRooms,
                            onOpenSavedRoom = viewModel::switchToSavedRoom,
                            onUnlockSyncedRoom = viewModel::unlockMyRoom,
                            onClearUnlockRoomError = viewModel::clearUnlockMyRoomError,
                            onLeaveSyncedRoom = viewModel::leaveMyRoom,
                            onReportSyncedRoom = viewModel::reportSyncedRoom,
                            onBlockSyncedRoom = viewModel::blockSyncedRoom,
                            onUnblockUser = viewModel::unblockUser,
                            onOpenPetFeed = viewModel::openPetFeed,
                            onOpenByCode = viewModel::openGateScreenFromRooms,
                            onCreateGroup = viewModel::createGroupRoom,
                            onJoinGroup = viewModel::joinGroupRoom,
                            onCheckRoomCodeAvailable = viewModel::checkRoomCodeAvailable,
                            appearanceActions = AppearanceActions(
                                onSelectExperienceMode = viewModel::selectExperienceMode,
                                onSetDarkMode = viewModel::setDarkMode,
                                onSetAccent = viewModel::setAccent,
                                onSetCompactMode = viewModel::setCompactMode,
                                onSetLargeText = viewModel::setLargeText,
                            ),
                            storageActions = StorageMediaActions(
                                storageUsage = state.storageUsage,
                                onSetAutoSaveMedia = viewModel::setAutoSaveMedia,
                                onSetSaveVideosWifiOnly = viewModel::setSaveVideosWifiOnly,
                                onRefreshStorageUsage = { viewModel.refreshStorageUsage(forceRefresh = true) },
                            ),
                            onCheckForUpdates = { viewModel.checkForUpdates(manual = true) },
                            onSignOut = viewModel::signOutFeedAccount,
                        )
                    }
                } else {
                    ChatScreen(
                        state = state,
                        voicePlayback = voicePlayback,
                        onDraftChanged = viewModel::onDraftTextChanged,
                        onSendText = viewModel::sendDraftMessage,
                        onRetryFailedMessage = viewModel::retryFailedMessage,
                        onAppendEmoji = viewModel::appendEmojiToDraft,
                        onSendEmojiSticker = viewModel::sendEmojiSticker,
                        onSendSavedSticker = viewModel::sendSavedSticker,
                        onDeleteSavedSticker = viewModel::deleteSavedSticker,
                        onImagePicked = viewModel::onImagePicked,
                        onVideoPicked = viewModel::sendVideoAttachment,
                        onDocumentPicked = viewModel::sendDocumentAttachment,
                        onClearPendingImage = viewModel::clearPendingImage,
                        onSendPendingPhoto = viewModel::sendPendingPhoto,
                        onOpenStickerStudio = viewModel::openStickerStudio,
                        onCloseStickerStudio = viewModel::closeStickerStudio,
                        onSendCustomStickerBytes = viewModel::sendCustomStickerBytes,
                        onSaveCustomMediaSticker = viewModel::saveCustomMediaSticker,
                        onOpenGifStudio = viewModel::openGifStudio,
                        onCloseGifStudio = viewModel::closeGifStudio,
                        onSendEncodedGifBytes = viewModel::sendEncodedGifBytes,
                        onSendDoodleBytes = viewModel::sendDoodleBytes,
                        onResolveMediaFile = viewModel::resolveDecryptedMediaFile,
                        onPrepareDocumentForViewing = viewModel::prepareDocumentForViewing,
                        onSaveVideoToGallery = viewModel::saveVideoToGallery,
                        onSaveDocumentToDownloads = viewModel::saveDocumentToDownloads,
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
                        onUpdateNickname = viewModel::updateNickname,
                        onSendPurr = viewModel::sendPurrNudge,
                        onLaunchGame = viewModel::launchGame,
                        onPlayTttCell = viewModel::playTttMove,
                        onResetTtt = viewModel::resetTttGame,
                        onPlayRpsChoice = viewModel::playRpsChoice,
                        onResetRps = viewModel::resetRpsGame,
                        onPlayC4Column = viewModel::playC4Column,
                        onResetC4 = viewModel::resetC4Game,
                        onSubmitGmaAnswer = viewModel::submitGmaAnswer,
                        onNextGmaPrompt = viewModel::nextGmaPrompt,
                        onQueensSolved = viewModel::recordQueensSolved,
                        onNewQueensBoard = viewModel::newQueensBoard,
                        onSetHangmanWord = viewModel::setHangmanWord,
                        onGuessHangmanLetter = viewModel::guessHangmanLetter,
                        onNextHangmanRound = viewModel::nextHangmanRound,
                        onTangoSolved = viewModel::recordTangoSolved,
                        onNewTangoBoard = viewModel::newTangoBoard,
                        onOpenLightbox = viewModel::openLightbox,
                        onCloseLightbox = viewModel::closeLightbox,
                        onSaveLightboxImage = viewModel::saveLightboxImageToGallery,
                        onRetryLoad = viewModel::retryOpenRoom,
                        onReconnectAndSync = viewModel::reconnectAndSync,
                        onCheckForUpdates = { viewModel.checkForUpdates(manual = true) },
                        onOpenUpdateDialog = viewModel::openUpdateDialog,
                        appearanceActions = AppearanceActions(
                            onSelectExperienceMode = viewModel::selectExperienceMode,
                            onSetDarkMode = viewModel::setDarkMode,
                            onSetAccent = viewModel::setAccent,
                            onSetCompactMode = viewModel::setCompactMode,
                            onSetLargeText = viewModel::setLargeText,
                        ),
                        storageActions = StorageMediaActions(
                            storageUsage = state.storageUsage,
                            onSetAutoSaveMedia = viewModel::setAutoSaveMedia,
                            onSetSaveVideosWifiOnly = viewModel::setSaveVideosWifiOnly,
                            onRefreshStorageUsage = { viewModel.refreshStorageUsage(forceRefresh = true) },
                        ),
                        roomActions = RoomSwitcherActions(
                            onRefreshRoomUnread = viewModel::refreshOtherRoomsUnread,
                            onSwitchRoom = viewModel::switchToSavedRoom,
                            onJoinAnotherRoom = viewModel::openJoinAnotherRoom,
                            onCreateGroup = viewModel::createGroupRoom,
                            onJoinGroup = viewModel::joinGroupRoom,
                            onAddGroupMember = viewModel::addGroupMember,
                            onCheckRoomCodeAvailable = viewModel::checkRoomCodeAvailable,
                            onCheckHandleExists = viewModel::checkFeedHandleExists,
                            promotedAdminIds = state.groupCoAdminIds,
                            onPromoteGroupMember = viewModel::promoteGroupMember,
                            onDemoteGroupMember = viewModel::demoteGroupMember,
                            onBackToRoomsList = viewModel::backToRoomsList,
                            onReportRoom = viewModel::reportCurrentRoom,
                        ),
                        onRemoveGroupMember = viewModel::removeGroupMember,
                        onDeleteGroup = viewModel::deleteCurrentGroup,
                        onExitGroup = viewModel::exitCurrentGroup,
                        onSignOut = viewModel::signOutFeedAccount,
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

                val crashReport = lastCrashTrace
                if (!crashReport.isNullOrBlank()) {
                    CrashTraceDialog(
                        trace = crashReport,
                        onDismiss = {
                            CrashRecorder.clearLastCrashTrace(applicationContext)
                            lastCrashTrace = null
                        },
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

    override fun onStop() {
        super.onStop()
        viewModel.onAppForegroundChanged(false)
    }
}
