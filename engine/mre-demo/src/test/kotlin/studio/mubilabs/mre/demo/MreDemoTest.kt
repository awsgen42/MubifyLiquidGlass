package studio.mubilabs.mre.demo

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.compose.setContent
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import studio.mubilabs.mre.MreSwitch
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import java.io.File
import kotlin.math.roundToInt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w390dp-h844dp-port-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MreDemoTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    private fun tab(label: String) = ui.onNode(
        hasText(label) and SemanticsMatcher.keyIsDefined(SemanticsProperties.Selected)
    )

    @Test fun controlsEditTheSceneAndResetTogether() = with(ui) {
        tab("Controls").performClick()
        tab("Controls").assertIsSelected()
        tab("Dawn").assertIsSelected()
        val zoom = onNodeWithContentDescription("Scene zoom")
        fun progress() = zoom.fetchSemanticsNode().config[SemanticsProperties.ProgressBarRangeInfo]
        assertEquals(9,progress().steps)
        val y = tab("Day").fetchSemanticsNode().boundsInWindow.center.y
        val dawn = capture("phase04-dawn", y)
        tab("Day").performTouchInput { click(center) }.assertIsSelected()
        assertTrue(!dawn.contentEquals(capture("phase04-day",y)))
        tab("Dusk").performClick().assertIsSelected()
        onNodeWithContentDescription("Increase Ridges").performTouchInput { click(center) }
        val count = onNodeWithContentDescription("Ridges")
        assertEquals("5",count.fetchSemanticsNode().config[SemanticsProperties.StateDescription])
        zoom.performSemanticsAction(SemanticsActions.SetProgress) { it(.68f) }
        assertEquals(.7f,progress().current,.001f)
        onNodeWithText("Guide grid").performClick().assertIsOn()
        onNodeWithContentDescription("Switch to dark theme").performClick()
        capture("phase04-dusk",y)
        tab("Patterns").performClick()
        tab("Controls").performClick()
        tab("Dusk").assertIsSelected()
        onNodeWithContentDescription("Reset controls").performClick()
        tab("Dawn").assertIsSelected()
        assertEquals(.3f,progress().current,.001f)
        assertEquals("4",count.fetchSemanticsNode().config[SemanticsProperties.StateDescription])
        onNodeWithText("Guide grid").assertIsOff()
        Unit
    }

    @Test fun stepperClampsAndDisablesTheCorrectEnd() = with(ui) {
        tab("Controls").performClick()
        val plus = onNodeWithContentDescription("Increase Ridges")
        val minus = onNodeWithContentDescription("Decrease Ridges")
        val count = onNodeWithContentDescription("Ridges")
        repeat(3) { plus.performClick() }
        plus.assertIsNotEnabled()
        assertEquals("7",count.fetchSemanticsNode().config[SemanticsProperties.StateDescription])
        repeat(6) { minus.performClick() }
        minus.assertIsNotEnabled()
        plus.assertIsEnabled()
        assertEquals("1",count.fetchSemanticsNode().config[SemanticsProperties.StateDescription])
    }

    @Test fun stepperHoldRepeatsWithoutAnExtraTapOnRelease() = with(ui) {
        tab("Controls").performClick()
        val plus = onNodeWithContentDescription("Increase Ridges")
        val count = onNodeWithContentDescription("Ridges")
        fun current() = count.fetchSemanticsNode().config[SemanticsProperties.StateDescription].toInt()
        onNodeWithContentDescription("Decrease Ridges").performClick()
        mainClock.autoAdvance = false
        try {
            plus.performTouchInput { down(center) }
            mainClock.advanceTimeBy(680)
            val held = current()
            assertTrue("Hold did not repeat", held >= 5)
            plus.performTouchInput { up() }
            mainClock.advanceTimeBy(400)
            assertEquals(held,current())
        } finally {
            mainClock.autoAdvance = true
        }
    }

    @Test fun segmentsPreviewCancelAndCommitWithOneGesture() = with(ui) {
        tab("Controls").performClick()
        val first = tab("Dawn")
        val end = tab("Dusk")
        val delta = end.fetchSemanticsNode().boundsInRoot.center -
            first.fetchSemanticsNode().boundsInRoot.center
        first.performTouchInput { down(center); moveBy(delta); cancel() }
        first.assertIsSelected()
        first.performTouchInput { swipe(center,center+delta,300) }
        end.assertIsSelected()
        first.assertIsNotSelected()
        Unit
    }

    @Test fun discreteSliderRollsBackAndSnapsToTenth() = with(ui) {
        tab("Controls").performClick()
        val zoom = onNodeWithContentDescription("Scene zoom")
        fun current() = zoom.fetchSemanticsNode().config[SemanticsProperties.ProgressBarRangeInfo].current
        zoom.performTouchInput { down(center); moveBy(Offset(100f,0f)); cancel() }
        assertEquals(.3f,current(),.001f)
        zoom.performTouchInput { click(center) }
        assertEquals(.5f,current(),.001f)
        zoom.performSemanticsAction(SemanticsActions.SetProgress) { it(.99f) }
        assertEquals(1f,current(),.001f)
    }

    @Test fun buttonsChangeOneScenePerTapAndKeepIndividualFavorites() = with(ui) {
        tab("Buttons").performClick()
        tab("Buttons").assertIsSelected()
        val next = onNodeWithText("Next scene").assertIsDisplayed().assertHasClickAction()
        val heart = onNodeWithContentDescription("Add favorite").assertHasClickAction()
        val y = next.fetchSemanticsNode().boundsInWindow.center.y
        capture("buttons",y)
        heart.performTouchInput { click(center) }
        onNodeWithContentDescription("Remove favorite").assertExists()
        onNodeWithText("1 saved").assertExists()
        next.performTouchInput { click(center) }
        onNodeWithText("Sunward").assertIsDisplayed()
        heart.performClick()
        onNodeWithText("2 saved").assertExists()
        capture("sunward",y)
        next.performClick()
        onNodeWithText("Afterglow").assertIsDisplayed()
        heart.assertExists()
        onNodeWithContentDescription("Switch to dark theme").performClick()
        capture("afterglow",y)
        next.performClick()
        onNodeWithText("Blue hour").assertIsDisplayed()
        onNodeWithContentDescription("Remove favorite").performClick()
        onNodeWithText("1 saved").assertExists()
        tab("Journal").performClick()
        tab("Buttons").performClick()
        onNodeWithText("1 saved").assertExists()
        onAllNodesWithText("Canvas").assertCountEquals(2)
        onNodeWithText("Compare Vulkan and Canvas").performScrollTo().assertIsNotEnabled()
        onNodeWithText("Both buttons need Vulkan. Toggle rendering to retry.").assertExists()
        Unit
    }

    @Test fun scrollingAcrossTheButtonDoesNotActivateIt() = with(ui) {
        tab("Buttons").performClick()
        onNodeWithText("Next scene").performTouchInput {
            swipe(center, center - Offset(163f,0f),320)
        }
        onNodeWithText("Blue hour").assertIsDisplayed()
        onNodeWithContentDescription("Add favorite").performTouchInput {
            swipe(center,center-Offset(0f,220f),300)
        }
        onNodeWithText("0 saved").assertExists()
        Unit
    }

    @Test fun heldActionsExpandWithoutMovingTargetsOrFiringOnCancel() = with(ui) {
        tab("Buttons").performClick()
        for ((label,node) in listOf("pill" to onNodeWithText("Next scene"),
            "heart" to onNodeWithContentDescription("Add favorite"))) {
            val bounds=node.fetchSemanticsNode().boundsInWindow
            val before=capture("rest-"+label,bounds.center.y)
            mainClock.autoAdvance=false
            try {
                node.performTouchInput { down(center) }
                mainClock.advanceTimeBy(450)
                waitForIdle()
                val held=capture("hold-"+label,bounds.center.y)
                val width=activity.window.decorView.width
                val rows=before.size/width
                val px=activity.resources.displayMetrics.density
                val changed = held.indices.count {
                    val dy=kotlin.math.abs(it / width - rows/2)
                    dy>21*px && dy<27*px && it%width > bounds.left &&
                        it%width < bounds.right && held[it]!=before[it]
                }
                assertTrue("No visible expansion for "+label, changed>20)
                assertEquals(bounds,node.fetchSemanticsNode().boundsInWindow)
                node.performTouchInput { cancel() }
                mainClock.advanceTimeBy(1200)
            } finally {
                mainClock.autoAdvance=true
            }
            onNodeWithText("Blue hour").assertIsDisplayed()
            onNodeWithText("0 saved").assertIsDisplayed()
        }
    }

    @Test fun buttonPresetsRefractTheImageAndRespectReducedMotion() = with(ui) {
        tab("Buttons").performClick()
        val button=onNodeWithText("Next scene")
        val heart=onNodeWithContentDescription("Add favorite")
        val y=button.fetchSemanticsNode().boundsInWindow.center.y
        onNodeWithText("Clear").performClick()
        val first=capture("clear",y)
        onNodeWithText("Vivid").performClick()
        val second=capture("prism",y)
        val w=activity.window.decorView.width
        for (node in listOf(button,heart)) {
            val bounds=node.fetchSemanticsNode().boundsInWindow
            val changed=first.indices.count {
                it%w>bounds.left && it%w<bounds.right && first[it]!=second[it]
            }
            assertTrue("Lens did not respond to the preset",changed>100)
        }
        onNodeWithText("Reduce motion").performScrollTo().performClick()
        onNodeWithText("Vulkan rendering").performScrollTo().performClick().assertIsOff()
        button.performScrollTo()
        val center=button.fetchSemanticsNode().boundsInWindow.center.y
        val still=capture("reduced",center)
        mainClock.autoAdvance=false
        try {
            button.performTouchInput { down(this.center) }
            mainClock.advanceTimeBy(400)
            val held=capture("reduced-hold",center)
            assertTrue("Reduced motion changed the button",still.contentEquals(held))
            button.performTouchInput { up() }
            mainClock.advanceTimeBy(100)
        } finally {
            mainClock.autoAdvance=true
        }
        onNodeWithText("Sunward").assertExists()
        Unit
    }

    @OptIn(ExperimentalTestApi::class, androidx.compose.ui.ExperimentalComposeUiApi::class)
    @Test fun disabledButtonAndIconIgnoreTapsAndKeyboardActivationIsSingle() = with(ui) {
        val active=mutableStateOf(false)
        var count=0
        lateinit var input: InputModeManager
        runOnUiThread {
            activity.setContent {
                input=LocalInputModeManager.current
                androidx.compose.foundation.layout.Column {
                    studio.mubilabs.mre.MreButton("Open", { count++ },enabled=active.value,
                        preferVulkan=false)
                    studio.mubilabs.mre.MreIconButton("Star", { count++ },enabled=active.value,
                        preferVulkan=false) { }
                }
            }
        }
        val button=onNodeWithText("Open")
        val icon=onNodeWithContentDescription("Star")
        button.assertIsNotEnabled().performTouchInput { click(center) }
        icon.assertIsNotEnabled().performTouchInput { click(center) }
        runOnIdle {
            assertEquals(0,count)
            // Clickable can receive keyboard focus after leaving touch mode.
            input.requestInputMode(InputMode.Keyboard)
            active.value=true
        }
        button.assertIsEnabled().performSemanticsAction(SemanticsActions.RequestFocus)
        button.assertIsFocused().performKeyInput { pressKey(Key.Enter) }
        runOnIdle { assertEquals(1,count) }
        icon.assertIsEnabled().performClick()
        runOnIdle { assertEquals(2,count) }
    }

    @Test fun switchingBackendsPreservesAllControlsOnASoftwareHost() = with(ui) {
        ui.onNodeWithText("Journal").performClick()
        val render = onNodeWithText("Vulkan rendering")
        if (!render.isDisplayed()) render.performScrollTo()
        render.assertIsOn()
        onAllNodesWithText("Canvas").assertCountEquals(3)
        render.performClick().assertIsOff()
        tab("Home").performClick().assertIsSelected()
        val slider = onNodeWithContentDescription("Intensity")
        slider.performSemanticsAction(SemanticsActions.SetProgress) { it(.42f) }
        render.performClick().assertIsOn()
        waitForIdle()
        onAllNodesWithText("Canvas").assertCountEquals(3)
        tab("Home").assertIsSelected()
        assertEquals(.42f,slider.fetchSemanticsNode().config[SemanticsProperties.ProgressBarRangeInfo].current,.001f)
    }

    @Test fun gridChangesBothSurfacesAndFallbackNeverInventsAnFpsScore() = with(ui) {
        onNodeWithText("Patterns").performClick()
        val y = tab("Search").fetchSemanticsNode().boundsInWindow.center.y
        val slider = onNodeWithContentDescription("Intensity")
        val sy = slider.fetchSemanticsNode().boundsInWindow.center.y
        val waves = capture("waves", y)
        val scale = capture("ticks", sy)
        onNodeWithText("Grid").performClick()
        onNodeWithText("Grid").assertIsOn()
        val grid = capture("grid", y)
        val marks = capture("grid-slider", sy)
        assertTrue(waves.indices.count { waves[it] != grid[it] } > waves.size / 4)
        assertTrue(scale.indices.count { scale[it] != marks[it] } > scale.size / 4)
        tab("Search").assertIsSelected()
        onNodeWithText("Compare Vulkan and Canvas").performScrollTo().assertIsNotEnabled()
        onNodeWithText("All three controls need Vulkan. Toggle rendering to retry.").assertExists()
        onAllNodesWithText("— FPS").assertCountEquals(2)
        capture("comparison", sy)
        Unit
    }

    @Test fun scrollMovesTheJournalBehindStationaryControls() = with(ui) {
        ui.onNodeWithText("Journal").performClick()
        val panel = onNodeWithTag("moving-stage")
        val lens = tab("Search")
        val slider = onNodeWithContentDescription("Intensity")
        val region = lens.fetchSemanticsNode().boundsInWindow
        val sliderBounds = slider.fetchSemanticsNode().boundsInWindow
        val before = capture("journal",region.center.y)
        val sliderBefore = capture("scale-before",sliderBounds.center.y)
        panel.performTouchInput {
            swipe(Offset(center.x, height*.37f), Offset(center.x, height*.06f), 450)
        }
        waitForIdle()
        val after = capture("scrolled",region.center.y)
        val sliderAfter = capture("scale-after",sliderBounds.center.y)
        assertEquals(region, lens.fetchSemanticsNode().boundsInWindow)
        assertEquals(sliderBounds, slider.fetchSemanticsNode().boundsInWindow)
        assertTrue(before.indices.count { before[it] != after[it] } > before.size/6)
        assertTrue(sliderBefore.indices.count { sliderBefore[it] != sliderAfter[it] } > sliderBefore.size/6)
        lens.assertIsSelected()
        onNodeWithText("Reduce motion").performScrollTo().performClick()
        onNodeWithText("Auto pan").assertIsNotEnabled()
        Unit
    }

    @Test fun presetsAndGainsRefreshBothSettledSurfaces() = with(ui) {
        onNodeWithText("Patterns").performClick()
        onNodeWithText("Grid").performClick()
        val y = tab("Search").fetchSemanticsNode().boundsInWindow.center.y
        val sy = onNodeWithContentDescription("Intensity").fetchSemanticsNode().boundsInWindow.center.y
        val initial = capture("natural",y)
        val initialSlider = capture("natural-thumb",sy)
        onNodeWithText("Vivid").performClick().assertIsSelected()
        val vivid = capture("vivid",y)
        val vividSlider = capture("vivid-thumb",sy)
        assertTrue(initial.indices.count { initial[it] != vivid[it] } > 200)
        assertTrue(initialSlider.indices.count { initialSlider[it] != vividSlider[it] } > 50)
        onNodeWithText("Natural").performClick()
        for ((tabName,name) in listOf("Bend" to "Refraction", "Lens" to "Magnification",
            "RGB" to "Prism RGB", "Stretch" to "Stretch")) {
            onNodeWithText(tabName).performScrollTo().performClick()
            val control = onNodeWithContentDescription("$name strength")
            control.performSemanticsAction(SemanticsActions.SetProgress) { it(1.5f) }
            assertEquals(1.5f,control.fetchSemanticsNode().config[SemanticsProperties.ProgressBarRangeInfo].current,.001f)
            control.performSemanticsAction(SemanticsActions.SetProgress) { it(0f) }
            assertEquals(0f,control.fetchSemanticsNode().config[SemanticsProperties.ProgressBarRangeInfo].current,.001f)
        }
        onNodeWithText("Natural").performScrollTo().performClick().assertIsSelected()
        tab("Search").assertIsSelected()
        Unit
    }

    @Test fun switchCommitsOnlyOnReleaseAndCancelsWithoutMovingThePage() = with(ui) {
        onNodeWithText("Patterns").performClick()
        val toggle = onNodeWithText("Grid").assertIsOff().assertIsEnabled()
        val before = toggle.fetchSemanticsNode().boundsInWindow
        toggle.performTouchInput {
            down(center)
            moveBy(Offset(50f, 0f))
            cancel()
        }
        toggle.assertIsOff()
        toggle.performTouchInput {
            down(center)
            moveBy(Offset(52f, 0f))
            moveTo(center)
            up()
        }
        toggle.assertIsOff()
        toggle.performTouchInput { swipe(center, center + Offset(52f, 0f), 220) }
        toggle.assertIsOn()
        assertEquals(before, toggle.fetchSemanticsNode().boundsInWindow)
        onNodeWithText("Grid intensity").assertExists()
        toggle.performTouchInput { swipe(center, center - Offset(52f, 0f), 220) }
        toggle.assertIsOff()
        toggle.performTouchInput { click(center) }
        toggle.assertIsOn()
        onNodeWithContentDescription("Reset controls").performClick()
        onNodeWithText("Journal").performClick()
        onNodeWithText("Auto pan").assertIsOff()
        onNodeWithText("Patterns").performClick()
        toggle.assertIsOff()
        Unit
    }

    @Test fun panSwitchStartsScrollingAndManualPanStopsIt() = with(ui) {
        ui.onNodeWithText("Journal").performClick()
        val toggle = onNodeWithText("Auto pan")
        val stage = onNodeWithTag("moving-stage")
        val y = toggle.fetchSemanticsNode().boundsInWindow.center.y
        mainClock.autoAdvance = false
        try {
            toggle.performTouchInput { swipe(center, center + Offset(50f,0f), 250) }
            mainClock.advanceTimeBy(420)
            toggle.assertIsOn()
            val before = capture("playing", y)
            mainClock.advanceTimeBy(750)
            val after = capture("playing-later", y)
            assertTrue(before.indices.count { before[it] != after[it] } > before.size/4)
            stage.performTouchInput { swipe(Offset(width*.25f,height*.37f), Offset(width*.25f,height*.12f), 360) }
            mainClock.advanceTimeBy(1000)
            toggle.assertIsOff()
        } finally {
            mainClock.autoAdvance = true
        }
        onNodeWithText("Reduce motion").performScrollTo().performClick()
        toggle.performScrollTo().assertIsNotEnabled()
        toggle.performTouchInput { click(center) }
        toggle.assertIsOff()
        Unit
    }

    @OptIn(ExperimentalTestApi::class, androidx.compose.ui.ExperimentalComposeUiApi::class)
    @Test fun standaloneRtlSwitchHonorsDragKeyboardAndOwner() = with(ui) {
        val state = mutableStateOf(false)
        val requests = mutableListOf<Boolean>()
        var accept = true
        runOnUiThread {
            activity.setContent {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    MreSwitch(state.value, {
                        requests += it
                        if (accept) state.value = it
                    }, "Photo grid", preferVulkan=false)
                }
            }
        }
        val toggle = onNodeWithContentDescription("Photo grid").assertIsOff()
        toggle.performTouchInput { swipe(center, center - Offset(48f, 0f), 210) }
        toggle.assertIsOn()
        toggle.performSemanticsAction(SemanticsActions.RequestFocus)
        toggle.performKeyInput { pressKey(Key.DirectionRight) }
        toggle.assertIsOff()
        toggle.performKeyInput { pressKey(Key.Spacebar) }
        toggle.assertIsOn()
        toggle.performClick().assertIsOff()
        runOnIdle { accept = false }
        toggle.performTouchInput { click(center) }
        toggle.assertIsOff()
        runOnIdle { assertEquals(listOf(true, false, true, false, true), requests) }
    }

    @Test fun switchLensRespondsToLiveOpticsWithoutATap() = with(ui) {
        onNodeWithText("Patterns").performClick()
        val toggle = onNodeWithText("Grid").performClick().assertIsOn()
        val bounds = toggle.fetchSemanticsNode().boundsInWindow
        val before = capture("switch-natural", bounds.center.y)
        onNodeWithText("Vivid").performClick()
        val after = capture("switch-vivid", bounds.center.y)
        val view = activity.window.decorView
        val d = view.resources.displayMetrics.density
        // Restrict comparisons to the thumb, excluding the switch label and navigation.
        val cx = bounds.right - 28*d
        val rows = before.size / view.width
        val changed = before.indices.count {
            kotlin.math.abs(it % view.width - cx) < 15*d &&
                kotlin.math.abs(it / view.width - rows/2) < 12*d && before[it] != after[it]
        }
        assertTrue("No change inside the settled glass switch", changed > 12)
        toggle.assertIsOn()
        Unit
    }

    @Test fun changingCountsRetainsValidSelectionAndClampsRemovedDestinations() = with(ui) {
        tab("Patterns").performClick().assertIsSelected()
        onNodeWithContentDescription("3 tabs").assertIsSelected()
        onNodeWithContentDescription("5 tabs").performClick().assertIsSelected()
        tab("Search").assertIsSelected()
        tab("Inbox").performTouchInput { click(center) }.assertIsSelected()
        val y = tab("Inbox").fetchSemanticsNode().boundsInWindow.center.y
        capture("phase03-five", y)
        onNodeWithContentDescription("4 tabs").performClick()
        tab("Inbox").assertDoesNotExist()
        tab("Saved").assertIsSelected()
        onNodeWithContentDescription("2 tabs").performClick()
        tab("Search").assertIsSelected()
        tab("Profile").assertDoesNotExist()
        tab("Home").performTouchInput { click(center) }.assertIsSelected()
        onNodeWithContentDescription("5 tabs").performClick()
        tab("Home").assertIsSelected()
        val first = tab("Home").fetchSemanticsNode().boundsInWindow
        val last = tab("Inbox").fetchSemanticsNode().boundsInWindow
        tab("Home").performTouchInput { swipe(center, center + (last.center - first.center), 380) }
        tab("Inbox").assertIsSelected()
        onNodeWithContentDescription("Reset controls").performClick()
        onNodeWithContentDescription("3 tabs").assertIsSelected()
        tab("Search").assertIsSelected()
        Unit
    }

    @Test fun mirroredDragCanCancelAndOnlyCommitsOnceOnLift() = with(ui) {
        val selected = mutableStateOf(2)
        var commits = 0
        runOnUiThread {
            activity.setContent {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    studio.mubilabs.mre.MreNavigation(listOf("A","B","C","D","E"),
                        selected.value, { selected.value = it; commits++ }, preferVulkan=false) { _, _ -> }
                }
            }
        }
        val middle = tab("C")
        val delta = tab("E").fetchSemanticsNode().boundsInRoot.center -
            middle.fetchSemanticsNode().boundsInRoot.center
        assertTrue(delta.x < 0)
        middle.performTouchInput { down(center); moveBy(delta); cancel() }
        runOnIdle { assertEquals(0,commits) }
        middle.assertIsSelected()
        middle.performTouchInput { swipe(center,center+delta,340) }
        tab("E").assertIsSelected()
        runOnIdle { assertEquals(1,commits) }
    }

    @Test fun swipeAndTapSelectOneTabAtATime() {
        ui.onNodeWithText("Journal").performClick()
        val search = tab("Search").assertIsSelected()
        val profile = tab("Profile").assertIsNotSelected()
        val travel = profile.fetchSemanticsNode().boundsInRoot.center -
            search.fetchSemanticsNode().boundsInRoot.center
        search.performTouchInput { swipe(center, center + travel, durationMillis = 260) }
        profile.assertIsSelected()
        search.assertIsNotSelected()
        tab("Home").performTouchInput { click(center) }.assertIsSelected()
        profile.assertIsNotSelected()
        search.assertIsNotSelected()
    }

    @Test fun sliderAcceptsTouchAndAccessibilityInputWithMotionReduced() {
        ui.onNodeWithText("Journal").performClick()
        val slider = ui.onNodeWithContentDescription("Intensity")
        fun progress() = slider.fetchSemanticsNode().config[SemanticsProperties.ProgressBarRangeInfo]
        assertEquals(0f..1f, progress().range)
        assertEquals(.65f, progress().current, .001f)
        slider.performTouchInput { swipe(center, Offset(width * .85f, center.y)) }
        assertTrue(progress().current > .8f)
        val reduce = ui.onNode(
            (hasText("Reduce motion") or hasContentDescription("Reduce motion")) and
                SemanticsMatcher.keyIsDefined(SemanticsProperties.ToggleableState)
        )
        if (!reduce.isDisplayed()) reduce.performScrollTo()
        reduce.assertIsOff().performClick().assertIsOn()
        slider.performSemanticsAction(SemanticsActions.SetProgress) { it(.25f) }
        assertEquals(.25f, progress().current, .001f)
        tab("Profile").performClick().assertIsSelected()
        reduce.performClick().assertIsOff()
        assertEquals(.25f, progress().current, .001f)
    }

    // Save the whole activity for inspection but compare only the navigation band.
    private fun capture(name: String, centerY: Float): IntArray = ui.runOnIdle {
        val view = ui.activity.window.decorView
        val image = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        try {
            view.draw(Canvas(image))
            File("build/mre-$name.png").outputStream().use {
                check(image.compress(Bitmap.CompressFormat.PNG, 100, it))
            }
            val half = (44f * view.resources.displayMetrics.density).roundToInt()
            val top = centerY.roundToInt() - half
            IntArray(image.width * half * 2).also {
                image.getPixels(it, 0, image.width, 0, top, image.width, half * 2)
            }
        } finally {
            image.recycle()
        }
    }

    @Test fun liftRedrawsBothEdgesWithoutMovingHitTargetsAndCancelKeepsSearch() {
        ui.onNodeWithText("Journal").performClick()
        val search = tab("Search").assertIsDisplayed().assertIsSelected()
        val bounds = search.fetchSemanticsNode().boundsInWindow
        val rest = capture("light", bounds.center.y)
        ui.mainClock.autoAdvance = false
        try {
            // Cross touch slop, then return the finger to the center while still held.
            search.performTouchInput {
                down(center)
                moveBy(Offset(width * .21f, 0f))
                moveTo(center)
            }
            ui.mainClock.advanceTimeBy(96)
            ui.waitForIdle()
            ui.mainClock.advanceTimeBy(400)
            val raised = capture("held", bounds.center.y)
            assertEquals(bounds, search.fetchSemanticsNode().boundsInWindow)
            val edge = rest.size / 6
            for (start in listOf(0, rest.size - edge)) {
                val changed = (start until start + edge).count { rest[it] != raised[it] }
                assertTrue("No lens movement at edge $start", changed > 30)
            }
            search.performTouchInput { cancel() }
            ui.mainClock.advanceTimeBy(1000)
        } finally {
            ui.mainClock.autoAdvance = true
        }
        search.assertIsSelected()
        ui.onNodeWithContentDescription("Switch to dark theme").performClick()
        ui.onNodeWithContentDescription("Switch to light theme").assertIsDisplayed()
        val dark = capture("dark", search.fetchSemanticsNode().boundsInWindow.center.y)
        assertTrue("Theme did not change navigation", rest.indices.count { rest[it] != dark[it] } > rest.size / 4)
        search.assertIsSelected()
    }
}
