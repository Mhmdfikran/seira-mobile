package bot.seira.companion.ui.chat.composer

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.matchParentSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import bot.seira.companion.R
import bot.seira.companion.core.ApprovalMode
import bot.seira.companion.ui.theme.Seira
import bot.seira.companion.ui.theme.SeiraIcons
import bot.seira.companion.ui.theme.SeiraMotion
import bot.seira.companion.ui.theme.SeiraType
import bot.seira.companion.ui.theme.insetShadowRoundRect
import bot.seira.companion.ui.theme.rememberReducedMotion
import bot.seira.companion.ui.theme.softCircle
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

internal const val HOLD_HINT_TAG = "mode-hold-hint"

private val THUMB = 44.dp
private val RAIL_HEIGHT = 44.dp
private val TRACK_THICKNESS = 10.dp
private val LABEL_WIDTH = 56.dp
private val LABEL_HEIGHT = 48.dp
private val RING_RADIUS = 26.dp
private const val GLOW_MILLIS = 780

private fun modeIcon(mode: ApprovalMode?): ImageVector = when (mode) {
    ApprovalMode.ASK -> SeiraIcons.Shield
    ApprovalMode.EDITS -> SeiraIcons.PenSquare
    ApprovalMode.AUTO -> SeiraIcons.Gauge
    ApprovalMode.FULL -> SeiraIcons.Warning
    else -> SeiraIcons.Sliders
}

/**
 * Four steps from calm to hot. A tap or a drag asks for a step. Full only
 * answers a hold of [ModeLadder.HOLD_MILLIS], so it cannot be picked by accident.
 */
@Composable
internal fun ApprovalLadder(
    shown: ApprovalMode?,
    enabled: Boolean,
    onRequest: (ApprovalMode) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = Seira.colors
    val reduced = rememberReducedMotion()
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val request by rememberUpdatedState(onRequest)
    val currentShown by rememberUpdatedState(shown)
    val currentEnabled by rememberUpdatedState(enabled)

    var width by remember { mutableIntStateOf(0) }
    var dragFraction by remember { mutableStateOf<Float?>(null) }
    var releaseFrom by remember { mutableStateOf<Float?>(null) }
    var dragPreview by remember { mutableStateOf<ApprovalMode?>(null) }
    var fullPressed by remember { mutableStateOf(false) }
    var pending by remember { mutableStateOf<ApprovalMode?>(null) }
    var committed by remember { mutableStateOf(false) }
    var hint by remember { mutableStateOf(false) }

    val frac = remember { Animatable(ModeLadder.fraction(shown) ?: 0f) }
    val ring = remember { Animatable(0f) }
    val shake = remember { Animatable(0f) }
    val glow = remember { Animatable(0f) }

    val preview = dragPreview ?: if (fullPressed) ApprovalMode.FULL else null
    val target = preview ?: pending ?: shown
    val holding = (fullPressed || dragPreview == ApprovalMode.FULL) && shown != ApprovalMode.FULL
    val touched = dragFraction != null

    val inset = with(LocalDensity.current) { (THUMB / 2).toPx() }

    fun xFor(f: Float): Float {
        val x = inset + f * (width - 2 * inset)
        return if (rtl) width - x else x
    }

    fun fractionFor(x: Float): Float {
        val span = width - 2 * inset
        val local = if (rtl) width - x else x
        return if (span <= 0f) 0f else ((local - inset) / span).coerceIn(0f, 1f)
    }

    fun fail() {
        hint = true
        if (!reduced) {
            scope.launch {
                shake.snapTo(0f)
                shake.animateTo(
                    0f,
                    keyframes {
                        durationMillis = 340
                        0f at 0
                        -7f at 68
                        6f at 136
                        -4f at 204
                        2f at 272
                        0f at 340
                    },
                )
            }
        }
    }

    LaunchedEffect(dragFraction == null, preview, pending, shown, reduced) {
        if (dragFraction != null) return@LaunchedEffect
        releaseFrom?.let {
            frac.snapTo(it)
            releaseFrom = null
        }
        val goal = ModeLadder.fraction(target) ?: return@LaunchedEffect
        frac.animateTo(goal, if (reduced) tween(120) else spring(dampingRatio = 0.67f, stiffness = 380f))
    }

    LaunchedEffect(enabled) {
        if (enabled) pending = null
    }

    LaunchedEffect(holding) {
        ring.snapTo(0f)
        if (!holding) return@LaunchedEffect
        ring.animateTo(1f, tween(ModeLadder.HOLD_MILLIS.toInt(), easing = LinearEasing))
        committed = true
        haptics.performHapticFeedback(HapticFeedbackType.Confirm)
        if (!reduced) {
            scope.launch {
                glow.snapTo(0f)
                glow.animateTo(1f, tween(GLOW_MILLIS, easing = SeiraMotion.Ease))
            }
        }
        pending = ApprovalMode.FULL
        request(ApprovalMode.FULL)
    }

    val iconMode = preview ?: shown
    val sixDp = with(LocalDensity.current) { 6.dp.roundToPx() }
    val shakeUnit = with(LocalDensity.current) { 1.dp.toPx() }
    val title = stringResource(R.string.composer_mode_title)
    val stateText = shown?.let {
        stringResource(ModeChip.nameRes(it)) + ", " + stringResource(ModeChip.descriptionRes(it))
    }
    val thumbFraction = dragFraction ?: frac.value
    val thumbVisible = ModeLadder.index(shown) != null || preview != null || pending != null
    val knobScale by animateFloatAsState(
        if (touched && !reduced) 1.14f else 1f,
        if (reduced) tween(0) else spring(dampingRatio = 0.6f, stiffness = 320f),
        label = "ladderKnob",
    )
    val knobFill by animateColorAsState(
        if (touched) colors.glass else colors.s1,
        tween(if (reduced) 0 else SeiraMotion.BASE),
        label = "ladderKnobFill",
    )
    val heatColors = listOf(colors.success, lerp(colors.s1, colors.ink, 0.6f), colors.warningFill, colors.accent)
    val iconColors = listOf(colors.success, colors.ink, colors.warning, colors.accent)
    val iconSlot = ModeLadder.index(iconMode) ?: ModeLadder.index(shown) ?: 0

    Column(modifier = modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier.fillMaxWidth().heightIn(min = 34.dp).padding(horizontal = 20.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            AnimatedContent(
                targetState = preview ?: shown,
                transitionSpec = {
                    val up = (ModeLadder.index(targetState) ?: 0) >= (ModeLadder.index(initialState) ?: 0)
                    if (reduced) {
                        fadeIn(tween(120)) togetherWith fadeOut(tween(120))
                    } else if (up) {
                        (fadeIn(tween(200)) + slideInVertically(tween(260)) { it / 2 }) togetherWith
                            (fadeOut(tween(120)) + slideOutVertically(tween(260)) { -it / 2 })
                    } else {
                        (fadeIn(tween(200)) + slideInVertically(tween(260)) { -it / 2 }) togetherWith
                            (fadeOut(tween(120)) + slideOutVertically(tween(260)) { it / 2 })
                    }
                },
                label = "ladderName",
            ) { mode ->
                Text(
                    stringResource(ModeChip.nameRes(mode)),
                    style = SeiraType.title1.copy(fontSize = 26.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.025).em),
                    color = colors.ink,
                )
            }
        }
        Box(
            modifier = Modifier
                .padding(horizontal = 14.dp)
                .fillMaxWidth()
                .height(RAIL_HEIGHT)
                .graphicsLayer {
                    translationX = shake.value * shakeUnit
                    alpha = if (enabled) 1f else 0.5f
                }
                .onSizeChanged { width = it.width }
                .semantics {
                    contentDescription = title
                    stateText?.let { stateDescription = it }
                    progressBarRangeInfo = ProgressBarRangeInfo(
                        current = (ModeLadder.index(shown) ?: 0).toFloat(),
                        range = 0f..(ModeLadder.steps.size - 1).toFloat(),
                        steps = ModeLadder.steps.size - 2,
                    )
                    if (!enabled) disabled()
                    setProgress { value ->
                        if (!currentEnabled) return@setProgress false
                        val step = ModeLadder.stepAt(value / (ModeLadder.steps.size - 1))
                        pending = step
                        request(step)
                        true
                    }
                }
                .pointerInput(width, rtl) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        if (!currentEnabled || width == 0) return@awaitEachGesture
                        committed = false
                        hint = false
                        var last: ApprovalMode? = null
                        var position = down.position.x
                        do {
                            val f = fractionFor(position)
                            val step = ModeLadder.stepAt(f)
                            dragFraction = f
                            if (step != last) {
                                if (last != null) haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                                last = step
                                dragPreview = step
                            }
                            val event = awaitPointerEvent()
                            val change = event.changes.first()
                            change.consume()
                            position = change.position.x
                            val pressed = change.pressed
                        } while (pressed)
                        val end = fractionFor(position)
                        val step = ModeLadder.stepAt(end)
                        releaseFrom = (dragFraction ?: end)
                        dragFraction = null
                        dragPreview = null
                        when {
                            ModeLadder.needsHold(step) && currentShown != step -> if (!committed) fail()
                            step != currentShown -> {
                                pending = step
                                request(step)
                            }
                        }
                    }
                },
        ) {
            Canvas(Modifier.matchParentSize()) {
                val unit = 1.dp.toPx()
                val y = size.height / 2
                val thickness = TRACK_THICKNESS.toPx()
                val top = y - thickness / 2
                val radius = CornerRadius(thickness / 2)
                val centreX = xFor(thumbFraction)
                val knob = THUMB.toPx() / 2
                drawRoundRect(colors.switchTrackOff, Offset(0f, top), Size(size.width, thickness), radius)
                withTransform({ translate(0f, top) }) {
                    insetShadowRoundRect(Color.Black.copy(alpha = 0.2f), Size(size.width, thickness), thickness / 2, unit, 2f * unit)
                }
                if (thumbVisible) {
                    val heat = heatAt(thumbFraction * (ModeLadder.steps.size - 1), heatColors)
                    val reach = if (rtl) size.width - centreX else centreX
                    withTransform({ if (rtl) scale(-1f, 1f, Offset(size.width / 2, y)) }) {
                        drawRoundRect(heat, Offset(0f, top), Size(reach, thickness), radius)
                        withTransform({ translate(0f, top) }) {
                            insetShadowRoundRect(Color.White.copy(alpha = 0.35f), Size(reach, thickness), thickness / 2, unit, 0f)
                        }
                    }
                }
                for (i in ModeLadder.steps.indices) {
                    drawCircle(
                        colors.app.copy(alpha = 0.6f),
                        radius = 2.dp.toPx(),
                        center = Offset(xFor(i / (ModeLadder.steps.size - 1).toFloat()), y),
                    )
                }
                if (thumbVisible) {
                    val centre = Offset(centreX, y)
                    val g = glow.value
                    if (g > 0f && g < 1f) {
                        val peak = if (g < 0.35f) g / 0.35f else 1f - (g - 0.35f) / 0.65f
                        val grow = if (g < 0.35f) 0.6f + 0.55f * (g / 0.35f) else 1.15f + 0.3f * ((g - 0.35f) / 0.65f)
                        val reachGlow = 35.dp.toPx() * grow
                        drawCircle(
                            Brush.radialGradient(
                                0f to colors.accent.copy(alpha = 0.95f * peak),
                                1f to colors.accent.copy(alpha = 0f),
                                center = centre,
                                radius = reachGlow,
                            ),
                            radius = reachGlow,
                            center = centre,
                        )
                    }
                    withTransform({ scale(knobScale, knobScale, centre) }) {
                        softCircle(Color.Black.copy(alpha = 0.5f), centre + Offset(0f, 8.dp.toPx()), knob - 6.dp.toPx(), 16.dp.toPx())
                        softCircle(Color.Black.copy(alpha = 0.28f), centre + Offset(0f, 2.dp.toPx()), knob, 4.dp.toPx())
                        drawCircle(knobFill, radius = knob, center = centre)
                        val lift = Path.combine(
                            PathOperation.Difference,
                            Path().apply { addOval(Rect(centre, knob)) },
                            Path().apply { addOval(Rect(centre + Offset(0f, unit), knob)) },
                        )
                        drawPath(lift, Color.White.copy(alpha = if (colors.isDark) 0.12f else 0.55f))
                        drawCircle(colors.line2, radius = knob + 0.5f * unit, center = centre, style = Stroke(unit))
                    }
                    if (ring.value > 0f) {
                        val ringRadius = RING_RADIUS.toPx()
                        drawArc(
                            color = colors.accent,
                            startAngle = -90f,
                            sweepAngle = 360f * ring.value,
                            useCenter = false,
                            topLeft = centre - Offset(ringRadius, ringRadius),
                            size = Size(ringRadius * 2, ringRadius * 2),
                            style = Stroke(width = 3.5.dp.toPx(), cap = StrokeCap.Round),
                        )
                    }
                }
            }
            if (thumbVisible) {
                Box(
                    modifier = Modifier
                        .size(THUMB)
                        .offset { IntOffset((xFor(thumbFraction) - THUMB.toPx() / 2).roundToInt(), 0) }
                        .graphicsLayer {
                            scaleX = knobScale
                            scaleY = knobScale
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    ModeLadder.steps.forEachIndexed { slot, mode ->
                        LadderIcon(
                            icon = modeIcon(mode),
                            tint = iconColors[slot],
                            active = slot == iconSlot,
                            side = if (slot < iconSlot) -1f else 1f,
                            reduced = reduced,
                        )
                    }
                }
            }
        }
        Box(modifier = Modifier.padding(horizontal = 14.dp).fillMaxWidth().height(LABEL_HEIGHT)) {
            for ((slot, mode) in ModeLadder.steps.withIndex()) {
                StepLabel(
                    mode = mode,
                    selected = mode == shown,
                    onPress = {
                        if (!currentEnabled) return@StepLabel
                        committed = false
                        hint = false
                        if (ModeLadder.needsHold(mode) && currentShown != mode) fullPressed = true
                    },
                    onRelease = { completed ->
                        val wasHolding = fullPressed
                        fullPressed = false
                        if (completed) {
                            if (wasHolding) {
                                if (!committed) fail()
                            } else {
                                pending = mode
                                request(mode)
                            }
                        }
                    },
                    modifier = Modifier
                        .width(LABEL_WIDTH)
                        .offset {
                            IntOffset(
                                (xFor(slot / (ModeLadder.steps.size - 1).toFloat()) - LABEL_WIDTH.toPx() / 2).roundToInt(),
                                0,
                            )
                        },
                )
            }
        }
        Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) {
            AnimatedContent(
                targetState = preview ?: shown,
                transitionSpec = {
                    if (reduced) {
                        fadeIn(tween(120)) togetherWith fadeOut(tween(120))
                    } else {
                        (fadeIn(tween(200)) + slideInVertically(tween(200)) { sixDp }) togetherWith fadeOut(tween(120))
                    }
                },
                label = "ladderDescription",
            ) { mode ->
                if (mode != null) {
                    Text(stringResource(ModeChip.descriptionRes(mode)), style = SeiraType.caption, color = colors.ink2)
                } else {
                    Box(Modifier.heightIn(min = 16.dp))
                }
            }
            if (hint) {
                Text(
                    stringResource(R.string.composer_mode_hold_full),
                    style = SeiraType.caption.copy(fontWeight = FontWeight.Medium),
                    color = colors.accentText,
                    modifier = Modifier.padding(top = 4.dp).testTag(HOLD_HINT_TAG),
                )
            }
        }
    }
}

@Composable
private fun LadderIcon(icon: ImageVector, tint: Color, active: Boolean, side: Float, reduced: Boolean) {
    val presence by animateFloatAsState(
        if (active) 1f else 0f,
        if (reduced) tween(0) else spring(dampingRatio = 0.67f, stiffness = 380f),
        label = "ladderIcon",
    )
    Icon(
        icon,
        contentDescription = null,
        tint = tint,
        modifier = Modifier
            .size(20.dp)
            .graphicsLayer {
                alpha = presence.coerceIn(0f, 1f)
                rotationZ = (1f - presence) * 55f * side
                val factor = 0.5f + 0.5f * presence
                scaleX = factor
                scaleY = factor
            },
    )
}

@Composable
private fun StepLabel(
    mode: ApprovalMode,
    selected: Boolean,
    onPress: () -> Unit,
    onRelease: (completed: Boolean) -> Unit,
    modifier: Modifier,
) {
    val colors = Seira.colors
    val press by rememberUpdatedState(onPress)
    val release by rememberUpdatedState(onRelease)
    Box(
        modifier = modifier
            .height(LABEL_HEIGHT)
            .testTag(modeRowTag(mode))
            .semantics { hideFromAccessibility() }
            .pointerInput(mode) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    press()
                    val up = waitForUpOrCancellation()
                    release(up != null)
                }
            },
        contentAlignment = Alignment.TopCenter,
    ) {
        Text(
            stringResource(ModeChip.nameRes(mode)),
            style = SeiraType.callout.copy(fontSize = 13.sp, fontWeight = FontWeight.Medium),
            color = if (selected) colors.ink else colors.ink3,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 6.dp),
        )
    }
}

/** The fill colour at [position], counted in steps: a linear mix between the two nearest steps. */
internal fun heatAt(position: Float, steps: List<Color>): Color {
    val last = steps.size - 1
    val clamped = position.coerceIn(0f, last.toFloat())
    val lower = floor(clamped).toInt().coerceAtMost(last - 1)
    return lerp(steps[lower], steps[lower + 1], clamped - lower)
}
