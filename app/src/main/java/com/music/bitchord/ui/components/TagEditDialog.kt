package com.music.bitchord.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.music.bitchord.R
import com.music.bitchord.data.metadata.TagOverrides
import com.music.bitchord.data.metadata.TrackEnrichment
import com.music.bitchord.data.model.Song

/**
 * Corrects what a file says about itself, without touching the file.
 *
 * Three fields, filled with whatever the row is showing now — so an empty
 * artist starts blank rather than with "Unknown Artist" in it, and saving an
 * untouched field changes nothing. The correction is stored beside the app's
 * data (see [TagOverrides]) and applied when the library is read; the audio and
 * its tags are left exactly as they arrived.
 */
@Composable
internal fun TagEditDialog(song: Song, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val existing = remember(song.videoId) { TagOverrides.of(context, song) }
    var title by remember(song.videoId) {
        mutableStateOf(existing?.title ?: song.title)
    }
    var artist by remember(song.videoId) {
        mutableStateOf(
            existing?.artist ?: song.artist.takeUnless { TrackEnrichment.isUnknown(it) }.orEmpty(),
        )
    }
    var album by remember(song.videoId) {
        mutableStateOf(existing?.album ?: song.albumName.orEmpty())
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.edit_tags)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text(stringResource(R.string.song_title)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = artist,
                    onValueChange = { artist = it },
                    label = { Text(stringResource(R.string.artist)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = album,
                    onValueChange = { album = it },
                    label = { Text(stringResource(R.string.album)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    text = stringResource(R.string.edit_tags_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                TagOverrides.set(context, song, title, artist, album)
                // The library reads the correction on its next read; this is
                // what asks it to read again now.
                TrackEnrichment.updated.tryEmit(Unit)
                onDismiss()
            }) {
                Text(stringResource(R.string.save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.cancel))
            }
        },
    )
}
