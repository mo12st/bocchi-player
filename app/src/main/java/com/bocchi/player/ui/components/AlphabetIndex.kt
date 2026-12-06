package com.bocchi.player.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.absolutePadding
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bocchi.player.data.filingLetter
import com.bocchi.player.data.model.Song
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * The letters down the edge of a long, alphabetically sorted list.
 *
 * The strip only ever offers letters the list actually starts a song with, in
 * the order the list runs, so every letter you can press goes somewhere. A
 * title that opens with "ال" is filed under the letter after it, by the same
 * key the list is sorted with, so no letter is ever split into two runs.
 *
 * Holding and sliding down the strip scrolls with the finger. The letter under
 * the finger swells a little and names itself in a bubble set beside the strip,
 * clear of the finger itself, and the letter the list has scrolled to stays in
 * the accent colour so the strip says where you are.
 *
 * Every animation here is a short [tween] with no spring: Compose scales its
 * animation clock by the system's animator duration scale, so turning animations
 * off in Settings removes the slide and the swell rather than leaving the strip
 * half-animated.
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
    /** How many songs the list holds, so the last letter knows where it ends. */
    songCount: Int = -1,
    /**
     * The height the strip has to live in. Rows are 13dp while they fit; a
     * library with more letters than that squeezes them, down to a floor, so
     * the strip never grows past the space it was given and never rides up over
     * the page's header or its tabs.
     */
    maxHeight: Dp = Dp.Infinity,
) {
    if (letters.isEmpty()) return
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val haptics = LocalHapticFeedback.current
    var stripHeight by remember { mutableIntStateOf(0) }
    var touched by remember { mutableIntStateOf(-1) }
    var touchY by remember { mutableFloatStateOf(0f) }

    // The letter the top of the list is sitting on, recomputed as it scrolls.
    val scrolledLetter by remember(letters, songStarts, songOffset, listState) {
        derivedStateOf {
            val firstSong = listState.firstVisibleItemIndex - songOffset
            if (firstSong < 0) -1 else songStarts.indexOfLast { it <= firstSong }
        }
    }

    // The bubble outlives the finger by the length of its fade, so it leaves
    // rather than blinking out.
    var bubbleMounted by remember { mutableStateOf(false) }
    val holding = touched >= 0
    LaunchedEffect(holding) {
        if (holding) {
            bubbleMounted = true
        } else {
            delay(140)
            bubbleMounted = false
        }
    }
    val bubbleAlpha by animateFloatAsState(
        targetValue = if (holding) 1f else 0f,
        animationSpec = tween(if (holding) 120 else 140),
    )
    val bubbleScale by animateFloatAsState(
        targetValue = if (holding) 1f else 0.88f,
        animationSpec = tween(160),
    )
    // One clock for the swell: the letter under the finger grows, the rest stay.
    val touchScale by animateFloatAsState(
        targetValue = if (holding) 1.3f else 1f,
        animationSpec = tween(140),
    )

    fun letterAt(y: Float): Int {
        if (stripHeight <= 0 || letters.size == 1) return 0
        val row = with(density) { (y / stripHeight * letters.size).toInt() }
        return row.coerceIn(0, letters.lastIndex)
    }

    /** Where inside its own letter the finger is, 0 at the letter's first song. */
    fun offsetWithinLetter(y: Float, index: Int): Int {
        if (stripHeight <= 0 || letters.size == 1) return 0
        val exact = (y / stripHeight * letters.size).coerceIn(0f, letters.size.toFloat() - 0.0001f)
        val fraction = (exact - index).coerceIn(0f, 1f)
        val start = songStarts[index]
        val end = if (index + 1 < songStarts.size) songStarts[index + 1] else songCount
        val span = (end - start).coerceAtLeast(1)
        return start + (fraction * span).toInt().coerceAtMost(span - 1)
    }

    fun lastItem(): Int = if (songCount > 0) songCount - 1 else Int.MAX_VALUE

    /** A tap, or the start of a drag: land on the letter's first song. */
    fun jump(index: Int) {
        if (index != touched) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        touched = index
        val target = (songOffset + songStarts[index]).coerceAtMost(lastItem())
        scope.launch { listState.scrollToItem(target) }
    }

    /**
     * While the finger is down the list follows it through the letter, not just
     * from letter to letter: the finger's place inside the strip's row for that
     * letter picks a song inside the letter's run, so sliding a few pixels moves
     * the list a few rows.
     */
    fun follow(y: Float, index: Int) {
        if (index != touched) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        touched = index
        val target = (songOffset + offsetWithinLetter(y, index)).coerceAtMost(lastItem())
        scope.launch { listState.scrollToItem(target) }
    }

    // The strip is 22dp wide and the bubble is far wider than that, so the
    // bubble is drawn beside it: Compose does not clip a child to its parent
    // unless something asks it to, and nothing on this path does.
    Box(modifier = modifier) {
        Surface(
            modifier = Modifier
                // Wider than it was, and more opaque: at 22dp and 72% the strip
                // read as a smudge on the edge of a shelf rather than as an
                // index, and its letters crowded each other.
                .width(26.dp)
                .onSizeChanged { stripHeight = it.height },
            shape = RoundedCornerShape(13.dp),
            // Solid, not translucent: the strip is a gutter of its own, and a
            // shelf card peeking underneath it showed through the letters.
            color = MaterialTheme.colorScheme.surfaceVariant,
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .pointerInput(letters.size, stripHeight, songStarts, songOffset) {
                        detectTapGestures { offset ->
                            touchY = offset.y
                            jump(letterAt(offset.y))
                        }
                    }
                    .pointerInput(letters.size, stripHeight, songStarts, songOffset) {
                        detectDragGestures(
                            onDragStart = { offset ->
                                touchY = offset.y
                                jump(letterAt(offset.y))
                            },
                            onDragEnd = {
                                // Let go and the list settles on the first song
                                // of the letter the finger stopped on.
                                val index = touched
                                touched = -1
                                if (index >= 0) {
                                    val target = (songOffset + songStarts[index]).coerceAtMost(lastItem())
                                    scope.launch { listState.scrollToItem(target) }
                                }
                            },
                            onDragCancel = { touched = -1 },
                        ) { change, _ ->
                            change.consume()
                            touchY = change.position.y
                            follow(change.position.y, letterAt(change.position.y))
                        }
                    },
            ) {
                // 13dp a letter while the strip has the room; squeezed to fit
                // the height it was given when it does not, never below 10dp.
                val rowHeight = if (maxHeight != Dp.Infinity) {
                    ((maxHeight - 10.dp) / letters.size).coerceIn(10.dp, 13.dp)
                } else {
                    13.dp
                }
                val letterSize = if (rowHeight < 12.dp) 9.sp else 10.sp
                // Text measures its leading in sp, not dp, so the row height
                // goes through the density rather than being read as one.
                val rowLeading = with(LocalDensity.current) { rowHeight.toSp() }
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.padding(vertical = 5.dp),
                ) {
                    letters.forEachIndexed { index, letter ->
                        val active = index == touched || (touched < 0 && index == scrolledLetter)
                        Box(
                            modifier = Modifier
                                .width(26.dp)
                                .height(rowHeight),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = letter,
                                fontSize = letterSize,
                                lineHeight = rowLeading,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                                textAlign = TextAlign.Center,
                                color = if (active) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f)
                                },
                                modifier = Modifier.graphicsLayer {
                                    val scale = if (index == touched) touchScale else 1f
                                    scaleX = scale
                                    scaleY = scale
                                },
                            )
                        }
                    }
                }
            }
        }
        if (bubbleMounted && stripHeight > 0) {
            val bubble = 44.dp
            val gap = 8.dp
            val top = (touchY - with(density) { bubble.toPx() } / 2f)
                .coerceIn(0f, (stripHeight - with(density) { bubble.toPx() }).coerceAtLeast(0f))
            Box(
                modifier = Modifier
                    .offset {
                        IntOffset(
                            x = -with(density) { (bubble + gap).toPx() }.roundToInt(),
                            y = top.roundToInt(),
                        )
                    }
                    .size(bubble)
                    .graphicsLayer {
                        alpha = bubbleAlpha
                        scaleX = bubbleScale
                        scaleY = bubbleScale
                    }
                    .background(MaterialTheme.colorScheme.primary, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = letters.getOrNull(touched).orEmpty(),
                    fontSize = 20.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onPrimary,
                )
            }
        }
    }
}

/** A song's place in an alphabetical index: see [filingLetter]. */
private fun Song.indexLetter(): String = title.filingLetter()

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

/** Width a song row gives up at its end while the strip is showing. */
val ALPHABET_STRIP_CLEARANCE = 30.dp

/**
 * The strip as an overlay on a list's own Box: slides in and out with [visible],
 * sits on the physical right edge in Arabic too, and clears [bottomInset] (the
 * mini player and tab bar). [songOffset] is how many lazy-list items come before
 * the first song on that page.
 */
@Composable
/**
 * The lane the strip lives in: its own width, its gutter and a little air. A
 * list that carries a strip reserves this much on its end side, so the strip
 * sits in a lane of its own instead of on top of the outermost card. End, not
 * right: in a right to left layout the lane mirrors with the strip.
 */
val AlphabetStripLane: Dp = 40.dp

fun BoxScope.AlphabetStripOverlay(
    visible: Boolean,
    songs: List<Song>,
    songOffset: Int,
    listState: LazyListState,
    bottomInset: Dp,
    /** Clear of the page's own header and tabs, which the strip must never ride over. */
    topInset: Dp = 0.dp,
) {
    val (letters, starts) = androidx.compose.runtime.remember(songs) { songs.alphabetIndex() }
    val show = visible && letters.size > 1
    // The space left between the two insets, which the strip is not allowed to
    // grow past however many letters the list has.
    val screen = LocalConfiguration.current.screenHeightDp.dp
    val room = (screen - topInset - bottomInset).coerceAtLeast(120.dp)
    AnimatedVisibility(
        visible = show,
        modifier = Modifier
            // Pinned to the physical right edge in both directions, by
            // instruction (see 0.1.29): Start is the right edge in RTL, End the
            // left, so the side is asked for explicitly rather than mirrored.
            // The gutter is absolute for the same reason.
            .align(
                if (LocalLayoutDirection.current == LayoutDirection.Rtl) Alignment.BottomStart else Alignment.BottomEnd,
            )
            .absolutePadding(top = topInset, right = 8.dp, bottom = bottomInset),
        enter = fadeIn(tween(170)) + slideInHorizontally(tween(190)) { it / 2 },
        exit = fadeOut(tween(150)) + slideOutHorizontally(tween(170)) { it / 2 },
    ) {
        AlphabetIndex(
            letters = letters,
            songStarts = starts,
            songOffset = songOffset,
            listState = listState,
            songCount = songs.size,
            maxHeight = room,
        )
    }
}
