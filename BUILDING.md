# Building Tessel

## Requirements

- JDK 17.
- The Android SDK command-line tools, with `platforms;android-36` and a recent `build-tools`.
- For the on-phone AI, the NDK and CMake (`sdkmanager "ndk;30.0.16248370" "cmake;4.4.5"`) and llama.cpp, which
  is a git submodule:

```bash
git clone --recursive https://github.com/sylvmrtn/tessel.git
```

In a clone made without `--recursive`, run `git submodule update --init` first.

There is no Gradle. `build.sh` calls the SDK's tools directly: aapt2, javac, d8, zipalign, apksigner.

## Build

```bash
./build.sh
```

The first build compiles llama.cpp for arm64 (`jni/build.sh`) into `native/`, which takes a few minutes; later
builds reuse it. The script then runs the parser checks in `test/app/tessel/Check.java`, and stops if one fails,
before it signs anything. The APK lands in `tessel.apk`. Without a `debug.keystore`, the script makes one; keys
never go in the repo.

Install it, then pick Tessel as the home app:

```bash
adb install -r --no-incremental tessel.apk
```

A build signed with your own key can't update a release from GitHub, because Android refuses an update signed with
another key. Uninstall first, and your tasks, notes and settings go with it.

The phone needs Android 14 or later (minSdk 34). Tessel is tested on GrapheneOS, Android 17. GrapheneOS-only
features hide themselves on other systems, but that path has had less testing.

[Shizuku](https://shizuku.rikka.app/) is optional. It switches Wi-Fi, Bluetooth and the sensors in place, and hides
the status bar's notification icons. Without it, the panel opens Android's own pages. Shizuku's server stops on
every reboot and has to be started again.

## Release

```bash
git tag v0.2
TESSEL_KEYSTORE=/path/to/release.jks tools/release.sh
```

`tools/release.sh` stops unless everything is committed and the commit is tagged. It builds with the release key
(apksigner asks for its password), writes `build/release/tessel-v0.2.apk` and release notes with the commits since
the previous tag and the certificate's SHA-256, and prints the `gh release create` command. It publishes nothing
itself. The app's version is the tag without its `v`, so Obtainium sees the same number as Android.

`tools/publish-source.sh` builds the matching source commit for the public repo, without this repo's history, and
`--push` sends it.

## Permissions

Tessel asks for a lot, so here is what each one is for.

| Permission | Used for |
|---|---|
| Notification access | the hub, badges, the island's banners |
| Accessibility service | the island and the panel over other apps, pressing Send in Signal or WhatsApp |
| Call log, contacts | missed calls in the hub, the `@` and `#` commands |
| SMS | playing a voice message from the default SMS app |
| Calendar | today's events on the home screen and in the hub |
| Microphone | voice memos in notes, asked the first time you record |
| Usage access | screen time and limits |
| Do Not Disturb, system settings | the panel's Do Not Disturb, rotation and brightness |
| Approximate location | the weather and its town's name, rounded before it's sent |
| Internet | the weather, downloading the AI model, activating Tessel+ (optional), checking for updates when turned on |
| Shizuku (optional) | the panel's switches, hiding the status bar's notification icons |

Nothing you type, and nothing read from a notification, is ever passed to a Shizuku shell command.

## Project layout

```
src/app/tessel/     the whole app, plain Java, no libraries except Shizuku's API
res/                icons, the Geist font
app-assets/fonts/   the other fonts to choose from (SIL OFL)
jni/                the on-phone AI: llama.cpp (submodule) and its JNI bridge
test/               parser checks, run by build.sh
libs/shizuku/       Shizuku API jars
licenses/           the licences of the parts above
tools/              release script, logos, shop pictures
```

Design rules (colours, type, spacing, motion, words) are in [DESIGN.md](DESIGN.md). Who Tessel is for, and why, is
in [PRODUCT.md](PRODUCT.md).

## Licence

Tessel is free software under the [GNU General Public License v3](LICENSE). The name "Tessel" and its icon are not
covered by it, so a fork needs its own name and icon. [NOTICE](NOTICE) lists the parts that come from elsewhere and
their licences.
