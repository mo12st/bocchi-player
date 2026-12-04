# Bocchi / بوتشي

A music player for the files on your phone. It opens on your own library, plays with no
account and no connection, and reads right to left in Egyptian Arabic as naturally as it
reads left to right in English.

Package `com.bocchi.player`. Android 8.0 and up. Free, GPL-3.0-or-later.

## What it is

**Local first.** Home is your library: recently added, a Continue banner, moods, your
music. Nothing asks you to sign in. Airplane mode changes nothing.

**Arabic first.** The whole app is translated into Egyptian Arabic and laid out right to
left, from the tab bar to the player. Switch the language and the same screens flip.

**A real sound sheet.** One sheet from the player, with 8D audio (Outside, Around, Behind,
In your ear, Surround), presets (Radio, Concert, Water, Cathedral, Bass boost, Vocal,
Night, Karaoke) and a seven-band equalizer whose sliders show the 0 dB line.

**One source switch.** The switch at the top of Home picks between Local, Spotify and YouTube Music.
Each source has its own Home. Spotify is browse and import only. YouTube Music needs its
own sign-in and is optional.

**Your files stay yours.**
- Downloads land in `Music/Bocchi` (the folder is a setting) and show up in Local at once.
- Missing artist and title are filled from the file name, and can be enriched from
  MusicBrainz and the Cover Art Archive. Turn it off in Settings.
- Edit a track's name and tags. The edit is kept as an override, and the file is never
  renamed or moved.

## What it is not

- Not a stream ripper. Spotify tracks are never downloaded.
- No visualizer, and no vocal isolation.
- Not on a store yet: debug builds only, see Releases.
- Spotify sign-in is not part of this release.

## Build

You need JDK 17 and the Android SDK.

```
touch local.properties
./gradlew :app:assembleProdDebug
```

The APK lands in `app/build/outputs/apk/prod/debug/`. `ci/shots.sh` runs the app on an
emulator, proves playback from the media session, repeats it in airplane mode and in
Arabic, and saves screenshots.

## Layout

- `app/` the Android app
- `shared/`, `sharedUi/` shared logic and screens
- `wearos/`, `tv/` companion apps
- `backend/`, `web/` services and site
- `aria/` the source of Aria, the app that came before this one. It is not built here.
- `ci/` the backlog, the plan and the device test scripts

## Credits and licence

See [CREDITS.md](CREDITS.md). Licence: [GPL-3.0-or-later](LICENSE).
