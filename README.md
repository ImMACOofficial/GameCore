# GameCore

A console-style Android game launcher with optional modules. Phase 1 test build.

## In this build
Launcher (can be the Home app), game library, weekly playtime, themes, animation quality
levels with a separate speed setting, selectable game-start animations, step-by-step
first-launch setup and tour, movable and resizable game sidebar, safety screen, input
tester, and downloadable feature packs.

Feature packs are small data files kept inside the app (`packs/`). They hold no code and
nothing is installed. Each download is checked against its size and SHA-256.

## Not built yet
Font choice, rearranging home sections, saved UI profiles, signed pack list, Lite/Full
packaging. Phases 2-4: see the plan document.

## Build
GitHub Actions builds on every push to `main`. Locally: JDK 17, Android SDK 34,
Gradle 8.7, then `gradle assembleRelease`.

Targets Android 14 (API 34) for now; this moves up before public release.

## Signing
No key is stored in this repository. Set the secrets `KEYSTORE_BASE64`,
`KEYSTORE_PASSWORD` and `KEY_ALIAS` so updates install over each other.
Without them each build uses a temporary key: uninstall before installing a newer one.

## Permissions
Internet (pack downloads and the optional ping graph), usage access (optional, playtime),
display over other apps (sidebar), system settings and Do Not Disturb (optional, per game).
