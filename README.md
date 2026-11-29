# HotCorners

Mouse and trackpad corner shortcuts for Android tablets. Move the pointer to a corner, pause, and run an action.
Xiaomi HyperOS does not support hot corners yet - whereas stock Android does, now you have a solution.

- Assign each corner: Recent apps, Home, Back, Notifications, Quick settings, Screenshot, Lock screen, Power menu, or an app.
- Adjust dwell delay and corner size.
- Practice safely and pause from Quick Settings.
- Native dark interface with 33 languages.
- Works offline. No ads, analytics, or screen-content reading. [Privacy notice](PRIVACY.md).

![HotCorners](screenshots/hotcorners.png)

## Setup

Install the APK, open HotCorners, and enable its accessibility service. Connect a mouse or trackpad, then select a corner to assign an action. Top-left defaults to Recent apps.

Android 8+. Screenshot and Lock screen require Android 9+. Corners use small input areas on the primary display; reduce their size or pause when needed.

## Build

Requires Python 3, JDK 17, Android SDK 36, and build tools 36.0.0. Set `JAVA_HOME` and `ANDROID_HOME`.

```sh
python3 tools/generate-locales.py
./gradlew :app:assembleDebug
```

APK: `app/build/outputs/apk/debug/app-debug.apk`.

For a signed APK and AAB in `dist/`:

```sh
python3 tools/build-release.py
```

The release helper creates a signing key in `.local/`. Back up that directory to preserve future updates.
