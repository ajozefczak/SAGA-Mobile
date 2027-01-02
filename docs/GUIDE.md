# Guide

## Import files

Open **☰ → Yggdrasil** and import recordings as **Music**, **Music videos** or **Concerts**. Wait for the summary before you close the app. Copies and their details are stored privately on the phone, and identical files are recognised by SHA-256 and skipped.

**Import from YouTube** takes one HTTPS address at a time and asks for confirmation. It needs a connection and depends on yt-dlp and on the video being available. Whole playlists are not supported. Only download content you have the right to download.

> [!IMPORTANT]
> Keep your original files. Uninstalling the app deletes its library.

## Sync from the computer

You need a version of Saga for Windows with phone sync. The steps are in the [README](../README.md#sync-music-from-your-computer).

- **Files.** The phone downloads the original files from Jellyfin with covers, tags and playlists. Formats it cannot play, such as ALAC or WMA, are converted by Jellyfin to 320 kbps MP3.
- **Repeat syncs.** Only new and changed files are downloaded. The sync runs in the background and shows its progress in a notification.
- **Favorites.** They sync both ways, and the side that changed since the last sync wins. This is the only thing the phone writes to Jellyfin.
- **Playlists.** They go from the computer to the phone. Changes to a copied playlist are replaced by the next sync. Playlists made on the phone are never touched.
- **Removed songs.** A song removed from the computer stays on the phone. A song removed from the phone returns if it still belongs to the music you selected.

## Remote

In Saga for Windows open **Settings → Jellyfin → Mobile remote** and enable it. On the phone tap the computer icon and enter the address and code. For Saga TV use **Saga TV → Remote** on the computer instead.

The remote shows a cover when the same song is in the phone's library. The phone remembers the address, but the code only until the app closes. Starting a new session on the computer replaces the previous one.

Use trusted Wi-Fi only: local HTTP does not encrypt the code, titles, commands or music. Stop the remote on the computer when you are done.

## Updates

**Settings → Updates → Check for updates.** Once a day the app also checks GitHub when it starts, which you can turn off, and shows a green arrow when a new version is ready. You always confirm the installation. Your library and settings stay.

Version 0.3 introduced a new application ID and a permanent signing key, so it installs beside 0.2 and older. Each has its own library: import your recordings again before you remove the old one.

## Known limits

- Music plays through WebView while the app is open and through Media3 in the background. Audio effects, video and visualisations do not carry over to the background.
- The SAGA player in the notification panel needs the notification permission. Without it Android shows its own media card.
- The SAGA player is there only while music plays in the background, not while the app is on screen.
- Playlists, tag corrections, lyrics, settings and history are stored in the app on this phone. There is no sync between phones and no support for several accounts.
- Some editing features need a recent WebView.
- This is an early version. Not every codec or desktop feature is guaranteed to work.
