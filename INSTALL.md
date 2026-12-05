# Install FIZZY OS

This guide is written for people who are not developers, and it is also meant to be read by
AI assistants that help you install. No computer tools are needed for Methods A and B.

## Quick install

1. Download **FIZZY-OS.apk**: `https://github.com/fizzy0717/fizzy-os/raw/main/FIZZY-OS.apk`
2. Open the file and tap **Install**. If Android blocks it, allow installs from this source and
   open the file again.
3. Open **FIZZY OS**, allow Location, and tap **Use as default** when asked.

Need more detail? Read on, or use the prompt in "Ask an AI assistant to guide you".

## Quick facts

| | |
|---|---|
| App name | FIZZY OS |
| Package name | `com.fizzyos.launcher` |
| Main screen | `com.fizzyos.launcher/.MainActivity` |
| Download | `https://github.com/fizzy0717/fizzy-os/raw/main/FIZZY-OS.apk` (the file is also in the repository root, with its checksum in `FIZZY-OS.apk.sha256`) |
| Works on | Android-based car head units with a touch screen, shown in landscape. Phones and tablets also run it, but only for testing |
| Not supported yet | Android TV with a remote control (the interface is touch first) |
| Android version | Android 10 (API 29) or newer is required |
| Internet | Needed for the map, weather and prayer times. The launcher itself works offline |
| Tested on | Android 13 Automotive emulator and Android 16 phone emulator. Not tested on real head units yet |

## Before you start

- Install and set up **while parked**.
- Know your Android version (Settings > About) and, for a head unit, its brand and model.
- Make sure you can still reach the apps you need (radio, reverse camera, vehicle settings).
  Some head units show these through their own launcher. FIZZY OS has an **All apps** button
  (the grid icon in the sidebar), and you can always go back to the original launcher, see
  "Go back" below.

## Safety notes

- Keep the original (factory) launcher installed. FIZZY OS never replaces or removes it.
- Do not install modified firmware or switch off security protections just to install an app.
- If phone projection, Bluetooth, the radio or the reverse camera stops working, switch back to
  the original launcher and undo any settings you changed while testing. Do not uninstall
  vendor connectivity or vehicle integration services.
- If the original launcher is missing or cannot be selected, stop and ask the head unit
  manufacturer before changing any system packages.

## Method A: download on the device

1. Open a web browser on the device and go to `https://github.com/fizzy0717/fizzy-os`.
2. Tap `FIZZY-OS.apk`, then tap **Download**. You can also open the direct link under "Quick install".
3. Open the downloaded file. If Android says installs from this source are blocked, allow
   them for the browser or file manager you used, then go back and open the file again.
4. Tap **Install**, then **Open**.

## Method B: USB flash drive

1. On a computer or phone, download `FIZZY-OS.apk` with the direct link under "Quick install".
2. Copy it to a USB flash drive and plug it into the head unit.
3. On the head unit, open the file manager, find `FIZZY-OS.apk` and tap it.
4. Allow installs from this source if asked, then tap **Install**.

## Method C: adb (advanced)

With the device connected by USB debugging or wireless debugging:

```
adb install -r FIZZY-OS.apk
adb shell am start -n com.fizzyos.launcher/.MainActivity
```

## Check the file (optional)

The expected checksum is in `FIZZY-OS.apk.sha256`. On Windows PowerShell:

```
Get-FileHash FIZZY-OS.apk -Algorithm SHA256
```

The result must match the checksum in that file.

## First launch

1. Allow **Location** when asked. If a popup says Location is off, tap **Turn on**.
2. When asked **Use FIZZY OS as default?**, tap **Use as default** and confirm the system
   dialog. From then on the Home button returns to FIZZY OS.
3. Optional: **Settings > Navigation info** to allow notification access, for the turn-by-turn
   card and album art.

## Make FIZZY OS the default home app

Try these in order:

1. Accept the in-app prompt, or open **Settings (gear) > Default home app**.
2. Use the system setting. The name varies by device, for example **Settings > Apps > Default
   apps > Home app**.
3. With adb (replace `10` with the id printed by the first command):

```
adb shell am get-current-user
adb shell cmd role add-role-holder --user 10 android.app.role.HOME com.fizzyos.launcher
```

If that fails, try:

```
adb shell pm set-home-activity --user 10 com.fizzyos.launcher/.MainActivity
```

## Go back to your original launcher

Use **Settings > Default home app** inside FIZZY OS, or the system setting above, or with adb:

```
adb shell cmd role remove-role-holder --user 10 android.app.role.HOME com.fizzyos.launcher
```

## Update

Install the new `FIZZY-OS.apk` over the old one (Method A, B or C). Your settings are kept.
The current build is an early build signed with a debug key. If a later build uses a different
key, Android will refuse the update and you will need to uninstall the old copy first.
If Android says **App not installed**, the old copy was signed with a different key. Uninstall
the old copy first (settings are lost), then install again.

## Uninstall

First go back to your original launcher (see above), then uninstall FIZZY OS from the system
app list, or run `adb uninstall com.fizzyos.launcher`.

## Troubleshooting

| What you see | Likely cause | What to do |
|---|---|---|
| Install is blocked | Installs from unknown sources are off | Allow them for the browser or file manager you used |
| App not installed | Different signing key, low storage, or Android older than 10 | Uninstall the old copy, free some space, check the Android version |
| Problem parsing the package | Incomplete download, or Android older than 10 | Download the APK again and check the Android version |
| Home still opens the old launcher | FIZZY OS is not the default home yet | Settings > Default home app, or the adb commands above |
| FIZZY OS is missing from the Home app list | The install did not finish | Restart the device, then check Settings > Apps > Default apps |
| The interface is slow | Many apps running, or a weak head unit | Test while parked and close unused apps. Open an issue with the model, Android version, RAM and screen resolution |
| Map is blank, no weather or prayer times | No internet, or Location is off | Check the internet and turn Location on |
| Waiting for GPS signal | No GPS fix yet | Wait outdoors for a minute |
| Text is cut off or too big | Unusual screen size | Restart the app, then open an issue with the screen size and density |
| No turn-by-turn card | Notification access is off | Settings > Navigation info |
| Stuck in FIZZY OS | It is the default home | Use the steps in "Go back" above |

## Ask an AI assistant to guide you

Copy this and fill in the blanks:

```
I want to install FIZZY OS (https://github.com/fizzy0717/fizzy-os) on my Android
car head unit. My head unit is: <brand and model>. Android version: <version>. Please read INSTALL.md
in the repository and guide me one step at a time. Ask me to confirm before each next step.
Tell me how to set it as the default home app, and how to go back to my original launcher if
something goes wrong.
```

### Notes for AI assistants

- Follow the steps in this file. Do not invent menu names. Say that menu names differ by
  device, and ask the user for their device model and Android version first.
- Give one step at a time and wait for confirmation.
- Always explain how to go back to the original launcher before setting FIZZY OS as the
  default home. No root, flashing or factory reset is ever needed.
- Remind the user to install and configure while the vehicle is parked.
