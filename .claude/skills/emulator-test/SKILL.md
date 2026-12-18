---
name: emulator-test
description: Verify the widget on an Android emulator, including in containers without KVM: placing the widget, picking a GIF, proving it animates with the app killed and after a reboot. Use after changing rendering, RemoteViews, or the picker flow.
---

# Emulator test (works without /dev/kvm, slowly)

## Boot (~4 min under software emulation)
```bash
export ANDROID_HOME=/opt/android-sdk
$ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager "emulator" "system-images;android-30;default;x86_64"
echo no | $ANDROID_HOME/cmdline-tools/latest/bin/avdmanager create avd -n t30 -k "system-images;android-30;default;x86_64" -d pixel_4 --force
ANDROID_I_WANT_MY_TCG=yes nohup $ANDROID_HOME/emulator/emulator -avd t30 -no-window -no-audio -no-boot-anim \
  -accel off -gpu swiftshader_indirect -no-snapshot -memory 2048 -cores 4 >/tmp/emu.log 2>&1 &
```
Poll `adb shell getprop sys.boot_completed` until it prints 1. Without `ANDROID_I_WANT_MY_TCG=yes` the emulator refuses `-accel off`.

## Driving the UI
- `scripts/ui.sh dump` lists texts with their center points. `scripts/ui.sh tap "Text"` taps an element by text or content-desc.
- "System UI isn't responding" dialogs are normal under TCG: `ui.sh tap Wait`.
- Wait 15–40 s after each action.
- Add the widget: open the app → "Add widget to Home screen" → "ADD AUTOMATICALLY".
- **The DocumentsUI picker ignores taps on files.** Tap "List view", press TAB (keyevent 61) ×5 to focus the first
  row, press DPAD_DOWN (20) for the next row, then ENTER (66).
- Push test media to `/sdcard/Pictures` and broadcast `MEDIA_SCANNER_SCAN_FILE` for each file.
- After a reboot the launcher may open on another page: swipe to it. `adb root` + sqlite3 on
  `/data/data/com.android.launcher3/databases/launcher.db` (table `favorites`) shows where the widget is.

## Proving the animation
Use a test GIF whose frames are solid, distinct colors (Pillow script, with uneven `duration=[...]`). Take about 10
`adb exec-out screencap -p` shots and classify one pixel inside the widget to its nearest frame color. Pass = several
different frames. Repeat after `am force-stop com.gifframe.widget` (the animation must not need the app) and after `adb reboot`.

Stop the emulator with `adb emu kill`.
