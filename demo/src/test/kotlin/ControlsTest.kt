package studio.mubilabs.glasslab

import android.hardware.Sensor
import android.hardware.SensorManager
import androidx.activity.compose.setContent
import androidx.compose.runtime.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.Lifecycle
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowSensor
import studio.mubilabs.glass.live.*

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w360dp-h760dp")
class ControlsTest {
    @get:Rule val compose = createAndroidComposeRule<LabActivity>()

    // Exercise the enabled control independently of the software canvas fallback.
    @Test fun tintFollowsTapDragAndAccessibility() = with(compose) {
        var value by mutableFloatStateOf(.1f)
        runOnUiThread {
            activity.setContent {
                TintBar(value, true, Color.Black, Color.Gray) { value = it }
            }
        }
        val bar = onNodeWithContentDescription("Adjust tint")
        bar.performTouchInput { click(center) }
        runOnIdle { assertEquals(.5f, value, .015f) }
        bar.performTouchInput { swipe(center, Offset(width * .86f, center.y)) }
        runOnIdle { assertTrue(value > .8f) }
        bar.performSemanticsAction(SemanticsActions.SetProgress) { it(.3f) }
        runOnIdle { assertEquals(.3f, value, .001f) }
    }

    @Test fun motionSubscriptionStopsAndRestarts() = with(compose) {
        val sensors = shadowOf(activity.getSystemService(SensorManager::class.java)!!)
        val gyro = ShadowSensor.newInstance(Sensor.TYPE_GAME_ROTATION_VECTOR)
        val gravity = ShadowSensor.newInstance(Sensor.TYPE_GRAVITY)
        var enabled by mutableStateOf(true)
        lateinit var state: GlassTilt
        runOnUiThread {
            sensors.addSensor(gravity)
            sensors.addSensor(gyro)
            activity.setContent { state = rememberGlassTilt(enabled) }
        }
        waitForIdle()
        val listener = runOnIdle {
            assertEquals(TiltSource.Gyroscope, state.source)
            sensors.listeners.single { sensors.hasListener(it,gyro) }
        }
        activityRule.scenario.moveToState(Lifecycle.State.STARTED)
        assertFalse(sensors.hasListener(listener))
        sensors.removeSensor(gyro)
        activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        waitForIdle()
        val fallback = runOnIdle {
            assertEquals(TiltSource.Gravity,state.source)
            sensors.listeners.single { sensors.hasListener(it,gravity) }
        }
        runOnIdle { enabled = false }
        waitForIdle()
        runOnIdle {
            assertFalse(sensors.hasListener(fallback))
            assertEquals(TiltSource.Off, state.source)
            assertEquals(Offset.Zero, state.offset)
        }
    }

    @Test fun clarityAndTintAreIndependentAndBounded() = with(compose) {
        var clarity by mutableFloatStateOf(.9f)
        var tint by mutableFloatStateOf(.56f)
        runOnUiThread {
            activity.setContent {
                androidx.compose.foundation.layout.Column {
                    TintBar(clarity, true, Color.Black, Color.Gray, clarity = true, reducedMotion = true) { clarity = it }
                    TintBar(tint, true, Color.Black, Color.Gray) { tint = it }
                }
            }
        }
        val bar = onNodeWithContentDescription("Adjust clarity")
        bar.performTouchInput { click(center) }
        runOnIdle {
            assertEquals(.50f, clarity, .015f)
            assertEquals(.56f, tint, .001f)
        }
        bar.performSemanticsAction(SemanticsActions.SetProgress) { it(1.2f) }
        onNodeWithContentDescription("Adjust tint").performSemanticsAction(SemanticsActions.SetProgress) { it(-.2f) }
        runOnIdle {
            assertEquals(1f, clarity, .001f)
            assertEquals(0f, tint, .001f)
        }
    }

    @Test fun prismRespectsRtlAndClampsBothEndpoints() = with(compose) {
        var amount by mutableFloatStateOf(.78f)
        runOnUiThread {
            activity.setContent {
                CompositionLocalProvider(androidx.compose.ui.platform.LocalLayoutDirection provides
                    androidx.compose.ui.unit.LayoutDirection.Rtl) {
                    TintBar(amount, true, Color.Black, Color.Gray, prism = true) { amount = it }
                }
            }
        }
        val bar = onNodeWithContentDescription("Adjust Prism RGB")
        bar.performTouchInput { click(Offset(width * .20f, center.y)) }
        runOnIdle { assertTrue(amount in .78f.. .87f) }
        bar.performTouchInput { swipe(center, Offset(width * .90f, center.y)) }
        runOnIdle { assertTrue(amount < .15f) }
        bar.performSemanticsAction(SemanticsActions.SetProgress) { it(-1f) }
        onNodeWithText("Off").assertIsDisplayed()
        runOnIdle { assertEquals(0f, amount, .001f) }
        bar.performSemanticsAction(SemanticsActions.SetProgress) { it(1.5f) }
        runOnIdle { assertEquals(1f, amount, .001f) }
    }
}
