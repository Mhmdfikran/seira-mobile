package bot.seira.companion.ui.home.inbox

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import bot.seira.companion.R
import bot.seira.companion.core.OptionCard
import bot.seira.companion.core.stacksOptions
import bot.seira.companion.ui.CharacterMood
import bot.seira.companion.ui.ChatAvatar
import bot.seira.companion.ui.ChatUpdate
import bot.seira.companion.ui.TactileAction
import bot.seira.companion.ui.localizedUpdateLine
import bot.seira.companion.ui.play
import bot.seira.companion.ui.rememberHaptics
import bot.seira.companion.ui.theme.Seira
import bot.seira.companion.ui.theme.SeiraType
import kotlinx.coroutines.launch

/**
 * One decision that waits for the person. [onAnswer] must be the same session call
 * as the card in the chat, so an answer settles the card everywhere.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun DecisionCard(
    update: ChatUpdate,
    onAnswer: suspend (OptionCard, String) -> Unit,
    onOpenChat: () -> Unit,
    modifier: Modifier = Modifier,
    /** Puts the card at the back of the deck; null when nothing waits behind it. */
    onNotNow: (() -> Unit)? = null,
) {
    val colors = Seira.colors
    val scope = rememberCoroutineScope()
    val haptics = rememberHaptics()
    var answering by remember(update.id) { mutableStateOf(false) }

    val card = update.card
    val answer = remember(card) { InboxDecisions.answer(card) }
    val detail = remember(update) { InboxDecisions.detail(update) }?.let { localizedUpdateLine(it) }
    val kindLabel = when (InboxDecisions.kind(card)) {
        DecisionKind.APPROVAL -> stringResource(R.string.inbox_kind_approval)
        DecisionKind.QUESTION -> stringResource(R.string.inbox_kind_question)
        DecisionKind.WAITING -> stringResource(R.string.mobile_needs_you_0d9d0df1)
    }
    val shape = RoundedCornerShape(22.dp)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(colors.s1, shape)
            .border(1.dp, colors.hairline, shape)
            .padding(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 6.dp)
            .testTag("decision-${update.id}"),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ChatAvatar(chat = update.chat, size = 44.dp, state = CharacterMood.IDLE, animated = false)
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = update.chat.name,
                    style = SeiraType.headline,
                    color = colors.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(text = kindLabel, style = SeiraType.caption, color = colors.warning)
            }
        }

        val title = InboxDecisions.title(update)
        if (title != update.chat.name) {
            Text(
                text = title,
                fontSize = 20.sp,
                lineHeight = 26.sp,
                fontWeight = FontWeight.SemiBold,
                color = colors.ink,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
        }

        detail?.let {
            Text(
                text = it,
                fontSize = 14.sp,
                lineHeight = 20.sp,
                color = colors.ink2,
                maxLines = 6,
                overflow = TextOverflow.Ellipsis,
                modifier = if (card?.isPermission == true) {
                    Modifier
                        .fillMaxWidth()
                        .background(colors.s2, RoundedCornerShape(14.dp))
                        .padding(12.dp)
                } else {
                    Modifier
                },
            )
        }

        when (answer) {
            is DecisionAnswer.Options -> {
                val choose: (String) -> Unit = { option ->
                    if (card != null) {
                        haptics.play(TactileAction.CHOOSE_APPROVAL)
                        answering = true
                        scope.launch {
                            onAnswer(card, option)
                            answering = false
                        }
                    }
                }
                val sideBySide = card?.stacksOptions == false && answer.labels.size == 2
                if (sideBySide) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        answer.labels.forEach { option ->
                            DecisionButton(
                                label = option,
                                filled = option == answer.primary,
                                enabled = !answering,
                                onClick = { choose(option) },
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                } else {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        answer.labels.forEach { option ->
                            DecisionButton(
                                label = option,
                                filled = option == answer.primary,
                                enabled = !answering && card != null,
                                onClick = { choose(option) },
                            )
                        }
                    }
                }
            }
            DecisionAnswer.InChat -> DecisionButton(
                label = stringResource(R.string.inbox_answer_in_chat),
                filled = true,
                enabled = true,
                onClick = onOpenChat,
            )
            DecisionAnswer.ReviewSkill -> Text(
                text = stringResource(R.string.inbox_review_skill_in_chat),
                style = SeiraType.caption,
                color = colors.ink3,
            )
            DecisionAnswer.None -> Unit
        }

        val openLabel = stringResource(R.string.inbox_open_chat_with, update.chat.name)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            DecisionLink(
                text = stringResource(R.string.inbox_open_in_chat),
                onClick = onOpenChat,
                modifier = Modifier.semantics { contentDescription = openLabel },
            )
            if (onNotNow != null) {
                DecisionLink(
                    text = stringResource(R.string.mobile_not_now_e4571490),
                    onClick = onNotNow,
                    modifier = Modifier.testTag("decision-not-now"),
                )
            }
        }
    }
}

@Composable
private fun DecisionLink(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(CircleShape)
            .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.CenterStart,
    ) {
        Text(
            text = text,
            fontSize = 13.sp,
            color = Seira.colors.ink3,
            textDecoration = TextDecoration.Underline,
        )
    }
}

@Composable
private fun DecisionButton(
    label: String,
    filled: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = Seira.colors
    Box(
        modifier = modifier
            .heightIn(min = 48.dp)
            .alpha(if (enabled) 1f else 0.5f)
            .clip(CircleShape)
            .background(if (filled) colors.primary else Color.Transparent, CircleShape)
            .then(if (filled) Modifier else Modifier.border(1.dp, colors.line2, CircleShape))
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 18.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium,
            color = if (filled) colors.onPrimary else colors.ink,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
