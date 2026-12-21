# Mubify Render Engine · Phase 03

**[Download MRE Lab 0.3.0 ZIP](https://raw.githubusercontent.com/awsgen42/MubifyLiquidGlass/mre-phase-03/engine/downloads/MRE-Phase03-APK.zip)** · [Checksums](downloads/SHA256SUMS) · [Phase 02](https://github.com/awsgen42/MubifyLiquidGlass/tree/mre-phase-02/engine) · [Stable library](https://github.com/awsgen42/MubifyLiquidGlass/tree/main)

By MubiLabs. This experimental Android 8+ demo runs independently of the stable v0.24 library and its Maven artifacts. Extract the ZIP and install the development-signed APK. It uses the Phase 02 app ID, `studio.mubilabs.mre.demo`.

## Try the optics

Choose **Show grid**. Hold Search, drag toward Home and then reverse direction. Watch the grid at each end of the lens and the inward bend of the rail. Move the slider across the vertical lines. **Show waves** restores the artwork and ruler. Each tab selects a different palette.

<img src="previews/phase03-grid.png" width="440" alt="Two navigation and two slider captures. Straight lines magnify through each lens and curve toward its edges when background sampling is enabled.">

Offscreen Vulkan captures on Mesa lavapipe. Each pair shows the same grid with background sampling disabled and enabled. Both frames in each pair use Vulkan. The Compose text and icons are separate.

## Measure your phone

1. Turn off **Reduce motion** and tap **Compare Vulkan and Canvas**. Keep the app in the foreground. The demo waits for both controls to confirm their backend. An unavailable Vulkan surface interrupts the comparison.
2. Each pass has a one-second warmup and five seconds of the same timed gestures. The sequence runs Vulkan first, then Canvas. The app restores the original controls after the run or cancellation.
3. **Window FPS** counts Android window frame reports within the measured interval. **P95** is the 95th percentile of the time between those frame timestamps. A tilde flags missed reports. Repeat the test if reports are missing.
4. The separate control rates count TextureView updates for Vulkan and draw callbacks for Canvas. These are update rates. They cannot measure display scanout or GPU execution time. A stationary control can update less often than its window. Idle values clear automatically. On a software-only host the comparison is disabled.

Compare builds on the same screen, refresh setting and power mode. A debug build carries overhead and one pair of runs cannot establish a general performance ranking.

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

The host supplies the artwork, state and TabIcon composable. The renderer samples the backdrop layer, excluding labels, icons, arbitrary sibling views and other windows. Without a backdrop the controls still render their rail, thumb, highlights and shadows.

## Implementation

- [Motion](mre/src/main/cpp/mre.cpp) integrates the springs and a short-lived directional response. Reversals preserve the stretch while highlights change direction. Motion dispersion reaches zero at rest.
- [Surface](mre/src/main/kotlin/studio/mubilabs/mre/VulkanSurface.kt) coalesces the latest bitmap reference and 96 bytes of frame parameters together. Each control owns a worker. Its Vulkan label requires a successful present and a texture update.
- [Vulkan](mre/src/main/cpp/vulkan.cpp) reuses the sampled image and stages changed pixels into a fenced upload buffer. The [fragment shader](mre/src/main/shaders/mre.frag) samples the actual art through a curved bevel, magnifies the center and separates red and blue samples during motion. Specular highlights follow the deformed normal.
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

The existing native library filenames are retained. The host tests cover motion, JNI, the Compose fallback and frame statistics. The offscreen suite renders ten images and checks for nonlocal texture samples inside each lens. Android swapchain behavior, driver performance and actual refresh rates require device testing.

[MIT](../LICENSE) · MubiLabs
