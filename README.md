# Luma for Android

[![Latest Release](https://img.shields.io/github/v/release/ico154551-commits/Telegram-Android?label=download&color=3b82f6)](https://github.com/ico154551-commits/Telegram-Android/releases/latest)
[![Platform](https://img.shields.io/badge/platform-Android%20(arm64--v8a)-22c55e)](https://github.com/ico154551-commits/Telegram-Android/releases/latest)
[![License](https://img.shields.io/badge/license-GPLv2-64748b)](LICENSE)

**Luma** is an unofficial open-source Android client using the [Telegram API](https://core.telegram.org/api).
It is an independent fork of [Telegram for Android](https://github.com/DrKLO/Telegram), distributed under the [GNU GPL](LICENSE).
Luma supports official sponsored messages and adds no advertising network or paid subscription of its own.

> **Русский:** Luma — неофициальный open-source клиент Telegram для Android с переработанным стеклянным интерфейсом (Liquid Glass / Outlined / Soft Cards / Airy Minimal), студией кастомизации, зимней темой (гирлянда, лёгкий снег, обои), каруселью папок и разделом музыки. Готовый APK без пароля — в [Releases](https://github.com/ico154551-commits/Telegram-Android/releases/latest).

## Download

- **Android installer (ARM64 APK):** Download **`Luma-arm64-v8a.apk`** from the [latest release](https://github.com/ico154551-commits/Telegram-Android/releases/latest).
- **Source code:** Clone the active [`dev` branch](https://github.com/ico154551-commits/Telegram-Android/tree/dev) with submodules:

```bash
git clone --branch dev --recurse-submodules https://github.com/ico154551-commits/Telegram-Android.git
```

## Screenshots

<p align="center">
  <img src="docs/screenshots/settings.jpg" width="30%" alt="Settings with glass cards and winter garland" />
  <img src="docs/screenshots/wallpaper_editor.jpg" width="30%" alt="Main Screen live wallpaper editor" />
  <img src="docs/screenshots/mod_settings.jpg" width="30%" alt="Mod settings" />
</p>

## Key Features

- **Custom Interface Studio:** Live preview and presets (`Liquid Glass`, `Neo Cards`, `Hyper Minimal`, `Contour Glass`, `Soft Capsule`, `Apple Frost`, `AMOLED Stealth`, `Daylight Silk`, `Aura`).
- **Redesigned Chat List & Search:** Airy glass, outlined, soft tonal, and minimal row styles, matching pinned Archive card, glass search bar, and high-contrast unread badges.
- **Refined Settings & Navigation:** Full-width frosted settings cards, aligned quick shortcuts, floating translucent bottom dock, and folder carousel.
- **Winter / New Year Theme:** Optional twinkling header garland with subtle glow, lightweight ambient snowfall, and updated `Aurora` / `Cabin` winter wallpapers.
- **Music & Utilities:** Built-in Music folder (Audius, Apple Music, SoundCloud links via [oEmbed](https://developers.soundcloud.com/docs/oembed)) and optional gift preview (uses a readable bio marker only after explicit confirmation).

## Notes & Architecture

- Music searches go to the selected service only when you submit them. Audius and Apple Music show results in Luma; SoundCloud handles search and playback on its own site or app.
- See the [Luma code layout and update guide](Tools/mod/architecture.md) before integrating upstream changes.

## Building Luma

Use the `dev` branch, JDK 21, Android SDK 36, NDK 27.2.12479018, and your own [Telegram application credentials](https://core.telegram.org/api/obtaining_api_id).
The [ARM64 workflow](.github/workflows/build.yml) uses `APP_ID` and `APP_HASH` for the application and `APK_PASSWORD` strictly for private APK signing.
Read the [Telegram API Terms](https://core.telegram.org/api/terms) and [security guidelines](https://core.telegram.org/mtproto/security_guidelines) before distribution. Include the Telegram API disclosure in store descriptions and supply the corresponding source for the version you distribute.

## Upstream project notes

## Creating your Telegram Application

We welcome all developers to use our API and source code to create applications on our platform.
There are several things we require from **all developers** for the moment.

1. [**Obtain your own api_id**](https://core.telegram.org/api/obtaining_api_id) for your application.
2. Please **do not** use the name Telegram for your app — or make sure your users understand that it is unofficial.
3. Kindly **do not** use our standard logo (white paper plane in a blue circle) as your app's logo.
3. Please study our [**security guidelines**](https://core.telegram.org/mtproto/security_guidelines) and take good care of your users' data and privacy.
4. Please remember to publish **your** code too in order to comply with the licences.

### API, Protocol documentation

Telegram API manuals: https://core.telegram.org/api

MTproto protocol manuals: https://core.telegram.org/mtproto

### Compilation Guide

**Note**: In order to support [reproducible builds](https://core.telegram.org/reproducible-builds), this repo contains dummy release.keystore,  google-services.json and filled variables inside BuildVars.java. Before publishing your own APKs please make sure to replace all these files with your own.

You will require Android Studio 2025.1.4, Android NDK 27.2.12479018 and Android SDK 36.

1. Clone the Telegram source code with its submodules:
   ```bash
   git clone --recursive --shallow-submodules https://github.com/DrKLO/Telegram.git Telegram
   ```
   In case you forgot the `--recursive` flag, change to the `Telegram` directory and run:
   ```bash
   git submodule init && git submodule update --init --recursive --depth=1
   ```
2. Copy your release.keystore into TMessagesProj/config
3. Fill out RELEASE_KEY_PASSWORD, RELEASE_KEY_ALIAS, RELEASE_STORE_PASSWORD in gradle.properties to access your  release.keystore
4.  Go to https://console.firebase.google.com/, create two android apps with application IDs org.telegram.messenger and org.telegram.messenger.beta, turn on firebase messaging and download google-services.json, which should be copied to the same folder as TMessagesProj.
5. Open the project in the Studio (note that it should be opened, NOT imported).
6. Fill out values in TMessagesProj/src/main/java/org/telegram/messenger/BuildVars.java – there’s a link for each of the variables showing where and which data to obtain.
7. You are ready to compile Telegram.

### Localization

We moved all translations to https://translations.telegram.org/en/android/. Please use it.
