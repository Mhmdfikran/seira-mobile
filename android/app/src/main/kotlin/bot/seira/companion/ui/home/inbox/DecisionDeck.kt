package bot.seira.companion.ui.home.inbox

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import bot.seira.companion.core.OptionCard
import bot.seira.companion.ui.CardSwipe
import bot.seira.companion.ui.ChatUpdate
import bot.seira.companion.ui.SwipeConfirmRow
import bot.seira.companion.ui.SwipeSide
import bot.seira.companion.ui.SwipeableCardFrame
import bot.seira.companion.ui.TactileAction
import bot.seira.companion.ui.play
import bot.seira.companion.ui.rememberHaptics
import bot.seira.companion.ui.theme.Seira
import bot.seira.companion.ui.theme.rememberReducedMotion
import bot.seira.companion.ui.theme.seiraTween
import kotlinx.coroutines.launch

internal const val DECISION_DECK_TAG = "decision-deck"

private data class AskedSwipe(val key: String, val side: SwipeSide)

/**
 * The decisions as a stack, one card at a time (seira-bot/seira#602).
 *
 * Security invariant: a swipe takes the card off the stack and asks; the answer
 * goes out only from "Confirm", and only while the same request still waits.
 */
@Composable
internal fun DecisionDeck(
    decisions: List<ChatUpdate>,
    onAnswer: suspend (ChatUpdate, OptionCard, String) -> Unit,
    onOpenChat: (ChatUpdate) -> Unit,
    modifier: Modifier = Modifier,
) {
    val scope = rememberCoroutineScope()
    val haptics = rememberHaptics()
    val reduced = rememberReducedMotion()
    var later by remember { mutableStateOf(emptyList<String>()) }
    var asked by remember { mutableStateOf<AskedSwipe?>(null) }
    var answering by remember { mutableStateOf(false) }
    var firstKey by remember { mutableStateOf<String?>(null) }

    val askedUpdate = InboxDeck.asked(decisions, asked?.key)
    LaunchedEffect(asked, askedUpdate == null) {
        if (askedUpdate == null) asked = null
    }
    val queue = InboxDeck.order(decisions, later).filter { it !== askedUpdate }
    val top = queue.firstOrNull()

    Column(
        modifier = modifier.fillMaxWidth().testTag(DECISION_DECK_TAG),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (top != null) {
            val topKey = InboxDeck.key(top)
            val behind = (queue.size - 1).coerceAtMost(MAX_BEHIND)
            Box(modifier = Modifier.fillMaxWidth().padding(bottom = EDGE * behind)) {
                for (depth in behind downTo 1) {
                    CardEdge(depth, Modifier.matchParentSize())
                }
                key(topKey) {
                    val rise = remember { Animatable(if (firstKey == null || reduced) 1f else RISE_FROM) }
                    LaunchedEffect(Unit) {
                        firstKey = topKey
                        rise.animateTo(1f, seiraTween(RISE_MILLIS, reduced))
                    }
                    SwipeableCardFrame(
                        enabled = InboxDeck.isSwipeable(top) && !answering,
                        shape = CARD_SHAPE,
                        onThreshold = { haptics.play(TactileAction.SWIPE_THRESHOLD) },
                        onDecision = { asked = AskedSwipe(topKey, it) },
                        modifier = Modifier.graphicsLayer {
                            scaleX = rise.value
                            scaleY = rise.value
                        },
                        leaves = true,
                    ) {
                        DecisionCard(
                            update = top,
                            onAnswer = { card, choice -> onAnswer(top, card, choice) },
                            onOpenChat = { onOpenChat(top) },
                            onNotNow = if (queue.size > 1) {
                                { later = later.filterNot { it == topKey } + topKey }
                            } else {
                                null
                            },
                        )
                    }
                }
            }
        }

        val swipe = asked
        val askedCard = askedUpdate?.card
        val choice = if (swipe != null && askedCard != null) CardSwipe.choiceFor(askedCard, swipe.side) else null
        if (swipe != null && askedUpdate != null && askedCard != null && choice != null) {
            SwipeConfirmRow(
                side = swipe.side,
                enabled = !answering,
                onConfirm = {
                    haptics.play(TactileAction.CHOOSE_APPROVAL)
                    answering = true
                    scope.launch {
                        onAnswer(askedUpdate, askedCard, choice)
                        answering = false
                        if (asked == swipe) asked = null
                    }
                },
                onCancel = { asked = null },
                subject = "${askedUpdate.chat.name} · ${InboxDecisions.title(askedUpdate)}",
            )
        }
    }
}

/** The lower edge of a card that waits behind the top one. */
@Composable
private fun CardEdge(depth: Int, modifier: Modifier) {
    val colors = Seira.colors
    Box(
        modifier = modifier
            .offset(y = EDGE * depth)
            .padding(start = EDGE_INSET * depth, end = EDGE_INSET * depth)
            .background(if (depth == 1) colors.s2 else colors.s3, CARD_SHAPE)
            .border(1.dp, colors.hairline, CARD_SHAPE),
    )
}

private val CARD_SHAPE = RoundedCornerShape(22.dp)
private val EDGE = 9.dp
private val EDGE_INSET = 10.dp
private const val MAX_BEHIND = 2
private const val RISE_FROM = 0.955f
private const val RISE_MILLIS = 260
