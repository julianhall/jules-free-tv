# Jules's Free TV for Android TV

Native Android app (Java, Media3 ExoPlayer). Runs on Android 6 or later: Android TV, Google TV, Fire TV, phones and tablets.

- `app/src/main/java/com/julesfreetv/player/core/`: playlist, Xtream, XMLTV guide and hang detection. Plain Java, no Android.
- `app/src/main/java/com/julesfreetv/player/`: screens, player and storage.
- `Vpn.java`, `VpnActivity.java`, `VpnAddActivity.java`: the built-in VPN, using WireGuard's Android library (Apache 2.0). It needs Android 7; on Android 6 the option is hidden.
- `design/`: source of the launcher banner, icon and wordmark. Run `render.js` after changing `art.html`.

## Build

Needs JDK 17 or later, the Android SDK (platform 36) and Gradle 8.14. Hosts: dl.google.com and Maven Central.

    gradle testDebugUnitTest assembleRelease

The result is `app/build/outputs/apk/release/app-release.apk`.

## Signing

Copy `../signing/keystore.properties` into this folder first. Every update must be signed with the same key, or Android
refuses to install it over the old version. Never publish the `signing` folder. Raise `versionCode` in `app/build.gradle` for each release.

`app/proguard-rules.pro` keeps the field names of saved playlists. Removing that rule breaks everyone's saved login on update.
