<div align="center">

# SAGA Mobile

**Your music library, offline on Android.**<br>
A private collection on your phone, and a remote for [Saga](https://github.com/ajozefczak/saga-player) on your computer.

[![Build](https://github.com/ajozefczak/SAGA-Mobile/actions/workflows/android.yml/badge.svg?branch=main)](https://github.com/ajozefczak/SAGA-Mobile/actions/workflows/android.yml)
[![Release](https://img.shields.io/github/v/release/ajozefczak/SAGA-Mobile?label=release&color=c3dca0&labelColor=17211b)](https://github.com/ajozefczak/SAGA-Mobile/releases/latest)
![Android 8 or newer](https://img.shields.io/badge/Android-8%2B-c3dca0?labelColor=17211b)

[**Download APK**](https://github.com/ajozefczak/SAGA-Mobile/releases/latest/download/SAGA-Mobile.apk) · [Guide](docs/GUIDE.md) · [Saga for Windows](https://github.com/ajozefczak/saga-player) · [Polski](README.pl.md)

<img src="docs/images/hero.webp" alt="SAGA Mobile: home, player, albums and desktop remote" width="100%">

</div>

## Highlights

- **Offline and private.** Music, covers and history live in Yggdrasil, a library stored only on your phone. No account and no server needed.
- **Sync from your computer.** Copy favorites, playlists, albums or everything from your Jellyfin library through Saga for Windows.
- **Remote for the desktop.** Control playback, volume and Saga TV on your computer from a full-screen remote.
- **The Saga look.** The same pages and themes as the Windows app, laid out for a phone: Listening Room, lyrics, equalizer, concerts and Canvas.
- **Plays in the background** with its own player in the notification panel: cover, progress, favorite and repeat.
- **Updates itself.** New versions install from inside the app.

<img src="docs/images/library.webp" alt="Album page, Listening Room and player" width="100%">

## Get started

You need Android 8 or newer with an up-to-date Android System WebView.

1. Download [**SAGA-Mobile.apk**](https://github.com/ajozefczak/SAGA-Mobile/releases/latest/download/SAGA-Mobile.apk) on your phone and open it.
2. Allow installation from your browser if Android asks.
3. Open **☰ → Yggdrasil** to import files, or sync from your computer.

Later versions install from **Settings → Updates**.

## Sync music from your computer

<img src="docs/images/sync.webp" alt="Desktop remote, choosing music and sync progress" width="100%">

1. In Saga for Windows open **Settings → Jellyfin → Mobile remote**, allow music downloads and choose **Enable for 2 hours**.
2. On the phone tap the computer icon, enter the address and code, then tap **Sync music**.
3. Pick favorites, playlists, albums or everything, and tap **Sync now**.

Later syncs copy only what is new, and an interrupted one continues where it stopped. Favorites sync both ways. Music that disappears from the computer stays on your phone.

Use trusted Wi-Fi only: music and the pairing code travel over unencrypted local HTTP. Your Jellyfin address and token never leave the computer.

<sub>Screenshots show the real interface with an invented sample library.</sub>

## Documentation

| | |
|---|---|
| [Guide](docs/GUIDE.md) | Importing, syncing, the remote, updates and known limits |
| [Development](docs/DEVELOPMENT.md) | Building, tests, signing and releases |
| [Saga for Windows](https://github.com/ajozefczak/saga-player) | The desktop player this app pairs with |

## Feedback

Found a bug or missing something? [Open an issue](https://github.com/ajozefczak/SAGA-Mobile/issues/new/choose).

## Credits

Built with [AndroidX Media3](https://developer.android.com/media/media3), [youtubedl-android](https://github.com/yausername/youtubedl-android), yt-dlp and FFmpeg. Manrope, DM Sans and Noto Symbols are used under the SIL Open Font License; see [licenses](licenses). SAGA Mobile is not affiliated with Jellyfin or YouTube.
