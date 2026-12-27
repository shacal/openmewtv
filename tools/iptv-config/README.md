# IPTV YAML import

Use Node 26. From the repository root, install the local dependency, run the
offline tests and validate the example without contacting a device.

```sh
npm ci --prefix tools/iptv-config
node --test tools/iptv-config/import.test.mjs
node tools/iptv-config/import.mjs tools/iptv-config/channels.example.yaml
```

Copy the example outside the repository. Use one UTF-8 YAML 1.2 document
with integer `version: 1` and 1–64 channels. Each channel requires exactly
`id`, `number`, `name` and `url`. Use unique string IDs, integer numbers
904–9999 except 999, and unique public HTTPS HLS URLs. Quote numeric-looking
IDs and names. The ID `hls-demo` is reserved. Tags, anchors and aliases are rejected. The encoded playlist
must fit in 32,768 Base64 characters.

To apply, supply both flags and the intended device serial. This requires
ADB on PATH and the [IPTV input](../../iptv-input/README.md) installed.

```sh
node tools/iptv-config/import.mjs /path/to/channels.yaml --serial SERIAL --apply
```

Import adds or updates channels by case-sensitive ID and leaves omitted
channels alone. Dry runs cannot detect device-side conflicts or test playback.
Use only reviewed public streams. Keep secrets out of every field because
the Base64 playlist is visible in process arguments.
