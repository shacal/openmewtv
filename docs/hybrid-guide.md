# Hybrid listings for DVB and IPTV

The grid, search and programme banner use the same channel-specific Android TV
listings. This includes any listings imported by the IPTV input. A feed can fill
empty time slots or enrich a matching programme. Provider start and end times
win, including for watch timers. A title must match ignoring case with both
boundaries within two minutes and substantial overlap, or be absent at an
exactly matching slot. Conflicting shows are never spliced together.
Finnish feed text is preferred on matching events. Offline the guide can still
use Android listings and cached data. The seven-day window does not guarantee
seven days of coverage. No programme rows are written to Android by the player.

## Optional private feeds

Add a local, ignored `.local/guide.tsv` beside `.local/lineup.tsv` before building
the player. One tab-separated line per station, with no header. For example:

~~~text
hlsdemo	demo.example	en	https://example.org/guide.xml.gz
~~~

1. Use the existing lineup key (second field in either lineup file). DVB and
   IPTV versions mapped to that key share the supplement. Give different
   regional schedules distinct keys and unambiguous aliases.
2. Use the exact XMLTV channel ID in the source, not a display number.
3. Use a language tag such as `et` or `en`, or `-` for untagged text only.
   The Finnish option also accepts fin and fi-FI. This does not translate listings.
4. Choose a trusted public, direct HTTPS XMLTV URL you have permission to use.
   No credentials, query strings, fragments or redirects. Feed URLs and mappings
   are embedded in the private APK. Never publish it. Public builds with
   OPENMEWTV_PUBLIC_BUILD=1 skip local mappings entirely.

The optional sources apply in every UI language. Use one language per URL,
one mapping per key and a unique channel ID within each source. Up to eight
feeds and 256 mappings. Each source is fetched as a whole (plain XML or gzip,
4 MiB download, 16 MiB decoded, UTF-8, numeric timezone offsets). Downloads
expose the client IP to the host but do not include viewing activity. The app
checks the 12-hour cache on opening the guide or loading channels. It retries
failed downloads on a subsequent check after one hour. For a provider requiring
authentication, use the existing [offline import](../tools/xmltv/README.md).

## Checking the guide

On an isolated emulator, map the demo key to an authorized XMLTV test feed.
Check the empty IPTV schedule first, then import the demo provider listings
using the IPTV input. Verify the provider's original start times, supplemented
descriptions, subsequent feed-only slots, search and reopening the guide.
For IPTV sources without XMLTV, the offline importer can also use the optional
daily schedule adapter. Match the playlist's exact tvg-id when importing.
Unlike the player's optional feeds, that import writes to the IPTV provider
and needs repeating when its listings expire.
