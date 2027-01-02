<p align="center">
  <img src="docs/images/hero.png" alt="Polpo Launcher: a home screen, floating windows over another, and a music player with the album covers in a row">
</p>

<p align="center">
  <img src="https://img.shields.io/badge/Android-8.0%2B-0E2E38" alt="Android 8.0 or later">
  <img src="https://img.shields.io/badge/version-1.48.1-0E2E38" alt="Version 1.48.1">
  <a href="LICENSE"><img src="https://img.shields.io/badge/licence-PolyForm%20Noncommercial-0E2E38" alt="Licence: PolyForm Noncommercial"></a>
</p>

# Polpo Launcher

**Type a command or the name of an app, and it opens.** Polpo is a home screen for Android phones with a terminal inside, and widgets, floating windows and side screens that all follow one theme.

[**Download the latest version**](../../releases/latest) · [What's new](CHANGELOG.md) · [Report a problem](../../issues)

<p align="center"><a href="docs/polpo-launcher.mp4"><img src="docs/images/tour.webp" width="320" alt="Overview: the music screen, windows opened by typing in the terminal, the weather growing to full screen over sea, city, forest and mountain, and one home in many themes"></a></p>

<p align="center"><sub>An animation made to show the app, not a screen recording. <a href="docs/polpo-launcher.mp4">Watch it in full quality</a>.</sub></p>

## Modern or Terminal

Two homes to start from. **Modern**, the default, is made of widgets: clock, weather, calendar, music and your favourite apps. **Terminal** is the command line, the notifications and a sidebar of commands.

Every part can be switched on or off in both, and mixed. Each one remembers how you left it, so you can go from one to the other in Customisation > Home layout without losing anything.

<p align="center"><img src="docs/images/modes.webp" alt="The two homes side by side: Modern with clock, weather, calendar, music and a row of apps, Terminal with notifications, a sidebar of commands and a prompt"></p>

## A command line that knows your phone

On the Terminal home it is always there. On the Modern one, tap an empty spot.

An app's name opens it. A command does the rest, and anything else can be searched on the web.

| Type | What happens |
| --- | --- |
| `notes`, `calendar`, `weather` | opens it in a floating window |
| `apps` | lists the apps |
| `map <place>` | opens the map |
| `remove <app>` | uninstalls the app |
| `custom` | opens the settings |
| `backup`, `restore` | saves all your settings to a file, and brings them back |

## Floating windows

Move them, resize them, keep several open. Minimise one and it waits on the edge of the screen, over any app you are using.

<p align="center"><img src="docs/images/windows.webp" alt="Floating windows over the Modern home: calendar and notes together, the terminal, and the settings"></p>

## A screen on each side

Swipe left or right from the home. Choose what each side shows: music, notifications, web search, weather, calendar or notes. Each has several styles, and can stand on your own wallpaper or photo, blurred, with a different one for each side.

<p align="center"><img src="docs/images/side-screens.webp" alt="Side screens: music player, calendar of the week, weather, notes and notifications"></p>

## Upright, on its side, unfolded

On a tablet, a foldable or a phone turned on its side, the home lays itself out again: hour and apps at the left, widgets on one even grid. Change it by hand and that shape of screen keeps its own arrangement.

<p align="center"><img src="docs/images/tablet.webp" alt="The home on a tablet: clock, calendar, apps, a beach landscape, weather, music and notes on an even grid"></p>

## One theme, everywhere

Widgets, windows, icons and side screens follow the same colours, with frosted glass if you like it. Pick a ready-made theme, build your own from five colours, or let the app make one from your wallpaper.

<p align="center"><img src="docs/images/colours.webp" alt="The same home in five colour themes"></p>

Paper, Mall 92, Cyberpunk, Comic and Pocket 89 go further, and redraw every widget, window and icon.

<p align="center"><img src="docs/images/themes.webp" alt="The same home in five special themes: Paper, Mall 92, Cyberpunk, Comic and Pocket 89"></p>

## Weather you can look at

Eleven animated landscapes, from a city to an arctic bay, under the sky outside your window. Rain, snow, fog, wind and the phase of the moon follow the real weather. The Vibes widget lets you choose the place, the weather, the hour, the colours and what shines in the sky.

<p align="center"><img src="docs/images/weather.webp" alt="Eight landscapes: beach at sunset with a campfire, city in the rain, arctic bay under the aurora, desert under a ringed planet, Japan at dawn, mountain in the snow, volcano at night, lake with a rainbow"></p>

## Install

1. Download the APK from the [latest release](../../releases/latest) on your phone and open it. Android may ask you to allow installs from your browser.
2. Open Polpo Launcher and choose your home. Then tap an empty spot and type `default` to make it your home screen.
3. Type `help` to see the permissions. Each one serves a feature, so you can grant only those you need.

The interface is in English. Release APKs are for ARM phones.

## Build from source

You need JDK 17 and the Android SDK (platform 34). Set the SDK path in `android/local.properties` (`sdk.dir=...`) or in `ANDROID_HOME`.

```
cd android
./gradlew assembleDebug
```

On Windows use `gradlew.bat`. The debug app installs next to the release one, as `io.github.spaghettotech.polpo.debug`.

`assembleRelease` makes an unsigned APK unless you give it a key. To sign with your own, write a properties file outside the project:

```
storeFile=release.keystore
storePassword=...
keyAlias=...
keyPassword=...
```

`storeFile` is relative to that file. Then add its path to `gradle.properties` in your user's `.gradle` folder:

```
polpo.signing=/path/to/keystore.properties
```

Never commit the key or its passwords.

## Permissions and privacy

The project has no server, account or analytics of its own. Most permissions serve one feature each and are asked for optional functions: notifications, contacts and calls, calendar, usage time, location, camera for QR codes, files, accessibility for solid windows over other apps, device administrator for locking the screen.

Some features contact outside services:

- Weather sends the position, rounded to about one kilometre, to Open-Meteo, and to the phone's own geocoder (usually Google's) for the name of the place. The approximate position can come from ip-api, over an unencrypted connection.
- The map loads its tiles from OpenFreeMap, which can tell the area being viewed. A search sends the place and your position to Photon. A route sends your position and the destination to OSRM.
- Shortly after the app starts, it downloads the map's library from unpkg and its style from OpenFreeMap, even if you never open the map. They are then kept on the phone.
- Ad blocking in the browser sends the names of the visited sites to AdGuard. It can be switched off.
- Web searches go to the chosen search engine. Search suggestions, off by default, come from DuckDuckGo.

Each service also sees your IP address, as any website does.

The QR scanner uses Google's ML Kit. Pictures are read on the phone and are not sent to Google, but ML Kit sends Google data about its use and performance, under [its own terms](https://developers.google.com/ml-kit/terms).

## Repository

- `android`: the app.
- `design`, `scratch`: scripts that generate artwork, fonts and presets.
- `docs`: the pictures on this page. The names, events and messages in them are made up, and the wallpapers are not part of the app.

## About

This app is developed through vibe coding: the code is written with AI. Expect rough edges, and please report the ones you find.

## Licence

[PolyForm Noncommercial 1.0.0](LICENSE): you may use, change and share this project for any noncommercial purpose. Selling it or using it commercially needs the authors' permission.

Required Notice: Copyright 2026 The Polpo Launcher authors

Fonts, libraries and online services keep their own terms, listed in [THIRD_PARTY.md](THIRD_PARTY.md).
