package studio.mubilabs.glasslab

import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import studio.mubilabs.glass.live.*

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w390dp-h820dp")
class GroupControlsTest {
    @get:Rule val ui = createAndroidComposeRule<LabActivity>()
    @Test fun actionsPagesAndBoundedStepper() = with(ui) {
        runOnUiThread {
            activity.setContent {
                var action by remember { mutableStateOf("Ready") }
                var page by remember { mutableIntStateOf(0) }
                var value by remember { mutableIntStateOf(1) }
                LiveGlassScene(Modifier.fillMaxSize(),mode=GlassMode.Solid,scene={},controls={
                    Column {
                        LiquidGlassActionGroup(listOf(
                            GlassGroupAction("Save", { action="Saved" }) { BasicText("Save") },
                            GlassGroupAction("Share", { action="Shared" }) { BasicText("Share") }
                        ),reducedMotion=true)
                        BasicText(action)
                        LiquidGlassPageIndicator(3,page,{page=it},reducedMotion=true)
                        LiquidGlassStepper(value,{value=it},range=0..2,reducedMotion=true)
                    }
                })
            }
        }
        onNodeWithContentDescription("Save").performClick()
        onNodeWithText("Saved").assertExists()
        onNodeWithContentDescription("Share").performClick()
        onNodeWithText("Shared").assertExists()
        onNodeWithContentDescription("Page 3 of 3").performClick().assertIsSelected()
        onNodeWithContentDescription("Decrease").performClick().assertIsNotEnabled()
        onNodeWithContentDescription("Increase").performClick().performClick().assertIsNotEnabled()
        Unit
    }
}
