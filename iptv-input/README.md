# Android TV IPTV input

This APK supplies multiple channels to Android TV Provider. OpenMewTV reads
them alongside DVB services. Android package and service IDs stay stable so
an update with the original signing key can reuse existing registrations.
A fresh input setup adds HLS Demo on provider number 999. The player displays
it as 99. A competing registration on 999 is preserved and setup fails safely.

## Build dependency

Supply the unmodified org.yaml:snakeyaml:2.6 JAR in
`.local/deps/snakeyaml-2.6.jar` at the repository root or set SNAKEYAML_JAR
to its absolute path for both builds and tests. The build checks SHA-256
`c8f7a98e7394adda02f6317249710e4d1b4c7a25aa8c7eace0c2eea52eb8bf85`.
The parser reads events and never constructs Java objects from user input.
Keep the dependency outside Git.

## Add channels and listings

For the TV workflow see [one-time YAML upload](../docs/iptv-import.md).
The development commands below are for a clean test emulator.


Start with the [emulator](../docs/tv-emulator.md). The following commands
run from the repository root with Node 26 and adb. The YAML example registers
two variants of the same public HLS test pattern. The optional generator
creates a bilingual test schedule for the current hour.

~~~sh
npm ci --prefix tools/iptv-config --ignore-scripts
npm ci --prefix tools/xmltv --ignore-scripts
node tools/iptv-config/import.mjs tools/iptv-config/channels.example.yaml
node tools/iptv-config/import.mjs tools/iptv-config/channels.example.yaml --serial emulator-5580 --apply
node tools/xmltv/example.mjs > .local/demo.xml
node tools/xmltv/import.mjs .local/demo.xml --ids hls-demo,apple.gear1,apple.gear2 --serial emulator-5580 --apply
node tools/tv-emulator.mjs start --play --guide
~~~

For your own channels, copy the [YAML example](../tools/iptv-config/channels.example.yaml)
outside Git. Use a unique stable ID for each channel and the same ID in
XMLTV programme entries. Run the [YAML importer](../tools/iptv-config/) on
that file. Use the [XMLTV importer](../tools/xmltv/) once per source and
language, selecting the matching channel IDs. A local export from
[Tvheadend](https://docs.tvheadend.org/documentation/development/xmltv/output)
can supply listings. Refresh by repeating the import. Reopen the guide to
see changes. Imported IPTV programme listings still require manual refresh.

The input uses Android MediaPlayer for HTTPS HLS. Evaluate libVLC for
unsupported formats with startup time, memory, audio sync and resume tests
on hardware before adding it. No external player app is required.

## Developer checks

~~~sh
node --test iptv-input/test/check.mjs tools/iptv-config/import.test.mjs tools/xmltv/*.test.mjs
node iptv-input/build.mjs --unsigned
~~~

For signed updates, pass `--sign-dir DIR` instead of `--unsigned`.
The directory must contain release.jks and its password file named password.
Prefer the emulator's debug build for development.

## Curated imports

Use only reviewed public streams. Base64 is visible to shell tooling. Never
include secrets, private addresses or signed links. The parser checks URL
syntax only. MediaPlayer handles DNS, redirects and nested HLS requests.
Keep the playlist outside this repository. Example with a placeholder host

```m3u
#EXTM3U
#EXTINF:-1 tvg-id="demo" tvg-chno="904",Demo
https://tv.example/live.m3u8
```

```sh
adb -s emulator-5580 shell am broadcast --include-stopped-packages -n fi.rembo.etvinput/.InitReceiver -a fi.rembo.etvinput.INIT --es playlist_b64 "$(base64 < "$PLAYLIST" | tr -d '\r\n')"
```

Use the exact field order above, UTF-8, LF or CRLF and 1–64 pairs.
Standard padded Base64 is limited to 32,768 characters. IDs (ASCII letters,
digits, dot, @, underscore or hyphen) and labels are limited to 64 characters.
Use unique IDs, numbers (904–9999 except 999) and URLs. Use lowercase DNS hosts and
simple .m3u8 paths without credentials, ports, queries or fragments.

Imports upsert by case-sensitive ID in a separate namespace. Omitted rows
remain. A number already held by another row of this input fails validation.
A malformed list causes no writes. Provider and preference writes are separate.
Repeat the import after a storage failure to repair partial registration.

Playback waits for a valid surface and reports video after the first frame.
Startup or buffering stalls time out after 15 seconds. A recoverable failure
gets one retry after 1.5 seconds per tune. Retune manually after that.

## Remove one imported channel (0.2)

Confirm the current Android row ID first. For example, if the imported
`Example.xx@SD` occupies row 123, use the bare, case-sensitive tvg-id
and a long row ID (`--el`). The display number cannot substitute for the ID.

```sh
adb -s emulator-5580 shell am broadcast --include-stopped-packages -n fi.rembo.etvinput/.InitReceiver -a fi.rembo.etvinput.INIT --es remove_id Example.xx@SD --el remove_row 123
```

Both extras are required together and cannot accompany `playlist_b64`.
Only a unique `custom:` row owned by this package and input with a matching
private registration can be removed. Defaults are protected. Success returns
-1 and `remaining=N` after verifying all surviving owned row IDs, internal IDs
and display numbers and removing just the target registration. A canceled
result can follow a provider change because verification and preference
writes are separate. Check the current rows before retrying.

## Source attribution

`src/EtvService.java` adapts AOSP Live TV
`src/com/android/tv/InputSessionManager.java` at
`4e256ebdeb1333af4f2b9832d61078965e4a672f` (Apache-2.0).
The pending retune flag and reset logic for recording interruptions now
handle a delayed MediaPlayer retry cancelled on surface change, tune or release.
