# GameCore

A console-style Android game launcher with optional modules. Phase 1 test build.

## In this build
Launcher (can be the Home app), game library with names, covers, categories, notes,
favourites, recents, search and sort, weekly playtime, themes, animation levels,
rotation lock, introduction, safety screen, input tester, module download/install/
disable/uninstall with a test module.

## Not built yet
Rest of Phase 1: font choice, rearranging home sections, saved UI profiles, module
pause, signed module list, Lite/Full packaging. Phases 2-4: see the plan document.

## Build
GitHub Actions builds on every push to `main`. Locally: JDK 17, Android SDK 34,
Gradle 8.7, then `gradle assembleRelease`.

Targets Android 14 (API 34) for now; this moves up before public release.

## Signing
No key is stored in this repository. Set the secrets `KEYSTORE_BASE64`,
`KEYSTORE_PASSWORD` and `KEY_ALIAS` so updates install over each other.
Without them each build uses a temporary key: uninstall before installing a newer one.

## Permissions
Internet (module downloads), usage access (optional, playtime), install and delete
requests (modules, confirmed by Android each time).
