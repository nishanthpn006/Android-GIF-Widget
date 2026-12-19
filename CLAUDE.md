# CLAUDE.md

Android Home screen widget that shows a photo or an animated GIF. Native Kotlin, framework APIs only.
Overview, features and the user-facing build steps are in README.md: don't repeat them here.

## Architecture (one line each)
- `FrameRenderer.kt`: GIF → PNG frames (Glide `gifdecoder`), timing plan, crop/fit, baked rounded corners.
- `WidgetUpdater.kt`: single-thread executor; `updateNow()` re-renders only when the signature
  `sourceVersion|WxH|fill|radius` changes; builds `ViewFlipper` RemoteViews from frame URIs.
- `FrameProvider.kt`: exported read-only provider; paths are `<widgetId>/<randomToken>/<frame>.png`.
- `WidgetStore.kt`: SharedPreferences + files under `filesDir/sources` and `filesDir/frames`.
- `PhotosApp.kt`: widget tap target (image shown) = the gallery's own launch intent, browse only, no trampoline.
  The user requires that a tap NEVER changes the image. An empty/error widget tap opens QuickPick to add one.
- `QuickPickActivity.kt`: "change photo or GIF" (app-icon shortcut `CHANGE_MEDIA`, MainActivity "Replace", empty widget). ACTION_PICK aimed at the Photos/Gallery app
  (user default → `PREFERRED_GALLERIES` → only handler → system chooser), else PICK_IMAGES, else GET_CONTENT.
  Missing read grant → asks READ_MEDIA_IMAGES / READ_EXTERNAL_STORAGE once, then re-reads the same URI.
- `MainActivity.kt` / `MediaPreview.kt`: home screen with animated preview + GIF/PHOTO badge; shared preview decoding.
- `ConfigActivity.kt`: settings (picker, fill/fit, corners, remove). Opened on placement, from MainActivity, and
  from the app-icon shortcut (`res/xml/shortcuts.xml`).

## Hard constraints (don't "fix" these)
- RemoteViews can't animate an ImageView. Animation = `ViewFlipper` children, flipped by the **launcher**.
  Never push frames from the app with a timer or service.
- RemoteViews has no long-click and the launcher owns long-press on widgets: settings live in the app and its shortcut.
- Changing media uses ACTION_PICK so the user's own Photos app is the picker. Keep the
  SecurityException → permission → retry path: some galleries return media URIs without a read grant.
- "Long-press the widget to change it" is impossible (no long-click in RemoteViews). Substitutes: app-icon shortcut
  "Change photo or GIF", and ConfigActivity auto-opens the picker when started by the launcher (place/reconfigure).
- `<queries>` in the manifest is required for Android 11+ to see gallery apps; keep it in step with `PREFERRED_GALLERIES`.
- In-app previews: use FIT_CENTER, not FIT_XY (FIT_XY draws an AnimatedImageDrawable unscaled).
- UI: framework Views only. Colors in `values/colors.xml` + `values-night/colors.xml`; no theme colors hard-coded in layouts (the white badge text is intentional).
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
