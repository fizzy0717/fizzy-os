# Contributing

Thanks for helping with FIZZY OS. Bug reports, ideas, translations and pull requests are all
welcome.

## Reporting a bug

Open an issue and use the bug report template. The most useful details are the Android version,
whether it is a phone, tablet, head unit or emulator, the screen size, and a screenshot.

## Setting up

1. Clone the repository and open it in Android Studio.
2. Let Gradle sync and run the `app` configuration.
3. To try a head unit, create an Android Automotive emulator in Device Manager.

## Project layout

| Path | What it holds |
|---|---|
| `app/src/main/java/com/fizzyos/launcher/MainActivity.java` | The launcher screen, widgets, dialogs and prompts |
| `app/src/main/java/com/fizzyos/launcher/NavigationNotificationListener.java` | Reads Maps and media notifications |
| `app/src/main/assets/map.html` | The Leaflet map shown in a WebView |
| `app/src/main/assets/fonts` and `assets/leaflet` | Bundled Inter font and Leaflet |

`MainActivity.java` is large. Splitting it into smaller classes is a welcome contribution.

## Translations

Text is chosen with the helper `tr(malay, english)` in `MainActivity.java`, which follows the
Android system language. To add another language, the cleanest route is to move the strings
into Android string resources (`res/values-xx/strings.xml`) and replace the `tr(...)` calls.
If you would like to do that, open an issue first so we can agree on the approach.

## Testing on different screens

The layout scales to the screen. Before sending a change that touches layout, check at least
these sizes with the Android Automotive emulator:

```
adb shell wm size 800x480
adb shell wm density 160
```

Repeat with `1920x720` at density `240` and `1280x800` at density `160`, then reset:

```
adb shell wm size reset
adb shell wm density reset
```

Confirm that the Now Playing, Weather and Prayer Times cards are fully visible in both themes.

## Pull requests

- Keep changes focused and describe what you tested.
- Match the existing code style and keep comments short and clear.
- By contributing you agree that your work is released under the MIT License.
