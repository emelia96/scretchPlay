# StretchPlay

StretchPlay is an Android utility project focused on display stretching and in-game display controls.

## Project

- **Application ID:** `com.stretchplay`
- **Current version:** `1.0.2`
- **Version code:** `12`
- **Minimum Android version:** Android 10 (API 29)
- **Target SDK:** API 34

## Features

- Display-stretching controls.
- Game-specific landscape behavior.
- Overlay and crosshair-related options.
- License activation using a device-bound license key.

Some features may require elevated Android privileges or supported companion services, depending on the device and feature being used.

## Build

The project uses Gradle and Kotlin.

To build a debug APK locally:

```bash
gradle assembleDebug
```

The APK output is normally located at:

```
app/build/outputs/apk/debug/app-debug.apk
```

## Automated builds

Builds are manual. Open the **Actions** tab, select **Build APK**, then choose **Run workflow**.

Successful workflow runs publish a temporary APK artifact. For a stable download, use a GitHub Release rather than relying on an expiring Actions artifact.

## License system

StretchPlay uses a license service for requesting and activating device-bound license keys. Administrative credentials and server secrets must never be stored in this repository or inside the APK.

## Notes

- Do not publish private keys, API secrets, signing credentials, or personal device identifiers.
- This repository's source and build configuration may change between versions.
