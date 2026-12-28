# Shell Terminal

A minimalist system shell (`/system/bin/sh`) emulator for Android, built with Kotlin and Jetpack Compose.

## Download
Grab the ready-to-install **v1.0 APK** from the **(Releases)** page.

## Features
- Execute any available system shell commands in real time.
- One-tap **`Ctrl+C`** interrupt button (sends `SIGINT` to child processes and `ETX`).
- On-screen **`CTRL`** modifier and hardware keyboard `Ctrl + C` support.
- Quick output **`Clear`** and session **`Restart`** controls.
- Displays the current process `UID`.

## Build
Automated debug builds are also compiled via **GitHub Actions** on every push.

### Tech Stack
- Kotlin 2.0 + Coroutines
- Jetpack Compose (Material 3)
- Android SDK 24+ (targetSdk 35)
