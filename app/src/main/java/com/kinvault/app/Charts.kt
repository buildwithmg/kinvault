package com.kinvault.app

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Runs 0 -> 1 whenever [key] changes. */
@Composable
private fun rememberReveal(key: Any?, ms: Int = KinMotion.Data): Float {
    val p = remember { Animatable(0f) }
    LaunchedEffect(key) { p.snapTo(0f); p.animateTo(1f, tween(ms, easing = FastOutSlowInEasing)) }
    return p.value
}

data class RingSeg(val color: Color, val frac: Float)

/** Segmented ring with a big number in the middle. Each arc fills in proportion to its [RingSeg.frac]. */
@Composable
fun ScoreRing(
    segs: List<RingSeg>, big: String, small: String, modifier: Modifier = Modifier,
    bigColor: Color = Ink, smallColor: Color = Muted, stroke: Dp = 16.dp, trackAlpha: Float = .32f,
    bigSize: androidx.compose.ui.unit.TextUnit = 40.sp, smallSize: androidx.compose.ui.unit.TextUnit = 12.sp,
) {
    val p = rememberReveal(segs.map { it.frac })
    Box(modifier, contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val sw = stroke.toPx()
            val d = minOf(size.width, size.height) - sw
            val tl = Offset((size.width - d) / 2, (size.height - d) / 2)
            val n = segs.size.coerceAtLeast(1)
            val seg = 360f / n
            val gap = 14f
            segs.forEachIndexed { i, s ->
                val start = -90f + i * seg + gap / 2
                val span = seg - gap
                drawArc(s.color.copy(alpha = trackAlpha), start, span, false, tl, Size(d, d), style = Stroke(sw, cap = StrokeCap.Round))
                val fill = span * s.frac.coerceIn(0f, 1f) * p
                if (fill > 1f) drawArc(s.color, start, fill, false, tl, Size(d, d), style = Stroke(sw, cap = StrokeCap.Round))
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(big, color = bigColor, fontSize = bigSize, fontWeight = FontWeight.ExtraBold, maxLines = 1)
            Text(small, color = smallColor, fontSize = smallSize, maxLines = 1)
        }
    }
}

/** Vertical bars that grow in; the last bar is highlighted. */
@Composable
fun BarChart(
    values: List<Float>, labels: List<String>, modifier: Modifier = Modifier,
    barColor: Color = Sky, highlight: Brush = LimeBrush, valueLabel: (Float) -> String = { "%,.0f".format(it) },
) {
    val p = rememberReveal(values)
    val max = (values.maxOrNull() ?: 0f).coerceAtLeast(1f)
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        values.forEachIndexed { i, v ->
            val last = i == values.lastIndex
            Column(Modifier.weight(1f).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.BottomCenter) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxHeight(((v / max) * p).coerceIn(0.02f, 1f) * .9f + .04f), verticalArrangement = Arrangement.Bottom) {
                        if (last && v > 0) Text(valueLabel(v), fontSize = 10.sp, fontWeight = FontWeight.Bold, color = Ink,
                            modifier = Modifier.clip(RoundedCornerShape(8.dp)).background(Color.White).padding(horizontal = 5.dp, vertical = 1.dp))
                        Spacer(Modifier.height(3.dp))
                        Box(
                            Modifier.fillMaxWidth(.62f).weight(1f, fill = true).clip(RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp, bottomStart = 4.dp, bottomEnd = 4.dp))
                                .background(if (last) highlight else Brush.verticalGradient(listOf(barColor, barColor.copy(alpha = .55f)))),
                        )
                    }
                }
                Text(labels.getOrElse(i) { "" }, fontSize = 10.sp, color = Muted, modifier = Modifier.padding(top = 4.dp), maxLines = 1)
            }
        }
    }
}

/** Donut with rounded segments. Parts are drawn in proportion; [colors] cycle. */
@Composable
fun DonutChart(
    parts: List<Float>, colors: List<Color>, modifier: Modifier = Modifier, stroke: Dp = 22.dp,
    center: @Composable () -> Unit = {},
) {
    val p = rememberReveal(parts)
    val total = parts.sum().coerceAtLeast(0.0001f)
    Box(modifier, contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val sw = stroke.toPx()
            val d = minOf(size.width, size.height) - sw
            val tl = Offset((size.width - d) / 2, (size.height - d) / 2)
            drawArc(Color(0xFFE6E9DC), 0f, 360f, false, tl, Size(d, d), style = Stroke(sw))
            var a = -90f
            val gap = if (parts.size > 1) 6f else 0f
            parts.forEachIndexed { i, v ->
                val sweep = v / total * 360f * p
                if (sweep > gap + 1f) drawArc(colors[i % colors.size], a + gap / 2, sweep - gap, false, tl, Size(d, d), style = Stroke(sw, cap = StrokeCap.Round))
                a += v / total * 360f * p
            }
        }
        center()
    }
}

/** Smooth line with a soft area fill and a marked last point (like the heart-rate chart in the reference). */
@Composable
fun LineChart(values: List<Float>, modifier: Modifier = Modifier, color: Color = Olive, fill: Color = Lime) {
    val p = rememberReveal(values)
    Canvas(modifier) {
        if (values.isEmpty()) return@Canvas
        val padTop = 14.dp.toPx(); val padBottom = 8.dp.toPx(); val padX = 10.dp.toPx()
        val w = size.width - padX * 2; val h = size.height - padTop - padBottom
        val lo = values.min(); val hi = values.max()
        val span = (hi - lo).takeIf { it > 0.0001f } ?: 1f
        fun x(i: Int) = padX + if (values.size == 1) w / 2 else i * (w / (values.size - 1))
        fun y(v: Float) = padTop + h - ((v - lo) / span) * h * .85f - h * .075f
        // faint guide lines
        for (g in 0..3) drawLine(Color(0x14000000), Offset(0f, padTop + g * h / 3), Offset(size.width, padTop + g * h / 3), 1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 10f)))
        val path = Path().apply {
            moveTo(x(0), y(values[0]))
            for (i in 1 until values.size) {
                val mx = (x(i - 1) + x(i)) / 2
                cubicTo(mx, y(values[i - 1]), mx, y(values[i]), x(i), y(values[i]))
            }
        }
        clipRect(right = size.width * p) {
            if (values.size > 1) {
                val area = Path().apply {
                    addPath(path); lineTo(x(values.lastIndex), size.height); lineTo(x(0), size.height); close()
                }
                drawPath(area, Brush.verticalGradient(listOf(fill.copy(alpha = .45f), Color.Transparent)))
                drawPath(path, color, style = Stroke(3.dp.toPx(), cap = StrokeCap.Round))
            }
            values.forEachIndexed { i, v ->
                val last = i == values.lastIndex
                drawCircle(Color.White, if (last) 7.dp.toPx() else 4.dp.toPx(), Offset(x(i), y(v)))
                drawCircle(if (last) Ink else color, if (last) 4.5.dp.toPx() else 2.5.dp.toPx(), Offset(x(i), y(v)))
            }
        }
        val lx = x(values.lastIndex)
        drawLine(Ink.copy(alpha = .5f), Offset(lx, y(values.last()) + 8.dp.toPx()), Offset(lx, size.height - padBottom), 1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f)), alpha = p)
    }
}

@Composable
fun LegendDot(color: Color, label: String, value: String? = null) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 2.dp)) {
        Box(Modifier.size(10.dp).clip(CircleShape).background(color))
        Spacer(Modifier.width(8.dp))
        Text(label, fontSize = 12.sp, modifier = Modifier.weight(1f), maxLines = 1)
        if (value != null) Text(value, fontSize = 12.sp, fontWeight = FontWeight.Bold)
    }
}

/** Titled white card used to hold a chart. */
@Composable
fun ChartCard(title: String, subtitle: String? = null, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    WhiteCard(modifier.padding(vertical = 4.dp).fadeInUp()) {
        Text(title, fontWeight = FontWeight.Bold, fontSize = 15.sp)
        if (subtitle != null) Text(subtitle, color = Muted, fontSize = 12.sp)
        Spacer(Modifier.height(10.dp))
        content()
    }
}
