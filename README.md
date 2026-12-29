# Tessel

A calm Android launcher for phones without Google. This repository only holds the releases: the APK of each
version, for [Obtainium](https://obtainium.imranr.dev/) or for downloading yourself.

Tessel replaces the home screen. You open the phone, see what the day holds, do the one thing you came for, and put
it down again. No Google services, no account, no analytics. The internet is only used for the weather (a position
rounded to about 1 km), the on-phone AI's download and the Tessel+ activation.

## Install with Obtainium

1. In Obtainium, tap **Add app** and paste `https://github.com/sylvmrtn/tessel-releases`.
2. Install, open Tessel, then press the home button: Android asks which home app to use.

Obtainium then offers each new version as it comes out.

## Install by hand

Download `tessel-vX.Y.apk` from [Releases](https://github.com/sylvmrtn/tessel-releases/releases) and open it.
Android asks you to allow installs from the app you opened it with.

## Check the APK

Every version is signed with the same key, and Android refuses an update signed with another one. Each release
gives the signing certificate's SHA-256: compare it with what
[AppVerifier](https://github.com/soupslurpr/AppVerifier) shows, or with
`apksigner verify --print-certs tessel-vX.Y.apk`.

## Requirements

Android 14 or later. Tested on GrapheneOS (Android 17); it runs on other Android systems, where the
GrapheneOS-only parts hide themselves. Shizuku is optional, for the tools panel.

## Tessel+

The launcher is free. Tessel+ adds the scheduled digest, the pauses before apps, the evening recap and the colours:
14 days to try, then 12 € once, no subscription.
