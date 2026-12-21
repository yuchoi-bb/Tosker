package com.tosker.strava

import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.tosker.settings.SettingsStore
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

/**
 * 정한 시간대 안에서 정시마다 "지금 어디 있나"를 확인한다.
 *
 * 트레드밀 같은 실내 운동은 Strava 활동에 좌표가 없어 장소를 알 수 없다.
 * 지오펜스는 OS가 구역 진입을 감지해 줘야 하는데 절전 모드에서 늦거나
 * 누락된다. 그래서 11시, 12시, 13시, 14시처럼 정해진 시각에 직접 위치를
 * 물어보고, 기준 위치 반경 안이면 그 시각을 적어 둔다.
 *
 * 실내에서는 GPS가 잘 안 잡히므로 Wi-Fi·기지국 기반(BALANCED)으로 묻는다.
 * 그게 실내에서 더 빠르고 잘 잡히며, 반경 수백 미터 판정에는 충분하다.
 */
object GymCheckIn {

    private const val REQUEST_CODE = 7101

    /**
     * 다음 확인 시각 하나를 예약한다.
     * 울릴 때마다 다시 예약하므로 한 번만 걸어 두면 계속 이어진다.
     */
    fun schedule(context: Context) {
        val store = SettingsStore(context)
        // 기준 위치가 없으면 확인할 것이 없다.
        if (store.loadStravaPlace() == null) {
            cancel(context)
            return
        }

        val next = nextCheckTime(store.loadStravaFromHour(), store.loadStravaToHour())
        val triggerAt = next.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val pending = pendingIntent(context)

        val canExact = Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
                alarmManager.canScheduleExactAlarms()

        runCatching {
            if (canExact) {
                alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pending)
            } else {
                alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pending)
            }
        }
    }

    fun cancel(context: Context) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        runCatching { alarmManager.cancel(pendingIntent(context)) }
    }

    /**
     * 지금 다음으로 확인할 시각.
     * 시간대 안이면 다음 정시, 시간대가 지났으면 내일 시작 시각.
     * 끝 시각도 포함한다(11~14시면 11, 12, 13, 14시 네 번).
     */
    internal fun nextCheckTime(
        fromHour: Int,
        toHour: Int,
        now: LocalDateTime = LocalDateTime.now()
    ): LocalDateTime {
        val from = fromHour.coerceIn(0, 23)
        val to = toHour.coerceIn(from, 23)
        val today = now.toLocalDate()

        for (hour in from..to) {
            val at = today.atTime(hour, 0)
            if (at.isAfter(now)) return at
        }
        return today.plusDays(1).atTime(from, 0)
    }

    private fun pendingIntent(context: Context): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            REQUEST_CODE,
            Intent(context, GymCheckInReceiver::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
}

/** 정시에 위치를 확인하고, 기준 위치 안이면 그 시각을 적어 둔다. */
class GymCheckInReceiver : BroadcastReceiver() {

    @SuppressLint("MissingPermission")
    override fun onReceive(context: Context, intent: Intent?) {
        // 다음 시각을 먼저 걸어 둔다. 이번 확인이 실패해도 이어지게.
        GymCheckIn.schedule(context)

        val store = SettingsStore(context)
        val place = store.loadStravaPlace() ?: return
        if (!GymGeofence.hasLocationPermission(context)) return

        val hour = LocalTime.now().hour
        if (hour !in store.loadStravaFromHour()..store.loadStravaToHour()) return

        val pending = goAsync()
        val radius = store.loadStravaRadiusM()
        val appContext = context.applicationContext

        runCatching {
            // 실내에서는 GPS보다 Wi-Fi·기지국 기반이 빠르고 잘 잡힌다.
            LocationServices.getFusedLocationProviderClient(appContext)
                .getCurrentLocation(Priority.PRIORITY_BALANCED_POWER_ACCURACY, null)
                .addOnSuccessListener { location ->
                    if (location != null) {
                        val distance = distanceMeters(
                            place.first, place.second, location.latitude, location.longitude
                        )
                        if (distance <= radius) {
                            val today = LocalDate.now().toString()
                            store.saveStravaVisitDate(today)
                            store.addStravaVisitHour(today, hour)
                        }
                    }
                    pending.finish()
                }
                .addOnFailureListener { pending.finish() }
        }.onFailure { pending.finish() }
    }
}
