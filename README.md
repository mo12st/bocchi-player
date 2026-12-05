<p align="center">
  <img src="Banner.png" alt="Bocchi" width="720">
</p>

# Bocchi / بوتشي

A music player for Android that opens on the files already on your phone. No account, no
subscription, and no connection needed to play your own library. It is written in English
and in Egyptian Arabic, and the Arabic interface is right to left throughout.

`com.bocchi.player` · Android 8.0 (API 26) and up · release builds are arm64-v8a ·
GPL-3.0-or-later

**[Download the latest build](https://github.com/mo12st/bocchi-player/releases)**

---

## Contents

- [What it does](#what-it-does)
- [Screenshots](#screenshots)
- [Where the music comes from](#where-the-music-comes-from)
- [Install](#install)
- [Build from source](#build-from-source)
- [Privacy](#privacy)
- [Honest limits](#honest-limits)
- [Credits and licences](#credits-and-licences)
- [Disclaimer](#disclaimer)

---

## What it does

### Local library first

Home is your own music: recently added, a Continue listening card, moods and genres, and
your albums and artists. The library is scanned from the device with `READ_MEDIA_AUDIO`
(Android 13+) or storage permission on older versions. Nothing asks you to sign in, and
airplane mode changes nothing about playback.

A letter strip down the side of the library jumps through the alphabet, and it stays on
the physical right in Arabic too.

### Playback

Built on AndroidX Media3 (ExoPlayer) with a custom DSP chain running in Float32.

- Gapless playback, crossfade with an optional smart fade, and automix between tracks.
- Skip silence, playback speed, sleep timer with a fade-out.
- Loudness normalisation with a peak limiter, applied per track.
- Output options for people who care: 16-bit PCM or 32-bit float, USB DAC preference,
  bit-perfect routing, and a converted output for DACs that cap the sample rate.

### Sound

- A seven-band equaliser with a preset list, or a tone pad (tilt and contour) in the other
  tab, plus balance and a pre-amp. Sliders draw the 0 dB line.
- Fourteen sound presets besides Off: Radio, Concert, Water, Cathedral, Bass boost, Vocal,
  Night, Karaoke, Bright, Warm, Wide, Mono, LoFi and Noisy place.
- 8D audio in eight modes (Outside, Around, Behind, In your ear, Surround, Arc, Figure
  eight, Drift). The source is a point on a sphere around your head, convolved with
  measured head-related impulse responses, inside a small room.
- A stereo widener for plain spatial audio, and a reverb mix.

### Lyrics

- Synced lyrics from several providers, with the provider order and the enabled set both
  in Settings, and optional syllable-level sync.
- An offset control for lyrics that drift.
- Translation of the current song into the language you pick, including an Egyptian Arabic
  rendering. The Egyptian rendering is deliberately colloquial rather than literal, and the
  app labels it as approximate.
- Translation uses **your own Gemini API key**, pasted in Settings. Without a key the app
  falls back to a free endpoint.

### Library and files

- Downloads land in `Music/Bocchi` by default (the folder name is a setting) and appear in
  the local library immediately. Wi-Fi only and export-to-public-storage are settings.
- Missing artist and title are filled from the file name, and can be enriched from
  MusicBrainz and the Cover Art Archive. Both are settings you can turn off.
- Rename a track or fix its tags without touching the file: the edit is stored as an
  override, and the file is never renamed, moved or rewritten.
- Audio cache size, cache folder and a clear action in Settings.

### Around the app

- Replay: a yearly recap with slides and a shareable poster.
- A home-screen media widget and a Quick Settings playback tile.
- A Wear OS companion app and an Android TV app (see limits).
- Discord rich presence, Last.fm scrobbling, and backup to your own Google Drive.
- An in-app updater: it checks GitHub Releases, shows what changed, and downloads the APK.
- Twelve colour themes (including a true-black AMOLED one) with light, dark and system
  modes, a custom hue, two type treatments, and switches for the glass and blur effects if
  your phone would rather not.
- Roughly ninety settings in total, grouped under Playback, Sound, Lyrics, Downloads,
  Appearance, Home and Advanced.

---

## Screenshots

Taken on a Pixel 6 emulator (411 dp wide) by the project's own CI, from the release build,
with the test files CI generates. English and Arabic:

| Home (English) | Library | Home (Arabic, right to left) |
| --- | --- | --- |
| ![Home](docs/screenshots/home-en.png) | ![Library](docs/screenshots/library-en.png) | ![Home in Arabic](docs/screenshots/home-ar.png) |

---

## Where the music comes from

A switch at the top of Home picks the source. Each source has its own Home.

| Source | What it is | Needs |
| --- | --- | --- |
| **Local** | The audio files on the device. Everything works offline. | Nothing |
| **Spotify** | Browse your playlists and search Spotify's catalogue. | A Spotify session, signed in through Spotify's own web page |
| **YouTube Music** | Browse, search and stream from YouTube Music. | Signing in to a Google account in the app's web view |
| **Mixed** | Local and YouTube Music Home together. | As YouTube Music |

**Spotify is browse and import only.** Spotify's audio is DRM-protected and this app does
not and cannot play it: a track you pick from Spotify is matched to YouTube Music and plays
from there. Matching is a search, so it can land on a different version (a live take, a
remix, a cover) than the one you picked.

---

## Install

Release builds are **arm64-v8a only** and signed with a key the author keeps.

1. Open [Releases](https://github.com/mo12st/bocchi-player/releases) and download the
   `.apk` from the newest release. Test builds are marked "pre-release" and are the ones
   that are actually current.
2. Open the file on the phone. Android will ask you to allow installing from this source
   (Settings, Apps, Special access, Install unknown apps). That permission is required for
   any app installed outside a store.
3. Install. If a previous Bocchi build is installed, it updates in place, because every
   build is signed with the same key.

Two things about that key, since the repo is public:

- The signing key is **not** in this repository. A build you make from source with your own
  key will not install over a release build: uninstall first, or keep your own builds
  separate.
- Verify what you install. Each release lists its SHA-256, and the APK's signing
  certificate is stable across builds.

---

## Build from source

You need JDK 17, the Android SDK (compileSdk 37, build-tools current) and, for the native
parts, the NDK that the Gradle plugin asks for.

```bash
git clone https://github.com/mo12st/bocchi-player.git
cd bocchi-player
echo "sdk.dir=/path/to/Android/Sdk" > local.properties
./gradlew :app:assembleProdDebug
```

The debug APK lands in `app/build/outputs/apk/prod/debug/`.

For a release build you need your own keystore. Copy `keystore.properties.example` to
`keystore.properties` and fill it in, then:

```bash
./gradlew :app:assembleProdRelease
```

Release builds run R8 and resource shrinking, and lint is currently off in the release
variant.

The CI does more than compile: `.github/workflows/bocchi-release-test.yml` builds the
release APK, boots an emulator, generates test audio, proves playback through the media
session, repeats it in airplane mode and in Arabic, and uploads screenshots. `ci/shots.sh`
is that script and you can run it locally against a connected device.

---

## Privacy

The app has no analytics, no crash reporting and no account of its own. Nothing about your
library is uploaded anywhere.

**On the device**

- Your library, playlists and playback history stay in the app's private storage.
- The Gemini key you paste in Settings is stored in an encrypted preferences file backed by
  the Android Keystore, with no plaintext fallback. If the Keystore is unavailable the key
  is not saved at all. The key is never logged, and the UI only ever sees its last four
  characters.

**Off the device, only when you use the feature**

| What you do | What leaves the phone | Where it goes |
| --- | --- | --- |
| Play local files | Nothing | Nowhere |
| Use the YouTube Music source | Your Google session and the requests you make | YouTube Music / Google |
| Use the Spotify source | Your Spotify session and search terms | Spotify |
| Ask for a lyric translation | The lyric text, and your key | Google Gemini |
| Turn on metadata enrichment | Artist and title | MusicBrainz, Cover Art Archive |
| Turn on scrobbling | Track, artist, timestamps | Last.fm |
| Turn on Discord presence | Track and artist | Discord |
| Turn on Drive backup | The app's backup file | Your own Google Drive |
| Check for updates | Nothing but the request | GitHub |

**Permissions it asks for and why**: internet and network state (the sources, updates,
enrichment), media audio read (the library), notifications (playback controls), foreground
service and wake lock (playback continues with the screen off), modify audio settings
(equaliser and output routing), Bluetooth connect (headphones and car), install packages
(the in-app updater), vibrate (haptics).

---

## Honest limits

- **Spotify audio is never played.** DRM. It is matched to YouTube Music, and the match can
  be the wrong version.
- **YouTube Music sign-in has not been tested end to end** by the author on a clean device.
  The source is there and it works in the emulator's screenshots, but treat it as unfinished.
- **The Egyptian translation is approximate.** It is a machine rendering into colloquial
  Egyptian, labelled as such in the app, and it can be wrong about idiom.
- **8D loses some of the original.** It is a real convolution with measured head responses,
  and that costs air and some bass compared with Off. Mono files get no 8D at all, because
  the effect needs a left and a right. Switching modes cuts the effect's reverb tail rather
  than crossfading it.
- **Not on any store.** Sideload only, release builds are arm64 only, and lint is off in
  release builds.
- **The TV app's interface is not translated**, and Listen Together is compiled in but not
  reachable from the interface in this build.
- **Some phones kill the app in the background.** The cause is not identified yet; the
  foreground service is there and playback survives on the devices tested.
- This is one person's project, tested on a small number of phones.

---

## Credits and licences

Bocchi is a derivative of **[BitChord](https://github.com/kushagrasinghx/BitChord)** by
Kushagra Singh and its contributors, which is GPL-3.0. The original copyright notices and
licence headers stay in the source files exactly as they were. See [CREDITS.md](CREDITS.md)
and [NOTICE.md](NOTICE.md).

- **Licence**: [GNU GPL v3.0 or later](LICENSE). If you distribute a modified Bocchi, it has
  to stay under the GPL and carry the source.
- **8D audio**: the head-related impulse responses are derived from the MIT Media Lab's
  KEMAR measurements (Bill Gardner and Keith Martin, 1994), used under their terms, which
  require citation. The full citation and a description of what was done to the data are in
  [NOTICE.md](NOTICE.md).
- **Fonts**: Inter and Cairo (SIL Open Font License 1.1; the Cairo licence text is in
  `docs/licenses/`).
- **Icons**: Material Icons (Apache 2.0), plus icons drawn for this app.
- Everything else it stands on is listed in `CREDITS.md`, including AndroidX Media3,
  Jetpack Compose, Coil, Haze and the Kotlin standard library.

---

## Disclaimer

Bocchi is a personal project. It is not affiliated with, endorsed by, or connected to
Spotify, YouTube, Google, Apple, Last.fm or Discord. Those names are used only to say what
the app talks to. If you use those services through it, you are using your own account
under their terms.
