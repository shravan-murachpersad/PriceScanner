# Cyclone Tool (Android)

Mobile version of the desktop cyclone data download tool.

- **Météo-France** tab: get the public token, then call `cyclone/list` and `cyclone/trajectory`.
- **WeatherNext** tab: download a DeepMind Weather Lab cyclone CSV (model / product / date / hour),
  view it as a table, filter rows, save the CSV.
- Results can be saved to the phone (Save) or sent to another app (Share).

## Get the APK
Every push that changes `meteofrance-android/` builds the app on GitHub Actions
(workflow "Build Cyclone Tool APK"). Open the run, download the **CycloneTool-apk**
artifact, unzip it and open `CycloneTool.apk` on the phone (allow "install unknown apps").

## Build locally
Open this folder in Android Studio, or run `./gradlew assembleDebug`
(needs the Android SDK; output in `app/build/outputs/apk/debug/`).

Requires Android 7.0 (API 24) or newer.
