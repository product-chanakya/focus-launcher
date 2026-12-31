# Focus Home

A home launcher for Android that shows today's focus and phone time on the home screen,
pauses before apps you want to use less, holds non-VIP notifications for set digest times,
and can act as an assistant picker (Gemini, Claude, Instinct).

Version 0.1. Written but not yet compiled: the build machine it was written on could not
reach Google's Android download server, so expect a few compile errors on the first build.

## What's in version 1

- **Home:** clock, focus line for the day (long-press to change), phone time against your
  daily budget, top 3 apps today, held notification count, up to 6 pinned apps.
- **All apps:** search, tap to open, long-press to pin, set a daily limit (15, 30 or 60 min),
  make an app VIP for notifications, or add it to the assistant picker.
- **Pause screen:** shows before a watched app opens. 5 seconds normally, 15 once the app is
  past its daily limit. Shows your focus line. Logs whether you opened or turned back.
- **Insights:** today's total, unlocks, pauses, minutes by hour, top 10 apps, last 7 days.
- **Digest:** notifications from non-VIP apps and people are held and summed up at your
  digest times (default 1 PM and 7 PM). Calls, alarms, reminders and one-time codes
  always come through.
- **Assistant picker:** set Focus Home as the default digital assistant; the assist gesture
  then opens a chooser.
- **Setup:** home app, usage access, notification access, notification permission,
  battery optimisation, budget, VIP people, digest times.

Only launches from the Focus Home screens are paused. Opening an app from a notification
or recents skips the pause; that is on the later list.

## Build and install on the OnePlus Nord 2

1. Install Android Studio (Ladybug 2024.2 or newer).
2. Unzip this folder and choose File > Open, then pick the `focus-launcher` folder.
   Let Gradle sync; it downloads the Android SDK pieces it needs.
3. On the Nord 2: Settings > About device (then Version on OxygenOS 13), tap Build number 7 times, then
   Settings > Additional settings > Developer options > USB debugging on.
4. Plug the phone in, allow the debugging prompt, pick it in the device list, press Run.
5. Open Focus Home > Setup and work down the list.

Command line alternative: `./gradlew assembleDebug`, then
`adb install app/build/outputs/apk/debug/app-debug.apk`.

## OxygenOS notes

- Set Focus Home to "Don't optimise" under battery optimisation and allow background
  activity in its App info, or the digest and usage save can run late or not at all.
- If the assistant picker doesn't show under Default apps > Digital assistant app, the
  phone wants a full voice interaction service; that is the week-1 test in the plan.

## Code map

- `data/Usage.kt` rebuilds a day's screen time, opens, unlocks and hours from UsageStatsManager events.
- `data/Prefs.kt` holds all settings (DataStore).
- `data/Db.kt` Room tables: daily usage, day summary, pause log, held notifications.
- `notify/FocusNotificationListener.kt` lets VIPs through and holds the rest.
- `work/Work.kt` the 6-hourly usage save, the digest job and its notification.
- `ui/` the screens, in Jetpack Compose.

## Voice commands (v0.2)

Tap **Voice** on the home screen, or press the assistant button once Focus Home is the default digital assistant. Speech is turned into text on the phone by [tinyasr](https://github.com/dkaraush/tinyasr) (Apache 2.0). The English model (about 35 MB) downloads once on first use; after that nothing you say leaves the phone. Voice only does things; it does not talk back.

Commands: open an app, call / text / WhatsApp a contact, set a timer, set an alarm, torch on/off, screening on/off, set today's focus, show screen time / all apps / digest / setup, search, navigate to a place, play something, go home. Anything else is offered to Gemini, Claude or a web search.

The GitHub build compiles tinyasr for arm64 and x86_64 with `.github/scripts/build-tinyasr.sh`. To build on your own computer, run that script first (needs Rust and the Android NDK).
