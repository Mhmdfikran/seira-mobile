package bot.seira.companion.ui.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ThemeRevealOriginTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun `the circle starts at the centre of the tapped orb, measured from the reveal surface`() {
        val state = ThemeRevealState()
        var anchor: LayoutCoordinates? = null
        var density = 1f
        compose.setContent {
            density = LocalDensity.current.density
            Box(Modifier.fillMaxSize().padding(top = 50.dp)) {
                Box(Modifier.fillMaxSize().themeRevealSurface(state)) {
                    Box(Modifier.padding(top = 120.dp).offset(x = 40.dp).graphicsLayer { translationY = 70f }) {
                        Box(Modifier.size(64.dp).onGloballyPositioned { anchor = it })
                    }
                }
            }
        }
        compose.waitForIdle()

        val origin = assertNotNull(state.originOf(assertNotNull(anchor)))
        assertEquals((40f + 32f) * density, origin.x, 0.5f)
        assertEquals((120f + 32f) * density + 70f, origin.y, 0.5f)
    }

    @Test
    fun `the new theme shows first at the tapped orb, not at the centre of the surface`() {
        val state = ThemeRevealState()
        var anchor: LayoutCoordinates? = null
        var scope: CoroutineScope? = null
        var dark by mutableStateOf(false)
        compose.mainClock.autoAdvance = false
        compose.setContent {
            scope = rememberCoroutineScope()
            Box(Modifier.size(300.dp).testTag("host").themeRevealSurface(state).background(if (dark) Color.Black else Color.White)) {
                Box(Modifier.offset(x = 20.dp, y = 20.dp).size(40.dp).onGloballyPositioned { anchor = it })
            }
        }
        compose.mainClock.advanceTimeByFrame()
        assertNotNull(scope).launch { state.reveal(anchor, reducedMotion = false) { dark = true } }
        compose.mainClock.advanceTimeBy(240)

        val picture = compose.onNodeWithTag("host").captureToImage().asAndroidBitmap()
        val unit = picture.width / 300f
        val atOrb = picture.getPixel((40 * unit).toInt(), (40 * unit).toInt())
        val atMiddle = picture.getPixel((150 * unit).toInt(), (150 * unit).toInt())
        assertEquals(android.graphics.Color.BLACK, atOrb)
        assertEquals(android.graphics.Color.WHITE, atMiddle)
    }
}
