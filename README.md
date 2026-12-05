# FIZZY OS

A CarPlay-style home screen launcher for Android car head units, with a crystal glass look,
a live map, weather, prayer times and a now playing card.

![License: MIT](https://img.shields.io/badge/License-MIT-blue.svg)
![Platform: Android](https://img.shields.io/badge/Platform-Android-3DDC84.svg)

**[Download FIZZY-OS.apk](https://github.com/fizzy0717/fizzy-os/raw/main/FIZZY-OS.apk)** | [Install guide](INSTALL.md)

<!--
Screenshots: add light-sky.png, dark-maroon.png, navigation-chooser.png and settings.png to
docs/screenshots/, then remove the comment markers around this block.

<p align="center">
  <img src="docs/screenshots/light-sky.png" width="48%" alt="Light Sky theme">
  <img src="docs/screenshots/dark-maroon.png" width="48%" alt="Dark Maroon theme">
</p>
<p align="center">
  <img src="docs/screenshots/navigation-chooser.png" width="48%" alt="Navigation app chooser">
  <img src="docs/screenshots/settings.png" width="48%" alt="Settings">
</p>
-->

> **Status:** first public release, built for Android car head units. It has only been tested
> on emulators so far: an Android Automotive 13 emulator (1024x600) and an Android 16 phone
> emulator used for development. It has not been tested on real head units yet, so please
> report what you find. The APK in this repository is an early build signed with a
> debug key, so a later build may ask you to uninstall first.

FIZZY OS is an independent project. It is not Apple CarPlay or Android Auto, and it is not
affiliated with Apple or Google.

## Why FIZZY OS

It is built to stay light and simple to install:

- **No bloat.** No ads, no analytics, no accounts, and no third-party libraries in the source
  code (only Android framework classes). About 1 MB of bundled assets (the font and the map
  library).
- **Easy to install.** Download one APK (it is in this repository) and open it. No computer is needed.
  See [INSTALL.md](INSTALL.md).
- **Smooth by design.** A static background drawn once, no animations, and a layout that
  scales to the screen. It has not been benchmarked on real hardware yet.
- **Works with your apps.** It launches the navigation and media apps you already use.

Which devices: Android-based car head units with a touch screen, Android 10 or newer, shown in
landscape. It also runs on phones and tablets, but that is only meant for testing. Android TV
with a remote control is not supported yet because the interface is touch first.

## Features

- **Crystal glass interface** in two themes: Light Sky (soft blue and white with bubbles and
  waves) and Dark Maroon.
- **Live map** (OpenStreetMap and Leaflet) with your location, place search, route preview and
  a follow mode while navigating.
- **Your navigation app, your choice.** Tap the map and pick any app that opens `geo:` links
  (Google Maps, Waze and others). Choose **Allow as default** to skip the chooser, or
  **For once only** to be asked every time. Change it later in Settings.
- **Turn-by-turn card** that mirrors Google Maps navigation notifications (optional, needs
  notification access).
- **Now Playing** from any media app, with the app logo or album art, previous, play and next
  controls, and a tap to open the playing app.
- **Weather** for where you are, with feels like, chance of rain and the next two hours.
- **Prayer times** from JAKIM with the Hijri date and a countdown to the next prayer
  (Malaysia only).
- **Customizable sidebar** with four shortcuts, plus an app drawer with search.
- **Wi-Fi and Bluetooth status** pills that open the system settings.
- **English and Malay**, following the Android system language.
- **Scales to your screen.** The layout resizes to fit different head units and shrinks
  slightly when the cards would otherwise be clipped.
- **Android Automotive friendly.** Declared as distraction optimized.

## Install

The easy way: download [`FIZZY-OS.apk`](https://github.com/fizzy0717/fizzy-os/raw/main/FIZZY-OS.apk) and open it on your device.
Step by step guides for a head unit, a USB flash drive and adb are in
[INSTALL.md](INSTALL.md). The guide is also written so that an AI assistant can walk you
through it, and it includes a ready to copy prompt.

### Build from source (optional)

Requirements: Android Studio Ladybug (2024.2.1) or newer, and JDK 17 (Android Studio includes
one). The project uses Android Gradle Plugin 8.7.3, compileSdk 35 and minSdk 29. Gradle 8.9 is
downloaded automatically by the included wrapper.

1. Clone the repository: `git clone https://github.com/fizzy0717/fizzy-os.git`
2. Open it in Android Studio and let Gradle sync.
3. Run the `app` configuration on a device or emulator.

To build a debug APK from the command line, run `gradlew.bat assembleDebug` on Windows or
`./gradlew assembleDebug` on macOS and Linux (run `chmod +x gradlew` first if needed). The APK is
created in `app/build/outputs/apk/debug/`.

## First launch

1. Allow **Location** when asked. If the popup says Location is off, tap **Turn on**.
   Location drives the map, weather and prayer times.
2. When asked **Use FIZZY OS as default?**, tap **Use as default** and confirm the system
   dialog. From then on the Home button returns to FIZZY OS. You can change this later in
   **Settings > Default home app**.
3. Optional: **Settings > Navigation info** to allow notification access for the turn-by-turn
   card and album art.

### If the default home dialog does not appear

Some head units and the Android Automotive emulator do not show the system dialog. Set it with
adb (replace `10` with the id printed by the first command):

```
adb shell am get-current-user
adb shell cmd role add-role-holder --user 10 android.app.role.HOME com.fizzyos.launcher
```

If that fails, try:

```
adb shell pm set-home-activity --user 10 com.fizzyos.launcher/.MainActivity
```

To go back to the original launcher:

```
adb shell cmd role remove-role-holder --user 10 android.app.role.HOME com.fizzyos.launcher
```

## Permissions

| Permission | Why |
|---|---|
| Internet, network state, Wi-Fi state | Map tiles, search, weather, prayer times and the Wi-Fi pill |
| Fine and coarse location | Map position, weather, prayer times and the time zone |
| Bluetooth (and Bluetooth connect on Android 12 and later) | Bluetooth status pill |
| Notification access (optional, granted by you in system settings) | Turn-by-turn card from Google Maps and album art from media notifications |

FIZZY OS has no accounts, ads or analytics. See [PRIVACY.md](PRIVACY.md) for exactly what is
sent to which online service.

## Languages

The interface follows the Android system language: Malay when it is Malay, English otherwise.
See [CONTRIBUTING.md](CONTRIBUTING.md) to help add more.

## Known limitations

- Prayer times use the JAKIM e-Solat data, so they only work in Malaysia.
- The turn-by-turn card only reads Google Maps notifications. Other navigation apps open
  normally, but their directions are not mirrored.
- Maps, search, routing and weather use free public services with fair-use limits. See
  [THIRD-PARTY-NOTICES.md](THIRD-PARTY-NOTICES.md).
- Only emulators have been tested so far.
- Head units differ a lot. Many run a vendor launcher that also handles the radio, the reverse
  camera and the steering wheel buttons. FIZZY OS only replaces the home screen, so check that
  those still work while parked.
- Head units on Android 9 or older cannot install it (Android 10 is the minimum).
- Cars that do not let you install apps, such as locked factory systems, are not supported.
- Android TV with a remote control is not supported yet.

## Contributing

Bug reports, ideas and pull requests are welcome. Start with [CONTRIBUTING.md](CONTRIBUTING.md).

## License

FIZZY OS is released under the [MIT License](LICENSE). Third-party components and services are
listed in [THIRD-PARTY-NOTICES.md](THIRD-PARTY-NOTICES.md).

## Credits

Map data (c) OpenStreetMap contributors, map library Leaflet, weather by Open-Meteo.com,
prayer times by JAKIM e-Solat, and the Inter typeface.
