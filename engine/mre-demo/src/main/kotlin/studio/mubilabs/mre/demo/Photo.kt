package studio.mubilabs.mre.demo

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorSpace
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.media.ExifInterface
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import kotlin.math.roundToInt

private const val PHOTO_LIMIT = 1440

/** The contract falls back to the system document picker on older devices.
 * Only the selected URI is opened. No storage permission or persistent grant.
 */
@Composable
internal fun rememberPhoto(onImage: (Bitmap) -> Unit, onError: (String) -> Unit): () -> Unit {
    val resolver = LocalContext.current.applicationContext.contentResolver
    val scope = rememberCoroutineScope()
    val accept by rememberUpdatedState(onImage)
    val report by rememberUpdatedState(onError)
    var pending by remember { mutableStateOf<Job?>(null) }
    val picker = rememberLauncherForActivityResult(PickVisualMedia()) { uri ->
        if (uri != null) {
            pending?.cancel()
            pending = scope.launch {
                val bitmap = try {
                    withContext(Dispatchers.IO) { readPhoto(resolver, uri) }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    report("Could not open this photo. Try another image.")
                    return@launch
                }
                accept(bitmap)
            }
        }
    }
    return remember(picker) {
        {
            try {
                picker.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly))
            } catch (_: RuntimeException) {
                report("The system photo picker is unavailable.")
            }
        }
    }
}

private fun readPhoto(resolver: ContentResolver, uri: Uri): Bitmap {
    require(uri.scheme == ContentResolver.SCHEME_CONTENT)
    fun stream() = resolver.openInputStream(uri) ?: throw IOException("No image stream")
    val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    stream().use { BitmapFactory.decodeStream(it, null, options) }
    require(options.outWidth > 0 && options.outHeight > 0)
    val edge = maxOf(options.outWidth, options.outHeight)
    // Bound decoded memory before allocating pixels, even for a panoramic image.
    var sample = 1
    while (edge.toLong() > 2L * PHOTO_LIMIT * sample) sample *= 2
    options.inJustDecodeBounds = false
    options.inSampleSize = sample
    options.inPreferredConfig = Bitmap.Config.ARGB_8888
    options.inPreferredColorSpace = ColorSpace.get(ColorSpace.Named.SRGB)
    options.inScaled = false
    val orientation = try {
        stream().use {
            ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
        }
    } catch (_: IOException) {
        // Formats with no EXIF support still have decodable image pixels.
        ExifInterface.ORIENTATION_NORMAL
    }
    val decoded = stream().use { BitmapFactory.decodeStream(it, null, options) }
        ?: throw IOException("Undecodable image")
    return try {
        preparePhoto(decoded, orientation)
    } finally {
        decoded.recycle()
    }
}

/** Bake orientation, color conversion, alpha flattening and the size cap
 * into one software target. Both Vulkan and Canvas consume the same pixels.
 */
internal fun preparePhoto(source: Bitmap, orientation: Int): Bitmap {
    val transform = Matrix()
    val rotation = when (orientation) {
        ExifInterface.ORIENTATION_ROTATE_90, ExifInterface.ORIENTATION_TRANSPOSE -> 90f
        ExifInterface.ORIENTATION_ROTATE_180, ExifInterface.ORIENTATION_FLIP_VERTICAL -> 180f
        ExifInterface.ORIENTATION_ROTATE_270, ExifInterface.ORIENTATION_TRANSVERSE -> -90f
        else -> 0f
    }
    transform.setRotate(rotation)
    val mirror = orientation == ExifInterface.ORIENTATION_FLIP_HORIZONTAL ||
        orientation == ExifInterface.ORIENTATION_FLIP_VERTICAL ||
        orientation == ExifInterface.ORIENTATION_TRANSPOSE ||
        orientation == ExifInterface.ORIENTATION_TRANSVERSE
    val scale = (PHOTO_LIMIT.toFloat() / maxOf(source.width, source.height)).coerceAtMost(1f)
    transform.postScale(if (mirror) -scale else scale, scale)
    val bounds = RectF(0f, 0f, source.width.toFloat(), source.height.toFloat())
    transform.mapRect(bounds)
    transform.postTranslate(-bounds.left, -bounds.top)
    val target = Bitmap.createBitmap(bounds.width().roundToInt().coerceIn(1, PHOTO_LIMIT),
        bounds.height().roundToInt().coerceIn(1, PHOTO_LIMIT), Bitmap.Config.ARGB_8888)
    val canvas = Canvas(target)
    canvas.drawColor(Color.WHITE)
    canvas.drawBitmap(source, transform, Paint(Paint.FILTER_BITMAP_FLAG))
    target.setHasAlpha(false)
    return target
}
