package com.bocchi.player.data.lyrics

import com.bocchi.player.data.DebugLog
import com.bocchi.player.data.Http
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.TimeUnit
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.async
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Call
import okhttp3.Callback
import okhttp3.FormBody
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.Request
import okhttp3.Response
import java.io.IOException

/**
 * Lightweight, on-demand lyric translation.
 *
 * Translation models are deliberately not installed on the device. A model for
 * every app language would cost tens of megabytes each; translated lyric text
 * is normally only a few kilobytes. Requests are batched and the compact result
 * is kept in a bounded cache under [Context.getCacheDir], so Android may reclaim
 * it and the feature can never grow without limit.
 */
object LyricsTranslation {
    sealed interface Result {
        data class Translated(
            val lines: List<LyricLine>,
            val sourceLanguage: String,
            val fromCache: Boolean,
        ) : Result

        data class SameLanguage(val language: String) : Result
        data object Unavailable : Result

        /** The service could not be reached at all — offline, blocked or throttled. */
        data object Network : Result
    }

    sealed interface RomanizationResult {
        data class Romanized(
            val lines: List<LyricLine>,
            val sourceLanguage: String,
            val fromCache: Boolean,
        ) : RomanizationResult

        data object AlreadyRomanized : RomanizationResult
        data object Unavailable : RomanizationResult
    }

    private const val ENDPOINT = "https://translate.googleapis.com/translate_a/single"
    // The same API on a second host. When one is blocked or throttled on a
    // carrier the other often still answers, and a listener on a phone in a
    // country that filters Google sees no difference.
    private const val FALLBACK_ENDPOINT = "https://translate.google.com/translate_a/single"
    private const val INPUT_TOOLS_ENDPOINT = "https://inputtools.google.com/request"
    // Version 3 invalidates answers cached before the Latin-script retry existed;
    // otherwise a song that once came back untranslated would never take the
    // repaired path after the app is updated.
    private const val CACHE_VERSION = 3
    private const val CACHE_DIRECTORY = "lyrics_translation_v3"
    private const val MAX_CACHE_BYTES = 2L * 1024L * 1024L
    private const val MAX_BATCH_CHARS = 3_500
    private const val MAX_PARALLEL_REQUESTS = 2
    // Input Tools changes ASCII digits to the destination script, so match the
    // private-use wrapper rather than assuming the counter remains ASCII.
    // Either private-use character closes it: a Chinese answer (zh-CN, zh-TW)
    // comes back with the closing U+E001 turned into a second U+E000, and a
    // marker that never closed left the whole song as one part, so every
    // translation into Chinese came back Unavailable.
    private val markerRegex = Regex("\\uE000[^\\uE000\\uE001]*[\\uE000\\uE001]")

    /** A batch's answer, cut back into one string per line it was sent. */
    internal fun splitMarked(body: String): List<String> = body.split(markerRegex).map(String::trim)
    private val json = Json { ignoreUnknownKeys = true }
    private val diskMutex = Mutex()
    private val memory = object {
        private val entries = object : LinkedHashMap<String, CachedTranslation>(16, 0.75f, true) {
            override fun removeEldestEntry(eldest: Map.Entry<String, CachedTranslation>) = size > 12
        }

        @Synchronized fun get(key: String): CachedTranslation? = entries[key]

        @Synchronized fun put(key: String, value: CachedTranslation) {
            entries[key] = value
        }
    }

    /**
     * Where translated lyrics are kept between runs — the phone's cache
     * directory, the desktop's media cache. Null keeps them in memory only.
     */
    @Volatile
    var cacheDir: File? = null

    private const val TAG = "LyricsTranslation"
    private const val USER_AGENT = "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Mobile Safari/537.36"

    /** Set when no host answered at all, cleared at the start of every attempt. */
    @Volatile
    private var networkFailure = false
    private val client by lazy {
        Http.client.newBuilder()
            .callTimeout(12, TimeUnit.SECONDS)
            .connectTimeout(5, TimeUnit.SECONDS)
            .build()
    }

    @Serializable
    private data class CachedTranslation(
        val version: Int = CACHE_VERSION,
        val sourceLanguage: String,
        val targetLanguage: String,
        val texts: List<String>,
    )

    private data class TextSlot(
        val lineIndex: Int,
        val background: Boolean,
        val text: String,
        val sectionHeader: Boolean,
    )

    private data class Batch(
        val slots: List<TextSlot>,
        val payload: String,
    )

    private data class BatchAnswer(
        val translations: List<String>,
        val sourceLanguage: String,
        val sourceWeight: Int,
    )

    suspend fun translate(
        trackId: String,
        lines: List<LyricLine>,
        targetLanguageTag: String,
    ): Result {
        // Sent as given rather than reduced to a base language: zh-CN and
        // zh-TW are the same language in two scripts, and canonicalising either
        // to "zh" hands back Simplified whichever one was asked for. The
        // narrowing is still done, but only where it belongs — in
        // [sameLanguage], which is asking a different question.
        networkFailure = false
        val target = targetLanguageTag.trim()
        if (target.isBlank() || lines.isEmpty()) return Result.Unavailable

        val slots = flatten(lines)
        if (slots.isEmpty()) return Result.Unavailable
        if (target.equals(MASRI_CODE, ignoreCase = true)) return translateMasri(trackId, lines, slots)
        // With his own key the model answers in whatever language he picked, not
        // only Egyptian: it reads the song and writes it as a song in that
        // language, instead of Google translating it line by line. Without a key,
        // or if the model fails, the free path below still answers — so this is
        // an upgrade where it works, never a gate.
        if (geminiKey()?.isNotBlank() == true) {
            val byModel = translateMasri(trackId, lines, slots, target)
            if (byModel is Result.Translated) return byModel
        }
        val cacheKey = cacheKey(trackId, target, slots)
        val cached = memory.get(cacheKey) ?: readCache(cacheKey)?.also {
            memory.put(cacheKey, it)
        }
        if (cached != null && cached.version == CACHE_VERSION && cached.texts.size == slots.size) {
            return if (sameLanguage(cached.sourceLanguage, target)) {
                Result.SameLanguage(cached.sourceLanguage)
            } else {
                Result.Translated(
                    lines = rebuild(lines, slots, cached.texts),
                    sourceLanguage = cached.sourceLanguage,
                    fromCache = true,
                )
            }
        }

        val batches = batches(slots)
        val answers = coroutineScope {
            // Two short requests at a time keeps a long lyric fast without
            // competing with playback for every connection in the pool.
            batches.chunked(MAX_PARALLEL_REQUESTS).flatMap { group ->
                group.map { batch -> async { requestBatch(batch, target) } }.awaitAll()
            }
        }
        if (answers.any { it == null }) return if (networkFailure) Result.Network else Result.Unavailable
        val complete = answers.filterNotNull()
        val source = complete
            .groupBy { canonicalLanguage(it.sourceLanguage) }
            .maxByOrNull { (_, values) -> values.sumOf { it.sourceWeight } }
            ?.key
            .orEmpty()
        if (source.isBlank()) return if (networkFailure) Result.Network else Result.Unavailable

        var translated = complete.flatMap { it.translations }
        if (translated.size != slots.size) return Result.Unavailable

        // Google's ordinary auto-detection understands many Latin-script
        // Hindi/Urdu/Punjabi lyrics, but its NMT occasionally returns whole
        // phrases unchanged ("tera hone laga hoon" is a common example). If a
        // sizeable part of a Latin-script source survived untouched, use
        // Google's Input Tools to restore the detected language's native script
        // and translate that. Keep the first answer unless the retry actually
        // transforms more of the song, so names and genuinely bilingual lyrics
        // do not get worse merely because they contain Latin text.
        if (
            !sameLanguage(source, target) &&
            predominantlyLatin(slots) &&
            unchangedWeight(slots, translated) * 3 >= slots.sumOf { it.text.length }
        ) {
            val retried = retryRomanizedTranslation(batches, source, target)
            if (
                retried != null &&
                retried.size == slots.size &&
                unchangedWeight(slots, retried) < unchangedWeight(slots, translated)
            ) {
                translated = retried
            }
        }
        val entry = CachedTranslation(
            sourceLanguage = source,
            targetLanguage = target,
            texts = translated,
        )
        memory.put(cacheKey, entry)
        writeCache(cacheKey, entry)

        return if (sameLanguage(source, target)) {
            Result.SameLanguage(source)
        } else {
            Result.Translated(
                lines = rebuild(lines, slots, translated),
                sourceLanguage = source,
                fromCache = false,
            )
        }
    }

    // ---- Egyptian Arabic, by a language model ---------------------------------
    //
    // Google's endpoint cannot map an idiom to an idiom, so this one asks a
    // hosted model (Pollinations' anonymous text API: no key, no cost). It is an
    // approximation and is labelled as one. Limits that shape the code: one
    // reply per 45 s per IP, so requests queue behind [masriGate]; and the
    // service sometimes answers a content-filter refusal, so a refusal gets one
    // retry. A failure is reported as Unavailable/Network, never as a literal
    // Google translation.
    const val MASRI_CODE = "ar-EG"
    private const val MASRI_ENDPOINT = "https://text.pollinations.ai/openai"
    private const val MASRI_MODEL = "openai-fast"
    private const val MASRI_CACHE_DIRECTORY = "lyrics_masri_v1"
    private const val MASRI_MAX_CHARS = 12_000
    private const val MASRI_MAX_FILES = 400
    private const val MASRI_SPACING_MS = 46_000L
    private val masriGate = Mutex()
    private var masriLastRequestAt = 0L
    private val masriClient by lazy {
        Http.client.newBuilder()
            .callTimeout(75, TimeUnit.SECONDS)
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(70, TimeUnit.SECONDS)
            .build()
    }

    /** Where the Egyptian translations live: app storage, not the cache Android may empty. */
    @Volatile
    var persistentDir: File? = null

    private fun mostlyArabic(slots: List<TextSlot>): Boolean {
        var arabic = 0
        var letters = 0
        slots.forEach { slot ->
            slot.text.forEach { c ->
                if (c.isLetter()) {
                    letters++
                    if (c in '\u0600'..'\u06FF') arabic++
                }
            }
        }
        return letters > 0 && arabic * 2 >= letters
    }

    private suspend fun translateMasri(
        trackId: String,
        lines: List<LyricLine>,
        slots: List<TextSlot>,
        target: String = MASRI_CODE,
    ): Result {
        val egyptian = target.equals(MASRI_CODE, ignoreCase = true)
        // An Arabic song asked for in Egyptian is already there; asked for in
        // Spanish it is not, and the model has real work to do.
        if (egyptian && mostlyArabic(slots)) return Result.SameLanguage("ar")
        val variant = when {
            !egyptian -> "model-$target-v1"
            geminiKey()?.isNotBlank() == true -> "masri-gemini-v2"
            else -> "masri-llm-v2"
        }
        val key = cacheKey(trackId, variant, slots)
        readMasri(key)?.takeIf { it.size == slots.size }?.let { texts ->
            return Result.Translated(rebuild(lines, slots, texts), "und", fromCache = true)
        }
        networkFailure = false
        val chunks = ArrayList<List<TextSlot>>()
        var current = ArrayList<TextSlot>()
        var chars = 0
        slots.forEach { slot ->
            if (current.isNotEmpty() && chars + slot.text.length > MASRI_MAX_CHARS) {
                chunks += current
                current = ArrayList()
                chars = 0
            }
            current += slot
            chars += slot.text.length
        }
        if (current.isNotEmpty()) chunks += current
        val out = ArrayList<String>()
        for (chunk in chunks) {
            val answer = askMasri(chunk.map { it.text }, target)
            if (answer == null) return if (networkFailure) Result.Network else Result.Unavailable
            out += answer
        }
        if (out.size != slots.size) return Result.Unavailable
        val clean = out.map(::stripGloss)
        writeMasri(key, clean)
        return Result.Translated(rebuild(lines, slots, clean), "und", fromCache = false)
    }

    private val glossRegex = Regex("\\s*(\\[[^\\]]*]|\\([^)]*\\)|（[^）]*）)")

    /** Drops any bracketed or parenthetical gloss the model added; keeps the line if nothing else is left. */
    internal fun stripGloss(line: String): String =
        line.replace(glossRegex, "").trim().ifBlank { line.trim() }

    /** One request for these lines, retried once after a refusal or the rate limit. */
    private suspend fun askMasri(texts: List<String>, target: String = MASRI_CODE): List<String>? {
        // With the user's own key the model is Gemini; if it fails (bad key, quota),
        // the free endpoint answers instead rather than the song staying untranslated.
        askGemini(texts, target)?.let { return it }
        // The free endpoint only speaks Egyptian; another language is the free
        // path's own job, so it is not attempted here.
        if (!target.equals(MASRI_CODE, ignoreCase = true)) return null
        repeat(2) {
            when (val reply = masriRequest(texts)) {
                is MasriReply.Lines -> return reply.lines
                MasriReply.Retry -> Unit
                MasriReply.Failed -> return null
            }
        }
        return null
    }

    private sealed interface MasriReply {
        data class Lines(val lines: List<String>) : MasriReply
        data object Retry : MasriReply
        data object Failed : MasriReply
    }

    /**
     * The user's own Gemini key, read when a request is made and never kept
     * here. Null or blank means the free endpoint. Set by the app from its
     * encrypted store; this module neither stores nor logs it.
     */
    @Volatile
    var geminiKey: () -> String? = { null }

    private const val GEMINI_ENDPOINT = "https://generativelanguage.googleapis.com/v1beta/models/gemini-flash-latest:generateContent"

    private fun modelPrompt(texts: List<String>, target: String = MASRI_CODE): String =
        if (target.equals(MASRI_CODE, ignoreCase = true)) masriPrompt(texts) else songPrompt(texts, target)

    /** What to call [tag] in a prompt: its English name and the tag itself. */
    private fun languageLabel(tag: String): String {
        val name = TRANSLATION_LANGUAGES.firstOrNull { it.code.equals(tag, ignoreCase = true) }?.fallbackName
        return if (name.isNullOrBlank()) tag else "$name ($tag)"
    }

    /**
     * The same instruction as [masriPrompt], written for any language: read the
     * song, then sing it again in [target] rather than translating its words.
     */
    private fun songPrompt(texts: List<String>, target: String): String {
        val n = texts.size
        val label = languageLabel(target)
        return buildString {
            append("You are a gifted translator and lyricist. Below are ").append(n)
            append(" numbered lines of ONE song (in any language, possibly mixed). ")
            append("First read the whole song and feel it: the story, who is singing to whom, the mood and the emotion underneath. ")
            append("Then rewrite each line as a moving, poetic line in ").append(label)
            append(", the way a real song in that language would carry that feeling: ")
            append("strong imagery, natural rhythm, short singable phrasing, rhyme or echo between lines where it comes naturally. ")
            append("Write in the script that language is actually written in. ")
            append("Convey the MEANING and the EMOTION, never the words one by one. Do not go through a word-for-word gloss; understand the original line, then say it. ")
            append("Map metaphors and idioms to an image or expression in ").append(label)
            append(" that hits the same feeling. A flat explanation or a literal gloss is wrong. ")
            append("Names and set hook phrases may stay in Latin letters when a fan would sing them that way. ")
            append("Line i of your answer must match line i of the song: exactly ").append(n)
            append(" strings, never merge, split, skip or reorder. Reply with ONLY a JSON array of exactly ").append(n)
            append(" strings, no other text. One clean poetic line per source line. NEVER add square brackets, parentheses, glosses, explanations or notes of any kind.\n\n")
            texts.forEachIndexed { i, t -> append(i + 1).append(". ").append(t).append('\n') }
        }
    }

    private fun masriPrompt(texts: List<String>): String {
        val n = texts.size
        return buildString {
            append("You are a gifted Egyptian lyricist adapting a song for Egyptian listeners. Below are ").append(n)
            append(" numbered lines of ONE song (Japanese, English or mixed). ")
            append("First read the whole song and feel it: the story, who is singing to whom, the mood and the emotion underneath. ")
            append("Then rewrite each line as a moving, poetic line in everyday Cairo colloquial Arabic (Arabic script), the way a real Egyptian song would carry that feeling: ")
            append("strong imagery, natural rhythm, short singable phrasing, rhyme or echo between lines where it comes naturally. ")
            append("Convey the MEANING and the EMOTION, never the words one by one. Do not go through romaji or a word-for-word English gloss; understand the original line, then say it. ")
            append("Map metaphors and idioms to an Egyptian image or expression that hits the same feeling. A flat explanation or a literal gloss is wrong. ")
            append("Names and set English hook phrases may stay in Latin letters when a fan would sing them that way. ")
            append("Line i of your answer must match line i of the song: exactly ").append(n)
            append(" strings, never merge, split, skip or reorder. Reply with ONLY a JSON array of exactly ").append(n)
            append(" strings, no other text. One clean poetic line per source line. NEVER add square brackets, parentheses, glosses, explanations or notes of any kind.\n\n")
            texts.forEachIndexed { i, t -> append(i + 1).append(". ").append(t).append('\n') }
        }
    }

    private fun geminiBody(prompt: String): String = kotlinx.serialization.json.buildJsonObject {
        put(
            "contents",
            kotlinx.serialization.json.buildJsonArray {
                add(
                    kotlinx.serialization.json.buildJsonObject {
                        put(
                            "parts",
                            kotlinx.serialization.json.buildJsonArray {
                                add(
                                    kotlinx.serialization.json.buildJsonObject {
                                        put("text", kotlinx.serialization.json.JsonPrimitive(prompt))
                                    },
                                )
                            },
                        )
                    },
                )
            },
        )
        put(
            "generationConfig",
            kotlinx.serialization.json.buildJsonObject {
                put("responseMimeType", kotlinx.serialization.json.JsonPrimitive("application/json"))
            },
        )
    }.toString()

    /** One call to Gemini with [key]: the reply text, or the exact error, never the key. */
    private suspend fun geminiCall(key: String, prompt: String): Pair<String?, String> = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url(GEMINI_ENDPOINT)
            .header("x-goog-api-key", key)
            .post(okhttp3.RequestBody.create("application/json".toMediaTypeOrNull(), geminiBody(prompt)))
            .build()
        try {
            masriClient.newCall(request).execute().use { response ->
                val text = response.body?.string().orEmpty()
                val root = runCatching { json.parseToJsonElement(text) as? kotlinx.serialization.json.JsonObject }.getOrNull()
                if (!response.isSuccessful) {
                    val message = (root?.get("error") as? kotlinx.serialization.json.JsonObject)
                        ?.get("message")?.jsonPrimitive?.contentOrNull.orEmpty()
                    return@use null to "HTTP ${response.code}: ${message.ifBlank { response.message }}".replace(key, "***")
                }
                val reply = root?.get("candidates")?.jsonArray?.firstOrNull()
                    ?.let { it as? kotlinx.serialization.json.JsonObject }
                    ?.get("content")?.let { it as? kotlinx.serialization.json.JsonObject }
                    ?.get("parts")?.jsonArray?.firstOrNull()
                    ?.let { it as? kotlinx.serialization.json.JsonObject }
                    ?.get("text")?.jsonPrimitive?.contentOrNull
                if (reply.isNullOrBlank()) null to "HTTP ${response.code}: the reply had no text" else reply to ""
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null to "${e.javaClass.simpleName}: ${(e.message ?: "").replace(key, "***")}"
        }
    }

    /** The Settings "test key" action: one real translation call, "OK" or the exact error. */
    suspend fun testGeminiKey(key: String): String {
        val (reply, error) = geminiCall(key.trim(), masriPrompt(listOf("My heart is a house of cards")))
        return if (reply != null) "OK" else error
    }

    private fun parseMasriArray(content: String, expected: Int): List<String>? {
        val start = content.indexOf('[')
        val end = content.lastIndexOf(']')
        if (start < 0 || end <= start) return null
        val parsed = runCatching {
            json.parseToJsonElement(content.substring(start, end + 1)).jsonArray.map { it.jsonPrimitive.content.trim() }
        }.getOrNull() ?: return null
        return parsed.takeIf { it.size == expected && it.none(String::isBlank) }
    }

    private suspend fun askGemini(texts: List<String>, target: String = MASRI_CODE): List<String>? {
        val key = geminiKey()?.trim().orEmpty()
        if (key.isEmpty()) return null
        repeat(2) {
            val (reply, _) = geminiCall(key, modelPrompt(texts, target))
            if (reply == null) return null
            parseMasriArray(reply, texts.size)?.let { return it }
        }
        return null
    }

    private suspend fun masriRequest(texts: List<String>): MasriReply = masriGate.withLock {
        // The queue: a second song waits here, rather than erroring, until the
        // service's 45 s window has passed since the last request.
        val wait = masriLastRequestAt + MASRI_SPACING_MS - System.currentTimeMillis()
        if (wait > 0) kotlinx.coroutines.delay(wait)
        masriLastRequestAt = System.currentTimeMillis()
        val prompt = masriPrompt(texts)
        val body = kotlinx.serialization.json.buildJsonObject {
            put("model", kotlinx.serialization.json.JsonPrimitive(MASRI_MODEL))
            put(
                "messages",
                kotlinx.serialization.json.buildJsonArray {
                    add(
                        kotlinx.serialization.json.buildJsonObject {
                            put("role", kotlinx.serialization.json.JsonPrimitive("user"))
                            put("content", kotlinx.serialization.json.JsonPrimitive(prompt))
                        },
                    )
                },
            )
        }.toString()
        val request = Request.Builder()
            .url(MASRI_ENDPOINT)
            .post(okhttp3.RequestBody.create("application/json".toMediaTypeOrNull(), body))
            .build()
        withContext(Dispatchers.IO) {
            try {
                masriClient.newCall(request).execute().use { response ->
                    val text = response.body?.string().orEmpty()
                    if (response.code == 402 || response.code == 429) return@use MasriReply.Retry
                    if (!response.isSuccessful) return@use MasriReply.Failed
                    val choice = json.parseToJsonElement(text)
                        .let { it as? kotlinx.serialization.json.JsonObject }
                        ?.get("choices")?.jsonArray?.firstOrNull()
                        ?.let { it as? kotlinx.serialization.json.JsonObject }
                        ?: return@use MasriReply.Failed
                    if (choice["finish_reason"]?.jsonPrimitive?.contentOrNull == "content_filter") {
                        return@use MasriReply.Retry
                    }
                    val content = (choice["message"] as? kotlinx.serialization.json.JsonObject)
                        ?.get("content")?.jsonPrimitive?.contentOrNull.orEmpty()
                    val start = content.indexOf('[')
                    val end = content.lastIndexOf(']')
                    if (start < 0 || end <= start) return@use MasriReply.Retry
                    val parsed = runCatching {
                        json.parseToJsonElement(content.substring(start, end + 1)).jsonArray
                            .map { it.jsonPrimitive.content.trim() }
                    }.getOrNull() ?: return@use MasriReply.Retry
                    if (parsed.size != texts.size || parsed.any { it.isBlank() }) return@use MasriReply.Retry
                    MasriReply.Lines(parsed)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: IOException) {
                networkFailure = true
                MasriReply.Failed
            } catch (e: Exception) {
                MasriReply.Failed
            }
        }
    }

    private suspend fun readMasri(key: String): List<String>? = withContext(Dispatchers.IO) {
        diskMutex.withLock {
            val root = persistentDir ?: return@withLock null
            val file = File(File(root, MASRI_CACHE_DIRECTORY), "$key.json")
            if (!file.isFile) return@withLock null
            runCatching { json.decodeFromString<List<String>>(file.readText()) }.getOrNull()
        }
    }

    private suspend fun writeMasri(key: String, texts: List<String>) = withContext(Dispatchers.IO) {
        diskMutex.withLock {
            val root = persistentDir ?: return@withLock
            val directory = File(root, MASRI_CACHE_DIRECTORY)
            if (!directory.exists() && !directory.mkdirs()) return@withLock
            runCatching {
                File(directory, "$key.json").writeText(json.encodeToString(texts))
                directory.listFiles()?.sortedByDescending(File::lastModified)
                    ?.drop(MASRI_MAX_FILES)?.forEach(File::delete)
            }
        }
    }

    suspend fun romanize(
        trackId: String,
        lines: List<LyricLine>,
        targetLanguageTag: String,
    ): RomanizationResult {
        if (lines.isEmpty()) return RomanizationResult.Unavailable
        val slots = flatten(lines)
        if (slots.isEmpty()) return RomanizationResult.Unavailable
        if (!hasNonLatinLetters(slots)) return RomanizationResult.AlreadyRomanized

        // Romanization always ends in Latin script. The translation destination
        // is still sent as `tl` because the web endpoint requires it, but it is
        // deliberately excluded from this cache key: changing "translate to"
        // cannot change how the source language is pronounced.
        val cacheKey = cacheKey(trackId, "romanize", slots)
        val cached = memory.get(cacheKey) ?: readCache(cacheKey)?.also {
            memory.put(cacheKey, it)
        }
        if (cached != null && cached.version == CACHE_VERSION && cached.texts.size == slots.size) {
            return RomanizationResult.Romanized(
                lines = rebuild(lines, slots, cached.texts),
                sourceLanguage = cached.sourceLanguage,
                fromCache = true,
            )
        }

        val target = targetLanguageTag.trim().ifBlank { "en" }
        val batches = batches(slots)
        val answers = coroutineScope {
            batches.chunked(MAX_PARALLEL_REQUESTS).flatMap { group ->
                group.map { batch -> async { requestRomanizationBatch(batch, target) } }.awaitAll()
            }
        }
        if (answers.any { it == null }) return RomanizationResult.Unavailable
        val complete = answers.filterNotNull()
        val source = complete
            .groupBy { canonicalLanguage(it.sourceLanguage) }
            .maxByOrNull { (_, values) -> values.sumOf { it.sourceWeight } }
            ?.key
            .orEmpty()
        val romanized = complete.flatMap { it.translations }
        if (source.isBlank() || romanized.size != slots.size) return RomanizationResult.Unavailable
        if (unchangedWeight(slots, romanized) == slots.sumOf { it.text.length }) {
            // Non-Latin input reached this point, so an unchanged response is
            // an unsupported/failed romanization rather than an already-Latin
            // lyric. The fast all-Latin check above handles the real no-op case.
            return RomanizationResult.Unavailable
        }

        val entry = CachedTranslation(
            sourceLanguage = source,
            targetLanguage = "Latn",
            texts = romanized,
        )
        memory.put(cacheKey, entry)
        writeCache(cacheKey, entry)
        return RomanizationResult.Romanized(
            lines = rebuild(lines, slots, romanized),
            sourceLanguage = source,
            fromCache = false,
        )
    }

    private fun flatten(lines: List<LyricLine>): List<TextSlot> = buildList {
        lines.forEachIndexed { index, line ->
            if (line.text.isNotBlank()) {
                val header = Genius.isSectionHeader(line.text)
                add(
                    TextSlot(
                        lineIndex = index,
                        background = false,
                        text = if (header) line.text.removePrefix("[").removeSuffix("]").trim() else line.text,
                        sectionHeader = header,
                    ),
                )
            }
            line.background?.takeIf { it.text.isNotBlank() }?.let { background ->
                add(TextSlot(index, background = true, background.text, sectionHeader = false))
            }
        }
    }

    private fun batches(slots: List<TextSlot>): List<Batch> {
        val result = mutableListOf<Batch>()
        var current = mutableListOf<TextSlot>()
        var length = 0

        fun flush() {
            if (current.isEmpty()) return
            result += Batch(current.toList(), payload(current))
            current = mutableListOf()
            length = 0
        }

        slots.forEach { slot ->
            val added = slot.text.length + if (current.isEmpty()) 0 else 8
            if (current.isNotEmpty() && length + added > MAX_BATCH_CHARS) flush()
            current += slot
            length += added
        }
        flush()
        return result
    }

    /**
     * The lines of one batch, one per line.
     *
     * This used to wrap every line in private-use markers (U+E000 … U+E001) and
     * cut the answer back apart on them. The endpoint stopped echoing those
     * characters: they come back stripped, leaving a bare "0001" behind, so a
     * whole song came back as one unsplittable part and every translation ended
     * as Unavailable — the control was there, it just always failed. Newlines
     * still survive, and the answer comes back one segment per line with the
     * source text beside its translation, so the lines are matched by position
     * and never by a marker that the service can silently delete.
     */
    private fun payload(slots: List<TextSlot>): String = slots.joinToString("\n") { it.text }

    /** One answered segment: the text that was sent and what came back for it. */
    private data class Segment(val source: String, val translated: String)

    private data class Answer(val segments: List<Segment>, val language: String)

    private fun parseAnswer(response: String): Answer? = runCatching {
        val root = json.parseToJsonElement(response).jsonArray
        val segments = root[0].jsonArray.map { segment ->
            val parts = segment.jsonArray
            Segment(
                source = parts.getOrNull(1)?.jsonPrimitive?.contentOrNull.orEmpty(),
                translated = parts.getOrNull(0)?.jsonPrimitive?.contentOrNull.orEmpty(),
            )
        }
        Answer(segments, root.getOrNull(2)?.jsonPrimitive?.contentOrNull.orEmpty())
    }.getOrNull()

    /**
     * Put an answer back on the lines that were sent, in order.
     *
     * The endpoint keeps line order, so a matching count is the whole answer.
     * When it merges short lines, the translated text still carries its own
     * newlines and those are used instead.
     */
    private fun assign(slots: List<TextSlot>, segments: List<Segment>): List<String>? {
        if (segments.isEmpty()) return null
        if (segments.size == slots.size) {
            val byPosition = segments.map { it.translated.trim() }
            if (byPosition.none { it.isBlank() }) return byPosition
        }
        val joined = segments.joinToString("") { it.translated }
        val byNewline = joined.split('\n').map(String::trim).filter { it.isNotEmpty() }
        if (byNewline.size == slots.size && byNewline.none { it.isBlank() }) return byNewline
        return null
    }

    /**
     * One request to the endpoint, trying the second host when the first is
     * unreachable. The status code is logged either way: a phone that cannot
     * translate should leave a line in logcat saying whether it was a 403, a
     * 429, or no route to the host at all.
     */
    private suspend fun post(
        payload: String,
        target: String,
        sourceLanguage: String,
        format: String,
    ): String? {
        var reached = false
        listOf(ENDPOINT, FALLBACK_ENDPOINT).forEach { endpoint ->
            val body = FormBody.Builder()
                .add("client", "dict-chrome-ex")
                .add("sl", sourceLanguage)
                .add("tl", target)
                .add("dt", format)
                .add("q", payload)
                .build()
            val request = Request.Builder()
                .url(endpoint)
                .header("User-Agent", USER_AGENT)
                .header("Accept", "application/json")
                .post(body)
                .build()
            val response = try {
                client.newCall(request).awaitBody()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: IOException) {
                DebugLog.d(TAG, "${request.url.host} failed: ${error.message}")
                return@forEach
            }
            DebugLog.d(TAG, "${request.url.host} answered")
            reached = true
            return response
        }
        if (!reached) networkFailure = true
        DebugLog.w(TAG, "no host answered for target $target")
        return null
    }

    private suspend fun requestBatch(
        batch: Batch,
        target: String,
        sourceLanguage: String = "auto",
    ): BatchAnswer? {
        val response = post(batch.payload, target, sourceLanguage, "t") ?: return null
        val answer = parseAnswer(response) ?: return null
        val parts = assign(batch.slots, answer.segments) ?: return null
        return BatchAnswer(parts, answer.language, batch.payload.length)
    }

    private suspend fun requestRomanizationBatch(batch: Batch, target: String): BatchAnswer? {
        val response = post(batch.payload, target, "auto", "rm") ?: return null
        val answer = parseAnswer(response) ?: return null
        if (answer.language.isBlank()) return null
        // Romanization comes back in the same segment, at index 3.
        val romanized = runCatching {
            json.parseToJsonElement(response).jsonArray[0].jsonArray.map { segment ->
                segment.jsonArray.getOrNull(3)?.jsonPrimitive?.contentOrNull.orEmpty()
            }
        }.getOrNull() ?: return null
        val parts = if (romanized.size == batch.slots.size) {
            romanized.map(String::trim)
        } else {
            romanized.joinToString("").split('\n').map(String::trim).filter { it.isNotEmpty() }
        }
        if (parts.size != batch.slots.size || parts.any { it.isBlank() }) return null
        return BatchAnswer(parts, answer.language, batch.payload.length)
    }

    private suspend fun retryRomanizedTranslation(
        batches: List<Batch>,
        sourceLanguage: String,
        target: String,
    ): List<String>? = coroutineScope {
        val source = canonicalLanguage(sourceLanguage)
        if (source.isBlank() || source == "en") return@coroutineScope null
        val answers = batches.chunked(MAX_PARALLEL_REQUESTS).flatMap { group ->
            group.map { batch ->
                async {
                    val nativePayload = requestNativeScript(batch.payload, source) ?: return@async null
                    requestBatch(batch.copy(payload = nativePayload), target, source)
                }
            }.awaitAll()
        }
        if (answers.any { it == null }) null else answers.filterNotNull().flatMap { it.translations }
    }

    private suspend fun requestNativeScript(text: String, sourceLanguage: String): String? {
        val body = FormBody.Builder()
            .add("text", text)
            .add("itc", "$sourceLanguage-t-i0-und")
            .add("num", "1")
            .add("cp", "0")
            .add("cs", "1")
            .add("ie", "utf-8")
            .add("oe", "utf-8")
            .build()
        val request = Request.Builder()
            .url(INPUT_TOOLS_ENDPOINT)
            .header("User-Agent", "Bocchi/1.7.1")
            .header("Accept", "application/json")
            .post(body)
            .build()
        val response = try {
            client.newCall(request).awaitBody()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: IOException) {
            return null
        }
        return runCatching {
            val root = json.parseToJsonElement(response).jsonArray
            if (root.getOrNull(0)?.jsonPrimitive?.contentOrNull != "SUCCESS") return@runCatching null
            root[1].jsonArray[0].jsonArray[1].jsonArray[0].jsonPrimitive.contentOrNull
                ?.takeIf { it.isNotBlank() }
        }.getOrNull()
    }

    private fun predominantlyLatin(slots: List<TextSlot>): Boolean {
        var latin = 0
        var other = 0
        slots.forEach { slot ->
            slot.text.codePoints().forEach { codePoint ->
                if (Character.isLetter(codePoint)) {
                    if (Character.UnicodeScript.of(codePoint) == Character.UnicodeScript.LATIN) latin++
                    else other++
                }
            }
        }
        return latin > 0 && latin >= other * 4
    }

    private fun hasNonLatinLetters(slots: List<TextSlot>): Boolean = slots.any { slot ->
        slot.text.codePoints().anyMatch { codePoint ->
            Character.isLetter(codePoint) &&
                Character.UnicodeScript.of(codePoint) != Character.UnicodeScript.LATIN
        }
    }

    private fun unchangedWeight(slots: List<TextSlot>, transformed: List<String>): Int =
        slots.zip(transformed).sumOf { (slot, text) ->
            if (comparable(slot.text) == comparable(text)) slot.text.length else 0
        }

    private fun comparable(text: String): String = text
        .trim()
        .lowercase(Locale.ROOT)
        .replace(Regex("\\s+"), " ")

    private suspend fun Call.awaitBody(): String = suspendCancellableCoroutine { continuation ->
        continuation.invokeOnCancellation { cancel() }
        enqueue(object : Callback {
            override fun onFailure(call: Call, error: IOException) {
                if (continuation.isActive) continuation.resumeWithException(error)
            }

            override fun onResponse(call: Call, response: Response) {
                response.use {
                    val body = if (it.isSuccessful) it.body?.string() else null
                    if (!continuation.isActive) return
                    if (body != null) continuation.resume(body)
                    else continuation.resumeWithException(IOException("Translation HTTP ${it.code}"))
                }
            }
        })
    }

    private fun rebuild(
        original: List<LyricLine>,
        slots: List<TextSlot>,
        translated: List<String>,
    ): List<LyricLine> {
        val byLine = slots.zip(translated).groupBy { it.first.lineIndex }
        return original.mapIndexed { index, line ->
            val entries = byLine[index].orEmpty()
            val lead = entries.firstOrNull { !it.first.background }
            val backing = entries.firstOrNull { it.first.background }
            val leadText = lead?.let { (slot, text) -> if (slot.sectionHeader) "[$text]" else text }
                ?: line.text
            line.copy(
                text = leadText,
                words = retimeWords(line, leadText),
                timingSource = line.takeIf { it.isWordSynced },
                background = line.background?.let { source ->
                    val text = backing?.second ?: source.text
                    source.copy(
                        text = text,
                        words = retimeWords(source, text),
                        timingSource = source.takeIf { it.isWordSynced },
                    )
                },
            )
        }
    }

    /**
     * Keep the source vocal bounds without inventing translated word timings.
     * LyricLine.timingSource projects the original non-uniform character sweep
     * onto the new text, preserving holds, pauses and the original glow envelope.
     */
    private fun retimeWords(source: LyricLine, translated: String): List<LyricWord> {
        if (source.words.isEmpty()) return emptyList()
        if (translated.isEmpty()) return emptyList()
        val start = source.words.first().startMs
        return listOf(LyricWord(start, source.words.last().endMs, translated))
    }

    private fun canonicalLanguage(tag: String): String = when (
        Locale.forLanguageTag(tag.replace('_', '-')).language.lowercase(Locale.ROOT)
    ) {
        "iw" -> "he"
        "in" -> "id"
        "ji" -> "yi"
        else -> Locale.forLanguageTag(tag.replace('_', '-')).language.lowercase(Locale.ROOT)
    }

    private fun sameLanguage(first: String, second: String): Boolean =
        canonicalLanguage(first) == canonicalLanguage(second)

    private fun cacheKey(trackId: String, target: String, slots: List<TextSlot>): String {
        val source = buildString {
            append(trackId).append('\u0000').append(target)
            slots.forEach { append('\u0000').append(it.text) }
        }
        return MessageDigest.getInstance("SHA-256")
            .digest(source.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
    }

    private suspend fun readCache(key: String): CachedTranslation? =
        withContext(Dispatchers.IO) {
            diskMutex.withLock {
                val root = cacheDir ?: return@withLock null
                val file = File(File(root, CACHE_DIRECTORY), "$key.json.gz")
                if (!file.isFile) return@withLock null
                runCatching {
                    val value = GZIPInputStream(FileInputStream(file)).bufferedReader().use {
                        json.decodeFromString<CachedTranslation>(it.readText())
                    }
                    file.setLastModified(System.currentTimeMillis())
                    value.takeIf { it.version == CACHE_VERSION }
                }.getOrNull()
            }
        }

    private suspend fun writeCache(key: String, value: CachedTranslation) =
        withContext(Dispatchers.IO) {
            diskMutex.withLock {
                val root = cacheDir ?: return@withLock
                val directory = File(root, CACHE_DIRECTORY)
                if (!directory.exists() && !directory.mkdirs()) return@withLock
                val destination = File(directory, "$key.json.gz")
                val temporary = File(directory, "$key.tmp")
                runCatching {
                    GZIPOutputStream(FileOutputStream(temporary)).bufferedWriter().use {
                        it.write(json.encodeToString(value))
                    }
                    if (!temporary.renameTo(destination)) {
                        temporary.copyTo(destination, overwrite = true)
                        temporary.delete()
                    }
                    trimCache(directory)
                }.onFailure { temporary.delete() }
            }
        }

    private fun trimCache(directory: File) {
        val files = directory.listFiles { file -> file.extension == "gz" }
            ?.sortedByDescending(File::lastModified)
            .orEmpty()
        var kept = 0L
        files.forEach { file ->
            kept += file.length()
            if (kept > MAX_CACHE_BYTES) file.delete()
        }
    }
}
