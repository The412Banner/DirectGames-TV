# Progress log

## 2027-01-01 4:50 PM EST: 0.8.0, 25 more systems (branch feat/more-systems, then main)
- **Why:** user order 1:34 PM: the extra systems, and the TV gets the app only with all of them in. 0.7.0 was made public at 1:37 PM.
- **Built:** 78ae9c79, app run 53202492948 green (app + tests): 59 systems, keys of a plugged-in keyboard for home computers (RetroKeys.kt), the button for an engine's own keyboard in the menu, one-of-several BIOS files (Neo Geo CD). APK sha256 dae53b1b...a976.
- **Device-proven on the Odin in the app:** C64, VIC-20, Amiga, Atari ST, Atari 8-bit, MSX, DOS, ZX Spectrum, Amstrad CPC, Vectrex, Game & Watch, Pokemon Mini, SuperGrafx, Atari 5200, Supervision (free games, own small programs, or the machine's start screen); a keyboard's space bar in a C64 game; the message for a missing BIOS (Intellivision). Engine alone: Plus/4, PC-98, Mega Duck start.
- **NOT tried:** the 32-bit engines (only the TV can); games on Intellivision, Odyssey 2, Channel F, PC-FX, Neo Geo CD, CD-i, X68000 (no BIOS files here).
- **Lessons:** an X68000 engine without its BIOS crashes, so the app asks first; a comment line in an m3u keeps VICE from starting; only the TV runs 32-bit programs, none of the handhelds does.
- **Open:** the user tries it on the TV, then release.yml with run 53202492948, tag v0.8.0, draft off.

## 2027-01-01 1:25 PM EST: 0.7.0, made ready for a first release (branch feat/release-setup)
- **Why:** user order 1:12 PM: signing key, updater, project page, release; 1:16 PM: the rest of the consoles.
- **Built:** core/Updates.kt + ui/UpdatePage.kt (after DirectGames: GitHub releases, "## Highlights", fingerprint; looks every 6 hours, button at the top, "Look for an update" in the settings; loads, then goes on to install); own key (sign.sh, secrets DGTV_KEYSTORE_*), app.yml signs each build with it, release.yml publishes a finished run byte for byte (draft by default). Retro lists all 34 consoles: those without games are dimmed and tell which files they take. README, screenshots, docs/releases/0.7.0.md.
- **Facts:** all consoles of DirectGames were in already, but one was only seen with a game. PlayStation 2 has no 32-bit engine; GameCube and Wii would be far too slow there.
- **CI:** run 53179872737 (5e7a6af8) green: app + tests. APK sha256 66e9a318…9479.
- **Device-proven on the Odin** (on a screen of its own, 1280x720): hand-over copy over 0.6.1 with its data, the published copy over that; a made-up 0.7.1 was found, its page shown, a public file loaded, its fingerprint right, and refused by Android as it was another app; the list of all consoles; a console without games. No crash.
- **NOT tried:** Android's own question and a whole update to a newer version (needs a second release); anything of 0.7.0 on the TV.
- **Resume:** release.yml with run 53179872737 and tag v0.7.0 (draft). The updater finds nothing while the repository is private: making it public is the user's word.

## 2026-12-31 11:38 PM EST: resume point
- On the TV: 0.6.1 a104216f. On the Odin: DirectGames feat/play-on-tv 315f44cd. Nothing is building.
- Next: DiRT Showdown again (smoothness, sound), "The same as this device", players, an Xbox game watched; then translations, README and pictures, release on the user's word.

## 2026-12-31 11:33 PM EST: games from a device on the TV, and the other way round (0.2 to 0.6.1, main)
- **Why:** the user wants the Odin's Windows games on the TV over Wi-Fi, controllers on either side, a TV page in DirectGames, and to watch from another room.
- **Built:** own UDP link (beam/Wire, Sender, Receiver, the same files as in DirectGames branch feat/play-on-tv), Hub (search, letting devices in, guests, relay), Source (own games for watchers: retro filmed by the box's H.264 encoder, Xbox video passed on), players, small live picture, mirror mode, game menu from the TV's controller.
- **Device-proven:** clock test 36-45 ms at 1080p60; DiRT Showdown from the Odin, 720p, 336 s: median 63 ms, 52 pictures/s (user: works, stutters at times; before the smoothing of 0.4); Mario watched from the Odin with sound (user: works).
- **NOT proven:** smoothing and the self-healing encoder with a heavy game, mirror mode, menu from the TV, Xbox watching, more than one guest.
- **Lessons:** the onn's display queue never empties by itself (one picture per Choreographer tick); its Android does not announce NSD names (own search); UDP sockets on the main thread throw; 254 questions at once need a large send buffer.

## 2026-12-31 9:47 PM EST: on the living room onn 4K Pro (Android 14, 32-bit)
- 0.1 (6373ccf8), then 0.1.1 (7959845a) installed, hashes compared. Device-proven: opens in about 1 s, storage question, test games and covers found, Super Mario World and Crash Bandicoot: Warped at 60 FPS (the second also in its 3D hub, played by the user with a controller), menu, save slot, end with automatic save, no crash in the log.
- 0.1.1: white highlight, the remote comes back to where it was, whole covers.
- NOT tested yet: Xbox sign-in with an account, streaming, loading a save, sending games from a phone, USB stick, other consoles.
- Builds: native parts, compiled code and Gradle's setup are cached (run 53077775245 is the first with it).

## 2026-12-31 9:33 PM EST: first green build 6373ccf8 (main), NOT device-tested
- CI run 53075955984: app + tests green. APK 13.7 MB, both ABIs, TV tile; sha256 a62d6458…0232, staged on the Odin as Download/DirectGames-TV-0.1-6373ccf8.apk. Installed nowhere.
- Checked from here: Microsoft's code sign-in, its catalog, the cloud list (565 games) and libretro's 32-bit engines answer.
- **Idea (user question 9:28 PM, nothing built):** play a phone's or handheld's games on the TV without a cable. Receiver = this app's player and controller channel (play/Stream.kt). Sender = DirectGames: its screen engine draws to any Android surface (Screen.surface), so to a video encoder's as well; sound through Android's playback capture (allowed since 0.8.8); pairing on the home network. Delay unknown: measure first.

## 2026-12-31 9:25 PM EST: first version (main, building)
- **Why:** DirectGames is 64-bit only; most TV boxes (the user's onn 4K Pro: Amlogic S905X4, Mali-G31, 3 GB, Android 14) have a 32-bit Android. User order: new repo and app "DirectGames-TV", Xbox streaming and Retro.
- **Built:** sign-in by code (xal-node's requests), cloud session and game list ported to Kotlin from DirectGames' Rust, its WebRTC player and direct decoder, its libretro host for both ABIs, TV interface, games sent from a phone's browser.
- **Differs from DirectGames:** no Windows or Mac games, no upscaling or frame generation, English only, no updater yet.
- **Next:** green build, install on the onn (user's yes), Xbox sign-in by the user, one stream, one SNES and one PlayStation game.
