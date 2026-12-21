# Mubify Render Engine · Phase 02

**[Download MRE Lab ZIP](https://raw.githubusercontent.com/awsgen42/MubifyLiquidGlass/mre-phase-02/engine/downloads/MRE-Phase02-APK.zip) · [Download MRE Lab 0.2.0](https://raw.githubusercontent.com/awsgen42/MubifyLiquidGlass/mre-phase-02/engine/downloads/MRE-Lab-Phase02.apk)** · [SHA-256](downloads/SHA256SUMS) · [Phase 01](https://github.com/awsgen42/MubifyLiquidGlass/tree/mre-phase-01/engine) · [Stable Liquid Glass](https://github.com/awsgen42/MubifyLiquidGlass/tree/main)

By MubiLabs. A native C++20 motion core, two Vulkan controls and a Compose host for Android 8+. The experimental build lives entirely inside `engine/` and is separate from the stable library and its Maven publication.

## Demo

The development-signed universal APK updates the Phase 01 MRE Lab package (`studio.mubilabs.mre.demo`). Your stable Glass Lab app stays installed. Vulkan rendering starts enabled. The two indicators report the active backend for **Navbar** and **Slider** separately.

- Hold Search and drag left or right. The lens expands outside the rail as the adjacent edges pull inward. The three tab targets stay fixed. Tap Home, Search or Profile to change the palette.
- Drag Wave intensity to see the slider refract the track. Reducing motion snaps the selection and disables the animated distortion.
- Turn Vulkan rendering off for a Canvas comparison and on to retry Vulkan. The app keeps the selected tab and intensity. The switch expresses a preference. Each Vulkan label requires a successful native present and a texture update. A failed surface or an unavailable driver falls back to Canvas independently.

## Render pipeline

1. The Compose host owns input, text, icons, accessibility, application state and background art. A C++ engine per control computes position, expansion, optical lift and four ordered layer records. When the springs settle, it stops requesting frames.
2. Each control sends an 80-byte block of constants to a separate render worker. New input replaces stale pending frames. Native calls run outside the UI thread.
3. The Vulkan 1.0 backend creates an Android surface, translucent swapchain, render pass and graphics pipeline. A procedural triangle shades only the control's bounds. Two submission slots use fences. Presentation semaphores belong to swapchain images. Resize and surface loss have dedicated recovery paths.
4. The fragment shader draws the rail, moving lens, slider fill and thumb. It projects their known geometry through a curved bevel and uses Fresnel reflection and motion-sensitive color separation. Android composites each premultiplied texture into the UI. General refraction of arbitrary app content is outside this milestone.

[Renderer](mre/src/main/cpp/vulkan.cpp) · [Shader](mre/src/main/shaders/mre.frag) · [Surface lifecycle](mre/src/main/kotlin/studio/mubilabs/mre/VulkanSurface.kt) · [Compose API](mre/src/main/kotlin/studio/mubilabs/mre/Controls.kt)

## Build and test

Open `engine` as an independent Android project. Use JDK 17, Android SDK 35 and NDK 27.3.13750724. The Gradle task compiles the GLSL with the NDK shader tools and embeds the resulting SPIR-V in the Vulkan library. The APK supports arm64-v8a, armeabi-v7a, x86_64 and x86.

From the branch root, run

```sh
./gradlew -p engine :mre-demo:assembleDebug
```

Find the demo in `engine/mre-demo/build/outputs/apk/debug/mre-demo-debug.apk`. On Linux with JAVA_HOME set, a C++20 compiler, a Vulkan loader and a Vulkan ICD, use

```sh
cd engine
export ANDROID_NDK_HOME="$ANDROID_HOME/ndk/27.3.13750724"
bash scripts/test-host.sh
bash scripts/test-vulkan.sh
../gradlew :mre-demo:testDebugUnitTest -PmreTestLib="$PWD/build/host/libmre_phase02.so"
```

The host tests cover the C++ core and JNI. The offscreen test uses the real shaders and reads back six scenes for pixel checks. The Robolectric suite exercises controls, gestures, reduced motion, dark mode and fallback. The offscreen test can run on software Vulkan. It does not test Android window presentation, driver-specific behavior or device frame times.

## On-device checks

On a Vulkan-capable phone confirm that **both** indicators report Vulkan. Slide the thumb from end to end. Hold and reverse the center tab. Rotate the device and leave and re-enter the app. Compare both backends with the same motion settings. Record the device, GPU, OS, refresh rate and the two backend indicators when reporting problems.

## License

[MIT](../LICENSE) · MubiLabs

## Offscreen material captures

<img src="previews/phase02-vulkan.png" width="460" alt="Six Vulkan material renders show the navigation lens at rest, lifted, moving and on a dark rail, and the slider at rest and held">

These are offscreen Vulkan renders on Mesa lavapipe. The Compose icons and text are drawn separately in the app.
