package bot.seira.companion.widget

import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.os.SystemClock
import android.util.TypedValue
import android.widget.RemoteViews
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.appwidget.AndroidRemoteViews
import androidx.glance.appwidget.cornerRadius
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.width
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import bot.seira.companion.R
import bot.seira.companion.notifications.NotificationIntents

/** What every new widget draws from: the snapshot, the faces and the button notes. */
internal class WidgetModel(
    val snapshot: WidgetSnapshot?,
    val now: Long,
    val face: (WidgetSnapshot.Row) -> Bitmap,
    val feedback: (String) -> WidgetFeedback.State? = { null },
    val latestChip: WidgetFeedback.State? = null,
    /** When the Live call that runs now began, or null when no call runs. */
    val callSince: Long? = null,
) {
    val paired: Boolean get() = snapshot != null
    val rows: List<WidgetSnapshot.Row> get() = snapshot?.rows.orEmpty()
    val working: List<WidgetSnapshot.Row> get() = rows.filter { it.kind == WidgetSnapshot.Kind.WORKING }
    val needing: List<WidgetSnapshot.Row> get() = rows.filter { it.kind == WidgetSnapshot.Kind.NEEDS_YOU }
    val routines: List<WidgetSnapshot.RoutineRow> get() = snapshot?.routines.orEmpty().filter { it.nextRunAt > now }
    val prompts: List<WidgetSnapshot.Prompt> get() = snapshot?.prompts.orEmpty()
}

internal object WidgetModels {
    fun load(context: Context): WidgetModel {
        val store = WidgetSnapshotStore.forContext(context)
        val snapshot = store.read()
        val faces = WidgetFaces(context, store)
        val bitmaps = snapshot?.rows.orEmpty().associate { it.chatKey to faces.load(it) }
        val feedback = WidgetFeedback(context)
        val now = System.currentTimeMillis()
        return WidgetModel(
            snapshot = snapshot,
            now = now,
            face = { row -> bitmaps[row.chatKey] ?: WidgetFaces.dot(row.color) },
            feedback = { target -> feedback.state(target, now) },
            latestChip = feedback.latest(WidgetFeedback.CHIP_PREFIX, now),
            callSince = TalkWidgetState.since(context),
        )
    }
}

internal val WidgetTone.provider: ColorProvider get() = ColorProvider(color)

@Composable
internal fun WidgetFrame(padding: Dp = 12.dp, content: @Composable () -> Unit) {
    GlanceTheme {
        Box(
            modifier = GlanceModifier.fillMaxSize()
                .background(GlanceTheme.colors.widgetBackground)
                .cornerRadius(20.dp)
                .padding(padding),
        ) { content() }
    }
}

@Composable
internal fun WidgetNotice(text: String) {
    Box(modifier = GlanceModifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text(text, style = captionStyle(), maxLines = 3)
    }
}

@Composable
internal fun Head(face: Bitmap, size: Dp) {
    Image(ImageProvider(face), contentDescription = null, modifier = GlanceModifier.size(size))
}

@Composable
internal fun nameStyle(sizeSp: Int = 13) =
    TextStyle(color = GlanceTheme.colors.onSurface, fontSize = sizeSp.sp, fontWeight = FontWeight.Bold)

@Composable
internal fun captionStyle() = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 11.sp)

@Composable
internal fun bodyStyle() = TextStyle(color = GlanceTheme.colors.onSurface, fontSize = 12.sp)

@Composable
internal fun numberStyle() = TextStyle(color = GlanceTheme.colors.onSurface, fontSize = 22.sp, fontWeight = FontWeight.Bold)

/**
 * A running clock. [from] is when a count-up began, or when a count-down ends. The system draws and
 * ticks it, so the widget is not redrawn every second.
 */
@Composable
internal fun Clock(from: Long, now: Long, countDown: Boolean, sizeSp: Float = 12f, widthEm: Float = CLOCK_WIDTH_EM) {
    val context = LocalContext.current
    val box = GlanceModifier.width((sizeSp * widthEm).dp).height((sizeSp * CLOCK_HEIGHT_EM).dp)
    AndroidRemoteViews(clockViews(context, from, now, countDown, sizeSp), box)
}

/** A remote view takes all free space in a row or column, so the clock gets a size that fits `0:00:00`. */
internal const val CLOCK_WIDTH_EM = 4.4f
private const val CLOCK_HEIGHT_EM = 1.35f

internal fun clockViews(context: Context, from: Long, now: Long, countDown: Boolean, sizeSp: Float): RemoteViews {
    val offset = if (countDown) from - now else -(now - from)
    val dark = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
    return RemoteViews(context.packageName, R.layout.widget_clock).apply {
        setChronometerCountDown(R.id.widget_clock, countDown)
        setChronometer(R.id.widget_clock, SystemClock.elapsedRealtime() + offset, null, true)
        setTextColor(R.id.widget_clock, if (dark) CLOCK_DARK else CLOCK_LIGHT)
        setTextViewTextSize(R.id.widget_clock, TypedValue.COMPLEX_UNIT_SP, sizeSp)
    }
}

private const val CLOCK_DARK = 0xFFC9C5CA.toInt()
private const val CLOCK_LIGHT = 0xFF49454F.toInt()

internal fun openChatIntent(context: Context, row: WidgetSnapshot.Row) = openIntent(context, row)

internal fun openBotIntent(context: Context, botId: String, threadId: String) =
    NotificationIntents.openIntent(context, botId, threadId)

internal fun openAppIntent(context: Context) =
    context.packageManager.getLaunchIntentForPackage(context.packageName)
        ?: android.content.Intent(android.content.Intent.ACTION_MAIN).setPackage(context.packageName)

/** `Step n of m`, or null when the bot did not report steps. */
internal fun stepText(context: Context, row: WidgetSnapshot.Row): String? {
    val total = row.stepsTotal ?: return null
    val done = row.stepsDone ?: return null
    if (total < 2) return null
    return context.getString(R.string.glance_step_of, (done + 1).coerceAtMost(total), total)
}

@Composable
internal fun FullWidth(content: @Composable () -> Unit) {
    Box(modifier = GlanceModifier.fillMaxWidth()) { content() }
}
