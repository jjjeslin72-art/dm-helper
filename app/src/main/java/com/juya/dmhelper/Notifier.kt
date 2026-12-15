package com.juya.dmhelper

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import java.time.DayOfWeek
import java.time.LocalDateTime
import java.time.ZoneId

/** 월~토 아침 정한 시간(기본 8:40)에 "오늘 DM 보낼 시간" 알림 */
object Notifier {
    private const val CH = "daily_dm"
    private const val NOTI_ID = 1

    fun prefs(c: Context): SharedPreferences = c.getSharedPreferences("dmhelper", Context.MODE_PRIVATE)

    fun ensureChannel(c: Context) {
        val nm = c.getSystemService(NotificationManager::class.java) ?: return
        if (nm.getNotificationChannel(CH) == null) {
            val ch = NotificationChannel(CH, "아침 DM 알림", NotificationManager.IMPORTANCE_HIGH)
            ch.description = "매일 아침 오늘 보낼 DM을 알려 줘요"
            nm.createNotificationChannel(ch)
        }
    }

    private fun alarmIntent(c: Context): PendingIntent =
        PendingIntent.getBroadcast(c, 0, Intent(c, AlarmReceiver::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

    /** 다음 알림 시간 맞추기 (정확한 알람 권한 없이 — 몇 분 늦을 수 있음) */
    fun scheduleNext(c: Context) {
        val p = prefs(c)
        val am = c.getSystemService(AlarmManager::class.java) ?: return
        am.cancel(alarmIntent(c))
        if (!p.getBoolean("on", true)) return
        val hour = p.getInt("hour", 8)
        val minute = p.getInt("minute", 40)
        val now = LocalDateTime.now()
        var next = now.toLocalDate().atTime(hour, minute)
        if (!next.isAfter(now.plusMinutes(1))) next = next.plusDays(1)
        while (next.dayOfWeek == DayOfWeek.SUNDAY) next = next.plusDays(1)
        val ms = next.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, ms, alarmIntent(c))
    }

    fun fire(c: Context) {
        ensureChannel(c)
        val n = prefs(c).getInt("todo", 10)
        val open = PendingIntent.getActivity(c, 1, Intent(c, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val text = if (n > 0) "오늘 보낼 DM ${n}개가 준비됐어요. 눌러서 시작하세요." else "목록의 가게에 다 보냈어요. 가게를 더 찾아 넣으세요."
        val noti = Notification.Builder(c, CH)
            .setSmallIcon(R.drawable.ic_stat)
            .setColor(0xFF00A86B.toInt())
            .setContentTitle("DM 영업 시간이에요")
            .setContentText(text)
            .setStyle(Notification.BigTextStyle().bigText(text))
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        try {
            c.getSystemService(NotificationManager::class.java)?.notify(NOTI_ID, noti)
        } catch (e: SecurityException) { /* 알림 허락 안 함 */ }
    }
}

class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        Notifier.fire(c)
        Notifier.scheduleNext(c)
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        Notifier.scheduleNext(c)
    }
}
