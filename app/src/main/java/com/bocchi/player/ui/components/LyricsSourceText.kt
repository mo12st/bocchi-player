package com.bocchi.player.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.bocchi.player.R
import com.bocchi.player.data.lyrics.LyricsSource

/** Provider names are proper names and stay; the one-line description is in the app's language. */
@Composable
fun LyricsSource.displayDetail(): String = when (this) {
    LyricsSource.LRC_RED -> stringResource(R.string.lyrics_src_detail_lrc_red)
    LyricsSource.BINI_LYRICS -> stringResource(R.string.lyrics_src_detail_bini)
    LyricsSource.BETTER_LYRICS -> stringResource(R.string.lyrics_src_detail_better)
    LyricsSource.BETTER_LYRICS_PORTATO -> stringResource(R.string.lyrics_src_detail_portato)
    LyricsSource.LYRICS_PLUS -> stringResource(R.string.lyrics_src_detail_plus)
    LyricsSource.SIMP_MUSIC -> stringResource(R.string.lyrics_src_detail_simp)
    LyricsSource.UNISON -> stringResource(R.string.lyrics_src_detail_unison)
    LyricsSource.YOUTUBE_TRANSCRIPT -> stringResource(R.string.lyrics_src_detail_transcript)
    LyricsSource.YOUTUBE_MUSIC -> stringResource(R.string.lyrics_src_detail_ytm)
    LyricsSource.MEGALOBIZ -> stringResource(R.string.lyrics_src_detail_megalobiz)
    LyricsSource.KUGOU -> stringResource(R.string.lyrics_src_detail_kugou)
    LyricsSource.LRCLIB -> stringResource(R.string.lyrics_src_detail_lrclib)
    LyricsSource.GENIUS -> stringResource(R.string.lyrics_src_detail_genius)
    else -> detail
}

@Composable
fun LyricsSource.displayLabel(): String = when (this) {
    LyricsSource.YOUTUBE_TRANSCRIPT -> stringResource(R.string.lyrics_src_label_captions)
    else -> label
}
