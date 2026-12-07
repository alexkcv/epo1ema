# EMA EPO-1 – personal well-being sampling app (Android)

> **Not a medical device.** This app is for personal self-monitoring only. It does
> not diagnose, treat or monitor any condition, and nobody else sees your answers.
> If you feel unwell, contact health care. In an emergency call **112**.

**In short:** an Android app for *ecological momentary assessment* (EMA), meaning
short ratings repeated during everyday life. Five times a day, at random times
within your waking hours, a notification asks one question: the Finnish **EPO-1**
item about how well you are coping emotionally right now, answered on a 0–100
visual analogue scale (VAS, a line you mark). You can add a short note. You can
view your results as a graph and export them as a CSV file for Excel or R.

- The app is in Finnish.
- All data stays on your phone. The app has no internet permission, no account
  and no tracking.
- Android 8.0 or newer.
- Free and open source (MIT license, see `LICENSE`).

## Install (for friends)

1. On your Android phone, open this repository's **Releases** page on GitHub and
   download the latest `ema-<version>.apk`.
2. Open the downloaded file. Android asks you to allow "install unknown apps" for
   your browser. Allow it and install. (Apps from outside the Play Store need this
   step. You can turn the permission off again afterwards.)
3. Open **EMA EPO-1**, set your waking hours, allow notifications and allow the
   app to ignore battery optimisation, then tap **Aloita mittaus** (start).
4. Check that notifications work: Settings (**Asetukset**) → **Lähetä testi-ilmoitus**
   (send test notification).

**Updates:** download the newer APK from Releases and install it over the old
one. Your answers are kept. Export your data first, just in case (Asetukset →
**Vie vastaukset**).

Your answers live only on your phone. Uninstalling the app deletes them, so
export the CSV first if you want to keep them.

## Measurement protocol (protocol version 1)

| Setting | Value |
|---|---|
| Item | "Kuinka hyvin koet pärjääväsi tunteiden ja psyykkisen hyvinvoinnin suhteen tällä hetkellä?" |
| Scale | VAS 0 = "Erittäin huonosti; en selviydy juuri lainkaan", 100 = "Erittäin hyvin; ei erityistä valittamista" |
| VAS display | no starting marker, no number shown, previous answers not shown |
| Sampling | stratified semi-random: waking window (default 09–21) split into 5 equal blocks, one random time per block |
| Minimum gap | 60 min between prompts |
| Answer window | 30 min, one reminder at 15 min, then the prompt is marked *missed* |
| Recommended use | 14–28 day periods, aim for ≥ 75 % response rate, use *Pause* for holidays or sick days |

The protocol constants are in `app/src/main/java/fi/ema/epo/Protocol.kt`.

## Notes on notifications

Test answers are marked `kind = test` in the CSV and left out of the graph and
response rate.

Some phone makers (Samsung, Xiaomi, Huawei, OnePlus) put apps to sleep anyway.
If prompts arrive late or not at all, set the app to "Unrestricted" or
"Never sleeping" in the phone's battery settings (see https://dontkillmyapp.com).

## Data export

Settings → **Vie vastaukset** writes a CSV file: one row per prompt, missed ones
included, so you can compute response rates. It is separated by semicolons
(opens directly in Finnish Excel; in R use `read.csv2()`).

Columns: `prompt_id, kind, day, block, scheduled, notified, opened, answered,
latency_s, status, vas, note, protocol_version, app_version`.

**Vie tapahtumaloki** (export event log) lists start, pauses, changes to waking
hours and the note setting, and app updates, so these can be taken into account
in analysis.

## Publishing a release (maintainer)

1. Build with `scripts/build.sh` (see below). This gives `dist/ema-<version>.apk`.
2. Commit, tag (`git tag v1.1`) and push the commit and the tag
   (`git push && git push --tags`).
3. On GitHub: **Releases → Draft a new release**, choose the tag, paste the
   CHANGELOG entry and attach the APK file.

Every release must be signed with the same key (see "The signing key" below).
If it isn't, your friends' phones will refuse it as an update.

## Building (on this computer, in WSL)

All build tools are inside `toolchain/` (Java 17, Android SDK, Gradle). Nothing is
installed system-wide. `toolchain/` is not in the repository (it is several GB).
To build from a fresh copy, use Android Studio, or install JDK 17 and the Android
SDK (platform 37.2, build-tools 37.0.0) and run `./gradlew assembleRelease`.

```
scripts/build.sh
```

This runs the unit tests and writes the signed APK to `dist/ema-<version>.apk`.

## Päivitys (updating the app without losing data)

1. **On the phone:** export the CSV (Settings → Vie vastaukset) as a backup.
2. **Change:** edit the code (or ask Claude Code), then in `app/build.gradle.kts`
   raise `versionCode` by 1 and set a new `versionName` (e.g. 1.1).
3. If you change wording or timing rules, raise `Protocol.VERSION`.
4. If you change the database tables, follow the rule at the top of
   `data/EmaDb.kt` (raise `DB_VERSION`, add an `onUpgrade` step). Never delete data.
5. Add a line to `CHANGELOG.md`, run `scripts/build.sh`, commit, and tag the
   version (`git tag v1.1`).
6. Copy the new APK to the phone and install it. Android shows **Update**, and
   your data is kept. Then send a test notification to check.

### The signing key – keep a backup

Android only accepts an update if it is signed with the **same key** as the
installed app. The key is in `keystore/ema-release.jks` and its passwords in
`keystore.properties`. They are **not** in git. **Copy both to a safe place**
(USB stick, personal password manager or cloud). If they are lost, the next
version can only be installed after uninstalling the old one, which deletes the
answers on the phone (export the CSV first!).

### Yearly maintenance

When a new Android version comes out, or notifications stop working after a
phone update: update the Android Gradle plugin and Gradle versions, `compileSdk`
and `targetSdk` and the library versions, then build and test on the phone.
New SDK platforms go into `toolchain/android-sdk`.

## Disclaimer

For personal self-monitoring only. This is not a medical device. If you feel
unwell, contact health care; in an emergency call 112. The software is provided
"as is", without warranty (see `LICENSE`).
