# Run And Simulate

## Windows Setup

1. Install Flutter SDK for Windows and add `flutter\bin` to `PATH`.
2. Install Android Studio.
3. In Android Studio, install:
   - Android SDK Platform Tools
   - Android SDK Command-line Tools
   - CMake
   - NDK
4. Accept Android licenses with `flutter doctor --android-licenses`.
5. Verify the toolchain with `flutter doctor`.
6. Connect a physical Android phone and enable Developer Options and USB debugging.

## Project Bootstrap

From the repo root:

```powershell
flutter pub get
flutter devices
```

If `flutter` is not recognized, your SDK is either not installed or not on `PATH`.

## Run Targets

### Desktop Simulator

This repo now includes a desktop mock mode. On Windows, macOS, or Linux the app will:

- expose a mock pair of Even G1 glasses
- simulate BLE acknowledgements for text, BMP, notification, and heartbeat flows
- provide a `Simulate Even AI` action on the home screen

Run it with:

```powershell
flutter run -d windows
```

Use this for UI flow validation only. It does not validate real Bluetooth, microphone capture, dual-leg BLE timing, or device firmware behavior.

### Android Device

Run on a physical Android phone with:

```powershell
flutter run -d <android-device-id>
```

The app should request BLE and location permissions during scan.

For Even AI voice on Android, the current implementation uses injected PCM audio with Android speech recognition on Android 13+ devices. The app will also request microphone permission because the speech APIs require it.

### Android Emulator

An emulator can be used for basic Android UI validation, but it is not a substitute for BLE hardware testing with the glasses.

On this machine, emulator creation is currently blocked by available disk space on `C:`. Creating a usable AVD typically needs several more GB free than are currently available.

### iPhone

Use a Mac for iOS builds:

```bash
flutter pub get
cd ios
pod install
cd ..
flutter run -d <iphone-device-id>
```

## Android Feature Readiness

### Works or is likely to work on a real Android phone

- BLE scanning and connection to paired glasses
- text sending flow
- BMP sending flow
- notification payload sending
- Even AI speech bridge on Android 13+ using injected PCM into `SpeechRecognizer`

### Not complete on Android in this repo

- Speech recognition depends on device support for Android's recognizer with external audio input
- The Android voice path has not been validated on a physical Android device in this environment yet
- Android versions earlier than 13 do not support the injected audio path used by this implementation

## iOS Feature Readiness

The iOS side includes BLE wiring plus speech recognition handling, so the full Even AI flow appears to be iOS-first in this repo.

## Recommended Validation Order

1. Run desktop simulator mode and verify the UI flows.
2. Run on a physical Android phone and test scan, connect, text, BMP, and notifications.
3. Use iPhone hardware if you need to validate the full Even AI speech path.