# Mubify Render Engine · Phase 08

**[Download MRE Lab 0.8.0 ZIP](https://raw.githubusercontent.com/awsgen42/MubifyLiquidGlass/mre-phase-08/engine/downloads/MRE-Phase08-APK.zip)** · [Checksums](downloads/SHA256SUMS) · [Phase 07](https://github.com/awsgen42/MubifyLiquidGlass/tree/mre-phase-07/engine) · [Stable library](https://github.com/awsgen42/MubifyLiquidGlass/tree/main)

By MubiLabs. Extract the ZIP and install **MRE-Lab-Phase08.apk** on Android 8 or later. This experimental build uses a different development certificate and the package `studio.mubilabs.mre.demo.phase08`. It installs alongside Phase 07 and keeps separate data. The stable v0.24 library and its Maven artifacts remain independent of this branch.

## Glass context menu

Open **Actions**. Tap the three dots, or hold them until the menu opens and slide to a row. Lift your finger to save the scene, go back one scene or change the theme. Releasing without sliding leaves the menu open. Tap outside it or press Back to dismiss.

<img width="265" src="previews/phase08-actions.png" alt="Closed menu over Blue hour"> <img width="265" src="previews/phase08-menu.png" alt="Drag selection on the Previous scene action"> <img width="265" src="previews/phase08-night.png" alt="Saved scene and menu in dark mode">

These are Canvas captures from the Compose tests. The [menu](mre/src/main/kotlin/studio/mubilabs/mre/MreContextMenu.kt) keeps a single optical surface mounted while its 44 dp trigger opens into a rounded panel. The native spring can reverse mid-transition. The text and icons are drawn separately from the refracted artwork. The Vulkan shader adjusts the backing to local brightness. Canvas uses a fixed tint and a mesh approximation. Reduce motion skips the transition.

```kotlin
var open by remember { mutableStateOf(false) }
var saved by rememberSaveable { mutableStateOf(false) }
var dark by rememberSaveable { mutableStateOf(false) }

BackHandler(enabled = open) { open = false }
MreBackdrop(bitmap = artwork, modifier = Modifier.fillMaxWidth().height(240.dp)) {
    MreContextMenu(
        expanded = open,
        onExpandedChange = { open = it },
        items = listOf(
            MreMenuItem(if (saved) "Unsave scene" else "Save scene") { saved = !saved },
            MreMenuItem(if (dark) "Light theme" else "Dark theme") { dark = !dark }
        ),
        modifier = Modifier.padding(8.dp),
        dark = dark
    )
}
```

Supply an opaque bitmap for `artwork` and import `androidx.activity.compose.BackHandler` in the host. Place the menu last in a bounded backdrop. Allow 244 dp of width and 32 dp plus 48 dp per row in height, with additional room for outer padding. One to six rows are supported. The menu anchors at the top end in both layout directions. The host owns Back and input outside the backdrop. See [Actions](mre-demo/src/main/kotlin/studio/mubilabs/mre/demo/Actions.kt) and [Lab](mre-demo/src/main/kotlin/studio/mubilabs/mre/demo/MainActivity.kt) for icons, theme handling and dismissal.

## Glass buttons

Open **Actions**. Hold **Next scene** and watch the contour lines through the glass. Release it to move from Blue hour to Sunward to Afterglow. Tap the heart to mark a scene as a favorite for this demo session. Drag the image under the buttons to inspect their edges. Try **Clear** and **Vivid** to compare the same artwork with different optics.

The screenshots show the Canvas fallback in Robolectric. The [button components](mre/src/main/kotlin/studio/mubilabs/mre/MreButton.kt) use a native pressure spring, a stationary Compose label or icon and a transparent optical layer. A centered tap produces a short radial color split. A sustained press settles with the glass raised. A cancelled press returns to rest without invoking the action. Reduce motion keeps the controls interactive and removes the spring motion.

```kotlin
var saved by rememberSaveable { mutableStateOf(false) }
MreBackdrop(bitmap = artwork, modifier = Modifier.fillMaxWidth().height(220.dp)) {
    Row(Modifier.align(Alignment.Center)) {
        MreButton(label = "Next scene", onClick = onNext)
        MreIconButton(
            contentDescription = if (saved) "Remove favorite" else "Add favorite",
            onClick = { saved = !saved }
        ) { ink ->
            HeartIcon(filled = saved, color = ink)
        }
    }
}
```

The host provides `artwork`, `onNext` and `HeartIcon`. The controls use 60 dp of layout height with a 44 dp resting glass surface. The extra space accommodates expansion without moving neighboring hit targets. See [Actions](mre-demo/src/main/kotlin/studio/mubilabs/mre/demo/Actions.kt) for the complete demo. Each control accepts a Compose interaction source and reports its own renderer and frame callbacks.

## Glass switch

In **Journal** or **Photo**, drag **Auto pan** to the right. Swipe the image to stop the movement. In **Patterns**, turn on **Grid** and switch from **Clear** to **Vivid**. Look at the grid lines through the switch, the slider thumb and the Search lens. Drag a control to see the color split and stretch. **Natural** restores the default settings.

<img width="265" src="previews/phase06-journal.png" alt="Journal with Auto pan, zoom and glass navigation"> <img width="265" src="previews/phase06-vivid.png" alt="Vivid preset bending the grid underneath all three controls">

Robolectric captures using the Canvas fallback. Device results depend on the selected backend.

[MreSwitch](mre/src/main/kotlin/studio/mubilabs/mre/MreSwitch.kt) accepts a Boolean state. A drag previews intermediate positions. Releasing past halfway snaps the thumb to the other side. A tap toggles once, a cancelled gesture returns to the previous value, and vertical swipes can scroll the parent. It supports right-to-left layouts, switch accessibility actions, Space, Enter and directional keys.

```kotlin
var autoPan by rememberSaveable { mutableStateOf(false) }

MreScrollingBackdrop(
    bitmap = artwork,
    modifier = Modifier.fillMaxWidth().height(300.dp),
    autoPan = autoPan,
    onManualPan = { autoPan = false }
) {
    MreSwitch(
        checked = autoPan,
        onCheckedChange = { autoPan = it },
        label = "Auto pan",
        modifier = Modifier.align(Alignment.TopEnd)
    )
}
```

The optional trailing composable displays a label next to the switch. See [StageSwitch](mre-demo/src/main/kotlin/studio/mubilabs/mre/demo/Stage.kt) for the labeled version. Like the slider, the switch samples its nearest MRE backdrop. On a plain surface it still bends the track.

## Tune the glass

The **Optics** panel lets you adjust each effect from 0% to 150% on both Vulkan and Canvas. Changes reach all six controls even when the springs are at rest.

| Control | What changes | Clear | Natural | Vivid |
| --- | --- | ---: | ---: | ---: |
| Bend | Edge refraction and rail bending | 35% | 100% | 134% |
| Lens | Magnification inside the lens, independent of scene zoom | 25% | 100% | 130% |
| RGB | Color separation during motion | 0% | 100% | 150% |
| Stretch | Elastic shape during a hold or swipe | 65% | 100% | 124% |

**Reduce motion** suppresses RGB and Stretch. In Compose, scope [MreOptics](mre/src/main/kotlin/studio/mubilabs/mre/MreOptics.kt) to the controls you want to tune. Each gain accepts 0f through 1.5f and defaults to 1f.

```kotlin
CompositionLocalProvider(
    LocalMreOptics provides MreOptics(
        refraction = 1.2f, magnification = 1f, prism = 0.8f, stretch = 1.1f
    )
) {
    // Place MRE buttons, switches, navigation and sliders here.
}
```

## Try the optics

**Journal** starts with a mountain sunrise. Swipe the artwork vertically to move its captions, contours and panels behind the three controls. The slider changes the zoom. **Auto pan** moves the scene until you pause or drag the background. Enabling Reduce motion stops the automatic movement.

**Photo** opens the system picker. Drag to pan a selected image and use the slider for zoom. Selecting Photo again opens the picker for a replacement. The app decodes the selected photo locally with EXIF orientation correction, limits its long edge to 1,440 pixels and holds it in memory for the current scene. It requests no broad media permission. Changing scenes or recreating the activity clears the photo.

Choose **Patterns** and turn on **Grid**. Hold Search, drag toward Home and then reverse direction. Watch the grid at each end of the lens and the inward bend of the rail. Move the slider across the vertical lines. Turning off **Grid** restores the artwork and ruler. Each tab selects a different palette.

<img src="previews/phase03-grid.png" width="440" alt="Two navigation and two slider captures. Straight lines magnify through each lens and curve toward its edges when background sampling is enabled.">

Offscreen Vulkan captures on Mesa lavapipe. Each pair shows the same grid with background sampling disabled and enabled. Both frames in each pair use Vulkan. The Compose text and icons are separate.

## Measure your phone

1. Turn off **Reduce motion** and tap **Compare Vulkan and Canvas**. Keep the app in the foreground. The demo waits for every measured control to confirm its backend. An unavailable Vulkan surface interrupts the comparison.
2. Each pass has a one-second warmup and five seconds of the same timed gestures. In Actions the button presses alternate and the menu opens or closes every half second. The test requires fresh reports from the button, icon and menu. The script leaves the active scene and favorites unchanged. In the other tabs the switch changes state every half second alongside the navbar and slider. The sequence runs Vulkan first, then Canvas. Both passes use a timed sweep independent of the live switch setting. The app restores the original controls after the run or cancellation.
3. **Window FPS** counts Android window frame reports within the measured interval. **P95** is the 95th percentile of the time between those frame timestamps. A tilde flags missed reports. Repeat the test if reports are missing.
4. The separate control rates count TextureView updates for Vulkan and draw callbacks for Canvas. These are update rates. They cannot measure display scanout or GPU execution time. A stationary control can update less often than its window. Idle values clear automatically. On a software-only host the comparison is disabled.

The **Reduce motion** and **Vulkan rendering** settings use Canvas switches. They stay available if a Vulkan surface fails. The FPS panel measures only the controls on the artwork. Reset and theme buttons use Canvas to avoid allocating additional Vulkan surfaces.

Compare builds on the same screen, refresh setting and power mode. A debug build carries overhead and one pair of runs cannot establish a general performance ranking.

## Scroll a shared backdrop

Use [MreScrollingBackdrop](mre/src/main/kotlin/studio/mubilabs/mre/ScrollingBackdrop.kt) to move an opaque ARGB_8888 image behind fixed glass controls. It fits the image without stretching it and forwards excess scroll distance to the parent. The visible image and optical projections use the same normalized crop. Scrolling and zooming reuse the GPU texture. The demo supplies a pre-rendered illustrated journal or your chosen photo. It does not capture the screen or unrelated Compose views.

```kotlin
MreScrollingBackdrop(
    bitmap = artwork,
    modifier = Modifier.fillMaxWidth().height(300.dp),
    zoom = 1f + level * 0.85f,
    autoPan = playing && !reducedMotion,
    onManualPan = { playing = false }
) {
    Column(Modifier.align(Alignment.BottomCenter)) {
        MreSlider(level, { level = it }, "Zoom", reducedMotion = reducedMotion)
        MreNavigation(labels, tab, { tab = it }, reducedMotion = reducedMotion) { i, color ->
            TabIcon(i, color)
        }
    }
}
```

The app supplies the bitmap, state and icons. The optional sweep argument (0 to 1) drives the longer axis for matched timing runs. See [LiveStage](mre-demo/src/main/kotlin/studio/mubilabs/mre/demo/Stage.kt) for a working example.

## Reuse a backdrop

Pass an opaque software ARGB_8888 bitmap to [MreBackdrop](mre/src/main/kotlin/studio/mubilabs/mre/Backdrop.kt). It draws the background and shares that same image with its descendant glass controls. Keep the bitmap immutable during use and supply a new instance when the image changes. A normalized viewport can move or zoom the image without uploading it again.

```kotlin
MreBackdrop(bitmap = artwork, modifier = Modifier.fillMaxWidth()) {
    Column {
        MreNavigation(
            labels = listOf("Home", "Search", "Profile"),
            selectedIndex = tab, onSelect = { tab = it },
            preferVulkan = useVulkan
        ) { index, color -> TabIcon(index, color) }
        MreSlider(
            value = level, onValueChange = { level = it },
            label = "Intensity", preferVulkan = useVulkan
        )
    }
}
```

The host supplies the artwork, state and TabIcon composable. The renderer samples the backdrop layer, excluding labels, icons, arbitrary sibling views and other windows. Without a backdrop the shapes, highlights and shadows still render.

## Implementation

- [Motion](mre/src/main/cpp/mre.cpp) integrates the springs and a short-lived directional response. Reversals preserve the stretch while highlights change direction. Motion dispersion reaches zero at rest.
- [Surface](mre/src/main/kotlin/studio/mubilabs/mre/VulkanSurface.kt) coalesces the latest bitmap reference and 96 bytes of frame parameters together. Each control owns a worker. Its Vulkan label requires a successful present and a texture update.
- [Vulkan](mre/src/main/cpp/vulkan.cpp) reuses the sampled image and stages changed pixels into a fenced upload buffer. Each slot releases staging buffers of 4 MiB or larger after twelve idle reuses with a signalled fence. The sampled texture stays resident. The [fragment shader](mre/src/main/shaders/mre.frag) samples the actual art through a curved bevel, magnifies the center and separates red and blue samples during motion. Specular highlights follow the deformed normal.
- [Canvas](mre/src/main/kotlin/studio/mubilabs/mre/Render.kt) approximates the optical projection with a clipped bitmap mesh. A failed Vulkan surface falls back independently. Android may accelerate Canvas on the GPU.
- [Frame meter](mre-demo/src/main/kotlin/studio/mubilabs/mre/demo/FpsPanel.kt) reads Android FrameMetrics on a worker, rejects stale reports and keeps separate per-control counters.

## Build and verify

From the repository root use JDK 17, SDK 35 and NDK 27.3.13750724. Gradle compiles the shaders with the NDK tools and embeds them for arm64-v8a, armeabi-v7a, x86 and x86_64.

```sh
./gradlew -p engine :mre-demo:assembleDebug
```

On Linux with a C++20 compiler, a Vulkan loader and an ICD, run

```sh
cd engine
export ANDROID_NDK_HOME="$ANDROID_HOME/ndk/27.3.13750724"
bash scripts/test-host.sh
bash scripts/test-vulkan.sh
../gradlew :mre-demo:testDebugUnitTest -PmreTestLib="$PWD/build/host/libmre_phase02.so"
```

The existing native library filenames are retained. The host tests cover motion, JNI, the Compose fallback and frame statistics. The offscreen suite renders 66 frames and checks backdrop sampling, magnification, edge bending and motion dispersion on all six controls. Android swapchain behavior, driver performance and actual refresh rates require device testing.

[MIT](../LICENSE) · MubiLabs
