# Progress log

## 2026-12-31 9:25 PM EST: first version (main, building)
- **Why:** DirectGames is 64-bit only; most TV boxes (the user's onn 4K Pro: Amlogic S905X4, Mali-G31, 3 GB, Android 14) have a 32-bit Android. User order: new repo and app "DirectGames-TV", Xbox streaming and Retro.
- **Built:** sign-in by code (xal-node's requests), cloud session and game list ported to Kotlin from DirectGames' Rust, its WebRTC player and direct decoder, its libretro host for both ABIs, TV interface, games sent from a phone's browser.
- **Differs from DirectGames:** no Windows or Mac games, no upscaling or frame generation, English only, no updater yet.
- **Next:** green build, install on the onn (user's yes), Xbox sign-in by the user, one stream, one SNES and one PlayStation game.
