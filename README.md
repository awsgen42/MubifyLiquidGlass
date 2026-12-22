# MubifyLiquidGlass V2 · Phase 06

**[Glass overlays and build guide](engine/)** · [Interactive example](engine/mre-demo/src/main/kotlin/studio/mubilabs/mre/demo/OverlayStudio.kt) · [Stable v0.24](https://github.com/awsgen42/MubifyLiquidGlass/tree/main)

**MRE V2 Lab 06** opens on an illustrated harbor. Choose the sliders on the floating toolbar, then drag the sheet up and enable the grid shortcut. Change the lighting, reset the scene and tap Undo to bring your previous edits back. The earlier demos are available in the tab strip. The installation instructions below apply to the stable library.

---

# Mubify Liquid Glass

Native Jetpack Compose components for Android by MubiLabs. Draw a glass header, a swipeable navigation lens, switches, sliders, buttons and menus over a shared live backdrop. Your app owns the screen content, state and navigation.

**[Live component playground](https://glass.mubilabs.com/)** · **[Download Glass Lab 0.24 for Android](https://glass.mubilabs.com/downloads/MubifyGlass-Lab-0.24.apk)** · [APK checksums](https://glass.mubilabs.com/downloads/SHA256SUMS) · [Library checksums](https://github.com/awsgen42/MubifyLiquidGlass/blob/maven/SHA256SUMS) · [Component guide](docs/components.md) · [Example app](consumer/src/main/kotlin/studio/mubilabs/glass/example/MainActivity.kt)

Try the development-signed demo on Android 8 or newer. Press Search and drag toward Home or Profile just above Glass settings. Drag the bottom lens across the color grid, switch between Lens, Blur and Solid, or tap the title to adjust the header. For a clear bubble over a blurred track, set Nav blur to 5 dp and Bubble blur to 0 dp. The full GPU lens effect requires Android 13 or newer.

<img src="docs/controls.png" width="285" alt="Dark and light previews of the header, sliders, navigation lens and search button">

## Install with Gradle

Use a Compose-enabled Android module with minSdk 26 or higher. The built AAR is served from the [Maven branch](https://github.com/awsgen42/MubifyLiquidGlass/tree/maven). No clone, account token or manual AAR import is needed for a public repository.

**1. Register the repository in `settings.gradle.kts`.** Merge the `exclusiveContent` block into your existing repositories. It limits this source to one module. Keep Google and Maven Central for AndroidX and Kotlin.

```kotlin
dependencyResolutionManagement {
    repositories {
        google()
        mavenCentral()
        exclusiveContent {
            forRepository {
                maven { url = uri("https://raw.githubusercontent.com/awsgen42/MubifyLiquidGlass/maven") }
            }
            filter { includeModule("studio.mubilabs", "liquidglass") }
        }
    }
}
```

**2. Add the dependency in `app/build.gradle.kts`.**

```kotlin
dependencies {
    implementation("studio.mubilabs:liquidglass:0.24.0")
}
```

Sync Gradle and import the components from `studio.mubilabs.glass.live`. The version is pinned to 0.24.0.

<details>
<summary>Groovy DSL</summary>

In `settings.gradle`, inside `dependencyResolutionManagement.repositories`:

```groovy
exclusiveContent {
    forRepository {
        maven { url = uri('https://raw.githubusercontent.com/awsgen42/MubifyLiquidGlass/maven') }
    }
    filter { includeModule('studio.mubilabs', 'liquidglass') }
}
```

In the app module's `build.gradle`, inside `dependencies`:

```groovy
implementation 'studio.mubilabs:liquidglass:0.24.0'
```
</details>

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

This project uses JDK 17, Android SDK 35, Gradle 8.10.2, Android Gradle Plugin 8.8.2, Kotlin 2.1.0 and Compose 1.7.6. Use the Compose compiler plugin matching your Kotlin version. Windows users can substitute `gradlew.bat` for `./gradlew`.

To try local edits in another app, check out the project beside it. Replace the remote repository block with a top-level `includeBuild("../MubifyLiquidGlass")` in the consuming project's settings and keep the same dependency. To use the portable Maven ZIP instead, extract `liquidglass/build/distributions/mubify-liquidglass-maven-0.24.0.zip` into `vendor/mubify` in the consuming project and change the repository URL to `uri("vendor/mubify")`. The ZIP contains the AAR, sources, POM, Gradle metadata and checksums.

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

Use `./gradlew -p consumer -PusePublished assembleDebug testDebugUnitTest` to exercise the GitHub-hosted build without staging a local library.

The first command stages a Maven repository. The second builds and tests a separate Android project using that repository and compiles the component guide. The last command builds it directly against the checkout. Run Glass Lab with `./gradlew :demo:installDebug` or install Eclipse with `./gradlew -p consumer installDebug` on a connected Android device.

To test the shader math independently, run these commands in a Python 3.11 virtual environment.

```sh
python -m pip install numpy==2.3.5 skia-python==144.1
python check_optics.py
```

The CPU shader checks and Robolectric tests cover different paths. Check scrolling, graphics quality and frame times on your target Android hardware.

## License

Mubify Liquid Glass is available under the [MIT License](LICENSE). Include the copyright and permission notice when redistributing the library. Third-party dependencies retain their own licenses.

## What's new in 0.22.0

- Clear controls use a refined refracting meniscus with softer specular light, keeping their centers neutral.
- Refined navigation spring response and shared motion controls.
- `LiquidGlassActionGroup`: independently actionable buttons on a single optical tray.
- `LiquidGlassPageIndicator`: selectable page dots with a moving active bead.
- `LiquidGlassStepper`: bounded integer controls with disabled endpoints.
- The public web playground includes all three additions and Kotlin examples. It is a simulation, not the native AGSL renderer.

## 0.23.0 — Optical Engine 2.0

The shared runtime shader uses a bounded convex meniscus, a grazing-angle dielectric-inspired reflection and softer neutral rim shading. Clear interiors still use the original scene sample; the independent track/bubble/header blur and Solid mode are preserved. The navigation rail has broader inward shoulders and more damped release motion. This is a 2D optical approximation, not physical ray tracing.

```kotlin
GlassQuality(GlassRenderQuality.Auto) {
    // LiveGlassScene and its glass controls
}
```

Auto selects Economy on Android low-RAM devices; Full overrides it. Economy keeps geometry, touch gestures and clear controls, disables chromatic sampling and caps general pane diffusion at 5 dp (explicit clear-control and menu blur are preserved). Android 13+ hardware supports AGSL; Android 12 uses blur, earlier versions fall back to solid. Physical-device 120 Hz performance has not been established. The demo APK is a development-signed test build.

## 0.24.0 — Stretch navigation and optical rendering

- Press or slide the navigation lens to widen it across the selected tab. The lens extends above and below the bar as the rail pulls inward at both edges. Try the three-tab example in [Glass Lab](demo/src/main/kotlin/StretchPreview.kt).
- The shared shader models the bending of light through a curved edge with Snell's law and an angle-dependent reflection. The center stays clear at zero blur. Color separation follows detail in the backdrop.
- Clear regions skip edge calculations. The renderer trims unused sampling margins, skips redundant fills and avoids inactive color layers. The moving navigation ink uses three texture reads per fragment, down from five.
- Slider, switch and toggle thumbs use a matching edge profile for the track under the glass. Existing Compose calls, Solid mode, reduced motion and Android fallbacks are supported.

The web playground simulates the effect. To assess frame times, run Glass Lab on the Android device you intend to support.
