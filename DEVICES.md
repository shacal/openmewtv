# Device compatibility

| Target | Evidence | Status |
| --- | --- | --- |
| [Strong SRT423](devices/strong-srt423.md) | Android TV 14, HY4600_Strong. [Installer](devices/strong-srt423.mjs) updated both RC1 packages in place. DVB-C, IPTV, standby and reboot checked with HDMI disconnected. | Experimental. Physical remote and HDMI acceptance pending. |
| [Android TV emulator](docs/tv-emulator.md) | API 34. RC1 IPTV playback, guide, D-pad OK and resume checked. Injected GUIDE and TV did not switch views. | Development target |

The observations above cover RC1. HDMI picture, audio and CEC remain
unverified for 1.0.0.

Firmware and TV input capabilities affect reception, recording and remote keys.
Unlisted devices are untested. For a device report include the public model,
firmware, API level, both app versions, input type and observed results.
Mark skipped checks explicitly. See [Contributing](CONTRIBUTING.md).
