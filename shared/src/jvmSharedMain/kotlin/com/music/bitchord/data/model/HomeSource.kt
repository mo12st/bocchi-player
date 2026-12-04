package com.music.bitchord.data.model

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
