# How to land the remaining backlog items

Written at 5:35am so a later session does not have to rediscover any of this.

## Home: continue listening, recently played, made for you
Home renders whatever `List<HomeShelf>` the view model produces
(`sharedUi/.../ui/screens/HomeScreen.kt`, `itemsIndexedShelves`). So do not
touch the screen's layout: build the shelves in the view model for the Local
source.

- Banner: a new `HomeShelf` variant or a `HomeScreen` parameter carrying the
  last played `Song` (artwork, title, artist, a play button). Tapping resumes.
  It belongs above the first shelf, not inside the lazy list, so it stays put.
- Recently played: a shelf of the last N distinct tracks, from play history.
  Find the history source first: grep `AppSettings` for `playCount`,
  `lastPlayed`, `history`, `recentlyPlayed`; `MainViewModel` already feeds a
  `recentlyPlayedLoading` flag, so something is already loading recents.
- Made for you: from his own library only — most played artists, then same
  artist, then same album; no network. A shelf whose items are local `Song`s.
- Order for Local: banner, recently played, made for you, then the rest.

## Library structure (Local)
- Playlists: create/rename/delete already exist for the offline groups
  (`offlinePlaylistGroups`, `onCreatePlaylist`); confirm rename and delete are
  wired and give them a header row.
- Liked songs: the liked set is already a playlist-like group; surface it as
  its own row above All songs.
- All songs: the dense list is `LocalFolder` with `LocalFolderTab.SONGS` and
  the sort menu (`localMusicSort`, `localMusicViewType`).
- Then Artists, Albums, Folders: the same `LocalFolder` tabs.
- Everything Local-only, offline, no account.

## Per-source Home identity
- Local: files, folders, recently added, sort/group, no recommendations.
- Spotify: account playlists/albums/artists, own section order, a badge.
- YouTube Music: its feed and suggestions.
- The header already names the active source (fd31b22f). Add the badge next
  to the section list, and give each source its own empty and signed-out copy.

## Downloads refresh Local
- Files already land in `Music/Bocchi` and get a MediaStore row. Add a refresh
  signal after a completed download that the open Local list listens to, and a
  configurable download folder defaulting to the Music folder Local scans
  (`DownloadStore.FOLDER`, `LocalMediaRepository`).
- Spotify: browse/import only, no download button. No stream-ripper.

## Metadata for files with no artist
- Parse `Artist - Title`, `01 - Title`, `01. Artist - Title`, track numbers.
- Unknown artist: a clear label, never a blank row (partly there:
  `unknown_artist` string is used in `LocalFolder`).
- Enrich from MusicBrainz + Cover Art Archive behind a switch, cached, offline
  for what was already fetched. Never rename or move a file.
- Manual tag editing: an override store is safer than rewriting files; write
  back only on an explicit action.

## Sign-in
- The fork signs in with WebView cookies, not an OAuth redirect, so the
  package rename is not the problem. Drive both flows in the emulator harness,
  screenshot each step, and report what actually happened.
- Spotify needs a registered client id; if none exists, say so plainly.
- YouTube sign-in is optional per main. If Google blocks it, ship a message.

## Build traps that cost a red build
- App-module resource must exist in `app/src/main/res` values AND values-ar.
- New Compose calls need their imports (Arrangement, Shapes, RoundedCornerShape,
  dp, stringResource).
- An `AudioProcessor` member cannot be named `isActive`.
- Reverb delay lines need `length` as a property.

## Found: the play history already exists
`app/.../data/stats/ListeningStats.kt` records every play: `record(song,
playedMs, countsAsPlay)` writes per-track, per-artist and per-album counts into
day buckets, and `suspend fun summary(period: ReplayPeriod): ReplaySummary`
returns ranked songs, artists, albums, genres and `since`. That is the source
for Home's rows — no new store needed.

- Continue listening banner: the newest entry (track with the latest play).
  If `RankedSong` carries no timestamp, add one field to it rather than a new
  table.
- Recently played: `summary(WEEK).songs` in play order, capped at 12.
- Made for you: `summary(MONTH).artists` and `.albums` mapped back onto the
  local library, so every item is one of his own files.
- It is all local, so it works offline and needs no account.
