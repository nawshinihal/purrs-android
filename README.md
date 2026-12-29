# Purrs Android

Lightweight native Android client for Purrs built with **Kotlin**, **Jetpack Compose**, and **Material 3**, connecting directly to `https://2chonk.up.railway.app`.

## Features
- **Exact Purrs E2E Auth & Crypto**: SHA-256 secret code gate + T/H initial flow, PBKDF2-HMAC-SHA256 (`100,000` iterations, `notes-e2ee:<roomHash>`) key derivation, and AES-GCM-256 encryption/decryption for messages, replies, and R2 media.
- **Minimalist Purrs Theme**: Flat `#F7F6F3` / `#181817` surfaces, hairline `1dp` borders, 4 Purrs accent palettes (`Slate`, `Sage`, `Rose`, `Lavender`), Light/Dark mode, and Cozy/Compact spacing with zero heavy gradients or shadows.
- **Real-Time Socket.IO + Optimistic UI**: Messages, stickers, photos, voice notes, and reactions appear immediately on tap and reconcile seamlessly with Socket.IO v4 (`typing`, `seen`, `presence_update`, `reaction_update`, `edit_message`, `unsend_message`, `purr_shake`).
- **Media3 ExoPlayer Voice Notes**: Native `MediaRecorder` (AAC `audio/mp4`, max 20s) + ExoPlayer playback with interactive tap/drag waveform scrubbing and local decrypted caching.
- **Coil Encrypted Media + 512px WebP Pipeline**: Custom Coil `Fetcher`/`Keyer` for AES-GCM R2 images and custom stickers (including animated WebP/GIF). Picked images/stickers are EXIF-rotated and resized to max `512x512` WebP **before** encrypting and uploading to `/api/media/upload`.

## Cloud Build (No Android Studio Needed)
Push this repository to GitHub (or run the **Build Android APK** workflow manually via **Actions -> Build Android APK -> Run workflow**).
GitHub Actions builds `app-debug.apk` using JDK 17 + Gradle (`./gradlew assembleDebug`) and uploads it as the downloadable `purrs-debug-apk` artifact.
