# Contributing

Start with a bug report, device report or feature proposal. Discuss changes
to permissions, channel storage or network access before implementation.

1. Branch from the current development branch. Keep each change focused.
2. Write documentation and code in English. Update Finnish and English UI
   strings together, and the other languages in the same change. Use synthetic playlists and listings in tests.
3. Follow the [build checks](README.md) and [emulator guide](docs/tv-emulator.md).
   Run `node --test tests/installer.test.mjs` for installer changes.
4. Include reproduction steps, results and untested cases. Update
   [device evidence](DEVICES.md) only for checks you performed.
5. Request review from @shacal. Identify dependencies, licenses and the
   origin of contributed material. Exclude vendor code, APKs and private data.

Credit is [opt-in](CONTRIBUTORS.md). Be respectful and welcome first-time
contributors. Report [security issues](SECURITY.md) privately.

## Licensing

By contributing original work, you agree to license it under GPL-3.0-only.
You retain copyright in your contributions. Identify any external material
and include its original terms, notices and provenance. Do not submit
decompiled code, vendor artwork, keys or copied programme databases.
Describe compatibility problems using observable behaviour and public APIs.
