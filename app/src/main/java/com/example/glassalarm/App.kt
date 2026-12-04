package com.example.glassalarm

import android.app.*
import android.content.*
import android.media.*
import android.os.*
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar

data class Alarm(val id: Int, val h: Int, val m: Int, val label: String = "Будильник",
                 val days: Int = 0, val on: Boolean = true, val sound: Int = 0)

val SOUNDS = listOf("Колокольчик" to R.raw.chime, "Маяк" to R.raw.beacon, "Рассвет" to R.raw.sunrise,
    "Пульс" to R.raw.pulse, "Маримба" to R.raw.marimba)

object Store {
    private fun sp(c: Context) = c.getSharedPreferences("alarms", Context.MODE_PRIVATE)
    fun load(c: Context): List<Alarm> {
        val a = JSONArray(sp(c).getString("list", "[]"))
        return (0 until a.length()).map {
            val o = a.getJSONObject(it)
            Alarm(o.getInt("id"), o.getInt("h"), o.getInt("m"), o.getString("l"), o.getInt("d"), o.getBoolean("on"), o.getInt("s"))
        }
    }
    fun save(c: Context, l: List<Alarm>) {
        val a = JSONArray()
        l.forEach { a.put(JSONObject().put("id", it.id).put("h", it.h).put("m", it.m).put("l", it.label).put("d", it.days).put("on", it.on).put("s", it.sound)) }
        sp(c).edit().putString("list", a.toString()).apply()
    }
}

object Sched {
    fun next(a: Alarm): Long {
        val now = System.currentTimeMillis()
        for (d in 0..7) {
            val c = Calendar.getInstance().apply {
                timeInMillis = now; add(Calendar.DAY_OF_YEAR, d)
                set(Calendar.HOUR_OF_DAY, a.h); set(Calendar.MINUTE, a.m); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
            }
            val bit = (c.get(Calendar.DAY_OF_WEEK) + 5) % 7 // Пн=0 … Вс=6
            if (c.timeInMillis > now && (a.days == 0 || ((a.days shr bit) and 1) == 1)) return c.timeInMillis
        }
        return now + 86_400_000L
    }
    private fun pi(c: Context, id: Int) = PendingIntent.getBroadcast(c, id,
        Intent(c, AlarmReceiver::class.java).putExtra("id", id), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    private fun show(c: Context) = PendingIntent.getActivity(c, 0, Intent(c, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
    private fun put(c: Context, id: Int, t: Long) =
        c.getSystemService(AlarmManager::class.java).setAlarmClock(AlarmManager.AlarmClockInfo(t, show(c)), pi(c, id))
    fun set(c: Context, a: Alarm) {
        c.getSystemService(AlarmManager::class.java).cancel(pi(c, a.id))
        if (a.on) put(c, a.id, next(a))
    }
    fun snooze(c: Context, id: Int) = put(c, id, System.currentTimeMillis() + 9 * 60_000L)
}

class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        val all = Store.load(c)
        if (i.action == Intent.ACTION_BOOT_COMPLETED) { all.forEach { Sched.set(c, it) }; return }
        val id = i.getIntExtra("id", -1)
        val a = all.find { it.id == id } ?: return
        val upd = if (a.days == 0) a.copy(on = false) else a
        Store.save(c, all.map { if (it.id == id) upd else it })
        Sched.set(c, upd)
        val nm = c.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("ring", "Будильник", NotificationManager.IMPORTANCE_HIGH).apply { setSound(null, null) })
        val full = PendingIntent.getActivity(c, id, Intent(c, RingActivity::class.java).putExtra("id", id).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        nm.notify(id, Notification.Builder(c, "ring").setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle(a.label).setContentText("%02d:%02d".format(a.h, a.m)).setCategory(Notification.CATEGORY_ALARM)
            .setFullScreenIntent(full, true).setContentIntent(full).setAutoCancel(true).build())
        try { c.startActivity(Intent(c, RingActivity::class.java).putExtra("id", id).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (_: Exception) {}
    }
}

class RingActivity : ComponentActivity() {
    private var mp: MediaPlayer? = null
    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        enableEdgeToEdge()
        setShowWhenLocked(true); setTurnScreenOn(true)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val id = intent.getIntExtra("id", -1)
        val a = Store.load(this).find { it.id == id } ?: run { finish(); return }
        val afd = resources.openRawResourceFd(SOUNDS[a.sound.coerceIn(0, SOUNDS.size - 1)].second)
        mp = MediaPlayer().apply {
            setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
            setDataSource(afd.fileDescriptor, afd.startOffset, afd.length); afd.close()
            isLooping = true; prepare(); start()
        }
        getSystemService(Vibrator::class.java).vibrate(VibrationEffect.createWaveform(longArrayOf(0, 700, 500), 0))
        setContent {
            Bg {
                Column(Modifier.fillMaxSize().padding(32.dp), Arrangement.Center, Alignment.CenterHorizontally) {
                    Text("%02d:%02d".format(a.h, a.m), color = Color.White, fontSize = 84.sp, fontWeight = FontWeight.Light)
                    Text(a.label, color = Color(0xCCFFFFFF), fontSize = 22.sp)
                    Spacer(Modifier.height(48.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        Pill("Отложить", Color(0x33FFFFFF)) { Sched.snooze(this@RingActivity, id); stopRing() }
                        Pill("Стоп", Color(0xFFFF9F0A)) { stopRing() }
                    }
                }
            }
        }
    }
    private fun stopRing() {
        mp?.release(); mp = null
        getSystemService(Vibrator::class.java).cancel()
        getSystemService(NotificationManager::class.java).cancel(intent.getIntExtra("id", -1))
        finish()
    }
    override fun onDestroy() { mp?.release(); mp = null; super.onDestroy() }
}
