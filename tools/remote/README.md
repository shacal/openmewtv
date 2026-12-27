# OpenMewTV emulator remote

Use Node 26 and current Android SDK Platform Tools. No npm installation is
needed. Start the intended AVD separately and bring OpenMewTV to the foreground.
Run one command from the repository root.

```sh
# OpenMewTV_API34 on emulator-5580
node tools/remote/server.mjs

# TestTV on emulator-5586
node tools/remote/server.mjs --port 5586 --avd TestTV
```

Open the printed URL in a browser on the same machine. The browser port is
chosen automatically. Keep the terminal open and use Ctrl+C to stop.
Finnish is selected when the browser's primary language is Finnish.
Other languages get English.

| Key | Action |
| --- | --- |
| Arrows | Move |
| Enter | OK, or activate the focused button or shortcut summary |
| Tab, Shift+Tab, Space | Navigate and activate page controls |
| Esc or B | Back |
| G | Guide via Right during playback. Inside the guide this moves right. |
| T, M, I | TV, menu, info |
| +/− or PageUp/PageDown | Channel up/down |
| C, A | Captions, audio |
| 0–9 | Channel digits |

The first press checks connectivity. “Sent” means adb accepted the command.
Android sends keys to the foreground app. If offline, check the AVD and SDK,
then press again. Failed presses clear queued keys. After a server restart,
open the new terminal URL.

Use an even emulator port from 5554 through 5588. For a non-default port, specify the AVD name too. The server uses the SDK under
`ANDROID_HOME`, then `ANDROID_SDK_ROOT`, then `~/Library/Android/sdk`.
It clears adb server and serial overrides like [the emulator helper](../tv-emulator.mjs).
Before every key it checks for one online non-USB emulator entry with a
transport ID and checks the exact AVD name using `emu avd name`. The input
command targets that transport ID. A mismatched name blocks the press.

The server binds to 127.0.0.1 and checks Host. Only POST /key accepts
commands, with the exact Origin, a random session token from the page and
a single allowlisted name in the body. Keep it local. Other processes on
the same machine can read the page and use the remote.

Run `node --test tools/remote/remote.test.mjs` for in-memory checks with
a fake adb. No listening port or device is needed.
