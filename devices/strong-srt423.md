# Strong SRT423 installation and recovery

**Experimental.** The installer updated a private, same-signer RC1 pair
in place on Android TV 14. Fresh installation and the public distribution
package still need hardware verification.

### Hardware observations (2026-12-27)

With HDMI disconnected, the previous DVB-C channel returned after update
and reboot. Android restored the default launcher and accessibility binding.
Injected keys opened the guide and track menus and switched channels.
IPTV video timestamps and audio counters advanced. A manual XMLTV import
populated the guide. Neither test establishes visible or audible HDMI output.

Two short standby cycles each produced one app tune and one TV session.
From the tune request, the decoder reported first display after 0.58 s and
2.14 s, and A/V sync after 3.53 s and 4.99 s respectively. On the second
cycle the H.264 decoder logged a timeout 369 ms before first display and
recovered without a second app tune. The TV input video callback preceded
both displays. Check actual HDMI playback, audio gaps, physical buttons,
CEC and longer standby before relying on 1.0.0 for daily viewing.

## 1. Prepare a recovery path

Schedule an interruption to viewing. Confirm you can open Android Settings
and the existing TV app. Record the current Home app, enabled accessibility
services, TV input, channel and installed versions privately. Keep the
original signed installers and any recoverable configuration. If you cannot
restore the prior setup, stop. A backup APK alone does not preserve app data.

Use Node.js 26 and current Android SDK Platform-Tools on macOS or Linux.
Obtain a trusted signed bundle and extract it to a new private directory.
The root must contain `SHA256SUMS`, `openmewtv.apk`, `iptv-input.apk` and
`devices/`. A source checkout alone is insufficient. Verify provenance and
signing certificates independently. The bundled hashes only check integrity.
Both APKs must share a signer and match any existing installation.

## 2. Authorize and identify the box

In Settings → System → About, select the Android TV OS build seven times
if developer options are hidden. Use a firmware-supported debugging method.
For wireless debugging on a trusted network, choose pairing with a code,
run `adb pair PAIRING_ENDPOINT` and enter the code at the prompt. Then run
`adb connect CONNECTION_ENDPOINT` using the main debugging screen's port.
Authorize only your computer. Stop if no supported connection is available.

From the extracted root, run `adb devices -l`. Copy the exact first field
of the intended row marked `device`. Keep the list private.

~~~sh
SERIAL='REPLACE_WITH_EXACT_SERIAL'
adb -s "$SERIAL" shell cmd package resolve-activity --brief -a android.intent.action.MAIN -c android.intent.category.HOME
adb -s "$SERIAL" shell pm path fi.rembo.openmewtv
adb -s "$SERIAL" shell pm path fi.rembo.etvinput
node devices/strong-srt423.mjs --serial "$SERIAL" --dry-run
~~~

Save the HOME result and note which packages already exist. The default
dry run checks the manifest, both APKs, ADB readiness, product
`HY4600_Strong`, Android 14 and API 34. Stop on any mismatch.

## 3. Install or update

~~~sh
node devices/strong-srt423.mjs --serial "$SERIAL" --apply
~~~

This requests one multi-package installation with replacement enabled.
It leaves HOME, permissions and accessibility choices to Android and the
viewer. If installation fails or times out, inspect both versions before
retrying. Never uninstall to bypass a signer mismatch or downgrade check.

## 4. Verify

~~~sh
adb -s "$SERIAL" shell dumpsys package fi.rembo.openmewtv | grep -E 'versionCode=|versionName='
adb -s "$SERIAL" shell dumpsys package fi.rembo.etvinput | grep -E 'versionCode=|versionName='
adb -s "$SERIAL" shell cmd package resolve-activity --brief -a android.intent.action.MAIN -c android.intent.category.HOME
adb -s "$SERIAL" shell am start -n fi.rembo.openmewtv/.MainActivity
~~~

1. Compare both versions with the bundle. For 1.0.0 expect player code
   17 and input code 4. Confirm HOME still resolves to the previous app.
2. Allow TV listings if prompted. Check an existing channel for moving
   video and audible sound. Leave provider registrations intact.
3. Press OK to open the guide. Browse with arrows, check the live preview,
   then press Back. Test physical GUIDE and TV separately. Optional remote
   filtering requires explicit accessibility approval in Android Settings.
4. With the viewer's agreement, test standby and wake. Check the last
   channel, sound, picture and remote response. Record failures separately
   for cable and IPTV. Restore the original channel.

## 5. Roll back

1. Open Settings. Restore the recorded Home app first if it changed.
   Restore the previous accessibility choices and launch the prior TV app.
   Verify the original input, channel, audio and remote controls.
2. For an update, leave data intact and obtain a compatible, same-signer
   recovery build with an acceptable version code. Use its verified bundle.
   Android may block an older APK. Avoid forced downgrades and data clearing.
3. For a fresh install only, remove newly added apps through Settings →
   Apps if you accept losing their data. Removing the IPTV input can delete
   its channels and listings. Keep pre-existing packages and tuner services.
4. Restore the original debugging settings, revoke temporary authorizations
   and check that Home and live TV still work.
