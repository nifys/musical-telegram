package com.example.glassalarm

import android.Manifest
import android.content.Context
import android.media.MediaPlayer
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

class MainActivity : ComponentActivity() {
    private var tick by mutableIntStateOf(0)
    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        enableEdgeToEdge()
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(primary = Color(0xFFFF9F0A))) {
                val ctx = LocalContext.current
                val perm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
                LaunchedEffect(Unit) { if (Build.VERSION.SDK_INT >= 33) perm.launch(Manifest.permission.POST_NOTIFICATIONS) }
                val alarms = remember(tick) { mutableStateListOf<Alarm>().apply { addAll(Store.load(ctx)) } }
                Main(alarms) { removed ->
                    removed?.let { Sched.set(ctx, it.copy(on = false)) }
                    Store.save(ctx, alarms); alarms.forEach { Sched.set(ctx, it) }
                }
            }
        }
    }
    override fun onResume() { super.onResume(); tick++ }
}

// Фон с цветными «пятнами» — за стеклом они создают эффект глубины
@Composable
fun Bg(content: @Composable BoxScope.() -> Unit) = Box(
    Modifier.fillMaxSize().background(Color(0xFF05060F)).drawBehind {
        fun blob(c: Color, x: Float, y: Float, r: Float) {
            val o = Offset(size.width * x, size.height * y)
            drawCircle(Brush.radialGradient(listOf(c, Color.Transparent), o, r), r, o)
        }
        blob(Color(0x993A5BFF), .1f, .1f, size.width)
        blob(Color(0x88FF6A3D), .95f, .45f, size.width * .9f)
        blob(Color(0x7733D6A6), .2f, .95f, size.width)
    }, content = content)

// «Жидкое стекло»: полупрозрачная заливка + бликовая рамка
@Composable
fun Glass(m: Modifier = Modifier, r: Dp = 28.dp, base: Color = Color.Transparent, content: @Composable ColumnScope.() -> Unit) {
    val sh = RoundedCornerShape(r)
    Column(m.clip(sh).background(base)
        .background(Brush.verticalGradient(listOf(Color(0x33FFFFFF), Color(0x0FFFFFFF))))
        .border(1.dp, Brush.linearGradient(listOf(Color(0x99FFFFFF), Color(0x11FFFFFF), Color(0x55FFFFFF))), sh),
        content = content)
}

@Composable
fun Pill(t: String, bg: Color, onClick: () -> Unit) = Box(
    Modifier.clip(CircleShape).background(bg).clickable(onClick = onClick).padding(horizontal = 32.dp, vertical = 16.dp)
) { Text(t, color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Medium) }

val DAYS = listOf("Пн", "Вт", "Ср", "Чт", "Пт", "Сб", "Вс")
fun daysText(d: Int) = when (d) {
    0 -> "Один раз"; 127 -> "Каждый день"
    else -> DAYS.filterIndexed { i, _ -> ((d shr i) and 1) == 1 }.joinToString(", ")
}

@Composable
fun Main(alarms: SnapshotStateList<Alarm>, commit: (Alarm?) -> Unit) {
    var edit by remember { mutableStateOf<Alarm?>(null) }
    var isNew by remember { mutableStateOf(false) }
    Bg {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = 16.dp)) {
            Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Будильник", color = Color.White, fontSize = 34.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                Glass(Modifier.size(44.dp).clickable {
                    edit = Alarm((System.currentTimeMillis() % 1_000_000).toInt(), 7, 0); isNew = true
                }, 22.dp) { Box(Modifier.fillMaxSize(), Alignment.Center) { Text("+", color = Color.White, fontSize = 26.sp) } }
            }
            LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(alarms, key = { it.id }) { a ->
                    Glass(Modifier.fillMaxWidth().clickable { edit = a; isNew = false }) {
                        Row(Modifier.padding(horizontal = 20.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                val c = if (a.on) Color.White else Color(0x80FFFFFF)
                                Text("%02d:%02d".format(a.h, a.m), color = c, fontSize = 52.sp, fontWeight = FontWeight.Light)
                                Text(a.label + ", " + daysText(a.days), color = c, fontSize = 15.sp)
                            }
                            Switch(a.on, { v ->
                                val i = alarms.indexOfFirst { it.id == a.id }
                                alarms[i] = a.copy(on = v); commit(null)
                            }, colors = SwitchDefaults.colors(checkedTrackColor = Color(0xFF34C759), checkedThumbColor = Color.White))
                        }
                    }
                }
            }
        }
    }
    edit?.let { e ->
        Editor(e, isNew, onSave = { n ->
            val i = alarms.indexOfFirst { it.id == n.id }
            if (i >= 0) alarms[i] = n else alarms.add(n)
            alarms.sortWith(compareBy<Alarm>({ it.h }, { it.m }))
            commit(null); edit = null
        }, onDelete = { alarms.removeAll { it.id == e.id }; commit(e); edit = null }, onClose = { edit = null })
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Editor(a: Alarm, isNew: Boolean, onSave: (Alarm) -> Unit, onDelete: () -> Unit, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val ts = rememberTimePickerState(a.h, a.m, true)
    var label by remember { mutableStateOf(a.label) }
    var days by remember { mutableIntStateOf(a.days) }
    var snd by remember { mutableIntStateOf(a.sound) }
    val pv = remember { arrayOfNulls<MediaPlayer>(1) }
    DisposableEffect(Unit) { onDispose { pv[0]?.release() } }
    Dialog(onClose, DialogProperties(usePlatformDefaultWidth = false)) {
        Glass(Modifier.padding(16.dp).fillMaxWidth().verticalScroll(rememberScrollState()), 32.dp, Color(0xF0101428)) {
            Column(Modifier.padding(20.dp), Arrangement.spacedBy(14.dp), Alignment.CenterHorizontally) {
                TimePicker(ts)
                OutlinedTextField(label, { label = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("Название") },
                    colors = OutlinedTextFieldDefaults.colors(focusedTextColor = Color.White, unfocusedTextColor = Color.White))
                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                    DAYS.forEachIndexed { i, t ->
                        val on = ((days shr i) and 1) == 1
                        Box(Modifier.size(40.dp).clip(CircleShape)
                            .background(if (on) Color(0xFFFF9F0A) else Color(0x22FFFFFF))
                            .clickable { days = days xor (1 shl i) }, Alignment.Center) { Text(t, color = Color.White, fontSize = 13.sp) }
                    }
                }
                Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
                    SOUNDS.forEachIndexed { i, s ->
                        Text(s.first, color = Color.White, modifier = Modifier.clip(CircleShape)
                            .background(if (snd == i) Color(0xFFFF9F0A) else Color(0x22FFFFFF))
                            .clickable { snd = i; pv[0]?.release(); pv[0] = MediaPlayer.create(ctx, s.second)?.apply { start() } }
                            .padding(14.dp, 8.dp))
                    }
                }
                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                    TextButton(onClose) { Text("Отмена", color = Color.White) }
                    if (!isNew) TextButton(onDelete) { Text("Удалить", color = Color(0xFFFF453A)) }
                    TextButton({
                        onSave(a.copy(h = ts.hour, m = ts.minute, label = label.ifBlank { "Будильник" }, days = days, sound = snd, on = true))
                    }) { Text("Сохранить", color = Color(0xFFFF9F0A), fontWeight = FontWeight.Bold) }
                }
            }
        }
    }
}
