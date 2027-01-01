# Progress log

## 2026-12-31 9:33 PM EST: first green build 6373ccf8 (main), NOT device-tested
- CI run 53075955984: app + tests green. APK 13.7 MB, both ABIs, TV tile; sha256 a62d6458…0232, staged on the Odin as Download/DirectGames-TV-0.1-6373ccf8.apk. Installed nowhere.
- Checked from here: Microsoft's code sign-in, its catalog, the cloud list (565 games) and libretro's 32-bit engines answer.
- **Idea (user question 9:28 PM, nothing built):** play a phone's or handheld's games on the TV without a cable. Receiver = this app's player and controller channel (play/Stream.kt). Sender = DirectGames: its screen engine draws to any Android surface (Screen.surface), so to a video encoder's as well; sound through Android's playback capture (allowed since 0.8.8); pairing on the home network. Delay unknown: measure first.

## 2026-12-31 9:25 PM EST: first version (main, building)
- **Why:** DirectGames is 64-bit only; most TV boxes (the user's onn 4K Pro: Amlogic S905X4, Mali-G31, 3 GB, Android 14) have a 32-bit Android. User order: new repo and app "DirectGames-TV", Xbox streaming and Retro.
- **Built:** sign-in by code (xal-node's requests), cloud session and game list ported to Kotlin from DirectGames' Rust, its WebRTC player and direct decoder, its libretro host for both ABIs, TV interface, games sent from a phone's browser.
- **Differs from DirectGames:** no Windows or Mac games, no upscaling or frame generation, English only, no updater yet.
- **Next:** green build, install on the onn (user's yes), Xbox sign-in by the user, one stream, one SNES and one PlayStation game.
