# Put Jules's Free TV on your Frame

You need a Windows, Mac or Linux computer on the same network as the TV, and a free Samsung account. Samsung only installs apps signed for your own TV, so the installer below signs it for you.

1. **Find your computer's IP address.** It looks like 192.168.1.20.
2. **Turn on Developer Mode on the TV.** Open Apps, then App Settings, and enter 12345 with the remote or the on-screen keypad. Switch Developer Mode on, type your computer's IP address, and press OK.
3. **Restart the TV.** Unplug it for 15 seconds, or hold the power button until it restarts. "Develop Mode" now shows at the top of Apps.
4. **Install the app.** Download Apps2Samsung from https://github.com/Jellyfin2Samsung/Samsung-Jellyfin-Installer, a free community tool that is not made by Samsung. Open it, pick your TV, choose your own file, and select `JulesFreeTV.wgt`. Sign in to Samsung when it asks.
5. **Open Jules's Free TV** from Apps and enter your server address, username and password. An M3U link works too.

If the TV is not found, check the IP address from step 2. Some TVs show it reversed, and typing it reversed fixes that.

Samsung's own route also works: install the "Tizen TV" extension (tizensdk.tizentv) in VS Code, create a Samsung certificate with its Certificate Manager, open this folder, and run "Build Signed Package" and then "Launch Application".

## Remote control

| Where | Button | What it does |
|---|---|---|
| Watching live TV | OK | Controls: guide, favorite, start over, audio, subtitles, picture size, sleep timer |
| | Up, Down or CH | Change channel |
| | Left | Channel list. Left again changes category |
| | Back | Return to the menus. The channel keeps playing in the corner |
| Watching a film | Left, Right | Skip 10 seconds |
| Guide | OK | Watch what is on, or see options for a later programme |
| | Left from now | Channel name. OK there changes category or day, and opens earlier programmes |
| Any screen | Left | Menu |
