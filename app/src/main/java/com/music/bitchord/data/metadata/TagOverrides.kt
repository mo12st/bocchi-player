package com.music.bitchord.data.metadata

import android.content.Context
import com.music.bitchord.data.DebugLog as Log
import com.music.bitchord.data.model.Song
import org.json.JSONObject
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * What the listener says a file is, when the file says nothing or says it wrong.
 *
 * Kept apart from the files on purpose. Rewriting a tag means decoding and
 * re-encoding someone's audio, and a mistake there is not a label that can be
 * corrected but a file that may not play again. So the correction lives here,
 * keyed by the track's own uri, and is applied when the library is read — the
 * file itself is never opened for writing.
 *
 * It outranks [TrackEnrichment]: a name typed by the person who owns the file
 * is right by definition, and a lookup should never overwrite it.
 */
object TagOverrides {

    private const val TAG = "TagOverrides"
    private const val FILE_NAME = "tag_overrides.json"

    /** One track's correction. A null field means "leave what the file says". */
    data class Override(
        val title: String? = null,
        val artist: String? = null,
        val album: String? = null,
    ) {
        fun isEmpty(): Boolean = title == null && artist == null && album == null
    }

    private val overrides = ConcurrentHashMap<String, Override>()

    @Volatile
    private var loaded = false

    /** The key: the track's own uri, which is what stays put across rescans. */
    private fun key(song: Song): String =
        song.localUri ?: song.localPath ?: song.videoId

    private fun file(context: Context) = File(context.filesDir, FILE_NAME)

    private fun load(context: Context) {
        if (loaded) return
        loaded = true
        runCatching {
            val target = file(context)
            if (!target.exists()) return@runCatching
            val root = JSONObject(target.readText())
            root.keys().forEach { k ->
                val o = root.optJSONObject(k) ?: return@forEach
                overrides[k] = Override(
                    title = o.optString("title").takeIf { it.isNotBlank() },
                    artist = o.optString("artist").takeIf { it.isNotBlank() },
                    album = o.optString("album").takeIf { it.isNotBlank() },
                )
            }
        }.onFailure { Log.w(TAG, "overrides unreadable: ${it.message}") }
    }

    private fun save(context: Context) {
        runCatching {
            val root = JSONObject()
            overrides.forEach { (k, o) ->
                root.put(
                    k,
                    JSONObject().apply {
                        o.title?.let { put("title", it) }
                        o.artist?.let { put("artist", it) }
                        o.album?.let { put("album", it) }
                    },
                )
            }
            val target = file(context)
            val tmp = File(context.filesDir, "$FILE_NAME.tmp")
            tmp.writeText(root.toString())
            if (!tmp.renameTo(target)) {
                target.writeText(root.toString())
                tmp.delete()
            }
        }.onFailure { Log.w(TAG, "overrides unwritable: ${it.message}") }
    }

    /** What the listener has said about this track, if anything. */
    fun of(context: Context, song: Song): Override? {
        load(context)
        return overrides[key(song)]
    }

    /**
     * Records a correction. Empty fields clear that field's override rather
     * than storing a blank, so the file's own value comes back.
     */
    fun set(context: Context, song: Song, title: String, artist: String, album: String) {
        load(context)
        val k = key(song)
        val next = Override(
            title = title.trim().takeIf { it.isNotBlank() },
            artist = artist.trim().takeIf { it.isNotBlank() },
            album = album.trim().takeIf { it.isNotBlank() },
        )
        if (next.isEmpty()) overrides.remove(k) else overrides[k] = next
        save(context)
        Log.d(TAG, if (next.isEmpty()) "cleared $k" else "saved $k")
    }

    /** Applies the correction to a row, leaving everything else untouched. */
    fun apply(context: Context, song: Song): Song {
        val o = of(context, song) ?: return song
        return song.copy(
            title = o.title ?: song.title,
            artist = o.artist ?: song.artist,
            albumName = o.album ?: song.albumName,
        )
    }
}
