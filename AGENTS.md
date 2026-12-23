# Ahoy

Android phone and contacts app: Kotlin, Jetpack Compose, Material 3 Expressive with dynamic (Material You) color. It fills `ROLE_DIALER`, so a bug here can cost someone a call. Test call changes on an emulator (below), not only with unit tests.

## Scope

Build only what the README lists; propose anything else to the maintainer before writing it. Dependencies stay FOSS (AndroidX, Compose, kotlinx, AboutLibraries) and must work without Google services, because the app targets GrapheneOS. The app has no network permission.

AboutLibraries fails the build on any license outside `allowedLicenses` in `app/build.gradle.kts`. Bundled material that is not a Gradle dependency (icons) gets an entry in `app/aboutlibraries/libraries/`.

## Layout

- `logic/`: pure Kotlin, no Android imports, unit tested. T9 and search, call grouping, screening rules, vCard parsing.
- `data/`: system providers (contacts, call log, blocked numbers) as flows that reload on change, and preferences.
- `call/`: `AhoyInCallService` feeds `CallCenter`, which turns mutable Telecom calls into immutable snapshots for `InCallActivity` and `CallNotifications`. `AhoyScreeningService` applies the screening rules.
- `ui/`: Compose screens. Navigation keys are in `MainActivity.kt`.

## Invariants

- Screening fails open: any error, unreadable contacts, or a recent emergency call lets the call ring.
- Place calls only through `TelecomManager.placeCall`, which hands emergency calls to the preloaded dialer.
- The manifest must keep both `DIAL` filters and the `IN_CALL_SERVICE_UI` service, or Android revokes the phone role.
- Notification channels stay silent: Telecom plays the ringtone.
- Contact rows from read-only accounts (messaging apps) are shown but never edited.

## Environment

Run everything inside devenv: `devenv shell -- ./gradlew testDebugUnitTest assembleDebug lintDebug`. A change is done when all three pass with no new warnings. `buildToolsVersion` in `app/build.gradle.kts` must match `android.buildTools.version` in `devenv.nix`.

For an emulator, put a separate emulator SDK in the gitignored `devenv.local.nix`. Simulate calls with `adb emu gsm call <number>`, `accept` and `cancel`. The modem doesn't deliver a second incoming call; add an outgoing one instead.

## Releases

Bump `versionCode` and `versionName`, then push tag `v<versionName>`. `.github/workflows/release.yml` runs the unit tests, signs with the `RELEASE_*` repository secrets, and attaches the APK to a GitHub release, which Obtainium tracks.

The release keystore and its passwords are in `secrets/release.yaml`, encrypted with sops to the age key of the maintainer's machine (`.sops.yaml`). Decrypt it with `run0 sops-easy -d secrets/release.yaml`. Never commit the decrypted keystore.
