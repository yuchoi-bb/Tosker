package com.tosker.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.ui.text.style.TextOverflow
import com.tosker.viewmodel.TaskListItem
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneOffset
import com.tosker.viewmodel.DocumentScanState
import com.tosker.viewmodel.ReviewableEvent
import com.tosker.viewmodel.UploadDestination
import java.time.format.DateTimeFormatter

/**
 * 사진 또는 붙여넣은 텍스트에서 추출한 일정을 검토하고, 캘린더/태스크 중 어디에
 * 올릴지 고른 뒤 업로드하는 화면. [DocumentScanState]에 따라 단계를 표시한다.
 */
@Composable
fun DocumentScanDialog(
    state: DocumentScanState,
    taskLists: List<TaskListItem>,
    onPickImage: () -> Unit,
    onShowTextInput: () -> Unit,
    onAnalyzeText: (String) -> Unit,
    onItemChange: (
        index: Int,
        included: Boolean?,
        destination: UploadDestination?,
        title: String?,
        date: LocalDate?
    ) -> Unit,
    onShiftMonths: (Long) -> Unit,
    onTaskListChange: (String?) -> Unit,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    if (state is DocumentScanState.Idle) return

    var documentText by remember(state is DocumentScanState.TextInput) { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("문서에서 일정 가져오기", style = MaterialTheme.typography.titleLarge) },
        text = {
            when (state) {
                is DocumentScanState.Choosing -> SourceChooser(
                    onPickImage = onPickImage,
                    onShowTextInput = onShowTextInput
                )
                is DocumentScanState.TextInput -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "문서에서 옮긴 텍스트를 붙여넣으면 날짜와 일정을 찾아드려요.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.outline
                    )
                    OutlinedTextField(
                        value = documentText,
                        onValueChange = { documentText = it },
                        label = { Text("예: 10월 9일(3시) 보강, 14일(3시) 보강") },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 140.dp, max = 280.dp)
                    )
                }
                is DocumentScanState.Analyzing -> ScanProgressRow("내용을 분석하고 있어요…")
                is DocumentScanState.Uploading -> ScanProgressRow("업로드하고 있어요…")
                is DocumentScanState.Done -> Text(
                    if (state.failCount == 0) "${state.successCount}개 일정을 등록했어요 ✓"
                    else "${state.successCount}개 성공, ${state.failCount}개 실패했어요."
                )
                is DocumentScanState.Error -> Text(
                    state.message,
                    color = MaterialTheme.colorScheme.error
                )
                is DocumentScanState.Review -> ReviewList(
                    items = state.items,
                    taskLists = taskLists,
                    selectedTaskListId = state.taskListId,
                    onItemChange = onItemChange,
                    onShiftMonths = onShiftMonths,
                    onTaskListChange = onTaskListChange
                )
                is DocumentScanState.Idle -> {}
            }
        },
        confirmButton = {
            when (state) {
                is DocumentScanState.Review -> Button(
                    onClick = onConfirm,
                    enabled = state.items.any { it.included }
                ) {
                    Text("업로드 (${state.items.count { it.included }}개)")
                }
                is DocumentScanState.TextInput -> Button(
                    onClick = { onAnalyzeText(documentText) },
                    enabled = documentText.isNotBlank()
                ) {
                    Text("분석")
                }
                else -> {}
            }
        },
        dismissButton = {
            if (state !is DocumentScanState.Uploading) {
                TextButton(onClick = onDismiss) {
                    Text(
                        when (state) {
                            is DocumentScanState.Review, is DocumentScanState.TextInput -> "취소"
                            else -> "닫기"
                        }
                    )
                }
            }
        }
    )
}

@Composable
private fun SourceChooser(onPickImage: () -> Unit, onShowTextInput: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            "학사일정표나 안내문에서 일정을 한 번에 가져옵니다.",
            style = MaterialTheme.typography.bodyMedium
        )
        FilledTonalButton(onClick = onPickImage, modifier = Modifier.fillMaxWidth()) {
            Text("📷  사진에서 가져오기")
        }
        FilledTonalButton(onClick = onShowTextInput, modifier = Modifier.fillMaxWidth()) {
            Text("📝  텍스트 붙여넣기")
        }
    }
}

@Composable
private fun ScanProgressRow(label: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
        Text(label)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ReviewList(
    items: List<ReviewableEvent>,
    taskLists: List<TaskListItem>,
    selectedTaskListId: String?,
    onItemChange: (
        index: Int,
        included: Boolean?,
        destination: UploadDestination?,
        title: String?,
        date: LocalDate?
    ) -> Unit,
    onShiftMonths: (Long) -> Unit,
    onTaskListChange: (String?) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        MonthShifter(items = items, onShiftMonths = onShiftMonths)

        // 태스크로 올릴 목록. 한 번 고르면 모든 항목에 똑같이 적용된다.
        TaskListPicker(
            taskLists = taskLists,
            selectedId = selectedTaskListId,
            onChange = onTaskListChange
        )

        Divider()

        LazyColumn(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.heightIn(max = 420.dp)
        ) {
            items(items.size) { index ->
                ReviewRow(
                    item = items[index],
                    onIncludedChange = { onItemChange(index, it, null, null, null) },
                    onDestinationChange = { onItemChange(index, null, it, null, null) },
                    onTitleChange = { onItemChange(index, null, null, it, null) },
                    onDateChange = { onItemChange(index, null, null, null, it) }
                )
            }
        }
    }
}

/** 날짜를 통째로 한 달씩 앞뒤로 미는 줄. 월이 잘못 읽혔을 때 한 번에 고친다. */
@Composable
private fun MonthShifter(items: List<ReviewableEvent>, onShiftMonths: (Long) -> Unit) {
    val dates = items.map { it.event.date }
    val first = dates.minOrNull()
    val last = dates.maxOrNull()

    val rangeLabel = when {
        first == null -> "-"
        YearMonth.from(first) == YearMonth.from(last) ->
            "${first.year}년 ${first.monthValue}월"
        else ->
            "${first.year}년 ${first.monthValue}월 ~ ${last!!.monthValue}월"
    }

    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            IconButton(onClick = { onShiftMonths(-1) }) {
                Icon(Icons.Default.ChevronLeft, contentDescription = "한 달 앞으로")
            }
            Text(
                rangeLabel,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold
            )
            IconButton(onClick = { onShiftMonths(1) }) {
                Icon(Icons.Default.ChevronRight, contentDescription = "한 달 뒤로")
            }
        }
        Text(
            "월이 잘못 잡혔으면 화살표로 전체를 옮기세요. 날짜 하나만 고치려면 그 줄의 날짜를 누르세요.",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.outline
        )
    }
}

/** 태스크로 올릴 목록 고르기 (하나만 고르면 전체에 적용) */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TaskListPicker(
    taskLists: List<TaskListItem>,
    selectedId: String?,
    onChange: (String?) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            "태스크로 올릴 목록",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.outline
        )
        taskLists.chunked(2).forEach { pair ->
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                pair.forEach { list ->
                    FilterChip(
                        selected = selectedId == list.id,
                        onClick = { onChange(list.id) },
                        label = {
                            Text(
                                list.title,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                style = MaterialTheme.typography.labelSmall
                            )
                        },
                        modifier = Modifier.weight(1f)
                    )
                }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

private val dateFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("M/d")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ReviewRow(
    item: ReviewableEvent,
    onIncludedChange: (Boolean) -> Unit,
    onDestinationChange: (UploadDestination) -> Unit,
    onTitleChange: (String) -> Unit,
    onDateChange: (LocalDate) -> Unit
) {
    var title by remember { mutableStateOf(item.event.title) }
    var showDatePicker by remember { mutableStateOf(false) }

    val dateLabel = buildString {
        append(item.event.date.format(dateFormatter))
        item.event.endDate?.let { append(" ~ ${it.format(dateFormatter)}") }
        item.event.time?.let { append(" $it") }
    }

    if (showDatePicker) {
        val pickerState = rememberDatePickerState(
            initialSelectedDateMillis = item.event.date
                .atStartOfDay(ZoneOffset.UTC)
                .toInstant()
                .toEpochMilli()
        )
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(onClick = {
                    pickerState.selectedDateMillis?.let { millis ->
                        onDateChange(
                            Instant.ofEpochMilli(millis).atOffset(ZoneOffset.UTC).toLocalDate()
                        )
                    }
                    showDatePicker = false
                }) { Text("확인") }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) { Text("취소") }
            }
        ) {
            DatePicker(state = pickerState)
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Checkbox(checked = item.included, onCheckedChange = onIncludedChange)
            Column(modifier = Modifier.weight(1f)) {
                OutlinedTextField(
                    value = title,
                    onValueChange = {
                        title = it
                        onTitleChange(it)
                    },
                    singleLine = true,
                    enabled = item.included,
                    modifier = Modifier.fillMaxWidth(),
                    textStyle = MaterialTheme.typography.bodyMedium
                )
                // 날짜를 누르면 그 줄만 따로 고친다.
                TextButton(
                    onClick = { showDatePicker = true },
                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp),
                    modifier = Modifier.heightIn(min = 24.dp)
                ) {
                    Text(
                        "$dateLabel  ✎",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }
        if (item.included) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                DestinationOption("캘린더", item.destination == UploadDestination.CALENDAR) {
                    onDestinationChange(UploadDestination.CALENDAR)
                }
                DestinationOption("태스크", item.destination == UploadDestination.TASK) {
                    onDestinationChange(UploadDestination.TASK)
                }
                DestinationOption("둘 다", item.destination == UploadDestination.BOTH) {
                    onDestinationChange(UploadDestination.BOTH)
                }
            }
        }
        Divider()
    }
}

@Composable
private fun DestinationOption(label: String, selected: Boolean, onClick: () -> Unit) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = {
            Text(
                label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal
            )
        }
    )
}
