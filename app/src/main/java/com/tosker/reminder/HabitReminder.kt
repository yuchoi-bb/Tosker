package com.tosker.reminder

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.tosker.MainActivity
import com.tosker.R
import com.tosker.habit.HabitReminderScheduler
import com.tosker.habit.HabitStore

/**
 * Tosker의 저녁 알림.
 * 시각과 알림 내용은 공용 스케줄러에 있고, 여기서는 열 화면과 아이콘만 정한다.
 */
object HabitReminder : HabitReminderScheduler(
    receiverClass = HabitReminderReceiver::class.java,
    activityClass = MainActivity::class.java,
    iconRes = R.drawable.ic_tile_tosker
)

/** 예약된 시각에 알림을 띄우고 다음 날을 다시 예약한다. */
class HabitReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (HabitStore(context).loadReminderEnabled()) {
            HabitReminder.showNotification(context)
        }
        // 하루 뒤로 다시 예약 (setExact는 1회성이라 매번 다시 걸어야 한다)
        HabitReminder.apply(context)

        // 같은 시각에 Strava도 확인해서, 조건에 맞으면 할 일을 넣는다.
        // 네트워크를 쓰므로 별도 스레드에서 돌리고, 끝날 때까지 수신을 붙잡아 둔다.
        val pending = goAsync()
        val appContext = context.applicationContext
        Thread {
            try {
                com.tosker.strava.StravaAutoCheck.run(appContext)
            } catch (_: Throwable) {
                // 자동 실행이므로 실패는 조용히 넘어간다.
            } finally {
                pending.finish()
            }
        }.start()
    }
}

/** 재부팅하면 예약이 사라지므로 다시 건다. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action == Intent.ACTION_BOOT_COMPLETED) {
            HabitReminder.apply(context)
            // 재부팅하면 지오펜스도 사라지므로 다시 건다.
            com.tosker.strava.GymGeofence.register(context)
            // 정시 위치 확인도 다시 건다.
            com.tosker.strava.GymCheckIn.schedule(context)
        }
    }
}
