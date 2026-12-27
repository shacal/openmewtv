# IPTV playback evaluation

The current build uses javac, d8 and aapt2 with the platform SDK. It has no
AAR resolver, dependency lock or native library packaging. No Media3 or
libVLC binaries were available in the checkout or local Gradle module cache
during this review. This is an integration assessment. No alternate engine
was downloaded or benchmarked.

| Candidate | Integration work | Evidence needed before adoption |
| --- | --- | --- |
| Platform MediaPlayer | Keep the current TV input session, publish audio and timed text tracks, wait for the first rendered frame | Verify actual selectable HLS tracks, caption timing and recovery across inputs |
| Media3 | Prototype a player inside the input, package player and HLS dependencies and resources, map track groups and cues to the TV session | Compare first frame, audio onset, subtitle timing, source changes and buffering recovery on identical streams |
| libVLC | Isolate native libraries by ABI, handle surface attachment, session release and track IDs, review distribution requirements | Verify a concrete format gap and measure APK size, memory, A/V sync and resume on each target ABI |

Keep the platform path for now. Try Media3 first if adaptive track selection
or subtitles remain unavailable. Compare libVLC on a reproducible unsupported
stream. A player change must preserve the input ID, existing registrations,
volume on audio focus loss and the single bounded retry. Measure cold tune
and same-channel resume separately. Never treat a prepared callback as a
displayed frame. No candidate has passed hardware acceptance.
