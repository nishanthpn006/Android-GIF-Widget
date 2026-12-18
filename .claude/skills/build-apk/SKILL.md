---
name: build-apk
description: Set up the Android SDK if missing, build the signed release APK, and verify its signature and SDK levels. Use when asked to build, rebuild, or hand over an APK.
---

# Build the APK

1. SDK present? Run `test -d /opt/android-sdk/platforms/android-34`. If it's missing (cloud containers need dl.google.com allowed):
   ```bash
   mkdir -p /opt/android-sdk/cmdline-tools && cd /tmp && \
   curl -sSfLo clt.zip https://dl.google.com/android/repository/commandlinetools-linux-11076708_latest.zip && \
   unzip -qo clt.zip -d /opt/android-sdk/cmdline-tools && mv /opt/android-sdk/cmdline-tools/cmdline-tools /opt/android-sdk/cmdline-tools/latest
   yes | /opt/android-sdk/cmdline-tools/latest/bin/sdkmanager --licenses >/dev/null
   /opt/android-sdk/cmdline-tools/latest/bin/sdkmanager "platforms;android-34" "build-tools;34.0.0" "platform-tools" | tail -1
   ```
   Then run `echo "sdk.dir=/opt/android-sdk" > local.properties`.
2. Signing: release builds need `keystore.properties` and the keystore it names. Neither is in git. If they're missing,
   ask the user for their key. Never generate a new key for an app they already installed: a new key forces an
   uninstall and removes the widget. `assembleDebug` is the fallback.
3. Before handing over an APK, bump `versionCode` (and `versionName`) in `app/build.gradle.kts`.
4. Build: `./gradlew assembleRelease lintRelease --console=plain -q 2>&1 | grep -v "Picked up"`
5. Verify:
   ```bash
   B=/opt/android-sdk/build-tools/34.0.0
   $B/apksigner verify --print-certs app/build/outputs/apk/release/app-release.apk | grep SHA-256
   $B/aapt2 dump badging app/build/outputs/apk/release/app-release.apk | grep -E "^package|sdkVersion"
   ```
   The certificate digest must stay `8279aa40…0781` (the user's installed key).
