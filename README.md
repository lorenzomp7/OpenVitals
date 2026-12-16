<p align="center">
  <img src="docs/images/readme-logo.png" width="120" alt="OpenVitals logo">
</p>

<p align="center"><strong>English</strong> · <a href="README.it.md">Italiano</a></p>

# OpenVitals

**Your Android dashboard for health, workouts and recovery, built on Health Connect data.**

This repository distributes the customized version of OpenVitals: a configurable dashboard, day/week/month/year periods, full workout details, route maps, on-phone import from screenshots and settings backup. The app is Android-only: Health Connect exists only on Android.

## Download the app

[![Download APK](https://img.shields.io/badge/Download_APK-Android-3DDC84?style=for-the-badge&logo=android&logoColor=white)](https://github.com/lorenzomp7/OpenVitals/releases/latest/download/OpenVitals.apk)
[![All releases](https://img.shields.io/badge/Versions-and_release_notes-181717?style=for-the-badge&logo=github)](https://github.com/lorenzomp7/OpenVitals/releases)

### [⬇ Download OpenVitals.apk](https://github.com/lorenzomp7/OpenVitals/releases/latest/download/OpenVitals.apk)

Download the APK straight from the link above: you need no computer, Android Studio or access to GitHub Actions.

Each release contains the installable APK, its SHA-256 checksum and links to the source code and the verified build. Releases are personal development builds: read the notes of the version you are downloading. Changes in the branch may be newer than the latest release. The three most recent releases are kept; older ones and their tags are deleted automatically.

## Installation and updates

1. Open the **Download APK** link on your Android phone.
2. Download and open **OpenVitals.apk**.
3. If Android asks, allow installation from this source for the browser or file manager you are using.
4. Start OpenVitals and grant the Health Connect permissions for the categories you want to see.

To update, download the new APK from the same link and install it over the compatible personal version. The app's signature and identifier are kept so that updates work without uninstalling.

| File or distribution | What it is for |
| --- | --- |
| **OpenVitals.apk** in Releases | The app to install on your phone (debug variant with a personal signature). |
| `app-ci.apk` in the verification artifacts | A separate install used for tests, with a temporary signature. |
| `androidTest` APK | The program that runs the tests; it is not the user app. |
| Comparison APKs (`compare-builds` pre-release) | Two test installs ("old" and "r8") to place beside the personal app and compare scrolling; they do not touch the personal app or its updates. |
| Upstream Play Store / F-Droid versions | Distributions of the original project, separate from this customized version. |

If Android refuses an update, check that you downloaded the personal APK and that you have a version with a compatible signature. [Details on signing and update checks](https://github.com/lorenzomp7/OpenVitals/blob/main_claude/docs/engineering/personal-build.md).

## What this version offers

The features below describe the [`main_claude` branch](https://github.com/lorenzomp7/OpenVitals/tree/main_claude), which holds the most recent Android updates. The toggle summary follows the selected period. In activity details, charts can also be hidden and restored.

| Area | Features |
| --- | --- |
| **Dashboard** | Four-column grid with 1×1, 2×1 and 2×2 tiles that you can reorder by dragging and resize; the number of details per tile (2 or 3) is chosen for each one. Every tile shows details tied to what it measures: goal, category (BMI, FFMI, blood pressure), personal reference value (resting heart rate, HRV), body fat, macronutrient breakdown and related metrics. Featured rings at the top, side pages, buttons to start a workout and log data, light and dark theme. |
| **Periods** | Day, week, month and year, with back/forward navigation; totals, averages and goals scaled to the type of metric. |
| **Workouts** | History in the dashboard and a detail view for each activity, with charts you can reorder and open full screen: heart rate and zones (for every sport), pace or speed, swim pace per 100 m, laps and lengths, splits, altitude with ascent, descent and gradient, cadence and stride length, training effect, strength sets, jump rope, personal records and estimated recovery. |
| **Routes and maps** | Saved GPS routes on Mapbox cartography configured on the phone, with altitude from the terrain model; local route preview without a map. |
| **Sleep and recovery** | Sleep sessions and stages, sleep score, Daily Readiness, Body Energy and weekly cardio load. |
| **Body and vitals** | Weight, height, BMI, FFMI, body composition, basal metabolic rate, heart rate and HRV, blood pressure, SpO₂, VO₂ max, respiratory rate, body and skin temperature, blood glucose. |
| **Nutrition** | Calories, protein, carbohydrates, fats, beverages and hydration, caffeine taken and caffeine still active. |
| **Other** | Mindfulness, cycle, medical records (FHIR), OpenWatch watch tile with sync. |
| **Entry and import** | Activity recording, manual entry, import from screenshots with on-phone OCR and a preview to correct, Apple Health and CSV import, Bluetooth sync between two phones. |
| **Reports** | PDF report generated on the phone. |
| **Backup** | Export and restore your settings: dashboard layout, display, goals, profile, reminders and sensors, plus beverages and foods, the cycle journal, pills and imported medical documents. Health Connect data, permissions, offline maps and account credentials are left out. |

Data depends on the permissions and on what the apps of your devices actually write to Health Connect. OpenVitals cannot show a measurement that stayed only in the manufacturer's app.

The notes of each [release](https://github.com/lorenzomp7/OpenVitals/releases) list what is new in that version and the commit it was built from.

## First-time Health Connect setup

Health Connect is the Android service that collects, on the device, the data shared by compatible apps and lets you decide which apps may read or write it. Data can come from smartwatches, the phone, scales and other devices, or from manual entries and imports. OpenVitals reads the data in Health Connect and, with the necessary permissions, can save new data to it. To see another app's data, enable its sharing with Health Connect and allow OpenVitals to read it.

1. **Open Health Connect.** On Android 14 or later, search for "Health Connect" in Settings; on compatible Android 13 or earlier, install [the official app from the Play Store](https://play.google.com/store/apps/details?id=com.google.android.apps.healthdata). Complete the initial setup.
2. **Open the app that holds your data**, sync any devices and enable the link to Health Connect.
3. **Check the app permissions** in Health Connect: allow the manufacturer's app to **write** the categories you want.
4. **Open OpenVitals** and grant **read** access to the same categories. Enable writing if you want to save entries or imports; also allow access to history, when available and requested.
5. **Check a recent data point** in Health Connect, in the data section, before looking for it in OpenVitals. Then reopen or refresh the dashboard.

Menu names may vary with the phone, language and app version.

### Importing history from other apps

To recover earlier data, follow the [history import guides](docs/how-to/import-storico/README.md), with a dedicated page for each app and notes on permissions, formats and checking the results.

## Maps

- **Mapbox:** configuration happens on the phone. No Mapbox token is included in the source or in the APK. [Map configuration and offline behavior](https://github.com/lorenzomp7/OpenVitals/blob/main_claude/docs/engineering/mapbox.md).
- **Without cartography:** the local preview of the saved GPS route remains available.

## Data and privacy

No OpenVitals account is required. Health data is read from Health Connect and processed on the device; writes happen through the save, import or sync actions that the user starts or enables.

This version uses the Internet for cartography and Mapbox sign-in. Map requests communicate with the cartography provider; no OpenVitals server to upload health data to is introduced. Mapbox credentials are stored locally in encrypted form.

OCR and report generation run on the phone. The settings backup file contains personal health data: keep it somewhere safe. Recovery scores are information derived from the available data and are not medical diagnoses.

## Release and development

The APK is built from the [`main_claude`](https://github.com/lorenzomp7/OpenVitals/tree/main_claude) branch. For pushes that update the release configuration and for manual runs, the **publish-personal-release** workflow runs the full verification, signs the APK with the personal key, checks that the signature matches that of the previously published APK, installs it as an update on an Android 15 emulator, and only then publishes the release.

- [APKs, earlier versions and notes](https://github.com/lorenzomp7/OpenVitals/releases)
- [Code of the customized version](https://github.com/lorenzomp7/OpenVitals/tree/main_claude)
- [Builds and checks](https://github.com/lorenzomp7/OpenVitals/actions/workflows/publish-personal-release.yml)
- [Report a problem in this repository](https://github.com/lorenzomp7/OpenVitals/issues)
- Contact: [lorenzomainettipm@gmail.com](mailto:lorenzomainettipm@gmail.com)
- [Technical guide to the personal builds](https://github.com/lorenzomp7/OpenVitals/blob/main_claude/docs/engineering/personal-build.md)

To build locally: clone the repository with its submodules, select `main_claude` and use Android SDK 37 and JDK 17 or 21.

```bash
git clone --recurse-submodules --branch main_claude https://github.com/lorenzomp7/OpenVitals.git
cd OpenVitals
./gradlew :app:assembleDebug
./gradlew verifyCi
```

## License

OpenVitals is distributed under the [GNU AGPL v3.0 or later](LICENSE). Credits and third-party components are listed in [THANKS.md](THANKS.md) and [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).
