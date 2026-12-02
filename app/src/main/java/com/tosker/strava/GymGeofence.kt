package com.tosker.strava

import android.Manifest
import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import com.google.android.gms.location.Geofence
import com.google.android.gms.location.GeofencingEvent
import com.google.android.gms.location.GeofencingRequest
import com.google.android.gms.location.LocationServices
import com.tosker.settings.SettingsStore
import java.time.LocalDate
import java.time.LocalTime

/**
 * 헬스장 지오펜스.
 *
 * 실내 운동은 Strava 활동에 좌표가 없어서 장소를 알 수 없다.
 * 그래서 폰이 그 장소에 있었는지를 따로 기록해 두고,
 * 나중에 Strava 활동과 맞춰 본다.
 *
 * 구역에 들어오는 순간 OS가 앱을 깨우므로 GPS를 계속 켜둘 필요가 없다.
 */
object GymGeofence {

    private const val ID = "tosker_gym"
    private const val REQUEST_CODE = 7001
    /** 잠깐 지나가는 것과 구분하려고 2분 이상 머물렀을 때도 알린다. */
    private const val LOITERING_MS = 2 * 60 * 1000

    fun hasLocationPermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
                PackageManager.PERMISSION_GRANTED

    fun hasBackgroundPermission(context: Context): Boolean =
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
            ContextCompat.checkSelfPermission(
                context, Manifest.permission.ACCESS_BACKGROUND_LOCATION
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }

    /** 저장된 기준 위치로 지오펜스를 다시 건다. 위치가 없거나 권한이 없으면 아무것도 하지 않는다. */
    @SuppressLint("MissingPermission")
    fun register(context: Context) {
        val store = SettingsStore(context)
        val place = store.loadStravaPlace() ?: return
        if (!hasLocationPermission(context)) return

        val geofence = Geofence.Builder()
            .setRequestId(ID)
            .setCircularRegion(place.first, place.second, store.loadStravaRadiusM().toFloat())
            .setExpirationDuration(Geofence.NEVER_EXPIRE)
            .setLoiteringDelay(LOITERING_MS)
            .setTransitionTypes(Geofence.GEOFENCE_TRANSITION_ENTER or Geofence.GEOFENCE_TRANSITION_DWELL)
            .build()

        val request = GeofencingRequest.Builder()
            .setInitialTrigger(GeofencingRequest.INITIAL_TRIGGER_ENTER)
            .addGeofence(geofence)
            .build()

        runCatching {
            LocationServices.getGeofencingClient(context)
                .addGeofences(request, pendingIntent(context))
        }
    }

    fun remove(context: Context) {
        runCatching {
            LocationServices.getGeofencingClient(context).removeGeofences(pendingIntent(context))
        }
    }

    private fun pendingIntent(context: Context): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            REQUEST_CODE,
            Intent(context, GymGeofenceReceiver::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
}

/** 구역에 들어오면 그날 방문했다고 적어 둔다. */
class GymGeofenceReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val event = GeofencingEvent.fromIntent(intent) ?: return
        if (event.hasError()) return

        val transition = event.geofenceTransition
        if (transition != Geofence.GEOFENCE_TRANSITION_ENTER &&
            transition != Geofence.GEOFENCE_TRANSITION_DWELL
        ) return

        val store = SettingsStore(context)
        val hour = LocalTime.now().hour
        // 정해 둔 시간대 안에 들른 것만 센다.
        if (hour !in store.loadStravaFromHour() until store.loadStravaToHour()) return

        store.saveStravaVisitDate(LocalDate.now().toString())
    }
}

/** 지오펜스를 걸지 못하는 이유. 설정 화면에서 안내할 때 쓴다. */
fun geofenceBlockReason(context: Context, hasPlace: Boolean): String? = when {
    !hasPlace -> "기준 위치를 먼저 저장하세요."
    !GymGeofence.hasLocationPermission(context) -> "위치 권한이 필요합니다."
    !GymGeofence.hasBackgroundPermission(context) ->
        "위치 권한을 \"항상 허용\"으로 바꿔야 앱을 닫아도 감지됩니다."
    else -> null
}
