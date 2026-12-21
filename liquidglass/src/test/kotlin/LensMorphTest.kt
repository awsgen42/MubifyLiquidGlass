package studio.mubilabs.glass.live

import androidx.compose.animation.core.FloatSpringSpec
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.abs

class LensMorphTest {
    private val center = FloatSpringSpec(faceDamping, faceStiffness, .13f)
    private val rim = FloatSpringSpec(edgeDamping, edgeStiffness, .22f)
    private fun shape(id: LensShape) = LensEnvelope(id.width,id.height,id.corner,1f)

    private fun sample(s: FloatSpringSpec, start: LensEnvelope, target: LensEnvelope,
                       ms: Long, speed: LensEnvelope = zero, velocity: Boolean = false): LensEnvelope {
        fun step(a: Float,b: Float,v: Float): Float =
            if (velocity) s.getVelocityFromNanos(ms * 1_000_000L, a, b, v)
            else s.getValueFromNanos(ms * 1_000_000L, a, b, v)
        return LensEnvelope(step(start.w,target.w,speed.w),
            step(start.h,target.h,speed.h), step(start.corner,target.corner,speed.corner),
            step(start.lift,target.lift,speed.lift))
    }
    private val zero = LensEnvelope(0f,0f,0f,0f)

    @Test fun allStaticShapesRetainExactRestGeometry() {
        for (id in LensShape.entries) {
            val target = shape(id)
            assertSame(target, morphLens(target, target))
        }
    }

    @Test fun everyTransitionHasVolumeAndBoundedRoundedCorners() {
        for (a in LensShape.entries) for (b in LensShape.entries) {
            if (a == b) continue
            val start = shape(a)
            val end = shape(b)
            var high = 1f
            for (ms in 0L..800L step 4L) {
                val body = morphLens(sample(center,start,end,ms),sample(rim,start,end,ms))
                assertTrue(body.w in 124f..234f && body.h in 87f..146f)
                assertTrue(body.corner in 25f..minOf(body.w,body.h)*.5f)
                assertTrue(body.lift in 1f..1.06f)
                high = maxOf(high,body.lift)
                if (ms == 800L) {
                    assertEquals(end.w,body.w,.05f)
                    assertEquals(end.h,body.h,.05f)
                    assertEquals(end.corner,body.corner,.04f)
                }
            }
            assertTrue("Missing bloom for $a to $b", high > 1.018f)
        }
    }

    @Test fun interruptedMorphContinuesFromBothMovingSurfaces() {
        val orb = shape(LensShape.Orb)
        val pill = shape(LensShape.Pill)
        val tile = shape(LensShape.Tile)
        val time = 82L
        fun at(s: FloatSpringSpec, ms: Long) = sample(s, orb, pill, ms)
        fun retarget(s: FloatSpringSpec, ms: Long) = sample(s, at(s,time), tile, ms,
            sample(s,orb,pill,time,velocity=true))
        val here = morphLens(at(center,time), at(rim,time))
        val first = morphLens(retarget(center,0L),retarget(rim,0L))
        assertEquals(here.w,first.w,.002f)
        assertEquals(here.h,first.h,.002f)
        assertEquals(here.corner,first.corner,.002f)
        val next = morphLens(retarget(center,1L),retarget(rim,1L))
        assertTrue(next.w > here.w && abs(next.w - here.w) < 2f)
        val last = morphLens(retarget(center,800L),retarget(rim,800L))
        assertEquals(tile.w,last.w,.05f)
        assertEquals(tile.corner,last.corner,.05f)
    }
}
