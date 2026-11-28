package bot.seira.companion.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import bot.seira.companion.R
import bot.seira.companion.widgetaction.SendPromptCallback

/** Quick task (4x1 and 4x2): a New task field, a mic, and the last prompts as chips. */
class QuickTaskWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Responsive(setOf(ONE_ROW, TWO_ROWS))

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val initial = WidgetModels.load(context)
        provideContent { QuickTaskContent(rememberWidgetModel(context, initial)) }
    }

    companion object {
        val ONE_ROW = DpSize(250.dp, 40.dp)
        val TWO_ROWS = DpSize(250.dp, 110.dp)
    }
}

class QuickTaskWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = QuickTaskWidget()
}

@Composable
internal fun QuickTaskContent(model: WidgetModel) {
    val context = LocalContext.current
    val size = LocalSize.current
    val field = if (size.height < 80.dp) 28.dp else 36.dp
    WidgetFrame(padding = 6.dp) {
        if (!model.paired) {
            WidgetNotice(context.getString(R.string.widget_open_to_pair))
            return@WidgetFrame
        }
        val slots = ((size.height.value - FIELD_BLOCK_DP) / CHIP_DP).toInt().coerceIn(0, CHIPS_MAX)
        Column(modifier = GlanceModifier.fillMaxSize()) {
            Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                NewTaskField(context, model, GlanceModifier.defaultWeight(), field)
                Spacer(GlanceModifier.width(8.dp))
                MicButton(context, field)
            }
            val note = model.latestChip
            val chips = if (note != null) model.prompts.take((slots - 1).coerceAtLeast(0)) else model.prompts.take(slots)
            if (note != null && slots > 0) {
                Spacer(GlanceModifier.height(4.dp))
                Text(
                    context.getString(if (note == WidgetFeedback.State.SENT) R.string.widget_sent else R.string.widget_send_failed),
                    style = TextStyle(
                        color = (if (note == WidgetFeedback.State.SENT) WidgetTone.DONE else WidgetTone.FAILED).provider,
                        fontSize = 11.sp,
                    ),
                    maxLines = 1,
                )
            }
            for (prompt in chips) Chip(prompt)
        }
    }
}

@Composable
private fun Chip(prompt: WidgetSnapshot.Prompt) {
    Box(modifier = GlanceModifier.fillMaxWidth().padding(top = 4.dp)) {
        Box(
            modifier = GlanceModifier.fillMaxWidth().height(26.dp)
                .background(androidx.glance.GlanceTheme.colors.surfaceVariant)
                .cornerRadius(13.dp)
                .padding(horizontal = 12.dp)
                .clickable(SendPromptCallback.action(prompt)),
            contentAlignment = Alignment.CenterStart,
        ) {
            Text(PromptHistory.label(prompt.text), style = TextStyle(color = androidx.glance.GlanceTheme.colors.onSurfaceVariant, fontSize = 12.sp), maxLines = 1)
        }
    }
}

private const val FIELD_BLOCK_DP = 48f
private const val CHIP_DP = 30f
private const val CHIPS_MAX = 3
