package com.samet.vpn

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.net.VpnService
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

@Composable
fun HomeScreen(openLocations: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val status by VpnState.status.collectAsState()
    val profiles by Prefs.profiles.collectAsState()
    val selId by Prefs.selectedId.collectAsState()
    val countries by Prefs.countries.collectAsState()
    val exit by VpnState.exit.collectAsState()
    val sel = profiles.firstOrNull { it.id == selId } ?: profiles.firstOrNull()
    var rel by remember { mutableStateOf<Updater.Rel?>(null) }
    var preparing by remember { mutableStateOf(false) }
    var confetti by remember { mutableLongStateOf(0L) }

    val vpnPerm = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (it.resultCode == Activity.RESULT_OK) SametVpnService.start(ctx)
        else Toast.makeText(ctx, "VPN izni gerekli", Toast.LENGTH_SHORT).show()
    }
    val notifPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}

    LaunchedEffect(Unit) {
        App.justUpdatedFrom?.takeIf { it.isNotBlank() }?.let {
            Toast.makeText(ctx, "SametVPN ${BuildConfig.VERSION_NAME} yüklendi", Toast.LENGTH_LONG).show()
            App.justUpdatedFrom = null
        }
        if (Build.VERSION.SDK_INT >= 33 &&
            ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) notifPerm.launch(Manifest.permission.POST_NOTIFICATIONS)
        withContext(Dispatchers.IO) {
            try { Repo.refreshSubs() } catch (_: Exception) { }
            rel = try { Updater.check() } catch (_: Exception) { null }
        }
    }

    fun startVpn() {
        val i = VpnService.prepare(ctx)
        if (i != null) vpnPerm.launch(i) else SametVpnService.start(ctx)
    }

    fun toggle() {
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        when (status) {
            is VStatus.On, VStatus.Connecting -> SametVpnService.stop(ctx)
            else -> {
                if (sel != null || Prefs.appMode.value == "discord") { startVpn(); return }
                if (preparing) return
                preparing = true
                VpnState.status.value = VStatus.Connecting
                scope.launch {
                    val err = withContext(Dispatchers.IO) { try { Warp.addProfile(); null } catch (e: Exception) { e.message } }
                    preparing = false
                    if (err != null) VpnState.status.value = VStatus.Error(err) else startVpn()
                }
            }
        }
    }

    Column(
        Modifier.fillMaxSize().statusBarsPadding().padding(horizontal = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(Modifier.fillMaxWidth().padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            var taps by remember { mutableStateOf(0) }
            var lastTap by remember { mutableLongStateOf(0L) }
            Text(
                "SametVPN",
                style = TextStyle(brush = Brush.horizontalGradient(listOf(Mint, Cyan, Violet)), fontSize = 26.sp, fontWeight = FontWeight.Black),
                modifier = Modifier.clickable(remember { MutableInteractionSource() }, indication = null) {
                    val now = System.currentTimeMillis()
                    taps = if (now - lastTap < 700) taps + 1 else 1
                    lastTap = now
                    if (taps >= 7) {
                        taps = 0
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        Egg.summon.value = now
                        confetti = now
                        Toast.makeText(ctx, "🛸 Gizli misafir geldi! SametVPN seni uzaydan da korur.", Toast.LENGTH_LONG).show()
                    }
                },
            )
            Spacer(Modifier.weight(1f))
            StatusPill(status)
        }

        AnimatedVisibility(rel != null, enter = expandVertically(spring(dampingRatio = 0.7f)) + fadeIn(), exit = shrinkVertically() + fadeOut()) {
            rel?.let { UpdateCard(it) }
        }

        val mode by Prefs.appMode.collectAsState()
        val discordMode = mode == "discord"
        val cc = if (discordMode) null else exit?.cc ?: sel?.let { countries[it.id] }
        Globe(status, cc, Modifier.fillMaxWidth().weight(1f)) { toggle() }
        StatusText(status)
        Spacer(Modifier.height(14.dp))
        if (discordMode) {
            Row(
                Modifier.fillMaxWidth().glass(26.dp).padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(50.dp).clip(CircleShape).background(Brush.linearGradient(listOf(Violet.copy(alpha = 0.35f), Cyan.copy(alpha = 0.25f)))),
                    contentAlignment = Alignment.Center) { Text("🎮", fontSize = 26.sp) }
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text("Discord modu", color = TextMain, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                    Text("Sunucu gerekmez · tam hız, oyun pingi değişmez", color = Muted, fontSize = 13.sp)
                }
            }
        } else LocationCard(sel, cc, exit, status, openLocations)
        Spacer(Modifier.height(12.dp))
        AnimatedVisibility(status is VStatus.On, enter = expandVertically(spring(dampingRatio = 0.7f)) + fadeIn(), exit = shrinkVertically() + fadeOut()) {
            Column { SpeedPanel(); Spacer(Modifier.height(12.dp)) }
        }
        ConnectPill(status) { toggle() }
        Spacer(Modifier.height(100.dp))
    }
    if (confetti > 0) Confetti(confetti)
}

/** Confetti burst for the easter egg. */
@Composable
fun Confetti(key: Long) {
    val k = remember(key) { Animatable(0f) }
    val bits = remember(key) {
        List(90) { floatArrayOf(kotlin.random.Random.nextFloat(), -kotlin.random.Random.nextFloat() * 0.4f, kotlin.random.Random.nextFloat() * 6.28f, 0.6f + kotlin.random.Random.nextFloat(), kotlin.random.Random.nextFloat()) }
    }
    LaunchedEffect(key) { k.animateTo(1f, tween(3200, easing = LinearEasing)) }
    if (k.value >= 1f) return
    val colors = listOf(Mint, Cyan, Violet, Pink, Amber, Color.White)
    Canvas(Modifier.fillMaxSize()) {
        bits.forEachIndexed { i, b ->
            val t = k.value
            val x = b[0] * size.width + sin(t * 8f + b[2]) * 18.dp.toPx()
            val y = (b[1] + t * 1.5f * b[3]) * size.height
            rotate(t * 720f * b[3] + b[2] * 57f, Offset(x, y)) {
                drawRect(colors[i % colors.size].copy(alpha = (1f - t * t)), Offset(x - 4.dp.toPx(), y - 2.dp.toPx()), Size(8.dp.toPx(), 4.dp.toPx() * (0.5f + b[4])))
            }
        }
    }
}

@Composable
fun ConnectPill(status: VStatus, onClick: () -> Unit) {
    val (ta, tb) = statusColors(status)
    val c1 by animateColorAsState(ta, tween(600), label = "p1")
    val c2 by animateColorAsState(tb, tween(600), label = "p2")
    val on = status is VStatus.On
    val connecting = status == VStatus.Connecting
    val inf = rememberInfiniteTransition(label = "pill")
    val shine by inf.animateFloat(-0.4f, 1.4f, infiniteRepeatable(tween(2400, easing = LinearEasing)), label = "sh")
    val stripes by inf.animateFloat(0f, 1f, infiniteRepeatable(tween(700, easing = LinearEasing)), label = "st")
    val fill by animateFloatAsState(if (on) 0f else 1f, tween(600), label = "fill")
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val sc by animateFloatAsState(if (pressed) 0.95f else 1f, spring(dampingRatio = 0.4f, stiffness = 400f), label = "sc")
    val label = when (status) {
        is VStatus.On -> "BAĞLANTIYI KES"
        VStatus.Connecting -> "BAĞLANIYOR"
        is VStatus.Error -> "TEKRAR DENE"
        VStatus.Off -> "BAĞLAN"
    }
    Box(
        Modifier.fillMaxWidth().height(62.dp).graphicsLayer { scaleX = sc; scaleY = sc }
            .shadow((18 * fill).dp, RoundedCornerShape(31.dp), ambientColor = c1, spotColor = c1)
            .clip(RoundedCornerShape(31.dp))
            .background(Glass)
            .border(1.5.dp, Brush.horizontalGradient(listOf(c1, c2)), RoundedCornerShape(31.dp))
            .clickable(interaction, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxSize()) {
            if (fill > 0f) drawRect(Brush.horizontalGradient(listOf(c1, c2)), alpha = fill)
            if (connecting) {
                val w = 26.dp.toPx()
                var x = -w * 2 + stripes * w * 2
                while (x < size.width + w) {
                    val p = Path().apply { moveTo(x, size.height); lineTo(x + w, 0f); lineTo(x + w * 1.6f, 0f); lineTo(x + w * 0.6f, size.height); close() }
                    drawPath(p, Color.White.copy(alpha = 0.16f))
                    x += w * 2
                }
            }
            val sx = shine * size.width
            drawRect(Brush.linearGradient(listOf(Color.Transparent, Color.White.copy(alpha = 0.35f), Color.Transparent),
                start = Offset(sx - 80f, 0f), end = Offset(sx + 80f, size.height)))
        }
        AnimatedContent(
            targetState = label,
            transitionSpec = { (slideInVertically(spring(dampingRatio = 0.6f)) { it } + fadeIn()) togetherWith (slideOutVertically { -it } + fadeOut()) },
            label = "pl",
        ) { t ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(if (on) Icons.Rounded.PowerSettingsNew else Icons.Rounded.Shield, null,
                    tint = if (on) c1 else Bg, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(10.dp))
                Text(t, color = if (on) c1 else Bg, fontWeight = FontWeight.Black, fontSize = 16.sp, letterSpacing = 2.sp)
            }
        }
    }
}

fun speedParts(b: Long): Pair<String, String> = when {
    b < 1024 -> "$b" to "B/s"
    b < 1024 * 1024 -> String.format("%.1f", b / 1024f) to "KB/s"
    else -> String.format("%.2f", b / 1048576f) to "MB/s"
}

@Composable
fun SpeedPanel() {
    val down by VpnState.down.collectAsState()
    val up by VpnState.up.collectAsState()
    val totalDown by VpnState.totalDown.collectAsState()
    val totalUp by VpnState.totalUp.collectAsState()
    val hd by VpnState.histDown.collectAsState()
    val hu by VpnState.histUp.collectAsState()
    Column(Modifier.fillMaxWidth().glass(26.dp).padding(horizontal = 12.dp, vertical = 12.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Gauge("İndirme", Icons.Rounded.ArrowDownward, down, totalDown, Mint, Cyan, Modifier.weight(1f))
            Gauge("Yükleme", Icons.Rounded.ArrowUpward, up, totalUp, Violet, Pink, Modifier.weight(1f))
        }
        Spacer(Modifier.height(8.dp))
        LiveWave(hd, hu)
    }
}

@Composable
fun Gauge(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector, value: Long, total: Long, c1: Color, c2: Color, modifier: Modifier) {
    // Log scale up to ~100 MB/s so both slow and fast lines move the needle.
    val target = if (value <= 0) 0f else (kotlin.math.ln(1f + value / 1024f) / kotlin.math.ln(1f + 102400f)).coerceIn(0f, 1f)
    // Very soft spring: the arc glides instead of jumping between the once-a-second readings.
    val f by animateFloatAsState(target, spring(dampingRatio = 0.9f, stiffness = 18f), label = "g")
    val shown by animateFloatAsState(value.toFloat(), tween(1000, easing = FastOutSlowInEasing), label = "v")
    val inf = rememberInfiniteTransition(label = "gi")
    val flow by inf.animateFloat(0f, 1f, infiniteRepeatable(tween(1800, easing = LinearEasing)), label = "fl")
    val breathe by inf.animateFloat(0.55f, 1f, infiniteRepeatable(tween(1100, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "br")
    val appear by animateFloatAsState(if (f > 0.015f) 1f else 0f, tween(500), label = "ap")
    val (num, unit) = speedParts(shown.toLong())
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.fillMaxWidth().height(104.dp), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                val sw = 7.dp.toPx()
                val d = minOf(size.width, size.height * 1.18f) - sw * 2.4f
                val cx = size.width / 2f; val cy = sw * 1.2f + d / 2f; val rr = d / 2f
                val tl = Offset(cx - rr, cy - rr); val arcSize = Size(d, d)
                val start = 150f; val sweep = 240f
                // track
                drawArc(Color.White.copy(alpha = 0.06f), start, sweep, false, tl, arcSize, style = Stroke(sw, cap = StrokeCap.Round))
                // dotted scale inside the arc, lighting up as the value passes it
                for (i in 0..24) {
                    val frac = i / 24f
                    val a = Math.toRadians((start + sweep * frac).toDouble()).toFloat()
                    val r1 = rr - sw * 1.9f
                    val lit = frac <= f
                    drawCircle(
                        if (lit) androidx.compose.ui.graphics.lerp(c2, c1, frac).copy(alpha = 0.9f) else Color.White.copy(alpha = 0.12f),
                        (if (i % 6 == 0) 1.9f else 1.1f).dp.toPx(), Offset(cx + r1 * cos(a), cy + r1 * sin(a)),
                    )
                }
                if (appear > 0f) {
                    val grad = Brush.sweepGradient(listOf(c2, c1, c1, c2), center = Offset(cx, cy))
                    rotate(start, Offset(cx, cy)) {
                        // soft glow under the value arc
                        drawArc(grad, 0f, sweep * f, false, tl, arcSize, alpha = 0.25f * appear, style = Stroke(sw * 2.6f, cap = StrokeCap.Round))
                        drawArc(grad, 0f, sweep * f, false, tl, arcSize, alpha = appear, style = Stroke(sw, cap = StrokeCap.Round))
                        // a light running along the filled part
                        val run = sweep * f * flow
                        drawArc(Color.White, run, (10f).coerceAtMost(sweep * f), false, tl, arcSize, alpha = 0.55f * appear * (1f - flow),
                            style = Stroke(sw * 0.6f, cap = StrokeCap.Round))
                    }
                    val a = Math.toRadians((start + sweep * f).toDouble()).toFloat()
                    val tip = Offset(cx + rr * cos(a), cy + rr * sin(a))
                    drawCircle(Brush.radialGradient(listOf(c1.copy(alpha = 0.7f * breathe * appear), c1.copy(alpha = 0f)), tip, sw * 2.2f), sw * 2.2f, tip)
                    drawCircle(Color.White.copy(alpha = appear), sw * 0.38f, tip)
                }
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(top = 6.dp)) {
                Text(num, color = TextMain, fontSize = 26.sp, fontWeight = FontWeight.Black)
                Text(unit, color = c1, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
            }
        }
        Spacer(Modifier.height(4.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, tint = c1, modifier = Modifier.size(14.dp))
            Text(" $label", color = TextMain, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        }
        Text("Toplam ${fmtBytes(total)}", color = Muted, fontSize = 11.sp)
    }
}

@Composable
fun LiveWave(hd: List<Long>, hu: List<Long>) {
    val shift = remember { Animatable(0f) }
    LaunchedEffect(hd) { shift.snapTo(1f); shift.animateTo(0f, tween(950, easing = LinearEasing)) }
    Canvas(Modifier.fillMaxWidth().height(40.dp)) {
        val max = (hd + hu).maxOrNull()?.coerceAtLeast(2048L)?.toFloat() ?: 2048f
        val step = size.width / (hd.size - 2)
        fun line(v: List<Long>, fill: Boolean): Path {
            val p = Path()
            v.forEachIndexed { i, x ->
                val px = (i - 1 + shift.value) * step
                val py = size.height - (x / max) * size.height * 0.9f
                if (i == 0) p.moveTo(px, py) else {
                    val ox = (i - 2 + shift.value) * step
                    val oy = size.height - (v[i - 1] / max) * size.height * 0.9f
                    p.cubicTo((ox + px) / 2, oy, (ox + px) / 2, py, px, py)
                }
            }
            if (fill) { p.lineTo(size.width + step, size.height); p.lineTo(-step, size.height); p.close() }
            return p
        }
        drawPath(line(hd, true), Brush.verticalGradient(listOf(Mint.copy(alpha = 0.32f), Color.Transparent)))
        drawPath(line(hu, true), Brush.verticalGradient(listOf(Violet.copy(alpha = 0.25f), Color.Transparent)))
        drawPath(line(hd, false), Mint, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round))
        drawPath(line(hu, false), Violet, style = Stroke(1.6f.dp.toPx(), cap = StrokeCap.Round))
    }
}

@Composable
fun SpeedRow() {
    val down by VpnState.down.collectAsState()
    val up by VpnState.up.collectAsState()
    val hd by VpnState.histDown.collectAsState()
    val ad by animateFloatAsState(down.toFloat(), tween(900, easing = FastOutSlowInEasing), label = "ad")
    val au by animateFloatAsState(up.toFloat(), tween(900, easing = FastOutSlowInEasing), label = "au")
    Row(Modifier.fillMaxWidth().glass(22.dp).padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Rounded.ArrowDownward, null, tint = Mint, modifier = Modifier.size(16.dp))
        Text(" ${fmtSpeed(ad.toLong())}", color = TextMain, fontWeight = FontWeight.Bold, fontSize = 14.sp)
        Spacer(Modifier.width(14.dp))
        Icon(Icons.Rounded.ArrowUpward, null, tint = Violet, modifier = Modifier.size(16.dp))
        Text(" ${fmtSpeed(au.toLong())}", color = TextMain, fontWeight = FontWeight.Bold, fontSize = 14.sp)
        Spacer(Modifier.width(12.dp))
        Canvas(Modifier.weight(1f).height(26.dp)) {
            val max = hd.maxOrNull()?.coerceAtLeast(1024L)?.toFloat() ?: 1024f
            val step = size.width / (hd.size - 1)
            val p = Path()
            hd.forEachIndexed { i, v ->
                val x = i * step; val y = size.height - (v / max) * size.height
                if (i == 0) p.moveTo(x, y) else p.lineTo(x, y)
            }
            drawPath(p, Mint, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round))
        }
    }
}

@Composable
fun StatusPill(status: VStatus) {
    val on = status is VStatus.On
    val col by animateColorAsState(if (on) Mint else if (status == VStatus.Connecting) Amber else Red, tween(500), label = "pill")
    val inf = rememberInfiniteTransition(label = "dot")
    val p by inf.animateFloat(0.4f, 1f, infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "p")
    Row(
        Modifier.clip(RoundedCornerShape(50)).background(col.copy(alpha = 0.14f))
            .border(1.dp, col.copy(alpha = 0.35f), RoundedCornerShape(50)).padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(8.dp).graphicsLayer { alpha = p; scaleX = 0.7f + p * 0.4f; scaleY = 0.7f + p * 0.4f }.clip(CircleShape).background(col))
        Spacer(Modifier.width(7.dp))
        AnimatedContent(if (on) "Korumalı" else if (status == VStatus.Connecting) "Bağlanıyor" else "Korumasız", label = "pt",
            transitionSpec = { (slideInVertically { it } + fadeIn()) togetherWith (slideOutVertically { -it } + fadeOut()) }) {
            Text(it, color = col, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
fun Orb(status: VStatus, onClick: () -> Unit) {
    val (ta, tb) = statusColors(status)
    val c1 by animateColorAsState(ta, tween(700), label = "o1")
    val c2 by animateColorAsState(tb, tween(700), label = "o2")
    val on = status is VStatus.On
    val connecting = status == VStatus.Connecting

    val inf = rememberInfiniteTransition(label = "orb")
    val spin by inf.animateFloat(0f, 360f, infiniteRepeatable(tween(4000, easing = LinearEasing)), label = "spin")
    val fast by inf.animateFloat(0f, 360f, infiniteRepeatable(tween(900, easing = LinearEasing)), label = "fast")
    val wave by inf.animateFloat(0f, 1f, infiniteRepeatable(tween(2800, easing = LinearEasing)), label = "wave")
    val breathe by inf.animateFloat(0f, 1f, infiniteRepeatable(tween(2000, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "br")

    val waveA by animateFloatAsState(if (on) 1f else 0f, tween(900), label = "wa")
    val arcA by animateFloatAsState(if (connecting) 1f else 0f, tween(350), label = "aa")
    val orbitA by animateFloatAsState(if (on || connecting) 1f else 0f, tween(700), label = "oa")

    val burst = remember { Animatable(1f) }
    val shake = remember { Animatable(0f) }
    var prev by remember { mutableStateOf(status) }
    LaunchedEffect(status) {
        if (status is VStatus.On && prev == VStatus.Connecting) { burst.snapTo(0f); burst.animateTo(1f, tween(1100, easing = FastOutSlowInEasing)) }
        if (status is VStatus.Error) for (x in listOf(22f, -18f, 14f, -10f, 6f, -3f, 0f)) shake.animateTo(x, tween(45))
        prev = status
    }

    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val press by animateFloatAsState(if (pressed) 0.88f else 1f, spring(dampingRatio = 0.38f, stiffness = 420f), label = "press")

    Box(Modifier.size(320.dp).offset { IntOffset(shake.value.roundToInt(), 0) }, contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val r0 = size.minDimension * 0.27f
            // glow
            drawCircle(Brush.radialGradient(listOf(c1.copy(alpha = 0.45f), c2.copy(alpha = 0.12f), Color.Transparent), center, r0 * 2.0f), r0 * 2.0f, center)
            // ripple waves
            if (waveA > 0f) for (i in 0 until 4) {
                val t = (wave + i / 4f) % 1f
                drawCircle(c1.copy(alpha = (1f - t) * 0.5f * waveA), r0 * (1.25f + t * 0.75f), center, style = Stroke(2.5f.dp.toPx()))
            }
            // rotating gradient ring
            val rr = r0 * 1.22f
            rotate(spin) {
                drawCircle(Brush.sweepGradient(listOf(c1, c2, Color.Transparent, c1), center), rr, center, style = Stroke(5.dp.toPx()))
            }
            // tick marks
            for (i in 0 until 60) {
                val a = (i * 6f + spin * 0.25f) * (PI / 180f).toFloat()
                val len = if (i % 5 == 0) 10.dp.toPx() else 5.dp.toPx()
                val r1 = rr + 12.dp.toPx(); val r2 = r1 + len
                drawLine(Color.White.copy(alpha = if (i % 5 == 0) 0.22f else 0.08f),
                    Offset(center.x + r1 * cos(a), center.y + r1 * sin(a)), Offset(center.x + r2 * cos(a), center.y + r2 * sin(a)), 2f)
            }
            // connecting arcs
            if (arcA > 0f) {
                val ar = rr + 30.dp.toPx()
                for (k in 0 until 3) {
                    drawArc(if (k % 2 == 0) c1 else c2, fast + k * 120f, 60f, false, Offset(center.x - ar, center.y - ar), Size(ar * 2, ar * 2),
                        alpha = arcA, style = Stroke(4.dp.toPx(), cap = StrokeCap.Round))
                }
            }
            // orbiting satellites
            if (orbitA > 0f) for (k in 0 until 3) {
                val a = ((if (connecting) fast else spin) * (if (k == 1) -1f else 1f) + k * 120f) * (PI / 180f).toFloat()
                val orr = rr + (18 + k * 9).dp.toPx()
                val p = Offset(center.x + orr * cos(a), center.y + orr * sin(a))
                drawCircle(Brush.radialGradient(listOf(Color.White, c1.copy(alpha = 0f)), p, 9.dp.toPx()), 9.dp.toPx() * orbitA, p)
            }
            // success burst
            if (burst.value < 1f) {
                val b = burst.value
                for (k in 0 until 28) {
                    val a = k * (2 * PI / 28).toFloat()
                    val d = r0 * (1.1f + b * 1.3f)
                    drawCircle(if (k % 2 == 0) c1 else c2, (1f - b) * 6.dp.toPx(), Offset(center.x + d * cos(a), center.y + d * sin(a)), alpha = 1f - b)
                }
                drawCircle(c1.copy(alpha = (1f - b) * 0.8f), r0 * (1f + b * 1.8f), center, style = Stroke((1f - b) * 10.dp.toPx()))
            }
        }
        val s = press * (1f + (if (on) 0.035f else 0.015f) * breathe)
        Box(
            Modifier.size(172.dp)
                .graphicsLayer { scaleX = s; scaleY = s }
                .shadow(36.dp, CircleShape, ambientColor = c1, spotColor = c1)
                .clip(CircleShape)
                .background(Brush.linearGradient(listOf(c1, c2)))
                .border(2.dp, Color.White.copy(alpha = 0.35f), CircleShape)
                .clickable(interaction, indication = null, onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            Box(Modifier.size(150.dp).clip(CircleShape).background(Brush.radialGradient(listOf(Color.White.copy(alpha = 0.28f), Color.Transparent))))
            AnimatedContent(
                targetState = on,
                transitionSpec = {
                    (scaleIn(spring(dampingRatio = 0.45f), initialScale = 0.3f) + fadeIn()) togetherWith
                        (scaleOut(tween(200), targetScale = 1.6f) + fadeOut(tween(200)))
                },
                label = "icon",
            ) { isOn ->
                val rot by rememberInfiniteTransition(label = "ir").animateFloat(0f, 360f, infiniteRepeatable(tween(1400, easing = LinearEasing)), label = "r")
                Icon(
                    if (isOn) Icons.Rounded.Shield else Icons.Rounded.PowerSettingsNew, "Bağlan",
                    tint = Color.White,
                    modifier = Modifier.size(70.dp).graphicsLayer { rotationZ = if (connecting && !isOn) rot else 0f },
                )
            }
        }
    }
}

@Composable
fun RollingText(text: String, color: Color, size: TextUnit, weight: FontWeight = FontWeight.Bold) {
    Row {
        text.forEachIndexed { i, ch ->
            key(i) {
                AnimatedContent(
                    targetState = ch,
                    transitionSpec = {
                        (slideInVertically(spring(dampingRatio = 0.6f)) { it } + fadeIn()) togetherWith (slideOutVertically(tween(200)) { -it } + fadeOut(tween(200)))
                    },
                    label = "d$i",
                ) { c -> Text(c.toString(), color = color, fontSize = size, fontWeight = weight) }
            }
        }
    }
}

@Composable
fun StatusText(status: VStatus) {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(status) { while (status is VStatus.On) { now = System.currentTimeMillis(); delay(1000) } }
    val title = when (status) {
        is VStatus.On -> "Bağlantı güvende"
        VStatus.Connecting -> "Bağlanıyor…"
        is VStatus.Error -> "Bağlanamadı"
        VStatus.Off -> "Bağlı değil"
    }
    AnimatedContent(
        targetState = title,
        transitionSpec = {
            (slideInVertically(spring(dampingRatio = 0.65f)) { it } + fadeIn(tween(300))) togetherWith
                (slideOutVertically(tween(250)) { -it } + fadeOut(tween(200)))
        },
        label = "st",
    ) { t -> Text(t, color = TextMain, fontSize = 26.sp, fontWeight = FontWeight.ExtraBold) }
    Spacer(Modifier.height(2.dp))
    when (status) {
        is VStatus.On -> {
            val sec = ((now - status.since) / 1000).coerceAtLeast(0)
            RollingText(String.format("%02d:%02d:%02d", sec / 3600, (sec / 60) % 60, sec % 60), Mint, 20.sp, FontWeight.SemiBold)
        }
        else -> Text(
            when (status) {
                is VStatus.Error -> status.msg
                VStatus.Connecting -> "Şifreli tünel kuruluyor"
                else -> "Korunmak için dokun"
            },
            color = if (status is VStatus.Error) Red else Muted, fontSize = 15.sp, textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 16.dp),
        )
    }
}

@Composable
fun LocationCard(sel: Profile?, cc: String?, exit: ExitInfo?, status: VStatus, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val sc by animateFloatAsState(if (pressed) 0.97f else 1f, spring(dampingRatio = 0.5f), label = "lc")
    Row(
        Modifier.fillMaxWidth().graphicsLayer { scaleX = sc; scaleY = sc }.glass(26.dp)
            .clickable(interaction, indication = null, onClick = onClick).padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(50.dp).clip(CircleShape)
                .background(Brush.linearGradient(listOf(Mint.copy(alpha = 0.25f), Violet.copy(alpha = 0.25f)))),
            contentAlignment = Alignment.Center,
        ) {
            AnimatedContent(flagOf(cc), label = "flag",
                transitionSpec = { (scaleIn(spring(dampingRatio = 0.4f), initialScale = 0.2f) + fadeIn()) togetherWith (scaleOut() + fadeOut()) }) {
                Text(it, fontSize = 26.sp)
            }
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(sel?.name ?: AUTO_NAME, color = TextMain, fontWeight = FontWeight.Bold, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val sub = when {
                exit != null && status is VStatus.On -> "${countryName(exit.cc)} · ${exit.ip}"
                cc != null -> countryName(cc)
                else -> sel?.let { XrayConfig.parse(it.link)?.label } ?: "Dokun ve konum seç"
            }
            AnimatedContent(sub, label = "sub", transitionSpec = { fadeIn(tween(400)) togetherWith fadeOut(tween(200)) }) {
                Text(it, color = Muted, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        SignalBars(status is VStatus.On)
        Spacer(Modifier.width(6.dp))
        Icon(Icons.Rounded.ChevronRight, null, tint = Muted)
    }
}

@Composable
fun SignalBars(active: Boolean) {
    val inf = rememberInfiniteTransition(label = "sig")
    val t by inf.animateFloat(0f, 1f, infiniteRepeatable(tween(1600, easing = LinearEasing)), label = "t")
    val a by animateFloatAsState(if (active) 1f else 0f, tween(600), label = "a")
    Canvas(Modifier.size(26.dp, 20.dp)) {
        val bw = size.width / 6
        for (i in 0 until 4) {
            val h = size.height * (0.3f + i * 0.23f)
            val lit = a * (0.4f + 0.6f * ((sin((t * 2 * PI - i * 0.6).toFloat()) + 1f) / 2f))
            drawRoundRect(
                color = if (active) Mint.copy(alpha = 0.35f + 0.65f * lit) else Muted.copy(alpha = 0.35f),
                topLeft = Offset(i * bw * 1.6f, size.height - h), size = Size(bw, h),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(bw / 2),
            )
        }
    }
}

@Composable
fun SpeedCard(status: VStatus) {
    val down by VpnState.down.collectAsState()
    val up by VpnState.up.collectAsState()
    val hd by VpnState.histDown.collectAsState()
    val hu by VpnState.histUp.collectAsState()
    val totalDown by VpnState.totalDown.collectAsState()
    val totalUp by VpnState.totalUp.collectAsState()
    val ad by animateFloatAsState(down.toFloat(), tween(900, easing = FastOutSlowInEasing), label = "ad")
    val au by animateFloatAsState(up.toFloat(), tween(900, easing = FastOutSlowInEasing), label = "au")
    val shift = remember { Animatable(0f) }
    LaunchedEffect(hd) { shift.snapTo(1f); shift.animateTo(0f, tween(950, easing = LinearEasing)) }

    Column(Modifier.fillMaxWidth().glass(26.dp).padding(16.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            SpeedValue(Icons.Rounded.ArrowDownward, "İndirme", fmtSpeed(ad.toLong()), "Toplam ${fmtBytes(totalDown)}", Mint)
            SpeedValue(Icons.Rounded.ArrowUpward, "Yükleme", fmtSpeed(au.toLong()), "Toplam ${fmtBytes(totalUp)}", Violet)
        }
        Spacer(Modifier.height(12.dp))
        Canvas(Modifier.fillMaxWidth().height(56.dp)) {
            val max = (hd + hu).maxOrNull()?.coerceAtLeast(1024L)?.toFloat() ?: 1024f
            val step = size.width / (hd.size - 2)
            fun path(values: List<Long>, fill: Boolean): Path {
                val p = Path()
                values.forEachIndexed { i, v ->
                    val x = (i - 1 + shift.value) * step
                    val y = size.height - (v / max) * size.height * 0.92f
                    if (i == 0) p.moveTo(x, y) else {
                        val px = (i - 2 + shift.value) * step
                        val py = size.height - (values[i - 1] / max) * size.height * 0.92f
                        p.cubicTo((px + x) / 2, py, (px + x) / 2, y, x, y)
                    }
                }
                if (fill) { p.lineTo(size.width + step, size.height); p.lineTo(-step, size.height); p.close() }
                return p
            }
            drawPath(path(hd, true), Brush.verticalGradient(listOf(Mint.copy(alpha = 0.35f), Color.Transparent)))
            drawPath(path(hd, false), Mint, style = Stroke(2.5f.dp.toPx(), cap = StrokeCap.Round))
            drawPath(path(hu, false), Violet, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round))
        }
    }
}

@Composable
fun SpeedValue(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, value: String, total: String, tint: Color) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(34.dp).clip(CircleShape).background(tint.copy(alpha = 0.16f)), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = tint, modifier = Modifier.size(18.dp))
        }
        Spacer(Modifier.width(10.dp))
        Column {
            Text(label, color = Muted, fontSize = 12.sp)
            Text(value, color = TextMain, fontSize = 17.sp, fontWeight = FontWeight.Bold)
            Text(total, color = Muted, fontSize = 11.sp)
        }
    }
}

@Composable
fun UpdateCard(rel: Updater.Rel) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var progress by remember { mutableFloatStateOf(-1f) }
    val inf = rememberInfiniteTransition(label = "shine")
    val shine by inf.animateFloat(-1f, 2f, infiniteRepeatable(tween(2200, easing = LinearEasing)), label = "sh")
    Column(
        Modifier.fillMaxWidth().padding(top = 10.dp).glass(20.dp)
            .background(Brush.linearGradient(listOf(Color.Transparent, Mint.copy(alpha = 0.18f), Color.Transparent),
                start = Offset(shine * 600f, 0f), end = Offset(shine * 600f + 300f, 200f)))
            .clickable(enabled = progress < 0f) {
                progress = 0f
                scope.launch {
                    try {
                        val f = withContext(Dispatchers.IO) { Updater.download(ctx, rel) { p -> progress = p } }
                        if (!Updater.install(ctx, f)) Toast.makeText(ctx, "İzin verip tekrar dokun", Toast.LENGTH_LONG).show()
                    } catch (e: Exception) {
                        Toast.makeText(ctx, "İndirme başarısız", Toast.LENGTH_SHORT).show()
                    }
                    progress = -1f
                }
            }
            .padding(14.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.SystemUpdate, null, tint = Mint)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text("Yeni sürüm: ${rel.version}", color = TextMain, fontWeight = FontWeight.Bold)
                Text(if (progress >= 0f) "İndiriliyor… %${(progress * 100).toInt()}" else "Güncellemek için dokun", color = Muted, fontSize = 13.sp)
            }
        }
        if (progress >= 0f) {
            Spacer(Modifier.height(10.dp))
            val p by animateFloatAsState(progress, tween(300), label = "up")
            LinearProgressIndicator(progress = { p }, modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(50)), color = Mint, trackColor = Card2)
        }
    }
}

@Composable
fun PingChip(ping: Long, onClick: () -> Unit) {
    val (txt, col) = when {
        ping == -3L -> "…" to Muted
        ping == -2L -> "Ping" to Muted
        ping < 0 -> "Yok" to Red
        ping < 150 -> "$ping ms" to Mint
        ping < 400 -> "$ping ms" to Amber
        else -> "$ping ms" to Red
    }
    val c by animateColorAsState(col, tween(400), label = "pc")
    val inf = rememberInfiniteTransition(label = "pp")
    val pulse by inf.animateFloat(0.5f, 1f, infiniteRepeatable(tween(500), RepeatMode.Reverse), label = "pu")
    Box(
        Modifier.padding(end = 6.dp).clip(RoundedCornerShape(50)).background(c.copy(alpha = 0.14f))
            .border(1.dp, c.copy(alpha = 0.3f), RoundedCornerShape(50))
            .clickable(onClick = onClick).padding(horizontal = 10.dp, vertical = 5.dp)
    ) {
        Text(txt, color = c, fontSize = 12.sp, fontWeight = FontWeight.Bold,
            modifier = Modifier.graphicsLayer { alpha = if (ping == -3L) pulse else 1f })
    }
}
