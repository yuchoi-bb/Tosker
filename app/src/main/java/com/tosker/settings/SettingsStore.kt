package com.tosker.settings

import android.content.Context
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import org.json.JSONObject

/** 목록별 버튼 설정 (표시 이름 + 색상 ARGB + 버튼 표시 순서) */
data class ListConfig(
    val label: String,
    val colorHex: Long,
    /** 버튼이 표시될 순서. null이면 기본 순서(CategoryDefaults.defaultOrder)를 따른다. */
    val order: Int? = null
)

/**
 * Upload 아래 단축버튼 한 칸의 설정.
 * 누르면 [title] 할일이 선택된 날짜에 [listId] 목록으로 등록된다.
 * [markCompleted]가 true면 "한 일"로 완료 상태로, false면 "해야 할 일"로 등록한다.
 */
data class ShortcutConfig(
    val slot: Int,
    val title: String,
    val iconKey: String,
    val colorHex: Long,
    /** 등록할 목록. null이면 현재 선택된 목록을 쓴다. */
    val listId: String? = null,
    /** true = 한 일 기록(완료 상태), false = 해야 할 일 등록 */
    val markCompleted: Boolean = true
)

/** 기본 라벨/색상 팔레트. 설정되지 않은 목록에 적용됩니다. */
object CategoryDefaults {
    val palette = listOf(
        0xFFF4788AL, // 핑크
        0xFF9B97D3L, // 라벤더
        0xFF7BB8D4L, // 블루
        0xFFB5B0CCL, // 퍼플
        0xFFFF8C00L, // 주황
        0xFF4CAF50L, // 초록
        0xFF2196F3L, // 파랑
        0xFF9C27B0L  // 보라
    )

    private val defaultLabels = listOf("P", "W", "S", "R")

    /** "오늘 할 일" 성격의 목록은 기본으로 맨 앞(최좌측)에 배치한다. */
    private val todayKeywords = listOf("2day", "today", "투데이", "오늘")

    fun defaultLabel(index: Int, title: String): String {
        val clean = title.trim()
        // 기본 4개는 기존 P/W/S/R 라벨을 유지하고, 그 이후 목록은 제목을 그대로 쓴다.
        return defaultLabels.getOrNull(index)
            ?: clean.take(6).ifBlank { "?" }
    }

    fun defaultColor(index: Int): Long =
        palette[index % palette.size]

    /** "2day"처럼 오늘 할 일 전용 목록인지 판별 */
    fun isTodayList(title: String): Boolean {
        val clean = title.trim().lowercase()
        return todayKeywords.any { clean.contains(it) }
    }

    /**
     * 사용자가 순서를 지정하지 않았을 때의 기본 순서.
     * 오늘 할 일 목록(2day 등)은 -1을 반환해 항상 맨 앞에 오게 한다.
     */
    fun defaultOrder(index: Int, title: String): Int =
        if (isTodayList(title)) -1 else index
}

class SettingsStore(context: Context) {

    private val prefs =
        context.getSharedPreferences("tosker_settings", Context.MODE_PRIVATE)

    // API 키처럼 민감한 값은 별도의 암호화된 저장소에 보관한다.
    private val securePrefs by lazy {
        val masterKey = MasterKey.Builder(context)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        EncryptedSharedPreferences.create(
            context,
            "tosker_secure_settings",
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        )
    }

    /** 문서 스캔(Gemini API) 기능에 사용할 사용자 본인의 Gemini API 키 */
    fun loadGeminiApiKey(): String? =
        securePrefs.getString(KEY_GEMINI_API_KEY, null)?.takeIf { it.isNotBlank() }

    fun saveGeminiApiKey(apiKey: String) {
        securePrefs.edit().putString(KEY_GEMINI_API_KEY, apiKey.trim()).apply()
    }

    fun loadConfigs(): Map<String, ListConfig> {
        val raw = prefs.getString(KEY_CONFIGS, null) ?: return emptyMap()
        return runCatching {
            val obj = JSONObject(raw)
            buildMap {
                val keys = obj.keys()
                while (keys.hasNext()) {
                    val id = keys.next()
                    val o = obj.getJSONObject(id)
                    put(
                        id,
                        ListConfig(
                            label = o.getString("label"),
                            colorHex = o.getString("color").toLong(16),
                            order = if (o.has("order")) o.getInt("order") else null
                        )
                    )
                }
            }
        }.getOrDefault(emptyMap())
    }

    fun saveConfig(id: String, config: ListConfig) {
        saveConfigs(mapOf(id to config))
    }

    /** 여러 목록의 설정을 한 번에 저장한다(순서 변경 시 전체 재작성). */
    fun saveConfigs(configs: Map<String, ListConfig>) {
        val current = loadConfigs().toMutableMap()
        current.putAll(configs)
        val obj = JSONObject()
        current.forEach { (k, v) ->
            val entry = JSONObject()
                .put("label", v.label)
                .put("color", java.lang.Long.toHexString(v.colorHex))
            v.order?.let { entry.put("order", it) }
            obj.put(k, entry)
        }
        prefs.edit().putString(KEY_CONFIGS, obj.toString()).apply()
        touch()
    }

    /** 단축버튼 설정을 슬롯 번호(0~9) → 설정으로 반환 */
    fun loadShortcuts(): Map<Int, ShortcutConfig> {
        val raw = prefs.getString(KEY_SHORTCUTS, null) ?: return emptyMap()
        return runCatching {
            val obj = JSONObject(raw)
            buildMap {
                val keys = obj.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    val slot = key.toIntOrNull() ?: continue
                    val o = obj.getJSONObject(key)
                    put(
                        slot,
                        ShortcutConfig(
                            slot = slot,
                            title = o.getString("title"),
                            iconKey = o.getString("icon"),
                            colorHex = o.getString("color").toLong(16),
                            listId = o.optString("listId").takeIf { it.isNotBlank() },
                            // 이전 버전 설정에는 없던 값이라 기본은 "한 일 기록"
                            markCompleted = o.optBoolean("done", true)
                        )
                    )
                }
            }
        }.getOrDefault(emptyMap())
    }

    fun saveShortcut(config: ShortcutConfig) {
        val current = loadShortcuts().toMutableMap()
        current[config.slot] = config
        writeShortcuts(current)
    }

    fun deleteShortcut(slot: Int) {
        val current = loadShortcuts().toMutableMap()
        current.remove(slot)
        writeShortcuts(current)
    }

    private fun writeShortcuts(shortcuts: Map<Int, ShortcutConfig>) {
        val obj = JSONObject()
        shortcuts.forEach { (slot, v) ->
            val entry = JSONObject()
                .put("title", v.title)
                .put("icon", v.iconKey)
                .put("color", java.lang.Long.toHexString(v.colorHex))
                .put("done", v.markCompleted)
            v.listId?.let { entry.put("listId", it) }
            obj.put(slot.toString(), entry)
        }
        prefs.edit().putString(KEY_SHORTCUTS, obj.toString()).apply()
        touch()
    }

    /** 습관 격자에 쓸 Google Tasks 목록 id. 지정 전에는 null. */
    fun loadHabitListId(): String? =
        prefs.getString(KEY_HABIT_LIST, null)?.takeIf { it.isNotBlank() }

    fun saveHabitListId(listId: String?) {
        prefs.edit().apply {
            if (listId.isNullOrBlank()) remove(KEY_HABIT_LIST) else putString(KEY_HABIT_LIST, listId)
        }.apply()
        touch()
    }

    /** 한 줄 일기를 담을 Google Tasks 목록 id. 지정 전에는 null. */
    fun loadJournalListId(): String? =
        prefs.getString(KEY_JOURNAL_LIST, null)?.takeIf { it.isNotBlank() }

    fun saveJournalListId(listId: String?) {
        prefs.edit().apply {
            if (listId.isNullOrBlank()) remove(KEY_JOURNAL_LIST) else putString(KEY_JOURNAL_LIST, listId)
        }.apply()
        touch()
    }

    /** 저녁 알림 사용 여부 (기본 켜짐) */
    /** 일정을 함께 볼 사람(배우자 등)의 Google 계정 이메일 */
    fun loadPartnerEmail(): String? =
        prefs.getString(KEY_PARTNER_EMAIL, null)?.takeIf { it.isNotBlank() }

    fun savePartnerEmail(email: String?) {
        prefs.edit().apply {
            if (email.isNullOrBlank()) remove(KEY_PARTNER_EMAIL)
            else putString(KEY_PARTNER_EMAIL, email.trim())
        }.apply()
        touch()
    }

    /** 마지막으로 고른 캘린더 */
    fun loadCalendarId(): String? =
        prefs.getString(KEY_CALENDAR_ID, null)?.takeIf { it.isNotBlank() }

    fun saveCalendarId(id: String?) {
        prefs.edit().apply {
            if (id.isNullOrBlank()) remove(KEY_CALENDAR_ID) else putString(KEY_CALENDAR_ID, id)
        }.apply()
        touch()
    }

    fun loadReminderEnabled(): Boolean = prefs.getBoolean(KEY_REMINDER, true)

    fun saveReminderEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_REMINDER, enabled).apply()
        touch()
    }

    /**
     * 습관 격자를 기기에 저장해 둔다(목록+월 단위).
     * 다음에 열 때 통신을 기다리지 않고 바로 보여주기 위한 것이다.
     */
    fun loadHabitCache(listId: String, month: String): String? =
        prefs.getString(habitCacheKey(listId, month), null)

    fun saveHabitCache(listId: String, month: String, json: String) {
        prefs.edit().putString(habitCacheKey(listId, month), json).apply()
    }

    private fun habitCacheKey(listId: String, month: String) = "habit_cache2_${listId}_$month"

    // ── Strava → 할일 자동 등록 규칙 ──────────────────────────────

    /** Strava 앱의 Client ID (민감하지 않음) */
    fun loadStravaClientId(): String? =
        prefs.getString(KEY_STRAVA_CLIENT_ID, null)?.takeIf { it.isNotBlank() }

    fun saveStravaClientId(v: String) {
        prefs.edit().putString(KEY_STRAVA_CLIENT_ID, v.trim()).apply()
    }

    /** Client Secret / 갱신 토큰은 암호화된 저장소에 둔다. */
    fun loadStravaClientSecret(): String? =
        securePrefs.getString(KEY_STRAVA_SECRET, null)?.takeIf { it.isNotBlank() }

    fun saveStravaClientSecret(v: String) {
        securePrefs.edit().putString(KEY_STRAVA_SECRET, v.trim()).apply()
    }

    fun loadStravaRefreshToken(): String? =
        securePrefs.getString(KEY_STRAVA_REFRESH, null)?.takeIf { it.isNotBlank() }

    fun saveStravaRefreshToken(v: String?) {
        securePrefs.edit().apply {
            if (v.isNullOrBlank()) remove(KEY_STRAVA_REFRESH) else putString(KEY_STRAVA_REFRESH, v)
        }.apply()
    }

    /** 기준 위치. 설정 전에는 null */
    fun loadStravaPlace(): Pair<Double, Double>? {
        if (!prefs.contains(KEY_STRAVA_LAT)) return null
        val lat = prefs.getFloat(KEY_STRAVA_LAT, 0f).toDouble()
        val lng = prefs.getFloat(KEY_STRAVA_LNG, 0f).toDouble()
        return lat to lng
    }

    fun saveStravaPlace(lat: Double, lng: Double) {
        prefs.edit()
            .putFloat(KEY_STRAVA_LAT, lat.toFloat())
            .putFloat(KEY_STRAVA_LNG, lng.toFloat())
            .apply()
    }

    fun loadStravaRadiusM(): Int = prefs.getInt(KEY_STRAVA_RADIUS, 300)

    fun saveStravaRadiusM(v: Int) {
        prefs.edit().putInt(KEY_STRAVA_RADIUS, v.coerceIn(50, 5000)).apply()
    }

    /** 활동 시작 시각이 이 구간 안이어야 한다 (기본 10~14시) */
    fun loadStravaFromHour(): Int = prefs.getInt(KEY_STRAVA_FROM, 10)
    fun loadStravaToHour(): Int = prefs.getInt(KEY_STRAVA_TO, 14)

    fun saveStravaHours(from: Int, to: Int) {
        prefs.edit()
            .putInt(KEY_STRAVA_FROM, from.coerceIn(0, 23))
            .putInt(KEY_STRAVA_TO, to.coerceIn(0, 24))
            .apply()
    }

    /** 만들 할 일 제목. {날짜}는 MM.DD 로 바뀐다. */
    fun loadStravaTaskTitle(): String =
        prefs.getString(KEY_STRAVA_TITLE, null) ?: "{날짜} GHRP 점심 -30"

    fun saveStravaTaskTitle(v: String) {
        prefs.edit().putString(KEY_STRAVA_TITLE, v).apply()
    }

    /** 할 일을 넣을 목록 */
    fun loadStravaTargetList(): String? =
        prefs.getString(KEY_STRAVA_TARGET, null)?.takeIf { it.isNotBlank() }

    fun saveStravaTargetList(listId: String?) {
        prefs.edit().apply {
            if (listId.isNullOrBlank()) remove(KEY_STRAVA_TARGET) else putString(KEY_STRAVA_TARGET, listId)
        }.apply()
    }

    /** 지오펜스가 "오늘 그 장소에 들렀다"고 적어 두는 날짜 (yyyy-MM-dd) */
    /**
     * 한 줄 일기 임시 보관.
     * 저장을 누르지 않고 닫거나 앱이 꺼져도 적던 글이 날아가지 않게 한다.
     * 빈 문자열을 넣으면 지운다.
     */
    fun saveJournalDraft(date: String, text: String) {
        prefs.edit().apply {
            if (text.isBlank()) remove("journal_draft_$date") else putString("journal_draft_$date", text)
        }.apply()
    }

    fun loadJournalDraft(date: String): String? =
        prefs.getString("journal_draft_$date", null)?.takeIf { it.isNotBlank() }

    /**
     * 그날 헬스장에서 확인된 시각들.
     * 정시마다 위치를 확인해 범위 안이면 그 시각을 적어 둔다.
     * 예: 12,13
     */
    fun loadStravaVisitHours(date: String): List<Int> =
        prefs.getString("strava_visit_hours_${'$'}date", null)
            ?.split(",")
            ?.mapNotNull { it.trim().toIntOrNull() }
            ?.sorted()
            .orEmpty()

    fun addStravaVisitHour(date: String, hour: Int) {
        val hours = (loadStravaVisitHours(date) + hour).distinct().sorted()
        prefs.edit()
            .putString("strava_visit_hours_${'$'}date", hours.joinToString(","))
            .apply()
    }

    fun loadStravaVisitDate(): String? = prefs.getString(KEY_STRAVA_VISIT, null)

    fun saveStravaVisitDate(date: String) {
        prefs.edit().putString(KEY_STRAVA_VISIT, date).apply()
    }

    /** 같은 날 두 번 넣지 않도록 마지막으로 등록한 날짜를 남겨둔다. */
    fun loadStravaLastDate(): String? = prefs.getString(KEY_STRAVA_LAST_DATE, null)

    fun saveStravaLastDate(date: String) {
        prefs.edit().putString(KEY_STRAVA_LAST_DATE, date).apply()
    }

    /** 설정이 마지막으로 바뀐 시각(epoch millis). 동기화 충돌 해결에 쓴다. */
    fun loadUpdatedAt(): Long = prefs.getLong(KEY_UPDATED_AT, 0L)

    private fun touch() {
        prefs.edit().putLong(KEY_UPDATED_AT, System.currentTimeMillis()).apply()
    }

    /**
     * 동기화할 설정 전체를 JSON으로 내보낸다.
     * Gemini API 키는 민감 정보라 제외한다.
     */
    fun exportJson(): String {
        val listConfigs = JSONObject()
        loadConfigs().forEach { (id, v) ->
            val entry = JSONObject()
                .put("label", v.label)
                .put("color", java.lang.Long.toHexString(v.colorHex))
            v.order?.let { entry.put("order", it) }
            listConfigs.put(id, entry)
        }

        val shortcuts = JSONObject()
        loadShortcuts().forEach { (slot, v) ->
            val entry = JSONObject()
                .put("title", v.title)
                .put("icon", v.iconKey)
                .put("color", java.lang.Long.toHexString(v.colorHex))
                .put("done", v.markCompleted)
            v.listId?.let { entry.put("listId", it) }
            shortcuts.put(slot.toString(), entry)
        }

        return JSONObject()
            .put("version", 1)
            .put("updatedAt", loadUpdatedAt())
            .put("listConfigs", listConfigs)
            .put("shortcuts", shortcuts)
            .put("habitListId", loadHabitListId() ?: "")
            .put("journalListId", loadJournalListId() ?: "")
            .put("reminderEnabled", loadReminderEnabled())
            .put("partnerEmail", loadPartnerEmail() ?: "")
            .put("calendarId", loadCalendarId() ?: "")
            .toString()
    }

    /**
     * 내보낸 JSON을 이 기기에 그대로 적용한다.
     * 성공하면 true, 형식이 잘못되면 아무것도 바꾸지 않고 false.
     */
    fun importJson(json: String): Boolean = runCatching {
        val obj = JSONObject(json)
        val listConfigs = obj.optJSONObject("listConfigs") ?: JSONObject()
        val shortcuts = obj.optJSONObject("shortcuts") ?: JSONObject()
        val remoteUpdatedAt = obj.optLong("updatedAt", 0L)

        prefs.edit()
            .putString(KEY_CONFIGS, listConfigs.toString())
            .putString(KEY_SHORTCUTS, shortcuts.toString())
            .putLong(KEY_UPDATED_AT, remoteUpdatedAt)
            .apply()

        // 습관 목록 / 알림 설정도 함께 받아온다.
        obj.optString("habitListId").let { id ->
            prefs.edit().apply {
                if (id.isBlank()) remove(KEY_HABIT_LIST) else putString(KEY_HABIT_LIST, id)
            }.apply()
        }
        obj.optString("journalListId").let { id ->
            prefs.edit().apply {
                if (id.isBlank()) remove(KEY_JOURNAL_LIST) else putString(KEY_JOURNAL_LIST, id)
            }.apply()
        }
        if (obj.has("reminderEnabled")) {
            prefs.edit().putBoolean(KEY_REMINDER, obj.optBoolean("reminderEnabled", true)).apply()
        }
        // 일정 공유 상대와 마지막에 고른 캘린더도 기기 간에 맞춘다.
        if (obj.has("partnerEmail")) {
            obj.optString("partnerEmail").let { email ->
                prefs.edit().apply {
                    if (email.isBlank()) remove(KEY_PARTNER_EMAIL)
                    else putString(KEY_PARTNER_EMAIL, email)
                }.apply()
            }
        }
        if (obj.has("calendarId")) {
            obj.optString("calendarId").let { id ->
                prefs.edit().apply {
                    if (id.isBlank()) remove(KEY_CALENDAR_ID) else putString(KEY_CALENDAR_ID, id)
                }.apply()
            }
        }
        true
    }.getOrDefault(false)

    private companion object {
        const val KEY_CONFIGS = "list_configs"
        const val KEY_GEMINI_API_KEY = "gemini_api_key"
        const val KEY_SHORTCUTS = "shortcuts"
        const val KEY_UPDATED_AT = "settings_updated_at"
        const val KEY_HABIT_LIST = "habit_list_id"
        const val KEY_JOURNAL_LIST = "journal_list_id"
        const val KEY_STRAVA_CLIENT_ID = "strava_client_id"
        const val KEY_STRAVA_SECRET = "strava_client_secret"
        const val KEY_STRAVA_REFRESH = "strava_refresh_token"
        const val KEY_STRAVA_LAT = "strava_lat"
        const val KEY_STRAVA_LNG = "strava_lng"
        const val KEY_STRAVA_RADIUS = "strava_radius_m"
        const val KEY_STRAVA_FROM = "strava_from_hour"
        const val KEY_STRAVA_TO = "strava_to_hour"
        const val KEY_STRAVA_TITLE = "strava_task_title"
        const val KEY_STRAVA_TARGET = "strava_target_list"
        const val KEY_STRAVA_LAST_DATE = "strava_last_date"
        const val KEY_STRAVA_VISIT = "strava_visit_date"
        const val KEY_REMINDER = "reminder_enabled"
        const val KEY_PARTNER_EMAIL = "partner_email"
        const val KEY_CALENDAR_ID = "calendar_id"
    }
}
