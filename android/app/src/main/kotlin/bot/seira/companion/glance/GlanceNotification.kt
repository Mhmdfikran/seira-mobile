package bot.seira.companion.glance

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import android.text.StaticLayout
import android.text.format.DateFormat
import android.text.TextPaint
import android.util.TypedValue
import java.util.Date
import androidx.core.app.NotificationCompat
import bot.seira.companion.R
import androidx.core.graphics.drawable.IconCompat
import bot.seira.companion.core.Glance
import bot.seira.companion.core.GlanceActivity
import bot.seira.companion.core.GlanceAsk
import bot.seira.companion.core.GlanceBot
import bot.seira.companion.core.GlanceFailure
import bot.seira.companion.core.GlanceSteps
import bot.seira.companion.core.GlanceAskKind
import bot.seira.companion.core.GlanceBudget
import bot.seira.companion.core.GlanceEntry
import bot.seira.companion.core.GlanceState
import bot.seira.companion.notifications.NotificationActions
import bot.seira.companion.notifications.NotificationIntents
import bot.seira.companion.notifications.NotificationText

/** Builds the one ongoing Glance notification. Pure: it reads nothing but its arguments. */
object GlanceNotification {
    const val CHANNEL_ID = "glance"
    const val TAG = "glance"
    const val NOTIFICATION_ID = 4101

    private const val CREW_MAX = 2
    private const val LINE_CHARS = 30
    private const val LINES = 6
    private const val MIN_LINE_CHARS = 10
    private const val SHADE_MARGIN_DP = 128

    /** The text one Glance notification shows without a cut. */
    fun budget(fontScale: Float): GlanceBudget =
        GlanceBudget((LINE_CHARS / fontScale.coerceAtLeast(0.5f)).toInt().coerceAtLeast(MIN_LINE_CHARS), LINES)

    /**
     * Security: Allow once shows only when the char budget passes and a real layout of the exact
     * big text, at 14sp in the narrow shade, fits [LINES] lines. The budget alone is a pre-filter.
     */
    fun canAllow(context: Context, ask: GlanceAsk, budget: GlanceBudget, widthPx: Int = shadeWidthPx(context)): Boolean =
        ask.canAllow(budget) && fitsLayout(context, ask.title + "\n" + ask.detail, widthPx)

    fun fitsLayout(context: Context, text: String, widthPx: Int = shadeWidthPx(context)): Boolean {
        if (widthPx <= 0) return false
        val paint = TextPaint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 14f, context.resources.displayMetrics)
        }
        val layout = StaticLayout.Builder.obtain(text, 0, text.length, paint, widthPx).build()
        return layout.lineCount <= LINES
    }

    private fun shadeWidthPx(context: Context): Int {
        val configuration = context.resources.configuration
        val dp = minOf(configuration.screenWidthDp, configuration.screenHeightDp) - SHADE_MARGIN_DP
        return (dp * context.resources.displayMetrics.density).toInt()
    }

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val system = context.getSystemService(NotificationManager::class.java) ?: return
        if (system.getNotificationChannel(CHANNEL_ID) != null) return
        system.createNotificationChannel(
            NotificationChannel(
                CHANNEL_ID,
                context.getString(R.string.glance_channel_name),
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = context.getString(R.string.glance_channel_description)
                setSound(null, null)
                enableVibration(false)
                enableLights(false)
                setShowBadge(false)
            },
        )
    }

    fun stateWord(context: Context, state: GlanceState): String = context.getString(
        when (state) {
            GlanceState.WORKING -> R.string.glance_working
            GlanceState.NEEDS -> R.string.glance_needs_you
            GlanceState.QUESTION -> R.string.glance_question
            GlanceState.FAILED -> R.string.glance_failed
            GlanceState.DONE -> R.string.glance_finished
        },
    )

    fun activityWord(context: Context, activity: GlanceActivity): String = context.getString(
        when (activity) {
            GlanceActivity.WRITE -> R.string.glance_activity_write
            GlanceActivity.EDIT -> R.string.glance_activity_edit
            GlanceActivity.COMMAND -> R.string.glance_activity_command
            GlanceActivity.WEB -> R.string.glance_activity_web
            GlanceActivity.READ -> R.string.glance_activity_read
            GlanceActivity.FETCH -> R.string.glance_activity_fetch
            GlanceActivity.SEARCH -> R.string.glance_activity_search
            GlanceActivity.TOOL -> R.string.glance_activity_tool
        },
    )

    private fun title(context: Context, bot: GlanceBot, couldNotSend: Boolean): String = when {
        couldNotSend -> bot.name
        bot.state == GlanceState.WORKING -> context.getString(R.string.glance_title_working, bot.name)
        bot.state == GlanceState.DONE -> context.getString(R.string.glance_title_finished, bot.name)
        bot.state == GlanceState.FAILED -> context.getString(R.string.glance_title_failed, bot.name)
        else -> bot.name
    }

    private fun workingLines(context: Context, bot: GlanceBot, joinDetail: Boolean = false): List<String> {
        val line = bot.line.takeIf { it.isNotBlank() }
        val activity = bot.activity?.let { activityWord(context, it) }
        val step = bot.steps?.let { context.getString(R.string.glance_step_of, it.number, it.total) }
        val lines = if (joinDetail) {
            listOfNotNull(line, listOfNotNull(activity, step).takeIf { it.isNotEmpty() }?.joinToString(" \u00B7 "))
        } else {
            listOfNotNull(line, activity, step)
        }
        return lines.ifEmpty { listOf(context.getString(R.string.glance_working)) }
    }

    private fun failureText(context: Context, bot: GlanceBot): String = when (val failure = bot.failure) {
        is GlanceFailure.Limit -> failure.resetsAt
            ?.let { context.getString(R.string.glance_failed_limit_until, DateFormat.getTimeFormat(context).format(Date(it))) }
            ?: context.getString(R.string.glance_failed_limit)
        GlanceFailure.Setup -> context.getString(R.string.glance_failed_setup)
        else -> context.getString(R.string.glance_failed_other)
    }

    private fun doneDetail(context: Context, bot: GlanceBot): String? = listOfNotNull(
        bot.durationMs?.let { "${it / 60_000}:${((it / 1000) % 60).toString().padStart(2, '0')}" },
        bot.filesChanged?.takeIf { it > 0 }
            ?.let { context.resources.getQuantityString(R.plurals.glance_files_changed, it, it) },
    ).takeIf { it.isNotEmpty() }?.joinToString(" \u00B7 ")

    private fun crewLine(context: Context, bot: GlanceBot): String =
        bot.name + ": " + if (bot.state == GlanceState.WORKING) bot.line.ifBlank { stateWord(context, bot.state) } else stateWord(context, bot.state)

    private fun chip(context: Context, bot: GlanceBot): String? = when (bot.state) {
        GlanceState.WORKING -> null
        GlanceState.NEEDS ->
            if (bot.ask?.kind == GlanceAskKind.APPROVAL) context.getString(R.string.glance_chip_allow) else stateWord(context, bot.state)
        GlanceState.QUESTION -> context.getString(R.string.glance_chip_asks)
        GlanceState.FAILED -> stateWord(context, bot.state)
        GlanceState.DONE -> context.getString(R.string.glance_chip_done)
    }

    /**
     * [others] are the next bots after [entry], at most two show. [now] anchors the clock of a
     * working bot. Security: the lock screen copy carries only the name and the state word.
     */
    fun build(
        context: Context,
        entry: GlanceEntry,
        avatar: Bitmap?,
        budget: GlanceBudget,
        couldNotSend: Boolean,
        promotionSdk: Int = Build.VERSION.SDK_INT,
        others: List<GlanceEntry> = emptyList(),
        now: Long = System.currentTimeMillis(),
    ): Notification {
        ensureChannel(context)
        val bot = entry.bot
        val ask = bot.ask
        val word = stateWord(context, bot.state)
        val showAsk = ask != null && !couldNotSend && bot.state == GlanceState.NEEDS
        val working = bot.state == GlanceState.WORKING && !couldNotSend
        val ongoing = bot.state != GlanceState.DONE

        val crew = if (showAsk) emptyList() else others.take(CREW_MAX).map { crewLine(context, it.bot) }
        val lines: List<String> = when {
            couldNotSend -> listOf(context.getString(R.string.glance_could_not_send))
            showAsk -> listOf(if (canAllow(context, ask!!, budget)) ask.title + "\n" + ask.detail else ask.title)
            bot.state == GlanceState.WORKING -> workingLines(context, bot, joinDetail = crew.isNotEmpty())
            bot.state == GlanceState.QUESTION -> listOf(ask?.title?.takeIf { it.isNotBlank() } ?: word)
            bot.state == GlanceState.DONE -> listOf(bot.summary.ifBlank { context.getString(R.string.glance_finished_text) })
            bot.state == GlanceState.FAILED -> listOf(failureText(context, bot))
            else -> listOf(word)
        }
        val collapsed = when {
            showAsk -> word
            working -> lines.joinToString(" \u00B7 ")
            else -> lines.first().substringBefore('\n')
        }

        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_seira_mark)
            .setContentTitle(NotificationText.anchored(title(context, bot, couldNotSend)))
            .setContentText(NotificationText.anchored(collapsed))
            .setOngoing(ongoing)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setShowWhen(false)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setCategory(if (working) NotificationCompat.CATEGORY_PROGRESS else NotificationCompat.CATEGORY_STATUS)
            .setContentIntent(NotificationIntents.openPending(context, bot.botId, bot.threadId, kindOf(ask)))
            .setPublicVersion(publicVersion(context, bot, word))
        if (avatar != null) builder.setLargeIcon(avatar)
        if (!couldNotSend && bot.state == GlanceState.DONE) {
            doneDetail(context, bot)?.let { builder.setSubText(NotificationText.anchored(it)) }
            entry.until?.let { builder.setTimeoutAfter((it - now).coerceAtLeast(1)) }
        }
        if (working) {
            builder.setShowWhen(true).setWhen(minOf(entry.startedAt, now)).setUsesChronometer(true)
        }

        val steps = bot.steps.takeIf { working }
        if (working && crew.isEmpty() && promotionSdk >= 36) {
            builder.setStyle(progressStyle(steps, avatar))
        } else {
            val body = (lines + crew).joinToString("\n")
            builder.setStyle(NotificationCompat.BigTextStyle().bigText(NotificationText.anchored(body)))
            if (working && crew.isEmpty()) {
                if (steps != null) builder.setProgress(steps.total, steps.done, false) else builder.setProgress(0, 0, true)
            }
        }

        addActions(context, builder, bot, ask, budget, couldNotSend, showAsk)

        if (promotionSdk >= 36) {
            builder.setRequestPromotedOngoing(ongoing)
            chip(context, bot)?.let(builder::setShortCriticalText)
        }
        return builder.build()
    }

    private fun progressStyle(steps: GlanceSteps?, avatar: Bitmap?): NotificationCompat.ProgressStyle {
        val style = NotificationCompat.ProgressStyle()
        if (steps != null && steps.hasSegments) {
            repeat(steps.total) { style.addProgressSegment(NotificationCompat.ProgressStyle.Segment(1)) }
            style.setProgress(steps.done)
            if (avatar != null) style.setProgressTrackerIcon(IconCompat.createWithBitmap(avatar))
        } else {
            style.setProgressIndeterminate(true)
        }
        return style
    }

    private fun publicVersion(context: Context, bot: GlanceBot, word: String): Notification =
        NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_seira_mark)
            .setContentTitle(NotificationText.anchored(bot.name))
            .setContentText(NotificationText.anchored(word))
            .build()

    private fun addActions(
        context: Context,
        builder: NotificationCompat.Builder,
        bot: GlanceBot,
        ask: GlanceAsk?,
        budget: GlanceBudget,
        couldNotSend: Boolean,
        showAsk: Boolean,
    ) {
        val open = { label: Int, composer: Boolean ->
            NotificationActions.reviewAction(context, context.getString(label), bot.botId, bot.threadId, kindOf(ask), focusComposer = composer)
        }
        if (couldNotSend) {
            builder.addAction(open(R.string.glance_open_chat, false))
            return
        }
        when (bot.state) {
            GlanceState.WORKING -> {
                builder.addAction(
                    GlanceActions.answerAction(context, context.getString(R.string.glance_stop), GlanceActions.Choice.STOP, bot.botId, bot.threadId),
                )
                builder.addAction(open(R.string.glance_open_chat, false))
            }
            GlanceState.NEEDS -> {
                if (showAsk && ask!!.canDeny) {
                    builder.addAction(
                        GlanceActions.answerAction(
                            context, context.getString(R.string.glance_deny), GlanceActions.Choice.DENY,
                            bot.botId, bot.threadId, ask.requestId,
                        ),
                    )
                    if (canAllow(context, ask, budget)) {
                        builder.addAction(
                            GlanceActions.answerAction(
                                context, context.getString(R.string.glance_allow_once), GlanceActions.Choice.ALLOW,
                                bot.botId, bot.threadId, ask.requestId,
                            ),
                        )
                    }
                }
                builder.addAction(open(R.string.glance_open_chat, false))
            }
            GlanceState.QUESTION -> {
                val options = ask?.options.orEmpty().take(Glance.OPTIONS_MAX)
                if (ask != null) {
                    for (option in options) {
                        builder.addAction(
                            GlanceActions.answerAction(
                                context, option, GlanceActions.Choice.ANSWER, bot.botId, bot.threadId, ask.requestId, option,
                            ),
                        )
                    }
                    builder.addAction(
                        GlanceActions.replyAction(context, context.getString(R.string.glance_reply), bot.botId, bot.threadId, ask.requestId),
                    )
                }
                if (options.isEmpty()) builder.addAction(open(R.string.glance_open_chat, false))
            }
            GlanceState.DONE -> {
                builder.addAction(open(R.string.glance_read_reply, false))
                builder.addAction(open(R.string.glance_next_task, true))
            }
            GlanceState.FAILED -> {
                if (bot.canRetry) {
                    builder.addAction(
                        GlanceActions.answerAction(
                            context, context.getString(R.string.glance_try_again), GlanceActions.Choice.RETRY, bot.botId, bot.threadId,
                        ),
                    )
                }
                builder.addAction(open(R.string.glance_open_chat, false))
            }
        }
    }

    private fun kindOf(ask: GlanceAsk?): String? = when (ask?.kind) {
        GlanceAskKind.APPROVAL -> "approval"
        GlanceAskKind.QUESTION -> "question"
        else -> null
    }
}
