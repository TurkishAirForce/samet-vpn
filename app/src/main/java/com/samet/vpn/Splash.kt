package com.samet.vpn

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.res.painterResource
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

/**
 * Opening scene: scattered stars fly together into a spinning globe, a light core ignites,
 * the shield rises out of it, and the name writes itself in. Tap to skip.
 */
@Composable
fun Splash(done: () -> Unit) {
    val n = 900
    // Target points on a sphere and random starting points far away.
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

    val gather = remember { Animatable(0f) }   // stars -> globe
    val core = remember { Animatable(0f) }     // light core flash
    val logo = remember { Animatable(0f) }     // shield rises
    val sweep = remember { Animatable(-0.3f) } // light sweep over title
    val exit = remember { Animatable(0f) }     // zoom-through ending
    val letters = remember { List(8) { Animatable(0f) } }
    val tag = remember { Animatable(0f) }
    var spin by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(Unit) {
        launch { var last = 0L; while (true) withFrameNanos { t -> if (last != 0L) spin += 0.9f * (t - last) / 1e9f; last = t } }
        launch { gather.animateTo(1f, tween(1500, easing = EaseOutExpo)) }
        delay(900)
        launch { core.animateTo(1f, tween(700, easing = LinearEasing)) }
        delay(250)
        launch { logo.animateTo(1f, spring(dampingRatio = 0.55f, stiffness = 140f)) }
        delay(250)
        letters.forEachIndexed { i, a -> launch { delay(55L * i); a.animateTo(1f, spring(dampingRatio = 0.5f, stiffness = 260f)) } }
        delay(450)
        launch { sweep.animateTo(1.3f, tween(900, easing = LinearEasing)) }
        tag.animateTo(1f, tween(500))
        delay(650)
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
            val ca = cos(spin); val sa = sin(spin); val tilt = 0.4f; val ct = cos(tilt); val st = sin(tilt)

            // Soft nebula behind
            drawCircle(Brush.radialGradient(listOf(Violet.copy(alpha = 0.25f * gather.value), Color.Transparent), c, r * 2.2f), r * 2.2f, c)

            for (i in 0 until n) {
                val g = ((gather.value - delays[i]) / (1f - delays[i])).coerceIn(0f, 1f)
                val x = target[i * 3]; val y = target[i * 3 + 1]; val z = target[i * 3 + 2]
                val x1 = x * ca + z * sa; val z1 = -x * sa + z * ca
                val y2 = y * ct - z1 * st; val z2 = y * st + z1 * ct
                val depth = ((z2 + 1f) / 2f)
                val tx = c.x + r * x1; val ty = c.y - r * y2
                val sx = c.x + r * start[i * 2]; val sy = c.y + r * start[i * 2 + 1]
                val px = sx + (tx - sx) * g; val py = sy + (ty - sy) * g
                val a = if (g < 1f) 0.25f + 0.6f * g else 0.06f + 0.85f * depth * depth
                val col = lerp(Violet, Mint, depth * g + (1 - g) * (i % 3) / 2f)
                drawCircle(col.copy(alpha = a), (0.7f + 1.8f * (if (g < 1f) 0.6f else depth)) * density, Offset(px, py))
            }

            // Light core
            if (core.value > 0f) {
                val k = core.value
                val flash = sin(PI.toFloat() * k)
                drawCircle(Brush.radialGradient(listOf(Color.White.copy(alpha = 0.9f * flash), Mint.copy(alpha = 0.5f * flash), Color.Transparent), c, r * (0.4f + k * 1.4f)),
                    r * (0.4f + k * 1.4f), c, blendMode = BlendMode.Screen)
                drawCircle(Mint.copy(alpha = (1f - k) * 0.8f), r * (0.2f + k * 1.6f), c,
                    style = androidx.compose.ui.graphics.drawscope.Stroke((1f - k) * 6.dp.toPx()))
            }
        }

        Image(
            painterResource(R.drawable.ic_fg), null,
            Modifier.align(Alignment.Center).offset(y = (-60).dp).size(150.dp).graphicsLayer {
                scaleX = 0.2f + 0.8f * logo.value; scaleY = scaleX
                alpha = logo.value.coerceIn(0f, 1f)
                translationY = (1f - logo.value) * 60f
                rotationY = (1f - logo.value) * 90f
                cameraDistance = 16f * density
            },
        )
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
                                brush = Brush.verticalGradient(listOf(Color.White, if (i >= 5) Mint else TextMain.copy(alpha = 0.85f))),
                                fontSize = 40.sp, fontWeight = FontWeight.Black,
                            ),
                            modifier = Modifier.graphicsLayer {
                                alpha = a.coerceIn(0f, 1f); translationY = (1f - a) * 50f
                                rotationX = (1f - a) * -80f; scaleX = 0.6f + 0.4f * a; scaleY = scaleX
                            },
                        )
                    }
                }
                // Light sweep across the name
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
