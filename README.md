# Purrs for Android

A lightweight, native Android client for **Purrs**, built with **Kotlin**, **Jetpack Compose**, and **Material 3** for smooth, responsive messaging against a self-hosted real-time backend.

## Features

- **Client-Side E2E Auth & Encryption:** SHA-256 secret code gate with session-scoped key derivation (PBKDF2-HMAC-SHA256) and AES-GCM-256 encryption/decryption for messages, replies, and media attachments.
- **Minimalist Material 3 Theme:** Flat surfaces (`#F7F6F3` / `#181817`), hairline `1dp` borders, 4 accent palettes (Slate, Sage, Rose, Lavender), Light/Dark mode, and Cozy/Compact spacing options with zero heavy gradients or drop shadows.
- **Real-Time Messaging & Optimistic UI:** Messages, stickers, photos, voice notes, and reactions appear immediately on tap and reconcile with a Socket.IO v4 backend (typing indicators, seen receipts, presence updates, reactions, edits, unsends, and purr shake).
- **Media3 ExoPlayer Voice Notes:** Native `MediaRecorder` (AAC `audio/mp4`, max 20s) paired with ExoPlayer playback, interactive tap/drag waveform scrubbing, and local decrypted caching.
- **Encrypted Media & 512px WebP Pipeline:** Custom Coil `Fetcher` and `Keyer` for decrypting AES-GCM object-storage images and custom stickers (including animated WebP/GIF). Selected media is EXIF-rotated and resized to a max of `512×512` WebP client-side before encryption and upload.

## Cloud Build (No Android Studio Required)

Push to `main`—or trigger the **Build Android APK** workflow manually via **Actions → Build Android APK → Run workflow**. GitHub Actions compiles `app-debug.apk` using **JDK 17** and **Gradle** (`./gradlew assembleDebug`) and publishes it as a downloadable `purrs-debug-apk` artifact.
