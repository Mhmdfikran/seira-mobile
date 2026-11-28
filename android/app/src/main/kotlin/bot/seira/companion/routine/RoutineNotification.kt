package bot.seira.companion.routine

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import bot.seira.companion.MainActivity
import bot.seira.companion.R
import bot.seira.companion.notifications.NotificationActions
import bot.seira.companion.notifications.NotificationIntents
import bot.seira.companion.notifications.NotificationText

/** The silent countdown that shows shortly before a routine starts. Pure: it reads only its arguments. */
object RoutineNotification {
    const val CHANNEL_ID = "routine_countdown"
    const val TAG = "routine_countdown"
    const val NOTIFICATION_ID = 4102
    const val ACTION_RUN = "bot.seira.companion.action.ROUTINE_RUN"
    const val EXTRA_ROUTINE_ID = "seira.routine.id"

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val system = context.getSystemService(NotificationManager::class.java) ?: return
        if (system.getNotificationChannel(CHANNEL_ID) != null) return
        system.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, context.getString(R.string.routine_channel_name), NotificationManager.IMPORTANCE_LOW)
                .apply {
                    description = context.getString(R.string.routine_channel_description)
                    setSound(null, null)
                    enableVibration(false)
                    enableLights(false)
                    setShowBadge(false)
                },
        )
    }

    fun runIntent(context: Context, routineId: String): Intent =
        Intent(context, RoutineActionReceiver::class.java).apply {
            action = ACTION_RUN
            data = Uri.parse("seira://routine/run/${Uri.encode(routineId)}")
            putExtra(EXTRA_ROUTINE_ID, routineId)
        }

    fun build(
        context: Context,
        upcoming: RoutineCountdown.Upcoming,
        avatar: Bitmap?,
        now: Long = System.currentTimeMillis(),
        promotionSdk: Int = Build.VERSION.SDK_INT,
        couldNotStart: Boolean = false,
    ): Notification {
        ensureChannel(context)
        val run = PendingIntent.getBroadcast(
            context,
            upcoming.routineId.hashCode(),
            runIntent(context, upcoming.routineId),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_seira_mark)
            .setContentTitle(NotificationText.anchored(context.getString(R.string.routine_starts_soon, upcoming.name)))
            .setContentText(
                NotificationText.anchored(
                    if (couldNotStart) context.getString(R.string.routine_could_not_start) else upcoming.botName,
                ),
            )
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setShowWhen(true)
            .setWhen(upcoming.runAt)
            .setUsesChronometer(true)
            .setChronometerCountDown(true)
            .setTimeoutAfter((upcoming.runAt - now).coerceAtLeast(1))
            .setContentIntent(open(context, upcoming))
            .setPublicVersion(
                NotificationCompat.Builder(context, CHANNEL_ID)
                    .setSmallIcon(R.drawable.ic_seira_mark)
                    .setContentTitle(NotificationText.anchored(upcoming.botName))
                    .build(),
            )
            .addAction(
                NotificationCompat.Action.Builder(0, context.getString(R.string.routine_run_now), run)
                    .setSemanticAction(NotificationCompat.Action.SEMANTIC_ACTION_NONE)
                    .setShowsUserInterface(false)
                    .setAuthenticationRequired(true)
                    .build(),
            )
            .addAction(openAction(context, upcoming))
        if (avatar != null) builder.setLargeIcon(avatar)
        if (promotionSdk >= 36) builder.setRequestPromotedOngoing(true)
        return builder.build()
    }

    private fun intentFor(context: Context, upcoming: RoutineCountdown.Upcoming): Intent =
        if (upcoming.threadId.isBlank()) {
            Intent(context, MainActivity::class.java)
                .setAction(Intent.ACTION_MAIN)
                .addCategory(Intent.CATEGORY_LAUNCHER)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        } else {
            NotificationIntents.openIntent(context, upcoming.botId, upcoming.threadId)
        }

    private fun open(context: Context, upcoming: RoutineCountdown.Upcoming): PendingIntent =
        PendingIntent.getActivity(
            context, 0, intentFor(context, upcoming), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

    private fun openAction(context: Context, upcoming: RoutineCountdown.Upcoming): NotificationCompat.Action =
        if (upcoming.threadId.isBlank()) {
            NotificationCompat.Action.Builder(0, context.getString(R.string.routine_open), open(context, upcoming))
                .setSemanticAction(NotificationCompat.Action.SEMANTIC_ACTION_NONE)
                .setShowsUserInterface(true)
                .build()
        } else {
            NotificationActions.reviewAction(context, context.getString(R.string.routine_open), upcoming.botId, upcoming.threadId, null)
        }
}
