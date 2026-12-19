<p align="center">
  <img src="docs/brand/logo-on-white.png" alt="PreBlock" width="420">
</p>

<p align="center"><b>Block distracting apps before they can even be installed.</b></p>

<p align="center">
  Android · Kotlin · Accessibility Service · English, Deutsch &amp; العربية · No internet permission
</p>

---

## About

PreBlock is an Android app for digital self-control. The user picks the apps they want to stay away from, and PreBlock blocks them at every step: in the Google Play Store before they can be installed, when they are opened, and on their websites in the browser.

Most app blockers either lock the whole Play Store, only work for parents managing a child's device, or act only after an app is already installed. PreBlock blocks specific apps before installation, on the user's own phone, with no account.

**Status:** in development, preparing for release on Google Play.

## Screenshots

| Home | Commitment lock | Strict mode | Settings |
| :---: | :---: | :---: | :---: |
| <img src="docs/screenshots/home.jpg" width="200" alt="Home screen with protection on and a blocked app"> | <img src="docs/screenshots/commitment-lock.jpg" width="200" alt="Commitment lock countdown"> | <img src="docs/screenshots/strict-mode.jpg" width="200" alt="Strict mode confirmation dialog"> | <img src="docs/screenshots/settings.jpg" width="200" alt="Settings sheet"> |

## Features

- **Block before install**: detects a blocked app's page or search in the Play Store and sends the user back; if a download already started, it taps the store's Cancel button.
- **Safety net**: if a blocked app gets installed anyway, PreBlock notices at once and offers to uninstall it.
- **Block on open**: shows a full-screen "blocked" page when a blocked app is opened.
- **Block on the web**: detects a blocked app's website in common browsers.
- **Flexible block list**: pick from popular apps in one tap, from the apps on the phone, or type any app's name with live suggestions as you type.
- **Commitment locks**: lock any or all apps for 1 hour to 30 days, each with its own end time. A live countdown (days, hours, minutes, seconds) shows one big timer, or a list of timers when apps end at different times. Until a lock ends, that app can't be removed and PreBlock can't be turned off or uninstalled.
- **PIN**: required to remove apps or pause protection, so a friend or family member can hold it.
- **Lock reminders**: a notification when apps are locked and when a lock ends (scheduled with `AlarmManager`, restored after a restart).
- **Animated launch screen** (Android 12+): the logo draws itself on the red splash screen using an `AnimatedVectorDrawable`.
- **Settings**: language, lock reminders, protection status, PIN, pause protection, reset statistics and app info in one sheet.
- **Self-protection**: blocks the app's own settings and uninstall pages while the lock or PIN is on.
- **Progress and stats**: animated counters for attempts stopped, apps blocked and best streak, plus a "days strong" streak on every app.
- **Tappable stats**: each stat card opens a bottom sheet you can swipe down to close: blocked apps with streaks, attempts stopped per app with a recent history, and streak medals (1 to 100 days) with progress to the next one.
- **Logo story**: tap the logo and it presses in, the stem dips, the circle draws itself, the slash strikes through from top to bottom, and a shockwave pulses out, then a motivational line appears.
- **Lock states**: a red closed lock while the commitment lock runs, a grey open lock otherwise; when a lock ends, its apps move to a "Lock finished" list.
- **Daily habit tips**: 20 practical tips on doom scrolling, phone habits and focus, one per day in an animated card, and a random one on the blocked screen.
- **Calm block screen in the Play Store**: a friendly full-screen message ("This app is on your block list") hides the blocked app instantly while the store moves away from it behind the scenes.
- **Strict mode (opt-in)**: makes PreBlock hard to switch off on impulse. It guards PreBlock's own settings, the uninstall screens, phone-care apps and the power menu's safe-mode option, and adds a policy-free device admin so the app can't be uninstalled. Turning it off needs the PIN, and is impossible while a lock is running.
- **Motivational blocked screen**: opening a blocked app shows an animated, upbeat page with a streak and a tip instead of the app.
- **Lively design**: red gradient header matching the launch screen with an animated logo (turning ring, breathing glow), colourful cards, bouncing buttons and staggered entrance animations, all drawn in code with no extra libraries.
- **Three languages**: English, German and Arabic (right-to-left), chosen from a list inside the app (per-app language via AppCompat).
- **Custom PIN pad**: PreBlock-styled PIN pop-up with dots that fill as you type and a shake on a wrong PIN.
- **Privacy-first**: no internet permission, no account, no analytics; all settings stay on the device.

## How it works

PreBlock runs an Android `AccessibilityService`, the only API that lets a regular app know which app or page is on screen. The user turns it on after a clear in-app disclosure, as Google Play policy requires.

| File | Role |
| --- | --- |
| `BlockerService.kt` | Listens to window events. Decides whether the screen shows a blocked app, a blocked Play Store page, a blocked website, or PreBlock's own settings, and blocks it (Back or Home). |
| `Match.kt` | Reads the on-screen view tree, matches app names (e.g. "Name" also matches "Name - subtitle") and website domains, including subdomains. |
| `Store.kt` | Saves the block list, the salted SHA-256 PIN hash and the lock end date in `SharedPreferences`, on the device only. |
| `MainActivity.kt` | Main screen: protection status, block list, add-app dialogs, commitment lock and PIN. |
| `BlockedActivity.kt` | Full-screen "blocked" page with the days-blocked counter. |
| `Presets.kt` | Popular apps with their package names and websites. |
| `Ui.kt` | Colour palette, drawable helpers, pill buttons and `MarkView`, the animated logo drawn on a `Canvas`. |
| `LockAlerts.kt` | Schedules the next lock-end alarm and posts the "app is unlocked" notification; a receiver re-schedules after a restart. |
| `Tips.kt` | Loads the habit tips from string resources and picks the tip of the day. |

Design decisions:

- **Back instead of Home in the Play Store and browsers**: those apps reopen on their last page, so going Home would trap the user on the block. Pressing Back steps out cleanly.
- **Block before it appears**: the search box is watched as the user types. Once the text heads to a blocked app's name and the Play Store suggests it, the box is cleared before the search is sent. Whenever a block happens, a full-screen accessibility overlay with the PreBlock logo and a short, polite message covers the screen first (for at least 1.5 seconds, so it can be read), so the blocked app's results and the page change behind it are never seen.
- **Install-button check**: a Play Store page is blocked only when it shows the blocked app together with an Install button (in 20 languages) or when the app's name is typed into search, so the store's home page stays usable.
- **No internet permission**: makes the privacy promise verifiable and keeps the Google Play Data Safety answers simple.

## Tech stack

- Kotlin, Android SDK (min API 26, target API 36)
- AccessibilityService API
- AndroidX AppCompat
- Gradle (Kotlin DSL)
- Android resources for localization (`values/`, `values-de/`, `values-ar/`) and plurals

## Build and run

1. Open the project in [Android Studio](https://developer.android.com/studio).
2. Turn on USB debugging on an Android phone and press **Run**.
3. In PreBlock, tap **Turn on protection** and turn PreBlock on in Accessibility settings.

## Brand and launch materials

- [`docs/brand/`](docs/brand): logo, app icon and Play Store feature graphic. The mark is a "p" whose round part is a no-entry sign.
- [`docs/privacy-policy.html`](docs/privacy-policy.html): privacy policy in English and Arabic.

<p align="center">
  <img src="docs/brand/feature-graphic-1024x500.png" alt="PreBlock feature graphic" width="600">
</p>

## Roadmap

- [ ] Closed testing and release on Google Play
- [ ] Scheduled blocking (for example, weekdays 9:00 to 17:00)
- [ ] PreBlock Pro subscription
- [ ] Usage statistics

---

PreBlock is not affiliated with, endorsed by or sponsored by any of the apps it can block. All app names belong to their respective owners.
