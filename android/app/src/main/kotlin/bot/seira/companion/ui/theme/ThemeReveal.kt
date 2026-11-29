package bot.seira.companion.ui.theme

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.IntSize
import kotlin.math.hypot
import kotlin.math.max

/** Holds the picture of the old theme and grows a circle that uncovers the new one. */
@Stable
class ThemeRevealState {
    private var layer: GraphicsLayer? = null
    private var host: LayoutCoordinates? = null
    private var overlay by mutableStateOf<ImageBitmap?>(null)
    private var radius by mutableFloatStateOf(0f)
    private var origin by mutableStateOf(Offset.Zero)

    internal fun attach(layer: GraphicsLayer) {
        this.layer = layer
    }

    internal fun place(coordinates: LayoutCoordinates) {
        host = coordinates
    }

    /** The centre of [anchor] in the coordinates of the reveal surface, read at call time. */
    internal fun originOf(anchor: LayoutCoordinates): Offset? {
        val host = host?.takeIf { it.isAttached } ?: return null
        if (!anchor.isAttached) return null
        return host.localPositionOf(anchor, Offset(anchor.size.width / 2f, anchor.size.height / 2f))
    }

    /**
     * Runs [apply] and uncovers its result with a circle that grows from the
     * centre of [anchor]. With reduced motion, or without a host, only [apply] runs.
     */
    suspend fun reveal(anchor: LayoutCoordinates?, reducedMotion: Boolean, apply: () -> Unit) {
        val layer = layer
        val hostSize = host?.takeIf { it.isAttached }?.size ?: IntSize.Zero
        val local = anchor?.let { originOf(it) }
        if (reducedMotion || layer == null || local == null || hostSize.width == 0 || hostSize.height == 0) {
            apply()
            return
        }
        val old = try {
            layer.toImageBitmap()
        } catch (_: Exception) {
            apply()
            return
        }
        val reach = farthestCorner(local, hostSize)
        origin = local
        radius = 0f
        overlay = old
        try {
            apply()
            repeat(SETTLE_FRAMES) { withFrameNanos { } }
            Animatable(0f).animateTo(reach, tween(REVEAL_MILLIS, easing = REVEAL_EASING)) { radius = value }
        } finally {
            overlay = null
        }
    }

    internal fun DrawScope.drawOverlay() {
        val bitmap = overlay ?: return
        val circle = Path().apply { addOval(Rect(origin, radius)) }
        clipPath(circle, ClipOp.Difference) {
            drawImage(bitmap)
        }
    }

    companion object {
        const val REVEAL_MILLIS = 560

        private val REVEAL_EASING = CubicBezierEasing(0.65f, 0f, 0.25f, 1f)

        /** The new theme composes in the first frame and draws in the second, under the full overlay. */
        private const val SETTLE_FRAMES = 2

        internal fun farthestCorner(from: Offset, size: IntSize): Float {
            val dx = max(from.x, size.width - from.x)
            val dy = max(from.y, size.height - from.y)
            return hypot(dx, dy)
        }
    }
}

val LocalThemeReveal = compositionLocalOf { ThemeRevealState() }

/** Draws through a layer, so the old theme can be kept while a circle uncovers the new one. */
@Composable
fun Modifier.themeRevealSurface(state: ThemeRevealState): Modifier {
    val layer = rememberGraphicsLayer()
    state.attach(layer)
    return this
        .onGloballyPositioned { state.place(it) }
        .drawWithContent {
            layer.record { this@drawWithContent.drawContent() }
            drawLayer(layer)
            with(state) { drawOverlay() }
        }
}
