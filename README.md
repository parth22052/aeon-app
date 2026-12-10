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

Builds are signed with the debug key committed in this repo, so a new APK installs straight over the
last one. The APK is debug-signed, not Play-signed: this is an app for your own phone, not a store
release.

## Build

You need JDK 17 and an Android SDK with platform 35. There is no Gradle wrapper in this repo; use
Gradle 8.9.

```bash
gradle :app:testDebugUnitTest :app:assembleDebug
```

The APK lands at `app/build/outputs/apk/debug/app-debug.apk`. `adb install -r` it, or copy it to the
phone.

Unit tests only: `gradle :app:testDebugUnitTest`.

The same steps run on GitHub Actions for every push (`.github/workflows/`), and a tagged build is
what lands in Releases.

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

Early and moving. The screens, the strap art and the scores are all still being worked on, and the
APK in Releases is rebuilt on every green build of `main`.
