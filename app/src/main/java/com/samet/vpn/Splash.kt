package com.samet.vpn

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

private val EaseOutExpo = CubicBezierEasing(0.16f, 1f, 0.3f, 1f)
private val EaseInOut = CubicBezierEasing(0.65f, 0f, 0.35f, 1f)

/**
 * Opening scene, drawn live: a comet traces the orbit, the globe fills with glowing liquid,
 * grid lines draw themselves, the satellite locks into place with a flash, then the name lands.
 * Tap anywhere to skip.
 */
@Composable
fun Splash(done: () -> Unit) {
    val orbit = remember { Animatable(0f) }     // comet tracing the orbit ring
    val fill = remember { Animatable(0f) }      // liquid rising in the globe
    val grid = remember { Animatable(0f) }      // meridian / parallels drawing
    val lock = remember { Animatable(0f) }      // satellite lock flash
    val title = remember { Animatable(0f) }
    val sweep = remember { Animatable(-0.3f) }
    val exit = remember { Animatable(0f) }
    val letters = remember { List(8) { Animatable(0f) } }
    var time by remember { mutableFloatStateOf(0f) }
    val sparks = remember { List(40) { floatArrayOf(Random.nextFloat() * 6.283f, 0.6f + Random.nextFloat() * 0.8f, Random.nextFloat()) } }

    LaunchedEffect(Unit) {
        launch { var last = 0L; while (true) withFrameNanos { t -> if (last != 0L) time += (t - last) / 1e9f; last = t } }
        launch { orbit.animateTo(1f, tween(1300, easing = EaseInOut)) }
        delay(350)
        launch { fill.animateTo(1f, tween(1300, easing = EaseOutExpo)) }
        delay(550)
        launch { grid.animateTo(1f, tween(800, easing = EaseInOut)) }
        delay(500)
        launch { lock.animateTo(1f, tween(900, easing = LinearEasing)) }
        delay(150)
        launch { title.animateTo(1f, tween(500)) }
        letters.forEachIndexed { i, a -> launch { delay(50L * i); a.animateTo(1f, spring(dampingRatio = 0.5f, stiffness = 260f)) } }
        delay(500)
        launch { sweep.animateTo(1.3f, tween(850, easing = LinearEasing)) }
        delay(1000)
        exit.animateTo(1f, tween(420, easing = CubicBezierEasing(0.7f, 0f, 0.84f, 0f)))
        done()
    }

    Box(
        Modifier.fillMaxSize()
            .clickable(remember { MutableInteractionSource() }, indication = null) { done() }
            .graphicsLayer { val s = 1f + exit.value * 0.5f; scaleX = s; scaleY = s; alpha = 1f - exit.value },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val u = size.minDimension / 108f * 0.95f               // logo unit (viewport 108)
            val c = Offset(center.x, center.y - 50.dp.toPx())
            val gr = 22f * u                                       // globe radius
            val ow = 35f * u; val oh = 11f * u                     // orbit half sizes
            val ovalTl = Offset(c.x - ow, c.y - oh); val ovalSz = Size(ow * 2, oh * 2)

            // Ambient glow grows with the fill
            drawCircle(Brush.radialGradient(listOf(Cyan.copy(alpha = 0.28f * fill.value), Violet.copy(alpha = 0.12f * fill.value), Color.Transparent), c, gr * 3.2f), gr * 3.2f, c)

            // Back half of the orbit
            rotate(-22f, c) {
                val sweepBack = (orbit.value * 360f - 180f).coerceIn(0f, 180f)
                if (sweepBack > 0f) drawArc(Violet.copy(alpha = 0.5f), 180f, sweepBack, false, ovalTl, ovalSz, style = Stroke(2.4f * u, cap = StrokeCap.Round))
            }

            // Globe outline, then liquid fill with a moving wave
            val circle = Path().apply { addOval(Rect(c, gr)) }
            drawCircle(Color.White.copy(alpha = 0.08f + 0.1f * orbit.value), gr, c, style = Stroke(1.5f * u))
            clipPath(circle) {
                drawRect(Color(0xFF0A1027), Offset(c.x - gr, c.y - gr), Size(gr * 2, gr * 2))
                val level = c.y + gr - fill.value * gr * 2.3f
                fun wave(amp: Float, speed: Float, phase: Float, col: Brush, alpha: Float) {
                    val p = Path(); p.moveTo(c.x - gr, c.y + gr)
                    var x = c.x - gr
                    while (x <= c.x + gr + 1f) {
                        val y = level + amp * sin((x - c.x) / gr * 3.2f + time * speed + phase)
                        p.lineTo(x, y); x += 2f
                    }
                    p.lineTo(c.x + gr, c.y + gr); p.close()
                    drawPath(p, col, alpha = alpha)
                }
                val grad = Brush.linearGradient(listOf(Mint, Cyan, Violet), Offset(c.x - gr, c.y - gr), Offset(c.x + gr, c.y + gr))
                wave(2.2f * u, 2.6f, 1.3f, grad, 0.55f)
                wave(1.6f * u, -3.4f, 0f, grad, 1f)
                // Grid lines drawn over the liquid
                val g = grid.value
                if (g > 0f) {
                    val dark = Color(0xFF0B1229).copy(alpha = 0.75f)
                    drawArc(dark, -90f, 360f * g, false, Offset(c.x - 9f * u, c.y - gr), Size(18f * u, gr * 2), style = Stroke(2f * u))
                    val half = gr * g
                    drawLine(dark, Offset(c.x - half, c.y), Offset(c.x + half, c.y), 2f * u)
                    val w = 18.4f * u * g
                    drawLine(dark.copy(alpha = 0.5f), Offset(c.x - w, c.y - 10f * u), Offset(c.x + w, c.y - 10f * u), 1.6f * u)
                    drawLine(dark.copy(alpha = 0.5f), Offset(c.x - w, c.y + 10f * u), Offset(c.x + w, c.y + 10f * u), 1.6f * u)
                }
                // Highlight
                drawArc(Color.White.copy(alpha = 0.5f * fill.value), 200f, 55f, false, Offset(c.x - gr * 0.72f, c.y - gr * 0.72f), Size(gr * 1.44f, gr * 1.44f),
                    style = Stroke(2.6f * u, cap = StrokeCap.Round))
            }

            // Front half of the orbit + comet head
            rotate(-22f, c) {
                val sweepFront = (orbit.value * 360f).coerceAtMost(180f)
                if (sweepFront > 0f) drawArc(Brush.horizontalGradient(listOf(Mint, Color.White), ovalTl.x, ovalTl.x + ow * 2), 0f, sweepFront, false, ovalTl, ovalSz,
                    style = Stroke(3f * u, cap = StrokeCap.Round))
                if (orbit.value < 1f || lock.value < 1f) {
                    // Comet: travels the full ring, then settles at the satellite spot (50°)
                    val ang = if (orbit.value < 1f) orbit.value * 360f else 360f + 50f * EaseInOut.transform(lock.value.coerceAtMost(0.5f) * 2f)
                    val a = Math.toRadians(ang.toDouble()).toFloat()
                    for (k in 0 until 10) {
                        val ta = a - k * 0.06f
                        val p = Offset(c.x + ow * cos(ta), c.y + oh * sin(ta))
                        drawCircle(Color.White.copy(alpha = (1f - k / 10f) * 0.9f), (4f - k * 0.3f) * u, p)
                    }
                }
                val sat = Offset(c.x + ow * cos(Math.toRadians(50.0).toFloat()), c.y + oh * sin(Math.toRadians(50.0).toFloat()))
                if (lock.value > 0.5f) {
                    val k = (lock.value - 0.5f) * 2f
                    drawCircle(Color.White, 4f * u, sat)
                    drawCircle(Mint.copy(alpha = (1f - k) * 0.9f), (4f + k * 26f) * u, sat, style = Stroke((1f - k) * 3f * u))
                    // Sparks
                    sparks.forEach { s ->
                        val d = (6f + k * 30f * s[1]) * u
                        drawCircle(if (s[2] > 0.5f) Mint else Color.White, (1f - k) * 1.6f * u, Offset(sat.x + d * cos(s[0]), sat.y + d * sin(s[0])), alpha = 1f - k)
                    }
                }
            }

            // Whole-logo flash at lock
            if (lock.value in 0.5f..1f) {
                val k = (lock.value - 0.5f) * 2f
                drawCircle(Brush.radialGradient(listOf(Color.White.copy(alpha = 0.5f * sin(PI.toFloat() * k)), Color.Transparent), c, gr * 2.2f), gr * 2.2f, c, blendMode = BlendMode.Screen)
            }
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.align(Alignment.Center).offset(y = 140.dp).graphicsLayer { alpha = title.value },
        ) {
            Box {
                Row {
                    "SametVPN".forEachIndexed { i, ch ->
                        val a = letters[i].value
                        Text(
                            ch.toString(),
                            style = TextStyle(
                                brush = Brush.verticalGradient(listOf(Color.White, if (i >= 5) Mint else TextMain.copy(alpha = 0.8f))),
                                fontSize = 40.sp, fontWeight = FontWeight.Black,
                            ),
                            modifier = Modifier.graphicsLayer {
                                alpha = a.coerceIn(0f, 1f)
                                translationY = (1f - a) * -40f
                                scaleX = 1.6f - 0.6f * a; scaleY = scaleX
                            },
                        )
                    }
                }
                Canvas(Modifier.matchParentSize()) {
                    val x = sweep.value * size.width
                    drawRect(Brush.linearGradient(listOf(Color.Transparent, Color.White.copy(alpha = 0.6f), Color.Transparent),
                        start = Offset(x - 60f, 0f), end = Offset(x + 60f, size.height)), blendMode = BlendMode.Screen)
                }
            }
            Spacer(Modifier.height(8.dp))
            Text("GİZLİ  ·  HIZLI  ·  ÖZGÜR", color = Muted, fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 4.sp)
        }
    }
}
