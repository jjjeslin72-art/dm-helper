package com.juya.dmhelper

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import org.json.JSONArray
import org.json.JSONObject

/**
 * 인스타그램 알림 중에서 "DM을 보낸 가게"가 보낸 메시지만 골라 저장.
 * 다른 알림·다른 사람 메시지는 저장하지 않음 (이 휴대폰 안에서만 처리).
 */
class ReplyListener : NotificationListenerService() {

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        if (sbn.packageName != "com.instagram.android") return
        val ex = sbn.notification?.extras ?: return
        val title = ex.getCharSequence(Notification.EXTRA_TITLE)?.toString() ?: ""
        val conv = ex.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE)?.toString() ?: ""
        val parts = mutableListOf<Pair<String, String>>()   // (보낸 사람 후보, 내용)
        val text = ex.getCharSequence(Notification.EXTRA_TEXT)?.toString() ?: ""
        val big = ex.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString() ?: ""
        if (text.isNotBlank()) parts.add(title to text)
        if (big.isNotBlank() && big != text) parts.add(title to big)
        ex.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)?.forEach { l ->
            val s = l.toString()
            val i = s.indexOf(':')
            if (i in 1..40) parts.add(s.substring(0, i) to s.substring(i + 1).trim()) else parts.add(title to s)
        }
        @Suppress("DEPRECATION")
        ex.getParcelableArray(Notification.EXTRA_MESSAGES)?.forEach { p ->
            val b = p as? Bundle ?: return@forEach
            val t = b.getCharSequence("text")?.toString() ?: return@forEach
            val who = b.getCharSequence("sender")?.toString() ?: title
            parts.add(who to t)
        }
        if (parts.isEmpty()) return
        ReplyStore.handle(this, title, conv, parts)
    }
}

object ReplyStore {
    private const val CH = "replies"

    private fun norm(s: String) = s.lowercase().replace(Regex("[^a-z0-9à-ú]"), "")

    /** 화면에서 넘겨받은 감시 목록: [{"h":"handle","n":"이름"}] */
    fun setWatch(c: Context, json: String) {
        Notifier.prefs(c).edit().putString("watch", json).apply()
    }

    fun handle(c: Context, title: String, conv: String, parts: List<Pair<String, String>>) {
        val p = Notifier.prefs(c)
        val watch = try { JSONArray(p.getString("watch", "[]")) } catch (e: Exception) { JSONArray() }
        if (watch.length() == 0) return
        val found = try { JSONArray(p.getString("replies", "[]")) } catch (e: Exception) { JSONArray() }
        val seen = HashSet<String>()
        for (i in 0 until found.length()) {
            val o = found.getJSONObject(i); seen.add(o.optString("h") + "|" + o.optString("t"))
        }
        var newName = ""
        var newH = ""
        for ((who, msg) in parts) {
            val cands = listOf(norm(who), norm(title), norm(conv)).filter { it.isNotEmpty() }
            for (k in 0 until watch.length()) {
                val w = watch.getJSONObject(k)
                val h = norm(w.optString("h"))
                val n = norm(w.optString("n"))
                val hit = cands.any { c2 -> (h.length >= 3 && (c2 == h || c2.contains(h))) || (n.length >= 5 && (c2 == n || c2.contains(n))) }
                if (!hit) continue
                val m = msg.trim().take(500)
                if (m.isEmpty()) continue
                val key = w.optString("h") + "|" + m
                if (key in seen) continue
                seen.add(key)
                found.put(JSONObject().put("h", w.optString("h")).put("t", m).put("at", System.currentTimeMillis()))
                newName = w.optString("n").ifBlank { w.optString("h") }
                newH = w.optString("h")
                break
            }
        }
        if (newName.isEmpty()) return
        // 너무 쌓이지 않게 최근 200개만
        val keep = JSONArray()
        val from = maxOf(0, found.length() - 200)
        for (i in from until found.length()) keep.put(found.get(i))
        p.edit().putString("replies", keep.toString()).apply()
        notifyReply(c, newName, newH)
    }

    /** 화면이 가져가면 비움 */
    fun take(c: Context): String {
        val p = Notifier.prefs(c)
        val s = p.getString("replies", "[]") ?: "[]"
        p.edit().putString("replies", "[]").apply()
        return s
    }

    private fun notifyReply(c: Context, name: String, h: String) {
        val nm = c.getSystemService(NotificationManager::class.java) ?: return
        if (nm.getNotificationChannel(CH) == null) {
            nm.createNotificationChannel(android.app.NotificationChannel(CH, "가게 답장 알림", NotificationManager.IMPORTANCE_HIGH))
        }
        val open = PendingIntent.getActivity(c, 2, Intent(c, MainActivity::class.java)
            .putExtra("tab", "reply")
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        // 알림의 버튼: 바로 그 가게 인스타 DM을 열고 카탈로그 답장을 복사
        val quick = PendingIntent.getActivity(c, 1000 + (h.hashCode() and 0xFFFF), Intent(c, MainActivity::class.java)
            .putExtra("tab", "reply").putExtra("dm", h)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val n = Notification.Builder(c, CH)
            .setSmallIcon(R.drawable.ic_stat)
            .setColor(0xFF00A86B.toInt())
            .setContentTitle("📩 $name 가게가 답장했어요")
            .setContentText("눌러서 후속 방안과 보낼 답장을 확인하세요")
            .setContentIntent(open)
            .addAction(Notification.Action.Builder(null, "인스타 열고 카탈로그 답장", quick).build())
            .setAutoCancel(true)
            .build()
        try { nm.notify(name.hashCode(), n) } catch (e: SecurityException) { }
    }
}
