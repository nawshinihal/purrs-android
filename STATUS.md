# Purrs Status

Last updated: `2027-01-02`  
Repository: `purrs-android` (Android app at root + Node/Express/Socket.IO/Postgres/R2 backend in `/2chonk/`)  
Branch: `main` (clean working tree, synced with `origin/main`)

## 1. Versions & Latest Commits

| Component | Version | Latest Commit | Notes |
| --- | --- | --- | --- |
| `purrs-android` | `1.0.60` (`versionCode` / `MIN_CODE` = `60`) | `f87d126` (`v1.0.60: Add live debounced secret-code availability check on Create Group input`) | Configured in `app/build.gradle.kts` & `.github/workflows/build-apk.yml`. Local Gradle build could not be run in this environment (`JAVA_HOME` / `java` missing). |
| `2chonk` backend | `2.0.0` (`2chonk/package.json`) | `cca8413` (`Add feed auth, profiles, PIN reset, and user_rooms`) | `node --check 2chonk/server.js` passes. Live Railway deploy/startup logs are not available here. |

## 2. Feature Check Table

| Area | Feature | Status | Details |
| --- | --- | --- | --- |
| Core Chat | 1-on-1 encrypted messaging, typing, seen, reactions, edit/unsend, replies, pins | Unverified at runtime | Implemented in `PurrsViewModel.kt`, `PurrsApiClient.kt`, `PurrsSocketClient.kt`, `2chonk/server.js`. |
| Rooms | Left Room Switcher drawer, active room no-op tap, copy room code | Implemented (static) | `RoomSwitcherDrawer.kt` + `SessionStore.kt`. |
| Rooms | Per-room unread counts & numeric badges (`1`, `2`, `9+`) | Implemented (static) | Added in `ac47792` (`v1.0.59`), persisted in `SharedPreferences` (`room_unread_counts_v1`). |
| Groups | Group Admin Controls (`admin_id`, add/remove member, delete group, `isAdmin`) | Implemented (static) | Backend `94387d3`, Android `59f82d5` (`v1.0.58`). |
| Rooms | Duplicate secret-code live check (`GET /api/rooms/check?code=...`) | Implemented (static) | Backend `0160992`, Android `f87d126` (`v1.0.60`), debounced 400ms on `CreateGroupDialog` only. |
| Rooms | 48h empty 1-on-1 room auto-cleanup | Backend only | Implemented in `3803b53` (`cleanupEmptyOneOnOneRooms`, startup + 6h interval). |
| Rooms | `POST /api/rooms/create`, `GET /api/rooms/mine`, `POST /api/rooms/leave` | Backend only (unwired in Android) | Zero references in `app/src/`. |
| Global Feed | `GET/POST /feed`, react, preset comments, report, delete + Socket.IO broadcasts | Backend only (unwired in Android) | Implemented in `043877e`; zero references in `app/src/`. |
| Feed Auth | `@handle` + 6-digit PIN + phone recovery, sessions, rate limit (5/15m), `user_rooms` | Backend only (unwired in Android) | Implemented in `cca8413`; Android sends no profile auth token. |
| Media & Storage | Direct-to-R2 presigned uploads, auto-save toggles, storage quota readout, expiry cards | Implemented (static) | Backend + Android wired; unverified against live R2 here. |
| Mini-Games | Tic-Tac-Toe, Guess My Answer, Queens, Hangman, Tango | Implemented (static) | Unverified at runtime here. |
| Crash Reporter | `last_crash_trace` capture + copy/dismiss dialog | Implemented (static) | `CrashRecorder` in `MainActivity.kt`. |
| Updates | Rolling OTA manifest (`latest.json`) on R2 | Implemented (static) | Guards in `AppUpdater.kt`. |

## 3. Task 1 Fixes (Create Group, Join Group, Join 1-on-1 Room)

### Fixed in working tree (pending Gradle build verification before commit/push)

1. **Create Group (`createGroupRoom` + `CreateGroupDialog`)**
   - `PurrsViewModel.submitGate()` now probes existing rooms strictly with `openRoom(..., requireExisting = true, isGroup = false)` so checking a code no longer creates phantom `is_group = FALSE` rooms on the server that caused `409 Conflict` on later **Create Group** attempts.
   - `CreateGroupDialog` stays open with loading state (`"Creating..."`, disabled inputs/buttons) and inline error display until the API + Socket.IO `join_room` ack succeed; `409` responses also mark the code taken inline.
   - `displayName` is trimmed and validated against `^[\\p{L}\\p{N}_ .-]{1,32}$` (matching backend `SENDER_RE`) before submit.
   - On Socket.IO `join_room` failure/timeout, the previous active room's socket is cleanly restored without entering a broken chat screen.

2. **Join Group (`joinGroupRoom` + `JoinGroupDialog`)**
   - `JoinGroupDialog` stays open with loading state (`"Joining..."`) and inline error display until `openRoom(requireExisting = true, isGroup = true)` and Socket.IO `join_room` ack succeed.
   - `displayName` is trimmed and validated against `SENDER_RE` before submit.
   - Rejects 1-on-1 room codes entered in **Join Group** with a clear inline error (`"That code belongs to a 1-on-1 room, not a group."`), handles `404` (`RoomNotFoundException`) and `403` (`RoomBannedException`) cleanly, and restores the previous socket on failure.

3. **Join 1-on-1 Room (`GateScreen` + `submitGate` + `enterRoom`)**
   - `submitGate()` probes with `requireExisting = true, isGroup = false`; on `404` (`RoomNotFoundException`), it stops immediately on `GateScreen` with `"Room not found. Check the code."` instead of falling through to create a phantom room.
   - Both the second `openRoom(...)` call in `submitGate()` and Socket.IO `join_room` payload in `PurrsSocketClient.kt` now send `requireExisting = true`.
   - Any `openRoom` or `join_room` failure/timeout keeps the user on `GateScreen` with `gateError` and restores any previous room socket cleanly; `GateScreen` disables `"Back to chat"` while unlocking.
   - `enterRoom()` also rolls back to `GateScreen` with `gateError` if initial `openRoom` fails on an unhydrated room.

### Remaining / Unverified items

- **Task 3 (`AuthScreen` + wiring complete):** Added flat, matte `AuthScreen.kt` (Login, Register with debounced handle availability check, Reset PIN), startup `feedToken`/`feedUser` restore in `PurrsViewModel.kt`, root routing in `MainActivity.kt`, and `"Sign out"` in `SettingsDialog.kt` (clears Feed session without deleting saved room codes).
- **VerifyError fix (`ChatScreenKt`):** Removed the `= {}` default parameter on `ChatScreen.onSignOut` (`ChatScreen.kt:249`, 76 params) and the 5 unused default values on `SettingsDrawer` (`SettingsDialog.kt:170-182`, 45 params) so both composables have 0 default parameters and emit no `$default` bitmasks. Both call sites (`MainActivity.kt:90` and `ChatScreen.kt:898`) already pass all arguments explicitly.
- **Task 4 (`RoomsListScreen` synced from `GET /api/rooms/mine`):** Added flat, matte `RoomsListScreen.kt` (Inter font, 1dp hairline borders, `@handle` header + refresh/sign-out, pull-to-refresh synced rooms list with online counts & unread/lock indicators, empty state, and Create Group / Join Group / Open by Code actions). Signed-in users with no active room now land on `RoomsListScreen` instead of `GateScreen`; tapping a locally saved room opens `ChatScreen` directly, while an unsaved room on a new device prompts once for its secret code to unlock/decrypt E2EE and save locally.
- **RoomsListScreen leave/remove menu:** Added subtle `⋮` overflow button + long-press `DropdownMenu` on each room card (`"Leave group"` for groups, `"Remove chat"` for 1-on-1s) with flat confirmation dialog calling `apiClient.leaveRoom(token, roomCode)`, clearing local `saved_rooms_v1`, and refreshing `myRooms`.
- **App Settings split (`AppSettingsDialog`):** Moved app-wide settings (Account `@handle` + Sign out, Appearance, Storage & Media, App Version + Check for Updates) into `AppSettingsDialog.kt` opened from the gear icon in `RoomsListScreen` header; kept only room/group-specific settings (Search Messages, Media Gallery, Nicknames, Rooms & Groups, Room Sync & Diagnostics, Room Security) in `SettingsDrawer`.
- **RoomsListScreen action labels:** Updated the three top action buttons to `"Create Room"`, `"Create Group"`, and `"Join with Code"`, and updated the empty-state copy to `"Create a room, create a group, or join one with a code above."`
- **Navigation & wording cleanup:** Updated `GateScreen` header/back wording to `"Enter Room Code"` / `"Back"`; added `backToRoomsList()` + `"Back Home"` action in the in-room `RoomSwitcherDrawer`; removed the redundant `"Create Group"`, `"Join Group"`, and `"Join Another 1-on-1 Room"` buttons from `RoomSwitcherDrawer`.
- **Report & Block workflows (Android client):** Added `"Report"` (all rooms) and `"Block"` (1-on-1 chats) to `RoomsListScreen` overflow/long-press menu with flat reason/confirmation dialogs, `"Report Room / Group"` inside `SettingsDrawer`, and `"Blocked Users"` with `"Unblock"` in `AppSettingsDialog`, persisted in `SessionStore` (`blocked_users_v1`, `submitted_reports_v1`). Note: `2chonk/server.js` currently only has `POST /feed/:id/report` (no room/user report or block endpoints yet); `2chonk/` left untouched pending approval.
- **Group `@handle` invite & admin controls (Android client):** Upgraded `AddGroupMemberDialog` to accept and validate `@handle` via `GET /feed/users/check?handle=...` (shows inline `"User @handle not found."` if missing); replaced inline member `"Remove"` text with a flat `⋮` overflow menu (`Promote to Admin`, `Demote Admin`, `Remove member`) with 1dp hairline confirmation dialogs. Note: `2chonk/server.js` has `POST /api/groups/add-member` & `remove-member`, but no server-side `@handle` `user_rooms` auto-link or multi-admin promote/demote endpoints yet; `2chonk/` left untouched pending approval.
- **Non-humans-only ML Kit Feed (Step 3):** Added on-device ML Kit `face-detection:16.1.7` + `pose-detection:18.0.0-beta5` (`HumanContentChecker.kt`), flat matte `PetFeedScreen.kt` (titled `"Feed"`, broad non-humans-only copy covering pets, tech, gadgets, writings, cars, plants, etc.; pull-to-refresh, empty state, reactions, report/delete, "+ Post" dialog with fail-closed ML Kit human blocklist before JPEG upload), and paw icon navigation from `RoomsListScreen`. Wired directly to existing `2chonk/server.js` `/feed` & `/api/media/presign` endpoints (no backend changes required).
- **`2chonk/server.js` Report/Block + Group `@handle`/multi-admin (pushed in `6b7082d`):** Added idempotent `user_reports`, `user_blocks`, and `rooms.admin_ids` migrations; `POST /api/reports`, `GET/POST /api/blocks`, `DELETE /api/blocks/:targetId` + blocked-room exclusion in `GET /api/rooms/mine`; `@handle` lookup + `user_rooms` upsert in `POST /api/groups/add-member`; and `POST /api/groups/promote-admin` + `POST /api/groups/demote-admin`.
- **Android ↔ `2chonk` backend wiring:** Wired `PurrsApiClient`, `PurrsSocketClient`, and `PurrsViewModel` to `POST /api/reports`, `GET/POST/DELETE /api/blocks`, `target_handle` on `POST /api/groups/add-member`, `POST /api/groups/promote-admin` & `demote-admin`, and `admin_ids` hydration from `openRoom` + `group_updated`.
- **Offline-First Sync Engine Step 1A (Room foundation):** Added KSP (`2.0.21-1.0.28`) + Room (`2.6.1`) dependencies and created `data/local/` (`RoomEntity`, `MessageEntity`, `OutboxMessageEntity`, `RoomDao`, `MessageDao`, `OutboxDao`, `PurrsDatabase` v1 without destructive migration, and `LocalChatStore`). UI screens untouched pending Step 1B.
- **Offline-First Sync Engine Step 1B (ViewModel + Outbox retry):** Wired `PurrsViewModel` to `LocalChatStore` (instant Room Flow hydration for offline rooms/messages, upsert on network/socket updates, UUID `clientId` outbox queueing on send, `markMessageSent`/`markMessageFailed`, and exponential-backoff retry loop 2s→4s→8s→16s→32s→60s draining automatically on reconnect).
- **ML Kit Image Labeling + OCR + cover-face exception:** Added `image-labeling:17.0.9` and `text-recognition:16.0.1` to `app/build.gradle.kts`, upgraded `HumanContentChecker.kt` (`ContentCheckResult` with `suggestedTags`, `extractedText`, and `coverFaceOverride` for small <18% printed faces in book/poster/screen/OCR context), and added flat `#tag` chips + OCR `Detected text` append + cover-face note in `PetFeedScreen.kt`.
- **Local build blocker:** `./gradlew assembleDebug` cannot run in this environment because `JAVA_HOME` / `java` and Android SDK are not installed here.
- **Missing live logs:** Railway startup/request logs for `2chonk` (`cca8413`) and device logcat are still needed to verify live runtime behavior end-to-end.
