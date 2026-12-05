package com.matrix.launcher

import android.app.ActivityManager
import android.app.WallpaperManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.BatteryManager
import android.os.Bundle
import android.os.Environment
import android.os.StatFs
import android.provider.AlarmClock
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableFloatState
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.delay
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.random.Random

// ───────────────────────── Activity ─────────────────────────

class MainActivity : ComponentActivity() {
    private var homeSignal by mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )
        setContent { LauncherRoot(homeSignal) }
    }

    override fun onResume() {
        super.onResume()
        homeSignal++
    }
}

// ───────────────────────── Data ─────────────────────────

data class AppEntry(val label: String, val pkg: String, val icon: Drawable)
data class Hud(val bat: Int, val ram: Int, val disk: Int, val charging: Boolean)

enum class Skin(val label: String, val color: Color) {
    GREEN("green", Color(0xFF00FF41)),
    RED("red", Color(0xFFFF1744)),
    BLUE("blue", Color(0xFF00B0FF)),
    AMBER("amber", Color(0xFFFFB000));

    companion object {
        fun from(n: String): Skin = values().firstOrNull { it.label == n } ?: GREEN
    }
}

fun loadApps(ctx: Context): List<AppEntry> {
    val pm = ctx.packageManager
    val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
    return pm.queryIntentActivities(intent, 0)
        .filter { it.activityInfo.packageName != ctx.packageName }
        .map { AppEntry(it.loadLabel(pm).toString(), it.activityInfo.packageName, it.loadIcon(pm)) }
        .distinctBy { it.pkg }
        .sortedBy { it.label.lowercase() }
}

fun launchApp(ctx: Context, pkg: String) {
    val i = ctx.packageManager.getLaunchIntentForPackage(pkg) ?: return
    i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
    try { ctx.startActivity(i) } catch (_: Exception) {}
}

fun expandNotifications(ctx: Context) {
    try {
        val sb = ctx.getSystemService("statusbar") ?: return
        sb.javaClass.getMethod("expandNotificationsPanel").invoke(sb)
    } catch (_: Exception) {}
}

fun isSubseq(s: String, l: String): Boolean {
    var i = 0
    for (ch in l) { if (i < s.length && ch == s[i]) i++ }
    return i == s.length
}

fun fuzzy(apps: List<AppEntry>, q: String): List<AppEntry> {
    val s = q.trim().lowercase()
    if (s.isEmpty()) return apps
    val scored = ArrayList<Pair<Int, AppEntry>>()
    for (a in apps) {
        val l = a.label.lowercase()
        val score = when {
            l.startsWith(s) -> 0
            l.contains(s) -> 1
            isSubseq(s, l) -> 2
            else -> -1
        }
        if (score >= 0) scored.add(Pair(score, a))
    }
    return scored.sortedBy { it.first }.map { it.second }
}

fun readHud(ctx: Context): Hud {
    val i = ctx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
    val lvl = i?.getIntExtra(BatteryManager.EXTRA_LEVEL, 0) ?: 0
    val scale = i?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
    val status = i?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
    val bat = if (scale > 0) lvl * 100 / scale else 0
    val am = ctx.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
    val mi = ActivityManager.MemoryInfo()
    am.getMemoryInfo(mi)
    val ram = if (mi.totalMem > 0) ((mi.totalMem - mi.availMem) * 100 / mi.totalMem).toInt() else 0
    val st = StatFs(Environment.getDataDirectory().path)
    val total = st.blockCountLong
    val disk = if (total > 0) ((total - st.availableBlocksLong) * 100 / total).toInt() else 0
    return Hud(bat, ram, disk, status == BatteryManager.BATTERY_STATUS_CHARGING)
}

fun bar(p: Int, n: Int = 10): String {
    val f = (p.coerceIn(0, 100) * n) / 100
    return "█".repeat(f) + "░".repeat(n - f)
}

// ───────────────────────── Calculator ─────────────────────────

class Calc(private val s: String) {
    private var p = 0
    fun parse(): Double {
        val v = expr()
        skip()
        if (p != s.length) error("bad")
        return v
    }
    private fun skip() { while (p < s.length && s[p] == ' ') p++ }
    private fun peek(): Char { skip(); return if (p < s.length) s[p] else ' ' }
    private fun expr(): Double {
        var v = term()
        while (true) {
            val c = peek()
            if (c == '+') { p++; v += term() } else if (c == '-') { p++; v -= term() } else break
        }
        return v
    }
    private fun term(): Double {
        var v = factor()
        while (true) {
            val c = peek()
            if (c == '*' || c == 'x') { p++; v *= factor() } else if (c == '/') { p++; v /= factor() } else break
        }
        return v
    }
    private fun factor(): Double {
        val c = peek()
        if (c == '-') { p++; return -factor() }
        if (c == '(') {
            p++
            val v = expr()
            if (peek() != ')') error("paren")
            p++
            return v
        }
        val st = p
        while (p < s.length && (s[p].isDigit() || s[p] == '.')) p++
        if (st == p) error("num")
        return s.substring(st, p).toDouble()
    }
}

fun fmtNum(v: Double): String =
    if (v == Math.floor(v) && abs(v) < 1e15) v.toLong().toString()
    else "%.6f".format(v).trimEnd('0').trimEnd('.')

fun runCommand(ctx: Context, raw: String, apps: List<AppEntry>, onSkin: (Skin) -> Unit): String {
    val t = raw.trim()
    if (t.isEmpty()) return ""
    val parts = t.split(" ", limit = 2)
    val cmd = parts[0].lowercase()
    val arg = if (parts.size > 1) parts[1].trim() else ""
    return try {
        when (cmd) {
            "help" -> "help | calc <expr> | web <query> | call <number> | theme green/red/blue/amber | wallpaper | <app name>"
            "calc" -> "= " + fmtNum(Calc(arg).parse())
            "web", "g" -> {
                if (arg.isEmpty()) "usage: web <query>" else {
                    val i = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/search?q=" + Uri.encode(arg)))
                    i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    ctx.startActivity(i)
                    "searching..."
                }
            }
            "call" -> {
                if (arg.isEmpty()) "usage: call <number>" else {
                    val i = Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode(arg)))
                    i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    ctx.startActivity(i)
                    "dialing $arg"
                }
            }
            "theme" -> {
                val sk = Skin.values().firstOrNull { it.label == arg.lowercase() }
                if (sk != null) { onSkin(sk); "theme: ${sk.label}" } else "themes: green red blue amber"
            }
            "wallpaper", "wall" -> {
                try {
                    val i = Intent(WallpaperManager.ACTION_CHANGE_LIVE_WALLPAPER)
                    i.putExtra(
                        WallpaperManager.EXTRA_LIVE_WALLPAPER_COMPONENT,
                        ComponentName(ctx, MatrixWallpaperService::class.java)
                    )
                    i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    ctx.startActivity(i)
                } catch (e: Exception) {
                    val j = Intent(WallpaperManager.ACTION_LIVE_WALLPAPER_CHOOSER)
                    j.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    ctx.startActivity(j)
                }
                "opening wallpaper picker..."
            }
            else -> {
                val m = fuzzy(apps, t).firstOrNull()
                if (m != null) { launchApp(ctx, m.pkg); "launching ${m.label}" } else "command not found: $t"
            }
        }
    } catch (e: Exception) {
        "error: " + (e.message ?: "failed")
    }
}

// ───────────────────────── Root ─────────────────────────

@Composable
fun LauncherRoot(signal: Int) {
    val ctx = LocalContext.current
    val prefs = remember { ctx.getSharedPreferences("matrix", Context.MODE_PRIVATE) }
    var skin by remember { mutableStateOf(Skin.from(prefs.getString("skin", "green") ?: "green")) }
    val apps = remember(signal) { loadApps(ctx) }
    var pins by remember {
        mutableStateOf<List<String>?>(prefs.getString("pins", null)?.split(",")?.filter { it.isNotEmpty() })
    }
    var drawer by remember { mutableStateOf(false) }
    var booted by remember { mutableStateOf(false) }
    var menuApp by remember { mutableStateOf<AppEntry?>(null) }

    val pinned = remember(pins, apps) {
        val p = pins
        if (p == null) apps.take(8) else p.mapNotNull { pk -> apps.firstOrNull { it.pkg == pk } }
    }

    LaunchedEffect(signal) {
        drawer = false
        menuApp = null
    }
    BackHandler(enabled = true) {
        if (menuApp != null) {
            menuApp = null
        } else {
            drawer = false
        }
    }

    val setSkin: (Skin) -> Unit = {
        skin = it
        prefs.edit().putString("skin", it.label).apply()
    }
    val togglePin: (String) -> Unit = { pkg ->
        val base = pins ?: apps.take(8).map { it.pkg }
        val np = if (pkg in base) base.filter { it != pkg } else (base + pkg).takeLast(8)
        pins = np
        prefs.edit().putString("pins", np.joinToString(",")).apply()
    }
    val openMenu: (AppEntry) -> Unit = { menuApp = it }

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            .pointerInput(Unit) {
                var total = 0f
                detectVerticalDragGestures(
                    onDragStart = { total = 0f },
                    onDragEnd = {
                        if (!drawer) {
                            if (total < -160f) {
                                drawer = true
                            } else if (total > 160f) {
                                expandNotifications(ctx)
                            }
                        }
                    },
                    onVerticalDrag = { _, dy -> total += dy }
                )
            }
    ) {
        MatrixRain(skin.color, Modifier.fillMaxSize())
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(listOf(Color(0xCC000000), Color(0x55000000), Color(0xDD000000)))
            )
        )
        HomeScreen(apps, pinned, skin, setSkin, openMenu) { drawer = true }
        AnimatedVisibility(
            visible = drawer,
            enter = slideInVertically { it } + fadeIn(),
            exit = slideOutVertically { it } + fadeOut()
        ) {
            Drawer(apps, skin, openMenu) { drawer = false }
        }
        menuApp?.let { m ->
            AppMenu(
                app = m,
                pinned = pinned.any { it.pkg == m.pkg },
                color = skin.color,
                onPin = {
                    togglePin(m.pkg)
                    menuApp = null
                },
                onInfo = {
                    try {
                        val i = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + m.pkg))
                        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        ctx.startActivity(i)
                    } catch (_: Exception) {}
                    menuApp = null
                },
                onUninstall = {
                    try {
                        val i = Intent(Intent.ACTION_DELETE, Uri.parse("package:" + m.pkg))
                        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        ctx.startActivity(i)
                    } catch (_: Exception) {}
                    menuApp = null
                },
                onDismiss = { menuApp = null }
            )
        }
        if (!booted) BootOverlay(skin.color) { booted = true }
    }
}

// ───────────────────────── Matrix Rain ─────────────────────────

val GLYPHS = "0123456789ABCDEFZﾊﾐﾋｰｳｼﾅﾓﾆｻﾜﾂｵﾘｱﾎﾃﾏｹﾒｴｶｷﾑﾕﾗｾﾈｽﾀﾇﾍ".map { it.toString() }

class RainData {
    var cols = 0
    var rows = 0
    var heads = FloatArray(0)
    var speeds = FloatArray(0)
    var trails = IntArray(0)

    fun ensure(w: Float, h: Float, cell: Float) {
        val c = (w / cell).toInt().coerceAtLeast(1)
        val r = (h / cell).toInt() + 2
        if (c != cols || r != rows) {
            cols = c
            rows = r
            heads = FloatArray(c) { Random.nextFloat() * r }
            speeds = FloatArray(c) { 6f + Random.nextFloat() * 14f }
            trails = IntArray(c) { 8 + Random.nextInt(14) }
        }
    }

    fun step(dt: Float) {
        for (i in 0 until cols) {
            heads[i] += speeds[i] * dt
            if (heads[i] - trails[i] > rows) {
                heads[i] = -Random.nextFloat() * 8f
                speeds[i] = 6f + Random.nextFloat() * 14f
                trails[i] = 8 + Random.nextInt(14)
            }
        }
    }
}

@Composable
fun MatrixRain(color: Color, modifier: Modifier = Modifier) {
    val cell = with(LocalDensity.current) { 15.dp.toPx() }
    var frame by remember { mutableLongStateOf(0L) }
    val data = remember { RainData() }
    val paint = remember {
        android.graphics.Paint().apply {
            isAntiAlias = true
            typeface = android.graphics.Typeface.MONOSPACE
            textAlign = android.graphics.Paint.Align.CENTER
        }
    }
    LaunchedEffect(Unit) {
        var last = 0L
        while (true) {
            androidx.compose.runtime.withFrameNanos { t ->
                if (last == 0L) last = t
                val dt = ((t - last) / 1_000_000_000f).coerceAtMost(0.05f)
                last = t
                data.step(dt)
                frame = t
            }
        }
    }
    val cr = (color.red * 255).toInt()
    val cg = (color.green * 255).toInt()
    val cb = (color.blue * 255).toInt()
    Canvas(modifier) {
        val f = frame
        data.ensure(size.width, size.height, cell)
        paint.textSize = cell
        val seed = (f / 140_000_000L).toInt()
        drawIntoCanvas { canvas ->
            val nc = canvas.nativeCanvas
            for (c in 0 until data.cols) {
                val head = data.heads[c].toInt()
                val trail = data.trails[c]
                for (i in 0 until trail) {
                    val row = head - i
                    if (row < 0 || row >= data.rows) continue
                    val extra = if (i < 3) seed * 31 else 0
                    val g = GLYPHS[Math.floorMod(c * 7919 + row * 104729 + extra, GLYPHS.size)]
                    paint.color = if (i == 0) {
                        android.graphics.Color.argb(255, 210, 255, 225)
                    } else {
                        val a = ((1f - i.toFloat() / trail) * 0.8f * 255).toInt()
                        android.graphics.Color.argb(a, cr, cg, cb)
                    }
                    nc.drawText(g, c * cell + cell / 2, row * cell + cell, paint)
                }
            }
        }
    }
}

// ───────────────────────── Boot ─────────────────────────

@Composable
fun BootOverlay(color: Color, onDone: () -> Unit) {
    val lines = remember {
        listOf(
            "> BOOTING MATRIX KERNEL v3.0",
            "> LOADING NEURAL INTERFACE ..... OK",
            "> MOUNTING APP DATABASE ........ OK",
            "> BYPASSING SYSTEM FIREWALL .... OK",
            "> WELCOME, NEO."
        )
    }
    var shown by remember { mutableStateOf(listOf<String>()) }
    var typing by remember { mutableStateOf("") }
    LaunchedEffect(Unit) {
        for (line in lines) {
            typing = ""
            for (ch in line) { typing += ch; delay(8) }
            shown = shown + line
            typing = ""
            delay(80)
        }
        delay(200)
        onDone()
    }
    val st = TextStyle(color = color, fontFamily = FontFamily.Monospace, fontSize = 13.sp)
    Column(
        Modifier.fillMaxSize().background(Color.Black).clickable { onDone() }.systemBarsPadding().padding(24.dp),
        verticalArrangement = Arrangement.Center
    ) {
        shown.forEach { BasicText(it, style = st) }
        BasicText(typing + "█", style = st)
    }
}

// ───────────────────────── Glitch / clock ─────────────────────────

@Composable
fun rememberGlitch(): MutableFloatState {
    val s = remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(Random.nextLong(2500, 6000))
            repeat(Random.nextInt(2, 5)) {
                s.floatValue = Random.nextFloat() * 9f + 3f
                delay(Random.nextLong(40, 90))
                s.floatValue = 0f
                delay(Random.nextLong(30, 70))
            }
        }
    }
    return s
}

@Composable
fun GlitchText(text: String, size: TextUnit, color: Color, glitch: Float, spacing: TextUnit = 0.sp) {
    val st = TextStyle(
        fontFamily = FontFamily.Monospace,
        fontSize = size,
        fontWeight = FontWeight.Bold,
        letterSpacing = spacing
    )
    Box {
        if (glitch > 0f) {
            BasicText(text, style = st.copy(color = Color(0xFFFF0040).copy(alpha = 0.75f)), modifier = Modifier.offset(x = (-glitch).dp))
            BasicText(text, style = st.copy(color = Color(0xFF00E5FF).copy(alpha = 0.75f)), modifier = Modifier.offset(x = glitch.dp))
        }
        BasicText(text, style = st.copy(color = color, shadow = Shadow(color.copy(alpha = 0.8f), Offset.Zero, 24f)))
    }
}

@Composable
fun rememberNow(): State<LocalDateTime> {
    val now = remember { mutableStateOf(LocalDateTime.now()) }
    LaunchedEffect(Unit) {
        while (true) { now.value = LocalDateTime.now(); delay(1000) }
    }
    return now
}

@Composable
fun rememberHud(): State<Hud> {
    val ctx = LocalContext.current
    val s = remember { mutableStateOf(readHud(ctx)) }
    LaunchedEffect(Unit) {
        while (true) { delay(3000); s.value = readHud(ctx) }
    }
    return s
}

// ───────────────────────── Home ─────────────────────────

@Composable
fun HomeScreen(
    apps: List<AppEntry>,
    pinned: List<AppEntry>,
    skin: Skin,
    onSkin: (Skin) -> Unit,
    onMenu: (AppEntry) -> Unit,
    onOpenDrawer: () -> Unit
) {
    val ctx = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val c = skin.color
    val glitch by rememberGlitch()
    val now by rememberNow()
    val hud by rememberHud()
    var q by remember { mutableStateOf("") }
    var out by remember { mutableStateOf("type 'help' for commands") }
    val matches = remember(q, apps) { if (q.isBlank()) emptyList() else fuzzy(apps, q).take(3) }
    val mono = FontFamily.Monospace
    val is24 = remember { android.text.format.DateFormat.is24HourFormat(ctx) }
    val clockPattern = if (is24) "HH:mm" else "h:mm"

    Column(
        Modifier.fillMaxSize().systemBarsPadding().imePadding().padding(horizontal = 20.dp, vertical = 8.dp)
    ) {
        GlitchText("M A T R I X", 16.sp, c, glitch)
        Spacer(Modifier.height(4.dp))
        Row(
            Modifier.clickable {
                try {
                    ctx.startActivity(Intent(AlarmClock.ACTION_SHOW_ALARMS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                } catch (_: Exception) {}
            },
            verticalAlignment = Alignment.Bottom
        ) {
            GlitchText(now.format(DateTimeFormatter.ofPattern(clockPattern)), 68.sp, c, glitch)
            Spacer(Modifier.width(6.dp))
            BasicText(
                now.format(DateTimeFormatter.ofPattern("ss")),
                style = TextStyle(color = c.copy(alpha = 0.6f), fontFamily = mono, fontSize = 22.sp),
                modifier = Modifier.padding(bottom = 12.dp)
            )
        }
        BasicText(
            now.format(DateTimeFormatter.ofPattern("EEEE dd MMMM yyyy", Locale.getDefault())).uppercase(),
            style = TextStyle(color = Color.White.copy(alpha = 0.85f), fontFamily = mono, fontSize = 13.sp)
        )
        Spacer(Modifier.height(10.dp))
        val hs = TextStyle(color = c.copy(alpha = 0.85f), fontFamily = mono, fontSize = 11.sp)
        BasicText(
            "BAT [" + bar(hud.bat) + "] " + hud.bat + "%" + (if (hud.charging) "  CHARGING" else ""),
            style = hs
        )
        BasicText("RAM [" + bar(hud.ram) + "] " + hud.ram + "%", style = hs)
        BasicText("DSK [" + bar(hud.disk) + "] " + hud.disk + "%", style = hs)

        Spacer(Modifier.weight(1f))

        matches.forEach { m ->
            BasicText(
                "› " + m.label,
                style = TextStyle(color = Color.White, fontFamily = mono, fontSize = 14.sp),
                modifier = Modifier.fillMaxWidth().clickable { launchApp(ctx, m.pkg) }.padding(vertical = 5.dp, horizontal = 6.dp)
            )
        }
        BasicText(out, style = TextStyle(color = c.copy(alpha = 0.8f), fontFamily = mono, fontSize = 12.sp), modifier = Modifier.padding(vertical = 4.dp))
        TermField(q, { q = it }, "root@matrix:~$", c) {
            out = runCommand(ctx, q, apps, onSkin)
            q = ""
        }
        Spacer(Modifier.height(10.dp))

        pinned.take(8).chunked(4).forEach { row ->
            Row(Modifier.fillMaxWidth()) {
                row.forEach { a -> AppTile(a, c, Modifier.weight(1f), onMenu) { launchApp(ctx, it.pkg) } }
                repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }

        Spacer(Modifier.height(8.dp))
        Box(
            Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .border(1.dp, c, RoundedCornerShape(10.dp))
                .background(c.copy(alpha = 0.12f))
                .clickable { haptic.performHapticFeedback(HapticFeedbackType.LongPress); onOpenDrawer() }
                .padding(vertical = 12.dp),
            contentAlignment = Alignment.Center
        ) {
            BasicText(
                "▲  ALL APPS  (" + apps.size + ")",
                style = TextStyle(color = c, fontFamily = mono, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            )
        }
    }
}

@Composable
fun TermField(value: String, onValue: (String) -> Unit, prompt: String, color: Color, onGo: () -> Unit) {
    Row(
        Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(Color(0xAA000000))
            .border(1.dp, color.copy(alpha = 0.6f), RoundedCornerShape(10.dp))
            .padding(horizontal = 12.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        BasicText(prompt, style = TextStyle(color = color, fontFamily = FontFamily.Monospace, fontSize = 13.sp))
        Spacer(Modifier.width(8.dp))
        BasicTextField(
            value = value,
            onValueChange = onValue,
            singleLine = true,
            textStyle = TextStyle(color = Color.White, fontFamily = FontFamily.Monospace, fontSize = 14.sp),
            cursorBrush = SolidColor(color),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
            keyboardActions = KeyboardActions(onGo = { onGo() }),
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
fun AppTile(
    app: AppEntry,
    color: Color,
    modifier: Modifier,
    onLong: (AppEntry) -> Unit,
    onOpen: (AppEntry) -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val bmp = remember(app.pkg) { app.icon.toBitmap(96, 96).asImageBitmap() }
    val filter = remember(color) {
        ColorFilter.colorMatrix(
            ColorMatrix(
                floatArrayOf(
                    color.red * 0.30f, color.red * 0.59f, color.red * 0.11f, 0f, color.red * 40f,
                    color.green * 0.30f, color.green * 0.59f, color.green * 0.11f, 0f, color.green * 40f,
                    color.blue * 0.30f, color.blue * 0.59f, color.blue * 0.11f, 0f, color.blue * 40f,
                    0f, 0f, 0f, 1f, 0f
                )
            )
        )
    }
    Column(
        modifier
            .clip(RoundedCornerShape(12.dp))
            .pointerInput(app.pkg) {
                detectTapGestures(
                    onTap = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        onOpen(app)
                    },
                    onLongPress = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        onLong(app)
                    }
                )
            }
            .padding(6.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            Modifier.size(54.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(Color(0x66000000))
                .border(1.dp, color.copy(alpha = 0.5f), RoundedCornerShape(14.dp)),
            contentAlignment = Alignment.Center
        ) {
            Image(bitmap = bmp, contentDescription = null, colorFilter = filter, modifier = Modifier.size(38.dp))
        }
        Spacer(Modifier.height(4.dp))
        BasicText(
            app.label,
            style = TextStyle(color = color, fontSize = 10.sp, fontFamily = FontFamily.Monospace, textAlign = TextAlign.Center),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

// ───────────────────────── App menu (long-press) ─────────────────────────

@Composable
fun AppMenu(
    app: AppEntry,
    pinned: Boolean,
    color: Color,
    onPin: () -> Unit,
    onInfo: () -> Unit,
    onUninstall: () -> Unit,
    onDismiss: () -> Unit
) {
    Box(
        Modifier.fillMaxSize().background(Color(0xCC000000)).clickable { onDismiss() },
        contentAlignment = Alignment.Center
    ) {
        Column(
            Modifier.padding(32.dp).fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(Color(0xFF050505))
                .border(1.dp, color, RoundedCornerShape(14.dp))
                .clickable { }
                .padding(16.dp)
        ) {
            BasicText(
                app.label.uppercase(),
                style = TextStyle(color = color, fontFamily = FontFamily.Monospace, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            )
            Spacer(Modifier.height(10.dp))
            MenuRow(if (pinned) "> unpin from home" else "> pin to home", color, onPin)
            MenuRow("> app info", color, onInfo)
            MenuRow("> uninstall", Color(0xFFFF5252), onUninstall)
        }
    }
}

@Composable
fun MenuRow(label: String, color: Color, onClick: () -> Unit) {
    BasicText(
        label,
        style = TextStyle(color = color, fontFamily = FontFamily.Monospace, fontSize = 14.sp),
        modifier = Modifier.fillMaxWidth().clickable { onClick() }.padding(vertical = 10.dp)
    )
}

// ───────────────────────── Drawer ─────────────────────────

@Composable
fun Drawer(apps: List<AppEntry>, skin: Skin, onMenu: (AppEntry) -> Unit, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val c = skin.color
    var q by remember { mutableStateOf("") }
    val list = remember(q, apps) { fuzzy(apps, q) }
    Column(
        Modifier.fillMaxSize().background(Color(0xF2000000)).systemBarsPadding().imePadding().padding(horizontal = 14.dp)
    ) {
        Row(
            Modifier.fillMaxWidth().padding(vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            BasicText(
                "ALL APPS  [" + list.size + "]",
                style = TextStyle(color = c, fontFamily = FontFamily.Monospace, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            )
            BasicText(
                "[ X ]",
                style = TextStyle(color = c, fontFamily = FontFamily.Monospace, fontSize = 16.sp, fontWeight = FontWeight.Bold),
                modifier = Modifier.clickable { onClose() }.padding(8.dp)
            )
        }
        TermField(q, { q = it }, "search>", c) {
            val m = list.firstOrNull()
            if (m != null) launchApp(ctx, m.pkg)
        }
        Spacer(Modifier.height(8.dp))
        LazyVerticalGrid(
            columns = GridCells.Fixed(4),
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 24.dp)
        ) {
            items(list, key = { it.pkg }) { a ->
                AppTile(a, c, Modifier, onMenu) { launchApp(ctx, it.pkg) }
            }
        }
    }
}
