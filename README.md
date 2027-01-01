[English](README.md) | [한국어](README.ko.md)

# HANTER for Android

HANTER is an Android SSH/SFTP terminal workspace designed specifically for **Tailscale connections** and **tmux environments**. This source archive contains version 1.1.43 (versionCode 49).

## Features

- Saved SSH/SFTP hosts and reusable terminal snippets
- Multiple terminal tabs and SFTP tabs, opened from a two-column host chooser
- Terminal emulation with UTF-8, East Asian wide characters, emoji, 256/true
  colours, mouse reporting, text selection, clipboard and soft-key rows
- SSH password authentication, host-key pinning, key exchange and Ed25519 support
- SFTP file browsing, transfers, editing, and image/video previews
- Touch-friendly tmux controls and tmux pane-layout restoration
- Android alerts for Antigravity and Claude Code completion, input requests, and errors
- Korean and English UI

## Agent notifications

On a tmux snippet connection HANTER automatically enables `allow-passthrough` and `AGY_CLI_OSC7501=on`, then reads pane output through an auxiliary channel so raw OSC 7501 status reports also work with tmux 3.8 and earlier.

- **Antigravity CLI:** alerts only for `blocked`, `done`, and `error`, including the OSC 7501 `kind` and decoded `msg` reason when provided.
- **Claude Code:** attach [the hook helper](tools/hanter-claude-hook.py) to `PermissionRequest`, `Notification`, `PreCompact`, and `Stop`. It forwards the permission tool/command, notification message, compaction type, and final response preview as OSC 777 notifications. Replace the absolute path in `tools/claude-hooks-example.json` and merge it into `~/.claude/settings.json` or a project's `.claude/settings.json`. No separate tmux `allow-passthrough` setting is required.

Alerts use the `Agent task alerts` channel; tapping one returns to its SSH tab. Allow notifications on Android 13 or newer.

## Requirements

- JDK 17
- Android SDK with platform 37 and build-tools 37.0.0
- An Android device/emulator with API 26 or newer
- Internet access for the first dependency download (or a prepared Gradle cache)

## Build

The Gradle wrapper is included.

```shell
./gradlew assembleDebug
./gradlew assembleRelease bundleRelease
```

On Windows:

```powershell
.\gradlew.bat assembleDebug
```

Without release signing material, the release artifacts are unsigned and are
not suitable for Play Console upload.

## Release signing

Never commit a keystore or its passwords. Configure them in your user Gradle
properties or environment variables:

- `HANTER_UPLOAD_STORE_FILE`
- `HANTER_UPLOAD_STORE_PASSWORD`
- `HANTER_UPLOAD_KEY_ALIAS`
- `HANTER_UPLOAD_KEY_PASSWORD`

Keep an offline backup of the upload keystore. Losing it complicates future
updates to the Play listing.

## Tests

```shell
./gradlew testDebugUnitTest
```

Some integration tests use an external local SSH/SFTP test fixture that is not
part of this archive. The Android instrumentation UI tests require a connected
emulator or device.

## Privacy and security

- Hosts, snippets and settings are stored locally on the device.
- Passwords are encrypted with an Android Keystore-backed AES-GCM key.
- SSH host keys are pinned on first connection and changed keys are rejected.
- The app does not bundle analytics or advertising SDKs.
- The in-app privacy policy is under `app/src/main/res/raw/`.

Please do not publish real hostnames, usernames, screenshots of private
sessions, credentials, or signing material in issues or pull requests.

## Licensing

- Source code in this repository is licensed under the [Apache License 2.0](LICENSE).
- Third-party dependencies and their license notices (`AndroidX`, `Jetpack Compose`, `mwiede/jsch`, `BouncyCastle`, `eddsa`, `Markwon`, `JUnit`, `Robolectric`) are listed in [THIRD_PARTY_LICENSES.md](THIRD_PARTY_LICENSES.md).
