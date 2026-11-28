package bot.seira.companion.widget

import android.content.Context
import android.text.StaticLayout
import android.text.TextPaint
import android.graphics.Typeface
import android.util.TypedValue
import bot.seira.companion.core.GlanceAsk
import bot.seira.companion.core.GlanceAskKind
import bot.seira.companion.core.GlanceBudget

/**
 * Decides whether the Needs you widget can offer Allow once.
 *
 * Security invariant: Allow once shows, and runs, only when the whole title and command text fit in
 * the lines the widget has at its current size. The widget and its button callback ask this same
 * question with the same size, so a text that was cut on screen can never be allowed.
 */
internal object WidgetApproval {
    const val TEXT_SP = 11f
    private const val PADDING_DP = 24
    private const val CHROME_DP = 104
    private const val LINE_DP = 15f
    private const val CELL_EM = 0.62f
    private const val MIN_LINES = 1

    /** How many text lines a widget of this height has. Zero means no room to show the request. */
    fun lines(heightDp: Int): Int = ((heightDp - CHROME_DP) / LINE_DP).toInt().coerceAtLeast(0)

    fun textWidthDp(widthDp: Int): Int = (widthDp - PADDING_DP).coerceAtLeast(0)

    fun canAllow(context: Context, ask: GlanceAsk, widthDp: Int, heightDp: Int): Boolean =
        ask.kind == GlanceAskKind.APPROVAL && canAllowText(context, ask.title, ask.detail, widthDp, heightDp)

    fun canAllow(context: Context, ask: WidgetSnapshot.Ask, widthDp: Int, heightDp: Int): Boolean =
        ask.kind == WidgetSnapshot.AskKind.APPROVAL && canAllowText(context, ask.title, ask.detail, widthDp, heightDp)

    private fun canAllowText(context: Context, title: String, detail: String, widthDp: Int, heightDp: Int): Boolean {
        val lines = lines(heightDp)
        if (lines < MIN_LINES || detail.isEmpty()) return false
        val width = textWidthDp(widthDp)
        val text = requestText(title, detail)
        val chars = (width / (TEXT_SP * CELL_EM)).toInt()
        if (!GlanceBudget(chars, lines).fitsWhole(text)) return false
        return fitsLayout(context, text, width, lines)
    }

    fun requestText(title: String, detail: String): String = if (title.isEmpty()) detail else "$title\n$detail"

    fun fitsLayout(context: Context, text: String, widthDp: Int, lines: Int): Boolean {
        val metrics = context.resources.displayMetrics
        val widthPx = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, widthDp.toFloat(), metrics).toInt()
        if (widthPx <= 0) return false
        val paint = TextPaint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.MONOSPACE
            textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, TEXT_SP, metrics)
        }
        return StaticLayout.Builder.obtain(text, 0, text.length, paint, widthPx).build().lineCount <= lines
    }
}
