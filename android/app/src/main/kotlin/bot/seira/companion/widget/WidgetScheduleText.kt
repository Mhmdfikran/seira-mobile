package bot.seira.companion.widget

import android.content.Context
import bot.seira.companion.R
import bot.seira.companion.core.RoutineSchedule
import bot.seira.companion.ui.RelativeStamp
import java.time.ZoneId
import java.util.Locale

/** One line that says when a routine runs, in the language of the phone. It mirrors the profile screen's text. */
internal object WidgetScheduleText {
    fun of(context: Context, schedule: RoutineSchedule): String = when (schedule.type) {
        RoutineSchedule.Kind.ONCE -> schedule.at?.let {
            RelativeStamp.dateAndTime(it, ZoneId.systemDefault(), Locale.getDefault())
        } ?: context.getString(R.string.mobile_routine_date_unavailable)

        RoutineSchedule.Kind.INTERVAL -> schedule.everyMinutes?.let { minutes ->
            val cadence = context.resources.getQuantityString(R.plurals.mobile_routine_every_minutes, minutes, minutes)
            schedule.anchorAt?.let { anchor ->
                context.getString(
                    R.string.mobile_routine_interval_with_start,
                    cadence,
                    RelativeStamp.dateAndTime(anchor.toDouble(), ZoneId.systemDefault(), Locale.getDefault()),
                )
            } ?: cadence
        } ?: context.getString(R.string.mobile_routine_interval_unavailable)

        RoutineSchedule.Kind.DAILY -> {
            val selected = schedule.weekdays.orEmpty()
            val days = when {
                selected.size == 7 -> context.getString(R.string.mobile_every_day_3b2eb513)
                selected == listOf(1, 2, 3, 4, 5) -> context.getString(R.string.mobile_weekdays_4ffc67b6)
                else -> selected.mapNotNull { weekdayShort(it) }
                    .joinToString(context.getString(R.string.mobile_routine_weekday_separator)) { context.getString(it) }
            }
            context.getString(R.string.mobile_routine_daily_at, days, schedule.time ?: "—")
        }

        RoutineSchedule.Kind.UNKNOWN -> context.getString(R.string.mobile_routine_newer_schedule)
    }

    private fun weekdayShort(day: Int): Int? = when (day) {
        0 -> R.string.mobile_routine_sunday_short
        1 -> R.string.mobile_routine_monday_short
        2 -> R.string.mobile_routine_tuesday_short
        3 -> R.string.mobile_routine_wednesday_short
        4 -> R.string.mobile_routine_thursday_short
        5 -> R.string.mobile_routine_friday_short
        6 -> R.string.mobile_routine_saturday_short
        else -> null
    }
}
