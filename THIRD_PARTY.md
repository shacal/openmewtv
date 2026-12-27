# Third-party components

Both APKs include the [Apache License 2.0](app/res/raw/apache_license.txt)
and this inventory. Keep copyright and modification notices in the source files.

- Player — Android Open Source Project, Live TV. Adapted channel numbering,
  guide layout and key handling in ChannelNumber, GuideLayout and MainActivity.
- IPTV input — Android Open Source Project, Live TV. Adapted the session
  recovery logic from InputSessionManager in EtvService.
- [AOSP revision](https://android.googlesource.com/platform/packages/apps/TV/+/4e256ebdeb1333af4f2b9832d61078965e4a672f/).
  Copyright The Android Open Source Project. Apache-2.0.
- IPTV input — [SnakeYAML 2.6](https://central.sonatype.com/artifact/org.yaml/snakeyaml/2.6),
  Apache-2.0. Copyright (c) 2008, SnakeYAML and Copyright (c) 2008 Google Inc.
  The build verifies the JAR digest before dexing.
- The separate CLI tools install yaml and sax from npm using their lockfiles.
  The ZIP contains tool sources and lockfiles only. See the licenses supplied
  with the installed dependencies.

Station names identify channels. No right to republish logos, listings or
streams is granted. Use sources you are entitled to access. The Finnish
guide uses an external XMLTV service as described in the README.

The default IPTV demo channel links to Apple's external HLS example stream.
Neither that stream nor the external guide data is bundled. Review the
providers' terms before using these services.
