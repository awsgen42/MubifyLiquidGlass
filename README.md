# Mubify Liquid Glass

Native Android glass components for Jetpack Compose. A shared backdrop feeds the header, navigation bar, draggable lens, buttons and menus. Your app owns the content, state and navigation.

[Component guide](docs/components.md) · [Example screen](consumer/src/main/kotlin/studio/mubilabs/glass/example/MainActivity.kt) · [Glass Lab](demo/src/main/kotlin/GlassDemo.kt)

<img src="docs/controls.png" width="300" alt="Dark and light Compose previews with header blur, bubble stretch and navigation">

## Add to an Android app

Use an Android module with Compose enabled and a minimum SDK of 26. This project builds with JDK 17, Android SDK 35, Gradle 8.10.2, Android Gradle Plugin 8.8.2, Kotlin 2.1.0 and Compose 1.7.6. Use the Compose compiler plugin that matches your Kotlin version.

### From source

Clone this repository next to your Android project using an account with repository access.

```sh
git clone https://github.com/awsgen42/MubifyLiquidGlass.git
```

In the app project's root `settings.gradle.kts`, add this top-level line after the existing plugin and repository settings.

```kotlin
includeBuild("../MubifyLiquidGlass")
```

Add the dependency inside your app module's `build.gradle.kts`.

```kotlin
dependencies {
    implementation("studio.mubilabs:liquidglass:0.21.0")
}
```

Gradle substitutes the library from the local checkout. Pin your checkout to a commit for repeatable builds. This approach needs no package registry or extra token in Gradle. Leave Google's Maven repository and Maven Central enabled for AndroidX and Kotlin.

### From a versioned Maven ZIP

For a fixed binary, run this in the repository root. Windows users can substitute `gradlew.bat` for `./gradlew`.

```sh
./gradlew :liquidglass:bundleMaven
```

Extract `liquidglass/build/distributions/mubify-liquidglass-maven-0.21.0.zip` into `vendor/mubify` in the consuming project. You should see `vendor/mubify/studio/mubilabs/liquidglass/0.21.0/`. Replace the `includeBuild` step with this entry inside your existing `dependencyResolutionManagement.repositories` block. Keep the same app dependency.

```kotlin
exclusiveContent {
    forRepository { maven { url = uri("vendor/mubify") } }
    filter { includeModule("studio.mubilabs", "liquidglass") }
}
```

The ZIP includes the release AAR, sources, POM, Gradle metadata and checksums. It retains the dependency information that a bare AAR omits. The coordinates resolve with the checkout or local repository above. This release has no public package registry requirement.

## Use a glass surface

```kotlin
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import studio.mubilabs.glass.live.*

@Composable
fun GlassTitle(title: String) {
    LiveGlassScene(
        modifier = Modifier.fillMaxSize(),
        scene = {
            val sky = Brush.linearGradient(listOf(Color(0xFF94CFFF), Color.White))
            Box(Modifier.fillMaxSize().background(sky))
        },
        controls = {
            GlassHeaderBlur(6.dp) {
                LiquidGlassHeader(Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(16.dp)) {
                    BasicText(title, Modifier.padding(horizontal = 24.dp, vertical = 14.dp))
                }
            }
        }
    )
}
```

Draw the content you want to refract inside `scene`. Place overlays in `controls` so the text and icons stay sharp. Try `GlassHeaderBlur(0.dp)` for a fully clear center. See the [guide](docs/components.md) for independent bar and bubble blur, Prism RGB, edge bending, tilt, refraction, motion, accessibility and gesture handling.

| Android | Live backdrop capability with hardware acceleration |
| --- | --- |
| 13 and newer | Lens with AGSL refraction, Blur and Solid |
| 12 and 12L | Lens falls back to Blur |
| 8 through 11 | Fallback drawing without live GPU blur |

Select `GlassMode.Solid` to request opaque plates on all supported versions. Hardware capability and actual performance vary by device.

## Build and verify

| Directory | Purpose |
| --- | --- |
| [liquidglass](liquidglass) | Reusable Android library. No launcher activity or app permissions. |
| [demo](demo) | Glass Lab with live tuning, scene changes and a frame-time tool. |
| [consumer](consumer) | Standalone Eclipse app that resolves the packaged dependency and tests real interactions. |

```sh
./gradlew :liquidglass:bundleMaven :liquidglass:testDebugUnitTest :demo:testDebugUnitTest :demo:assembleDebug
./gradlew -p consumer assembleDebug testDebugUnitTest
./gradlew -p consumer -PuseSource assembleDebug
```

The first command stages a Maven repository. The second builds and tests a separate Android project using that repository and compiles the component guide. The last command builds it directly against the checkout. Run Glass Lab with `./gradlew :demo:installDebug` or install Eclipse with `./gradlew -p consumer installDebug` on a connected Android device.

To test the shader math independently, run these commands in a Python 3.11 virtual environment.

```sh
python -m pip install numpy==2.3.5 skia-python==144.1
python check_optics.py
```

The CPU shader checks and Robolectric tests cover different paths. Check scrolling, graphics quality and frame times on your target Android hardware.
