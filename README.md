# Mubify Liquid Glass downloads

This branch holds the Maven files for the Android library and the original 0.21 demo. The [source, integration guide and examples](https://github.com/awsgen42/MubifyLiquidGlass/tree/main) are on `main`.

[Download Glass Lab 0.24 for Android](https://glass.mubilabs.com/downloads/MubifyGlass-Lab-0.24.apk) · [APK checksums](https://glass.mubilabs.com/downloads/SHA256SUMS) · [Library checksums](SHA256SUMS)

The APK is a development-signed demonstration for Android 8 and newer. Live blur requires Android 12 or newer and the full refraction shader requires Android 13 or newer with hardware acceleration.

## Install the library

Add this repository alongside Google and Maven Central inside the repositories block of `dependencyResolutionManagement` in `settings.gradle.kts`.

```kotlin
exclusiveContent {
    forRepository {
        maven { url = uri("https://raw.githubusercontent.com/awsgen42/MubifyLiquidGlass/maven") }
    }
    filter { includeModule("studio.mubilabs", "liquidglass") }
}
```

Add the following line inside the app module's `dependencies` block.

```kotlin
implementation("studio.mubilabs:liquidglass:0.24.0")
```

The module includes Gradle metadata, the POM, sources and checksums. For fixed builds, use this branch's full commit ID in place of `maven` at the end of the repository URL.

## License

Mubify Liquid Glass is available under the [MIT License](LICENSE). Include the copyright and permission notice when redistributing the library. Third-party dependencies retain their own licenses.


## 0.22.0

Use `implementation("studio.mubilabs:liquidglass:0.22.0")`. The new demo is linked from the [public playground](https://glass.mubilabs.com/).

## 0.23.0 — Optical Engine 2.0

Use `implementation("studio.mubilabs:liquidglass:0.23.0")`. [Download the signed Glass Lab 0.23 demo](https://glass.mubilabs.com/downloads/MubifyGlass-Lab-0.23.apk) · [APK checksums](https://glass.mubilabs.com/downloads/SHA256SUMS).

## 0.24.0 — Stretch navigation and optical rendering

Use `implementation("studio.mubilabs:liquidglass:0.24.0")`. Hold and drag Search between Home and Profile in [Glass Lab](https://glass.mubilabs.com/downloads/MubifyGlass-Lab-0.24.apk). The shared renderer uses angle-dependent refraction, a clear-center shortcut and smaller sampling margins. See the [component guide](https://github.com/awsgen42/MubifyLiquidGlass/blob/main/docs/components.md) for details.
