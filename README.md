<p align="center">
  <img src="assets/hero.png" width="100%" alt="tessel. A calm home screen for your Android phone. Built to need nothing from Google, runs just as well on phones that have it.">
</p>

<p align="center">
  <a href="https://apps.obtainium.imranr.dev/redirect?r=obtainium://add/https://github.com/sylvmrtn/tessel"><img src="assets/badge-obtainium.png" height="80" alt="Get it on Obtainium"></a>
  &nbsp;
  <a href="https://github.com/sylvmrtn/tessel/releases/latest"><img src="assets/btn-apk.png" height="80" alt="Download the APK"></a>
</p>

<p align="center">
  Android 14 and later &nbsp;·&nbsp; with or without Google &nbsp;·&nbsp; English and French &nbsp;·&nbsp; free, with Tessel+ at the price you choose
</p>

<br>

Most phones are designed to keep you on them. A badge here, a feed there, something new every few minutes.
Tessel is a home screen built the other way round. You open the phone, see what the day holds, do the one thing
you came for, and put it down again.

It needs nothing from Google, no Play Services, no account, no analytics. So it runs on any phone with
Android 14 or later, Google or not. I built it on my Pixel with GrapheneOS, and it's been the only launcher there
since.

<br>

<p align="center">
  <picture><source media="(prefers-reduced-motion: reduce)" srcset="assets/tour/home-still.png"><img src="assets/tour/home.png" width="24%" alt="The home screen, with a song playing, slides over to the hub and back."></picture>
  <picture><source media="(prefers-reduced-motion: reduce)" srcset="assets/tour/hub-still.png"><img src="assets/tour/hub.png" width="24%" alt="In the hub, a message is swiped away, then brought back with Undo."></picture>
  <picture><source media="(prefers-reduced-motion: reduce)" srcset="assets/tour/bar-still.png"><img src="assets/tour/bar.png" width="24%" alt="Typing +10 in the bar shows a ten-minute timer, ready to start."></picture>
  <picture><source media="(prefers-reduced-motion: reduce)" srcset="assets/tour/ai-still.png"><img src="assets/tour/ai.png" width="24%" alt="A question typed in the bar, answered by the AI on the phone."></picture>
</p>

### home.

The date, the weather, today's events and twelve quick actions you can rename, reorder or hide. A small card
says how long you've spent on the phone today, compared with yesterday. In the evening, with Tessel+, the card turns
into a recap of your day.

### hub.

Swipe right. Every notification, missed call and event of the day in one list, sorted into tabs for messages, calls,
mail and apps. Read a message in full and reply without opening the app. Swipe it away, with a few seconds to undo, or,
with Tessel+, push it to later, in an hour, tonight or tomorrow morning.

### bar.

The bar sits at the bottom. It finds apps, contacts, notes and settings, and takes commands. Anything that sets
a timer, an alarm or a task shows a draft first, so you check it before Enter.

| Type | And you get |
|---|---|
| `@marie lunch together?` | a message, without opening an app |
| `#marie` | a call |
| `-bread tomorrow 9:00` | a task, with its reminder |
| `!an idea` | a note |
| `+10` | a ten-minute timer |
| `:7h30` | an alarm |
| `?what can I cook tonight` | an answer from the AI |
| `12*3+4` | the result |

### ai.

An assistant that runs inside Tessel, on the phone itself. It works in airplane mode, and what you ask it never
leaves the phone. The model downloads once, from 530 MB to 5.6 GB, and Tessel tells you which one suits your
phone's memory.

### drawer, island and panel.

Swipe left for your apps from A to Z, with a letter index and badges. With the accessibility service, a pill
around the camera shows music, calls and timers. With [Shizuku](https://shizuku.rikka.app/), the tools panel replaces
Android's, with network, brightness and volume, and on GrapheneOS, user profiles and the camera and microphone
switches.

<br>

<p align="center">
  <img src="assets/principles.png" width="100%" alt="Four promises: nothing leaves the phone, the AI works offline, notifications wait for your hour, and a pause before the apps you open without thinking.">
</p>

## What leaves the phone

Your notifications, calendar and contacts are read on the phone and never sent anywhere. Tessel connects to
the internet for three things only.

- **the weather**, from Open-Meteo, with a position rounded to about 1 km (and BigDataCloud to name the town,
  when the weather follows the phone);
- **the AI model**, downloaded once from Hugging Face;
- **Tessel+**, when you activate it.

## Install

**With Obtainium.** Tap the button above on your phone, or add `https://github.com/sylvmrtn/tessel` in
[Obtainium](https://obtainium.imranr.dev/). Obtainium offers each new version as it comes out.

**By hand.** Download `tessel-vX.Y.apk` from [Releases](https://github.com/sylvmrtn/tessel/releases) and
open it.

Then open Tessel and press the home button, and Android asks which home app to use. A short tour shows the gestures
and lets you turn on what you want.

<details>
<summary><b>Check the APK</b></summary>
<br>

Every version is signed with the same key, and Android refuses an update signed with any other. Each release
gives the signing certificate's SHA-256. Compare it with what [AppVerifier](https://github.com/soupslurpr/AppVerifier)
shows, or run `apksigner verify --print-certs tessel-vX.Y.apk`.

</details>

<details>
<summary><b>Requirements</b></summary>
<br>

- Android 14 or later, with or without Google services. Tested on GrapheneOS (Android 17); on other Android
  systems, the GrapheneOS-only parts hide themselves.
- Portrait only.
- Optional, the accessibility service for the island, and Shizuku for the tools panel. Shizuku's server stops at
  every reboot and has to be started again.

</details>

## Free, and Tessel+

All of Tessel is free, with no time limit. The home, the hub and its digest, "later" for any notification, the
drawer, the bar and its commands, the AI, screen time with its limits, pauses and evening recap, the light theme, and
on GrapheneOS the security status.

Tessel+ is how you support the work, and it adds ways to make Tessel yours. Four clocks, a row of hours in four
styles, button shapes and a colour per button, eight accent colours or your own, five fonts, square or accent-coloured
icons. You choose the amount, from 5 €, once. No subscription, no account.

I make Tessel on my own, with no ads and nothing collected about you. Your support pays for the hours I put in and
the next versions.

## Translate Tessel

Tessel speaks French and English. To bring it to your language, add a file in [lang/](lang/) and open a pull
request: [lang/README.md](lang/README.md) explains how, and half a language is already welcome.

## Source code

Tessel is free software under the [GNU General Public License v3](LICENSE), and its whole source is in this repo.
[BUILDING.md](BUILDING.md) says how to build it and what each permission is for. The name "Tessel" and its icon
are not covered by the licence, so a fork needs its own. [NOTICE](NOTICE) lists the parts that come from
elsewhere, Geist, Shizuku's API and llama.cpp, with their licences.

<br>

<p align="center"><sub>tessel<b>.</b> &nbsp;·&nbsp; made on a Pixel, for any Android</sub></p>
