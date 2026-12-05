package com.bocchi.player.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.jetbrains.compose.resources.painterResource
import com.bocchi.player.R
import com.bocchi.player.data.model.ShelfItem
import com.bocchi.player.data.settings.AppSettings
import com.bocchi.player.data.spotify.SpotifyLibrary
import com.bocchi.player.data.spotify.SpotifyPlaylist
import com.bocchi.player.sharedui.resources.Res
import com.bocchi.player.sharedui.resources.spotify_logo
import com.bocchi.player.ui.components.LIBRARY_GRID_SPACING
import com.bocchi.player.ui.components.PAGE_GUTTER
import com.bocchi.player.ui.components.libraryGrid

/**
 * The signed-in Spotify account's playlists. A tap opens one as an ordinary
 * playlist page ([onOpenPlaylist]) — this screen is only the way in.
 *
 * Drawn as the same cards the account's own library uses, at the same grid
 * width its "Show all" page uses, rather than as a plain list: a playlist is a
 * cover and a name, which is exactly what a card is, and a list of forty rows
 * of the same cover-and-name read as a settings page.
 */
@Composable
fun SpotifyLibraryScreen(
    onOpenPlaylist: (SpotifyPlaylist) -> Unit,
    onOpenLogin: () -> Unit,
    onOpenTokenSetup: () -> Unit,
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
) {
    val cookie by AppSettings.spotifySpdcToken.collectAsStateWithLifecycle()
    var playlists by remember { mutableStateOf<List<SpotifyPlaylist>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(cookie) {
        if (cookie.isBlank()) {
            playlists = emptyList()
            error = null
            return@LaunchedEffect
        }
        loading = true
        error = null
        runCatching { SpotifyLibrary.playlists() }
            .onSuccess { playlists = it }
            .onFailure { error = it.message }
        loading = false
    }

    BoxWithConstraints(modifier.fillMaxSize()) {
        // Same arithmetic as every other library grid, so a cover here is the
        // size of a cover on a "Show all" page rather than a size of its own.
        val columns = libraryGrid(maxWidth - PAGE_GUTTER * 2).columns
        LazyColumn(
            contentPadding = contentPadding,
            modifier = Modifier.fillMaxSize(),
        ) {
            item(key = "header") {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(start = PAGE_GUTTER, end = PAGE_GUTTER, top = 8.dp, bottom = 2.dp),
                ) {
                    Icon(
                        painter = painterResource(Res.drawable.spotify_logo),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier.size(38.dp),
                    )
                    Spacer(Modifier.width(12.dp))
                    Text(
                        text = stringResource(R.string.spotify),
                        style = MaterialTheme.typography.displayLarge,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                }
            }
            if (cookie.isBlank()) {
                item(key = "connect") {
                    Column(Modifier.padding(horizontal = PAGE_GUTTER, vertical = 12.dp)) {
                        Text(
                            text = stringResource(R.string.spotify_connect_subtitle),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(16.dp))
                        Button(onClick = onOpenLogin) {
                            Text(stringResource(R.string.spotify_sign_in))
                        }
                        Spacer(Modifier.height(8.dp))
                        OutlinedButton(onClick = onOpenTokenSetup) {
                            Text(stringResource(R.string.spotify_use_spdc_token))
                        }
                    }
                }
            } else {
                item(key = "shelf-title") {
                    SectionHeader(title = stringResource(R.string.playlists))
                }
                if (loading) {
                    item(key = "loading") {
                        Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator()
                        }
                    }
                }
                error?.let { message ->
                    item(key = "error") {
                        Text(
                            text = message,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.padding(horizontal = PAGE_GUTTER, vertical = 8.dp),
                        )
                    }
                }
                // Chunked rather than a LazyVerticalGrid: this page is a list of
                // rows inside one scrolling column, and a grid nested in it has
                // no height to measure against.
                items(playlists.chunked(columns), key = { row -> row.joinToString("|") { it.id } }) { row ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = PAGE_GUTTER, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(LIBRARY_GRID_SPACING),
                    ) {
                        row.forEach { playlist ->
                            ShelfCard(
                                item = ShelfItem(
                                    title = playlist.name,
                                    subtitle = playlist.owner.orEmpty(),
                                    thumbnailUrl = playlist.imageUrl,
                                    videoId = null,
                                    browseId = playlist.id,
                                ),
                                onClick = { onOpenPlaylist(playlist) },
                                modifier = Modifier.weight(1f),
                            )
                        }
                        // Keeps the last row's cards the width of every other
                        // row's instead of stretching them across the gap.
                        repeat(columns - row.size) {
                            Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }
            item(key = "bottom") { Spacer(Modifier.height(contentPadding.calculateBottomPadding() + 16.dp)) }
        }
    }
}
