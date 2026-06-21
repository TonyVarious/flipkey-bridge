# FlipKey Bridge

FlipKey Bridge turns an Android phone into a compact keyboard and media remote for a computer connected through a Flipper Zero.

The Android app connects to the Flipper over BLE serial and sends small HID packets. The Flipper app receives those packets and forwards them to the host computer as USB HID keyboard or consumer/media key events.

## Features

- Android app for selecting a paired Flipper Zero and sending keyboard input.
- On-screen controls for function keys, arrows, navigation keys, sticky modifiers, and media keys.
- Text input forwarding from Android soft keyboards.
- Flipper Zero external app that exposes a BLE serial receiver and USB HID output.
- On-device Flipper debug/status UI with BLE, USB, last-key, and self-test feedback.

## Repository layout

```text
apps/
  Local packaged APK/FAP builds. These are ignored by Git.

code/flipper-ble-hid-bridge/
  android_app/
    Kotlin Android app built with Gradle.

  flipper_app/
    Flipper Zero external app source.
```

## Requirements

### Android app

- Android Studio or Android Gradle Plugin compatible tooling.
- Android SDK 34.
- JDK compatible with Android Gradle Plugin 8.7.3.
- Android device with Bluetooth LE support.

### Flipper app

- Flipper Zero.
- Flipper firmware/SDK with BLE serial profile support.
- A Flipper app build environment such as the official firmware tree or ufbt.

## Build

### Android

From the Android project directory:

```powershell
cd code/flipper-ble-hid-bridge/android_app
.\gradlew.bat assembleDebug
```

The debug APK is generated under:

```text
code/flipper-ble-hid-bridge/android_app/app/build/outputs/apk/debug/
```

### Flipper

Build the external app from the Flipper app source directory using your Flipper build environment:

```powershell
cd code/flipper-ble-hid-bridge/flipper_app
ufbt
```

The generated `.fap` should be treated as a build artifact and is ignored by Git.

## Usage

1. Build and install the Flipper app on the Flipper Zero.
2. Open FlipKey Bridge on the Flipper.
3. Connect the Flipper Zero to the target computer over USB.
4. Pair the Android device with the Flipper in Android Bluetooth settings.
5. Install and open the Android app.
6. Select the paired Flipper device.
7. Type text or use the on-screen key controls from the Android app.

## BLE protocol

The Android and Flipper apps share a small packet protocol:

```text
0x01 CMD_KEY_DOWN
0x02 CMD_KEY_UP
0x03 CMD_KEY_PRESS
0x04 CMD_CONSUMER_DOWN
0x05 CMD_CONSUMER_UP
0x06 CMD_CONSUMER_PRESS
0x07 CMD_STRING
0x08 CMD_RELEASE_ALL
```

Keyboard packets use:

```text
[command][modifier][hid_keycode][0x00]
```

Consumer/media packets use:

```text
[command][0x00][usage_lo][usage_hi]
```

String packets use:

```text
[CMD_STRING][byte_length][utf8_bytes]
```

## Notes

- `local.properties`, Gradle caches, Android build folders, Flipper `dist/` output, `.apk`, `.fap`, and signing keys are intentionally ignored.
- Prebuilt files currently stored in `apps/` are useful locally, but they are not needed in source control. Publish release binaries through GitHub Releases instead.
- If you build from a different Flipper firmware or SDK version, keep the Android and Flipper packet definitions in sync.

