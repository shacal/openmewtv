# Develop with an Android TV emulator

Use a dedicated virtual TV with network access. No tuner, provider account,
personal playlist or hardware signing key is needed. The sample plays
[Apple's BipBop HLS test pattern](https://devstreaming-cdn.apple.com/videos/streaming/examples/bipbop_4x3/bipbop_4x3_variant.m3u8). It has sound and
a time counter but no broadcast schedule.

## Create a TV

Install Node.js 26, JDK 21, zip and the Android SDK command-line tools.
Set ANDROID_HOME to the SDK root. Run these commands in Bash or Zsh.
This example uses Apple Silicon. On other hosts select a compatible Android TV
ABI from `sdkmanager --list` and use the same package for both commands.

~~~sh
export PATH="$ANDROID_HOME/cmdline-tools/latest/bin:$ANDROID_HOME/platform-tools:$ANDROID_HOME/emulator:$PATH"
IMAGE='system-images;android-34;android-tv;arm64-v8a'
sdkmanager platform-tools emulator 'platforms;android-34' 'build-tools;36.1.0' "$IMAGE"
emulator -accel-check
avdmanager create avd -n OpenMewTV_API34 -k "$IMAGE" -d tv_1080p
emulator -list-avds
adb devices -l
~~~

Decline custom hardware if prompted. Reserve ports 5580 and 5581 for this
AVD. Use a fresh name if the default already exists. Finish any first-run
prompts on the emulator before testing.

## Enable keyboard and remote input

With the AVD stopped, open its config.ini in the AVD directory shown by
`avdmanager list avd`. Set the following values and cold boot the AVD.

~~~ini
hw.keyboard=yes
hw.dPad=yes
~~~

Click the emulator display and try the arrow keys and Enter. Then test
Extended Controls → Directional pad. If both fail while adb key events work,
check that `adb -s emulator-5580 shell dumpsys input` lists a keyboard such
as qwerty2. Restart the emulator after changing the hardware profile.

## Build both APKs

Prepare the [YAML dependency](../iptv-input/README.md#build-dependency).
Run from a clean checkout at the repository root.

~~~sh
node tools/build-debug.mjs
~~~

The script replaces the two output directories, generates a signing pair
in `.local/debug-signing/` on first use and verifies both APKs. Keep that
pair private and reuse it for updates. If Android reports a signing mismatch,
choose a fresh AVD or restore the original pair. Never uninstall an existing
installation to run these checks. Local artwork and lineup overrides can
be embedded in builds, so start with an empty checkout for shared examples.

## Run the development build

~~~sh
node tools/tv-emulator.mjs start --play --guide
~~~

The helper starts or reuses the named AVD, checks its identity, waits for boot,
installs both APKs with data preserved, grants listings access and registers
HLS Demo. It opens the list, tunes display channel 99 (provider number 999)
and opens the guide. Omit both flags to inspect the list. Append
`--avd NAME` to every start and stop command for a different AVD.
A first boot can take three minutes. If focus was delayed, enter 99 and
press OK, then Right. Use the camera button for screenshots.

The optional [browser remote](../tools/remote/) adds TV keys for testing.

## Check the Finnish guide

~~~sh
adb -s emulator-5580 emu avd name
adb -s emulator-5580 shell cmd locale set-app-locales fi.rembo.openmewtv --user 0 --locales fi-FI
adb -s emulator-5580 shell settings put system time_12_24 24
~~~

Check the moving preview, focus, logos and screen edges. With no listings,
expect **Ei ohjelmatietoja**. Follow the [IPTV and guide instructions](../iptv-input/README.md)
to populate the list. Reopen the guide and verify title, description, times
and the transition to the next event. Use Up/Down to browse and OK to tune.
Back should close the guide without restarting playback. Test English too.

~~~sh
node tools/tv-emulator.mjs stop
~~~

Stopping preserves the AVD data. A virtual TV cannot verify cable reception,
hardware decoder recovery, physical remote routing, HDMI audio or HDMI-CEC.
Check those separately on supported hardware after emulator tests pass.
