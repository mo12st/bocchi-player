## Next release cleanup (main, 13:32)
- Delete the Listen Together source (compiled but unreachable now: no UI, no server, init is a no-op). Do not do it this release.
- Final release must attach the Automix model files named model_<file> (see AutomixModels.RELEASE_URL, now mo12st/bocchi-player releases). Confirm the download after publishing.

# Bocchi backlog — what Mostafa asked for, in his order

## FINAL STEP, after everything else (main, 13:04). Not before.
- One clean new repo with both codebases, Aria and BitChord (Bocchi), together.
  His words: "merge the Aria code and the BitChord code into a new repo".
  Not a fork, not this repo with its fork history.
- Until the build is green and the release is ready, keep building and
  releasing from this repo exactly as now. Do not break CI or release links.
- Then: create the new repo with the combined source as its initial state.
  README credits BitChord as the upstream (GPL-3.0-or-later) and says Aria is
  the earlier app whose features were carried over. Keep the licence intact.
- The final release and APK links point at the new repo.
- Tell main the repo name and URL BEFORE publishing anything to it.
- Settled by main (13:04): Aria source is https://github.com/mo12st/Aria, read
  only. Clone it and work from the clone: no commits, branches, force-pushes,
  release or tag edits on it. Code may be copied into the new repo. The ElTo
  repos stay untouched. Package stays com.bocchi.player; never com.aria.player;
  the two identities must not mix. README: BitChord upstream under
  GPL-3.0-or-later, and plainly that Aria was the earlier app, its code folded
  in. If the Aria repo lacks what is needed or cannot be read, tell main.


Read this file at the start of every wake. It is the list; the wake prompt is
only where we are in it.

## Shipping
- Publish v0.1.2-bocchi from the newest green build (5ccd869d at the time of
  writing). Direct arm64 APK link and SHA-256 to main. No narrative.
- Every new string needs `values/` and `values-ar/` (app and sharedUi).

## Layout (his 56769386)
- The 8D and Sound chips must not sit above the progress bar and push it up.
  One row, below it, aligned with the transport controls. Tighten the vertical
  spacing so the progress bar returns to where it was.

## Home and Library structure (his 56776483)
- Home: a big "continue listening" banner at the top (last played track or
  album, tap resumes), then a "recently played" row, then "made for you" built
  from his own library (most played, same artist, same genre), then the rest.
- Library: his own playlists (create/rename/delete), liked songs, all songs
  (dense, sort/group), then artists, albums, folders.
- All of it with Local only, offline, no account.

## Home and Local as first class (his 56755785)
- Home: section order and rhythm, card sizes, the hero, the recents row,
  spacing between sections, the source dropdown's place and look.
- Local: song rows (art, title, artist, duration, overflow), sorting and
  grouping, recently added, folders, the empty state with no files.
- Local must feel like the player, not a fallback tab.

## Source picker on the logo (his 56777726)
- Tapping the app logo / ring mark at the top of Home opens the source menu
  (Local, Spotify, YouTube Music) instead of a separate dropdown arrow.
- The active source stays visible in the header.

## Sources visibly different (his 56756197)
- Local: files, folders, recently added, sort/group, no recommendations.
- Spotify: account playlists/albums/artists, its own sections, a badge.
- YouTube Music: its feed and suggestions.
- Different section order and different empty/signed-out states per source.
- The source name visible in the header so he always knows where he is.

## Downloads into Local (his 56762907)
- Already true: files land in Music/Bocchi, MediaStore row inserted, Local
  scans Music. Missing: the open Local list does not refresh itself, and there
  is no configurable download folder. Add both; default to the scanned folder.
- Spotify cannot be downloaded (licence): browse/import only.
- No stream-ripper, ever.

## Sign-in (his 56763818)
- Spotify and YouTube Music sign-in end to end: opens, returns, stores the
  session, the source shows content. Real messages and a retry on failure,
  never a blank screen or a silent bounce. Test both on the emulator and
  report what actually worked. Local never asks for anything.

## Local metadata (his 56773352)
- Fill missing artist/title from filename patterns (Artist - Title,
  01 - Title, track numbers).
- Enrich from a free source: MusicBrainz + Cover Art Archive, and/or AcoustID.
- A clear "unknown artist" state, never blank rows.
- Manual tag editing: write back to the file or keep an override.
- Cache, work offline for what was already fetched, never rename or move a
  file without an explicit action.

## Cancelled / out
- Vocal isolation: cancelled by him (56753440/56753527). No stem models, no
  Prototype entry, no button.
- BitChord layout, Apple red, SF Pro/SF Symbols, pill everything: out.

## Honest status
- Playback, 8D, presets and offline browsing are still unproven on a device.
  The emulator harness has never started a track. Green means it compiles,
  installs and reaches Home.
- There is no visualizer in this fork. Do not claim one.

## Polish pass (main, 10:45 — his eye, in this order)
- The orange REPLAY badge on Home reads as a leftover dev control. Give it a
  real home or remove it.
- Home's scroll content needs bottom padding equal to mini player + tab bar:
  card labels ("Echo Valley / Layla Rahman", "Paper Boats", "Static Blo…") are
  cut off behind the chrome today.
- The equalizer sliders in the Sound sheet disagree with themselves: at 0 dB
  the thumb is at the far right while a separate marker sits in the centre.
  Thumb and marker must be the same value.
- Chip rows and carousels clip labels mid-word ("In your", "Cathedra") and the
  mood carousel runs off the edge. Scroll them with proper edge padding.
- The final screenshot set must include the same screens in Arabic, since that
  is what he actually sees.

## Open finding (10:40)
- A local file carrying a LYRICS tag shows "No lyrics for this track". The
  embedded reader and its unit test exist, so the failure is in the path, not
  the parser. Until it is fixed, translation cannot be shown for Local and the
  release notes may not claim it. Capture the Lyrics tag in logcat on the next
  shots run to see which branch returns empty.
