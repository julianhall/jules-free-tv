# Install Jules's Free TV

Works on Android TV, Google TV, Fire TV, and Android phones and tablets (Android 6 or later). It does not install on Samsung TVs or on Fire TV Sticks that run Vega OS (see below).

## On a Fire TV Stick, Fire TV Cube or Fire TV

### Check your model first

Some newer sticks run Amazon's Vega OS, which cannot install Android apps. These won't work:

- Fire TV Stick 4K Select (2025)
- Fire TV Stick HD, 2nd generation (2026)
- Fire TV Stick 4K, 3rd generation (2026)

Names repeat between old and new models, so check on the device. Open **Settings > My Fire TV > About** and find the software version. You need **Fire OS 6 or later**. If it says only "OS", without "Fire", it is Vega OS and the app can't be installed.

On a TV with Fire TV built in, **My Fire TV** is called **Device & Software** here and in the steps below.

### Install with the Downloader app

1. On the Fire TV, search the Appstore for **Downloader** (by AFTVnews) and install it.
2. Go to **Settings > My Fire TV > Developer Options**. If it isn't there, open **About**, select the first item (your device's name) seven times, then press Back.
3. Choose **Install Unknown Apps** and turn on **Downloader**. On older models, turn on **Apps from Unknown Sources** instead.
4. Open Downloader. If it asks for access to files, choose **Allow**.
5. Enter this address exactly, including capital letters, and select **Go**:

   ```
   https://github.com/julianhall/jules-free-tv/raw/main/android-tv/JulesFreeTV-1.2.apk
   ```

   Amazon's Fire TV phone app has a keyboard, which is easier than typing with the remote.
6. When the download finishes, choose **Install**, then **Done**. Downloader then offers to delete the installer file, which is safe.
7. Open Jules's Free TV from your apps and enter the server address, username and password from your TV provider, or your M3U link.

**Downloader isn't in the Install Unknown Apps list?** Some Fire TVs had a bug that hid it in 2026. Go to **Settings > My Fire TV > About > Check for Updates**, restart the Fire TV, open Settings, wait a minute and look again.

## On an Android TV or Google TV

1. Put `JulesFreeTV-1.2.apk` on a USB stick, or send it from a phone with an app such as Send Files to TV.
2. Open it on the TV with a file manager app.
3. The TV asks whether to allow apps from this source. Allow it, go back, and choose Install.
4. Open Jules's Free TV and enter the server address, username and password from your TV provider, or your M3U link.

The Downloader app also works here, with the same address as in the Fire TV steps.

## On a phone or tablet

Open the APK file, allow installs from that app when asked, and choose Install.

## Use a VPN (version 1.1)

The app has its own VPN switch, for Android 7 or Fire OS 6 and later. It works with NordVPN, and with any provider that offers WireGuard files. It uses your own VPN subscription.

1. In the app, open **Settings > VPN > Add a server**. Leave that screen open.
2. On a phone or computer, log in to your Nord Account and choose **NordVPN**. Under **Advanced settings**, choose **Set up NordVPN manually**. Pick a country and server, choose **WireGuard**, and download the file.
3. On the same Wi-Fi, scan the code on the TV, or type the address shown under the steps. Choose the file and select **Send to TV**.
4. On the TV, choose **Turn VPN on**. The first time, Android asks for permission. Choose OK.

Repeat the steps to add more countries. Two settings are worth knowing:

- **Connect when the app opens** waits for the VPN before loading anything from your TV provider.
- **Use the VPN for** is set to this app only. Change it to cover the whole device.

Android runs one VPN at a time, so turning this on switches off the NordVPN app, and the other way round. Treat the file like a password, because it contains your private VPN key. It is sent over your home network without encryption, so don't use this step on public Wi-Fi.

## Remote buttons

| While watching a channel | |
|---|---|
| Up / Down | Next or previous channel |
| OK | Show what's on. Press again for the channel list |
| Left | Channel list |
| Right, or hold OK | Audio, subtitles, picture size, favourites, restart stream |
| Numbers | Go to that channel |

| While watching a movie or episode | |
|---|---|
| OK | Pause or play |
| Left / Right | Skip 10 seconds. Hold to skip faster |
| Up | Audio, subtitles, picture size |

In lists, hold OK to add something to favourites.

## If a stream hangs

The app restarts it by itself after about 10 seconds. You can change that time in Settings.

Some providers switch to a "stream will resume shortly" video when a channel drops, and never switch back. From version 1.2 the Android app looks for signs of that and reloads the channel. To turn this off, change **Settings > Reload interrupted channels**. If a channel still gets stuck, **Settings > Playback log** shows what the app noticed. It contains no logins or addresses.
