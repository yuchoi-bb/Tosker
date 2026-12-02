package com.tosker.strava

import org.json.JSONArray
import org.json.JSONObject
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

/** Strava 활동 하나에서 우리가 쓰는 정보만 추린 것 */
data class StravaActivity(
    val id: Long,
    val name: String,
    /** 활동이 시작된 현지 시각 */
    val startLocal: LocalDateTime,
    val latitude: Double?,
    val longitude: Double?
)

/** 토큰 한 쌍 */
data class StravaTokens(
    val accessToken: String,
    val refreshToken: String,
    /** 만료 시각 (epoch 초) */
    val expiresAt: Long
)

/**
 * Strava REST 연동. 활동 이력을 읽기만 한다(activity:read_all).
 * Strava에 무언가를 쓰지 않으므로 쓰기 권한은 요청하지 않는다.
 */
object StravaClient {

    const val AUTH_SCOPE = "activity:read_all"

    /** Strava 앱 설정의 Authorization Callback Domain 을 localhost 로 둔다. */
    const val REDIRECT_URI = "http://localhost/tosker/strava"

    private const val TOKEN_URL = "https://www.strava.com/oauth/token"
    private const val ACTIVITIES_URL = "https://www.strava.com/api/v3/athlete/activities"

    /** 브라우저로 열 로그인 주소 */
    fun authorizeUrl(clientId: String): String {
        val redirect = URLEncoder.encode(REDIRECT_URI, "UTF-8")
        val scope = URLEncoder.encode(AUTH_SCOPE, "UTF-8")
        return "https://www.strava.com/oauth/authorize" +
                "?client_id=$clientId" +
                "&redirect_uri=$redirect" +
                "&response_type=code" +
                "&approval_prompt=auto" +
                "&scope=$scope"
    }

    /** 로그인 후 받은 code 를 토큰으로 바꾼다. */
    fun exchangeCode(clientId: String, clientSecret: String, code: String): StravaTokens =
        postToken(
            "client_id=${enc(clientId)}" +
                    "&client_secret=${enc(clientSecret)}" +
                    "&code=${enc(code)}" +
                    "&grant_type=authorization_code"
        )

    /** 만료된 액세스 토큰을 새로 받는다. */
    fun refresh(clientId: String, clientSecret: String, refreshToken: String): StravaTokens =
        postToken(
            "client_id=${enc(clientId)}" +
                    "&client_secret=${enc(clientSecret)}" +
                    "&refresh_token=${enc(refreshToken)}" +
                    "&grant_type=refresh_token"
        )

    /** [after] 이후에 시작된 활동을 가져온다. */
    fun listActivities(accessToken: String, after: LocalDate, perPage: Int = 50): List<StravaActivity> {
        val afterEpoch = after.atStartOfDay(java.time.ZoneId.systemDefault()).toEpochSecond()
        val url = URL("$ACTIVITIES_URL?after=$afterEpoch&per_page=$perPage")
        val conn = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            setRequestProperty("Authorization", "Bearer $accessToken")
            connectTimeout = 15_000
            readTimeout = 15_000
        }

        return conn.useConnection { c ->
            if (c.responseCode != 200) {
                throw IllegalStateException("Strava 활동 조회 실패 (${c.responseCode})")
            }
            val body = c.inputStream.bufferedReader().use { it.readText() }
            parseActivities(JSONArray(body))
        }
    }

    private fun parseActivities(arr: JSONArray): List<StravaActivity> =
        (0 until arr.length()).mapNotNull { i ->
            runCatching {
                val o = arr.getJSONObject(i)
                val latLng = o.optJSONArray("start_latlng")
                StravaActivity(
                    id = o.optLong("id"),
                    name = o.optString("name"),
                    // "2026-12-02T11:20:00Z" 형태지만 값 자체는 현지 시각이다.
                    startLocal = LocalDateTime.parse(
                        o.getString("start_date_local").removeSuffix("Z"),
                        DateTimeFormatter.ISO_LOCAL_DATE_TIME
                    ),
                    latitude = if (latLng != null && latLng.length() >= 2) latLng.getDouble(0) else null,
                    longitude = if (latLng != null && latLng.length() >= 2) latLng.getDouble(1) else null
                )
            }.getOrNull()
        }

    private fun postToken(form: String): StravaTokens {
        val conn = (URL(TOKEN_URL).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
            connectTimeout = 15_000
            readTimeout = 15_000
        }

        return conn.useConnection { c ->
            OutputStreamWriter(c.outputStream, Charsets.UTF_8).use { it.write(form) }
            if (c.responseCode != 200) {
                val err = runCatching {
                    c.errorStream?.bufferedReader()?.use { it.readText() }
                }.getOrNull().orEmpty()
                throw IllegalStateException("Strava 인증 실패 (${c.responseCode}) $err".trim())
            }
            val json = JSONObject(c.inputStream.bufferedReader().use { it.readText() })
            StravaTokens(
                accessToken = json.getString("access_token"),
                refreshToken = json.getString("refresh_token"),
                expiresAt = json.optLong("expires_at")
            )
        }
    }

    private fun enc(v: String) = URLEncoder.encode(v, "UTF-8")

    private inline fun <T> HttpURLConnection.useConnection(block: (HttpURLConnection) -> T): T {
        try {
            return block(this)
        } finally {
            disconnect()
        }
    }
}

/** 두 좌표 사이 거리(m). 지구를 구로 보고 계산한다. */
fun distanceMeters(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
    val earthRadius = 6_371_000.0
    val dLat = Math.toRadians(lat2 - lat1)
    val dLon = Math.toRadians(lon2 - lon1)
    val a = Math.sin(dLat / 2) * Math.sin(dLat / 2) +
            Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2)) *
            Math.sin(dLon / 2) * Math.sin(dLon / 2)
    return earthRadius * 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a))
}
