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
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

private val EaseOutExpo = CubicBezierEasing(0.16f, 1f, 0.3f, 1f)
val GoldLight = Color(0xFFFFE08A)
val Gold = Color(0xFFFF9F1C)

/** The winged-shield logo, on a 100-unit grid (same paths as the app icon). */
object Logo {
    private fun p(d: String) = PathParser().parsePathString(d).toPath()
    val wingL = p("M38,40 C27,37 15,42 8,52 C18,48 26,48 32,50 C22,52 16,58 13,65 C21,59 29,57 36,57 Z")
    val wingR = p("M62,40 C73,37 85,42 92,52 C82,48 74,48 68,50 C78,52 84,58 87,65 C79,59 71,57 64,57 Z")
    val shield = p("M50,26 L64,32 V47 C64,59 58,67 50,71 C42,67 36,59 36,47 V32 Z")
    val inner = p("M50,33 L58,37 V47 C58,55 54,60 50,63 C46,60 42,55 42,47 V37 Z")
}

/**
 * Opening scene: scattered stars fly together into a spinning globe, a golden core ignites,
 * the shield drops in, its wings unfold with a flap, light rays turn behind it, feathers drift,
 * and the name writes itself in. Tap to skip.
 */
@Composable
fun Splash(done: () -> Unit) {
    val n = 900
    val target = remember {
        FloatArray(n * 3).also { out ->
            val golden = (PI * (3 - sqrt(5.0))).toFloat()
            for (i in 0 until n) {
                val y = 1f - (i / (n - 1f)) * 2f; val r = sqrt(1f - y * y); val t = golden * i
                out[i * 3] = cos(t) * r; out[i * 3 + 1] = y; out[i * 3 + 2] = sin(t) * r
            }
        }
    }
    val start = remember {
        FloatArray(n * 2).also { for (i in 0 until n) { val a = Random.nextFloat() * 6.283f; val d = 1.6f + Random.nextFloat() * 2.4f; it[i * 2] = cos(a) * d; it[i * 2 + 1] = sin(a) * d } }
    }
    val delays = remember { FloatArray(n) { Random.nextFloat() * 0.35f } }
    val feathers = remember { List(16) { floatArrayOf(Random.nextFloat() * 2f - 1f, Random.nextFloat(), Random.nextFloat() * 6.28f, 0.5f + Random.nextFloat()) } }

    val gather = remember { Animatable(0f) }
    val core = remember { Animatable(0f) }
    val shieldIn = remember { Animatable(0f) }
    val wings = remember { Animatable(0f) }
    val rays = remember { Animatable(0f) }
    val shine = remember { Animatable(-0.4f) }
    val fall = remember { Animatable(0f) }
    val sweep = remember { Animatable(-0.3f) }
    val exit = remember { Animatable(0f) }
    val letters = remember { List(8) { Animatable(0f) } }
    val tag = remember { Animatable(0f) }
    var time by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(Unit) {
        launch { var last = 0L; while (true) withFrameNanos { t -> if (last != 0L) time += (t - last) / 1e9f; last = t } }
        launch { gather.animateTo(1f, tween(1500, easing = EaseOutExpo)) }
        delay(900)
        launch { core.animateTo(1f, tween(700, easing = LinearEasing)) }
        delay(200)
        launch { shieldIn.animateTo(1f, spring(dampingRatio = 0.5f, stiffness = 170f)) }
        launch { rays.animateTo(1f, tween(900)) }
        delay(300)
        launch { wings.animateTo(1f, spring(dampingRatio = 0.32f, stiffness = 120f)) } // overshoot = a flap
        launch { delay(250); fall.animateTo(1f, tween(2200, easing = LinearEasing)) }
        delay(350)
        launch { shine.animateTo(1.4f, tween(800, easing = LinearEasing)) }
        letters.forEachIndexed { i, a -> launch { delay(55L * i); a.animateTo(1f, spring(dampingRatio = 0.5f, stiffness = 260f)) } }
        delay(450)
        launch { sweep.animateTo(1.3f, tween(900, easing = LinearEasing)) }
        tag.animateTo(1f, tween(500))
        delay(700)
        exit.animateTo(1f, tween(450, easing = CubicBezierEasing(0.7f, 0f, 0.84f, 0f)))
        done()
    }

    Box(
        Modifier.fillMaxSize()
            .clickable(remember { MutableInteractionSource() }, indication = null) { done() }
            .graphicsLayer { val s = 1f + exit.value * 0.6f; scaleX = s; scaleY = s; alpha = 1f - exit.value },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val r = size.minDimension * 0.34f
            val c = Offset(center.x, center.y - 60.dp.toPx())
            val spin = time * 0.9f
            val ca = cos(spin); val sa = sin(spin); val tilt = 0.4f; val ct = cos(tilt); val st = sin(tilt)

            drawCircle(Brush.radialGradient(listOf(Violet.copy(alpha = 0.25f * gather.value), Color.Transparent), c, r * 2.2f), r * 2.2f, c)

            // Light rays turning behind the logo
            if (rays.value > 0f) {
                rotate(time * 12f, c) {
                    for (k in 0 until 14) {
                        rotate(k * (360f / 14), c) {
                            drawPath(androidx.compose.ui.graphics.Path().apply {
                                moveTo(c.x, c.y); lineTo(c.x - r * 0.12f, c.y - r * 1.9f); lineTo(c.x + r * 0.12f, c.y - r * 1.9f); close()
                            }, Brush.radialGradient(listOf(GoldLight.copy(alpha = 0.22f * rays.value), Color.Transparent), c, r * 1.9f))
                        }
                    }
                }
            }

            // Star globe
            val dim = 1f - 0.45f * shieldIn.value
            for (i in 0 until n) {
                val g = ((gather.value - delays[i]) / (1f - delays[i])).coerceIn(0f, 1f)
                val x = target[i * 3]; val y = target[i * 3 + 1]; val z = target[i * 3 + 2]
                val x1 = x * ca + z * sa; val z1 = -x * sa + z * ca
                val y2 = y * ct - z1 * st; val z2 = y * st + z1 * ct
                val depth = (z2 + 1f) / 2f
                val tx = c.x + r * x1; val ty = c.y - r * y2
                val sx = c.x + r * start[i * 2]; val sy = c.y + r * start[i * 2 + 1]
                val px = sx + (tx - sx) * g; val py = sy + (ty - sy) * g
                val a = (if (g < 1f) 0.25f + 0.6f * g else 0.06f + 0.85f * depth * depth) * dim
                val col = lerp(Violet, Mint, depth * g + (1 - g) * (i % 3) / 2f)
                drawCircle(col.copy(alpha = a), (0.7f + 1.8f * (if (g < 1f) 0.6f else depth)) * density, Offset(px, py))
            }

            // Golden core flash
            if (core.value > 0f) {
                val k = core.value; val flash = sin(PI.toFloat() * k)
                drawCircle(Brush.radialGradient(listOf(Color.White.copy(alpha = 0.9f * flash), GoldLight.copy(alpha = 0.5f * flash), Color.Transparent), c, r * (0.4f + k * 1.4f)),
                    r * (0.4f + k * 1.4f), c, blendMode = BlendMode.Screen)
                drawCircle(GoldLight.copy(alpha = (1f - k) * 0.8f), r * (0.2f + k * 1.6f), c, style = Stroke((1f - k) * 6.dp.toPx()))
            }

            // Winged shield
            if (shieldIn.value > 0f) {
                val u = r * 2.1f / 84f
                val goldBrush = Brush.linearGradient(listOf(GoldLight, Gold), Offset(8f, 26f), Offset(92f, 71f))
                val sx = shine.value * 100f
                val shineBrush = Brush.linearGradient(listOf(Color.Transparent, Color.White.copy(alpha = 0.75f), Color.Transparent), Offset(sx - 14f, 20f), Offset(sx + 14f, 75f))
                translate(c.x - 50f * u, c.y - 50f * u) {
                    scale(u, u, Offset.Zero) {
                        val w = wings.value
                        // wings: folded down behind the shield, then open with a flap
                        rotate(70f * (1f - w), Offset(38f, 48f)) {
                            scale(0.15f + 0.85f * w.coerceIn(0f, 1.2f), 1f, Offset(38f, 48f)) {
                                drawPath(Logo.wingL, goldBrush, alpha = w.coerceIn(0f, 1f))
                                drawPath(Logo.wingL, shineBrush)
                            }
                        }
                        rotate(-70f * (1f - w), Offset(62f, 48f)) {
                            scale(0.15f + 0.85f * w.coerceIn(0f, 1.2f), 1f, Offset(62f, 48f)) {
                                drawPath(Logo.wingR, goldBrush, alpha = w.coerceIn(0f, 1f))
                                drawPath(Logo.wingR, shineBrush)
                            }
                        }
                        val s = shieldIn.value
                        scale(0.3f + 0.7f * s, 0.3f + 0.7f * s, Offset(50f, 48f)) {
                            translate(0f, (1f - s) * -30f) {
                                drawPath(Logo.shield, goldBrush, alpha = s.coerceIn(0f, 1f))
                                drawPath(Logo.inner, Color(0xFF0B1229), alpha = s.coerceIn(0f, 1f))
                                drawPath(Logo.shield, shineBrush)
                            }
                        }
                    }
                }
            }

            // Drifting golden feathers
            if (fall.value > 0f && fall.value < 1f) {
                feathers.forEach { f ->
                    val t = fall.value
                    val fx = c.x + f[0] * r * 1.1f + sin(t * 6f + f[2]) * 14.dp.toPx()
                    val fy = c.y + (t * f[3]) * r * 1.6f - r * 0.1f
                    rotate(sin(t * 5f + f[2]) * 40f, Offset(fx, fy)) {
                        drawOval(GoldLight.copy(alpha = (1f - t) * 0.85f), Offset(fx - 2.dp.toPx(), fy - 6.dp.toPx()),
                            androidx.compose.ui.geometry.Size(4.dp.toPx(), 12.dp.toPx()))
                    }
                }
            }
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.align(Alignment.Center).offset(y = 150.dp),
        ) {
            Box {
                Row {
                    "SametVPN".forEachIndexed { i, ch ->
                        val a = letters[i].value
                        Text(
                            ch.toString(),
                            style = TextStyle(
                                brush = Brush.verticalGradient(listOf(Color.White, if (i >= 5) GoldLight else TextMain.copy(alpha = 0.85f))),
                                fontSize = 40.sp, fontWeight = FontWeight.Black,
                            ),
                            modifier = Modifier.graphicsLayer {
                                alpha = a.coerceIn(0f, 1f); translationY = (1f - a) * 50f
                                rotationX = (1f - a) * -80f; scaleX = 0.6f + 0.4f * a; scaleY = scaleX
                            },
                        )
                    }
                }
                Canvas(Modifier.matchParentSize()) {
                    val x = sweep.value * size.width
                    drawRect(Brush.linearGradient(listOf(Color.Transparent, Color.White.copy(alpha = 0.55f), Color.Transparent),
                        start = Offset(x - 60f, 0f), end = Offset(x + 60f, size.height)), blendMode = BlendMode.Screen)
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(
                "GİZLİ  ·  HIZLI  ·  ÖZGÜR", color = Muted, fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 4.sp,
                modifier = Modifier.graphicsLayer { alpha = tag.value; translationY = (1f - tag.value) * 20f },
            )
        }
    }
}
