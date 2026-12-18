# CLAUDE.md

Android Home screen widget that shows a photo or an animated GIF. Native Kotlin, framework APIs only.
Overview, features and the user-facing build steps are in README.md: don't repeat them here.

## Architecture (one line each)
- `FrameRenderer.kt`: GIF → PNG frames (Glide `gifdecoder`), timing plan, crop/fit, baked rounded corners.
- `WidgetUpdater.kt`: single-thread executor; `updateNow()` re-renders only when the signature
  `sourceVersion|WxH|fill|radius` changes; builds `ViewFlipper` RemoteViews from frame URIs.
- `FrameProvider.kt`: exported read-only provider; paths are `<widgetId>/<randomToken>/<frame>.png`.
- `WidgetStore.kt`: SharedPreferences + files under `filesDir/sources` and `filesDir/frames`.
- `QuickPickActivity.kt`: widget tap target. PICK_IMAGES photo picker (API 33, or 30–32 with SdkExtensions R ≥ 2),
  else GET_CONTENT; imports, commits and re-renders with the saved settings.
- `ConfigActivity.kt`: settings (picker, fill/fit, corners, remove). Opened on placement, from MainActivity, and
  from the app-icon shortcut (`res/xml/shortcuts.xml`).

## Hard constraints (don't "fix" these)
- RemoteViews can't animate an ImageView. Animation = `ViewFlipper` children, flipped by the **launcher**.
  Never push frames from the app with a timer or service.
- RemoteViews has no long-click and the launcher owns long-press on widgets: settings live in the app and its shortcut.
- Don't use ACTION_PICK for the tap picker: gallery apps may return media URIs without a read grant.
- Pass frames by content URI, never `setImageViewBitmap` (1 MB binder limit).
- Each new render needs a new token: ImageView ignores `setImageURI` with an unchanged URI.
- Rounded corners are baked into the PNGs (no outline clipping in RemoteViews before API 31).
- The launcher decodes every child: keep `MAX_CHILDREN` (100) and `ANIMATION_PIXEL_BUDGET` (7 MP).
- The decoder must call `nextFrame` for every frame in order, even unused ones (disposal state).
- minSdk 29. No AndroidX UI dependencies; keep the APK small.

## Commands
```bash
./gradlew assembleRelease   # needs keystore.properties (git-ignored), else unsigned
./gradlew assembleDebug
./gradlew lintRelease       # existing warnings are intentional: commit(), exported provider
```
SDK path goes in `local.properties` (git-ignored). Emulator testing: `/emulator-test` skill. Build setup: `/build-apk` skill.

## Rules
- Never commit `*.keystore`, `keystore.properties`, `local.properties`, or build output.
- Don't change the signing key: an update signed with another key forces an uninstall, which removes the user's widget.
- Bump `versionCode` for every APK handed to the user.
- Verify behavior changes on a device or emulator (animation, reboot, replace); a compile isn't enough.
- Target device: OnePlus 7T (Android 10–12, OxygenOS launcher).
