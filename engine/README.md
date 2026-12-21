# Mubify Render Engine · Phase 01

An experimental C++20 motion and layer engine for Android, by MubiLabs. This branch keeps the stable [Mubify Liquid Glass 0.24.0](https://github.com/awsgen42/MubifyLiquidGlass/tree/main) sources and Gradle publication separate. The engine is an independent Gradle build in `engine/`.

**[Download MRE Lab for Android](https://raw.githubusercontent.com/awsgen42/MubifyLiquidGlass/mre-phase-01/engine/downloads/MRE-Lab-Phase01.apk)** · [SHA-256](downloads/SHA256SUMS) · [Native core](mre/src/main/cpp/mre.cpp) · [Compose controls](mre/src/main/kotlin/studio/mubilabs/mre/Controls.kt)

The APK is a development-signed test app for Android 8 or newer. Its application ID is `studio.mubilabs.mre.demo`, so you can keep Glass Lab installed. It has no account or server dependency.

## Try it

- Press Search, drag toward Profile, change direction, then release. The lens lifts and widens while the rail draws inward. The three tab targets keep their size. Each selection uses a different color palette.
- Drag the wave intensity slider. The thumb refracts the track, and the wave amplitude and color change. You can also tap the track or adjust it using accessibility controls.
- Switch themes with the moon or sun, use Reduce motion for immediate changes, or use the circular arrow to restore the default controls.

## What runs where

1. Compose owns pointer handling, accessibility, saved app state and the frame clock. It coalesces updates and stops requesting frames once the engine settles.
2. Each control owns a native engine in a direct byte buffer. JNI returns a reusable 32-float frame with three independent spring states, velocity-dependent optics, four ordered layer records and a change mask. The C++ loop integrates motion in bounded steps of at most 1/240 second and limits catch-up after a pause.
3. The rendering backend uses Compose Canvas to draw the rail, fill, glass and foreground. Phase 01 projects the known rail and slider track analytically. General backdrop capture, a Vulkan backend, cross-control glass merging and device GPU benchmarks are future work.

The app bundles the same core for arm64-v8a, armeabi-v7a, x86_64 and x86. The API is experimental. No new Maven dependency is required for the stable library.

## Build

Open the `engine` folder as an independent Android Studio project. For the command line, use JDK 17, the Android 35 SDK and side-by-side NDK 27.3.13750724. Run these commands at the branch root with `ANDROID_HOME` set.

```sh
./gradlew -p engine :mre-demo:assembleDebug :mre:assembleDebug
```

The demo is written to `engine/mre-demo/build/outputs/apk/debug/mre-demo-debug.apk`.

## Test on Linux

Use a C++20 compiler, a JDK 17 installation with `JAVA_HOME` set, and the Android build requirements above.

```sh
cd engine
bash scripts/test-host.sh
../gradlew :mre-demo:testDebugUnitTest -PmreTestLib="$PWD/build/host/libmre_phase01.so"
```

The host suite exercises the springs at simulated refresh rates, reversals, cancellation, the change mask and JNI bounds. The UI tests load a host build of the real C++ engine through JNI. They exercise the control gestures and draw light, pressed and dark states. These tests do not measure hardware frame times.

## License

[MIT](../LICENSE) · MubiLabs

## Demo captures

<img src="previews/phase01-held.png" width="285" alt="Held Search lens on the light theme"> <img src="previews/phase01-dark.png" width="285" alt="Dark theme with slider">

Robolectric native graphics with the host build of the C++ core.
