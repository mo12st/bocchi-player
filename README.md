<p align="center">
  <img src="docs/branding/bocchi-banner.png" alt="Bocchi" width="620">
</p>

<p align="center">
  A music player for the files on your phone.<br>
  Android 8.0 and up. Free, GPL-3.0-or-later.
</p>

---

<p align="center">
  <img src="docs/screenshots/home.png" alt="Home" width="220">
  <img src="docs/screenshots/library.png" alt="Library" width="220">
  <img src="docs/screenshots/now-playing.png" alt="Now Playing" width="220">
  <img src="docs/screenshots/arabic-home.png" alt="Home in Arabic" width="220">
</p>

<p align="center">
  <sub>Home, Library, Now Playing, and Home in Arabic, from the test build of 0.1.56.</sub>
</p>

## What it is

Package `com.bocchi.player`.

**Local first.** Home is your library: recently added, a Continue banner, moods, your
music. Nothing asks you to sign in. Airplane mode changes nothing.

**Arabic first.** The whole app is translated into Egyptian Arabic and laid out right to
left, from the tab bar to the player. Switch the language and the same screens flip.

**A real sound sheet.** One sheet from the player, with 8D audio (Outside, Around, Behind,
In your ear, Surround), presets (Radio, Concert, Water, Cathedral, Bass boost, Vocal,
Night, Karaoke) and a seven-band equalizer whose sliders show the 0 dB line.

**One source switch.** The switch at the top of Home picks between Local, Spotify and
YouTube Music. Each source has its own Home. Spotify is browse and import only. YouTube
Music needs its own sign-in and is optional.

**Your files stay yours.**
- Downloads land in `Music/Bocchi` (the folder is a setting) and show up in Local at once.
- Missing artist and title are filled from the file name, and can be enriched from
  MusicBrainz and the Cover Art Archive. Turn it off in Settings.
- Edit a track's name and tags. The edit is kept as an override, and the file is never
  renamed or moved.

**It bends to how you like it.** A look and a colour are two separate choices: four looks
decide the surfaces, the corners and the type, twelve colour themes decide the palette, and
they mix freely. On top of that sit the settings a player needs: what a headphone unplug
does, whether the screen stays awake, how big the text is, how heavy the progress bar is,
whether the tab bar carries labels, and more.

## The identity

The mark is three waves drawn as one continuous line, in coral `#E8375B`. It sits on
Midnight Ink `#171522`, which is the page rather than black: a lifted base lets a card sit
on it as a surface instead of a hole. The wordmark is set in Inter Heavy, and its full stop
is coral. The launcher icon is the same three waves on a Midnight Ink rounded square.

| Element | Value |
|---|---|
| Coral | `#E8375B` mark, `#FF5B76` the default accent |
| Midnight Ink | `#171522` |
| Looks | Classic, Paper, Deep Glass, Poster |
| Colour themes | Bocchi, Classic, AMOLED, Ocean, Forest, Rose, Sunset, Spotify, Apple, YT Music, Vinyl, iPod, plus a custom hue |
| Type | Inter for Latin, Cairo for Arabic, one scale for both |

Classic is the app as it was, so nothing changes until you pick another look.

### The four looks

<p align="center">
  <img src="docs/screenshots/look-classic.png" alt="Classic" width="200">
  <img src="docs/screenshots/look-paper.png" alt="Paper" width="200">
  <img src="docs/screenshots/look-glass.png" alt="Deep Glass" width="200">
  <img src="docs/screenshots/look-poster.png" alt="Poster" width="200">
</p>

<p align="center">
  <sub>Classic, Paper, Deep Glass and Poster, the same colour theme on each.</sub>
</p>

## Build

You need JDK 17 and the Android SDK.

```
touch local.properties
./gradlew :app:assembleProdDebug
```

The APK lands in `app/build/outputs/apk/prod/debug/`. `ci/shots.sh` runs the app on an
emulator, proves playback from the media session, repeats it in airplane mode and in
Arabic, and saves screenshots.

## What it is not

- Not a stream ripper. Spotify tracks are never downloaded.
- No visualizer, and no vocal isolation.
- Not on a store yet: test builds only, see Releases.
- Spotify sign-in is not part of this release.

## Layout

- `app/` the Android app
- `shared/`, `sharedUi/` shared logic and screens
- `wearos/`, `tv/` companion apps
- `backend/`, `web/` services and site
- `ci/` the backlog, the plan and the device test scripts
- `docs/` the branding and the screenshots used here

## Credits and licence

See [CREDITS.md](CREDITS.md). Licence: [GPL-3.0-or-later](LICENSE).
