<p align="center">
  <a href="README.md">简体中文</a> · <a href="README_TW.md">繁體中文</a> · English
</p>

<p align="center">
  <img src="app/src/stremio/res/drawable-nodpi/app_logo_wordmark_wrain.png" alt="WrainTV" width="340" />
</p>

<p align="center">
  <img src="https://img.shields.io/badge/Platform-Android%20TV-3DDC84?logo=android&logoColor=white" alt="Android TV" />
  <img src="https://img.shields.io/badge/Android-7.0%2B-3DDC84?logo=android&logoColor=white" alt="Android 7.0+" />
  <img src="https://img.shields.io/badge/Stack-Kotlin%20%C2%B7%20Compose-7F52FF?logo=kotlin&logoColor=white" alt="Stack" />
  <img src="https://img.shields.io/badge/License-GPL--3.0-green" alt="License" />
  <a href="https://github.com/wrain/WrainTV/releases"><img src="https://img.shields.io/github/v/release/wrain/WrainTV?label=Release&logo=github&color=7F52FF" alt="Latest Release" /></a>
</p>

---

<p align="center">
  <a href="#screenshots">Screenshots</a> · <a href="#music-experience">Music Experience</a> · <a href="#features">Features</a> · <a href="#download">Download</a> · <a href="#credits">Credits</a>
</p>

**WrainTV** is a video and music player built for Android TV. It reimagines the big-screen look and remote-control interaction in the Nuvio style, powered by a mature playback core and spider runtime. Beyond smooth on-demand and live TV playback, it offers a dedicated immersive music player, synced scrolling lyrics, and clean, pop-free audio.

## Screenshots

### Home & Appearance

|                                                |                                                       |                                                        |
| :--------------------------------------------: | :---------------------------------------------------: | :----------------------------------------------------: |
|                     **Home**                     |                   **Cinematic Mode · Auto on Idle**                   |                    **Appearance · Wallpaper & Theme**                    |
| <img src="docs/screenshots/home.png" alt="Home"> | <img src="docs/screenshots/cinematic.png" alt="Cinematic mode"> | <img src="docs/screenshots/appearance.png" alt="Appearance settings"> |

### Music Experience

|                                                               |                                                                   |
| :-----------------------------------------------------------: | :---------------------------------------------------------------: |
|                 **Music Player · Synced Lyrics**                  |                              **Playlist**                             |
| <img src="docs/screenshots/music_player.png" alt="Music player with scrolling lyrics"> |    <img src="docs/screenshots/music_playlist.png" alt="Music playlist">   |
|                          **Music Site Support**                         |                          **Music Cards · Continue Watching**                          |
|       <img src="docs/screenshots/music_home.png" alt="Music channel">      | <img src="docs/screenshots/continue_watching.png" alt="Continue watching music cards"> |

## Music Experience

A dedicated listening experience built for remote-controlled TVs:

- **Automatic music mode**: Audio links and music entries open a dedicated player
- **Online lyrics**: Multi-source matching for synced lyrics
- **Big-screen scrolling lyrics**: Active line highlighted and centered as it plays

## Features

### Interface & Navigation

- **Custom wallpaper**: Set a background wallpaper with 9 theme colors, font sizes, and font choices, all applied instantly
- **Cinematic home**: Full-screen poster carousel and an idle-triggered cinematic mode with configurable timeout
- **Remote-first**: Unified directional navigation, focus memory, edge wrapping, and back-stack behavior
- **Sidebar navigation**: Reorderable and hideable entries for Home, VOD, Live, Search, Watchlist, Connect, and Settings
- **Unified card details**: Continue Watching, Watchlist, and History cards consistently show the music badge, source badge, notes, and playback progress

### Live TV & Extensions

- **Live TV**: Grouped channel lists, EPG, channel favorites, and line switching
- **Runtime modules**: Install Python, QuickJS, Node.js, mpv, and other modules on demand for an extensible spider ecosystem
- **Cross-device**: Web-based remote search and push, a standalone remote, and DLNA casting/receiving
- **File management**: Resumable uploads, renaming, and file moving from the web interface

### Privacy & Updates

- No data sources are preconfigured; all configuration is added by the user
- Auto-start on boot can be disabled to avoid background presence
- Automatic update checks with a prompt and one-click install for new versions

## Download

Download the latest build from [Releases](https://github.com/wrain/WrainTV/releases) and pick the package matching your device architecture:

| Package                      | Architecture           |
| :------------------------ | :----------------- |
| `WrainTV-armeabi_v7a.apk` | 32-bit (armeabi-v7a) |
| `WrainTV-arm64_v8a.apk`   | 64-bit (arm64-v8a)   |

Requires Android TV 7.0 (API 24) or higher.

## Tech Stack

- **UI**: Kotlin, Jetpack Compose, TV Material 3
- **Playback**: Media3, mpv, ExoPlayer, custom PCM audio processing pipeline
- **Images & Data**: Coil, TMDB, Gson
- **Build**: Gradle, Android SDK

## Credits

This project builds on the following open-source work:

- [FongMi/TV](https://github.com/FongMi/TV) — playback core and spider ecosystem
- [NuvioTV](https://github.com/NuvioMedia/NuvioTV) — UI design and interaction patterns
- [CatVodSpider](https://github.com/FongMi/CatVodSpider) — spider development examples
- [Media3](https://developer.android.com/media/media3) and [mpv](https://mpv.io/) — playback engines
- [LRCLIB](https://lrclib.net/) — open lyrics database
- [TMDB](https://www.themoviedb.org/) — movie metadata and poster images (This product uses the TMDB API but is not endorsed or certified by TMDB.)

## License

Licensed under [GPL-3.0](LICENSE.md). You may freely use, modify, and distribute it, provided you keep the same license and include the source code.

## Disclaimer

This project is for personal learning and technical research only. Please comply with local laws and regulations and support official releases. The project does not provide any media sources; all content comes from data sources configured by the user, and the author is not responsible for user activity.
