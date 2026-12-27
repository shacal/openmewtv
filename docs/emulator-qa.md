# Development checks on Android TV API 34

Local development run, 2026-12-27. No release or hardware acceptance.
The player and TV input were updated in place after matching each signing
certificate. Existing channels and listings were used. No setup broadcast,
provider writes, force-stop or second emulator were needed.

## Reproduction and observations

- Run the README checks and the input and import suites with Node test
  concurrency set to one. The guide day test covers 23- and 25-hour local
  days, the end of day seven, simultaneous timers, cancellation and expiry.
  The editor test covers movement and boundary handling. The input simulation
  checks track type mismatches, bad IDs, audio selection, timed text and Off.
- On a playing channel open the guide, press MENU and move down one day.
  The picker showed seven dates including the new year. A programme spanning
  midnight remained visible. Search by station name returned three stations.
  A partial title returned the corresponding programme, time and channel.
  Listing coverage depends on the source. A full seven-day feed was not verified.
- In an isolated test build, substitute two consecutive in-memory entries
  for a second station in GuideLoader.query. Place the boundary 43 seconds
  after the first query. Keep provider storage untouched. Select the future
  entry and press OK. The guide showed the clock. The countdown was observed
  at 26 seconds. Cancel removed the clock. Scheduling again showed 18 seconds.
  With the notice left open, the player tuned at the boundary. The first
  video callback followed the tune by 1.56 seconds. This measures a callback,
  not display or audio latency. The normal build replaced this fixture.
- Select English in TV settings and reopen the day picker. The system
  reported en-US and the picker showed English dates. Finnish was restored.
  The picture menu offered automatic, 4:3 and 16:9. Actual source geometry
  and caption scaling need visual checks on representative streams.
- On an IPTV input without tuner data the reception panel reported
  unavailable strength and omitted scan. Teletext, pause and record reported
  unavailable. The stream played but the track picker reported no selectable
  tracks. Simulated tracks do not establish end-to-end caption support.

## Pending joint and source checks

Verify DVB signal changes, setup return and rescan, interactive teletext,
multiple audio languages, timed captions, aspect on anamorphic material,
pause/resume and storage of a real recording with a supporting input.
Check loss of tuner resources, physical remote routing, HDMI audio, CEC,
standby, decoder recovery and lip sync together. Test overlapping timers
and sleep through a timer boundary. No wake alarm is registered.
See the [IPTV player evaluation](iptv-player.md) for engine comparisons
that still need builds and measurement.

## 1.0-rc1 final pair

The player (16) and input (3) were signed locally and updated in place.
Pulling each installed APK and comparing it to the candidate gave identical
bytes. First video followed the initial tune by 1.21 seconds. A new launch,
live OK and guide navigation left the healthy session running. The remote
service was bound. Blue and the OPEN_GUIDE and LIVE_TV actions worked.
Injected GUIDE and TV keys did not switch views in this run.

The [one-time importer](iptv-import.md) accepted one POST for TV review,
refused a repeat, focused Cancel on a two-channel preview and rejected
an empty channel list. No prepared provider registrations were changed.
Before the final build, a separate test build routed the input review
and apply operations to an in-memory provider and isolated preferences.
TV approval succeeded there. English Cancel and Finnish approval were
exercised. A real provider write, recovery across process death and a
second LAN host remain unverified.

Ten player JVM test programs and 16 Node tests passed. The input simulation
covers stale plans, omitted rows, conflicting numbers, invalid YAML,
partial batch failure and preference commit failure. OneShotTest ran
inside the emulator. It uses loopback only and checks that a withheld
body does not keep the port open, simultaneous senders produce one result,
invalid lengths consume the token, attempts are bounded and cancellation
and expiry close sockets.

## RC1 follow-up on the signed pair, 2026-12-27

Both installed APKs matched the frozen files byte for byte before and after
testing. The frozen checksums passed. Tests used only the existing API 34 TV
emulator, short intervals and the original registrations.

### Resume and session checks

| Check | Observation |
| --- | --- |
| D-pad Center from live video, then Center on the live listing | The guide opened and closed. The TV input session ID stayed the same. |
| Sleep and wake with the channel checked immediately before sleep | Power reported Awake → Asleep → Awake. The guide showed the same station on return. The app released focus and stopped. No active audio track remained asleep. One new tune delivered a video callback after 1.107 s. |
| Recreate the player by reinstalling the identical signed APK in place | The PID changed, the prior station returned, accessibility rebound and one tune reached first video in 1.089 s. This exercises package replacement. Low-memory process eviction remains untested. |
| Sleep with the import listener armed | The previous port refused connections after wake. The import dialog did not reopen. The original station returned with one tune and a video callback after 1.723 s. |

After wake the TV input dump showed one session. Android reported a started,
unmuted input MediaPlayer with audio focus held by the player. AudioFlinger
showed one active 44.1 kHz track for that input process. Its server counter
advanced between samples, as did SurfaceFlinger presentation timestamps for
the video surface. No second active stream was visible in the samples.
These measurements do not establish audible output, lip sync or a lack of
brief dropouts. Earlier uncontrolled samples contained channel changes
before the tested transition. Their cause was not established. The controlled
repetitions checked the channel immediately on both sides of the transition.

### Remote routing

D-pad Center (including the dpad input source), Right, Blue, OPEN_GUIDE
and LIVE_TV worked. Injected GUIDE from live and TV from the guide did
not switch the view. Console EPG and TV events also failed to switch it.
Console OK was not a reliable control, whereas Android DPAD_CENTER worked.
The accessibility service was enabled and bound, input filtering was on
and the player window had focus. The emulator window policy registered both
GUIDE and TV with the system TV app's GlobalKeyReceiver. The input queue
recorded key events, but this does not prove delivery to the activity or
accessibility service. No app failure was isolated that would warrant
changing remote mappings. Physical key delivery remains open.

### Import and isolation

Recreating the player during a two-item review discarded the pending
confirmation. The default focus was Cancel and the same request could not
be submitted again. No change was approved against the prepared provider.
A temporary test-only package ran an unchanged copy of the signed input's
classes.dex with an in-memory ContentProvider and preferences. Review,
approved insert, rejection of a stale plan, unchanged detection, rollback
after a failed preference commit and an update retaining the row ID all
passed. The test package was removed. An initial shell-only harness lacked
an Android application context and failed before accessing any registry.
The isolated test exercises the apply path separately from TV button routing.
A full write to a real provider, storage loss during rollback and a LAN
sender on another machine remain untested. The emulator was left awake on
the initial channel. No replacement candidate was built.
