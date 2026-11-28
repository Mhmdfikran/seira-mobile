package bot.seira.companion.widget

import androidx.compose.ui.graphics.Color

/** The state colours. They stay the same in the light and the dark theme. */
internal enum class WidgetTone(val argb: Int) {
    WORKING(0xFF4F8DFF.toInt()),
    NEEDS(0xFFF5A524.toInt()),
    FAILED(0xFFFF5C6C.toInt()),
    DONE(0xFF3CCF8E.toInt()),
    ;

    val color: Color get() = Color(argb)
}

internal const val MOOD_FAILED = "sad"

internal val WidgetSnapshot.Row.tone: WidgetTone
    get() = when {
        mood == MOOD_FAILED -> WidgetTone.FAILED
        kind == WidgetSnapshot.Kind.NEEDS_YOU -> WidgetTone.NEEDS
        kind == WidgetSnapshot.Kind.WORKING -> WidgetTone.WORKING
        else -> WidgetTone.DONE
    }

internal val WidgetSnapshot.Row.chatKey: String get() = "$botId/$threadId"
