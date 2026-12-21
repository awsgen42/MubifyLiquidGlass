package studio.mubilabs.glass.live

import androidx.compose.ui.geometry.Offset
import org.junit.Assert.*
import org.junit.Test

class PrismResponseTest {
    @Test fun idleAndLongHoldAreNeutral() {
        val light = PrismResponse()
        assertEquals(Offset.Zero, light.advance(Offset.Zero, .016f))
        assertTrue(light.advance(Offset(22f, 0f), .016f).x > .4f)
        repeat(30) { light.advance(Offset.Zero, .016f) }
        assertEquals(Offset.Zero, light.advance(Offset.Zero, .016f))
    }
    @Test fun speedChangesStrengthAndDirectionIsPhysical() {
        val slow = PrismResponse().advance(Offset(.20f, 0f), .016f)
        val fast = PrismResponse().advance(Offset(9f, 12f), .016f)
        assertTrue(slow.x > 0f && slow.x < fast.getDistance())
        assertEquals(.75f, fast.x / fast.y, .001f)
        assertTrue(fast.getDistance() <= 1f)
    }
    @Test fun reversalTracksNewDirection() {
        val light = PrismResponse()
        repeat(12) { light.advance(Offset(10f,0f), .016f) }
        val left = light.advance(Offset(-10f,0f), .016f)
        assertTrue(left.x < 0f)
        assertEquals(0f, left.y, 0f)
    }
    @Test fun comparableAtDifferentRefreshRates() {
        fun measure(hz: Int): Float {
            val light = PrismResponse()
            repeat(hz / 5) { light.advance(Offset(280f / hz, 0f), 1f / hz) }
            var energy = 0f
            repeat(hz / 10) { energy = light.advance(Offset.Zero, 1f / hz).x }
            return energy
        }
        assertTrue(measure(60) > .15f)
        for (hz in listOf(90,120)) assertEquals(measure(60), measure(hz), .002f)
    }
    @Test fun animatorOffInvalidSamplesAndLongPausesReset() {
        val light = PrismResponse()
        val movement = Offset(16f, 3f)
        light.advance(movement, .016f)
        assertEquals(Offset.Zero, light.advance(movement, .016f, 0f))
        assertEquals(Offset.Zero, light.advance(movement, 1f))
        assertEquals(Offset.Zero, light.advance(movement, 0f))
        assertEquals(Offset.Zero, light.advance(Offset(Float.NaN,1f),.016f))
    }

    @Test fun highRefreshReversalKeepsEnergyAndChangesSideOnFirstSample() {
        for (hz in listOf(60, 90, 120)) {
            val response = PrismResponse()
            val step = Offset(420f / hz, 0f)
            val dt = 1f / hz
            var steady = Offset.Zero
            repeat(hz / 4) { steady = response.advance(step, dt) }
            val flipped = response.advance(-step, dt)
            assertTrue(flipped.x < 0f)
            assertEquals(steady.x, -flipped.x, .003f)
            val recoil = response.advance(Offset(6f / hz, 0f), dt)
            assertTrue(recoil.x in 0f..0.03f)
        }
    }

    @Test fun differingInputAndDisplayRatesHaveComparableSteadyBrightness() {
        for (displayHz in listOf(60, 90, 120)) {
            for (touchHz in listOf(30, 60, 90, 120, 240)) {
                val response = PrismResponse()
                var previous = 0
                var sum = 0f
                var low = 1f
                var high = 0f
                for (frame in 1..displayHz) {
                    // Repeated positions and multiple packets per display frame.
                    val packets = frame * touchHz / displayHz
                    val travel = (packets - previous) * 280f / touchHz
                    previous = packets
                    val x = response.advance(Offset(travel, 0f), 1f / displayHz).x
                    if (frame > displayHz / 2) {
                        low = minOf(low, x)
                        high = maxOf(high, x)
                        sum += x
                    }
                }
                val label = "touch=$touchHz display=$displayHz"
                assertEquals(label, .742f, sum / (displayHz / 2), .018f)
                assertTrue(label, high - low < .035f)
            }
        }
    }

    @Test fun unevenFramesAndCoalescedPositionsPreserveDistanceAndRelease() {
        val response = PrismResponse()
        val reference = PrismResponse()
        val durations = floatArrayOf(.008f, .012f, .009f, .016f, .007f, .008f)
        var pending = 0f
        repeat(60) { i ->
            val dt = durations[i % durations.size]
            val step = Offset(325f * dt, 0f)
            pending += step.x
            val expected = reference.advance(step, dt)
            val emit = i % 3 == 2
            val actual = response.advance(if (emit) Offset(pending, 0f) else Offset.Zero, dt)
            if (emit) {
                assertEquals(expected.x, actual.x, .002f)
                pending = 0f
            }
        }
        var previous = 1f
        repeat(60) { i ->
            val level = response.advance(Offset.Zero, durations[i % durations.size]).x
            assertTrue(level in 0f..previous)
            previous = level
        }
        assertEquals(0f, previous, 0f)
    }

    @Test fun pauseAndScaleResetSampleHistory() {
        val response = PrismResponse()
        val delta = Offset(4f, 1f)
        response.advance(delta, .016f)
        response.advance(Offset.Zero, .012f)
        assertEquals(Offset.Zero, response.advance(delta, .016f, 0f))
        assertEquals(PrismResponse().advance(-delta, .008f), response.advance(-delta, .008f))
        assertEquals(Offset.Zero, response.advance(Offset(Float.MAX_VALUE, 0f), .008f))
        assertEquals(Offset.Zero, response.advance(delta, Float.NaN))
    }
}
