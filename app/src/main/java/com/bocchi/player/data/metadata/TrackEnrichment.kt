package com.bocchi.player.data.metadata

import android.content.Context
import com.bocchi.player.data.DebugLog as Log
import com.bocchi.player.data.Http
import com.bocchi.player.data.model.Song
import com.bocchi.player.data.settings.AppSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap

/**
 * Fills in what a file's own tags could not say.
 *
 * A file with no artist tag arrives as "Unknown Artist", and one with no
 * embedded cover has no artwork anywhere: the media store has no row for it,
 * nothing else on the device knows the track, and the library shows a name and
 * a grey square. MusicBrainz knows the recording, and the Cover Art Archive has
 * the sleeve of the release it belongs to — both free, both no key.
 *
 * Three rules shape this:
 *
 *  - **Nothing here writes to a file.** Facts live in one cache file next to the
 *    app's own data. A wrong match is a wrong label on screen, not a damaged
 *    library, and the user's files stay exactly as they arrived.
 *  - **The cache is the only thing the library reads.** [applyCached] is a map
 *    lookup with no network in it, so opening Local is as fast offline as on,
 *    and a track already looked up never costs a second request.
 *  - **One request a second, and only for a handful per open.** MusicBrainz
 *    throttles anonymous callers, so [enrichMissing] is serial with a delay
 *    between calls and a small ceiling per pass; the next open continues.
 */
object TrackEnrichment {

    private const val TAG = "Enrichment"
    private const val CACHE_FILE = "track_enrichment.json"
    private const val USER_AGENT = "Bocchi/1.0 ( https://github.com/mo12st/bocchi-player )"
    private const val RATE_LIMIT_MS = 1100L

    /** What the services said about one recording. Every field may be null. */
    data class Facts(
        val artist: String? = null,
        val album: String? = null,
        val coverUrl: String? = null,
    )

    /**
     * Fires after a pass stored something new, so an open Local list can re-read
     * and pick up the names and covers it is now able to show.
     */
    val updated = MutableSharedFlow<Unit>(extraBufferCapacity = 8)

    private val cache = ConcurrentHashMap<String, Facts>()

    @Volatile
    private var loaded = false

    /** The cache key: an artist is not required, a title is. */
    private fun key(artist: String, title: String): String {
        val a = artist.trim().lowercase().takeIf { it.isNotBlank() && !isUnknown(artist) }.orEmpty()
        return "$a|${title.trim().lowercase()}"
    }

    /** Whether a byline is the placeholder rather than a name. */
    fun isUnknown(artist: String): Boolean =
        artist.isBlank() || artist.equals("Unknown Artist", ignoreCase = true) ||
            artist.equals("unknown_artist", ignoreCase = true)

    private fun cacheFile(context: Context) = File(context.filesDir, CACHE_FILE)

    private fun load(context: Context) {
        if (loaded) return
        loaded = true
        runCatching {
            val file = cacheFile(context)
            if (!file.exists()) return@runCatching
            val root = JSONObject(file.readText())
            root.keys().forEach { k ->
                val o = root.optJSONObject(k) ?: return@forEach
                cache[k] = Facts(
                    artist = o.optString("artist").takeIf { it.isNotBlank() },
                    album = o.optString("album").takeIf { it.isNotBlank() },
                    coverUrl = o.optString("cover").takeIf { it.isNotBlank() },
                )
            }
        }.onFailure { Log.w(TAG, "cache unreadable: ${it.message}") }
    }

    private fun save(context: Context) {
        runCatching {
            val root = JSONObject()
            cache.forEach { (k, facts) ->
                root.put(
                    k,
                    JSONObject().apply {
                        facts.artist?.let { put("artist", it) }
                        facts.album?.let { put("album", it) }
                        facts.coverUrl?.let { put("cover", it) }
                    },
                )
            }
            val file = cacheFile(context)
            val tmp = File(context.filesDir, "$CACHE_FILE.tmp")
            tmp.writeText(root.toString())
            if (!tmp.renameTo(file)) {
                file.writeText(root.toString())
                tmp.delete()
            }
        }.onFailure { Log.w(TAG, "cache unwritable: ${it.message}") }
    }

    /**
     * Applies what is already known. Pure lookup: no network, no disk, so this
     * can run inside a library read on any thread.
     */
    fun applyCached(context: Context, songs: List<Song>): List<Song> {
        load(context)
        return songs.map { song ->
            // A correction typed by the person who owns the file outranks both
            // the file's own tags and anything a lookup found.
            val corrected = TagOverrides.apply(context, song)
            val facts = cache[key(corrected.artist, corrected.title)] ?: return@map corrected
            corrected.copy(
                artist = facts.artist?.takeIf { isUnknown(corrected.artist) } ?: corrected.artist,
                albumName = corrected.albumName ?: facts.album,
                thumbnailUrl = corrected.thumbnailUrl ?: facts.coverUrl,
            )
        }
    }

    /** True when a song is still missing something a lookup could supply. */
    private fun needs(context: Context, song: Song): Boolean {
        if (song.localUri == null) return false
        if (!isUnknown(song.artist) && song.thumbnailUrl != null) return false
        return !cache.containsKey(key(song.artist, song.title))
    }

    /**
     * Looks up the first [limit] songs that still need something, stores what it
     * finds, and returns how many entries it added. Serial and rate limited on
     * purpose; a failure for one track is logged and the pass moves on.
     */
    suspend fun enrichMissing(context: Context, songs: List<Song>, limit: Int = 6): Int {
        if (!AppSettings.enrichLocalTags.value) return 0
        load(context)
        val targets = songs.filter { needs(context, it) }.take(limit)
        if (targets.isEmpty()) return 0
        var added = 0
        for (song in targets) {
            val facts = withContext(Dispatchers.IO) { lookup(song) }
            if (facts != null) {
                cache[key(song.artist, song.title)] = facts
                added++
            }
            delay(RATE_LIMIT_MS)
        }
        if (added > 0) {
            withContext(Dispatchers.IO) { save(context) }
            Log.d(TAG, "enriched $added of ${targets.size}")
            updated.tryEmit(Unit)
        }
        return added
    }

    private fun lookup(song: Song): Facts? {
        val title = song.title.trim()
        if (title.isBlank()) return null
        val query = buildString {
            append("recording:\"").append(escape(title)).append('"')
            if (!isUnknown(song.artist)) append(" AND artist:\"").append(escape(song.artist)).append('"')
        }
        val url = "https://musicbrainz.org/ws/2/recording/?query=" +
            URLEncoder.encode(query, "UTF-8") + "&fmt=json&limit=1"
        val body = get(url) ?: return null
        return runCatching {
            val recordings = JSONObject(body).optJSONArray("recordings") ?: return null
            if (recordings.length() == 0) return null
            val recording = recordings.getJSONObject(0)
            val credit = recording.optJSONArray("artist-credit")
                ?.takeIf { it.length() > 0 }
                ?.getJSONObject(0)
            val artist = credit?.optString("name")?.takeIf { it.isNotBlank() }
            val releases = recording.optJSONArray("releases")
            val release = releases?.takeIf { it.length() > 0 }?.getJSONObject(0)
            val album = release?.optString("title")?.takeIf { it.isNotBlank() }
            val releaseId = release?.optString("id")?.takeIf { it.isNotBlank() }
            val cover = releaseId?.let { "https://coverartarchive.org/release/$it/front-250" }
            if (artist == null && album == null && cover == null) return null
            Facts(artist = artist, album = album, coverUrl = cover)
        }.onFailure { Log.w(TAG, "lookup failed for $title: ${it.message}") }.getOrNull()
    }

    private fun escape(value: String): String = value.replace("\"", "")

    private fun get(url: String): String? = runCatching {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            .header("Accept", "application/json")
            .build()
        Http.transportClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                Log.w(TAG, "http ${response.code} for $url")
                return null
            }
            response.body?.string()
        }
    }.onFailure { Log.w(TAG, "request failed: ${it.message}") }.getOrNull()
}
