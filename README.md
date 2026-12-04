# QuickLaunch

An ultra-light app launcher for Android. Open it, type a few letters, tap, and the app you
wanted is on screen. QuickLaunch then closes itself, so nothing of it stays running.

Package id: `com.quicklaunch.lite` · Release APK: **52 KB** · No permissions, no network, no
services, no background work.

---

## What it does

**Search everything.** Every app that has a launcher icon is listed. Typing filters the list
instantly: an exact name match comes first, then names that start with what you typed, then
names that merely contain it.

**The best match sits above the keyboard.** While you type, the single most likely app is
pinned in a bar directly above the keyboard, where your thumb already is. Tap the bar and it
opens. That app is not repeated in the list, so you never see or tap the same thing twice.

**Tap to open, long-press for App Info.** Tapping a row (or the pinned bar) launches the app
in its own task, exactly as if you had tapped its icon on the home screen, and QuickLaunch
finishes itself immediately. Long-pressing a row or the bar opens that app's system App Info
screen instead.

**Instant list, every time.** The app list is cached in a small text file (`apps.tsv` in the
app's private storage), so the first frame already shows every app name instead of waiting
for the system's package scan. A background scan then confirms the cache is still correct and
rewrites it only if something was installed, removed or renamed.

**Nothing left behind.** No activity, service, alarm, wakelock or receiver survives closing
it. There is no analytics, no ads and no internet permission, so the battery cost is exactly
the seconds you spend looking at the list.

The list is deliberately text-only: no app icons, no recent-apps section, no settings screen.
That is what keeps the APK at 52 KB and the rows to a single `TextView` each.

---

## What you need to build it

- **JDK 17 or 21.** Android Studio's bundled JBR (`C:\Program Files\Android\Android Studio\jbr`)
  works. Do **not** use JDK 25 — Gradle 8.13 cannot run on it and fails with a bare
  `What went wrong: 25.x.x` message.
- **Android SDK** with platform 34 (`local.properties` already points at the default
  `%LOCALAPPDATA%\Android\Sdk` on this machine).
- **A device or emulator on Android 11 (API 30) or newer**, with USB debugging enabled.

---

## Install it

### 1. Build the APK

From the project folder:

```bash
# Windows (Git Bash): point Gradle at a supported JDK if your default `java` is 25
export JAVA_HOME="/c/Program Files/Android/Android Studio/jbr"

# debug build (large, unminified, signed with the debug keystore)
./gradlew assembleDebug
# -> app/build/outputs/apk/debug/app-debug.apk

# release build (52 KB, minified and resource-shrunk, also signed with the debug keystore)
./gradlew assembleRelease
# -> app/build/outputs/apk/release/app-release.apk
```

Or open the folder in Android Studio and press **Run**.

### 2. Install over USB

```bash
adb install -r app/build/outputs/apk/release/app-release.apk
```

If the phone already has a build signed with a different keystore, adb refuses with
`INSTALL_FAILED_UPDATE_INCOMPATIBLE`. Uninstall the old one first, then install again:

```bash
adb uninstall com.quicklaunch.lite
adb install app/build/outputs/apk/release/app-release.apk
```

### 3. Make it fast (optional but recommended)

Android runs freshly installed apps on the interpreter for a while. Precompiling it makes
cold starts noticeably quicker:

```bash
adb shell cmd package compile -m speed -f com.quicklaunch.lite
```

### 4. Launch it

Tap **QuickLaunch** in your app drawer, or:

```bash
adb shell am start -n com.quicklaunch.lite/.MainActivity
```

The keyboard opens with the search field focused. Type, tap an app, done.

---

## Uninstall

```bash
adb uninstall com.quicklaunch.lite
```

It leaves nothing behind — the cache is a single file inside the app's private storage and is
deleted with the app.

---

## Notes

- Fingerprint Sensor / S Pen / edge-panel shortcuts are not used; QuickLaunch is a plain
  launcher activity you open from the app drawer or a home-screen shortcut.
- On Android 12+ the system splash screen cannot be disabled. It is configured to be black
  with a transparent icon, so you see a short black frame rather than a logo.
- The app is signed with the debug keystore for personal use. Generate your own keystore in
  `app/build.gradle.kts` before publishing it anywhere.
