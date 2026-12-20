# Offline Alarm

Offline-first Android alarm/timer built with Kotlin, Jetpack Compose, Material 3, DataStore, `AlarmManager`, and a foreground service.

## Build

1. Install Android SDK API 35 and JDK 17.
2. Set `ANDROID_HOME` or `ANDROID_SDK_ROOT`.
3. On aarch64 Ubuntu, install JDK 17 via `sudo apt install openjdk-17-jdk-headless` if the host does not provide Java.
4. Generate a wrapper or use an installed Gradle: `gradle wrapper --gradle-version 8.9`.
5. Run `./gradlew testDebugUnitTest` and `./gradlew assembleDebug`.

This project currently targets compile/target SDK 35 (Android 15). The runtime code uses APIs guarded for Android 14-16 and should be compiled against a newer SDK if Android 16-specific APIs or Play policies become required.

## Manual test checklist

- Grant notifications and exact alarms.
- Disable battery optimization for the app.
- Enable the timer and set a 1-minute interval.
- Lock the screen and confirm the alarm appears over the lock screen.
- Press snooze and confirm a 5-minute exact alarm is scheduled.
- Schedule the 10-second test.
- Reboot and confirm the next alarm is restored.

## GitHub Actions build

Push this project to GitHub or run the `Build Android debug APK` workflow manually from the Actions tab. Download `offline-alarm-debug/app-debug.apk` from the workflow artifact, then install it on the device:

```sh
adb install -r app-debug.apk
```

## ADB checks

```sh
adb shell dumpsys alarm | grep -A5 -B2 com.lex.offlinealarm
adb shell cmd appops set com.lex.offlinealarm SCHEDULE_EXACT_ALARM allow
adb shell dumpsys deviceidle whitelist +com.lex.offlinealarm
adb shell dumpsys deviceidle step
adb shell dumpsys deviceidle force-idle
adb shell am broadcast -a android.intent.action.BOOT_COMPLETED -p com.lex.offlinealarm
adb shell cmd appops set com.lex.offlinealarm WAKE_LOCK allow
adb shell dumpsys battery unplug
```

## OEM limits

Some firmware kills foreground services or exact alarms. Enable autostart, unrestricted battery usage, lock the app in the recent-apps view, and remove it from sleeping-app lists. Exact alarm and full-screen notification settings must be enabled manually where the manufacturer exposes them.
