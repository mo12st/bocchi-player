package com.bocchi.player.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.absolutePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Sort
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.bocchi.player.R
import com.bocchi.player.data.model.HomeShelf
import com.bocchi.player.data.model.ShelfItem
import com.bocchi.player.data.model.Song
import com.bocchi.player.data.settings.LocalMusicSort
import com.bocchi.player.data.sortedForLibrary
import com.bocchi.player.ui.components.ALPHABET_STRIP_CLEARANCE
import com.bocchi.player.ui.components.AlphabetIndex
import com.bocchi.player.ui.components.MessageState
import com.bocchi.player.ui.components.alphabetIndex
import com.bocchi.player.ui.components.PAGE_GUTTER
import com.bocchi.player.ui.components.SongRow

/**
 * The Library tab when the catalogue is the phone's own files.
 *
 * Every song on the device in one list, in the order the sort menu says. The
 * order is the same setting a Local Music folder's top bar writes, so changing
 * it here changes it there: one answer to "how do I like my songs sorted".
 */
@Composable
fun LocalLibraryScreen(
    songs: List<Song>,
    sort: LocalMusicSort,
    onSortChange: (LocalMusicSort) -> Unit,
    listState: LazyListState,
    currentSong: Song?,
    isPlaying: Boolean,
    onSongClick: (List<Song>, Int) -> Unit,
    onSongLongPress: (Song) -> Unit,
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
    /** What a row's ⋮ does, when it should differ from holding the row. */
    onSongMore: ((Song) -> Unit)? = null,
    /** The way into the folders page: artists, albums, playlists and directories. */
    onOpenFolders: (() -> Unit)? = null,
    /**
     * The local section's own entries: Downloads, Local Music, Playlists, Liked
     * songs, and whatever else the device can reach. The same list, drawn by the
     * same composable, as the account library's — one library, one row style.
     */
    links: List<LibraryLink> = emptyList(),
    /** Opens one of [links]. */
    onLinkClick: (ShelfItem) -> Unit = {},
    /**
     * The device's albums and artists, as the cards the rest of the app draws
     * for a collection. Empty when the tags name nothing worth a shelf, which
     * is what a folder of loose files looks like.
     */
    extraShelves: List<HomeShelf> = emptyList(),
    onShelfItemClick: (ShelfItem) -> Unit = {},
    onShelfItemLongPress: (ShelfItem) -> Unit = {},
) {
    val sorted = remember(songs, sort) { songs.sortedForLibrary(sort) }
    Column(modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    start = PAGE_GUTTER,
                    end = PAGE_GUTTER - 4.dp,
                    top = contentPadding.calculateTopPadding() + 2.dp,
                    bottom = 2.dp,
                ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = pluralStringResource(R.plurals.song_count_plural, sorted.size, sorted.size),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.weight(1f))
            // The count and the order, nothing else: the "Local Music" label
            // that used to sit here took the width the sort control needed, and
            // in Arabic the full order name wrapped letter by letter over four
            // lines and ran into the header above it.
            var pickSort by remember { mutableStateOf(false) }
            Box {
                TextButton(onClick = { pickSort = true }) {
                    Icon(
                        Icons.Rounded.Sort,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = sort.compactLabel(),
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Icon(
                        Icons.Rounded.ExpandMore,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                }
                DropdownMenu(expanded = pickSort, onDismissRequest = { pickSort = false }) {
                    LocalMusicSort.entries.forEach { option ->
                        DropdownMenuItem(
                            text = { Text(option.localizedLabel()) },
                            onClick = {
                                pickSort = false
                                onSortChange(option)
                            },
                        )
                    }
                }
            }
        }
        // The letters down the edge only make sense while the list runs A to Z,
        // so the strip is built from the same sorted list the rows come from and
        // slides away when the order is a date.
        val (indexLetters, indexStarts) = remember(sorted) { sorted.alphabetIndex() }
        val alphabetical = sort == LocalMusicSort.TITLE_ASC || sort == LocalMusicSort.TITLE_DESC
        val stripShowing = alphabetical && indexLetters.size > 1
        // The shelves above the songs are one row each, so the songs start after them.
        val songOffset = extraShelves.size + if (sorted.isEmpty()) 1 else 0
        Box(
            Modifier
                .weight(1f)
                .fillMaxWidth(),
        ) {
        // The top padding already sits above the header; the list keeps only the
        // bottom clearance for the mini player and tab bar, so no gap is doubled.
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(bottom = contentPadding.calculateBottomPadding() + 16.dp),
        ) {
            // The collections first, in the same cards the account's library
            // uses, so this page reads as a library rather than a file dump:
            // a phone's tags do name albums and artists, and until now the only
            // way to see them was to leave the tab for the folders page.
            // The entries first, in the order the app has always listed them:
            // what is on the phone, then the two things a person makes out of
            // it, playlists and liked songs, each a tap away from here.
            if (links.isNotEmpty()) {
                item(key = "links") { LibraryLinkList(links = links, onClick = onLinkClick) }
            }
            extraShelves.forEach { shelf ->
                item(key = "shelf:${shelf.title}") {
                    // The shelves clear the strip the way the song rows below
                    // them do: its own width plus its inset, on the side it is
                    // pinned to. Without this the outermost card sat under the
                    // strip, which is what the Arabic frame showed.
                    Box(Modifier.absolutePadding(right = if (stripShowing) ALPHABET_STRIP_CLEARANCE else 0.dp)) {
                        LibraryGridShelf(
                            shelf = shelf,
                            onItemClick = onShelfItemClick,
                            onItemLongPress = onShelfItemLongPress,
                            onShowAll = null,
                        )
                    }
                }
            }
            if (sorted.isEmpty()) {
                item(key = "empty") {
                    MessageState(stringResource(R.string.home_local_empty))
                }
            } else {
                itemsIndexed(sorted, key = { _, song -> song.videoId }) { index, song ->
                    // While the letters are showing they take the strip's width
                    // off the end of a song row, so the row's three-dot button
                    // is never underneath the strip. The shelves above keep the
                    // full width: padding the whole list cut their cards short
                    // of the screen edge instead of letting them peek off it.
                    // 26dp of strip plus the 8dp it is inset by, so a row ends
                    // before the gutter rather than under it.
                    Box(Modifier.absolutePadding(right = if (stripShowing) 34.dp else 0.dp)) {
                        SongRow(
                            song = song,
                            onClick = { onSongClick(sorted, index) },
                            onLongPress = { onSongLongPress(song) },
                            onMore = onSongMore?.let { more -> { more(song) } },
                            isCurrent = currentSong?.videoId == song.videoId,
                            isPlaying = isPlaying && currentSong?.videoId == song.videoId,
                        )
                    }
                }
            }
        }
        AlphabetStrip(
            visible = stripShowing,
            // Kept a clear step in from the glass: flush against the edge the
            // pill's own rounded ends were cut off by the screen.
            modifier = Modifier
                // Pinned to the physical right in Arabic too, by instruction:
                // Start is the right edge in RTL, End the left.
                .align(
                    if (LocalLayoutDirection.current == LayoutDirection.Rtl) {
                        Alignment.BottomStart
                    } else {
                        Alignment.BottomEnd
                    },
                )
                .absolutePadding(
                    right = 8.dp,
                    bottom = contentPadding.calculateBottomPadding() + 16.dp,
                ),
            letters = indexLetters,
            songStarts = indexStarts,
            songOffset = songOffset,
            listState = listState,
            songCount = sorted.size,
        )
        }
    }
}

/**
 * The letter strip, with its own slide so it leaves rather than vanishes when
 * the order stops being alphabetical. Kept out of the page's Column scope on
 * purpose: inside that scope the call resolves to the Column's own
 * AnimatedVisibility, which cannot be placed in the Box the strip sits in.
 */
@Composable
private fun AlphabetStrip(
    visible: Boolean,
    modifier: Modifier = Modifier,
    letters: List<String>,
    songStarts: List<Int>,
    songOffset: Int,
    listState: LazyListState,
    songCount: Int = -1,
) {
    AnimatedVisibility(
        visible = visible,
        modifier = modifier,
        enter = fadeIn(tween(170)) + slideInHorizontally(tween(190)) { it / 2 },
        exit = fadeOut(tween(150)) + slideOutHorizontally(tween(170)) { it / 2 },
    ) {
        AlphabetIndex(
            letters = letters,
            songStarts = songStarts,
            songOffset = songOffset,
            listState = listState,
            songCount = songCount,
        )
    }
}
