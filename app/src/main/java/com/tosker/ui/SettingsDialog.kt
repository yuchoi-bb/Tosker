package com.tosker.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Logout
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.tosker.settings.CategoryDefaults
import com.tosker.settings.ListConfig
import com.tosker.viewmodel.TaskListItem
import com.tosker.habit.HabitOrderSection
import com.tosker.viewmodel.UiState
import com.tosker.viewmodel.SyncState
import com.tosker.viewmodel.orderedTaskLists

/**
 * 설정 창. Google Tasks 목록별 버튼 이름/색상 설정과,
 * 문서 스캔 기능(Gemini API)에 사용할 Gemini API 키 설정을 제공한다.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsDialog(
    uiState: UiState,
    initialApiKey: String,
    onConfigChange: (id: String, label: String, colorHex: Long) -> Unit,
    onMoveList: (id: String, up: Boolean) -> Unit,
    onApiKeySave: (String) -> Unit,
    onSyncNow: () -> Unit,
    onHabitListChange: (String?) -> Unit,
    onJournalListChange: (String?) -> Unit,
    strava: StravaSettings,
    partnerEmail: String,
    onPartnerEmailSave: (String) -> Unit,
    onApplyHabitOrder: (titles: List<String>) -> Unit,

    onSignOut: () -> Unit,
    onDismiss: () -> Unit
) {
    var apiKey by remember { mutableStateOf(initialApiKey) }
    var apiKeyVisible by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("설정", style = MaterialTheme.typography.titleLarge) },
        text = {
            // 항목이 많아 창을 넘치므로 세로로 스크롤되게 한다.
            Column(
                verticalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier.verticalScroll(rememberScrollState())
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        "문서 스캔용 Gemini API 키",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.outline
                    )
                    OutlinedTextField(
                        value = apiKey,
                        onValueChange = {
                            apiKey = it
                            onApiKeySave(it)
                        },
                        label = { Text("AIza...") },
                        singleLine = true,
                        visualTransformation = if (apiKeyVisible) VisualTransformation.None
                                               else PasswordVisualTransformation(),
                        trailingIcon = {
                            IconButton(onClick = { apiKeyVisible = !apiKeyVisible }) {
                                Icon(
                                    if (apiKeyVisible) Icons.Default.VisibilityOff
                                    else Icons.Default.Visibility,
                                    contentDescription = "표시 전환"
                                )
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text(
                        "aistudio.google.com/apikey 에서 발급받은 키를 입력하면, 사진 문서를 분석해 " +
                            "일정을 자동으로 추출할 수 있어요. 키는 기기에 암호화되어 저장됩니다.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.outline
                    )
                }

                Divider()

                // 기기 간 설정 동기화 상태
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            "기기 간 설정 동기화",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.outline
                        )
                        TextButton(
                            onClick = onSyncNow,
                            enabled = uiState.syncState !is SyncState.Syncing
                        ) { Text("지금 동기화") }
                    }
                    when (val sync = uiState.syncState) {
                        is SyncState.Syncing -> Text(
                            "동기화 중...",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.outline
                        )
                        is SyncState.Synced -> Text(
                            "동기화됨 · ${
                                java.text.SimpleDateFormat("HH:mm", java.util.Locale.KOREA)
                                    .format(java.util.Date(sync.at))
                            }",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                        is SyncState.Error -> Text(
                            sync.message,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.error
                        )
                        else -> Text(
                            "단축버튼·버튼 설정이 Google 계정에 저장되어 다른 기기에서도 쓰입니다.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.outline
                        )
                    }
                }

                Divider()

                // 습관 격자에 쓸 목록 지정
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        "습관 목록",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.outline
                    )
                    Text(
                        "이 목록의 마감일 없는 할일이 습관이 되고, 완료 기록이 격자에 X로 표시됩니다. " +
                                "메인 화면에서 왼쪽→오른쪽으로 쓸어 넘기면 격자가 열립니다.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.outline
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        uiState.taskLists.chunked(2).forEach { pair ->
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                pair.forEach { list ->
                                    FilterChip(
                                        selected = uiState.habitListId == list.id,
                                        onClick = {
                                            onHabitListChange(
                                                if (uiState.habitListId == list.id) null else list.id
                                            )
                                        },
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

                Divider()

                HabitOrderSection(
                    habits = uiState.habits,
                    message = uiState.habitMessage,
                    onApply = onApplyHabitOrder
                )

                Divider()

                PartnerEmailSection(partnerEmail, onPartnerEmailSave)

                Divider()

                StravaSection(uiState = uiState, s = strava)

                Divider()

                // 한 줄 일기를 담을 목록
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        "일기 목록",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.outline
                    )
                    Text(
                        "습관 격자 아래에서 그날의 한 줄을 남길 수 있습니다. " +
                                "기록은 이 목록에 날짜별 할일로 저장됩니다.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.outline
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        uiState.taskLists.chunked(2).forEach { pair ->
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                pair.forEach { list ->
                                    FilterChip(
                                        selected = uiState.journalListId == list.id,
                                        onClick = {
                                            onJournalListChange(
                                                if (uiState.journalListId == list.id) null else list.id
                                            )
                                        },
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

                Divider()

                if (uiState.taskLists.isEmpty()) {
                    Text(
                        "목록을 불러오는 중이거나 목록이 없습니다.",
                        style = MaterialTheme.typography.bodyMedium
                    )
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            "버튼 이름·색상·순서 설정",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.outline
                        )
                        Text(
                            "▲▼ 로 버튼 순서를 바꿀 수 있습니다. 맨 위가 최좌측 버튼입니다.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.outline
                        )
                        val ordered = orderedTaskLists(uiState.taskLists, uiState.listConfigs)
                        // 바깥 창이 이미 세로 스크롤이라 LazyColumn 대신 Column을 쓴다.
                        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                            ordered.forEachIndexed { pos, entry ->
                                ListConfigRow(
                                    list = entry.item,
                                    position = pos,
                                    config = uiState.listConfigs[entry.item.id]
                                        ?: ListConfig(
                                            label = CategoryDefaults.defaultLabel(
                                                entry.apiIndex, entry.item.title
                                            ),
                                            colorHex = CategoryDefaults.defaultColor(entry.apiIndex)
                                        ),
                                    canMoveUp = pos > 0,
                                    canMoveDown = pos < ordered.lastIndex,
                                    onConfigChange = onConfigChange,
                                    onMoveList = onMoveList
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("닫기") }
        },
        dismissButton = {
            TextButton(onClick = onSignOut) {
                Icon(
                    Icons.Default.Logout,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.size(4.dp))
                Text("로그아웃")
            }
        }
    )
}

@Composable
private fun ListConfigRow(
    list: TaskListItem,
    position: Int,
    config: ListConfig,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onConfigChange: (id: String, label: String, colorHex: Long) -> Unit,
    onMoveList: (id: String, up: Boolean) -> Unit
) {
    var label by remember(list.id) { mutableStateOf(config.label) }

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        // 순서 번호 + 원본 Tasks 목록 이름 + 순서 이동 버튼
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "${position + 1}.",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.outline
            )
            Spacer(Modifier.size(6.dp))
            Text(
                text = list.title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                modifier = Modifier.weight(1f)
            )
            IconButton(
                onClick = { onMoveList(list.id, true) },
                enabled = canMoveUp,
                modifier = Modifier.size(32.dp)
            ) {
                Icon(
                    Icons.Default.KeyboardArrowUp,
                    contentDescription = "위로 이동",
                    modifier = Modifier.size(20.dp)
                )
            }
            IconButton(
                onClick = { onMoveList(list.id, false) },
                enabled = canMoveDown,
                modifier = Modifier.size(32.dp)
            ) {
                Icon(
                    Icons.Default.KeyboardArrowDown,
                    contentDescription = "아래로 이동",
                    modifier = Modifier.size(20.dp)
                )
            }
        }

        // 표시 이름 입력
        OutlinedTextField(
            value = label,
            onValueChange = {
                label = it
                onConfigChange(list.id, it, config.colorHex)
            },
            label = { Text("표시 이름") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )

        // 색상 선택 팔레트
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            CategoryDefaults.palette.forEach { colorHex ->
                val selected = colorHex == config.colorHex
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(Color(colorHex))
                        .border(
                            width = if (selected) 3.dp else 0.dp,
                            color = MaterialTheme.colorScheme.onSurface,
                            shape = CircleShape
                        )
                        .clickable {
                            onConfigChange(list.id, label, colorHex)
                        }
                ) {
                    if (selected) {
                        Icon(
                            Icons.Default.Check,
                            contentDescription = "선택됨",
                            tint = Color.White,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }

        Divider()
    }
}

/** 설정 화면이 Strava 연동에 쓰는 값과 동작을 한 덩어리로 넘긴다. */
data class StravaSettings(
    val connected: Boolean,
    val clientId: String,
    val clientSecret: String,
    val place: Pair<Double, Double>?,
    val radiusM: Int,
    val fromHour: Int,
    val toHour: Int,
    val taskTitle: String,
    val targetListId: String?,
    val onSaveKeys: (clientId: String, secret: String) -> Unit,
    val onLogin: (clientId: String, secret: String) -> Unit,
    val onDisconnect: () -> Unit,
    val onPickPlace: () -> Unit,
    val onSaveGymPlace: () -> Unit,
    val onMarkAtGym: () -> Unit,
    val geofenceWarning: String?,
    val visitedToday: Boolean,
    val visitHoursToday: List<Int>,
    val onSaveRule: (radiusM: Int, fromHour: Int, toHour: Int, title: String, listId: String?) -> Unit,
    val onCheckNow: () -> Unit
)

/**
 * Strava 활동 이력을 보고 조건에 맞으면 할 일을 자동으로 넣는 규칙 설정.
 * Strava에는 쓰지 않고 읽기만 한다.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun StravaSection(uiState: UiState, s: StravaSettings) {
    // 예전에 잘못 저장된 값(이메일 등)이 있으면 숫자만 남겨서 보여준다.
    var clientId by remember(s.clientId) { mutableStateOf(s.clientId.filter(Char::isDigit)) }
    var secret by remember(s.clientSecret) { mutableStateOf(s.clientSecret) }
    var radius by remember(s.radiusM) { mutableStateOf(s.radiusM.toString()) }
    var from by remember(s.fromHour) { mutableStateOf(s.fromHour.toString()) }
    var to by remember(s.toHour) { mutableStateOf(s.toHour.toString()) }
    var title by remember(s.taskTitle) { mutableStateOf(s.taskTitle) }
    var targetList by remember(s.targetListId) { mutableStateOf(s.targetListId) }

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            "Strava → 할일 자동 등록",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.outline
        )
        Text(
            "오늘 Strava 활동 중 정한 시간대에 기준 위치 근처에서 한 게 있으면 " +
                    "할 일을 자동으로 만듭니다. 트레드밀처럼 좌표가 없는 실내 활동은 " +
                    "폰이 그 시간대에 기준 위치에 있었는지로 판단합니다. " +
                    "Strava는 읽기만 하며, 하루에 한 번만 등록합니다.",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.outline
        )

        Text(
            "strava.com/settings/api 에서 '내 API 애플리케이션'을 만들고, " +
                    "Authorization Callback Domain 을 localhost 로 두세요. " +
                    "거기 나오는 클라이언트 ID(숫자)와 클라이언트 비밀을 아래에 넣습니다. " +
                    "이메일, Strava 비밀번호, 내 프로필 번호(athlete ID)가 아닙니다.",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.outline
        )
        OutlinedTextField(
            value = clientId,
            // 숫자만 받는다. 이메일을 넣으면 Strava가 client_id invalid를 돌려준다.
            onValueChange = { clientId = it.filter(Char::isDigit) },
            label = { Text("Strava Client ID (숫자)") },
            supportingText = { Text("예: 123456") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = secret,
            onValueChange = { secret = it },
            label = { Text("Strava Client Secret") },
            supportingText = { Text("영문·숫자 40자") },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            modifier = Modifier.fillMaxWidth()
        )
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            TextButton(onClick = { s.onSaveKeys(clientId, secret) }) { Text("키 저장") }
            if (s.connected) {
                TextButton(onClick = s.onDisconnect) {
                    Text("연결 끊기", color = MaterialTheme.colorScheme.error)
                }
            } else {
                // 눌렀을 때 지금 입력된 값을 먼저 저장한다.
                // 타이핑만 하고 "키 저장"을 안 눌러 옛 값으로 요청하는 일을 막는다.
                TextButton(onClick = { s.onLogin(clientId, secret) }) { Text("Strava 연결") }
            }
        }
        Text(
            when {
                s.connected -> "연결됨 (ID ${s.clientId})"
                s.clientId.isBlank() -> "연결 안 됨 - 저장된 Client ID 없음"
                else -> "연결 안 됨 (저장된 ID ${s.clientId})"
            },
            style = MaterialTheme.typography.labelSmall,
            color = if (s.connected) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.outline
        )

        // 기준 위치
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = s.place?.let { "기준 위치: %.5f, %.5f".format(it.first, it.second) }
                    ?: "기준 위치: 없음",
                style = MaterialTheme.typography.labelSmall
            )
            TextButton(onClick = s.onPickPlace, enabled = s.connected) {
                Text("활동에서 고르기")
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                "헬스장에 있을 때 눌러서 지금 자리를 기준으로 잡으세요.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.outline,
                modifier = Modifier.weight(1f)
            )
            TextButton(onClick = s.onSaveGymPlace) { Text("현재 위치로 저장") }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                "정시 확인이 놓쳤을 때, 헬스장에서 직접 눌러 두면 됩니다.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.outline,
                modifier = Modifier.weight(1f)
            )
            TextButton(onClick = s.onMarkAtGym) { Text("지금 여기 있음") }
        }
        s.geofenceWarning?.let { warning ->
            Text(
                warning,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.error
            )
        }
        if (s.visitedToday) {
            Text(
                if (s.visitHoursToday.isEmpty()) {
                    "오늘 기준 위치 방문이 확인됐습니다."
                } else {
                    "오늘 기준 위치에서 확인됨: " +
                            s.visitHoursToday.joinToString(", ") { hour -> "${hour}시" }
                },
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary
            )
        }
        Text(
            "${s.fromHour}시부터 ${s.toHour}시까지 정시마다 지금 위치를 확인해, " +
                    "기준 위치 반경 안이면 그날 헬스장에 있었던 것으로 적어 둡니다. " +
                    "실내라 Strava 기록에 좌표가 없어도 이걸로 판단합니다.",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.outline
        )

        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            OutlinedTextField(
                value = radius,
                onValueChange = { radius = it.filter(Char::isDigit) },
                label = { Text("반경(m)") },
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
            OutlinedTextField(
                value = from,
                onValueChange = { from = it.filter(Char::isDigit) },
                label = { Text("시작시") },
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
            OutlinedTextField(
                value = to,
                onValueChange = { to = it.filter(Char::isDigit) },
                label = { Text("끝시") },
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
        }

        OutlinedTextField(
            value = title,
            onValueChange = { title = it },
            label = { Text("만들 할 일 제목") },
            supportingText = { Text("{날짜} 는 12.02 처럼 바뀝니다") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )

        Text("등록할 목록", style = MaterialTheme.typography.labelSmall)
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            uiState.taskLists.chunked(2).forEach { pair ->
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    pair.forEach { list ->
                        FilterChip(
                            selected = targetList == list.id,
                            onClick = { targetList = if (targetList == list.id) null else list.id },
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

        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            TextButton(onClick = {
                s.onSaveRule(
                    radius.toIntOrNull() ?: 300,
                    from.toIntOrNull() ?: 10,
                    to.toIntOrNull() ?: 14,
                    title,
                    targetList
                )
            }) { Text("규칙 저장") }
            TextButton(onClick = s.onCheckNow, enabled = s.connected) { Text("지금 확인") }
        }
    }
}

/**
 * 일정을 함께 볼 사람(배우자 등)의 Google 계정 이메일.
 * 일정 모드에서 참석자로 초대할 때 쓴다.
 */
@Composable
private fun PartnerEmailSection(initialEmail: String, onSave: (String) -> Unit) {
    var email by remember(initialEmail) { mutableStateOf(initialEmail) }

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            "일정 함께 보기",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.outline
        )
        Text(
            "여기 적은 사람이 일정의 참석자로 들어갑니다. Google이 초대 메일을 보내고, " +
                    "상대가 수락하면 상대 캘린더에도 같은 일정이 생깁니다.",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.outline
        )
        OutlinedTextField(
            value = email,
            onValueChange = { email = it },
            label = { Text("상대 Google 계정 이메일") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
            modifier = Modifier.fillMaxWidth()
        )
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            TextButton(onClick = { onSave(email) }) { Text("저장") }
            if (initialEmail.isNotBlank()) {
                TextButton(onClick = {
                    email = ""
                    onSave("")
                }) { Text("지우기", color = MaterialTheme.colorScheme.error) }
            }
        }
    }
}
