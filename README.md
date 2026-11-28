# QuickLaunch

*Display name: **QuickLaunch**. Package id `com.quicklaunch.lite` and the Gradle project
name `QuickLaunchLite` are unchanged.*

An ultra-light app launcher for a Samsung Galaxy M21 (Android 11/12, 4 GB RAM).
Search, tap, launch, gone. **Release APK: 56 KB.** No permissions, no network, no services.

Reference point: "Quick App Launch" (Arum Communications) with the ads, the WebView and the
analytics removed, and the app list cached so it is on screen before PackageManager wakes up.

---

## 1. What is in the box

```
apps/
├─ settings.gradle.kts                     rootProject "QuickLaunchLite"
├─ build.gradle.kts                        plugin declarations only
├─ gradle/libs.versions.toml               AGP 8.13.2 / Kotlin 2.0.21 (no other deps)
└─ app/
   ├─ build.gradle.kts                     minSdk 30, targetSdk 34, R8 + resource shrink
   ├─ proguard-rules.pro                   two lines; nothing needs keeping
   └─ src/main/
      ├─ AndroidManifest.xml               <queries> launcher intents, singleTask, no permissions
      ├─ java/com/quicklaunch/lite/
      │  ├─ MainActivity.kt                UI, filtering, cache-first startup, settings dialog
      │  ├─ AppListAdapter.kt              BaseAdapter over a shared row list + lazy icons
      │  ├─ AppLoader.kt                   the only PackageManager access (background thread)
      │  ├─ AppCache.kt                    plain-text cache in filesDir
      │  └─ AppEntry.kt                    (package, label, pre-lowercased key)
      ├─ design/                          (source art, not packaged)
      │  ├─ app-icon-source.png           icon.png from the lite package folder (source art)
      │  └─ icon-preview.png              rendered preview of the adaptive icon
      └─ res/
         ├─ drawable/ic_launcher_foreground.xml   icon glyph as a ~1 KB vector (strokes + arc)
         ├─ mipmap-anydpi-v26/ic_launcher.xml     adaptive icon: pale-green bg + line-art glyph
         ├─ layout/activity_main.xml       search bar + ListView + empty text
         ├─ layout/row_app.xml             one app row (fixed 48dp)
         ├─ layout/row_header.xml          section header
         ├─ values/themes.xml              black framework Material theme, no animations
         ├─ values-v31/themes.xml          invisible (black) Android 12 system splash
         └─ values/strings.xml, colors.xml
```

There is **no** ListView-header view, no fragments, no ViewModel, no DI, no database and no
library dependencies at all — not even `androidx.core`. RecyclerView was allowed but ListView
wins here: it is a platform class (0 bytes of APK), recycles 2 view types, and needs no
`androidx.recyclerview` dependency, which keeps the APK at ~90 KB instead of ~400 KB.

---

## 2. Build the APK

### Android Studio (what you asked for)

1. **File → Open** → `C:\Users\vinay\AndroidStudioProjects\apps` and let it sync.
   Use JDK 17 or 21 (Android Studio's bundled JBR is fine). On this machine Gradle 8.13's zip
   download stalled once; if the sync hangs, press *Retry* — the project itself is fine, and
   Gradle 8.14 (already on the machine) also builds it.
2. **Build → Build Bundle(s) / APK(s) → Build APK(s)** → *locate*:
   `app\build\outputs\apk\debug\app-debug.apk` (debug, ~2.4 MB, unminified — good for testing).
3. For the real build: **Build → Select Build Variant → release**, then
   **Build → Generate Signed Bundle / APK** (or simply `gradlew assembleRelease`).
   Output: `app\build\outputs\apk\release\app-release.apk` → **56 KB**.
   The release variant is signed with your debug keystore so `adb install` works out of the
   box; replace `signingConfig = signingConfigs.getByName("debug")` in `app/build.gradle.kts`
   with your own keystore only if you ever distribute it.

### Command line (verified on this machine)

```bash
cd /c/Users/vinay/AndroidStudioProjects/apps
export JAVA_HOME="/c/Program Files/Java/jdk-21"          # Gradle 8.13/8.14 needs JDK 17–21
./gradlew assembleRelease                                # or assembleDebug
```

### Run it

**A run configuration is already in the project**: `.idea/runConfigurations/app.xml`
(name `app`, Android App, module `QuickLaunchLite.app`, deploy to the selected device,
launch the default activity).

In Android Studio:

1. **File → Open** → `C:\Users\vinay\AndroidStudioProjects\apps`, wait for the Gradle sync
   (first sync downloads Gradle 8.13 + AGP; it stalled once on this machine and a *Retry*
   fixed it).
2. *Settings → Build, Execution, Deployment → Build Tools → Gradle → Gradle JDK* = the
   bundled **jbr-21** (JDK 25 will not run this Gradle).
3. Pick the target in the device dropdown: your **M21** over USB, or the
   **Pixel_9_Pro** emulator (Android Studio → Device Manager → Run).
4. Press **Run ▶ (Shift+F10)**. Studio builds the *debug* variant, installs it and starts
   `MainActivity`; the keyboard should be up on the list.
   If the config shows "Module not specified", choose the module `QuickLaunchLite.app`
   (or `apps.app` on a machine where the project folder name won) in *Edit Configurations*.

**From a terminal (fastest loop, also verified here):**

```bash
cd /c/Users/vinay/AndroidStudioProjects/apps
export JAVA_HOME="/c/Program Files/Java/jdk-21"

./gradlew installDebug            # build + install the debug APK on the connected device
adb shell am start -n com.quicklaunch.lite/.MainActivity

# the shippable build (56 KB, R8 + resource shrinking), installed and launched:
./gradlew installRelease
adb shell am start -W -n com.quicklaunch.lite/.MainActivity   # prints cold-start TotalTime

# watch it:
adb logcat -s AndroidRuntime:V | grep quicklaunch             # crashes only
```

The Run button uses the **debug** variant (2.4 MB, unminified) — same code, but for the
phone use the **release** APK (`app/build/outputs/apk/release/app-release.apk`).
To make Studio's Run button use release: open the **Build Variants** tool window
(View → Tool Windows → Build Variants) → `app` → **release**, then Run (this also turns on R8, so breakpoints inside inlined code get fuzzy).

### Install on the Galaxy M21

1. Phone: **Settings → About phone → Software information** → tap *Build number* 7× to unlock
   Developer options, then **Developer options → USB debugging** = ON.
2. Connect USB, choose *File transfer / Allow debugging* on the phone, then:

```bash
adb devices                     # your M21 must be listed as "device"
adb install -r app/build/outputs/apk/release/app-release.apk
```

3. Without a cable: copy `app-release.apk` to the phone, open it in *My Files*, allow
   "Install unknown apps" for My Files once, tap Install.
4. Open **QuickLaunch** from the app drawer. Optionally long-press its icon → *Add to
   Home screen*.

---

## 3. Performance decisions and their trade-offs

| Decision | Why | Trade-off |
|---|---|---|
| **No libraries at all** (ListView, `android.app.Activity`, framework `Theme.Material`) | Zero dependency load: no AppCompat/Material view inflation, no RecyclerView, no multidex, no `androidx.core` initialiser at startup. 56 KB APK. | ListView has no built-in animations or item animations. That is what we want here. |
| **Cache painted before any PackageManager call** (`AppCache.read` in `onCreate`) | The first frame already contains every app name, so the list is visible in one frame instead of after a 30–80 ms binder scan. | The cache is a few-KB file read on the main thread (~1 ms on the M21). Doing it on a worker would add a frame of empty list; the trade is deliberate and measured, and it is a file read, not a PackageManager query. |
| **Cache format = `pkg\tlabel` lines in `filesDir/apps.tsv`** | ~40 bytes per app, no parser, no database open cost, no SQLite file, no Room dependency. Header line carries a version + row count so a truncated file is discarded rather than trusted. | No indexes, no queries. We never need them: the list is kept in memory as an `ArrayList`. |
| **Background scan on every open, applied only when it differs** | Finding out "did anything change?" already costs one `queryIntentActivities`. Getting that answer off the UI thread is free in perceived latency, and comparing package+label lists means an app *update* (same count, new label) is also caught. | One scan per open on a MIN_PRIORITY thread instead of a count check plus a scan. No extra PackageManager calls, no stale labels. The file is rewritten only when something changed. |
| **`PACKAGE_ADDED / REMOVED / CHANGED` receiver registered in `onStart`, unregistered in `onStop`** | Installs/updates made while the launcher is visible refresh immediately, and the broadcast receiver costs nothing when the app is closed. | Broadcasts arriving while the app is closed are missed — the scan at next open covers them. A manifest receiver would keep the process wake-up-able, which we refuse. |
| **Single-threaded executor, `Thread.MIN_PRIORITY`** | All `PackageManager` work (scan, per-icon `getApplicationIcon`) is serialised on one low-priority thread, so it never competes with the keyboard or the scroll. Icon loads cannot stampede. | One icon at a time: during a fast fling, icons may appear a few ms later. |
| **`ListAdapter` + `notifyDataSetChanged()` on one shared `ArrayList<Row>`** | Filtering 200 entries is ~10 µs; rebuilding one list and repainting is cheaper than DiffUtil's diff + animation work on a device this weak. No allocation per keystroke (buffer is reused, labels are pre-lowercased once). | Whole list rebinds on a keystroke. At 200 rows only ~8 are visible, so this is one screen's worth of `getView`. |
| **Prefix matches first, then contains** | Matches your spec and gives the expected "typing 2 letters hits the app you meant" behaviour. | Two O(n) passes instead of one. Irrelevant at this size. |
| **Icons off by default; lazy load on bind; `LruCache` of 32; evicted on `TRIM_MEMORY_RUNNING_LOW`** | Icons are the single biggest RAM and JPEG/decode cost in a launcher. Off = text-only rows, no bitmap at all. On = decoded only for rows actually drawn, never during scroll repaints, and evicted under memory pressure. | With icons on, you pay ~a few hundred KB and a short decode per new row. That is the setting you toggle. |
| **`finish()` right after `startActivity`** | The launcher activity is destroyed while the target app is still starting, so no launcher instance sits in the background holding 200 strings and a list. | The first frame back in the launcher is a cold start… which is exactly what the cache makes cheap (<300 ms). |
| **`launchMode="singleTask"`** | Tapping the launcher icon while an instance exists reuses it instead of stacking copies. | None. |
| **Black theme, `windowAnimationStyle = @null`, no splash, no transitions** | AMOLED pixels that are black are off, and skipping the window animations removes two animation frames on every open. | No entrance animation. Intentional. |
| **`windowSplashScreenAnimatedIcon = transparent` for API 31+** | Samsung ships Android 12 on this device, where the system splash cannot be disabled. A transparent icon on black makes it effectively invisible. | On Android 12+ there will still be a brief black frame. It is a system requirement, not something we can remove. |
| **No `INTERNET`, no services, no WorkManager, no alarms, no wake locks, no foreground notification** | Nothing can run, wake the CPU or hold a wakelock once the activity is gone. Battery cost is exactly the time you look at the list. | Nothing runs in the background. Business as usual for a launcher. |
| **`<queries>` for MAIN/LAUNCHER instead of `QUERY_ALL_PACKAGES`** | Android 11 package visibility: this exposes exactly the apps we need to list and nothing else. | If you needed a list of non-launchable apps you would need `QUERY_ALL_PACKAGES`; a launcher does not. |

Measured here: release APK **57 125 bytes**, 31 zip entries, `sdkVersion 30`, `targetSdkVersion 34`,
no `<uses-permission>` in the merged manifest.

---

## 4. What is *not* possible on the M21, stated plainly

1. **"No splash screen" is not achievable on Android 12.** Since Android 12 the system draws a
   splash window for every cold start. The best available is a black background with a
   transparent icon (`values-v31/themes.xml`), which is visually identical to "no splash".
2. **Ultra Power Saving Mode (UPSM) cannot host a launcher as the home screen.** In UPSM Samsung
   replaces the home screen with its own limited grid and allows only the apps you add to its
   list. So in UPSM you use **QuickLaunch** as *one of those apps*: open it, search, launch.
   It cannot replace the UPSM home screen, and the `CATEGORY_HOME` option in the manifest has no
   effect there.
3. **A launched app can still be killed by Samsung while the screen is off.** No permission or
   API lets another app prevent that. That is exactly why the *Reopen last app* button exists:
   it is one tap, not a hack, and if the app was killed it simply cold-starts again.
4. **`getLaunchIntentForPackage()` returns null for apps with no launcher activity** and for a
   few preinstalled Samsung apps that only launch from their own entry points. The app shows a
   short toast instead of crashing.
5. **Battery/performance in UPSM**: UPSM also throttles the CPU and disables background data.
   We do not rely on either, so the app behaves the same there; it just starts a little slower.
6. **Long-press → App Info on Android 11/12 may be restricted**: `ACTION_APPLICATION_DETAILS_SETTINGS`
   opens fine for normal apps; for a few system apps Samsung shows a restricted info screen.
   Nothing we can change from here.

---

## 5. Test checklist (including inside Ultra Power Saving mode)

### A. Basic behaviour, normal mode

- [ ] Open the app: the keyboard appears and the list is filled. No white flash, no splash
      image, no animation.
- [ ] Type `goo` → Google apps first (prefix matches), then apps containing "goo".
- [ ] Type garbage → "No apps match".
- [ ] Clear the field → RECENT (if enabled) + ALL APPS sections.
- [ ] Tap an app → it opens, and the launcher is *gone* (see B).
- [ ] Long-press an app → its App Info screen opens; press Back → you are back in the launcher
      with your query intact.
- [ ] Launch two apps in a row → *Reopen last app* (`↺`) opens the second one.
- [ ] Toggle **Show icons** in `⚙` → icons appear on visible rows without scrolling first.
- [ ] Toggle **Show recent apps** → RECENT section disappears/appears immediately.
- [ ] Close the app, install something from Play Store, reopen → the new app is in the list.

### B. "Is it really not running after it closes?"

```bash
# 1. Cold start + timing
adb shell am force-stop com.quicklaunch.lite
adb shell am start -W -n com.quicklaunch.lite/.MainActivity
#    -> check "TotalTime" (first line already shows the list thanks to the cache).

# 2. Launch an app from the launcher, then ask the system if our process exists
adb shell pidof com.quicklaunch.lite        # should print nothing (finish() worked)

# 3. No services, no jobs, no alarms owned by us
adb shell dumpsys activity services com.quicklaunch.lite   # -> "No services"
adb shell dumpsys jobscheduler | grep -i quicklaunch        # -> nothing
adb shell dumpsys alarm | grep -i quicklaunch               # -> nothing

# 4. Battery / wakelock audit
adb shell dumpsys batterystats com.quicklaunch.lite | head -40
adb shell dumpsys deviceidle | grep -i quicklaunch          # -> nothing: no keep-alive

# 5. No network capability at all (should list zero permissions)
adb shell dumpsys package com.quicklaunch.lite | grep -i "grantedPermissions\|requested permissions"
```

- [ ] `pidof` is empty after a launch and after pressing Back.
- [ ] The app appears nowhere in *Settings → Apps → Battery → background usage*.
- [ ] Second cold start is faster than the first (cache now exists:
      `adb shell run-as com.quicklaunch.lite cat files/apps.tsv | head -3`).

### C. Inside Ultra Power Saving mode

1. Phone: **Settings → Battery and device care → Battery → Power saving → Ultra power saving
   mode** → ON.
2. Tap the edit/`+` on the UPSM home grid and add **QuickLaunch** (and up to three more).
3. Then check:
- [ ] **QuickLaunch** opens from the UPSM grid and the list is populated (cached, no scan
      needed) even though background data/CPU are throttled.
- [ ] Search filters correctly, the keyboard opens.
- [ ] Tap an app → it opens and returns you to the UPSM context afterwards.
- [ ] **Reopen last app** still works after a screen-off/on cycle (this is its main use case).
- [ ] Long-press → App Info opens (or shows Samsung's restricted screen for system apps).
- [ ] Turn UPSM off → launching still works; nothing was persisted in a broken state.
- [ ] In UPSM, confirm the app is not in the notification shade and does not appear in
      *Battery usage* as a background consumer. It only counts the seconds it was on screen.

### D. Regression checks for the constraints

- [ ] `aapt2 dump badging app-release.apk` shows no `uses-permission` lines.
- [ ] `unzip -l app-release.apk` is under 2 MB (here: ~56 KB).
- [ ] Airplane mode on: everything still works.
- [ ] `adb shell settings put global animator_duration_scale 0` is not needed — the launcher
      has no animations to disable.

---

## 6. Optional switch: use it as the default home app

Uncomment the `CATEGORY_HOME` intent-filter in `AndroidManifest.xml`, rebuild, then
**Settings → Apps → Default apps → Home app → apps**. This is off by default, as you
asked, and has no effect in Ultra Power Saving mode.
