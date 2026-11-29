package bot.seira.companion.ui.theme

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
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
}
