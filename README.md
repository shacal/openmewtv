# OpenMewTV

**Experimental · Android TV · DVB-C and IPTV · [GPL-3.0-only](LICENSE)**

Created by [@shacal](https://github.com/shacal) with help from [contributors](CONTRIBUTORS.md).

Independent community project. No affiliation with Skyworth, Strong or the original TV app developers.

OpenMewTV aims to replace the stock TV software on the Skyworth 4K Hybrid STB
with a modern interface dedicated to live television. Cable TV (DVB-C) and IPTV
belong in one channel list and one programme guide. The interface stays focused
on watching TV, with no app launcher or streaming-service shortcuts.

The main reliability goals are to prevent black screens on cable channels,
reduce audio delays and dropouts, and resume the last channel after standby
without restarting a stream that is already playing.

[Set up the Android TV emulator](docs/tv-emulator.md) · [IPTV input](iptv-input/README.md)

[YAML channel example](tools/iptv-config/channels.example.yaml) · [XMLTV programme imports](tools/xmltv/)

## Try it or help test

Start with the [device index](DEVICES.md) and [Strong SRT423 guide](devices/strong-srt423.md).
RC1 was tested on the emulator and on a Strong SRT423 with HDMI disconnected.
The 1.0.0 pair has no verified HDMI picture, sound, CEC or physical remote
results. Keep the existing
TV input and recovery path available. No manufacturer firmware is distributed.

A device report is a useful first contribution. Include what worked, what
failed and what you could not test. Try one channel change, a guide round
trip and a standby cycle. Report picture and audio separately.

[Contribute](CONTRIBUTING.md) · [Contributors](CONTRIBUTORS.md) · [Security](SECURITY.md) · [Build and release](MAINTAINERS.md) · [Third-party notices](THIRD_PARTY.md)

## License

Original work is available under [GNU GPL version 3 only](LICENSE), without warranty.
See [NOTICE](NOTICE) and [third-party licenses](THIRD_PARTY.md) for exceptions.
Get the matching source ZIP alongside the APKs in each release.

## Android channel catalogue

Use Android's TV Input Framework, TV Provider and TvView for discovery and
playback. Accept compatible inputs without a manufacturer package allowlist.
Keep tuner drivers behind the Android interface and isolate device-specific
remote handling. Firmware and Android permissions still determine which
channels, listings and key events an app can access.

Keep favourites, ordering and visibility separate from provider data.
Identify a DVB service by input, network, transport and service ID, and an
IPTV channel by source and stable provider ID. A display number can change.
Prefer provider logos. For missing artwork, verify [Picons](https://github.com/picons/picons)
against the service identity before using a fallback. Check redistribution
rights before sharing artwork.

## Finnish programme guide

With Finnish selected, check bilingual events, missing translations,
feed refreshes and the first guide view after standby. When no matching
Finnish supplement exists, the original DVB or IPTV listing remains
available in its source language. A gap with no listing is labelled.

## 1.1.0 (player code 18, IPTV input code 5)

This version adds a [hybrid guide](docs/hybrid-guide.md) for DVB and IPTV,
translated menus and recovery options for stalled tuning on supported devices.

You can select OpenMewTV as the default HOME app in Android settings.
Installation leaves the existing default in place.

- OK opens the guide during playback or tunes a live selection. Enter digits or use CH±.
- Right opens the guide. Move between channels with Up/Down and programmes
  with Left/Right. Back closes it. MENU opens seven local calendar
  days and search. Search covers visible channel names, numbers and up to
  100 programme title matches. Select a result to focus it in the guide.
  OK on a future programme adds or removes a watch timer. A clock marks
  saved timers. Confirm before replacing a timer at the same time.
  The app warns 30 seconds before changing channels. Back cancels the
  switch in that notice. Timers use the listed start time even if a feed
  later changes. They only run while the app is active and the screen is
  interactive. Missed timers expire without waking the TV.
  The preview keeps
  the current channel until confirmation. By default Strong routes GUIDE to MewTV,
  so you can also press the blue button to open or close the guide if your
  remote sends it to the app.
- During a brief HOME transition, while the screen is
  interactive, the player holds audio focus for up to 150 ms to avoid a
  dropout. Stop, a noninteractive pause and focus loss take effect immediately.
- During playback, Up and Down change channels like CH+ and CH− on release.
- Use the channel editor button below the list to mark favourites, filter
  the guide and list, move stations up or down, or hide channels locally.
  TV settings include picture shape, app language on Android 13 and later,
  and reception. For DVB channels the reception menu forwards Teletext
  to the input and offers its setup activity when available. The input
  determines which pages and scan options exist.
- CAPTIONS and the tracks button below the list open the audio and subtitle
  panel. When subtitles are available, OK toggles between Off and a preferred
  subtitle. MEDIA_AUDIO_TRACK opens the same panel with focus on the selected
  audio track or the first available audio track. With no audio tracks,
  it opens just like CAPTIONS. The player remembers the chosen audio and
  subtitle language or subtitles off and requests matching tracks on tune.
- On inputs reporting time shift support use Play/Pause to pause or continue.
  Record asks before starting a foreground recording on a capable input.
  Press Record again to stop. Leaving the activity stops the recording.
  Storage belongs to the TV input. The IPTV input has no recording buffer.
- INFO shows the channel, current programme, progress and next programme.
  Left opens the channel list. MENU reveals viewing controls over live TV.
  Use Left/Right and OK for available tracks, channels, favourites and TV settings.
  Open IPTV → Import channels for a [one-time YAML upload](docs/iptv-import.md).
  Adjust the banner duration or hide the upcoming programme in TV settings.
  Back dismisses the overlay.
- Android supplies TV inputs and searchable video channels without a package
  allowlist. Local numbering and test labels are in app/res/raw/lineup.tsv.
  Optional extra rows in `.local/lineup.tsv` follow the same tab-separated format.
  The build merges them into generated resources and rejects conflicting entries.
  No DVB provider rows are modified. Register IPTV via the separate input.
- English is the default UI. The menus follow the system language or the one
  chosen in TV settings, from 70 languages. Finnish is maintained by hand. The
  other 68 are machine translations without native review, and corrections are
  welcome. In Finnish,
  the 15 mapped Finnish channels supplement Android listings with explicitly Finnish data
  from the [FI1 XMLTV feed](https://epgshare01.online/epgshare01/epg_ripper_FI1.xml.gz).
  A national download discloses the client IP to the host but sends no viewing
  history or channel selections. The app caches the feed privately for 12 hours,
  retaining up to 170 hours of upcoming listings in memory. The [hybrid guide](docs/hybrid-guide.md)
  keeps DVB and IPTV timings, fills gaps and supports extra XMLTV feeds in private builds.
- Android logos have priority. For a private build, optionally run
  `node tools/logos.mjs` and inspect .local/logos before building. The
  [community index](https://iptv-org.github.io/api/) does not grant rights
  to redistribute marks. No third-party logo files are tracked.

Adapted [AOSP Live TV](https://android.googlesource.com/platform/packages/apps/TV/+/4e256ebdeb1333af4f2b9832d61078965e4a672f/)
channel numbering, guide logic and remote handling are identified in the
source headers. See [Apache 2.0](app/res/raw/apache_license.txt). This
standalone client uses Android TvView and TV Provider. No manufacturer or
OpenTV source code is bundled.

Hold OK for two seconds to reopen a frozen channel. The optional accessibility
service handles GUIDE and TV on supported remotes and suppresses app shortcuts
delivered to it. Firmware can intercept keys before Android delivers them.

If the device's own tuner does not answer for 10 seconds, or only reports
tuning for 45 seconds, the same service can restart the device from Android's
power menu. A 10-second notice comes first and can be cancelled. The app does
not restart the device during its own recording, in the first two minutes after
boot, or within 30 minutes of the last restart or cancellation. It does not try
again until a channel has played. Without the service, or without Restart in
the power menu, the app only shows a message.

[Emulator observations and outstanding checks](docs/emulator-qa.md)

## Build and checks

Use Node.js 26, JDK 21, zip, Android SDK platform 34 and Build Tools 36.1.0.
Prepare the [pinned YAML parser](iptv-input/README.md#build-dependency) first.
Run these checks in Bash or Zsh from the repository root. Each build replaces
its module’s out directory. Keep signing keys, playlists, device logs, vendor
APKs and local settings outside version control.

~~~sh
node app/build.mjs --unsigned
javac --release 8 -d app/out/test app/src/{LogoLight,Channel,ChannelNumber,ChannelFilter,TrackChoice,RemoteKeys,RemoteShortcuts,Lineup,GuideLayout,GuideDays,WatchPlan,OneShot,FinnishXml}.java app/test/*.java
java -ea -cp app/out/test fi.rembo.openmewtv.LogoLightTest
java -ea -cp app/out/test fi.rembo.openmewtv.ChannelTest
java -ea -cp app/out/test fi.rembo.openmewtv.GuideLayoutTest
java -ea -cp app/out/test fi.rembo.openmewtv.GuideDaysTest
java -ea -cp app/out/test fi.rembo.openmewtv.LineupTest
java -ea -cp app/out/test fi.rembo.openmewtv.FinnishXmlTest
java -ea -cp app/out/test fi.rembo.openmewtv.RemoteKeysTest
java -ea -cp app/out/test fi.rembo.openmewtv.RemoteShortcutsTest
java -ea -cp app/out/test fi.rembo.openmewtv.TrackChoiceTest
java -ea -cp app/out/test fi.rembo.openmewtv.ChannelFilterTest
node app/test/locales.mjs
node --test iptv-input/test/check.mjs
~~~
