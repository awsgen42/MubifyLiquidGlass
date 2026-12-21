package studio.mubilabs.glass.live

import android.view.View
import kotlin.math.roundToLong

/** A spring waking from rest has no preceding frame timestamp. Estimate
 * just that interval from the active display. Every subsequent step uses
 * Compose's actual timestamps, including missed frames and rate changes.
 */
internal fun initialIntervalNs(hz: Float): Long {
    val rate = if (hz in 24f..480f) hz else 60f
    return (1_000_000_000.0 / rate).roundToLong()
}

internal fun View.motionStepNs(last: Long, now: Long): Long =
    if (last < 0L) initialIntervalNs(display?.refreshRate ?: 60f)
    else (now - last).coerceAtLeast(0L)
