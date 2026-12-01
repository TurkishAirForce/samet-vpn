package com.samet.vpn

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.net.VpnService
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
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
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

val Bg = Color(0xFF070B18)
val Card = Color(0xFF111833)
val Card2 = Color(0xFF1A2347)
val TextMain = Color(0xFFE8ECFF)
val Muted = Color(0xFF8A93B8)
val Green = Color(0xFF2EE6A6)
val Amber = Color(0xFFFFB547)
val Red = Color(0xFFFF5C7A)
val Idle = Color(0xFF3A4570)
val Blue = Color(0xFF5B7CFF)

enum class Screen { Home, Servers, Settings, Apps }

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MaterialTheme(
                colorScheme = darkColorScheme(
                    primary = Green, onPrimary = Bg, secondary = Blue,
                    background = Bg, surface = Card, onSurface = TextMain, onBackground = TextMain,
                    surfaceVariant = Card2, onSurfaceVariant = Muted, error = Red,
                )
            ) { AppRoot() }
        }
    }
}

@Composable
fun AppRoot() {
    var screen by rememberSaveable { mutableStateOf(Screen.Home) }
    BackHandler(screen != Screen.Home) { screen = if (screen == Screen.Apps) Screen.Settings else Screen.Home }
    Box(Modifier.fillMaxSize().background(Bg)) {
        AnimatedContent(
            targetState = screen,
            transitionSpec = {
                val fwd = targetState.ordinal > initialState.ordinal
                (slideInHorizontally(tween(340, easing = FastOutSlowInEasing)) { if (fwd) it / 4 else -it / 4 } +
                    fadeIn(tween(340))) togetherWith
                    (slideOutHorizontally(tween(340, easing = FastOutSlowInEasing)) { if (fwd) -it / 4 else it / 4 } +
                        fadeOut(tween(220)))
            },
            label = "nav",
        ) { s ->
            when (s) {
                Screen.Home -> HomeScreen { screen = it }
                Screen.Servers -> ServersScreen { screen = Screen.Home }
                Screen.Settings -> SettingsScreen(onBack = { screen = Screen.Home }, onApps = { screen = Screen.Apps })
                Screen.Apps -> AppsScreen { screen = Screen.Settings }
            }
        }
    }
}

@Composable
fun HomeScreen(go: (Screen) -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val status by VpnState.status.collectAsState()
    val down by VpnState.down.collectAsState()
    val up by VpnState.up.collectAsState()
    val totalDown by VpnState.totalDown.collectAsState()
    val totalUp by VpnState.totalUp.collectAsState()
    val profiles by Prefs.profiles.collectAsState()
    val selId by Prefs.selectedId.collectAsState()
    val sel = profiles.firstOrNull { it.id == selId } ?: profiles.firstOrNull()
    var rel by remember { mutableStateOf<Updater.Rel?>(null) }
    var ping by remember(sel?.id) { mutableLongStateOf(-2L) }

    val vpnPerm = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (it.resultCode == Activity.RESULT_OK) SametVpnService.start(ctx)
        else Toast.makeText(ctx, "VPN izni gerekli", Toast.LENGTH_SHORT).show()
    }
    val notifPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}

    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) notifPerm.launch(Manifest.permission.POST_NOTIFICATIONS)
        withContext(Dispatchers.IO) {
            try { Repo.refreshSubs() } catch (_: Exception) { }
            rel = try { Updater.check() } catch (_: Exception) { null }
        }
    }

    fun toggle() {
        when (status) {
            is VStatus.On, VStatus.Connecting -> SametVpnService.stop(ctx)
            else -> {
                if (sel == null) { go(Screen.Servers); return }
                val i = VpnService.prepare(ctx)
                if (i != null) vpnPerm.launch(i) else SametVpnService.start(ctx)
            }
        }
    }

    val accent by animateColorAsState(statusColor(status), tween(700), label = "accent")
    Column(
        Modifier.fillMaxSize()
            .background(Brush.verticalGradient(listOf(accent.copy(alpha = 0.10f), Bg, Bg)))
            .systemBarsPadding()
            .padding(horizontal = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Samet", color = TextMain, fontSize = 24.sp, fontWeight = FontWeight.Bold)
            Text("VPN", color = Green, fontSize = 24.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.weight(1f))
            IconButton(onClick = { go(Screen.Settings) }) { Icon(Icons.Rounded.Settings, "Ayarlar", tint = Muted) }
        }

        AnimatedVisibility(rel != null, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
            rel?.let { UpdateCard(it) }
        }

        Spacer(Modifier.weight(1f))
        ConnectButton(status) { toggle() }
        Spacer(Modifier.height(8.dp))
        StatusText(status)
        Spacer(Modifier.weight(1f))

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            StatCard(Icons.Rounded.ArrowDownward, "İndirme", down, totalDown, Green, Modifier.weight(1f))
            StatCard(Icons.Rounded.ArrowUpward, "Yükleme", up, totalUp, Blue, Modifier.weight(1f))
        }
        Spacer(Modifier.height(12.dp))

        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(Card)
                .clickable { go(Screen.Servers) }.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(42.dp).clip(CircleShape).background(Card2), contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.Dns, null, tint = accent)
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(sel?.name ?: "Sunucu ekle", color = TextMain, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(sel?.let { XrayConfig.parse(it.link)?.label } ?: "QR kod ya da bağlantı ile", color = Muted, fontSize = 13.sp, maxLines = 1)
            }
            if (sel != null) {
                PingChip(ping) {
                    ping = -3
                    scope.launch { ping = withContext(Dispatchers.IO) { Core.ping(sel) } }
                }
            }
            Icon(Icons.Rounded.ChevronRight, null, tint = Muted)
        }
        Spacer(Modifier.height(16.dp))
    }
}

fun statusColor(s: VStatus) = when (s) {
    is VStatus.On -> Green
    VStatus.Connecting -> Amber
    is VStatus.Error -> Red
    VStatus.Off -> Idle
}

@Composable
fun ConnectButton(status: VStatus, onClick: () -> Unit) {
    val color by animateColorAsState(statusColor(status), tween(650), label = "c")
    val inf = rememberInfiniteTransition(label = "inf")
    val spin by inf.animateFloat(0f, 360f, infiniteRepeatable(tween(1100, easing = LinearEasing)), label = "spin")
    val pulse by inf.animateFloat(0f, 1f, infiniteRepeatable(tween(2600, easing = LinearEasing)), label = "pulse")
    val breathe by inf.animateFloat(0.975f, 1.025f, infiniteRepeatable(tween(1900, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "br")
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val pressScale by animateFloatAsState(if (pressed) 0.9f else 1f, spring(dampingRatio = 0.45f, stiffness = 380f), label = "ps")
    val on = status is VStatus.On
    val ringAlpha by animateFloatAsState(if (on) 1f else 0f, tween(800), label = "ra")
    val arcAlpha by animateFloatAsState(if (status == VStatus.Connecting) 1f else 0f, tween(300), label = "aa")
    val breatheAmt by animateFloatAsState(if (on) 1f else 0f, tween(600), label = "ba")

    Box(Modifier.size(300.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val r0 = size.minDimension * 0.29f
            if (ringAlpha > 0f) for (i in 0 until 3) {
                val t = (pulse + i / 3f) % 1f
                drawCircle(color, radius = r0 * (1.12f + t * 0.62f), alpha = (1f - t) * 0.45f * ringAlpha, style = Stroke(2.dp.toPx()))
            }
            drawCircle(
                brush = Brush.radialGradient(listOf(color.copy(alpha = 0.32f), Color.Transparent), center = center, radius = r0 * 1.7f),
                radius = r0 * 1.7f, center = center,
            )
            val rr = r0 * 1.16f
            drawCircle(color.copy(alpha = 0.16f), radius = rr, style = Stroke(3.dp.toPx()))
            if (arcAlpha > 0f) {
                drawArc(
                    color, startAngle = spin, sweepAngle = 110f, useCenter = false,
                    topLeft = Offset(center.x - rr, center.y - rr), size = Size(rr * 2, rr * 2),
                    alpha = arcAlpha, style = Stroke(4.dp.toPx(), cap = StrokeCap.Round),
                )
            }
        }
        Box(
            Modifier.size(170.dp)
                .graphicsLayer {
                    val s = pressScale * (1f + (breathe - 1f) * breatheAmt)
                    scaleX = s; scaleY = s
                }
                .shadow(28.dp, CircleShape, ambientColor = color, spotColor = color)
                .clip(CircleShape)
                .background(Brush.linearGradient(listOf(color, color.copy(alpha = 0.55f).compositeOver(Card2))))
                .clickable(interaction, indication = null, onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Rounded.PowerSettingsNew, "Bağlan", tint = Color.White, modifier = Modifier.size(68.dp))
        }
    }
}

fun Color.compositeOver(bg: Color): Color {
    val a = alpha
    return Color(red * a + bg.red * (1 - a), green * a + bg.green * (1 - a), blue * a + bg.blue * (1 - a), 1f)
}

@Composable
fun StatusText(status: VStatus) {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(status) {
        while (status is VStatus.On) { now = System.currentTimeMillis(); delay(1000) }
    }
    val title = when (status) {
        is VStatus.On -> "Bağlı"
        VStatus.Connecting -> "Bağlanıyor…"
        is VStatus.Error -> "Bağlanamadı"
        VStatus.Off -> "Bağlı değil"
    }
    AnimatedContent(
        targetState = title,
        transitionSpec = {
            (slideInVertically(tween(320)) { it / 2 } + fadeIn(tween(320))) togetherWith
                (slideOutVertically(tween(260)) { -it / 2 } + fadeOut(tween(200)))
        },
        label = "st",
    ) { t ->
        Text(t, color = TextMain, fontSize = 26.sp, fontWeight = FontWeight.Bold)
    }
    val sub = when (status) {
        is VStatus.On -> {
            val sec = ((now - status.since) / 1000).coerceAtLeast(0)
            String.format("%02d:%02d:%02d", sec / 3600, (sec / 60) % 60, sec % 60)
        }
        is VStatus.Error -> status.msg
        VStatus.Connecting -> "Güvenli tünel kuruluyor"
        VStatus.Off -> "Korunmak için dokun"
    }
    Text(
        sub, color = if (status is VStatus.Error) Red else Muted, fontSize = 15.sp,
        textAlign = TextAlign.Center, modifier = Modifier.padding(top = 4.dp, start = 12.dp, end = 12.dp),
    )
}

@Composable
fun StatCard(icon: ImageVector, label: String, speed: Long, total: Long, tint: Color, modifier: Modifier) {
    val anim by animateFloatAsState(speed.toFloat(), tween(850, easing = FastOutSlowInEasing), label = "sp")
    Column(modifier.clip(RoundedCornerShape(22.dp)).background(Card).padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(28.dp).clip(CircleShape).background(tint.copy(alpha = 0.16f)), contentAlignment = Alignment.Center) {
                Icon(icon, null, tint = tint, modifier = Modifier.size(16.dp))
            }
            Spacer(Modifier.width(8.dp))
            Text(label, color = Muted, fontSize = 13.sp)
        }
        Spacer(Modifier.height(10.dp))
        Text(fmtSpeed(anim.toLong()), color = TextMain, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
        Text("Toplam ${fmtBytes(total)}", color = Muted, fontSize = 12.sp)
    }
}

@Composable
fun PingChip(ping: Long, onClick: () -> Unit) {
    val (txt, col) = when {
        ping == -3L -> "…" to Muted
        ping == -2L -> "Ping" to Muted
        ping < 0 -> "Yok" to Red
        ping < 150 -> "$ping ms" to Green
        ping < 400 -> "$ping ms" to Amber
        else -> "$ping ms" to Red
    }
    val c by animateColorAsState(col, tween(400), label = "pc")
    Box(
        Modifier.padding(end = 6.dp).clip(RoundedCornerShape(50)).background(c.copy(alpha = 0.14f))
            .clickable(onClick = onClick).padding(horizontal = 10.dp, vertical = 5.dp)
    ) {
        if (ping == -3L) CircularProgressIndicator(Modifier.size(14.dp), color = Muted, strokeWidth = 2.dp)
        else Text(txt, color = c, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
fun UpdateCard(rel: Updater.Rel) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var progress by remember { mutableFloatStateOf(-1f) }
    Column(
        Modifier.fillMaxWidth().padding(top = 8.dp).clip(RoundedCornerShape(20.dp))
            .background(Brush.horizontalGradient(listOf(Blue.copy(alpha = 0.35f), Card)))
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
            Icon(Icons.Rounded.SystemUpdate, null, tint = TextMain)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text("Yeni sürüm: ${rel.version}", color = TextMain, fontWeight = FontWeight.SemiBold)
                Text(if (progress >= 0f) "İndiriliyor… %${(progress * 100).toInt()}" else "Güncellemek için dokun", color = Muted, fontSize = 13.sp)
            }
        }
        if (progress >= 0f) {
            Spacer(Modifier.height(10.dp))
            val p by animateFloatAsState(progress, tween(300), label = "up")
            LinearProgressIndicator(progress = { p }, modifier = Modifier.fillMaxWidth(), color = Green, trackColor = Card2)
        }
    }
}
