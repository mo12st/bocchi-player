package com.bocchi.player.ui.components

import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bocchi.player.data.model.Song
import kotlinx.coroutines.launch

/**
 * The letters down the edge of a long, alphabetically sorted list.
 *
 * The strip only ever offers letters the list actually starts a song with, in
 * the order the list runs, so every letter you can press goes somewhere. A
 * title that opens with "ال" is filed under the letter after it: otherwise half
 * an Arabic library sits under ا and the strip stops being an index.
 *
 * Holding and sliding down the strip scrolls with the finger; the letter under
 * it, and the letter the list has scrolled to, are drawn in the accent colour
 * so the strip says where you are without a bubble over the rows.
 */
@Composable
fun AlphabetIndex(
    letters: List<String>,
    /** Where each letter starts, as an index into the song list. */
    songStarts: List<Int>,
    /** Where the songs begin in the lazy list, after any shelves above them. */
    songOffset: Int,
    listState: LazyListState,
    modifier: Modifier = Modifier,
) {
    if (letters.isEmpty()) return
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    var stripHeight by remember { mutableIntStateOf(0) }
    var touched by remember { mutableIntStateOf(-1) }

    // The letter the top of the list is sitting on, recomputed as it scrolls.
    val scrolledLetter by remember(letters, songStarts, songOffset, listState) {
        derivedStateOf {
            val firstSong = listState.firstVisibleItemIndex - songOffset
            if (firstSong < 0) -1 else songStarts.indexOfLast { it <= firstSong }
        }
    }

    fun letterAt(y: Float): Int {
        if (stripHeight <= 0 || letters.size == 1) return 0
        val row = with(density) { (y / stripHeight * letters.size).toInt() }
        return row.coerceIn(0, letters.lastIndex)
    }

    fun jump(index: Int) {
        touched = index
        scope.launch { listState.scrollToItem(songOffset + songStarts[index]) }
    }

    Surface(
        modifier = modifier
            .width(22.dp)
            .onSizeChanged { stripHeight = it.height },
        shape = RoundedCornerShape(11.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.72f),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .pointerInput(letters.size, stripHeight, songStarts, songOffset) {
                    detectTapGestures { offset -> jump(letterAt(offset.y)) }
                }
                .pointerInput(letters.size, stripHeight, songStarts, songOffset) {
                    detectDragGestures(
                        onDragStart = { offset -> jump(letterAt(offset.y)) },
                        onDragEnd = { touched = -1 },
                        onDragCancel = { touched = -1 },
                    ) { change, _ ->
                        change.consume()
                        val index = letterAt(change.position.y)
                        if (index != touched) jump(index)
                    }
                },
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.padding(vertical = 6.dp),
            ) {
                letters.forEachIndexed { index, letter ->
                    val active = index == touched || (touched < 0 && index == scrolledLetter)
                    Text(
                        text = letter,
                        fontSize = if (active) 11.sp else 9.sp,
                        lineHeight = 11.sp,
                        fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                        textAlign = TextAlign.Center,
                        color = if (active) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f)
                        },
                    )
                }
            }
        }
    }
}

/** A song's place in an alphabetical index: its first letter, or the letter after "ال". */
private fun Song.indexLetter(): String {
    val title = title.trim()
    if (title.isEmpty()) return "#"
    val start = if (title.length > 2 && title.startsWith("ال")) 2 else 0
    val first = title.drop(start).firstOrNull() ?: return "#"
    return if (first.isLetter()) first.uppercaseChar().toString() else "#"
}

/**
 * The letters [songs] can be jumped to, in the order the list runs, with the
 * index each one starts at. Only letters that actually open a song appear.
 */
fun List<Song>.alphabetIndex(): Pair<List<String>, List<Int>> {
    val letters = ArrayList<String>()
    val starts = ArrayList<Int>()
    forEachIndexed { index, song ->
        val letter = song.indexLetter()
        if (letters.lastOrNull() != letter) {
            letters += letter
            starts += index
        }
    }
    return letters to starts
}
