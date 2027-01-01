DirectGames-TV is an app for Android TV and TV boxes. It plays Xbox Cloud Gaming and your own games of old consoles with a controller or the TV's remote, and it shows the games that run on your phone or handheld in DirectGames on the television, over your own Wi-Fi.

<p align="center"><img src="docs/logo/logo.png" alt="DirectGames-TV" width="720" /></p>

<h1 align="center">DirectGames-TV</h1>
<p align="center"><b>Xbox, old consoles and your handheld's games on the television.</b></p>

<p align="center">
  <a href="https://github.com/The412Banner/DirectGames-TV/releases/latest"><img src="https://img.shields.io/github/v/release/The412Banner/DirectGames-TV?style=for-the-badge&label=Release&color=ff3d8b" alt="Newest release" /></a>
  <img src="https://img.shields.io/github/downloads/The412Banner/DirectGames-TV/total?style=for-the-badge&label=Downloads&color=8b5cf6" alt="Downloads" />
  <img src="https://img.shields.io/badge/Android-9%20and%20newer-2dd4bf?style=for-the-badge" alt="Android 9 and newer" />
  <a href="LICENSE"><img src="https://img.shields.io/badge/Licence-GPL--3.0-2d9bff?style=for-the-badge" alt="GPL-3.0" /></a>
</p>

<p align="center">
  <a href="https://github.com/The412Banner/DirectGames-TV/releases/latest"><img src="https://img.shields.io/badge/⬇%20Download-Latest%20release-ff3d8b?style=for-the-badge&logo=android&logoColor=white" alt="Download the latest release" /></a>
</p>

> 🤖 **AI tools are used in the development of this project.**

---

## 📺 What it does

### Xbox Cloud Gaming

Sign in by scanning a code with your phone; no password is typed on the TV. You see the games your account can stream, with covers, search and what you played last.

<p align="center"><img src="docs/screenshots/xbox.jpg" alt="The list of Xbox games" width="720" /></p>
<p align="center"><img src="docs/screenshots/forza.jpg" alt="Forza Horizon 6 streamed to the television" width="720" /></p>

### Old consoles and home computers

59 systems, with the engines RetroArch uses, loaded when you first need one. Pick a folder on the box or a USB stick, or send games from your phone or PC through a page in its browser. Covers come by themselves. You bring your own games and BIOS files.

<p align="center"><img src="docs/screenshots/consoles.jpg" alt="The consoles" width="720" /></p>
<p align="center"><img src="docs/screenshots/systems.jpg" alt="Home computers and less common consoles" width="720" /></p>

Hold Select and Start, or press Back on the remote, for the menu: save and load, speed, looks, picture shape, engine settings.

<p align="center"><img src="docs/screenshots/menu.jpg" alt="The menu in a running game" width="720" /></p>

<details>
<summary><b>All 59 systems</b> (tap to expand)</summary>

| | |
|---|---|
| **Nintendo** | NES, Famicom Disk System, Super Nintendo, Nintendo 64, GameCube\*, Wii\*, Game Boy, Game Boy Color, Game Boy Advance, Nintendo DS, Virtual Boy, Pokémon Mini, Game & Watch |
| **Sega** | SG-1000, Master System, Game Gear, Genesis, Sega CD, Sega 32X, Saturn, Dreamcast |
| **Sony** | PlayStation, PlayStation 2\*, PSP |
| **Atari** | 2600, 5200, 7800, Lynx, Jaguar, 8-bit computers, ST |
| **NEC and SNK** | TurboGrafx-16, TurboGrafx-CD, SuperGrafx, PC-FX, Neo Geo, Neo Geo CD, Neo Geo Pocket |
| **More consoles** | Arcade, 3DO, CD-i\*, ColecoVision, Intellivision, Odyssey 2, Vectrex, Channel F, WonderSwan, Supervision, Mega Duck |
| **Home computers** | Commodore 64, VIC-20, Plus/4, Amiga, MSX, DOS, ZX Spectrum, Amstrad CPC, Sharp X68000, PC-98 |

\* Only on a 64-bit Android with more than 5 GB of memory. Nintendo 64, Dreamcast, Saturn and PSP start with a small picture on weaker boxes and run as well as the box allows.

Some systems need a BIOS file of your own; their page says which. Home computers take a plugged-in keyboard, and most have one on the screen: the game's menu names the button for it.

</details>

### Your phone's or handheld's games

A Windows, Mac or console game that runs in [DirectGames](https://github.com/The412Banner/DirectGames) (0.8.9 or newer) appears on the television, with its sound. The phone or handheld stays a controller, and controllers at the TV play along. Somebody in another room can watch.

1. Open **My device** on the television.
2. Open the **TV** page in DirectGames on a device in the same Wi-Fi and press **Connect**.
3. Allow it on the television, once for each device. Then start a game.

<p align="center"><img src="docs/screenshots/directgames.jpg" alt="The TV page in DirectGames" width="720" /></p>

It goes straight from device to television and never through the internet. A television on a cable and a device on 5 GHz Wi-Fi give the best picture.

## ⬇ Install

Android 9 or newer, 32-bit or 64-bit ARM; 14 MB. There is one file for all of them: [the latest release](https://github.com/The412Banner/DirectGames-TV/releases/latest). Get it onto the box with an app such as Downloader, from a USB stick, or from your phone, and open it there. Android asks once whether that app may install others.

After that the app finds new versions by itself and shows **Update** at the top.

## ✅ Tried on

An onn 4K Pro (Android TV 14, 32-bit, 3 GB): Forza Horizon 6 from Xbox at 1080p, Super Nintendo and PlayStation games at 60 pictures a second, and DiRT Showdown from an AYN Odin 3 Portal at 720p.

Something wrong? Tell us under [Issues](https://github.com/The412Banner/DirectGames-TV/issues), with the name of your box.

## 🙏 Credits

Parts of [DirectGames](https://github.com/The412Banner/DirectGames) and Even Better Xcloud by [The412Banner](https://github.com/The412Banner) (GPL-3.0). The sign-in and streaming requests are as [xal-node](https://github.com/unknownskl/xal-node) and [Greenlight](https://github.com/unknownskl/greenlight) by [unknownskl](https://github.com/unknownskl) and [Better xCloud](https://github.com/redphx/better-xcloud) by [redphx](https://github.com/redphx) make them (MIT). Engines and covers come from [libretro](https://www.libretro.com) and the emulators' own authors. All licences are in [docs/CREDITS.md](docs/CREDITS.md).

Licence: GPL-3.0. Not affiliated with Microsoft, Xbox, Nintendo, Sega or Sony.
