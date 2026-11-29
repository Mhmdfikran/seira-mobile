package bot.seira.companion.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.matchParentSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import bot.seira.companion.R
import bot.seira.companion.ui.theme.LocalThemeReveal
import bot.seira.companion.ui.theme.Seira
import bot.seira.companion.ui.theme.SeiraType
import bot.seira.companion.ui.theme.ThemeMode
import bot.seira.companion.ui.theme.rememberReducedMotion
import bot.seira.companion.ui.theme.softCircle
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlinx.coroutines.launch

private val MODES = listOf(ThemeMode.LIGHT, ThemeMode.DARK, ThemeMode.AUTO)

private val ORB = 64.dp
private val ORB_GAP = 20.dp
private val HALO = ORB + 16.dp
private const val STAR_MILLIS = 2_400f
private const val DRIFT_MILLIS = 8_000f
private const val SPIN_MILLIS = 22_000

private val PlateDay = listOf(Color(0xFFFFF8E4), Color(0xFFFFE0A0))
private val PlateNight = listOf(Color(0xFF1B2146), Color(0xFF090C1F))
private val PlateDusk = listOf(Color(0xFF5B4B8A), Color(0xFFF7B267))
private val RayColor = Color(0xFFF2A93B)
private val Rim = Color.White.copy(alpha = 0.3f)
private val Crater = Color(0xFF6E78A5).copy(alpha = 0.45f)
private val MoonEdge = Color(0xFFFFCDDC).copy(alpha = 0.4f)
private val STARS = listOf(
    Triple(46f, 17f, 0f),
    Triple(52f, 31f, 800f),
    Triple(47f, 47f, 1_500f),
    Triple(36f, 13f, 400f),
)

private val Crescent: Path = Path.combine(
    PathOperation.Difference,
    Path().apply { addOval(Rect(Offset(29f, 34f), 16f)) },
    Path().apply { addOval(Rect(Offset(38.5f, 28f), 14f)) },
)

internal fun themeTileTag(mode: ThemeMode): String = "theme-tile.${mode.name.lowercase()}"

private class Phases(val rotation: State<Float>, val starClock: State<Float>, val drift: State<Float>)

private const val STILL = -1f

@Composable
private fun rememberPhases(active: Boolean): Phases {
    if (!active) {
        return remember {
            Phases(mutableFloatStateOf(0f), mutableFloatStateOf(STILL), mutableFloatStateOf(0.25f))
        }
    }
    val loop = rememberInfiniteTransition(label = "orb")
    val rotation = loop.animateFloat(0f, 360f, infiniteRepeatable(tween(SPIN_MILLIS, easing = LinearEasing)), label = "rays")
    val clock = loop.animateFloat(0f, STAR_MILLIS, infiniteRepeatable(tween(STAR_MILLIS.toInt(), easing = LinearEasing)), label = "stars")
    val drift = loop.animateFloat(0.25f, 1.25f, infiniteRepeatable(tween(DRIFT_MILLIS.toInt(), easing = LinearEasing)), label = "drift")
    return remember(rotation, clock, drift) { Phases(rotation, clock, drift) }
}

/** The theme row: a sun, a moon and an eclipse under one halo that follows the choice. */
@Composable
internal fun ThemeEclipsePicker(
    selected: ThemeMode,
    onSelect: (ThemeMode) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = Seira.colors
    val reduced = rememberReducedMotion()
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val label = stringResource(R.string.settings2_theme_label)
    val index = MODES.indexOf(selected).coerceAtLeast(0)
    fun slotCentre(i: Int): Float = (ORB / 2 + (ORB + ORB_GAP) * (if (rtl) 2 - i else i)).value
    val halo = remember { Animatable(slotCentre(index)) }
    LaunchedEffect(index, rtl, reduced) {
        val goal = slotCentre(index)
        if (reduced) halo.animateTo(goal, tween(120)) else halo.animateTo(goal, spring(dampingRatio = 0.67f, stiffness = 380f))
    }
    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 14.dp, bottom = 8.dp)
            .selectableGroup()
            .semantics { contentDescription = label },
    ) {
        Box(Modifier.align(Alignment.Center).width(ORB * 3 + ORB_GAP * 2)) {
            Canvas(Modifier.matchParentSize()) {
                val stretch = 1f + min(abs(halo.velocity) / 2_400f, 0.45f)
                val centre = Offset(halo.value.dp.toPx(), ORB.toPx() / 2)
                val radius = HALO.toPx() / 2
                val accent = colors.accent
                val circle = Path().apply { addOval(Rect(centre, radius)) }
                withTransform({ scale(stretch, 1f, centre) }) {
                    clipPath(circle, ClipOp.Difference) {
                        softCircle(accent.copy(alpha = 0.45f), centre, radius, 26.dp.toPx())
                    }
                    drawCircle(
                        Brush.radialGradient(
                            0f to accent.copy(alpha = 0.28f),
                            0.55f to accent.copy(alpha = 0.28f),
                            1f to accent.copy(alpha = 0f),
                            center = centre,
                            radius = radius,
                        ),
                        radius = radius,
                        center = centre,
                    )
                    drawCircle(
                        accent.copy(alpha = 0.65f),
                        radius = radius + 0.75.dp.toPx(),
                        center = centre,
                        style = Stroke(1.5.dp.toPx()),
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(ORB_GAP),
            ) {
                for (mode in MODES) {
                    ThemeTile(mode = mode, selected = mode == selected, reduced = reduced, onSelect = onSelect)
                }
            }
        }
    }
}

@Composable
private fun ThemeTile(
    mode: ThemeMode,
    selected: Boolean,
    reduced: Boolean,
    onSelect: (ThemeMode) -> Unit,
) {
    val colors = Seira.colors
    val reveal = LocalThemeReveal.current
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    var centre by remember { mutableStateOf(Offset.Zero) }
    val phases = rememberPhases(selected && !reduced)
    val settle = if (reduced) tween<Float>(0) else spring(dampingRatio = 0.7f, stiffness = 260f)
    val presence by animateFloatAsState(if (selected) 1f else 0f, settle, label = "orbPresence")
    val bodyScale by animateFloatAsState(
        if (pressed && !reduced) 0.94f else if (selected) 1f else 0.92f,
        settle,
        label = "orbScale",
    )
    val labelColor by animateColorAsState(
        if (selected) colors.ink else colors.ink3,
        if (reduced) tween(0) else tween(200),
        label = "orbLabel",
    )
    val name = stringResource(
        when (mode) {
            ThemeMode.LIGHT -> R.string.theme_mode_light
            ThemeMode.DARK -> R.string.theme_mode_dark
            ThemeMode.AUTO -> R.string.theme_mode_auto
        },
    )
    val line = colors.line2
    Column(
        modifier = Modifier
            .width(ORB)
            .testTag(themeTileTag(mode))
            .heightIn(min = 48.dp)
            .selectable(
                selected = selected,
                interactionSource = source,
                indication = null,
                role = Role.RadioButton,
                onClick = {
                    if (!selected) {
                        haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                        scope.launch { reveal.reveal(centre, reduced) { onSelect(mode) } }
                    }
                },
            ),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Canvas(
            Modifier
                .size(ORB)
                .onGloballyPositioned { centre = it.positionInWindow() + Offset(it.size.width / 2f, it.size.height / 2f) },
        ) {
            val saturation = 0.5f + 0.5f * presence
            val brightness = 0.9f + 0.1f * presence
            val filter = ColorFilter.colorMatrix(
                ColorMatrix().apply {
                    setToSaturation(saturation)
                    val scaleOnly = ColorMatrix().apply { setToScale(brightness, brightness, brightness, 1f) }
                    timesAssign(scaleOnly)
                },
            )
            val pivot = Offset(size.width / 2, size.height / 2)
            val unit = size.width / 64f
            withTransform({ scale(bodyScale, bodyScale, pivot) }) {
                drawIntoCanvas { canvas ->
                    val bounds = Rect(-size.width, -size.width, size.width * 2, size.width * 2)
                    val paint = Paint().apply { colorFilter = filter }
                    canvas.saveLayer(bounds, paint)
                    scale(unit, unit, Offset.Zero) {
                        softCircle(Color.Black.copy(alpha = 0.5f), Offset(32f, 40f), 24f, 16f)
                        drawCircle(line, radius = 32.5f, center = Offset(32f, 32f), style = Stroke(1f))
                        when (mode) {
                            ThemeMode.LIGHT -> drawSun(phases.rotation.value)
                            ThemeMode.DARK -> drawNight(phases.starClock.value)
                            ThemeMode.AUTO -> drawEclipse(phases.drift.value)
                        }
                        drawCircle(Rim, radius = 31f, center = Offset(32f, 32f), style = Stroke(1f))
                    }
                    canvas.restore()
                }
            }
        }
        Spacer(Modifier.height(9.dp))
        Text(
            name,
            style = SeiraType.callout.copy(fontSize = 13.sp, fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal),
            color = labelColor,
        )
    }
}

private val Centre = Offset(32f, 32f)

private fun DrawScope.drawPlate(colors: List<Color>, vertical: Boolean = false) {
    val brush = if (vertical) {
        Brush.linearGradient(colors, start = Offset(0f, 0f), end = Offset(0f, 64f))
    } else {
        Brush.linearGradient(colors, start = Offset(0f, 0f), end = Offset(64f, 64f))
    }
    drawCircle(brush, radius = 32f, center = Centre)
}

private fun DrawScope.drawSun(rotation: Float) {
    drawPlate(PlateDay)
    rotate(rotation, Centre) {
        for (ray in 0 until 12) {
            val angle = (ray * 30.0 * PI / 180.0).toFloat()
            val outer = if (ray % 2 == 1) 22f else 25f
            drawLine(
                RayColor,
                Offset(32f + 17f * cos(angle), 32f + 17f * sin(angle)),
                Offset(32f + outer * cos(angle), 32f + outer * sin(angle)),
                strokeWidth = 2.2f,
                cap = StrokeCap.Round,
            )
        }
    }
    val core = Offset(20.5f + 0.4f * 23f, 20.5f + 0.35f * 23f)
    drawCircle(
        Brush.radialGradient(
            0f to Color(0xFFFFFDF4),
            0.55f to Color(0xFFFFE9A8),
            1f to Color(0xFFF5B13C),
            center = core,
            radius = 0.75f * 23f,
        ),
        radius = 11.5f,
        center = Centre,
    )
}

private fun DrawScope.drawNight(starClock: Float) {
    drawPlate(PlateNight)
    drawPath(
        Crescent,
        Brush.linearGradient(listOf(Color(0xFFF7F8FF), Color(0xFFA9B2D4)), start = Offset(0f, 0f), end = Offset(64f, 64f)),
    )
    drawCircle(Crater, radius = 2.1f, center = Offset(21f, 38f))
    drawCircle(Crater, radius = 1.6f, center = Offset(25f, 45f))
    drawCircle(Crater, radius = 1.4f, center = Offset(19f, 29f))
    for ((x, y, delay) in STARS) {
        if (starClock == STILL) {
            drawCircle(Color.White.copy(alpha = 0.85f), radius = 1.1f, center = Offset(x, y))
        } else {
            val phase = (((starClock - delay) / STAR_MILLIS) % 1f + 1f) % 1f
            val v = 0.5f - 0.5f * cos(2f * PI.toFloat() * phase)
            drawCircle(Color.White.copy(alpha = 0.25f + 0.75f * v), radius = 1.1f * (0.7f + 0.55f * v), center = Offset(x, y))
        }
    }
}

private fun DrawScope.drawEclipse(driftPhase: Float) {
    drawPlate(PlateDusk, vertical = true)
    val corona = Color(0xFFFF789A)
    val deep = Color(0xFFC42A4D)
    drawCircle(
        Brush.radialGradient(
            0f to corona.copy(alpha = 0f),
            0.55f to corona.copy(alpha = 0f),
            0.72f to corona.copy(alpha = 0.85f),
            0.88f to deep.copy(alpha = 0.35f),
            1f to deep.copy(alpha = 0f),
            center = Centre,
            radius = 22f,
        ),
        radius = 22f,
        center = Centre,
    )
    drawCircle(
        Brush.radialGradient(
            0f to Color.White,
            0.5f to Color(0xFFFFD9A0),
            1f to Color(0xFFFF7A8F),
            center = Centre,
            radius = 12.5f,
        ),
        radius = 12.5f,
        center = Centre,
    )
    drawCircle(
        Brush.linearGradient(listOf(Color(0xFFFF3D67), Color.White), start = Offset(16.5f, 16.5f), end = Offset(47.5f, 47.5f)),
        radius = 15.5f,
        center = Centre,
        alpha = 0.9f,
        style = Stroke(1.3f),
    )
    val shift = -8f + 16f * (0.5f - 0.5f * cos(2f * PI.toFloat() * driftPhase))
    val moon = Centre + Offset(shift, 0f)
    drawCircle(
        Brush.radialGradient(
            0f to Color(0xFF2A2D38),
            1f to Color(0xFF07080C),
            center = Offset(moon.x - 12f + 0.4f * 24f, 20f + 0.35f * 24f),
            radius = 0.8f * 24f,
        ),
        radius = 12f,
        center = moon,
    )
    drawCircle(MoonEdge, radius = 11.6f, center = moon, style = Stroke(0.9f))
}
