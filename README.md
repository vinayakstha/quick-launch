# QuickLaunch

A tiny app launcher for Android. Open it, type a few letters, tap the app you want.
QuickLaunch closes itself straight after, so nothing stays running.

Package: `com.quicklaunch.lite` · APK: **57 KB** · No permissions, no network.

## What it does

- Lists every installed app. Typing filters the list instantly.
- The best match is pinned in a bar right above the keyboard. Tap it to open.
- That app is not repeated in the list, so you never see it twice.
- Tap a row to open the app. Long-press a row for its App Info.
- The app list is cached, so the list is on screen immediately on every start.
- Text only: no icons, no recent apps, no settings screen.

## Install

Download the APK from the latest GitHub release:

**[QuickLaunch.apk](https://github.com/vinayakstha/quick-launch/releases/latest/download/QuickLaunch.apk)**

Then either:

- **On the phone:** open the downloaded file and tap Install (allow "install unknown apps"
  if Android asks).
- **Over USB** with the phone attached:

```bash
adb install -r QuickLaunch.apk
```

If adb says `INSTALL_FAILED_UPDATE_INCOMPATIBLE`, remove the old build first:

```bash
adb uninstall com.quicklaunch.lite
adb install QuickLaunch.apk
```

Optional, makes cold starts faster:

```bash
adb shell cmd package compile -m speed -f com.quicklaunch.lite
```

Then open **QuickLaunch** from your app drawer.
