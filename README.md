# Jules's Free TV

An IPTV player with a channel guide that downloads its own listings. You sign in with your TV provider's server address, username and password, or an M3U link.

## Install it

| Your device | Instructions | File to install |
|---|---|---|
| Samsung TV (built for the 2021 Frame) | [Samsung install steps](iptv-player/INSTALL.md) | [JulesFreeTV.wgt](iptv-player/dist/JulesFreeTV.wgt) |
| Android TV, Google TV, Fire TV, Android phone or tablet | [Android install steps](android-tv/INSTALL.md) | [JulesFreeTV-1.0.apk](android-tv/JulesFreeTV-1.0.apk) |

To download a file, open its link and use the download button. The remote control buttons are listed at the end of the Samsung steps and partway through the Android ones.

## Work on the code

- [Samsung app](iptv-player/README.md), in `iptv-player/`
- [Android app](android-tv/source/README.md), in `android-tv/source/`

The Android signing key is deliberately not in this repository. Keep it backed up separately: every Android update must be signed with the same key.
