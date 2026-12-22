package com.tosker.strava

import android.content.Context
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.api.client.googleapis.extensions.android.gms.auth.GoogleAccountCredential
import com.google.api.client.http.javanet.NetHttpTransport
import com.google.api.client.json.gson.GsonFactory
import com.google.api.services.tasks.Tasks
import com.google.api.services.tasks.TasksScopes
import com.google.api.services.tasks.model.Task
import com.tosker.settings.SettingsStore
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * "정한 시간대에 그 헬스장에서 한 운동"만 골라 할 일을 만든다.
 *
 * 야외 활동은 Strava 활동에 좌표가 있어 그걸로 바로 확인한다.
 * 트레드밀 같은 실내 활동은 좌표가 없으므로,
 * 지오펜스([GymGeofence])가 적어 둔 "오늘 그 장소에 있었다"는 기록으로 대신한다.
 *
 * 화면이 없어도 돌아가야 하므로 ViewModel에 의존하지 않는다.
 */
object StravaAutoCheck {

    sealed class Result {
        /** 설정이 덜 됐다. 자동 실행에서는 조용히 넘어간다. */
        data class NotConfigured(val message: String) : Result()
        object AlreadyDone : Result()
        /** 조건에 맞는 활동이 없다. [reason] 에 왜 그런지 적는다. */
        data class NoMatch(val reason: String) : Result()
        data class Added(val title: String, val activityName: String) : Result()
        data class Failed(val message: String) : Result()
    }

    /** 네트워크를 쓴다. 반드시 백그라운드 스레드에서 호출할 것. */
    fun run(
        context: Context,
        service: Tasks? = null,
        fallbackListId: String? = null
    ): Result {
        val store = SettingsStore(context)

        if (store.loadStravaRefreshToken() == null) {
            return Result.NotConfigured("먼저 Strava에 연결하세요.")
        }
        val place = store.loadStravaPlace()
            ?: return Result.NotConfigured("먼저 기준 위치를 지정하세요.")
        val targetList = store.loadStravaTargetList() ?: fallbackListId
            ?: return Result.NotConfigured("등록할 목록을 고르세요.")

        val today = LocalDate.now()
        if (store.loadStravaLastDate() == today.toString()) return Result.AlreadyDone

        val tasks = service ?: buildTasksService(context)
            ?: return Result.NotConfigured("Google 계정에 먼저 로그인하세요.")

        val radius = store.loadStravaRadiusM()
        val fromHour = store.loadStravaFromHour()
        val toHour = store.loadStravaToHour()
        val titleTemplate = store.loadStravaTaskTitle()

        return runCatching {
            val token = freshAccessToken(store)
            // 1단계: 오늘 그 시간대에 한 활동을 먼저 모은다.
            val inWindow = StravaClient.listActivities(token, today).filter { act ->
                act.startLocal.toLocalDate() == today &&
                        act.startLocal.hour in fromHour until toHour
            }
            if (inWindow.isEmpty()) {
                return@runCatching Result.NoMatch(
                    "오늘 ${'$'}fromHour시~${'$'}toHour시 사이에 시작한 Strava 활동이 없습니다."
                )
            }

            // 2단계: 그중 장소까지 맞는 것을 고른다.
            val visitedToday = store.loadStravaVisitDate() == today.toString()
            val matched = inWindow.firstOrNull { act ->
                val lat = act.latitude
                val lng = act.longitude
                if (lat != null && lng != null) {
                    distanceMeters(place.first, place.second, lat, lng) <= radius
                } else {
                    // 실내 활동은 좌표가 없다. 폰이 그날 거기 있었는지로 판단한다.
                    visitedToday
                }
            }

            if (matched == null) {
                val names = inWindow.joinToString(", ") { it.name }
                return@runCatching Result.NoMatch(
                    if (!visitedToday) {
                        "「${'$'}names」은(는) 찾았지만, 오늘 기준 위치에서 확인된 기록이 없습니다. " +
                                "위치 권한이 \"항상 허용\"인지 확인하거나, " +
                                "헬스장에 있을 때 \"지금 여기 있음\"을 눌러 주세요."
                    } else {
                        "「${'$'}names」은(는) 찾았지만 기준 위치 반경(${'$'}{radius}m) 밖에서 한 활동입니다."
                    }
                )
            }

            val title = titleTemplate.replace(
                "{날짜}",
                today.format(DateTimeFormatter.ofPattern("MM.dd"))
            )
            val stamp = today
                .atStartOfDay(ZoneId.of("UTC"))
                .format(DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'"))

            tasks.tasks().insert(
                targetList,
                Task().apply {
                    this.title = title
                    due = stamp
                }
            ).execute()

            store.saveStravaLastDate(today.toString())
            Result.Added(title, matched.name)
        }.getOrElse { Result.Failed(it.message ?: "확인 실패") }
    }

    /** 리프레시 토큰으로 새 액세스 토큰을 받고, 돌려받은 리프레시 토큰을 저장한다. */
    private fun freshAccessToken(store: SettingsStore): String {
        val clientId = store.loadStravaClientId()
            ?: throw IllegalStateException("Client ID가 없습니다.")
        val secret = store.loadStravaClientSecret()
            ?: throw IllegalStateException("Client Secret이 없습니다.")
        val refresh = store.loadStravaRefreshToken()
            ?: throw IllegalStateException("Strava에 연결되어 있지 않습니다.")
        val tokens = StravaClient.refresh(clientId, secret, refresh)
        store.saveStravaRefreshToken(tokens.refreshToken)
        return tokens.accessToken
    }

    /** 앱이 떠 있지 않을 때는 마지막으로 로그인한 계정으로 서비스를 만든다. */
    private fun buildTasksService(context: Context): Tasks? {
        val account = GoogleSignIn.getLastSignedInAccount(context)?.account ?: return null
        val credential = GoogleAccountCredential
            .usingOAuth2(context, setOf(TasksScopes.TASKS))
            .also { it.selectedAccount = account }
        return Tasks.Builder(
            NetHttpTransport(),
            GsonFactory.getDefaultInstance(),
            credential
        ).setApplicationName("Tosker").build()
    }
}
