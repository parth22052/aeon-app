# Aeon

A quiet Android app for one specific thing: your own health data, read from the strap on your wrist
and the phone in your pocket, with nothing leaving the device. It is built for the Amazfit Helio
Strap, but it works with anything that speaks standard Bluetooth and Health Connect.

## What it reads

- **The strap, over standard Bluetooth.** Aeon uses the public Heart Rate Service (heart rate and
  battery). It does not use Zepp's protocol, does not talk to Zepp's servers, and does not need a
  Zepp account or the Zepp app installed.
- **Health Connect**, for everything the phone records: steps, sleep, resting heart rate, workouts,
  energy, and the rest.

One value, one source. Where the strap covered a minute, the strap's number is shown; the phone
fills only the gaps. A minute or a day is never the average of two devices.

## What it does not do

- No accounts, no sign-in, no sync, no analytics, no crash reporting. Nothing is uploaded. There is
  no server to upload to.
- No reverse engineering, no sniffing of the Zepp app, no proprietary protocol.
- It does not diagnose anything. Where a reading suggests strain, it says so as a sign of strain,
  not a diagnosis.
- Missing data is shown as missing. Aeon never draws a zero where a sensor simply had nothing.
- There is no PAI score. That number's meaning is still being checked against the research, so it is
  not shown rather than guessed.

## Install

Grab the newest APK from [Releases](../../releases), copy it to the phone, and open it. Android will
ask you to allow installing from your file manager or browser the first time. Minimum Android 9.

**Build 269 changes the signing certificate.** Earlier preview builds used a publicly
exposed key. Treat it as compromised even though it has been removed from this branch.
Before uninstalling an older preview, preserve anything you need from Aeon. Uninstalling
clears local history and settings. Install the new APK from the official release page,
grant Health Connect access again, and sync. Aeon can reimport only the records still
available to it. Later previews signed with the new key can update build 269 in place.

The SHA-256 certificate fingerprint for releases starting at build 269 is
`6b1eef121fbf5b90d2f571f5900dd966001a9a9d40f24107e5366bca088f8d4b`.
Check it with Android SDK Build Tools using `apksigner verify --print-certs Aeon.apk`.

## Build

You need JDK 17 and an Android SDK with platform 35. There is no Gradle wrapper in this repo; use
Gradle 8.9.

```bash
gradle :app:testDebugUnitTest :app:assembleDebug
```

The APK lands at `app/build/outputs/apk/debug/app-debug.apk`. `adb install -r` it, or copy it to the
phone.

Unit tests only: `gradle :app:testDebugUnitTest`.

## Release signing

Debug builds use the local Android debug key. Run `gradle :app:assembleRelease`
to produce `app/build/outputs/apk/release/app-release-unsigned.apk`. The release
key stays outside the checkout and CI. On the signing machine, use Android SDK
Build Tools to sign the unsigned APK to a separate output file, then verify the
certificate above before distribution. Never publish the private key, its password,
or an APK signed with a debug key. Keep a recoverable, encrypted offline backup
of the signing key and store its password separately.

## Layout

```
app/src/main/java/app/helio/
  data/      Room storage, Health Connect reader
  sync/      periodic worker that pulls new samples
  domain/    scoring, pure Kotlin, unit tested
  ui/        Compose screens, drawn device art, widgets
```

`docs/DESIGN_TOKENS.md` holds the spacing, type and colour tokens the UI is built from.

## Status

Android previews are published manually on the GitHub Releases page.
