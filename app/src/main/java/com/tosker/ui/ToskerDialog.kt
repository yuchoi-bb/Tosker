package com.tosker.ui

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.text.style.TextOverflow
import com.tosker.viewmodel.CalendarItem
import com.tosker.viewmodel.InputMode
import java.time.LocalTime
import com.tosker.habit.HabitGridDialog
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.GridOn
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.tosker.R
import com.tosker.settings.CategoryDefaults
import com.tosker.viewmodel.TaskListItem
import com.tosker.viewmodel.UiState
import com.tosker.viewmodel.UploadDestination
import com.tosker.viewmodel.UploadState
import com.tosker.viewmodel.orderedTaskLists
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

// 일(Sun)부터 시작하는 무지개 색상 요일 정의
private data class DayDef(val label: String, val dow: DayOfWeek, val color: Color)

private val days = listOf(
    DayDef("일", DayOfWeek.SUNDAY,    Color(0xFFFF5252)),
    DayDef("월", DayOfWeek.MONDAY,    Color(0xFFFF8C00)),
    DayDef("화", DayOfWeek.TUESDAY,   Color(0xFFFFD600)),
    DayDef("수", DayOfWeek.WEDNESDAY, Color(0xFF4CAF50)),
    DayDef("목", DayOfWeek.THURSDAY,  Color(0xFF2196F3)),
    DayDef("금", DayOfWeek.FRIDAY,    Color(0xFF3F51B5)),
    DayDef("토", DayOfWeek.SATURDAY,  Color(0xFF9C27B0))
)

// 오늘 기준으로 해당 요일의 가장 가까운 날짜 반환 (오늘 포함 ~ 6일 후)
private fun nextDateForDow(dow: DayOfWeek): LocalDate {
    val today = LocalDate.now()
    val daysUntil = ((dow.value - today.dayOfWeek.value + 7) % 7).toLong()
    return today.plusDays(daysUntil)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ToskerDialog(
    uiState: UiState,
    onTaskListSelect: (TaskListItem) -> Unit,
    onInputModeChange: (InputMode) -> Unit,
    onCalendarSelect: (String) -> Unit,
    onEventAllDayChange: (Boolean) -> Unit,
    onEventTimeChange: (java.time.LocalTime) -> Unit,
    onInvitePartnerChange: (Boolean) -> Unit,
    partnerEmail: String,
    onPartnerEmailSave: (String) -> Unit,
    onTaskTextChange: (String) -> Unit,
    onDateChange: (LocalDate) -> Unit,
    onUpload: () -> Unit,
    onClearError: () -> Unit,
    onSignOut: () -> Unit,
    onStartVoice: () -> Unit,
    onStartDocumentScan: () -> Unit,
    onPickDocumentImage: () -> Unit,
    onShowDocumentTextInput: () -> Unit,
    onAnalyzeDocumentText: (String) -> Unit,
    onUpdateClick: (com.tosker.update.UpdateInfo) -> Unit,
    onConfigChange: (id: String, label: String, colorHex: Long) -> Unit,
    onMoveList: (id: String, up: Boolean) -> Unit,
    onOpenTodayTasks: () -> Unit,
    onOpenHabitGrid: () -> Unit,
    onToggleHabitMark: (habitTitle: String, date: java.time.LocalDate) -> Unit,
    onChangeHabitMonth: (delta: Long) -> Unit,
    onAddHabit: (String) -> Unit,
    onDeleteHabit: (title: String, alsoRecords: Boolean) -> Unit,
    onRenameHabit: (oldTitle: String, newTitle: String) -> Unit,
    onApplyHabitOrder: (titles: List<String>) -> Unit,
    onRefreshHabits: () -> Unit,
    onCloseHabitGrid: () -> Unit,
    onHabitListChange: (String?) -> Unit,
    onJournalListChange: (String?) -> Unit,
    strava: StravaSettings,
    onPickStravaPlace: (com.tosker.viewmodel.StravaActivityRow) -> Unit,
    onClearStravaMessage: () -> Unit,
    onSaveJournal: (date: java.time.LocalDate, text: String) -> Unit,
    loadJournalDraft: (java.time.LocalDate) -> String?,
    saveJournalDraft: (java.time.LocalDate, String) -> Unit,
    onClearHabitMessage: () -> Unit,
    onSyncNow: () -> Unit,
    onRunShortcut: (slot: Int) -> Unit,
    onSaveShortcut: (slot: Int, title: String, iconKey: String, colorHex: Long, listId: String?, markCompleted: Boolean) -> Unit,
    onDeleteShortcut: (slot: Int) -> Unit,
    onToggleTodayTask: (taskId: String, listId: String) -> Unit,
    onMoveToTodayList: () -> Unit,
    onCloseTodayTasks: () -> Unit,
    todayListTitle: String?,
    initialApiKey: String,
    onApiKeySave: (String) -> Unit,
    onReviewItemChange: (
        index: Int,
        included: Boolean?,
        destination: UploadDestination?,
        title: String?,
        date: java.time.LocalDate?
    ) -> Unit,
    onShiftDocumentMonths: (Long) -> Unit,
    onDocumentTaskListChange: (String?) -> Unit,
    onConfirmDocumentUpload: () -> Unit,
    onDismissDocumentScan: () -> Unit,
    onDismiss: () -> Unit
) {
    val focusManager = LocalFocusManager.current
    var showDatePicker by remember { mutableStateOf(false) }
    var showSettings by remember { mutableStateOf(false) }
    // 편집 중인 단축버튼 슬롯 (null이면 편집 창 닫힘)
    var editingShortcutSlot by remember { mutableStateOf<Int?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        // 기본 창이 좁아 글자가 줄바꿈되므로 화면 폭을 거의 다 쓴다.
        modifier = Modifier.fillMaxWidth(0.97f),
        // 바깥 터치로는 닫지 않는다.
        // 이 창의 "닫기"는 곧 앱 종료(finish)라서, 설정창 같은 다른 창이
        // 위에 뜰 때 바깥 터치로 받아들여 앱이 그대로 꺼지는 일이 있었다.
        // 닫을 때는 오른쪽 위 ✕ 를 쓰거나 뒤로 가기를 누른다.
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnClickOutside = false
        ),
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Tosker", style = MaterialTheme.typography.titleLarge)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    // 습관 격자 버튼 - 좌→우 스와이프와 같은 기능
                    IconButton(
                        onClick = onOpenHabitGrid,
                        modifier = Modifier.size(38.dp)
                    ) {
                        Icon(
                            Icons.Default.GridOn,
                            contentDescription = "습관 기록",
                            tint = MaterialTheme.colorScheme.outline
                        )
                    }
                    // 문서 스캔 버튼 - 사진/텍스트 속 날짜·일정을 캘린더·태스크로 가져오기
                    IconButton(
                        onClick = onStartDocumentScan,
                        modifier = Modifier.size(38.dp)
                    ) {
                        Icon(
                            Icons.Default.DocumentScanner,
                            contentDescription = "문서로 일정 추가",
                            tint = MaterialTheme.colorScheme.outline
                        )
                    }
                    // 설정 버튼 - 클릭 시 새 설정 창 열림
                    IconButton(
                        onClick = {
                            onRefreshHabits()
                            showSettings = true
                        },
                        modifier = Modifier.size(38.dp)
                    ) {
                        Icon(
                            Icons.Default.Settings,
                            contentDescription = "설정",
                            tint = MaterialTheme.colorScheme.outline
                        )
                    }
                    // 닫기 버튼 (최우측)
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.size(38.dp)
                    ) {
                        Icon(
                            Icons.Default.Close,
                            contentDescription = "닫기",
                            tint = MaterialTheme.colorScheme.outline
                        )
                    }
                }
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    // 빠르게 두 번 탭(더블 탭) 시 음성 입력 실행
                    .pointerInput(Unit) {
                        detectTapGestures(
                            onDoubleTap = {
                                focusManager.clearFocus()
                                onStartVoice()
                            }
                        )
                    }
                    // 아래로 스와이프(제스처) 시 음성 입력 실행
                    .pointerInput(Unit) {
                        var totalDrag = 0f
                        detectVerticalDragGestures(
                            onDragStart = { totalDrag = 0f },
                            onDragEnd = {
                                if (totalDrag > 80f) {
                                    focusManager.clearFocus()
                                    onStartVoice()
                                }
                            }
                        ) { _, dragAmount ->
                            if (dragAmount > 0) totalDrag += dragAmount
                        }
                    }
                    // 우→좌 스와이프 시 "오늘 할일" 화면 열기
                    .pointerInput(Unit) {
                        var totalDrag = 0f
                        detectHorizontalDragGestures(
                            onDragStart = { totalDrag = 0f },
                            onDragEnd = {
                                focusManager.clearFocus()
                                when {
                                    // 우→좌: 오늘 할일
                                    totalDrag < -80f -> onOpenTodayTasks()
                                    // 좌→우: 습관 격자
                                    totalDrag > 80f -> onOpenHabitGrid()
                                }
                            }
                        ) { _, dragAmount ->
                            totalDrag += dragAmount
                        }
                    },
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // 업데이트 알림 배너 - 최신 릴리즈가 있으면 표시
                uiState.updateInfo?.let { info ->
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer,
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    "새 버전 ${info.tagName} 사용 가능",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                                Text(
                                    "탭하여 업데이트",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            }
                            FilledTonalButton(onClick = { onUpdateClick(info) }) {
                                Icon(
                                    Icons.Default.SystemUpdate,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.size(4.dp))
                                Text("업데이트")
                            }
                        }
                    }
                }

                // 일정 모드에서는 같은 자리에 캘린더(G개인, 가족 등)를 보여준다.
                if (uiState.inputMode == InputMode.EVENT) {
                    CalendarCircleRow(
                        calendars = uiState.calendars,
                        selectedId = uiState.selectedCalendarId,
                        errorMessage = uiState.calendarError,
                        onSelect = onCalendarSelect
                    )
                } else {
                // 카테고리 동그라미 버튼 - 실제 Tasks 목록 + 사용자 설정(이름/색상/순서)
                // 습관 목록은 평소 할일을 넣는 곳이 아니라 버튼 줄에서 숨긴다.
                val orderedLists = orderedTaskLists(uiState.taskLists, uiState.listConfigs)
                    .filter {
                        it.item.id != uiState.habitListId && it.item.id != uiState.journalListId
                    }
                // 목록이 많아지면 한 줄에 들어가도록 원 크기를 줄인다.
                val circleSize = when {
                    orderedLists.size >= 6 -> 40.dp
                    orderedLists.size == 5 -> 44.dp
                    else -> 52.dp
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    orderedLists.forEach { entry ->
                        val taskList = entry.item
                        val config = uiState.listConfigs[taskList.id]
                        val label = config?.label
                            ?: CategoryDefaults.defaultLabel(entry.apiIndex, taskList.title)
                        val color = Color(
                            config?.colorHex ?: CategoryDefaults.defaultColor(entry.apiIndex)
                        )
                        val isSelected = uiState.selectedTaskList?.id == taskList.id

                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier
                                .clip(CircleShape)
                                .clickable { onTaskListSelect(taskList) }
                                .padding(2.dp)
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(circleSize)
                                    .clip(CircleShape)
                                    .background(
                                        if (isSelected) color else color.copy(alpha = 0.18f)
                                    )
                            ) {
                                Text(
                                    text = label.take(2),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = if (isSelected) Color.White else color
                                )
                            }
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                maxLines = 1,
                                color = if (isSelected) color
                                        else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f)
                            )
                        }
                    }
                }
                }

                // 할 일 텍스트 입력 + 음성 버튼
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    OutlinedTextField(
                        value = uiState.taskText,
                        onValueChange = onTaskTextChange,
                        label = { Text(stringResource(R.string.task_hint)) },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = {
                            focusManager.clearFocus()
                            onUpload()
                        }),
                        enabled = uiState.uploadState !is UploadState.Loading
                    )
                    IconButton(
                        onClick = {
                            focusManager.clearFocus()
                            onStartVoice()
                        },
                        enabled = uiState.uploadState !is UploadState.Loading
                    ) {
                        Icon(
                            Icons.Default.Mic,
                            contentDescription = "음성 입력",
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                }

                // 요일 선택 무지개 동그라미 (날짜 위)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    days.forEach { day ->
                        val isSelected = uiState.selectedDate.dayOfWeek == day.dow
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(
                                    if (isSelected) day.color else day.color.copy(alpha = 0.15f)
                                )
                                .clickable {
                                    onDateChange(nextDateForDow(day.dow))
                                }
                        ) {
                            Text(
                                text = day.label,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                color = if (isSelected) Color.White
                                        else day.color
                            )
                        }
                    }
                }

                // 할일/일정 전환 + 날짜 + 날짜 고르기
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ModeToggle(mode = uiState.inputMode, onChange = onInputModeChange)
                    Text(
                        text = uiState.selectedDate.format(DateTimeFormatter.ofPattern("M월 d일")),
                        style = MaterialTheme.typography.bodyLarge
                    )
                    IconButton(onClick = { showDatePicker = true }) {
                        Icon(
                            Icons.Default.CalendarMonth,
                            contentDescription = "날짜 선택",
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                }

                // 일정 모드에서만: 시각과 참석자
                if (uiState.inputMode == InputMode.EVENT) {
                    EventOptionsRow(
                        allDay = uiState.eventAllDay,
                        time = uiState.eventTime,
                        invitePartner = uiState.invitePartner,
                        partnerEmail = partnerEmail,
                        onAllDayChange = onEventAllDayChange,
                        onTimeChange = onEventTimeChange,
                        onInviteChange = onInvitePartnerChange,
                        onOpenSettings = { showSettings = true }
                    )
                }

                // 업로드 상태 메시지
                when (val state = uiState.uploadState) {
                    is UploadState.Success -> Text(
                        text = stringResource(R.string.upload_success),
                        color = MaterialTheme.colorScheme.primary,
                        style = MaterialTheme.typography.bodySmall
                    )
                    is UploadState.Error -> Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = state.message,
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = onClearError) { Text("닫기") }
                    }
                    else -> {}
                }
            }
        },
        confirmButton = {
            Column(modifier = Modifier.fillMaxWidth()) {
                Button(
                    onClick = {
                        focusManager.clearFocus()
                        onUpload()
                    },
                    enabled = uiState.taskText.isNotBlank()
                            // 할일은 목록이, 일정은 캘린더가 골라져 있어야 한다.
                            && if (uiState.inputMode == InputMode.EVENT) {
                                uiState.selectedCalendarId != null
                            } else {
                                uiState.selectedTaskList != null
                            }
                            && uiState.uploadState !is UploadState.Loading,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    if (uiState.uploadState is UploadState.Loading) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                    } else {
                        Text(
                            if (uiState.inputMode == InputMode.EVENT) "일정 등록"
                            else stringResource(R.string.upload)
                        )
                    }
                }

                Spacer(Modifier.size(10.dp))

                // 단축버튼 2행 × 5열 - 누르면 선택된 날짜에 완료 상태로 등록
                ShortcutGrid(
                    shortcuts = uiState.shortcuts,
                    enabled = uiState.uploadState !is UploadState.Loading,
                    onRun = onRunShortcut,
                    onEdit = { editingShortcutSlot = it }
                )
            }
        },
        dismissButton = null
    )

    // 단축버튼 등록/수정 창
    editingShortcutSlot?.let { slot ->
        ShortcutEditDialog(
            slot = slot,
            existing = uiState.shortcuts[slot],
            taskLists = uiState.taskLists,
            defaultListId = uiState.shortcuts[slot]?.listId
                ?: uiState.selectedTaskList?.id,
            onSave = { title, iconKey, colorHex, listId, markCompleted ->
                onSaveShortcut(slot, title, iconKey, colorHex, listId, markCompleted)
                editingShortcutSlot = null
            },
            onDelete = {
                onDeleteShortcut(slot)
                editingShortcutSlot = null
            },
            onDismiss = { editingShortcutSlot = null }
        )
    }

    // Strava 활동에서 기준 위치 고르기 / 결과 알림
    when (val st = uiState.stravaState) {
        is com.tosker.viewmodel.StravaState.PickPlace -> AlertDialog(
            onDismissRequest = onClearStravaMessage,
            title = { Text("기준 위치 고르기") },
            text = {
                Column {
                    Text(
                        "이 활동이 시작된 지점을 기준 위치로 씁니다.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.outline
                    )
                    Spacer(Modifier.size(8.dp))
                    Column(
                        modifier = Modifier
                            .heightIn(max = 360.dp)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        st.activities.forEach { row ->
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onPickStravaPlace(row) }
                                    .padding(vertical = 6.dp)
                            ) {
                                Text(row.name, style = MaterialTheme.typography.bodyMedium)
                                Text(
                                    row.startLocal.format(
                                        DateTimeFormatter.ofPattern("M/d HH:mm")
                                    ),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.outline
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = onClearStravaMessage) { Text("닫기") }
            }
        )

        is com.tosker.viewmodel.StravaState.Message -> AlertDialog(
            onDismissRequest = onClearStravaMessage,
            title = { Text("Strava") },
            text = {
                Text(
                    st.text,
                    color = if (st.isError) MaterialTheme.colorScheme.error
                            else MaterialTheme.colorScheme.onSurface
                )
            },
            confirmButton = {
                TextButton(onClick = onClearStravaMessage) { Text("확인") }
            }
        )

        else -> {}
    }

    // 습관 격자 화면 (좌→우 스와이프)
    HabitGridDialog(
        state = uiState.habitGridState,
        journalEnabled = !uiState.journalListId.isNullOrBlank(),
        onSaveJournal = onSaveJournal,
        loadJournalDraft = loadJournalDraft,
        saveJournalDraft = saveJournalDraft,
        message = uiState.habitMessage,
        onClearMessage = onClearHabitMessage,
        onToggle = onToggleHabitMark,
        onChangeMonth = onChangeHabitMonth,
        onAddHabit = onAddHabit,
        onDeleteHabit = onDeleteHabit,
        onRenameHabit = onRenameHabit,
        onDismiss = onCloseHabitGrid
    )

    // 오늘 할일 화면 (우→좌 스와이프)
    TodayTasksDialog(
        state = uiState.todayTasksState,
        todayListTitle = todayListTitle,
        onToggle = onToggleTodayTask,
        onMove = onMoveToTodayList,
        onDismiss = onCloseTodayTasks
    )

    // 설정 창
    if (showSettings) {
        SettingsDialog(
            uiState = uiState,
            initialApiKey = initialApiKey,
            onConfigChange = onConfigChange,
            onMoveList = onMoveList,
            onApiKeySave = onApiKeySave,
            onSyncNow = onSyncNow,
            onHabitListChange = onHabitListChange,
            onJournalListChange = onJournalListChange,
            strava = strava,
            partnerEmail = partnerEmail,
            onPartnerEmailSave = onPartnerEmailSave,
            onApplyHabitOrder = onApplyHabitOrder,
            onSignOut = {
                showSettings = false
                onSignOut()
            },
            onDismiss = { showSettings = false }
        )
    }

    // 문서 스캔(사진·텍스트 → 캘린더/태스크) 창
    DocumentScanDialog(
        state = uiState.documentScanState,
        taskLists = uiState.taskLists,
        onPickImage = onPickDocumentImage,
        onShowTextInput = onShowDocumentTextInput,
        onAnalyzeText = onAnalyzeDocumentText,
        onItemChange = onReviewItemChange,
        onShiftMonths = onShiftDocumentMonths,
        onTaskListChange = onDocumentTaskListChange,
        onConfirm = onConfirmDocumentUpload,
        onDismiss = onDismissDocumentScan
    )

    // 날짜 선택 다이얼로그
    if (showDatePicker) {
        val datePickerState = rememberDatePickerState(
            initialSelectedDateMillis = uiState.selectedDate
                .atStartOfDay(ZoneOffset.UTC)
                .toInstant()
                .toEpochMilli()
        )
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(onClick = {
                    datePickerState.selectedDateMillis?.let { millis ->
                        val date = Instant.ofEpochMilli(millis)
                            .atOffset(ZoneOffset.UTC)
                            .toLocalDate()
                        onDateChange(date)
                    }
                    showDatePicker = false
                }) { Text("확인") }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) { Text("취소") }
            }
        ) {
            DatePicker(state = datePickerState)
        }
    }
}

/** 할일로 넣을지, 캘린더 일정으로 넣을지 고르는 작은 전환 */
@Composable
private fun ModeToggle(mode: InputMode, onChange: (InputMode) -> Unit) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
            .padding(2.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        ModeToggleItem("할일", mode == InputMode.TASK) { onChange(InputMode.TASK) }
        ModeToggleItem("일정", mode == InputMode.EVENT) { onChange(InputMode.EVENT) }
    }
}

@Composable
private fun ModeToggleItem(label: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(
                if (selected) MaterialTheme.colorScheme.primary else Color.Transparent
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 5.dp)
    ) {
        Text(
            label,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
            color = if (selected) MaterialTheme.colorScheme.onPrimary
                    else MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

/** 일정 모드의 동그라미 줄: 쓸 수 있는 캘린더(G개인, 가족 등) */
@Composable
private fun CalendarCircleRow(
    calendars: List<CalendarItem>,
    selectedId: String?,
    errorMessage: String?,
    onSelect: (String) -> Unit
) {
    if (calendars.isEmpty()) {
        Text(
            errorMessage ?: "캘린더를 불러오는 중입니다…",
            style = MaterialTheme.typography.labelSmall,
            color = if (errorMessage != null) MaterialTheme.colorScheme.error
                    else MaterialTheme.colorScheme.outline
        )
        return
    }

    val circleSize = if (calendars.size >= 5) 40.dp else 52.dp
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceEvenly
    ) {
        calendars.forEach { calendar ->
            // 캘린더에 정해 둔 색을 그대로 쓴다. 없으면 기본 강조색.
            val color = calendar.colorHex
                ?.let { hex -> runCatching { Color(android.graphics.Color.parseColor(hex)) }.getOrNull() }
                ?: MaterialTheme.colorScheme.primary
            val selected = calendar.id == selectedId

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier
                    .clip(CircleShape)
                    .clickable { onSelect(calendar.id) }
                    .padding(2.dp)
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(circleSize)
                        .clip(CircleShape)
                        .background(if (selected) color else color.copy(alpha = 0.18f))
                ) {
                    Icon(
                        Icons.Default.CalendarMonth,
                        contentDescription = null,
                        tint = if (selected) Color.White else color,
                        modifier = Modifier.size(circleSize * 0.45f)
                    )
                }
                Text(
                    text = calendar.title,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = if (selected) color
                            else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f)
                )
            }
        }
    }
}

/** 일정 모드에서만 보이는 줄: 종일/시각과 참석자 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EventOptionsRow(
    allDay: Boolean,
    time: LocalTime,
    invitePartner: Boolean,
    partnerEmail: String,
    onAllDayChange: (Boolean) -> Unit,
    onTimeChange: (LocalTime) -> Unit,
    onInviteChange: (Boolean) -> Unit,
    onOpenSettings: () -> Unit
) {
    var showTimePicker by remember { mutableStateOf(false) }

    if (showTimePicker) {
        val timeState = rememberTimePickerState(
            initialHour = time.hour,
            initialMinute = time.minute,
            is24Hour = true
        )
        AlertDialog(
            onDismissRequest = { showTimePicker = false },
            confirmButton = {
                TextButton(onClick = {
                    onTimeChange(LocalTime.of(timeState.hour, timeState.minute))
                    showTimePicker = false
                }) { Text("확인") }
            },
            dismissButton = {
                TextButton(onClick = { showTimePicker = false }) { Text("취소") }
            },
            text = { TimePicker(state = timeState) }
        )
    }

    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            FilterChip(
                selected = allDay,
                onClick = { onAllDayChange(true) },
                label = { Text("종일", style = MaterialTheme.typography.labelMedium) }
            )
            FilterChip(
                selected = !allDay,
                onClick = { showTimePicker = true },
                label = {
                    Text(
                        if (allDay) "시각 지정"
                        else "%02d:%02d ~ %02d:00".format(
                            time.hour, time.minute, (time.hour + 1) % 24
                        ),
                        style = MaterialTheme.typography.labelMedium
                    )
                }
            )
        }

        if (partnerEmail.isBlank()) {
            TextButton(
                onClick = onOpenSettings,
                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp)
            ) {
                Text(
                    "설정에서 함께 볼 사람의 이메일을 넣으면 참석자로 초대할 수 있어요.",
                    style = MaterialTheme.typography.labelSmall
                )
            }
        } else {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable { onInviteChange(!invitePartner) }
                    .padding(end = 8.dp)
            ) {
                Checkbox(checked = invitePartner, onCheckedChange = onInviteChange)
                Text(
                    "$partnerEmail 초대",
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
