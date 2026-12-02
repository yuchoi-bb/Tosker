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
        object NoMatch : Result()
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
            val matched = StravaClient.listActivities(token, today).firstOrNull { act ->
                if (act.startLocal.toLocalDate() != today) return@firstOrNull false
                if (act.startLocal.hour !in fromHour until toHour) return@firstOrNull false

                val lat = act.latitude
                val lng = act.longitude
                if (lat != null && lng != null) {
                    distanceMeters(place.first, place.second, lat, lng) <= radius
                } else {
                    // 실내 활동: 폰이 그 시간대에 거기 있었는지로 판단한다.
                    store.loadStravaVisitDate() == today.toString()
                }
            } ?: return@runCatching Result.NoMatch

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
