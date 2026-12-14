# TUNEX

Offline music player for Android by **NODE Development**. Plays the songs on your phone, no internet needed.

Download the APK from [Releases](https://github.com/nodedevfivem/tunex/releases).

## Building
GitHub Actions builds a signed APK on every push to `main` and publishes it to Releases.
- The version comes from `version.txt`. `0.x` versions are test builds (pre-releases); `1.0.0` is the public release.
- The signing key is stored in `signing/tunex.p12`, locked with the `KEYSTORE_PASSWORD` repository secret. Keep that password: every update must be signed with the same key.

Built with Kotlin, Jetpack Compose and AndroidX Media3. Android 8.0+.
