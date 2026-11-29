package bot.seira.companion.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp
import bot.seira.companion.ui.theme.Seira
import bot.seira.companion.ui.theme.SeiraIcons
import bot.seira.companion.ui.theme.SeiraMotion
import bot.seira.companion.ui.theme.rememberReducedMotion
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin
import kotlinx.coroutines.coroutineScope

internal enum class LiveIconKind(val millis: Int) {
    BELL(600),
    CHECK(520),
    WARNING(600),
    OTHER(300),
}

internal object LiveRowIconRules {
    private val EaseOut = CubicBezierEasing(0f, 0f, 0.58f, 1f)
    private val Burst = CubicBezierEasing(0.2f, 0.7f, 0.3f, 1f)
    private val BELL_STEPS = floatArrayOf(0f, -16f, 14f, -9f, 5f, 0f)
    const val BELL_PEAK = 16f

    fun kindOf(icon: ImageVector): LiveIconKind = when (icon) {
        SeiraIcons.Bell -> LiveIconKind.BELL
        SeiraIcons.Check -> LiveIconKind.CHECK
        SeiraIcons.Warning -> LiveIconKind.WARNING
        else -> LiveIconKind.OTHER
    }

    /** The bell swings through 0, -16, 14, -9, 5 and 0 degrees, slowing down as it goes. */
    fun bellAngle(t: Float): Float {
        val position = EaseOut.transform(t.coerceIn(0f, 1f)) * (BELL_STEPS.size - 1)
        val index = floor(position).toInt().coerceAtMost(BELL_STEPS.size - 2)
        val part = position - index
        return BELL_STEPS[index] + (BELL_STEPS[index + 1] - BELL_STEPS[index]) * part
    }

    /** The two sound arcs fade in and out, the second one 60 ms after the first. */
    fun arcAlpha(t: Float, arc: Int, millis: Int = 600): Float {
        val local = EaseOut.transform(((t * millis - arc * 60f) / millis).coerceIn(0f, 1f))
        return if (local < 0.25f) local / 0.25f else 1f - (local - 0.25f) / 0.75f
    }

    /** The slowing-down progress that every effect of the tile follows. */
    fun pulseRamp(t: Float): Float = EaseOut.transform(t.coerceIn(0f, 1f))

    /** One beat: 1, then 1 plus [peak], then 1 again. */
    fun pulse(t: Float, peak: Float): Float = 1f + peak * (1f - abs(2f * pulseRamp(t) - 1f))

    /** How far a particle has flown, from 0 to 1. */
    fun burst(t: Float): Float = Burst.transform(t.coerceIn(0f, 1f))
}

private const val DOTS = 8

private fun path(vararg data: String): Path = Path().apply {
    for (d in data) addPath(PathParser().parsePathString(d).toPath())
}

private val BellBody = path("M6 16.5V11a6 6 0 1 1 12 0v5.5l1.5 2H4.5Z", "M10 20.5a2 2 0 0 0 4 0")
private val BellOff = path("M6 11a6 6 0 0 1 9.6-4.8M18 11v5.5l1.5 2H8", "M10 20.5a2 2 0 0 0 4 0")
private val ArcRight = path("M19.8 5a5.2 5.2 0 0 1 2 3.2")
private val ArcLeft = path("M4.2 5a5.2 5.2 0 0 0-2 3.2")
private val Slash = path("M3.5 3.5l17 17")
private val CheckMark = path("M7.5 12.5l3 3 6-6.5")
private val Triangle = path("M12 4 3.5 19h17Z")
private val Exclaim = path("M12 10v4")

private fun DrawScope.part(shape: Path, fraction: Float, color: Color, width: Float) {
    if (fraction <= 0.001f || color.alpha <= 0f) return
    val measure = PathMeasure().apply { setPath(shape, false) }
    val piece = Path()
    measure.getSegment(0f, measure.length * fraction.coerceAtMost(1f), piece, true)
    drawPath(piece, color, style = Stroke(width, cap = StrokeCap.Round, join = StrokeJoin.Round))
}

private fun DrawScope.line(shape: Path, color: Color, width: Float) {
    if (color.alpha <= 0f) return
    drawPath(shape, color, style = Stroke(width, cap = StrokeCap.Round, join = StrokeJoin.Round))
}

/**
 * The icon tile of a row. It plays its own effect when the row switches on, and
 * never on first composition.
 */
@Composable
internal fun LiveRowIcon(icon: ImageVector, on: Boolean, modifier: Modifier = Modifier) {
    val colors = Seira.colors
    val reduced = rememberReducedMotion()
    val kind = LiveRowIconRules.kindOf(icon)
    val kindColor = when (kind) {
        LiveIconKind.CHECK -> colors.success
        LiveIconKind.WARNING -> colors.warning
        LiveIconKind.BELL, LiveIconKind.OTHER -> colors.accentText
    }
    val colorSpec = if (reduced) tween<Color>(0) else tween(SeiraMotion.SLOW)
    val ink by animateColorAsState(if (on) kindColor else colors.ink3, colorSpec, label = "tileInk")
    val tile by animateColorAsState(if (on) lerp(colors.s2, kindColor, 0.15f) else colors.s2, colorSpec, label = "tileFill")
    val fade = if (reduced) tween<Float>(0) else tween(SeiraMotion.BASE)
    val shown by animateFloatAsState(if (on) 1f else 0f, fade, label = "tileShown")
    val drawn by animateFloatAsState(
        if (on) 1f else 0f,
        if (reduced) tween(0) else tween(300, delayMillis = 70, easing = SeiraMotion.Ease),
        label = "tileStroke",
    )
    val triFill by animateFloatAsState(if (on) 1f else 0f, if (reduced) tween(0) else tween(SeiraMotion.SLOW), label = "tileTriangle")
    val effect = remember { Animatable(0f) }
    var settled by remember { mutableStateOf(false) }
    LaunchedEffect(on) {
        if (!settled) {
            settled = true
            return@LaunchedEffect
        }
        if (reduced || !on) return@LaunchedEffect
        coroutineScope {
            effect.snapTo(0f)
            effect.animateTo(1f, tween(kind.millis, easing = LinearEasing))
            effect.snapTo(0f)
        }
    }
    Box(modifier = modifier.size(30.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(30.dp)) {
            val unit = 1.dp.toPx()
            val t = effect.value
            val running = t > 0f && t < 1f
            withTransform({ scale(unit, unit, Offset.Zero) }) {
                if (kind == LiveIconKind.WARNING && running) {
                    val grow = 1f + 0.9f * LiveRowIconRules.pulseRamp(t)
                    withTransform({ scale(grow, grow, Offset(15f, 15f)) }) {
                        drawRoundRect(
                            colors.warningFill.copy(alpha = 0.5f * (1f - LiveRowIconRules.pulseRamp(t))),
                            size = Size(30f, 30f),
                            cornerRadius = CornerRadius(9f),
                        )
                    }
                }
                drawRoundRect(tile, size = Size(30f, 30f), cornerRadius = CornerRadius(9f))
                if (kind != LiveIconKind.OTHER) {
                    withTransform({
                        translate(6f, 6f)
                        scale(0.75f, 0.75f, Offset.Zero)
                    }) {
                        when (kind) {
                            LiveIconKind.BELL -> drawBell(ink, shown, drawn, t, running)
                            LiveIconKind.CHECK -> {
                                drawCircle(ink, radius = 8.5f, center = Offset(12f, 12f), style = Stroke(1.7f))
                                part(CheckMark, drawn, ink, 1.7f)
                            }
                            LiveIconKind.WARNING -> {
                                val beat = if (running) LiveRowIconRules.pulse(t, 0.14f) else 1f
                                withTransform({ scale(beat, beat, Offset(12f, 11.5f)) }) {
                                    drawPath(Triangle, kindColor.copy(alpha = 0.22f * triFill))
                                    line(Triangle, ink, 1.7f)
                                    line(Exclaim, ink, 1.7f)
                                    drawCircle(ink, radius = 0.85f, center = Offset(12f, 16.8f))
                                }
                            }
                            LiveIconKind.OTHER -> Unit
                        }
                    }
                }
                if (kind == LiveIconKind.CHECK && running) {
                    val reach = LiveRowIconRules.burst(t)
                    for (dot in 0 until DOTS) {
                        val angle = (2.0 * PI * dot / DOTS).toFloat()
                        val distance = (17f + (dot % 2) * 5f) * reach
                        drawCircle(
                            colors.success.copy(alpha = 1f - reach),
                            radius = 1.5f * (1f - 0.7f * reach),
                            center = Offset(15f + cos(angle) * distance, 15f + sin(angle) * distance),
                        )
                    }
                }
            }
        }
        if (kind == LiveIconKind.OTHER) {
            Icon(icon, contentDescription = null, tint = ink, modifier = Modifier.size(18.dp))
        }
    }
}

private fun DrawScope.drawBell(ink: Color, shown: Float, drawn: Float, t: Float, running: Boolean) {
    val angle = if (running) LiveRowIconRules.bellAngle(t) else 0f
    rotate(angle, Offset(12f, 4f)) {
        line(BellBody, ink.copy(alpha = ink.alpha * shown), 1.7f)
    }
    line(BellOff, ink.copy(alpha = ink.alpha * (1f - shown)), 1.7f)
    part(Slash, 1f - drawn, ink, 1.7f)
    if (running) {
        line(ArcRight, ink.copy(alpha = ink.alpha * LiveRowIconRules.arcAlpha(t, 0)), 1.7f)
        line(ArcLeft, ink.copy(alpha = ink.alpha * LiveRowIconRules.arcAlpha(t, 1)), 1.7f)
    }
}
