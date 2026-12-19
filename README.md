# Android GIF Widget

A native Android Home screen widget that shows a photo **or an animated GIF** from your gallery, and keeps the GIF
animating on the Home screen. Stock Android widgets can't do this: an `ImageView` in a widget shows one still frame.

## Features
- Animated GIFs keep playing on the Home screen, with their original frame timing
- Static JPEG, PNG, WebP and HEIC images
- **Tap the widget** to open your Photos/Gallery app (OnePlus Gallery on a OnePlus 7T) normally, just to browse.
  A tap never changes the widget
- **Change the photo or GIF:** hold the GIF Frame app icon → **Change photo or GIF** (or **Replace** in the app, or
  the launcher's widget edit option where it has one). Your Photos app opens in pick mode; the choice replaces the image
- **Widget settings** (fill/fit, corners, remove): long-press the app icon → Widget settings, or open the app
- Fill (crop to the widget) or Fit (keep the whole image, transparent around it)
- Adjustable corner roundness (0–48 dp), edge to edge, no buttons or text on the widget
- Freely resizable; frames are re-rendered for the new size
- Live animated preview in the settings screen, with a GIF / PHOTO badge
- Minimal light and dark themes that follow the system setting
- Survives reboots and app updates; the original file is copied into app storage
- No background service: the launcher runs the animation, and the app can be killed

## Screenshots
| App (light) | App (dark) | Customize (light) | Customize (dark) |
|---|---|---|---|
| ![](docs/screenshots/app-home-light.png) | ![](docs/screenshots/app-home-dark.png) | ![](docs/screenshots/app-customize-light.png) | ![](docs/screenshots/app-customize-dark.png) |

| GIF on the Home screen | Photo, Fit mode, 44 dp corners |
|---|---|
| ![](docs/screenshots/widget-gif.png) | ![](docs/screenshots/widget-photo-fit.png) |

## Technology stack
- Kotlin, Android framework APIs only (no AndroidX UI libraries)
- AppWidget `RemoteViews` + `ViewFlipper`
- [Glide `gifdecoder`](https://github.com/bumptech/glide) (standalone, no Glide runtime) for frame-accurate GIF decoding
- `ImageDecoder` for still images and the preview
- Gradle 8.14 (Kotlin DSL), Android Gradle Plugin 8.7, Kotlin 2.0
- Min SDK 29 (Android 10), target SDK 34. Built for the OnePlus 7T.

## How it works
1. **Decode:** read every GIF frame with its delay and correct disposal.
2. **Render:** crop or fit each frame to the widget's real pixel size, cut the rounded corners into transparent pixels,
   and save it as a PNG. This gives the same result on Android 10–12, where RemoteViews can't clip to a rounded shape.
3. **Animate in the launcher:** the widget is a `ViewFlipper` with one child per frame. `flipInterval` is the GIF's
   shortest delay, and longer frames repeat. The launcher flips the frames itself and pauses while the screen is off.
4. **Pass frames by URI:** a read-only `ContentProvider` serves the frames. Each path holds a random 128-bit token.
   Passing bitmaps instead would exceed the 1 MB binder limit.

### Limits
- At most 100 frames per animation. Longer GIFs are sampled on an even time step, so they are less smooth.
- All frames share a ~7 MP pixel budget (~28 MB in the launcher), so a GIF with many frames looks softer.
- Animated WebP plays as a still image.
- Resizing re-renders the frames, which takes 1–2 s.

## Installation (APK)
1. Download the APK from [Releases](../../releases), or build it (see below), and copy it to the phone.
2. Open it, allow installs from that source, then tap **Install**.
3. Long-press the Home screen → **Widgets** → **GIF Frame**, and drag it onto the screen.
4. Pick a photo or GIF and tap **Save**.
5. Tap the widget: your Photos app opens, just to browse.
6. To change the image, hold the GIF Frame app icon and choose **Change photo or GIF**, then pick in Photos.
   Long-pressing the widget itself belongs to the launcher (move/resize/remove): Android widgets cannot have their
   own long-press. If the launcher's long-press menu has a widget settings/edit option, it opens the media picker.
   If the Photos app hands back a file without access to it, GIF Frame asks for photo access once. For fill/fit, corners or remove, long-press the GIF Frame app icon →
   **Widget settings**. Long-press on the widget itself belongs to the launcher (move/resize/remove): Android
   widgets cannot define their own long-press.

On OnePlus/OxygenOS: if the widget is blank after a reboot, allow GIF Frame to run in the background
(Settings → Apps → GIF Frame → Battery).

## Build
Requires JDK 17+ and the Android SDK (platform 34, build-tools 34).
```bash
echo "sdk.dir=/path/to/Android/Sdk" > local.properties
./gradlew assembleRelease      # app/build/outputs/apk/release/
./gradlew assembleDebug        # debug-signed, installable
./gradlew lintRelease
```
**Signing:** release builds are signed only if `keystore.properties` exists in the project root (it is git-ignored):
```properties
storeFile=app/your.keystore
storePassword=...
keyAlias=...
keyPassword=...
```
Create a key with `keytool -genkeypair -keystore app/your.keystore -alias your-alias -keyalg RSA -keysize 2048 -validity 10000`.
Always sign updates with the same key. A different key forces an uninstall, which removes the widget.

## Project structure
```
app/src/main/java/com/gifframe/widget/
  PhotoWidgetProvider.kt  widget lifecycle: update, resize, delete
  ConfigActivity.kt       pick/replace/remove image, fill/fit, corners, live preview
  FrameRenderer.kt        GIF decode, frame timing, crop/fit, rounded corners, PNG output
  WidgetUpdater.kt        builds the ViewFlipper RemoteViews; re-renders only on change
  FrameProvider.kt        read-only provider that serves frames to the launcher
  WidgetStore.kt          per-widget settings, copied source file, render state
  BootReceiver.kt         re-sends widgets after reboot or app update
  PhotosApp.kt            widget tap → launches the Photos/Gallery app (browse only)
  QuickPickActivity.kt    change photo/GIF → Photos app in pick mode (ACTION_PICK) → replace image, keep settings
  MainActivity.kt         home: live preview, Replace / Customize, Add widget; target of the app-icon shortcut
  MediaPreview.kt         in-app preview decoding and the GIF / PHOTO badge
app/src/main/res/         layouts, widget info XML; values/ + values-night/ hold the light and dark themes
docs/screenshots/         README images
```

## Future improvements
- Animated WebP and APNG support (frame extraction via `AnimatedImageDrawable` is not possible, so this needs a decoder)
- Responsive layouts per size on Android 12+, so resizing needs no re-render
- Slideshow mode: rotate through several photos
- Playback speed control and a pause option
- Instrumented tests for `FrameRenderer` timing and geometry
