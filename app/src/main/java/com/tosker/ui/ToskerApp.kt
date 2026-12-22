package com.tosker.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.tosker.update.UpdateInfo
import com.tosker.viewmodel.AuthState
import com.tosker.viewmodel.ToskerViewModel

@Composable
fun ToskerApp(
    viewModel: ToskerViewModel,
    onStravaLogin: () -> Unit,
    onSaveGymPlace: () -> Unit,
    onSignInClick: () -> Unit,
    onSignOutClick: () -> Unit,
    onStartVoice: () -> Unit,
    onScanDocument: () -> Unit,
    onUpdateClick: (UpdateInfo) -> Unit,
    onDismiss: () -> Unit
) {
    val uiState by viewModel.uiState.collectAsState()

    when (uiState.authState) {
        is AuthState.Loading -> LoadingDialog(onDismiss = onDismiss)

        is AuthState.LoggedOut -> LoginDialog(
            errorMessage = uiState.authError,
            onSignInClick = onSignInClick,
            onDismiss = onDismiss
        )

        is AuthState.LoggedIn -> ToskerDialog(
            uiState = uiState,
            onTaskListSelect = viewModel::selectTaskList,
            onInputModeChange = viewModel::setInputMode,
            onCalendarSelect = viewModel::selectCalendar,
            onEventAllDayChange = viewModel::setEventAllDay,
            onEventTimeChange = viewModel::setEventTime,
            onInvitePartnerChange = viewModel::setInvitePartner,
            partnerEmail = viewModel.partnerEmail(),
            onPartnerEmailSave = viewModel::savePartnerEmail,
            onTaskTextChange = viewModel::updateTaskText,
            onDateChange = viewModel::updateDate,
            onUpload = viewModel::uploadTask,
            onClearError = viewModel::clearError,
            onSignOut = onSignOutClick,
            onStartVoice = onStartVoice,
            onStartDocumentScan = viewModel::startDocumentScan,
            onPickDocumentImage = onScanDocument,
            onShowDocumentTextInput = viewModel::showDocumentTextInput,
            onAnalyzeDocumentText = viewModel::analyzeDocumentText,
            onUpdateClick = onUpdateClick,
            onConfigChange = viewModel::updateListConfig,
            onMoveList = viewModel::moveList,
            onOpenTodayTasks = viewModel::openTodayTasks,
            onOpenHabitGrid = { viewModel.openHabitGrid() },
            onToggleHabitMark = viewModel::toggleHabitMark,
            onChangeHabitMonth = viewModel::changeHabitMonth,
            onAddHabit = viewModel::addHabit,
            onDeleteHabit = viewModel::deleteHabit,
            onRenameHabit = viewModel::renameHabit,
            onApplyHabitOrder = viewModel::applyHabitOrder,
            onRefreshHabits = viewModel::refreshHabits,
            onCloseHabitGrid = viewModel::closeHabitGrid,
            onHabitListChange = viewModel::setHabitList,
            onJournalListChange = viewModel::setJournalList,
            onPickStravaPlace = viewModel::setStravaPlaceFromActivity,
            onClearStravaMessage = viewModel::clearStravaMessage,
            strava = StravaSettings(
                connected = uiState.stravaConnected,
                clientId = viewModel.stravaClientId(),
                clientSecret = viewModel.stravaClientSecret(),
                place = viewModel.stravaPlace(),
                radiusM = viewModel.stravaRadiusM(),
                fromHour = viewModel.stravaFromHour(),
                toHour = viewModel.stravaToHour(),
                taskTitle = viewModel.stravaTaskTitle(),
                targetListId = viewModel.stravaTargetList(),
                onSaveKeys = viewModel::saveStravaKeys,
                onLogin = { id, secret ->
                    if (viewModel.saveStravaKeys(id, secret, silent = true)) onStravaLogin()
                },
                onDisconnect = viewModel::disconnectStrava,
                onPickPlace = viewModel::loadStravaActivitiesForPlace,
                onSaveGymPlace = onSaveGymPlace,
                onMarkAtGym = viewModel::markAtGymNow,
                geofenceWarning = viewModel.geofenceWarning(),
                visitedToday = viewModel.stravaVisitedToday(),
                visitHoursToday = viewModel.stravaVisitHoursToday(),
                onSaveRule = viewModel::saveStravaRule,
                onCheckNow = { viewModel.checkStravaAndAddTask() }
            ),
            onSaveJournal = viewModel::saveJournal,
            loadJournalDraft = viewModel::loadJournalDraft,
            saveJournalDraft = viewModel::saveJournalDraft,
            onClearHabitMessage = viewModel::clearHabitMessage,
            onSyncNow = viewModel::syncSettings,
            onRunShortcut = viewModel::runShortcut,
            onSaveShortcut = viewModel::saveShortcut,
            onDeleteShortcut = viewModel::deleteShortcut,
            onToggleTodayTask = viewModel::toggleTodayTask,
            onMoveToTodayList = viewModel::moveSelectedToTodayList,
            onCloseTodayTasks = viewModel::closeTodayTasks,
            todayListTitle = viewModel.todayListTitle(),
            initialApiKey = viewModel.loadGeminiApiKey(),
            onApiKeySave = viewModel::saveGeminiApiKey,
            onReviewItemChange = viewModel::updateReviewItem,
            onShiftDocumentMonths = viewModel::shiftDocumentMonths,
            onDocumentTaskListChange = viewModel::setDocumentTaskList,
            onConfirmDocumentUpload = viewModel::confirmDocumentUpload,
            onDismissDocumentScan = viewModel::dismissDocumentScan,
            onDismiss = onDismiss
        )
    }
}
