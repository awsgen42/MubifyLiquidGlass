package studio.mubilabs.glass.live
import org.junit.Assert.assertEquals
import org.junit.Test
class StepperTest {
    @Test fun clampsAndHandlesLargeSteps() {
        assertEquals(7, steppedValue(5,0..10,2,true))
        assertEquals(0, steppedValue(1,0..10,9,false))
        assertEquals(10, steppedValue(9,0..10,9,true))
        assertEquals(Int.MAX_VALUE, steppedValue(Int.MAX_VALUE-1,Int.MIN_VALUE..Int.MAX_VALUE,Int.MAX_VALUE,true))
        assertEquals(Int.MIN_VALUE, steppedValue(Int.MIN_VALUE+1,Int.MIN_VALUE..Int.MAX_VALUE,Int.MAX_VALUE,false))
    }
}
