# TUNEX

Offline music player for Android by **NODE Development**. Plays the songs on your phone — no internet needed.

Download: **[TUNEX.apk](https://github.com/nodedevfivem/tunex/releases/latest/download/TUNEX.apk)** (always the newest version) · [all releases](https://github.com/nodedevfivem/tunex/releases)

## Features
- **Player:** background play, lock-screen & notification controls, queue, shuffle/repeat, speed & pitch, neon visualizer, volume leveler, pocket lock, smart headphones.
- **Library:** songs, albums, artists, folders, A–Z scroller, search, Add folder, Open with TUNEX, info & cover editor, duplicate cleaner, hidden folders.
- **Playlists:** favorites, smart mixes, private playlists (PIN/fingerprint), song memories, QR playlist sharing.
- **Sound:** equalizer, bass boost, sleep timer, ringtone cutter.
- **Looks:** 8 themes + custom theme maker, home-screen widget, floating bubble.
- **Modes:** synced lyrics, Videoke, Driving + car auto-mode, Workout (BPM), Audiobooks, music alarm, sleep sounds.
- **Together:** Jam Mode — phones on the same hotspot/Wi-Fi play in sync.
- **Stats & sharing:** TUNEX Recap, badges, story clips, backup & restore.
- **When online (optional):** auto lyrics (LRCLIB), covers (iTunes Search), update checker.

## Building
GitHub Actions builds a signed APK on every push to `main` and publishes it to Releases.
- The version comes from `version.txt`. `0.x` versions are test builds (pre-releases); `1.0.0` and up are public releases.
- The signing key is stored in `signing/tunex.p12`, locked with the `KEYSTORE_PASSWORD` repository secret. Keep that password: every update must be signed with the same key.

Built with Kotlin, Jetpack Compose and AndroidX Media3. Android 8.0+.
