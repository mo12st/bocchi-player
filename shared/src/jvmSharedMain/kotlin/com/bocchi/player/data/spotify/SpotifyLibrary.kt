package com.bocchi.player.data.spotify

import com.bocchi.player.data.Http
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

/** A Spotify playlist's page id in the detail stack: this plus the playlist id (or [SpotifyLibrary.LIKED_ID]). */
const val SPOTIFY_PAGE_PREFIX = "spotify:playlist:"

data class SpotifyPlaylist(
    val id: String,
    val name: String,
    val owner: String?,
    val imageUrl: String?,
)

/** One row of Spotify's own home: a titled shelf of playlists (Made for you, Daily Mixes and the like). */
data class SpotifyShelf(val title: String, val items: List<SpotifyPlaylist>)

/** An artist hit from Spotify search; Spotify has no artist page in this app, so it is matched by name. */
data class SpotifyArtistHit(val id: String, val name: String, val imageUrl: String?)

/** An album hit from Spotify search. */
data class SpotifyAlbumHit(val id: String, val name: String, val artist: String?, val year: Int?, val imageUrl: String?)

/** Everything one Spotify search answer carries: playlists, songs, artists and albums. */
data class SpotifySearchResults(
    val playlists: List<SpotifyPlaylist>,
    val tracks: List<SpotifyTrack>,
    val artists: List<SpotifyArtistHit>,
    val albums: List<SpotifyAlbumHit>,
) {
    val isEmpty: Boolean get() = playlists.isEmpty() && tracks.isEmpty() && artists.isEmpty() && albums.isEmpty()
}

data class SpotifyTrack(
    val id: String,
    val title: String,
    val artist: String,
    val album: String?,
    val durationMs: Int,
    val imageUrl: String?,
)

object SpotifyLibrary {
    /** The web player's bearer, and its client token when there is one. */
    class Tokens(val bearer: String, val clientToken: String?)

    /**
     * Where the tokens come from: the phone mints them in a WebView, the desktop in JavaFX's.
     * Null tokens mean signed out or expired.
     */
    fun interface Auth {
        suspend fun tokens(): Tokens?
    }

    /** Installed by each application at start-up; until then every call fails as signed out. */
    @Volatile
    var auth: Auth? = null

    private const val GQL = "https://api-partner.spotify.com/pathfinder/v2/query"
    private const val LIBRARY = "83c39c86ce0bd2f045ba068154ef1bf7a75483951fa1c7f1bf28a77b9540f38c"
    private const val PLAYLIST = "9d10e82a075b6d371a5a8161fc8b1b802ca55971d52bb79d127a0251a432c57e"
    /** The pseudo-playlist id for the Liked Songs collection, which has no playlist uri. */
    const val LIKED_ID = "liked"
    /** Spotify's own Liked Songs artwork, the purple heart; the collection has no cover of its own. */
    private const val LIKED_COVER = "https://misc.scdn.co/liked-songs/liked-songs-640.png"
    private const val LIKED = "087278b20b743578a6262c2b0b4bcd20d879c503cc359a2285baf083ef944240"
    /** The phone's canvas client sent this one; kept so its requests look unchanged. */
    private const val USER_AGENT =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) " +
            "Chrome/122.0.0.0 Safari/537.36"
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val mediaType = "application/json; charset=utf-8".toMediaType()

    /** Every playlist in the library, however many pages it takes. */
    suspend fun playlists(): List<SpotifyPlaylist> = withContext(Dispatchers.IO) {
        val headers = authHeaders()
        val collected = mutableListOf<SpotifyPlaylist>()
        var offset = 0
        while (true) {
            val (items, total, raw) = playlistPage(headers, offset)
            collected += items
            offset += raw
            if (raw == 0 || offset >= total) break
        }
        // Liked Songs is not a playlist to Spotify's library query, so it is
        // always offered first rather than depending on it turning up there.
        listOf(SpotifyPlaylist(id = LIKED_ID, name = "Liked Songs", owner = null, imageUrl = LIKED_COVER)) + collected
    }

    /**
     * Every track of a playlist, however long. [onPage] gets the running list
     * after each page, so a thousand-song playlist fills in as it loads
     * rather than appearing all at once at the end.
     */
    suspend fun tracks(
        playlistId: String,
        onPage: (List<SpotifyTrack>) -> Unit = {},
    ): List<SpotifyTrack> = withContext(Dispatchers.IO) {
        if (playlistId == RECENT_ID || playlistId == TOP_ID) {
            return@withContext apiTracks(playlistId).also(onPage)
        }
        val headers = authHeaders()
        val collected = mutableListOf<SpotifyTrack>()
        var offset = 0
        while (true) {
            val (items, total, raw) = if (playlistId == LIKED_ID) {
                likedPage(headers, offset)
            } else {
                trackPage(headers, playlistId, offset)
            }
            collected += items
            offset += raw
            onPage(collected.toList())
            if (raw == 0 || offset >= total) break
        }
        collected
    }

    private fun playlistPage(headers: Map<String, String>, offset: Int): Triple<List<SpotifyPlaylist>, Int, Int> {
        val variables = buildJsonObject {
            putJsonArray("filters") { add("Playlists") }
            put("order", null as String?)
            put("textFilter", "")
            putJsonArray("features") {
                add("LIKED_SONGS")
                add("YOUR_EPISODES_V2")
                add("PRERELEASES")
                add("EVENTS")
            }
            put("limit", 50)
            put("offset", offset)
            put("flatten", true)
            putJsonArray("expandedFolders") {}
            put("folderUri", null as String?)
            put("includeFoldersWhenFlattening", false)
        }
        return parsePlaylistPage(gql("libraryV3", LIBRARY, variables, headers))
    }

    private fun trackPage(
        headers: Map<String, String>,
        playlistId: String,
        offset: Int,
    ): Triple<List<SpotifyTrack>, Int, Int> {
        val variables = buildJsonObject {
            put("uri", "spotify:playlist:$playlistId")
            put("offset", offset)
            put("limit", 100)
            put("enableWatchFeedEntrypoint", false)
        }
        return parseTrackPage(gql("fetchPlaylist", PLAYLIST, variables, headers))
    }

    /**
     * The playlist's cover at its largest. The library list only carries a
     * thumbnail, which looks soft once it fills a playlist page's header, so
     * the page asks for the real image after it opens.
     */
    suspend fun cover(playlistId: String): String? = withContext(Dispatchers.IO) {
        if (playlistId == LIKED_ID) return@withContext LIKED_COVER
        if (playlistId == RECENT_ID || playlistId == TOP_ID) return@withContext null
        val variables = buildJsonObject {
            put("uri", "spotify:playlist:$playlistId")
            put("offset", 0)
            put("limit", 1)
            put("enableWatchFeedEntrypoint", false)
        }
        val root = gql("fetchPlaylist", PLAYLIST, variables, authHeaders())
        largestSource(root.obj("data")?.obj("playlistV2")?.obj("images"))
    }

    private fun likedPage(headers: Map<String, String>, offset: Int): Triple<List<SpotifyTrack>, Int, Int> {
        val variables = buildJsonObject {
            put("offset", offset)
            put("limit", 100)
        }
        return parseLikedPage(gql("fetchLibraryTracks", LIKED, variables, headers))
    }

    private suspend fun authHeaders(): Map<String, String> {
        val tokens = auth?.tokens()
            ?: throw IllegalStateException("Spotify sign-in expired")
        return buildMap {
            put("Authorization", "Bearer ${tokens.bearer}")
            put("Accept", "application/json")
            put("app-platform", "WebPlayer")
            put("Origin", "https://open.spotify.com")
            put("Referer", "https://open.spotify.com/")
            put("User-Agent", USER_AGENT)
            tokens.clientToken?.let { put("Client-Token", it) }
        }
    }

    /** Pseudo-playlist ids for the two public-API lists, opened like Liked Songs. */
    const val RECENT_ID = "recent"
    const val TOP_ID = "top"

    /**
     * The `home` query's last hash seen in a web player capture. Spotify rotates
     * these without notice, so it is only a first guess: [gql] swaps in the
     * live one from the web player's own bundle when the first try is refused.
     */
    private const val HOME = "e8cedfc1aa7cc8bad7a83a3f39456164fbca7eb92dd626640a5910991ec898c0"

    /**
     * The search query's hash as the web player's search chunk carries it today.
     * Pinned only as a first attempt: [refreshHashes] reads the live one out of
     * that same chunk, which is the only place it exists.
     */
    private const val SEARCH = "dd4baf2c2759133c5422531bda654eadd8363589991778e0496abb8b9d9a40bc"
    private val liveHashes = java.util.concurrent.ConcurrentHashMap<String, String>()
    @Volatile private var hashesRefreshedAt = 0L

    private fun staleHash(e: Throwable): Boolean {
        val m = e.message.orEmpty()
        return m.contains("PersistedQuery", ignoreCase = true) ||
            m.contains("failed (400)") || m.contains("failed (404)")
    }

    /**
     * Reads every `new X("operation","query","<sha256>"` constant out of the
     * web player's scripts and keeps them as the hashes to use. At most once
     * every ten minutes; true when it found any.
     */
    @Synchronized
    private fun refreshHashes(): Boolean {
        val now = System.currentTimeMillis()
        if (now - hashesRefreshedAt < 10 * 60_000L) return liveHashes.isNotEmpty()
        hashesRefreshedAt = now
        val client = Http.client.newBuilder().callTimeout(60, java.util.concurrent.TimeUnit.SECONDS).build()
        fun fetch(url: String): String = client.newCall(
            Request.Builder().url(url).header("User-Agent", USER_AGENT).build(),
        ).execute().use { it.body?.string().orEmpty() }
        return runCatching {
            val page = fetch("https://open.spotify.com/")
            val scripts = Regex("""https://open\.spotifycdn\.com/[^"'\s>]+\.js""").findAll(page)
                .map { it.value }.distinct().filter { it.contains("web-player") }.take(6).toList()
            val pattern = Regex("""new [\w$]+(?:\.[\w$]+)?\("(\w+)","(?:query|mutation|subscription)","([0-9a-f]{64})"""")
            fun scan(text: String) {
                pattern.findAll(text).forEach { liveHashes[it.groupValues[1]] = it.groupValues[2] }
            }
            val texts = runBlocking {
                scripts.map { url -> async(Dispatchers.IO) { runCatching { fetch(url) }.getOrDefault("") } }.awaitAll()
            }
            texts.forEach(::scan)
            // The search page is a lazy chunk. `searchDesktop` and the rest of the
            // search family are not in the bundles the player loads up front, which
            // is why this used to find no hash for them and every search came back
            // empty. The chunk's name and hash are in the player's own chunk map.
            for (url in texts.flatMap { searchChunkUrls(it) }) {
                val chunk = runCatching { fetch(url) }.getOrDefault("")
                if (chunk.isNotEmpty()) { scan(chunk); break }
            }
            liveHashes.isNotEmpty()
        }.getOrDefault(false)
    }

    /**
     * The URL of the web player's search route chunk, read out of its own chunk
     * map: `({4406:"xpui-routes-search",…})[e]+"."+({4406:"0205293c",…})[e]+".js"`.
     * Null when the player's script does not carry that map any more.
     */
    private fun searchChunkUrls(playerScript: String): List<String> {
        val id = Regex("""(\d+):"xpui-routes-search"""").find(playerScript)?.groupValues?.get(1) ?: return emptyList()
        // The id appears in more than one map; every 8-digit hash it carries is a
        // candidate, and the caller keeps the first that downloads.
        return Regex("""\b$id:"([0-9a-f]{8})"""").findAll(playerScript)
            .map { "https://open.spotifycdn.com/cdn/build/web-player/xpui-routes-search.${it.groupValues[1]}.js" }
            .distinct().toList()
    }

    private fun gql(operation: String, hash: String, variables: JsonObject, headers: Map<String, String>): JsonObject =
        try {
            gqlOnce(operation, liveHashes[operation] ?: hash, variables, headers)
        } catch (e: IllegalStateException) {
            if (!staleHash(e) || !refreshHashes() || liveHashes[operation] == null) throw e
            gqlOnce(operation, liveHashes.getValue(operation), variables, headers)
        }

    /** Spotify's own home as shelves of playlists; empty when the query is refused, never an error. */
    suspend fun home(timeZone: String): List<SpotifyShelf> = withContext(Dispatchers.IO) {
        runCatching {
            // The variables are exactly the ones the web player sends. It rejects
            // the query outright without `homeEndUserIntegration`, which is what
            // made every attempt come back empty before.
            val variables = buildJsonObject {
                put("includeHomeChapterVideoCards", false)
                put("homeEndUserIntegration", "INTEGRATION_WEB_PLAYER")
                put("timeZone", timeZone)
                put("sp_t", "")
                put("facet", null as String?)
                put("sectionItemsLimit", 10)
                put("includeEpisodeContentRatingsV2", true)
            }
            val root = gql("home", HOME, variables, authHeaders())
            parseHome(root)
        }.getOrDefault(emptyList())
    }

    /**
     * Playlists matching [term] in Spotify's catalogue.
     *
     * The same web-player query the site itself runs, so the results are the
     * ones the account would see there. Empty when Spotify refuses the query —
     * a search that cannot answer is an absent group, not an error over the
     * page.
     */
    suspend fun search(term: String): SpotifySearchResults = withContext(Dispatchers.IO) {
        val variables = buildJsonObject {
            put("searchTerm", term)
            put("offset", 0)
            put("limit", 12)
            put("numberOfTopResults", 5)
            put("includeAudiobooks", false)
            put("includeArtistHasConcertsField", false)
            put("includePreReleases", false)
            put("includeAlbumPreReleases", false)
            put("includeLocalConcertsField", false)
            put("includeAuthors", false)
            put("includeEpisodeContentRatingsV2", true)
        }
        // The pinned hash is tried first and costs nothing; reading the live ones
        // means downloading the player's scripts, which used to be paid before
        // every first search of a session even when the pinned hash was fine.
        // Never skip the call: a query that cannot be asked has to fail out loud
        // rather than look like an empty result. [gql] swaps in the live hash and
        // retries when this one has been rotated.
        parseSearchAll(gql(SEARCH_OPERATION, liveHashes[SEARCH_OPERATION] ?: SEARCH, variables, authHeaders()))
    }

    private suspend fun apiGet(path: String): JsonObject {
        val request = Request.Builder()
            .url("https://api.spotify.com/v1/$path")
            .apply { authHeaders().forEach { (name, value) -> header(name, value) } }
            .build()
        val text = Http.client.newCall(request).execute().use { response ->
            val payload = response.body?.string().orEmpty()
            if (!response.isSuccessful) throw IllegalStateException("Spotify api failed (${response.code})")
            payload
        }
        return json.parseToJsonElement(text).jsonObject
    }

    /** True when the public API answers for this account: recently played and top tracks are then offered. */
    suspend fun apiLists(): Boolean = withContext(Dispatchers.IO) {
        runCatching { apiGet("me/player/recently-played?limit=1"); true }.getOrDefault(false)
    }

    private fun apiTrack(t: JsonObject): SpotifyTrack? {
        val id = t.str("id") ?: return null
        val title = t.str("name").orEmpty().ifBlank { return null }
        val album = t.obj("album")
        return SpotifyTrack(
            id = id,
            title = title,
            artist = t.arr("artists").orEmpty().mapNotNull { it.jsonObject.str("name") }.joinToString(", "),
            album = album?.str("name"),
            durationMs = t.int("duration_ms") ?: 0,
            imageUrl = album?.arr("images")?.firstOrNull()?.jsonObject?.str("url"),
        )
    }

    private suspend fun apiTracks(id: String): List<SpotifyTrack> =
        if (id == RECENT_ID) {
            apiGet("me/player/recently-played?limit=50").arr("items").orEmpty()
                .mapNotNull { it.jsonObject.obj("track")?.let(::apiTrack) }
                .distinctBy { it.id }
        } else {
            apiGet("me/top/tracks?limit=50&time_range=medium_term").arr("items").orEmpty()
                .mapNotNull { apiTrack(it.jsonObject) }
        }

    private fun gqlOnce(operation: String, hash: String, variables: JsonObject, headers: Map<String, String>): JsonObject {
        val body = buildJsonObject {
            put("variables", variables)
            put("operationName", operation)
            putJsonObject("extensions") {
                putJsonObject("persistedQuery") {
                    put("version", 1)
                    put("sha256Hash", hash)
                }
            }
        }
        val request = Request.Builder()
            .url(GQL)
            .post(body.toString().toRequestBody(mediaType))
            .apply { headers.forEach { (name, value) -> header(name, value) } }
            .build()
        val text = Http.client.newCall(request).execute().use { response ->
            val payload = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                throw IllegalStateException("Spotify $operation failed (${response.code})")
            }
            payload
        }
        val root = json.parseToJsonElement(text).jsonObject
        val error = root.arr("errors")?.firstOrNull()?.jsonObject?.str("message")
        if (!error.isNullOrBlank()) throw IllegalStateException(error)
        return root
    }
}

/** The search query's operation name in the web player's bundle. */
private const val SEARCH_OPERATION = "searchDesktop"

/**
 * The playlist half of Spotify's search answer:
 * `data.searchV2.playlistsV2.items`, each entry wrapping a playlist under
 * `data` (the shape the site's own cards use). Entries of another type are
 * dropped rather than guessed at.
 */
internal fun parseSearchPlaylists(root: JsonObject): List<SpotifyPlaylist> {
    val search = root.obj("data")?.obj("searchV2") ?: return emptyList()
    // `playlists` is what the current search answer carries; `playlistsV2` was
    // the older name and is kept as a fallback rather than a requirement.
    val items = (search.obj("playlists") ?: search.obj("playlistsV2"))?.arr("items")
        ?: return emptyList()
    return items.mapNotNull { element ->
        val wrapper = element.jsonObject
        val data = wrapper.obj("data") ?: wrapper.obj("item")?.obj("data") ?: return@mapNotNull null
        val name = data.str("name").orEmpty()
        if (name.isBlank()) return@mapNotNull null
        val uri = data.str("uri") ?: wrapper.str("_uri") ?: return@mapNotNull null
        SpotifyPlaylist(
            id = uri.substringAfterLast(":"),
            name = name,
            owner = data.obj("ownerV2")?.obj("data")?.str("name"),
            imageUrl = coverUrl(data.obj("images")),
        )
    }
}

/** The widest image in a `sources` array (a track's cover art or an artist's avatar). */
private fun widestSource(sources: JsonArray?): String? = sources
    ?.mapNotNull { source ->
        val url = source.jsonObject.str("url") ?: return@mapNotNull null
        url to (source.jsonObject.int("width") ?: 0)
    }
    ?.maxByOrNull { it.second }
    ?.first

/**
 * All four groups of Spotify's search answer: playlists, `tracksV2`, `artists`
 * and `albumsV2` under `data.searchV2`. A group that is missing or shaped
 * differently is empty, never an error; entries without a name or uri are dropped.
 */
internal fun parseSearchAll(root: JsonObject): SpotifySearchResults {
    val search = root.obj("data")?.obj("searchV2")
    val tracks = search?.obj("tracksV2")?.arr("items").orEmpty().mapNotNull { element ->
        val data = element.jsonObject.obj("item")?.obj("data") ?: element.jsonObject.obj("data") ?: return@mapNotNull null
        val uri = data.str("uri")?.takeIf { it.startsWith("spotify:track:") } ?: return@mapNotNull null
        val name = data.str("name").orEmpty().ifBlank { return@mapNotNull null }
        if (data.obj("playability")?.get("playable")?.jsonPrimitive?.contentOrNull == "false") return@mapNotNull null
        val album = data.obj("albumOfTrack")
        SpotifyTrack(
            id = uri.substringAfterLast(":"),
            title = name,
            artist = data.obj("artists")?.arr("items").orEmpty().mapNotNull { artist ->
                artist.jsonObject.obj("profile")?.str("name")?.takeIf { it.isNotBlank() }
            }.joinToString(", "),
            album = album?.str("name"),
            durationMs = data.obj("duration")?.int("totalMilliseconds") ?: 0,
            imageUrl = widestSource(album?.obj("coverArt")?.arr("sources")),
        )
    }
    val artists = search?.obj("artists")?.arr("items").orEmpty().mapNotNull { element ->
        val data = element.jsonObject.obj("data") ?: return@mapNotNull null
        val uri = data.str("uri")?.takeIf { it.startsWith("spotify:artist:") } ?: return@mapNotNull null
        val name = data.obj("profile")?.str("name").orEmpty().ifBlank { return@mapNotNull null }
        SpotifyArtistHit(
            id = uri.substringAfterLast(":"),
            name = name,
            imageUrl = widestSource(data.obj("visuals")?.obj("avatarImage")?.arr("sources")),
        )
    }
    val albums = search?.obj("albumsV2")?.arr("items").orEmpty().mapNotNull { element ->
        val data = element.jsonObject.obj("data") ?: return@mapNotNull null
        val uri = data.str("uri")?.takeIf { it.startsWith("spotify:album:") } ?: return@mapNotNull null
        val name = data.str("name").orEmpty().ifBlank { return@mapNotNull null }
        SpotifyAlbumHit(
            id = uri.substringAfterLast(":"),
            name = name,
            artist = data.obj("artists")?.arr("items").orEmpty().mapNotNull { artist ->
                artist.jsonObject.obj("profile")?.str("name")?.takeIf { it.isNotBlank() }
            }.joinToString(", ").ifBlank { null },
            year = data.obj("date")?.int("year"),
            imageUrl = widestSource(data.obj("coverArt")?.arr("sources")),
        )
    }
    return SpotifySearchResults(
        playlists = if (search == null) emptyList() else parseSearchPlaylists(root),
        tracks = tracks,
        artists = artists,
        albums = albums,
    )
}

/** The playlists kept, the library's total, and how many entries the page held before filtering. */
internal fun parsePlaylistPage(root: JsonObject): Triple<List<SpotifyPlaylist>, Int, Int> {
    val library = root.obj("data")?.obj("me")?.obj("libraryV3")
        ?: throw IllegalStateException("Spotify library response was empty")
    val rawItems = library.arr("items").orEmpty()
    val items = rawItems.mapNotNull { element ->
        val wrapper = element.jsonObject.obj("item") ?: return@mapNotNull null
        val typeName = wrapper.str("__typename").orEmpty()
        if (!typeName.contains("Playlist", ignoreCase = true)) return@mapNotNull null
        val data = wrapper.obj("data") ?: return@mapNotNull null
        if (data.str("__typename") != "Playlist") return@mapNotNull null
        val uri = wrapper.str("_uri") ?: return@mapNotNull null
        val name = data.str("name").orEmpty()
        if (name.isBlank()) return@mapNotNull null
        SpotifyPlaylist(
            id = uri.substringAfterLast(":"),
            name = name,
            owner = data.obj("ownerV2")?.obj("data")?.str("name"),
            imageUrl = coverUrl(data.obj("images")),
        )
    }
    return Triple(items, library.int("totalCount") ?: rawItems.size, rawItems.size)
}

/** The tracks kept, the playlist's total, and how many entries the page held before filtering. */
internal fun parseTrackPage(root: JsonObject): Triple<List<SpotifyTrack>, Int, Int> {
    val content = root.obj("data")?.obj("playlistV2")?.obj("content")
        ?: throw IllegalStateException("Spotify playlist response was empty")
    val rawItems = content.arr("items").orEmpty()
    val items = rawItems.mapNotNull { element ->
        val data = element.jsonObject.obj("itemV2")?.obj("data") ?: return@mapNotNull null
        val title = data.str("name").orEmpty()
        if (title.isBlank()) return@mapNotNull null
        val uri = data.str("uri") ?: data.str("_uri") ?: return@mapNotNull null
        val artist = data.obj("artists")?.arr("items").orEmpty().mapNotNull { artist ->
            artist.jsonObject.obj("profile")?.str("name")?.takeIf { it.isNotBlank() }
        }.joinToString(", ")
        val album = data.obj("albumOfTrack")
        SpotifyTrack(
            id = uri.substringAfterLast(":"),
            title = title,
            artist = artist,
            album = album?.str("name"),
            durationMs = data.obj("duration")?.int("totalMilliseconds") ?: 0,
            imageUrl = album?.obj("coverArt")?.arr("sources")?.lastUrl(),
        )
    }
    return Triple(items, content.int("totalCount") ?: rawItems.size, rawItems.size)
}

/** The Liked Songs page: `me.library.tracks`, each entry wrapping the track under `track`. */
internal fun parseLikedPage(root: JsonObject): Triple<List<SpotifyTrack>, Int, Int> {
    val tracks = root.obj("data")?.obj("me")?.obj("library")?.obj("tracks")
        ?: throw IllegalStateException("Spotify liked songs response was empty")
    val rawItems = tracks.arr("items").orEmpty()
    val items = rawItems.mapNotNull { element ->
        val wrapper = element.jsonObject.obj("track") ?: return@mapNotNull null
        val data = wrapper.obj("data") ?: return@mapNotNull null
        val title = data.str("name").orEmpty()
        if (title.isBlank()) return@mapNotNull null
        val uri = wrapper.str("_uri") ?: data.str("uri") ?: return@mapNotNull null
        val album = data.obj("albumOfTrack")
        SpotifyTrack(
            id = uri.substringAfterLast(":"),
            title = title,
            artist = data.obj("artists")?.arr("items").orEmpty().mapNotNull { artist ->
                artist.jsonObject.obj("profile")?.str("name")?.takeIf { it.isNotBlank() }
            }.joinToString(", "),
            album = album?.str("name"),
            durationMs = (data.obj("trackDuration") ?: data.obj("duration"))?.int("totalMilliseconds") ?: 0,
            imageUrl = album?.obj("coverArt")?.arr("sources")?.lastUrl(),
        )
    }
    return Triple(items, tracks.int("totalCount") ?: rawItems.size, rawItems.size)
}

/**
 * The widest source of an image's first entry. Spotify lists a playlist's
 * sizes in no fixed order — a 60px thumbnail can come last — so the list is
 * read by width rather than by position.
 */
private fun largestSource(images: JsonObject?): String? =
    images?.arr("items")?.firstOrNull()?.jsonObject?.arr("sources")
        ?.mapNotNull { source ->
            val url = source.jsonObject.str("url") ?: return@mapNotNull null
            url to (source.jsonObject.int("width") ?: 0)
        }
        ?.maxByOrNull { it.second }
        ?.first

private fun coverUrl(images: JsonObject?): String? = largestSource(images)

private fun JsonArray.lastUrl(): String? =
    mapNotNull { it.jsonObject.str("url") }.lastOrNull()

private fun JsonObject.obj(key: String): JsonObject? =
    this[key]?.takeIf { it !is JsonNull }?.let { runCatching { it.jsonObject }.getOrNull() }

private fun JsonObject.arr(key: String): JsonArray? =
    this[key]?.takeIf { it !is JsonNull }?.let { runCatching { it.jsonArray }.getOrNull() }

private fun JsonObject.str(key: String): String? =
    this[key]?.takeIf { it !is JsonNull }?.jsonPrimitive?.contentOrNull

private fun JsonObject.int(key: String): Int? =
    this[key]?.takeIf { it !is JsonNull }?.jsonPrimitive?.intOrNull

/** Spotify's home response: `data.home.sectionContainer.sections.items`, keeping only sections made of playlists. */
internal fun parseHome(root: JsonObject): List<SpotifyShelf> {
    val sections = root.obj("data")?.obj("home")?.obj("sectionContainer")?.obj("sections")?.arr("items")
        ?: return emptyList()
    return sections.mapNotNull { section ->
        val data = section.jsonObject.obj("data")
        // The untitled lead section is the quick-access block; it is kept, with an empty title.
        val title = data?.obj("title")?.str("transformedLabel").orEmpty()
        val items = section.jsonObject.obj("sectionItems")?.arr("items").orEmpty().mapNotNull { item ->
            val content = item.jsonObject.obj("content")?.obj("data")
                ?: item.jsonObject.obj("item")?.obj("data")
                ?: return@mapNotNull null
            val uri = content.str("uri")?.takeIf { it.startsWith("spotify:playlist:") } ?: return@mapNotNull null
            val name = content.str("name").orEmpty().ifBlank { return@mapNotNull null }
            SpotifyPlaylist(
                id = uri.substringAfterLast(":"),
                name = name,
                owner = content.obj("ownerV2")?.obj("data")?.str("name"),
                imageUrl = largestSource(content.obj("images")),
            )
        }
        if (items.isEmpty()) null else SpotifyShelf(title, items)
    }
}
