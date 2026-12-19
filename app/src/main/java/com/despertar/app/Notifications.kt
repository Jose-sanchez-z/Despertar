package com.despertar.app

import android.Manifest
import android.app.*
import android.content.*
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.work.*
import com.despertar.app.AppContainer as App
import java.time.*
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

private const val FIRE = "fire"
private const val MORE = "more"
private const val STAR = "star"
private const val FLAGS = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
private val lock = Mutex()
private val alarms get() = checkNotNull(App.app.getSystemService(AlarmManager::class.java))
private val notifications get() = checkNotNull(App.app.getSystemService(NotificationManager::class.java))
fun exact() = Build.VERSION.SDK_INT < 31 || alarms.canScheduleExactAlarms()
fun allowed() = notifications.areNotificationsEnabled() && (Build.VERSION.SDK_INT < 33 ||
    ContextCompat.checkSelfPermission(App.app, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED)

private fun broadcast(action: String, id: String, quote: String = "", flags: Int = FLAGS): PendingIntent? =
    PendingIntent.getBroadcast(App.app, id.hashCode(), Intent(App.app, AlarmReceiver::class.java)
        .setAction("$action/$id").putExtra("quote", quote), flags)

private fun cancel(id: String) {
    broadcast(FIRE, id, flags = PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE)?.let {
        alarms.cancel(it); it.cancel()
    }
    App.prefs.edit().remove("due$id").apply()
}

private fun schedule(r: Rule, s: Settings) {
    cancel(r.id)
    val last = App.prefs.getString("last${r.id}", null)?.let { LocalDate.parse(it) }
    val slot = nextAlarm(r, ZonedDateTime.now(), s.quietFrom, s.quietTo, afterWindow = last) ?: return
    val whenMs = slot.toInstant().toEpochMilli()
    arm(r.id, whenMs)
}

private fun arm(id: String, whenMs: Long) {
    val pi = checkNotNull(broadcast(FIRE, id))
    if (exact()) {
        try { alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, whenMs, pi) }
        catch (_: SecurityException) { alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, whenMs, pi) }
    } else alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, whenMs, pi)
    App.prefs.edit().putLong("due$id", whenMs).apply()
}

private suspend fun reminderRule(): Rule? {
    val plan = scripture.allReadingPlan().singleOrNull { it.active } ?: return null
    val time = plan.reminder ?: return null
    return Rule(id = "plan-${plan.id}", start = time, end = time, days = plan.weekdays.toSet())
}

private suspend fun remind(id: String, date: String): Boolean {
    val active = activeSchedule() ?: return false
    if ("plan-${active.plan.id}" != id) return false
    val keys = active.pending(date)
    if (keys.isEmpty()) return false
    val body = keys.joinToString(" · ") { Canon.label(it) }
    val channel = "lectura"
    notifications.createNotificationChannel(NotificationChannel(channel, "Plan de lectura", NotificationManager.IMPORTANCE_DEFAULT))
    val intent = Intent(App.app, MainActivity::class.java).setAction("plan.today").putExtra("bible",keys.first())
    val msg = NotificationCompat.Builder(App.app,channel).setSmallIcon(R.drawable.sun)
        .setContentTitle(active.plan.name).setContentText(body).setStyle(NotificationCompat.BigTextStyle().bigText(body))
        .setAutoCancel(true).setContentIntent(PendingIntent.getActivity(App.app,0,intent,FLAGS)).build()
    return try { notifications.notify(id,1,msg); true } catch (_: SecurityException) { false }
}

suspend fun reschedule(force: Boolean = true) = lock.withLock {
    val s = App.settings.first()
    val rules = s.rules + listOfNotNull(reminderRule())
    val active = rules.filter { it.enabled }.map { it.id }.toSet()
    val previous = App.prefs.getStringSet("scheduled", emptySet()).orEmpty()
    (previous - active).forEach { cancel(it) }
    App.prefs.edit().putStringSet("scheduled", active).apply()
    rules.filter { it.enabled }.forEach { r ->
        val due = App.prefs.getLong("due${r.id}", 0)
        val now = System.currentTimeMillis()
        // Re-register the same instant. A PendingIntent alone doesn't prove that the alarm survived.
        when {
            force || due == 0L -> schedule(r, s)
            due > now -> arm(r.id, due)
            due < now - 300000 -> schedule(r, s)
            else -> Unit // A delivery may already be in flight.
        }
    }
}

private fun show(id: String, q: Quote): Boolean {
    if (!allowed()) return false
    val cat = q.categories.first()
    val channel = cat.name
    notifications.createNotificationChannel(NotificationChannel(channel, cat.title, NotificationManager.IMPORTANCE_DEFAULT))
    fun read(reply: Boolean) = PendingIntent.getActivity(App.app, id.hashCode(),
        Intent(App.app, MainActivity::class.java).setAction("read.$reply.$id")
            .putExtra("quote", q.id).putExtra("reply", reply), FLAGS)
    val msg = NotificationCompat.Builder(App.app, channel).setSmallIcon(R.drawable.sun)
        .setContentTitle(q.credit.ifBlank { "Despertar · ${cat.title}" })
        .setContentText(q.text).setStyle(NotificationCompat.BigTextStyle().bigText(q.text))
        .setContentIntent(read(false)).setAutoCancel(true)
        .addAction(0, "Otra", broadcast(MORE, id, q.id))
        .addAction(0, "Favorito", broadcast(STAR, id, q.id))
        .addAction(0, "Responder", read(true)).build()
    return try { notifications.notify(id, 1, msg); (notifications.getNotificationChannel(channel)?.importance ?: 0) != 0 }
    catch (_: SecurityException) { false }
}
suspend fun testAlert() = App.pick()?.let { show("test", it) } ?: false

class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        App.scope.launch {
            try {
                val action = intent.action.orEmpty().substringBefore('/')
                val id = intent.action.orEmpty().substringAfter('/')
                val qid = intent.getStringExtra("quote").orEmpty()
                lock.withLock {
                    val s = App.settings.first()
                    val r = if (id.startsWith("plan-")) reminderRule()?.takeIf { it.id == id } else s.rules.find { it.id == id && it.enabled }
                    when (action) {
                        STAR -> { App.dao.like(qid); notifications.cancel(id, 1) }
                        MORE -> App.pick(r?.categories.orEmpty(), r?.kind, avoid = qid)?.let { show(id, it) }
                        FIRE -> r?.let { deliver(it, s) }
                        else -> Unit
                    }
                }
            } finally { pending?.finish() }
        }
    }
    private suspend fun deliver(r: Rule, s: Settings) {
        val now = ZonedDateTime.now()
        val date = now.toLocalDate().toString()
        val m = now.hour*60 + now.minute
        val due = App.prefs.getLong("due${r.id}", 0)
        if (due == 0L || due > System.currentTimeMillis() + 1000) return
        val planned = Instant.ofEpochMilli(due).atZone(now.zone)
        val window = if (r.end < r.start && planned.hour*60 + planned.minute <= r.end)
            planned.toLocalDate().minusDays(1) else planned.toLocalDate()
        App.prefs.edit().putString("last${r.id}", window.toString()).apply()
        try {
            val n = if (date == App.prefs.getString("countDay", "")) App.prefs.getInt("count", 0) else 0
            if (!allowed() || n >= s.maximum || silent(m, s.quietFrom, s.quietTo) ||
                planned.toLocalDate() != now.toLocalDate()) return
            App.ready.await()
            val sent = if (r.id.startsWith("plan-")) remind(r.id,date) else {
                val q = if (r.fixed != null) App.dao.find(r.fixed)?.resolved() else App.pick(r.categories,r.kind)
                q != null && !q.hidden && show(r.id,q)
            }
            if (sent) App.prefs.edit().putString("countDay", date).putInt("count", n+1).apply()
        } finally { schedule(r, s) }
    }
}

class RestoreReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        App.scope.launch { try { reschedule() } finally { pending?.finish() } }
    }
}

class Watchdog(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        reschedule(false)
        return Result.success()
    }
}

suspend fun startServices() {
    WorkManager.getInstance(App.app).enqueueUniquePeriodicWork("check-alarms", ExistingPeriodicWorkPolicy.KEEP,
        PeriodicWorkRequestBuilder<Watchdog>(3, TimeUnit.HOURS).build())
    reschedule(false)
    ContextCompat.registerReceiver(App.app, object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            App.scope.launch { allWidgets().forEach { renderWidget(it, intent.action == Intent.ACTION_USER_PRESENT) } }
        }
    }, IntentFilter(Intent.ACTION_USER_PRESENT).apply { addAction(Intent.ACTION_CONFIGURATION_CHANGED) },
        ContextCompat.RECEIVER_NOT_EXPORTED)
}
