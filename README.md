# Jules's Free TV

An IPTV player with a channel guide that downloads its own listings. You sign in with your TV provider's server address, username and password, or an M3U link.

## Install it

| Your device | Instructions | File to install |
|---|---|---|
| Samsung TV (built for the 2021 Frame) | [Samsung install steps](iptv-player/INSTALL.md) | [JulesFreeTV.wgt](iptv-player/dist/JulesFreeTV.wgt) |
| Fire TV Stick, Fire TV Cube or Fire TV ([some newer sticks can't run it](android-tv/INSTALL.md#check-your-model-first)) | [Fire TV install steps](android-tv/INSTALL.md#on-a-fire-tv-stick-fire-tv-cube-or-fire-tv) | [JulesFreeTV-1.0.apk](android-tv/JulesFreeTV-1.0.apk) |
| Android TV, Google TV, Android phone or tablet | [Android install steps](android-tv/INSTALL.md) | [JulesFreeTV-1.0.apk](android-tv/JulesFreeTV-1.0.apk) |

To download a file, open its link and use the download button. The remote control buttons are listed at the end of the Samsung steps and partway through the Android ones.

## Work on the code

- [Samsung app](iptv-player/README.md), in `iptv-player/`
- [Android app](android-tv/source/README.md), in `android-tv/source/`

The Android signing key is not in this repository. If you fork the Android app, sign it with your own key; your build can't install as an update over the original.

## Licence

The project's own code is under the [MIT licence](LICENSE). Bundled third-party parts keep their own licences:

- Barlow and Righteous fonts: SIL Open Font License ([Samsung app copies](iptv-player/vendor/fonts), [Android app copies](android-tv/source/licenses))
- fflate: MIT, by Arjun Barrett ([licence](iptv-player/vendor/fflate.LICENSE))
- The Android app also includes open-source libraries under their own licences: AndroidX and Media3, Gson, and Glide.
