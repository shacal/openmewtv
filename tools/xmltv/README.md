# XMLTV import

Run from the repository root with Node 26 and a local UTF-8 XMLTV file.

```sh
npm ci --prefix tools/xmltv --ignore-scripts
npm test --prefix tools/xmltv
node tools/xmltv/import.mjs FILE.xml.gz --ids sample1,sample2
```

Dry runs print counts only. Use bare, case-sensitive playlist tvg-ids or
`hls-demo`. The importer selects Finnish (`fi`, `fin`, `fi-FI`) by default.
Use `--lang sv` for Swedish or `--lang und` for untagged text. It takes the
first nonempty matching title and description independently. Missing titles
skip the programme. Missing descriptions become empty strings.

Use `YYYYMMDDhhmm[ss] ±HHMM` for start and stop. Missing zones mean UTC.
The importer rejects DTDs, invalid selected intervals and oversized input.
Limits are 128 IDs, 512 MiB decompressed, 32 XML levels, 64 attributes per
element, 256 title and 4096 description UTF-16 units, 50,000 events and
32 MiB of encoded batches.

Append `--serial SERIAL --apply` to send to GuideReceiver after validation.
Each adb broadcast carries at most 40 events and 32768 Base64 characters.
The importer stops on failure or missing `result=-1`. Earlier batches may
remain applied. The serial and encoded guide are visible in local adb process
arguments. Keep guide files outside the checkout.

## Optional schedule adapter

For an Estonian schedule, save the public [Kava.ee](https://www.kava.ee/)
daily page as HTML outside Git. Supply one or more mappings from the page's
canonical channel names to playlist IDs. Replace the sample values below.

~~~sh
node tools/xmltv/kava.mjs day.html station=sample1 another=sample2 > day.xml
node tools/xmltv/import.mjs day.xml --ids sample1,sample2 --lang et
~~~

This experimental adapter reads embedded page data without executing
JavaScript. It exports titles and times only. A site layout change can
break extraction. Verify the resulting date, channel and language before
applying. Keep downloaded schedules private and respect provider terms.
