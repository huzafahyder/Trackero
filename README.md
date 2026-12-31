# Trackero

A habit tracker for Android — fully offline, dark UI, built with Kotlin + Jetpack Compose.

**No sign-in. No account. No cloud. No ads. Your data never leaves your phone.**

## What it does

- **Today screen** — check in tasks, prayers, and steps for the day, with a progress header
- **Stats** — week/month graphs with history navigation (go back week by week), completion ring, per-habit bars, steps and mood history
- **Counters** — any task can count per day with its own unit (hours of sleep, litres of water), with its own graph in Stats
- **Per-day scheduling** — tasks only on the days they apply to, so a weekend off never breaks a streak
- **Skip a day** — a skipped day is neutral: no streak break, no completion penalty
- **GPS auto check-in** — places like university, work, or gym ask "You're near X — check in?" (offline, no Play Services); saved places are editable
- **Prayer times** — calculated on-device (Karachi method, 18°), with notifications and per-prayer time offsets; can be switched off
- **Steps** — hardware step counter, all day, even with the app closed
- **Mood** — log how the day felt, with a 7-day mood graph
- **Home-screen widget** — today's tasks, tap a row to check in; resizable
- **Per-habit reminders** — a daily notification time for any task
- **History** — browse any past day and see or edit its check-ins, steps, and mood
- **Backup & restore** — one JSON file holds everything; no account, no cloud

## Tech

- Kotlin + Jetpack Compose, Android Studio
- Fully offline — no backend, no account, no analytics
- Location via `LocationManager` (no Google Play Services)
- Prayer times computed on-device

## Fonts

The splash screen uses **Poppins** (Bold + Medium). Download them free from [Google Fonts — Poppins](https://fonts.google.com/specimen/Poppins) and place the files in `app/src/main/res/font/` as `poppins_bold.ttf` and `poppins_medium.ttf`.

## Install

Grab the APK from the [latest Release](../../releases) and install it on your phone. Or open this project in Android Studio and press **Run**.

### Get updates with Obtainium

[Obtainium](https://github.com/ImranR98/Obtainium) is a free app that watches GitHub releases and updates apps for you, store-style — no account needed. Add Trackero once and every new release shows up as an update:

[![Add to Obtainium](https://img.shields.io/badge/Obtainium-Add%20Trackero-2ea44f)](https://apps.obtainium.imranr.dev/redirect?r=obtainium://add/https://github.com/huzafahyder/Trackero)

Or in Obtainium tap **Add App** and paste: `https://github.com/huzafahyder/Trackero`

## Status

Version 1.0.8 — in daily testing on a real phone.

Built by [Huzafa Hyder](https://www.linkedin.com/in/huzafa-hyder).

## License

[MIT](LICENSE) — free to use, copy, and modify, with credit.
