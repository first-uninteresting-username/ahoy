# Ahoy

A phone and contacts app for Android, in Material 3 Expressive with Material You colors. It replaces the built-in phone app: it rings, places and answers calls, keeps your history, and edits your contacts.

![Contact page, incoming call, call history, unknown number and favourites](docs/screenshots.png)

- Call screen with mute, hold, keypad, audio output, second call, swap and merge. Slide to answer or decline, or decline with a text you wrote yourself
- Call history grouped by day and caller, and a dialpad that finds contacts by name (T9)
- Works on Android's own contacts, so other apps and sync such as DAVx⁵ see the same ones
- Blocked numbers, plus silencing or declining callers who aren't in your contacts or hide their number
- vCard import (2.1, 3.0 and 4.0) and export
- No ads, no tracking, no network access, no Google services

Requires Android 14+.

## Install

[<img src=".github/assets/badge_obtainium.png" alt="Get it on Obtainium" height="48">](https://apps.obtainium.imranr.dev/redirect?r=obtainium://app/%7B%22id%22%3A%22io.github.first_uninteresting_username.ahoy%22%2C%22url%22%3A%22https%3A%2F%2Fgithub.com%2Ffirst-uninteresting-username%2Fahoy%22%2C%22author%22%3A%22first-uninteresting-username%22%2C%22name%22%3A%22Ahoy%22%7D)

Or add this repository's URL in [Obtainium](https://github.com/ImranR98/Obtainium), or download the APK from Releases.

If Android refuses to make Ahoy the phone app, open its App info, tap the menu in the corner, choose "Allow restricted settings", and try again.

## Good to know

- Emergency calls always use the phone app that came with your device. Android enforces this.
- Nothing is screened for 24 hours after you call an emergency number, so they can call you back.
- With GrapheneOS Contact Scopes, Ahoy only knows the contacts you share with it. Everyone else counts as "not in contacts" for screening.
- Video calls are answered as voice calls. There is no visual voicemail; hold 1 on the dialpad to call your voicemail.

## Build

```sh
devenv shell -- ./gradlew testDebugUnitTest assembleDebug
```

## License

GPL-3.0.
