# Product

<!-- impeccable:product-schema 1 -->

## Platform

android

## Users

Today, one person: Tessel's author, on a Pixel 10a running GrapheneOS (Android 17), as the phone's only launcher, all day. Tomorrow, the public: a release (GitHub, F-Droid) is planned, without a date. Future users are people who chose a phone without Google (GrapheneOS or similar), want a calmer phone, and still expect reaching anything to take one gesture.

The job: open the phone, see what matters today (date, weather, agenda, what is waiting), act in one gesture (an app, a message, a call, a timer, a note), then put the phone down.

## Product Purpose

Tessel replaces Android's home screen and, through an accessibility service and Shizuku, its notification shade and the status bar's moments (the island). It brings into one place what is usually spread across the launcher, SystemUI and several apps: a sober home, a hub for every notification, a drawer, a search bar that runs commands, and a tools panel.

Success: the phone feels calm on screen and quick under the finger, and its author never misses the stock launcher or Google's.

## Positioning

A complete, de-Googled launcher in a single APK: home, hub, drawer, command bar, panel and island, with no Google service, no account, no network beyond the weather (Open-Meteo, and BigDataCloud to name the town when following the phone). It shows off what GrapheneOS offers (user profiles, the camera and microphone switches, auto-reboot, sandboxed Google) instead of hiding it.

Calm and power carry equal weight: sober on screen, powerful under the finger.

## Operating Context

- Used one-handed, many times a day, often for a few seconds.
- Gestures: hub to the left, drawer to the right, panel from the top edge, back by swiping in from the left edge on pages.
- The search bar takes commands: @ message, # call, - task, ! note, + timer, : alarm, ? web, = calculation.
- Works with the author's own apps and services: Duo Calendar (shared calendars, read through Android's calendar), Proton Mail and Pass, Drime, Signal, WhatsApp, Vela Maps, the FUTO keyboard.
- Without Shizuku (lost on every reboot), the panel falls back to Android's own.

## Capabilities and Constraints

- Plain Java Android, no Gradle and no dependencies; `build.sh` runs aapt2, javac, the parser checks (`test/app/tessel/Check.java`), d8 and apksigner.
- Package `app.tessel.home`; one process; independent of Opale (the author's earlier launcher).
- Powers it holds: accessibility (reads the screen, presses Send in Signal or WhatsApp), the notification listener, the call log, contacts, calendar, approximate location, and Shizuku (ADB rights). Never put typed text or another app's text into `Shell.run`.
- Interface in French only for now; translation before a public release is undecided.
- Portrait only.
- Signed with a debug key for now; the release key exists outside the repo, and switching to it needs one uninstall, which loses tasks, notes and settings.
- GrapheneOS-only features (profiles, the logo, sensor switches) must degrade without error on another Android before any public release.

## Brand Commitments

- The name Tessel.
- Copy: French, lowercase, short; "tu" is not settled for the public, but the author is addressed as "tu".
- Humour is welcome in small, de-Googled touches (the Play Store "in a sandbox").
- Never imitate another brand's logo: GrapheneOS's own mark is shown as GrapheneOS publishes it.

## Evidence on Hand

- The working app and its source (`src/app/tessel/`), the design rules (`DESIGN.md`), and the audits (`.impeccable/audit/`).
- No users other than the author, no testimonials, no store page, no usage figures: invent none.

## Product Principles

1. Nothing leaves the phone: no data sent anywhere except the weather requests (a position rounded to about 1 km, to Open-Meteo, and to BigDataCloud to name the town when the weather follows the phone); no account, no analytics, no tracking.
2. No Google: never depend on Google services or Play, and do not need them.
3. Calm on screen, quick under the finger: show only what matters now, and make every action one gesture away.
4. Put the OS forward: surface GrapheneOS's protections where the user acts, instead of hiding them in Settings.
5. Light and self-contained: one APK, no dependencies, careful with battery and memory.

## Accessibility & Inclusion

TalkBack labels, actions for every gesture, and 44 to 48 dp targets are in the code. No formal standard has been chosen yet. Large font sizes, the light theme and TalkBack have not been checked on the phone.
