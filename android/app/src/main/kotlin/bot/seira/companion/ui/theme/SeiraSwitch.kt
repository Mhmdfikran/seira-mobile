package bot.seira.companion.ui.theme

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlinx.coroutines.launch

/** Sizes and the squash rule of the jelly switch, in dp. */
internal object SwitchGeometry {
    const val RAIL_WIDTH = 52f
    const val RAIL_HEIGHT = 32f
    const val KNOB = 28f
    const val TRAVEL = 20f
    const val MAX_STRETCH = 8f
    const val FILL_REACH = 62f
    const val CHECK_FROM = 0.45f
    const val CHECK_TO = 0.95f

    fun knobWidth(press: Float, stretch: Float, overshoot: Float): Float =
        max(22f, KNOB + 8f * press + stretch - abs(overshoot) * 40f)

    fun knobScaleY(stretch: Float, overshoot: Float): Float =
        1f - min(0.08f, stretch * 0.01f) + abs(overshoot) * 0.8f

    fun stretchOf(velocity: Float): Float = min(MAX_STRETCH, abs(velocity) * 1.1f)

    fun checkProgress(position: Float): Float =
        ((position - CHECK_FROM) / (CHECK_TO - CHECK_FROM)).coerceIn(0f, 1f)
}

/**
 * The switch slot of a row: the 64 dp touch box overhangs the row padding by 6 dp,
 * so the rail itself ends at the padding.
 */
internal fun Modifier.switchSlot(): Modifier = layout { measurable, constraints ->
    val placeable = measurable.measure(constraints)
    val overhang = 6.dp.roundToPx()
    layout(placeable.width - overhang, placeable.height) { placeable.placeRelative(0, 0) }
}

private val KnobCentre = Offset(14f, 14f)
private val KnobShape: Path = Path().apply { addOval(Rect(KnobCentre, 14f)) }
private val KnobTopLight: Path = Path.combine(
    PathOperation.Difference,
    KnobShape,
    Path().apply { addOval(Rect(Offset(14f, 15f), 14f)) },
)
private val KnobBottomShade: Path = Path.combine(
    PathOperation.Difference,
    KnobShape,
    Path().apply { addOval(Rect(Offset(14f, 13f), 14f)) },
)
private val CheckShape: Path = Path().apply {
    moveTo(5f, 12.5f)
    lineTo(9.5f, 17f)
    lineTo(19f, 7.5f)
}
private val ShinePoint = Offset(0.32f * 28f, 0.18f * 28f)

@Composable
fun SeiraSwitch(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    contentDescription: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    interactionSource: MutableInteractionSource? = null,
    accent: Boolean = false,
) {
    val colors = Seira.colors
    val reduced = rememberReducedMotion()
    val source = interactionSource ?: remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val currentChecked by rememberUpdatedState(checked)
    val progress = remember { Animatable(if (checked) 1f else 0f) }
    val moveSpec: AnimationSpec<Float> = if (reduced) tween(120) else spring(dampingRatio = 0.614f, stiffness = 520f)
    val press by animateFloatAsState(
        if (pressed && !reduced && enabled) 1f else 0f,
        if (reduced) tween(0) else spring(dampingRatio = 0.653f, stiffness = 600f),
        label = "switchPress",
    )
    var settled by remember { mutableStateOf(false) }
    LaunchedEffect(checked) {
        if (settled) haptics.performHapticFeedback(if (checked) HapticFeedbackType.ToggleOn else HapticFeedbackType.ToggleOff)
        settled = true
        progress.animateTo(if (checked) 1f else 0f, moveSpec)
    }
    val travelPx = with(LocalDensity.current) { SwitchGeometry.TRAVEL.dp.toPx() }
    val drag = rememberDraggableState { delta ->
        val step = delta / travelPx * if (rtl) -1f else 1f
        scope.launch { progress.snapTo((progress.value + step).coerceIn(-0.1f, 1.1f)) }
    }
    val onChange = onCheckedChange
    val fillColor = if (accent) colors.accent else colors.primary
    val knobOn = if (accent) colors.onAccent else colors.switchKnobOn
    Box(
        modifier = modifier
            .size(width = 64.dp, height = 48.dp)
            .then(
                if (onChange == null) {
                    Modifier
                } else {
                    Modifier
                        .toggleable(
                            value = checked,
                            interactionSource = source,
                            indication = LocalIndication.current,
                            enabled = enabled,
                            role = Role.Switch,
                            onValueChange = onChange,
                        )
                        .draggable(
                            state = drag,
                            orientation = Orientation.Horizontal,
                            enabled = enabled,
                            onDragStopped = {
                                val target = progress.value > 0.5f
                                if (target != currentChecked) onChange(target)
                                scope.launch {
                                    progress.animateTo(if (target) 1f else 0f, moveSpec)
                                    if (currentChecked != target) {
                                        progress.animateTo(if (currentChecked) 1f else 0f, moveSpec)
                                    }
                                }
                            },
                        )
                },
            )
            .semantics { this.contentDescription = contentDescription },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(width = SwitchGeometry.RAIL_WIDTH.dp, height = SwitchGeometry.RAIL_HEIGHT.dp)) {
            val unit = 1.dp.toPx()
            val raw = progress.value
            val position = raw.coerceIn(0f, 1f)
            val overshoot = if (reduced) 0f else raw - position
            val pressNow = if (reduced) 0f else press.coerceIn(0f, 1f)
            val stretch = if (reduced) 0f else SwitchGeometry.stretchOf(progress.velocity)
            val width = SwitchGeometry.knobWidth(pressNow, stretch, overshoot)
            val scaleY = SwitchGeometry.knobScaleY(stretch, overshoot)
            val left = 2f + position * (48f - width)
            val centreX = left + width / 2
            val railSize = Size(SwitchGeometry.RAIL_WIDTH, SwitchGeometry.RAIL_HEIGHT)
            val rail = CornerRadius(16f)
            withTransform({
                scale(unit, unit, Offset.Zero)
                if (rtl) scale(-1f, 1f, Offset(railSize.width / 2, railSize.height / 2))
            }) {
                drawIntoCanvas { canvas ->
                    if (!enabled) canvas.saveLayer(Rect(-8f, -8f, 60f, 40f), Paint().apply { alpha = 0.5f })
                    drawRoundRect(colors.switchTrackOff, size = railSize, cornerRadius = rail)
                    insetShadowRoundRect(Color.Black.copy(alpha = 0.14f), railSize, 16f, 1f, 2f)
                    if (position > 0f) {
                        canvas.saveLayer(Rect(-2f, -2f, 54f, 34f), Paint())
                        drawRoundRect(Color.Black, size = railSize, cornerRadius = rail)
                        drawCircle(
                            fillColor,
                            radius = position * SwitchGeometry.FILL_REACH,
                            center = Offset(centreX, 16f),
                            blendMode = BlendMode.SrcAtop,
                        )
                        canvas.restore()
                    }
                    drawRoundRect(
                        colors.hairline,
                        topLeft = Offset(-0.25f, -0.25f),
                        size = Size(railSize.width + 0.5f, railSize.height + 0.5f),
                        cornerRadius = CornerRadius(16.25f),
                        style = Stroke(0.5f),
                    )
                    withTransform({
                        translate(centreX - 14f, 2f)
                        scale(width / 28f, scaleY, Offset(14f, 14f))
                    }) {
                        drawCircle(Color.Black.copy(alpha = 0.1f), radius = 14.25f, center = KnobCentre, style = Stroke(0.5f))
                        softCircle(Color.Black.copy(alpha = 0.12f), Offset(14f, 15f), 14f, 1f)
                        softCircle(
                            Color.Black.copy(alpha = 0.2f + 0.08f * pressNow),
                            Offset(14f, 17f),
                            14f,
                            5f + 6f * pressNow,
                        )
                        drawCircle(lerp(Color.White, knobOn, position), radius = 14f, center = KnobCentre)
                        drawPath(KnobTopLight, Color.White.copy(alpha = 0.95f - 0.75f * position))
                        drawPath(KnobBottomShade, Color.Black.copy(alpha = 0.07f))
                        clipPath(KnobShape) {
                            drawCircle(
                                Brush.radialGradient(
                                    0f to Color.White.copy(alpha = 0.85f),
                                    1f to Color.White.copy(alpha = 0f),
                                    center = ShinePoint,
                                    radius = 16.4f,
                                ),
                                radius = 28f,
                                center = ShinePoint,
                                alpha = 0.1f + 0.45f * pressNow,
                                blendMode = BlendMode.Softlight,
                            )
                        }
                    }
                    val drawn = SwitchGeometry.checkProgress(position)
                    if (drawn > 0f) {
                        val part = Path()
                        val measure = PathMeasure().apply { setPath(CheckShape, false) }
                        measure.getSegment(0f, measure.length * drawn, part, true)
                        withTransform({
                            translate(centreX - 7f, 16f - 7f)
                            scale(14f / 24f, 14f / 24f, Offset.Zero)
                        }) {
                            drawPath(part, fillColor, style = Stroke(width = 3f, cap = StrokeCap.Round, join = StrokeJoin.Round))
                        }
                    }
                    if (!enabled) canvas.restore()
                }
            }
        }
    }
}
