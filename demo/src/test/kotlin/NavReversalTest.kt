package studio.mubilabs.glasslab

import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import studio.mubilabs.glass.live.GlassPrism
import studio.mubilabs.glass.live.LiquidGlassNav

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w390dp-h820dp-port-xhdpi")
class NavReversalTest {
    @get:Rule val ui = createAndroidComposeRule<LabActivity>()
    private val labels = listOf("Home", "Calls", "Chats", "Media")
    private val selected = mutableIntStateOf(0)
    private val commits = mutableListOf<Int>()
    private fun tab(index: Int) = ui.onNodeWithText(labels[index])
    private fun targets() = labels.indices.map { tab(it).fetchSemanticsNode().boundsInRoot }

    private fun mount(direction: LayoutDirection = LayoutDirection.Ltr) {
        ui.runOnUiThread {
            ui.activity.setContent {
                CompositionLocalProvider(LocalLayoutDirection provides direction) {
                    Box(Modifier.padding(horizontal = 13.dp, vertical = 80.dp)) {
                        GlassPrism(.78f) {
                            LiquidGlassNav(labels, selected.intValue, {
                                commits.add(it)
                                selected.intValue = it
                            }) { i, color -> ModeIcon(i % 3, color) }
                        }
                    }
                }
            }
        }
        ui.waitForIdle()
        tab(0).assertIsSelected()
    }

    @Test fun fastReversalsLeaveLabelsFixedAndOnlyCommitChangedTabs() {
        mount()
        val initial = targets()
        ui.mainClock.autoAdvance = false
        try {
            // Each following tap interrupts a spring before it can settle.
            for (i in listOf(3, 0, 2, 2, 1, 3, 3)) {
                tab(i).performTouchInput { click(center) }
                ui.mainClock.advanceTimeBy(48L)
                tab(i).assertIsSelected()
                assertEquals(initial, targets())
            }
            ui.mainClock.advanceTimeBy(1200L)
            assertEquals(initial, targets())
            tab(3).assertIsSelected()
        } finally {
            ui.mainClock.autoAdvance = true
        }
        ui.runOnIdle { assertEquals(listOf(3, 0, 2, 1, 3), commits) }
    }

    @Test fun rtlDragCommitsByPhysicalDestinationInBothDirections() {
        mount(LayoutDirection.Rtl)
        val initial = targets()
        assertTrue(initial[0].center.x > initial[3].center.x)
        fun drag(from: Int, to: Int) {
            val dx = initial[to].center.x - initial[from].center.x
            tab(from).performTouchInput {
                swipe(center, center + Offset(dx, 0f), 225L)
            }
            tab(to).assertIsSelected()
            assertEquals(initial, targets())
        }
        drag(0, 3)
        drag(3, 1)
        ui.runOnIdle { assertEquals(listOf(3, 1), commits) }
    }

    @Test fun reversingThenCancellingARealDragKeepsTheOriginalSelection() {
        mount()
        tab(1).performTouchInput { click(center) }
        ui.waitForIdle()
        val initial = targets()
        val from = tab(1)
        val right = initial[3].center - initial[1].center
        val left = initial[0].center - initial[1].center
        from.performTouchInput {
            down(center)
            moveTo(center + right * .5f)
            moveTo(center + right)
        }
        from.assertIsSelected()
        from.performTouchInput { moveTo(center + left) }
        assertEquals(initial, targets())
        from.performTouchInput { cancel() }
        ui.waitForIdle()
        from.assertIsSelected()
        assertEquals(initial, targets())
        ui.runOnIdle { assertEquals(listOf(1), commits) }
    }
}
