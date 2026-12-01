package com.samet.vpn

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableIntStateOf
import kotlinx.coroutines.delay
import kotlin.random.Random
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import kotlin.math.PI
import kotlin.math.acos
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/** Easter egg trigger shared between the title and the globe. */
object Egg {
    val summon = kotlinx.coroutines.flow.MutableStateFlow(0L)
}

/** Rough centre (lat, lon) of countries, for pins on the globe. */
object Geo {
    val coords = mapOf(
        "TR" to (39.0 to 35.0), "DE" to (51.0 to 10.0), "NL" to (52.3 to 5.3), "US" to (39.0 to -98.0),
        "GB" to (54.0 to -2.0), "FR" to (46.5 to 2.5), "FI" to (62.0 to 26.0), "JP" to (36.0 to 138.0),
        "CA" to (56.0 to -106.0), "SG" to (1.35 to 103.8), "CH" to (46.8 to 8.2), "SE" to (62.0 to 15.0),
        "PL" to (52.0 to 19.0), "RO" to (46.0 to 25.0), "NO" to (61.0 to 9.0), "IT" to (42.8 to 12.5),
        "ES" to (40.4 to -3.7), "AT" to (47.5 to 14.5), "BE" to (50.5 to 4.5), "IE" to (53.4 to -8.0),
        "CZ" to (49.8 to 15.5), "BG" to (42.7 to 25.5), "AU" to (-25.0 to 134.0), "IN" to (21.0 to 78.0),
        "BR" to (-10.0 to -52.0), "MX" to (23.0 to -102.0), "KR" to (36.5 to 127.8), "HK" to (22.3 to 114.2),
        "AE" to (24.0 to 54.0), "RU" to (60.0 to 90.0), "UA" to (49.0 to 32.0), "DK" to (56.0 to 10.0),
        "PT" to (39.5 to -8.0), "HU" to (47.2 to 19.5), "GR" to (39.0 to 22.0), "LT" to (55.2 to 23.9),
        "LV" to (56.9 to 24.6), "EE" to (58.6 to 25.0), "IS" to (65.0 to -18.0), "ZA" to (-29.0 to 24.0),
        "AR" to (-34.0 to -64.0), "CL" to (-35.7 to -71.5), "TW" to (23.7 to 121.0), "IL" to (31.0 to 35.0),
        "CY" to (35.1 to 33.4), "MD" to (47.4 to 28.4), "RS" to (44.0 to 21.0), "GE" to (42.3 to 43.4),
        "AZ" to (40.1 to 47.6), "KZ" to (48.0 to 68.0), "EG" to (26.8 to 30.8), "NG" to (9.1 to 8.7),
        "ID" to (-2.5 to 118.0), "MY" to (4.2 to 101.9), "TH" to (15.9 to 100.9), "VN" to (14.1 to 108.3),
        "PH" to (12.9 to 121.8), "NZ" to (-41.0 to 174.0), "LU" to (49.8 to 6.1), "SK" to (48.7 to 19.7),
        "SI" to (46.2 to 14.9), "HR" to (45.1 to 15.2), "AL" to (41.2 to 20.2),
    )

    fun vec(cc: String?): FloatArray? {
        val (lat, lon) = coords[cc?.uppercase()] ?: return null
        val la = Math.toRadians(lat); val lo = Math.toRadians(lon)
        return floatArrayOf((cos(la) * sin(lo)).toFloat(), sin(la).toFloat(), (cos(la) * cos(lo)).toFloat())
    }
}

private fun fibonacciSphere(n: Int): FloatArray {
    val out = FloatArray(n * 3)
    val golden = (PI * (3 - sqrt(5.0))).toFloat()
    for (i in 0 until n) {
        val y = 1f - (i / (n - 1f)) * 2f
        val r = sqrt(1f - y * y)
        val t = golden * i
        out[i * 3] = cos(t) * r; out[i * 3 + 1] = y; out[i * 3 + 2] = sin(t) * r
    }
    return out
}

@Composable
fun Globe(status: VStatus, serverCc: String?, modifier: Modifier, onClick: () -> Unit) {
    val (ta, tb) = statusColors(status)
    val c1 by animateColorAsState(ta, tween(800), label = "g1")
    val c2 by animateColorAsState(tb, tween(800), label = "g2")
    val on = status is VStatus.On
    val connecting = status == VStatus.Connecting

    // Spin with smoothly changing speed (rad/s).
    val speed by animateFloatAsState(if (connecting) 1.6f else if (on) 0.16f else 0.3f, tween(1400, easing = FastOutSlowInEasing), label = "sp")
    var angle by remember { mutableFloatStateOf(-0.6f) }
    var clock by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        var last = 0L
        while (true) {
            withFrameNanos { t ->
                if (last != 0L) {
                    val dt = (t - last) / 1_000_000_000f
                    angle += speed * dt; clock += dt
                }
                last = t
            }
        }
    }

    // Easter eggs: now and then a comet or a little UFO visits the globe.
    // Tapping the SametVPN title 7 times summons the UFO right away.
    var eggType by remember { mutableIntStateOf(-1) }
    var eggStart by remember { mutableFloatStateOf(0f) }
    val summon by Egg.summon.collectAsState()
    LaunchedEffect(Unit) {
        while (true) {
            delay(Random.nextLong(25_000, 70_000))
            eggType = if (Random.nextFloat() < 0.3f) 1 else 0
            eggStart = clock
        }
    }
    LaunchedEffect(summon) { if (summon > 0) { eggType = 1; eggStart = clock } }

    val inf = rememberInfiniteTransition(label = "globe")
    val pulse by inf.animateFloat(0f, 1f, infiniteRepeatable(tween(2000, easing = LinearEasing)), label = "pulse")
    val travel by inf.animateFloat(0f, 1f, infiniteRepeatable(tween(1700, easing = FastOutSlowInEasing)), label = "travel")
    val orbit by inf.animateFloat(0f, (2 * PI).toFloat(), infiniteRepeatable(tween(5200, easing = LinearEasing)), label = "orbit")
    val shine by inf.animateFloat(0f, 360f, infiniteRepeatable(tween(7000, easing = LinearEasing)), label = "shine")

    val arcA by animateFloatAsState(if (on) 1f else 0f, tween(1000), label = "arc")
    val orbitA by animateFloatAsState(if (connecting || on) 1f else 0.25f, tween(800), label = "oa")
    val intro = remember { Animatable(0f) }
    LaunchedEffect(Unit) { intro.animateTo(1f, tween(1800, easing = FastOutSlowInEasing)) }

    val burst = remember { Animatable(1f) }
    var prev by remember { mutableStateOf(status) }
    LaunchedEffect(status) {
        if (status is VStatus.On && prev == VStatus.Connecting) { burst.snapTo(0f); burst.animateTo(1f, tween(1300, easing = FastOutSlowInEasing)) }
        prev = status
    }

    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val press by animateFloatAsState(if (pressed) 0.93f else 1f, spring(dampingRatio = 0.45f, stiffness = 380f), label = "press")

    val pts = remember { fibonacciSphere(1000) }
    val home = remember { Geo.vec("TR")!! }
    val srv = Geo.vec(serverCc)

    Canvas(
        modifier.graphicsLayer { scaleX = press * (0.85f + 0.15f * intro.value); scaleY = scaleX; alpha = intro.value }
            .clickable(interaction, indication = null, onClick = onClick)
    ) {
        val r = size.minDimension * 0.36f
        val c = center
        val tilt = 0.42f
        val ct = cos(tilt); val st = sin(tilt)
        val ca = cos(angle); val sa = sin(angle)
        fun proj(x: Float, y: Float, z: Float, scale: Float = 1f): Triple<Float, Float, Float> {
            val x1 = x * ca + z * sa
            val z1 = -x * sa + z * ca
            val y2 = y * ct - z1 * st
            val z2 = y * st + z1 * ct
            return Triple(c.x + r * scale * x1, c.y - r * scale * y2, z2)
        }

        // Atmosphere
        drawCircle(Brush.radialGradient(listOf(c1.copy(alpha = 0.38f), c2.copy(alpha = 0.10f), Color.Transparent), c, r * 1.6f), r * 1.6f, c)
        // Sphere body with light from top-left
        drawCircle(
            Brush.radialGradient(listOf(c2.copy(alpha = 0.22f), Color(0xFF0A0F24), Bg), Offset(c.x - r * 0.4f, c.y - r * 0.45f), r * 1.5f),
            r, c,
        )

        // Back orbit half
        val ow = r * 1.42f; val oh = r * 0.34f
        rotate(-18f, c) {
            drawOval(c1.copy(alpha = 0.12f * orbitA), Offset(c.x - ow, c.y - oh), Size(ow * 2, oh * 2), style = Stroke(1.5f))
        }

        // Dots
        val n = pts.size / 3
        for (i in 0 until n) {
            val p = proj(pts[i * 3], pts[i * 3 + 1], pts[i * 3 + 2])
            if (p.third < -0.2f) continue
            val reveal = ((intro.value * 1.5f) - (i / n.toFloat()) * 0.5f).coerceIn(0f, 1f)
            val depth = ((p.third + 0.2f) / 1.2f).coerceIn(0f, 1f)
            drawCircle(
                lerp(c2, c1, depth).copy(alpha = (0.08f + 0.8f * depth * depth) * reveal),
                radius = (0.6f + 1.9f * depth) * density,
                center = Offset(p.first, p.second),
            )
        }

        // Rim light
        rotate(shine, c) {
            drawCircle(Brush.sweepGradient(listOf(Color.Transparent, c1.copy(alpha = 0.9f), Color.Transparent, c2.copy(alpha = 0.5f), Color.Transparent), c),
                r, c, style = Stroke(2f * density))
        }

        // Home pin (Türkiye): a floating map marker with a light beam and ripples on the surface.
        val hp = proj(home[0], home[1], home[2])
        if (hp.third > 0.02f) {
            val face = hp.third.coerceIn(0f, 1f)
            val o = Offset(hp.first, hp.second)
            val dp = density
            // ripples lying flat on the globe
            for (k in 0 until 3) {
                val t = (pulse + k / 3f) % 1f
                val rw = (5f + t * 26f) * dp; val rh = rw * (0.25f + 0.3f * face)
                drawOval(c1.copy(alpha = (1f - t) * 0.65f * face), Offset(o.x - rw, o.y - rh), Size(rw * 2, rh * 2), style = Stroke(1.6f * dp))
            }
            drawOval(Color.Black.copy(alpha = 0.35f * face), Offset(o.x - 6f * dp, o.y - 2f * dp), Size(12f * dp, 4f * dp))
            val bob = sin(clock * 3f) * 2.5f * dp
            val head = Offset(o.x, o.y - (19f * dp) + bob)
            // light beam from the ground
            drawRect(Brush.verticalGradient(listOf(Color.Transparent, c1.copy(alpha = 0.45f * face)), head.y, o.y),
                Offset(o.x - 1.2f * dp, head.y), Size(2.4f * dp, o.y - head.y))
            // glow
            drawCircle(Brush.radialGradient(listOf(c1.copy(alpha = 0.55f * face), Color.Transparent), head, 22f * dp), 22f * dp, head)
            // teardrop marker
            val r = 7.5f * dp
            val tip = Offset(o.x, o.y - 3f * dp + bob * 0.4f)
            val pin = Path().apply {
                moveTo(tip.x, tip.y)
                cubicTo(tip.x - r * 0.35f, tip.y - r * 0.9f, head.x - r * 1.05f, head.y + r * 0.75f, head.x - r, head.y)
                arcTo(androidx.compose.ui.geometry.Rect(head, r), 180f, 180f, false)
                cubicTo(head.x + r * 1.05f, head.y + r * 0.75f, tip.x + r * 0.35f, tip.y - r * 0.9f, tip.x, tip.y)
                close()
            }
            drawPath(pin, Brush.linearGradient(listOf(Color.White, c1, c2), Offset(head.x - r, head.y - r), Offset(tip.x + r, tip.y)), alpha = face)
            drawCircle(Color(0xFF0A1027).copy(alpha = face), r * 0.42f, head)
            drawCircle(Color.White.copy(alpha = face), r * 0.22f, head)
        }

        // Easter eggs
        val e = clock - eggStart
        if (eggType == 0 && e in 0f..3f) {
            // comet across the sky
            val k = e / 3f
            val p0 = Offset(-r * 0.2f, c.y - r * 1.3f); val p1 = Offset(size.width + r * 0.2f, c.y + r * 0.6f)
            val head = Offset(p0.x + (p1.x - p0.x) * k, p0.y + (p1.y - p0.y) * k)
            val dir = Offset(p1.x - p0.x, p1.y - p0.y) / kotlin.math.hypot(p1.x - p0.x, p1.y - p0.y)
            val tail = head - dir * (90f * density)
            drawLine(Brush.linearGradient(listOf(Color.Transparent, Color.White.copy(alpha = 0.9f)), tail, head), tail, head, 3f * density, cap = StrokeCap.Round)
            drawCircle(Brush.radialGradient(listOf(Color.White, c1.copy(alpha = 0f)), head, 8f * density), 8f * density, head)
        }
        if (eggType == 1 && e in 0f..6f) {
            // a tiny UFO flies in, beams the globe, and zips away
            val dp = density
            val hoverY = c.y - r * 1.25f
            val x = when {
                e < 1.6f -> -40f * dp + (c.x + 40f * dp) * FastOutSlowInEasing.transform(e / 1.6f)
                e < 4.2f -> c.x + sin((e - 1.6f) * 3f) * 6f * dp
                else -> c.x + (size.width + 60f * dp - c.x) * ((e - 4.2f) / 1.8f).let { it * it }
            }
            val y = hoverY + sin(clock * 4f) * 3f * dp - (if (e > 4.2f) (e - 4.2f) * 40f * dp else 0f)
            if (e in 1.8f..4.0f) {
                val ba = (minOf(e - 1.8f, 4.0f - e) * 3f).coerceIn(0f, 1f)
                val beam = Path().apply {
                    moveTo(x - 6f * dp, y + 6f * dp); lineTo(x + 6f * dp, y + 6f * dp)
                    lineTo(x + 26f * dp, c.y - r * 0.55f); lineTo(x - 26f * dp, c.y - r * 0.55f); close()
                }
                drawPath(beam, Brush.verticalGradient(listOf(Color(0xFFB4FFE4).copy(alpha = 0.55f * ba), Color.Transparent), y, c.y - r * 0.5f))
            }
            drawOval(Brush.linearGradient(listOf(Color(0xFFCFD6F5), Color(0xFF6B7398)), Offset(x, y - 6f * dp), Offset(x, y + 6f * dp)),
                Offset(x - 22f * dp, y - 5f * dp), Size(44f * dp, 11f * dp))
            drawArc(Brush.radialGradient(listOf(Color(0xFFB4FFE4), Color(0xFF34F5B5).copy(alpha = 0.6f)), Offset(x, y - 6f * dp), 12f * dp),
                180f, 180f, true, Offset(x - 11f * dp, y - 15f * dp), Size(22f * dp, 20f * dp))
            for (i in 0 until 5) {
                val on = ((clock * 6f).toInt() + i) % 5 == 0
                drawCircle(if (on) Color(0xFFFFE08A) else Color(0xFFFF9F1C).copy(alpha = 0.6f), 1.8f * dp, Offset(x - 14f * dp + i * 7f * dp, y + 1.5f * dp))
            }
        }

        // Connection arc to the server
        if (srv != null && arcA > 0f && !(srv contentEquals home)) {
            val steps = 48
            val path = Path(); var started = false
            var head: Triple<Float, Float, Float>? = null
            for (k in 0..steps) {
                val t = k / steps.toFloat()
                var x = home[0] * (1 - t) + srv[0] * t; var y = home[1] * (1 - t) + srv[1] * t; var z = home[2] * (1 - t) + srv[2] * t
                val len = sqrt(x * x + y * y + z * z).coerceAtLeast(0.001f)
                val lift = 1f + 0.32f * sin(PI.toFloat() * t)
                x = x / len * lift; y = y / len * lift; z = z / len * lift
                val p = proj(x, y, z)
                if (t <= arcA) { if (!started) { path.moveTo(p.first, p.second); started = true } else path.lineTo(p.first, p.second) }
                if (head == null && t >= travel) head = p
            }
            drawPath(path, Brush.linearGradient(listOf(Color.White.copy(alpha = 0.7f), c1)), style = Stroke(2.5f * density, cap = StrokeCap.Round))
            head?.let { hd ->
                if (arcA >= 1f) {
                    drawCircle(Brush.radialGradient(listOf(Color.White, c1.copy(alpha = 0f)), Offset(hd.first, hd.second), 10f * density), 10f * density, Offset(hd.first, hd.second))
                }
            }
        }
        if (srv != null && arcA > 0f) {
            val sp = proj(srv[0], srv[1], srv[2])
            if (sp.third > -0.1f) {
                val o = Offset(sp.first, sp.second)
                for (k in 0 until 2) {
                    val t = (pulse + k * 0.5f) % 1f
                    drawCircle(c1.copy(alpha = (1f - t) * 0.8f * arcA), (5f + t * 22f) * density, o, style = Stroke(2f * density))
                }
                drawCircle(c1, 5f * density * arcA, o)
                drawCircle(Color.White, 2.2f * density * arcA, o)
            }
        }

        // Front orbit half + satellites
        rotate(-18f, c) {
            drawArc(c1.copy(alpha = 0.55f * orbitA), 0f, 180f, false, Offset(c.x - ow, c.y - oh), Size(ow * 2, oh * 2), style = Stroke(1.8f * density))
            for (k in 0 until 3) {
                val a = orbit * (if (connecting) 2.5f else 1f) + k * (2 * PI / 3).toFloat()
                val front = sin(a) > 0
                val o = Offset(c.x + ow * cos(a), c.y + oh * sin(a))
                val al = orbitA * (if (front) 1f else 0.25f)
                drawCircle(Brush.radialGradient(listOf(Color.White.copy(alpha = al), c1.copy(alpha = 0f)), o, 9f * density), 9f * density, o)
            }
        }

        // Connect burst
        if (burst.value < 1f) {
            val b = burst.value
            drawCircle(c1.copy(alpha = (1f - b) * 0.9f), r * (1f + b * 0.9f), c, style = Stroke((1f - b) * 14f * density))
            for (k in 0 until 36) {
                val a = k * (2 * PI / 36).toFloat() + b
                val d = r * (1.05f + b * 0.8f)
                drawCircle(if (k % 2 == 0) c1 else Color.White, (1f - b) * 4f * density, Offset(c.x + d * cos(a), c.y + d * sin(a)), alpha = 1f - b)
            }
        }
    }
}

@Suppress("unused")
private fun angleBetween(a: FloatArray, b: FloatArray) = acos((a[0] * b[0] + a[1] * b[1] + a[2] * b[2]).coerceIn(-1f, 1f))
