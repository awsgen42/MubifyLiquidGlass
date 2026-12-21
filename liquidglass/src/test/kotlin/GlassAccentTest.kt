package studio.mubilabs.glass.live

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GlassAccentTest {
    @Test fun blueInkHasContrastOnLabCardsPagesAndSolidTabs() {
        for (dark in listOf(false, true)) {
            val ink = glassAccent(dark)
            assertEquals(if (dark) Color(0xFF70B3FF) else Color(0xFF155BD9), ink)
            val backgrounds = if (dark) listOf(Color(0xFF182234), Color(0xFF0B101A), Color(0xFF404045))
                else listOf(Color.White, Color(0xFFF2F5FB), Color(0xFFE4E5EA))
            for (background in backgrounds) {
                val a = ink.luminance()
                val b = background.luminance()
                val contrast = (maxOf(a,b) + .05f) / (minOf(a,b) + .05f)
                assertTrue("Accent has $contrast contrast on $background", contrast >= 4.5f)
            }
        }
    }
}
