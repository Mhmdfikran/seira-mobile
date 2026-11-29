package bot.seira.companion.ui.theme

import android.graphics.BlurMaskFilter
import android.graphics.Paint
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb

private const val SIGMA_PER_RADIUS = 0.57735f

private fun blurPaint(color: Color, blur: Float): Paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    this.color = color.toArgb()
    if (blur > 0f) maskFilter = BlurMaskFilter((blur / 2f / SIGMA_PER_RADIUS).coerceAtLeast(0.5f), BlurMaskFilter.Blur.NORMAL)
}

/** A filled circle with a gaussian edge. [blur] is the CSS blur radius in pixels. */
internal fun DrawScope.softCircle(color: Color, center: Offset, radius: Float, blur: Float) {
    if (color.alpha <= 0f || radius <= 0f) return
    val paint = blurPaint(color, blur)
    drawIntoCanvas { it.nativeCanvas.drawCircle(center.x, center.y, radius, paint) }
}

/** A filled rounded rectangle with a gaussian edge. [blur] is the CSS blur radius in pixels. */
internal fun DrawScope.softRoundRect(color: Color, topLeft: Offset, size: Size, corner: CornerRadius, blur: Float) {
    if (color.alpha <= 0f || size.width <= 0f || size.height <= 0f) return
    val paint = blurPaint(color, blur)
    drawIntoCanvas {
        it.nativeCanvas.drawRoundRect(
            topLeft.x,
            topLeft.y,
            topLeft.x + size.width,
            topLeft.y + size.height,
            corner.x,
            corner.y,
            paint,
        )
    }
}

/** A shadow inside a rounded rectangle, like the CSS `inset 0 [dy] [blur] colour`. */
internal fun DrawScope.insetShadowRoundRect(color: Color, size: Size, corner: Float, dy: Float, blur: Float) {
    if (color.alpha <= 0f) return
    val reach = 64f
    val shape = android.graphics.Path().apply {
        addRoundRect(0f, 0f, size.width, size.height, corner, corner, android.graphics.Path.Direction.CW)
    }
    val frame = android.graphics.Path().apply {
        fillType = android.graphics.Path.FillType.EVEN_ODD
        addRect(-reach, -reach, size.width + reach, size.height + reach, android.graphics.Path.Direction.CW)
        addRoundRect(0f, dy, size.width, size.height + dy, corner, corner, android.graphics.Path.Direction.CW)
    }
    val paint = blurPaint(color, blur)
    drawIntoCanvas {
        val canvas = it.nativeCanvas
        canvas.save()
        canvas.clipPath(shape)
        canvas.drawPath(frame, paint)
        canvas.restore()
    }
}
