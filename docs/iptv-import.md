# One-time channel import

Install both APKs signed with the same key. On a trusted Wi-Fi or Ethernet
network open **TV settings → IPTV → Import channels**. Keep the TV on that
screen. Use the private IPv4 address, port and one-time bearer token shown.
HTTP is unencrypted. Anyone who can observe the network can read traffic.
Do not use a public network, port forwarding, credentials or signed URLs.

Use the [YAML v1 example](../tools/iptv-config/channels.example.yaml) and
[format rules](../tools/iptv-config/README.md). In Bash, enter the URL first,
then the token alone. The header goes through standard input to keep the
token out of shell history and curl arguments. Disable shell tracing.

~~~bash
set +x
read -r -p 'TV URL > ' url
read -r -s -p 'TV token > ' token
printf '\n'
printf 'Authorization: Bearer %s\n' "$token" |
  curl -q --noproxy '*' --max-time 10 --fail --show-error --include \
    --header @- --header 'Content-Type: application/yaml' \
    --data-binary @tools/iptv-config/channels.example.yaml "$url"
unset token url
~~~

HTTP 202 means the TV received the bytes. Review the additions and changes
on the TV. **Cancel** has initial focus. Only selecting **Apply changes**
on the TV submits the reviewed plan to the input. Omitted channels and
other inputs remain in place. Stable IDs are case sensitive. Changed
stream addresses are flagged without displaying the URL. No stream is
opened to validate a file. Inspect public stream destinations yourself.

The listener is off until opened. It accepts HTTP/1.1 POST /channels with
Content-Length, up to 65,536 bytes, on a random port for at most 90 seconds.
The first authenticated header consumes the token and closes the listening
socket before reading a body. There are at most six attempts and two active
readers, 4 KiB of headers, 3 seconds for headers and 8 seconds for the body.
Chunking, Expect, content encodings and duplicate headers are rejected.
Back, leaving the app, sleep or expiry closes the session. Review expires
after two minutes. Start a fresh import manually after any failure.

The IPTV input uses a signature-protected Android binding for review. It
rechecks the snapshot at approval and writes TV Provider changes in a batch.
Stream URLs stay in private preferences. On reported failure it attempts
to undo changed rows and restore the old registry. Provider storage and
preferences do not share a transaction. Process death, storage failure or
provider loss during rollback can prevent complete recovery.

## Emulator socket checks

From the repository root in Bash, set ANDROID_HOME and verify the target
name first. The following test uses a temporary file and no provider data.

~~~bash
set -eu
serial=emulator-5580
avd() { adb -s "$serial" "$@"; }
[ "$(avd emu avd name | tr -d '\r' | head -1)" = OpenMewTV_API34 ]
mkdir -p app/out/socket/classes
javac --release 8 -d app/out/socket/classes app/src/OneShot.java app/test/OneShotTest.java
"$ANDROID_HOME/build-tools/36.1.0/d8" --thread-count 4 --min-api 28 \
  --lib "$ANDROID_HOME/platforms/android-34/android.jar" --output app/out/socket/check.jar \
  app/out/socket/classes/fi/rembo/openmewtv/*.class
file="/data/local/tmp/openmewtv-test-$$.jar"
trap 'avd shell rm -f "$file"' EXIT
avd push app/out/socket/check.jar "$file"
avd shell chmod 444 "$file"
avd shell "CLASSPATH=$file app_process /system/bin fi.rembo.openmewtv.OneShotTest"
~~~
