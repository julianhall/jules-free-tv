# Jules's Free TV

An IPTV player for Samsung TVs (Tizen 4 and later; built for the 2021 Frame, Tizen 6, Chromium 76). See INSTALL.md to put it on a TV.

Plain ES5 and CSS, with no build step for the app itself. Colours are at the top of `css/app.css`, and the name is in `js/brand.js` and `config.xml`.

| File | What it holds |
|---|---|
| `js/platform-tizen.js` | Everything Samsung-specific: remote keys, screen saver, AVPlay video |
| `js/engines.js` | The platform interface, and the browser and sample-channel video engines |
| `js/player.js` | Playback, freeze detection and restart, on-screen controls |
| `js/library.js`, `xtream.js`, `m3u.js`, `net.js` | Playlists and downloads |
| `js/epg.js` | XMLTV guide download and lookup |
| `js/screens.js`, `guide.js`, `settings.js`, `ui.js` | Screens, lists and dialogs |

- `node tools/build.js` writes the TV package and the browser preview to `dist/`.
- `node tests/run.js [folder]` runs the app in Chrome against a stand-in provider and a strict stand-in for AVPlay.
- `node tests/interrupt.js` covers dropped channels, stand-in videos and failed reconnects.
- `node tests/old-engine.js <chromium>` repeats the main steps on an old Chromium, such as 76.

Bundled: fflate (MIT), and the Righteous and Barlow fonts (SIL Open Font License).
