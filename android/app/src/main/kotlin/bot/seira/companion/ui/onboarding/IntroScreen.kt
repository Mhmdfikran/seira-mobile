package bot.seira.companion.ui.onboarding

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import bot.seira.companion.R
import bot.seira.companion.ui.theme.Seira
import bot.seira.companion.ui.theme.SeiraType
import bot.seira.companion.ui.theme.rememberReducedMotion
import kotlinx.coroutines.launch

internal const val INTRO_PAGER_TAG = "intro-pager"

/** Chinese and Japanese text, from here on in Unicode, has no spaces between words. */
private const val FIRST_UNSPACED_SCRIPT = '\u3000'

private enum class IntroPage(val title: Int, val body: Int, val lights: List<Color>) {
    TEAM(R.string.intro_team_title, R.string.intro_team_body, listOf(Pink, Violet, Blue)),
    COMPUTER(R.string.intro_computer_title, R.string.intro_computer_body, listOf(Teal, Blue, Teal)),
    ANSWERS(R.string.intro_answers_title, R.string.mobile_onboarding_approvals, listOf(Amber, Pink, Amber)),
    ROUTINES(R.string.intro_routines_title, R.string.intro_routines_body, listOf(Violet, Blue, Violet)),
    MEET(R.string.intro_meet_title, R.string.mobile_onboarding_unpaired_body, listOf(Pink, Violet, Pink)),
}

/**
 * First launch: what the app is, then exactly two answers on the last page.
 * Nothing here asks the system for anything.
 */
@Composable
internal fun IntroScreen(onConnect: () -> Unit, onSkip: () -> Unit) {
    val pages = IntroPage.entries
    val last = pages.lastIndex
    val pager = rememberPagerState { pages.size }
    val scope = rememberCoroutineScope()
    val reduced = rememberReducedMotion()
    val goTo: (Int) -> Unit = { page ->
        scope.launch { if (reduced) pager.scrollToPage(page) else pager.animateScrollToPage(page) }
    }
    BackHandler(enabled = pager.currentPage > 0) { goTo(pager.currentPage - 1) }

    Box(modifier = Modifier.fillMaxSize().background(Seira.colors.app)) {
        IntroLights(pages[pager.targetPage].lights, reduced)
        Column(modifier = Modifier.fillMaxSize()) {
            IntroBar(
                count = last,
                current = pager.targetPage,
                onSkip = { goTo(last) },
            )
            HorizontalPager(
                state = pager,
                modifier = Modifier.weight(1f).fillMaxWidth().testTag(INTRO_PAGER_TAG),
            ) { index ->
                val page = pages[index]
                Column(modifier = Modifier.fillMaxSize()) {
                    IntroStage(modifier = Modifier.weight(1f).fillMaxWidth()) {
                        when (page) {
                            IntroPage.TEAM -> TeamScene()
                            IntroPage.COMPUTER -> ComputerScene()
                            IntroPage.ANSWERS -> AnswersScene()
                            IntroPage.ROUTINES -> RoutinesScene()
                            IntroPage.MEET -> MeetScene()
                        }
                    }
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = 8.dp, bottom = 20.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        IntroTitle(stringResource(page.title))
                        Text(text = stringResource(page.body), style = SeiraType.body, color = Seira.colors.ink2)
                    }
                }
            }
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(bottom = 12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (pager.targetPage == last) {
                    IntroButton(
                        text = stringResource(R.string.mobile_onboarding_welcome_connect),
                        onClick = onConnect,
                    )
                    IntroTextButton(
                        text = stringResource(R.string.mobile_onboarding_not_now),
                        onClick = onSkip,
                        modifier = Modifier.fillMaxWidth(),
                    )
                } else {
                    IntroButton(
                        text = stringResource(R.string.mobile_continue_2e026239),
                        onClick = { goTo(pager.currentPage + 1) },
                    )
                    Spacer(Modifier.height(48.dp))
                }
            }
        }
    }
}

/** Splits a title at "|": the first part in ink, the rest quieter. */
internal fun introTitleParts(title: String): Pair<String, String> =
    title.substringBefore('|').trim() to title.substringAfter('|', "").trim()

@Composable
private fun IntroTitle(title: String) {
    val (lead, rest) = introTitleParts(title)
    val quiet = Seira.colors.ink3
    Text(
        text = buildAnnotatedString {
            append(lead)
            if (rest.isNotEmpty()) {
                if (lead.last() < FIRST_UNSPACED_SCRIPT) append(' ')
                withStyle(SpanStyle(color = quiet)) { append(rest) }
            }
        },
        fontSize = 32.sp,
        lineHeight = 38.sp,
        letterSpacing = (-0.03).em,
        fontWeight = FontWeight.SemiBold,
        color = Seira.colors.ink,
        modifier = Modifier.semantics { heading() },
    )
}

/** One segment per story page. The last page has none: it is the question. */
@Composable
private fun IntroBar(count: Int, current: Int, onSkip: () -> Unit) {
    val colors = Seira.colors
    val asking = current >= count
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(start = 24.dp, end = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (!asking) {
            repeat(count) { index ->
                val fill by animateFloatAsState(
                    targetValue = if (index <= current) 1f else 0f,
                    animationSpec = tween(400),
                    label = "segment",
                )
                Box(
                    modifier = Modifier.weight(1f).height(3.dp).clip(CircleShape).background(colors.s3),
                ) {
                    Box(
                        Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                scaleX = fill
                                transformOrigin = TransformOrigin(0f, 0.5f)
                            }
                            .background(colors.ink),
                    )
                }
            }
            IntroTextButton(text = stringResource(R.string.intro_skip), onClick = onSkip)
        }
    }
}

@Composable
private fun IntroButton(text: String, onClick: () -> Unit) {
    val colors = Seira.colors
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clip(CircleShape)
            .background(colors.primary)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 22.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text = text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = colors.onPrimary)
    }
}

@Composable
private fun IntroTextButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(CircleShape)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text = text, style = SeiraType.bodyMedium, color = Seira.colors.ink2)
    }
}

/** Three soft lights that take the colours of the page. */
@Composable
private fun IntroLights(lights: List<Color>, reduced: Boolean) {
    val strength = if (Seira.colors.isDark) 0.42f else 0.22f
    val first by animateColorAsState(lights[0], tween(900), label = "light1")
    val second by animateColorAsState(lights[1], tween(900), label = "light2")
    val third by animateColorAsState(lights[2], tween(900), label = "light3")
    val drift = if (reduced) {
        0f
    } else {
        rememberInfiniteTransition(label = "lights").animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(13_000), RepeatMode.Reverse),
            label = "drift",
        ).value
    }
    Canvas(modifier = Modifier.fillMaxSize()) {
        fun light(color: Color, x: Float, y: Float, radius: Float, alpha: Float) {
            val center = Offset(size.width * x, size.height * y)
            val r = size.width * radius
            drawCircle(
                brush = Brush.radialGradient(
                    listOf(color.copy(alpha = alpha), color.copy(alpha = 0f)),
                    center = center,
                    radius = r,
                ),
                radius = r,
                center = center,
            )
        }
        light(first, 0.12f + 0.08f * drift, 0.06f + 0.03f * drift, 0.85f, strength)
        light(second, 0.98f - 0.08f * drift, 0.32f + 0.04f * drift, 0.80f, strength)
        light(third, 0.45f + 0.05f * drift, 0.52f - 0.03f * drift, 0.60f, strength * 0.6f)
    }
}

/** A fixed drawing area scaled to the room there is. The drawing is decoration. */
@Composable
private fun IntroStage(modifier: Modifier, content: @Composable () -> Unit) {
    BoxWithConstraints(
        modifier = modifier.clipToBounds().clearAndSetSemantics {},
        contentAlignment = Alignment.Center,
    ) {
        val scale = minOf(maxWidth / STAGE_WIDTH, maxHeight / STAGE_HEIGHT, 1.3f)
        Box(
            modifier = Modifier
                .requiredStage()
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                },
        ) { content() }
    }
}
