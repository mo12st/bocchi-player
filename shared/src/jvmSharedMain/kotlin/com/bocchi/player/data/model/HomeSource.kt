package com.bocchi.player.data.model

/**
 * Which catalogue Home shows.
 *
 * Local is the default: it reads the phone's own files, needs no account and
 * no connection. Spotify and YouTube Music are opt-in, and each says plainly
 * why it cannot answer when it is signed out or offline.
 *
 * Stored as these strings by `AppSettings.homeSource`, so they are stable.
 */
const val HOME_SOURCE_LOCAL = "local"
const val HOME_SOURCE_SPOTIFY = "spotify"
const val HOME_SOURCE_YOUTUBE = "youtube"

/**
 * One feed out of all three: the Spotify account, the device's files and the
 * YouTube Music account, stacked in that order. Each part appears as soon as it
 * can answer, and one that cannot answer is simply absent rather than an error
 * over the whole page.
 */
const val HOME_SOURCE_MIXED = "mixed"

/**
 * The order [HOME_SOURCE_MIXED] stacks its parts in.
 *
 * Spotify leads, then the phone's own files, then YouTube Music — settled by
 * the listener rather than guessed at. Inside the Spotify block its own
 * shelves come first and the account's playlist grid, Liked Songs included,
 * last; see `MainViewModel.spotifyShelves`.
 */
val MIXED_SOURCE_ORDER = listOf(HOME_SOURCE_SPOTIFY, HOME_SOURCE_LOCAL, HOME_SOURCE_YOUTUBE)
