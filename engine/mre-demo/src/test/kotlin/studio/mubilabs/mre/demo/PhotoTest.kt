package studio.mubilabs.mre.demo

import android.graphics.Bitmap
import android.graphics.Color
import android.media.ExifInterface
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PhotoTest {
    @Test fun mapsEveryExifOrientationIncludingMirrors() {
        val source = Bitmap.createBitmap(3, 2, Bitmap.Config.ARGB_8888)
        source.setPixel(0, 0, Color.RED)
        source.setPixel(2, 0, Color.GREEN)
        source.setPixel(0, 1, Color.BLUE)
        source.setPixel(2, 1, Color.YELLOW)
        // Expected top left and top right after each orientation transform.
        val corners = listOf(
            Color.RED to Color.GREEN, Color.GREEN to Color.RED,
            Color.YELLOW to Color.BLUE, Color.BLUE to Color.YELLOW,
            Color.RED to Color.BLUE, Color.BLUE to Color.RED,
            Color.YELLOW to Color.GREEN, Color.GREEN to Color.YELLOW
        )
        for (orientation in 1..8) {
            val image = preparePhoto(source, orientation)
            assertEquals(if (orientation < 5) 3 else 2, image.width)
            assertEquals(if (orientation < 5) 2 else 3, image.height)
            assertEquals("EXIF $orientation", corners[orientation-1],
                image.getPixel(0,0) to image.getPixel(image.width-1,0))
        }
    }

    @Test fun flattensAlphaAndCapsLongEdgeAfterRotation() {
        val source = Bitmap.createBitmap(2880, 240, Bitmap.Config.ARGB_8888)
        val image = preparePhoto(source, ExifInterface.ORIENTATION_ROTATE_90)
        assertEquals(Bitmap.Config.ARGB_8888, image.config)
        assertEquals(120, image.width)
        assertEquals(1440, image.height)
        assertFalse(image.hasAlpha())
        assertEquals(Color.WHITE, image.getPixel(35,35))
    }
}
