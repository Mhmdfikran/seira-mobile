package bot.seira.companion.ui.onboarding

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import bot.seira.companion.character.SeiraCharacter
import bot.seira.companion.core.SeiraLook
import bot.seira.companion.ui.theme.Seira
import bot.seira.companion.ui.theme.SeiraIcons
import bot.seira.companion.ui.theme.rememberReducedMotion
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

internal val Pink = Color(0xFFFF3D67)
internal val Violet = Color(0xFF7C5CFF)
internal val Teal = Color(0xFF20C9BE)
internal val Blue = Color(0xFF408CFF)
internal val Amber = Color(0xFFFFAA3C)

internal val STAGE_WIDTH = 390.dp
internal val STAGE_HEIGHT = 470.dp

internal fun Modifier.requiredStage(): Modifier = requiredSize(STAGE_WIDTH, STAGE_HEIGHT)

private val SEIRA = SeiraLook.of(hair = "seira", color = "chrome")
private val TEAM = listOf(
    SeiraLook.of(hair = "ponytail", color = "red"),
    SeiraLook.of(hair = "short-neat", color = "cyan"),
    SeiraLook.of(hair = "bob", color = "teal"),
    SeiraLook.of(hair = "twin-tails", color = "coral"),
    SeiraLook.of(hair = "center-part", color = "yellow"),
    SeiraLook.of(hair = "long-wavy", color = "purple"),
    SeiraLook.of(hair = "bun", color = "orange"),
)

@Composable
internal fun TeamScene() {
    val colors = Seira.colors
    Box(Modifier.fillMaxSize()) {
        Canvas(Modifier.fillMaxSize()) {
            val end = Offset(195.dp.toPx(), 226.dp.toPx())
            listOf(72f to 150f, 195f to 112f, 318f to 150f).forEach { (x, y) ->
                val start = Offset(x.dp.toPx(), y.dp.toPx())
                val path = Path().apply {
                    moveTo(start.x, start.y)
                    cubicTo(start.x, start.y + 44.dp.toPx(), end.x, end.y - 44.dp.toPx(), end.x, end.y)
                }
                drawPath(
                    path,
                    Pink,
                    style = Stroke(
                        width = 3.dp.toPx(),
                        cap = StrokeCap.Round,
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(1f, 8.dp.toPx())),
                    ),
                )
            }
        }
        FloatingHead(TEAM[0], 64.dp, x = 40, y = 78, shift = 0)
        FloatingHead(TEAM[1], 64.dp, x = 163, y = 38, shift = 500)
        FloatingHead(TEAM[2], 64.dp, x = 286, y = 78, shift = 1_000)
        Glass(Modifier.offset(28.dp, 226.dp).width(334.dp)) {
            Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Bar(64.dp, 12.dp, Pink)
                    Bar(170.dp, 12.dp)
                }
                Bar(140.dp, 12.dp)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Disc(32.dp, colors.s3) {
                        Icon(SeiraIcons.Plus, null, tint = colors.ink2, modifier = Modifier.size(16.dp))
                    }
                    Spacer(Modifier.weight(1f))
                    Disc(36.dp, colors.primary) {
                        Icon(SeiraIcons.Check, null, tint = colors.onPrimary, modifier = Modifier.size(18.dp))
                    }
                }
            }
        }
        Head(SEIRA, 40.dp, Modifier.offset(28.dp, 388.dp))
        Glass(Modifier.offset(76.dp, 384.dp).width(250.dp), radius = 18.dp) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Bar(200.dp, 9.dp)
                Bar(150.dp, 9.dp)
            }
        }
    }
}

@Composable
internal fun ComputerScene() {
    val colors = Seira.colors
    val turn = loop(0f, 1f, 4_000)
    Box(Modifier.fillMaxSize()) {
        Glass(
            Modifier
                .offset(30.dp, 70.dp)
                .size(330.dp, 290.dp)
                .graphicsLayer {
                    rotationY = -10f + 5f * turn
                    rotationX = 7f - 3f * turn
                    cameraDistance = 14f * density
                },
        ) {
            Column(Modifier.padding(18.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    repeat(3) { Disc(8.dp, colors.s3) {} }
                    Spacer(Modifier.width(24.dp))
                    Bar(150.dp, 22.dp)
                }
                Bar(120.dp, 14.dp, colors.ink2)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    repeat(3) { index ->
                        val chosen = index == 1
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(14.dp))
                                .background(if (chosen) Teal.copy(alpha = 0.16f) else colors.s2.copy(alpha = 0.6f))
                                .border(1.dp, if (chosen) Teal else colors.hairline, RoundedCornerShape(14.dp))
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Bar(32.dp, 8.dp)
                            Bar(46.dp, 14.dp, colors.ink2)
                            Bar(58.dp, 5.dp)
                            Bar(44.dp, 5.dp)
                            Spacer(Modifier.height(4.dp))
                            Bar(64.dp, 16.dp, if (chosen) Teal else colors.s3)
                        }
                    }
                }
            }
        }
        Glass(Modifier.offset(266.dp, 42.dp), radius = 20.dp) {
            Row(Modifier.padding(horizontal = 14.dp, vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Disc(8.dp, colors.success) {}
                Bar(58.dp, 8.dp)
            }
        }
        Glass(Modifier.offset(16.dp, 334.dp).width(236.dp), radius = 20.dp) {
            Row(Modifier.padding(14.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(contentAlignment = Alignment.Center) {
                    Canvas(Modifier.size(52.dp)) {
                        drawArc(
                            color = Teal,
                            startAngle = -90f,
                            sweepAngle = 200f + 100f * turn,
                            useCenter = false,
                            topLeft = Offset(1.5.dp.toPx(), 1.5.dp.toPx()),
                            size = Size(size.width - 3.dp.toPx(), size.height - 3.dp.toPx()),
                            style = Stroke(3.dp.toPx(), cap = StrokeCap.Round),
                        )
                    }
                    Head(TEAM[1], 42.dp)
                }
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Bar(96.dp, 10.dp, colors.ink2)
                    Bar(120.dp, 8.dp)
                }
            }
        }
    }
}

/** The Inbox deck: a card that a thumb is moving to the right. */
@Composable
internal fun AnswersScene() {
    val colors = Seira.colors
    val move = loop(0f, 1f, 2_600)
    Box(Modifier.fillMaxSize()) {
        listOf(2 to colors.s3, 1 to colors.s2).forEach { (depth, color) ->
            Box(
                Modifier
                    .offset((28 + 12 * depth).dp, (104 + 12 * depth).dp)
                    .size((334 - 24 * depth).dp, 270.dp)
                    .clip(RoundedCornerShape(26.dp))
                    .background(color.copy(alpha = 0.55f)),
            )
        }
        Glass(
            Modifier
                .offset(28.dp, 104.dp)
                .size(334.dp, 270.dp)
                .graphicsLayer {
                    translationX = 34.dp.toPx() * move
                    rotationZ = 4f * move
                },
            fill = colors.s1.copy(alpha = 0.94f),
        ) {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Head(TEAM[3], 48.dp)
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Bar(84.dp, 11.dp, colors.ink2)
                        Bar(60.dp, 8.dp, colors.warning)
                    }
                }
                Bar(210.dp, 16.dp, colors.ink2)
                Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(colors.s2).padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Bar(150.dp, 8.dp)
                    Bar(190.dp, 8.dp)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Disc(null, colors.primary, Modifier.weight(1f).height(46.dp)) {
                        Icon(SeiraIcons.Check, null, tint = colors.onPrimary, modifier = Modifier.size(22.dp))
                    }
                    Box(
                        Modifier.weight(1f).height(46.dp).border(1.dp, colors.line2, CircleShape),
                        contentAlignment = Alignment.Center,
                    ) { Bar(44.dp, 9.dp) }
                }
            }
        }
        Disc(
            52.dp,
            colors.successSoft,
            Modifier.offset(26.dp, 76.dp).graphicsLayer { alpha = move; scaleX = 0.8f + 0.2f * move; scaleY = scaleX },
        ) {
            Icon(SeiraIcons.Check, null, tint = colors.success, modifier = Modifier.size(26.dp))
        }
    }
}

@Composable
internal fun RoutinesScene() {
    val colors = Seira.colors
    val turn = loop(0.55f, 0.9f, 5_000)
    Box(Modifier.fillMaxSize()) {
        Box(Modifier.offset(107.dp, 24.dp).size(176.dp), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                drawCircle(colors.s1.copy(alpha = 0.6f))
                val inset = 28.dp.toPx()
                val box = Size(size.width - inset * 2, size.height - inset * 2)
                drawArc(colors.s3, 0f, 360f, false, Offset(inset, inset), box, style = Stroke(6.dp.toPx()))
                drawArc(Violet, -90f, 360f * turn, false, Offset(inset, inset), box, style = Stroke(6.dp.toPx(), cap = StrokeCap.Round))
            }
            Text("09:00", fontSize = 30.sp, fontWeight = FontWeight.SemiBold, color = colors.ink)
        }
        listOf(SEIRA to "09:00", TEAM[3] to "09:30", TEAM[0] to "15:00").forEachIndexed { index, (look, time) ->
            Glass(Modifier.offset(28.dp, (222 + 78 * index).dp).width(334.dp), radius = 20.dp) {
                Row(Modifier.padding(14.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Head(look, 38.dp)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Bar((120 - 14 * index).dp, 10.dp, colors.ink2)
                        Bar((150 - 20 * index).dp, 7.dp)
                    }
                    Text(time, fontSize = 13.sp, color = colors.ink3)
                    Disc(26.dp, Violet) {
                        Icon(SeiraIcons.Check, null, tint = Color.White, modifier = Modifier.size(15.dp))
                    }
                }
            }
        }
    }
}

@Composable
internal fun MeetScene() {
    val line = Seira.colors.line2
    val turn = loop(0f, 1f, 14_000)
    Box(Modifier.fillMaxSize()) {
        Canvas(Modifier.fillMaxSize()) {
            val center = Offset(195.dp.toPx(), 235.dp.toPx())
            listOf(155.dp, 95.dp).forEach { drawCircle(line, it.toPx(), center, style = Stroke(1.dp.toPx())) }
        }
        TEAM.forEachIndexed { index, look ->
            val outer = index < 4
            val count = if (outer) 4 else 3
            val place = if (outer) index else index - 4
            val radius = if (outer) 155f else 95f
            val angle = 2 * PI * place / count + (if (outer) 0.5 else -0.4) + (if (outer) 0.5 else -0.6) * turn
            val size = if (outer) 54 else 42
            Head(
                look,
                size.dp,
                Modifier.offset(
                    (195 + radius * cos(angle).toFloat() - size / 2f).dp,
                    (235 + radius * sin(angle).toFloat() - size / 2f).dp,
                ),
            )
        }
        Head(SEIRA, 104.dp, Modifier.offset(143.dp, 183.dp))
    }
}

/** Runs back and forth for ever; rests at [from] when the system removes animations. */
@Composable
private fun loop(from: Float, to: Float, millis: Int): Float {
    if (rememberReducedMotion()) return from
    val value by rememberInfiniteTransition(label = "scene").animateFloat(
        initialValue = from,
        targetValue = to,
        animationSpec = infiniteRepeatable(tween(millis), RepeatMode.Reverse),
        label = "loop",
    )
    return value
}

@Composable
private fun BoxScope.FloatingHead(look: SeiraLook, size: Dp, x: Int, y: Int, shift: Int) {
    val lift = loop(0f, 1f, 2_000 + shift)
    Head(look, size, Modifier.offset(x.dp, y.dp).graphicsLayer { translationY = -8.dp.toPx() * lift })
}

@Composable
private fun Head(look: SeiraLook, size: Dp, modifier: Modifier = Modifier) {
    Box(modifier.size(size), contentAlignment = Alignment.Center) {
        SeiraCharacter(
            look = look,
            size = size * HEAD_BLEED,
            animated = false,
            modifier = Modifier.wrapContentSize(Alignment.Center, unbounded = true),
        )
    }
}

@Composable
private fun Glass(
    modifier: Modifier,
    radius: Dp = 26.dp,
    fill: Color = Seira.colors.s1.copy(alpha = 0.72f),
    content: @Composable () -> Unit,
) {
    val shape = RoundedCornerShape(radius)
    Box(modifier.clip(shape).background(fill).border(1.dp, Seira.colors.hairline, shape)) { content() }
}

/** Stands for a line of text, so the drawing has nothing to translate. */
@Composable
private fun Bar(width: Dp, height: Dp, color: Color = Seira.colors.s3) {
    Box(Modifier.size(width, height).clip(CircleShape).background(color))
}

@Composable
private fun Disc(size: Dp?, color: Color, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Box(
        modifier = (if (size == null) modifier else modifier.size(size)).clip(CircleShape).background(color),
        contentAlignment = Alignment.Center,
    ) { content() }
}

/** A character is drawn with room around it. */
private const val HEAD_BLEED = 1.45f
