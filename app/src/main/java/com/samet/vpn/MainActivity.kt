package com.samet.vpn

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToDown
import androidx.compose.ui.input.pointer.pointerInput
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

// ---------- Palette ----------
val Bg = Color(0xFF04050D)
val TextMain = Color(0xFFF1F3FF)
val Muted = Color(0xFF8D93B5)
val Mint = Color(0xFF34F5B5)
val Cyan = Color(0xFF22D3EE)
val Violet = Color(0xFF8B5CF6)
val Pink = Color(0xFFF472B6)
val Amber = Color(0xFFFFB547)
val Red = Color(0xFFFF4D6D)
val Glass = Color.White.copy(alpha = 0.055f)
val GlassLine = Color.White.copy(alpha = 0.09f)

// kept for older call sites
val Green = Mint
val Blue = Violet
val Card = Color(0xFF0E1124)
val Card2 = Color(0xFF181C38)

fun statusColors(s: VStatus): Pair<Color, Color> = when (s) {
    is VStatus.On -> Mint to Cyan
    VStatus.Connecting -> Amber to Pink
    is VStatus.Error -> Red to Pink
    VStatus.Off -> Violet to Cyan
}

fun Modifier.glass(r: Dp = 24.dp) =
    this.clip(RoundedCornerShape(r)).background(Glass).border(1.dp, GlassLine, RoundedCornerShape(r))

enum class Tab(val title: String, val icon: ImageVector) {
    Home("Ana sayfa", Icons.Rounded.Home),
    Locations("Konumlar", Icons.Rounded.Public),
    Settings("Ayarlar", Icons.Rounded.Settings),
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MaterialTheme(
                colorScheme = darkColorScheme(
                    primary = Mint, onPrimary = Bg, secondary = Violet,
                    background = Bg, surface = Card, onSurface = TextMain, onBackground = TextMain,
                    surfaceVariant = Card2, onSurfaceVariant = Muted, error = Red,
                )
            ) { AppRoot() }
        }
    }
}

@Composable
fun AppRoot() {
    var splash by rememberSaveable { mutableStateOf(true) }
    val status by VpnState.status.collectAsState()
    val (a, b) = statusColors(status)
    val c1 by animateColorAsState(a, tween(1200), label = "bg1")
    val c2 by animateColorAsState(b, tween(1200), label = "bg2")

    val touch = remember { TouchState() }
    Box(Modifier.fillMaxSize().background(Bg).watchTouches(touch)) {
        AuroraBackground(c1, c2, touch)
        Crossfade(splash, animationSpec = tween(600), label = "splash") { s ->
            if (s) Splash { splash = false } else MainShell()
        }
    }
}

@Composable
fun MainShell() {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var apps by rememberSaveable { mutableStateOf(false) }
    BackHandler(apps || tab != 0) { if (apps) apps = false else tab = 0 }

    Box(Modifier.fillMaxSize()) {
        AnimatedContent(
            targetState = tab,
            transitionSpec = {
                val fwd = targetState > initialState
                (slideInHorizontally(tween(420, easing = FastOutSlowInEasing)) { if (fwd) it / 3 else -it / 3 } +
                    fadeIn(tween(420)) + scaleIn(tween(420), initialScale = 0.94f)) togetherWith
                    (slideOutHorizontally(tween(420, easing = FastOutSlowInEasing)) { if (fwd) -it / 3 else it / 3 } +
                        fadeOut(tween(260)) + scaleOut(tween(420), targetScale = 0.94f))
            },
            label = "tabs",
        ) { t ->
            when (Tab.entries[t]) {
                Tab.Home -> HomeScreen(openLocations = { tab = 1 })
                Tab.Locations -> LocationsScreen(onPicked = { tab = 0 })
                Tab.Settings -> SettingsScreen(onApps = { apps = true })
            }
        }
        AnimatedVisibility(
            visible = !apps,
            modifier = Modifier.align(Alignment.BottomCenter),
            enter = slideInVertically(spring(dampingRatio = 0.7f)) { it } + fadeIn(),
            exit = fadeOut(tween(150)),
        ) {
            NavBar(tab) { tab = it }
        }
        AnimatedVisibility(
            visible = apps,
            enter = slideInHorizontally(tween(380, easing = FastOutSlowInEasing)) { it } + fadeIn(),
            exit = slideOutHorizontally(tween(320, easing = FastOutSlowInEasing)) { it } + fadeOut(),
        ) {
            Box(Modifier.fillMaxSize().background(Bg.copy(alpha = 0.97f))) { AppsScreen { apps = false } }
        }
    }
}

@Composable
fun NavBar(selected: Int, onSelect: (Int) -> Unit) {
    Box(
        Modifier.navigationBarsPadding().padding(horizontal = 24.dp, vertical = 14.dp)
            .fillMaxWidth().height(66.dp).glass(33.dp).background(Bg.copy(alpha = 0.55f))
    ) {
        BoxWithConstraints(Modifier.fillMaxSize().padding(6.dp)) {
            val w = maxWidth / Tab.entries.size
            val x by animateDpAsState(w * selected, spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMediumLow), label = "ind")
            Box(
                Modifier.offset(x = x).width(w).fillMaxHeight().clip(RoundedCornerShape(28.dp))
                    .background(Brush.horizontalGradient(listOf(Mint.copy(alpha = 0.28f), Cyan.copy(alpha = 0.18f))))
                    .border(1.dp, Mint.copy(alpha = 0.35f), RoundedCornerShape(28.dp))
            )
            Row(Modifier.fillMaxSize()) {
                Tab.entries.forEachIndexed { i, t ->
                    val sel = i == selected
                    val scale by animateFloatAsState(if (sel) 1.15f else 1f, spring(dampingRatio = 0.4f), label = "s$i")
                    val col by animateColorAsState(if (sel) Mint else Muted, tween(300), label = "c$i")
                    Column(
                        Modifier.weight(1f).fillMaxHeight()
                            .clickable(remember { MutableInteractionSource() }, indication = null) { onSelect(i) },
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center,
                    ) {
                        Icon(t.icon, t.title, tint = col, modifier = Modifier.size(22.dp).graphicsLayer { scaleX = scale; scaleY = scale })
                        Text(t.title, color = col, fontSize = 11.sp, fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium)
                    }
                }
            }
        }
    }
}

private class Star(val x: Float, val y: Float, val r: Float, val phase: Float, val speed: Float)

/** Where the finger is on screen; filled by the root, read by the background. */
class TouchState {
    var pos by mutableStateOf<Offset?>(null)
    var drag = Offset.Zero
    val ripples = androidx.compose.runtime.mutableStateListOf<Pair<Offset, Long>>()
}

/** Watches every touch without taking it away from buttons and lists. */
fun Modifier.watchTouches(t: TouchState) = this.pointerInput(Unit) {
    awaitPointerEventScope {
        while (true) {
            val e = awaitPointerEvent(PointerEventPass.Initial)
            val ch = e.changes.firstOrNull() ?: continue
            if (ch.changedToDown()) {
                t.ripples.add(ch.position to System.nanoTime())
                if (t.ripples.size > 6) t.ripples.removeAt(0)
            }
            if (ch.pressed) { t.drag += ch.position - ch.previousPosition; t.pos = ch.position } else t.pos = null
        }
    }
}

@Composable
fun AuroraBackground(c1: Color, c2: Color, touch: TouchState) {
    val inf = rememberInfiniteTransition(label = "aurora")
    val t by inf.animateFloat(0f, (2 * PI).toFloat(), infiniteRepeatable(tween(20000, easing = LinearEasing)), label = "t")
    val stars = remember { List(110) { Star(Random.nextFloat(), Random.nextFloat(), Random.nextFloat() * 1.7f + 0.4f, Random.nextFloat() * 6.28f, Random.nextFloat()) } }

    // Parallax that follows the finger and glides back when released.
    var par by remember { mutableStateOf(Offset.Zero) }
    var glow by remember { mutableStateOf(Offset.Zero) }
    var glowA by remember { mutableFloatStateOf(0f) }
    var now by remember { mutableLongStateOf(System.nanoTime()) }
    LaunchedEffect(Unit) {
        while (true) {
            withFrameNanos { n ->
                now = n
                val target = touch.drag
                par += (target - par) * 0.10f
                touch.drag = touch.drag * (if (touch.pos != null) 0.985f else 0.90f)
                touch.pos?.let { glow += (it - glow) * 0.25f }
                glowA += ((if (touch.pos != null) 1f else 0f) - glowA) * 0.08f
            }
        }
    }

    Canvas(Modifier.fillMaxSize()) {
        val w = size.width; val h = size.height
        val maxShift = 70.dp.toPx()
        val p = Offset(par.x.coerceIn(-maxShift, maxShift), par.y.coerceIn(-maxShift, maxShift))
        fun blob(cx: Float, cy: Float, r: Float, c: Color, a: Float, depth: Float) {
            val o = Offset(cx + p.x * depth, cy + p.y * depth)
            drawCircle(Brush.radialGradient(listOf(c.copy(alpha = a), Color.Transparent), o, r), r, o)
        }
        blob(w * (0.25f + 0.25f * sin(t)), h * (0.18f + 0.08f * cos(2 * t)), w * 0.95f, c1, 0.26f, 0.35f)
        blob(w * (0.8f + 0.18f * cos(t)), h * (0.42f + 0.1f * sin(t)), w * 0.85f, c2, 0.20f, 0.55f)
        blob(w * (0.5f + 0.3f * sin(2 * t + 1f)), h * (0.92f + 0.05f * cos(t)), w * 0.9f, Violet, 0.16f, 0.25f)

        // Light under the finger
        if (glowA > 0.01f) {
            drawCircle(Brush.radialGradient(listOf(c1.copy(alpha = 0.28f * glowA), c2.copy(alpha = 0.08f * glowA), Color.Transparent), glow, 170.dp.toPx()),
                170.dp.toPx(), glow)
        }

        // Stars: nearer ones (bigger) move more; they drift away from the finger.
        val push = 90.dp.toPx()
        stars.forEach { s ->
            val depth = 0.3f + s.r / 2.1f
            var x = s.x * w + p.x * depth * 1.4f
            var y = ((s.y + (t / 6.2832f) * 0.06f * (0.4f + s.speed)) % 1f) * h + p.y * depth * 1.4f
            if (glowA > 0.01f) {
                val dx = x - glow.x; val dy = y - glow.y
                val d = kotlin.math.sqrt(dx * dx + dy * dy)
                if (d < push && d > 0.1f) { val k = (1f - d / push) * 28.dp.toPx() * glowA; x += dx / d * k; y += dy / d * k }
            }
            val a = 0.15f + 0.55f * (0.5f + 0.5f * sin(t * 7f + s.phase))
            val near = if (glowA > 0.01f) (1f - (kotlin.math.hypot(x - glow.x, y - glow.y) / (push * 1.6f))).coerceIn(0f, 1f) * glowA else 0f
            drawCircle(lerp(Color.White, c1, near).copy(alpha = (a + near * 0.4f).coerceAtMost(1f)), s.r * (1f + near * 1.4f), Offset(x, y))
        }

        // Touch ripples
        touch.ripples.forEach { (o, start) ->
            val k = ((now - start) / 900_000_000f).coerceIn(0f, 1f)
            if (k < 1f) {
                drawCircle(c1.copy(alpha = (1f - k) * 0.45f), 12.dp.toPx() + k * 120.dp.toPx(), o, style = androidx.compose.ui.graphics.drawscope.Stroke((1f - k) * 3.dp.toPx()))
                drawCircle(c2.copy(alpha = (1f - k) * 0.25f), 6.dp.toPx() + k * 70.dp.toPx(), o, style = androidx.compose.ui.graphics.drawscope.Stroke((1f - k) * 2.dp.toPx()))
            }
        }
    }
}

