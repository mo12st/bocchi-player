package com.bocchi.player.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bocchi.player.R
import com.bocchi.player.data.LocalGroups
import com.bocchi.player.data.model.HomeShelf
import com.bocchi.player.data.model.ShelfItem
import com.bocchi.player.data.model.Song
import com.bocchi.player.data.settings.AppSettings
import com.bocchi.player.data.spotify.SPOTIFY_PAGE_PREFIX
import com.bocchi.player.data.spotify.SpotifyLibrary
import com.bocchi.player.data.spotify.SpotifyPlaylist

/**
 * The shelves the Library page draws for the sources it does not own: the
 * device's own albums and artists, and the Spotify account's playlists.
 *
 * Mixed mode exists because the listener asked for one Library rather than a
 * different one per source, so this is what makes the page mixed: the same
 * cards, in the same rows, from all three catalogues on one screen. Local is
 * always here — it needs no account and no connection — while the Spotify
 * shelves only appear once there is a session, and simply do not exist
 * otherwise rather than standing in as an empty row asking to be filled.
 *
 * The builders are plain functions over plain lists: grouping and ordering a
 * phone's tags is the kind of thing that goes wrong quietly, so it is kept out
 * of the composables where it can be read and tested on its own.
 */
object LibraryShelves {
    /** The device folder every local grouping on this page belongs to. */
    private const val LOCAL_FOLDER = "local:all"

    /**
     * The device's albums, one card each, named for the tag rather than the
     * folder they sit in — a card is a release, and two discs of the same album
     * are the same card.
     *
     * An album with no name in its tags is left out: there is nothing to call
     * the card, and "Unknown album" forty times is not a shelf anyone browses.
     * Those tracks are still in the song list below.
     */
    fun localAlbums(songs: List<Song>, title: String, subtitle: String): HomeShelf? {
        val albums = songs
            .mapNotNull { song ->
                val name = song.albumName?.trim().orEmpty()
                if (name.isEmpty()) null else name to song
            }
            .groupBy({ it.first }, { it.second })
        if (albums.isEmpty()) return null
        val items = albums.entries
            .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.key })
            .map { (name, tracks) ->
                ShelfItem(
                    title = name,
                    subtitle = tracks.first().artist,
                    thumbnailUrl = coverOf(tracks),
                    videoId = null,
                    browseId = LocalGroups.albumPageId(LOCAL_FOLDER, name),
                )
            }
        return HomeShelf(title = title, subtitle = subtitle, items = items)
    }

    /**
     * The device's artists, one card each, in the same name order the album
     * shelf uses. The cover is whatever the first of their tracks carries,
     * which is the best a folder of files can offer — an artist has no picture
     * of their own in a tag.
     */
    fun localArtists(songs: List<Song>, title: String, subtitle: String): HomeShelf? {
        val artists = songs
            .mapNotNull { song ->
                val name = song.artist.trim()
                if (name.isEmpty()) null else name to song
            }
            .groupBy({ it.first }, { it.second })
        if (artists.isEmpty()) return null
        val items = artists.entries
            .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.key })
            .map { (name, tracks) ->
                ShelfItem(
                    title = name,
                    subtitle = "",
                    thumbnailUrl = coverOf(tracks),
                    videoId = null,
                    browseId = LocalGroups.artistPageId(LOCAL_FOLDER, name),
                )
            }
        return HomeShelf(title = title, subtitle = subtitle, items = items)
    }

    /**
     * The signed-in Spotify account's playlists, as the same cards. The browse
     * id is the app's own Spotify page id, so a tap lands on the playlist page
     * the Spotify route already opens — no second way in.
     */
    fun spotifyPlaylists(playlists: List<SpotifyPlaylist>, title: String): HomeShelf? {
        if (playlists.isEmpty()) return null
        val items = playlists.map { playlist ->
            ShelfItem(
                title = playlist.name,
                subtitle = playlist.owner.orEmpty(),
                thumbnailUrl = playlist.imageUrl,
                videoId = null,
                browseId = SPOTIFY_PAGE_PREFIX + playlist.id,
            )
        }
        return HomeShelf(title = title, items = items)
    }

    /** The first cover in a group that actually has one, rather than the first track's null. */
    private fun coverOf(tracks: List<Song>): String? =
        tracks.firstOrNull { !it.thumbnailUrl.isNullOrBlank() }?.thumbnailUrl
}

/**
 * The device's own shelves, read live off the tags already loaded: albums and
 * artists, in the cards the rest of the app draws a collection in.
 *
 * Shared by Local, where this is what sits above the song list, and by Mixed,
 * where it is the local third of the page.
 */
@Composable
fun rememberDeviceShelves(localSongs: List<Song>): List<HomeShelf> {
    val albums = stringResource(R.string.albums)
    val artists = stringResource(R.string.artists)
    val fromDevice = stringResource(R.string.library_from_device)
    return remember(localSongs, albums, artists, fromDevice) {
        listOfNotNull(
            LibraryShelves.localAlbums(localSongs, albums, fromDevice),
            LibraryShelves.localArtists(localSongs, artists, fromDevice),
        )
    }
}

/**
 * The Mixed-mode shelves: the device's own, plus the Spotify account's
 * playlists, fetched here so the Library page needs no loader of its own.
 *
 * A blank session is not an error and not a spinner: it means there is no
 * Spotify side to mix, and the page simply has one shelf fewer.
 */
@Composable
fun rememberMixedShelves(localSongs: List<Song>): List<HomeShelf> {
    val device = rememberDeviceShelves(localSongs)
    val cookie by AppSettings.spotifySpdcToken.collectAsStateWithLifecycle()
    var playlists by remember { mutableStateOf<List<SpotifyPlaylist>>(emptyList()) }
    LaunchedEffect(cookie) {
        if (cookie.isBlank()) {
            playlists = emptyList()
            return@LaunchedEffect
        }
        playlists = runCatching { SpotifyLibrary.playlists() }.getOrDefault(emptyList())
    }
    val spotify = stringResource(R.string.spotify)
    val spotifyShelf = remember(playlists, spotify) { LibraryShelves.spotifyPlaylists(playlists, spotify) }
    return remember(device, spotifyShelf) { device + listOfNotNull(spotifyShelf) }
}
