package com.scd.android

import kotlin.concurrent.Volatile
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.io.IOException

object ScAnon {
    private const val SC_HOME = "https://soundcloud.com"
    private const val SC_API_V2 = "https://api-v2.soundcloud.com"
    const val USER_AGENT =
        "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0 Safari/537.36"
    private val PRESETS = listOf("mp3_1_0", "aac_160k", "mp3_0_0", "aac_1_0")
    private const val FAIL_THRESHOLD = 3
    private const val COOLDOWN_MS = 5 * 60_000L

    private val json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
    }

    @Serializable
    private data class Format(val protocol: String? = null, val mime_type: String? = null)

    @Serializable
    private data class Transcoding(
        val url: String = "",
        val preset: String? = null,
        val snipped: Boolean = false,
        val format: Format? = null,
    )

    @Serializable
    private data class Media(val transcodings: List<Transcoding> = emptyList())

    @Serializable
    private data class AnonTrack(
        val policy: String? = null,
        val track_authorization: String? = null,
        val media: Media? = null,
    )

    @Serializable
    private data class Resolved(val url: String = "")

    @Volatile
    private var clientId: String? = null

    @Volatile
    private var clientIdAt = 0L

    @Volatile
    private var failures = 0

    @Volatile
    private var cooldownUntil = 0L

    private val lock = Any()

    fun available(): Boolean = (Prefs.directSoundCloud || Prefs.anonFallback) && nowMillis() >= cooldownUntil

    private fun get(url: String): String {
        val (code, body) = Http.engine.fetchBlocking(
            HttpRequest(url, headers = listOf("User-Agent" to USER_AGENT), profile = HttpProfile.ANON),
        )
        if (code !in 200..299) throw HttpError(code)
        return body.decodeToString()
    }

    private class HttpError(val code: Int) : IOException("HTTP $code")

    private const val CLIENT_ID_TTL_MS = 12 * 60 * 60_000L
    private var prefs: KvStore? = null

    fun init(sp: KvStore) {
        prefs = sp
        val saved = sp.getString("client_id", null)
        val at = sp.getLong("client_id_at", 0L)
        if (!saved.isNullOrEmpty() && nowMillis() - at < CLIENT_ID_TTL_MS) {
            clientId = saved
            clientIdAt = at
        }
    }

    private val warming = SyncFlag(false)

    @Volatile
    private var warmFailedAt = 0L

    @Volatile
    private var netGen = 0

    fun onNetworkChanged() {
        netGen++
        warmFailedAt = 0L
        cooldownUntil = 0L
        failures = 0
        if ((Prefs.directSoundCloud || Prefs.anonFallback) && clientId == null) AppScope.scope.launch {
            delay(1_500)
            warmUp()
        }
    }

    fun warmUp() {
        if ((!Prefs.directSoundCloud && !Prefs.anonFallback) || clientId != null) return
        if (nowMillis() - warmFailedAt < 3 * 60_000L) return
        if (!warming.compareAndSet(false, true)) return
        val gen = netGen
        try {
            val started = nowMillis()
            runCatching { locked(lock) { clientId ?: fetchClientId() } }
                .onSuccess { Logs.add("anon", "client_id ready in ${(nowMillis() - started) / 1000}s") }
                .onFailure {
                    if (netGen == gen) warmFailedAt = nowMillis()
                    Logs.add("anon", "warm-up failed after ${(nowMillis() - started) / 1000}s: ${it::class.simpleName} ${it.message?.take(60) ?: ""}")
                }
        } finally {
            warming.set(false)
            if (netGen != gen && clientId == null) AppScope.scope.launch { warmUp() }
        }
    }

    private fun fetchClientId(): String {
        val (code, bytes) = Http.engine.fetchBlocking(
            HttpRequest(
                SC_HOME,
                headers = listOf("User-Agent" to USER_AGENT, "Accept" to "text/html", "Accept-Language" to "en-US,en;q=0.9"),
                profile = HttpProfile.ANON_HOME,
            ),
        )
        if (code !in 200..299) throw HttpError(code)
        val html = bytes.decodeToString()
        val re = Regex("\"hydratable\"\\s*:\\s*\"apiClient\"\\s*,\\s*\"data\"\\s*:\\s*\\{\\s*\"id\"\\s*:\\s*\"([^\"]+)\"")
        val id = re.find(html)?.groupValues?.get(1) ?: throw IOException("no client_id on soundcloud.com")
        clientId = id
        clientIdAt = nowMillis()
        prefs?.edit()?.putString("client_id", id)?.putLong("client_id_at", clientIdAt)?.apply()
        return id
    }

    private fun currentClientId(): String = locked(lock) {
        clientId?.takeIf { nowMillis() - clientIdAt < CLIENT_ID_TTL_MS } ?: fetchClientId()
    }

    private fun refreshClientId(): String = locked(lock) {
        fetchClientId()
    }

    private fun getWithFreshClientId(url: (String) -> String): String =
        try {
            get(url(currentClientId()))
        } catch (e: HttpError) {
            if (e.code != 401) throw e
            get(url(refreshClientId()))
        }

    private suspend fun directText(path: String, requiresLogin: Boolean = false, method: String = "GET"): String {
        val token = Prefs.scWebToken.trim()
        if (requiresLogin && token.isEmpty()) throw IOException("SoundCloud sign-in required")

        fun url(id: String): String {
            val query = mutableListOf("client_id=${formEncode(id)}")
            if (token.isNotEmpty()) query += "oauth_token=${formEncode(token)}"
            val separator = if ('?' in path) '&' else '?'
            return "$SC_API_V2$path$separator${query.joinToString("&")}"
        }

        fun request(target: String) = HttpRequest(
            target,
            method = method,
            headers = listOf("User-Agent" to USER_AGENT, "Accept" to "application/json"),
            profile = HttpProfile.API,
            forceNetwork = true,
        )

        var response = Http.execute(request(url(currentClientId())))
        if (response.code == 401) {
            response = Http.execute(request(url(refreshClientId())))
        }
        if (!response.isSuccessful) throw HttpError(response.code)
        return response.text()
    }

    private fun directCollection(body: String, kind: String): kotlinx.serialization.json.JsonArray {
        val root = json.parseToJsonElement(body)
        val collection = when (root) {
            is kotlinx.serialization.json.JsonArray -> root
            is kotlinx.serialization.json.JsonObject -> root["collection"] as? kotlinx.serialization.json.JsonArray
            else -> null
        } ?: throw IOException("Invalid SoundCloud collection")
        val prefix = when (kind) {
            "track" -> "soundcloud:tracks:"
            "playlist" -> "soundcloud:playlists:"
            else -> "soundcloud:users:"
        }
        return kotlinx.serialization.json.JsonArray(collection.mapNotNull { item ->
            val obj = item as? kotlinx.serialization.json.JsonObject ?: return@mapNotNull null
            val content = (obj[kind] as? kotlinx.serialization.json.JsonObject) ?: obj
            if (content["urn"] != null) content else {
                val id = (content["id"] as? kotlinx.serialization.json.JsonPrimitive)?.contentOrNull
                    ?: return@mapNotNull content
                kotlinx.serialization.json.JsonObject(content + ("urn" to kotlinx.serialization.json.JsonPrimitive(prefix + id)))
            }
        })
    }

    private fun <T> decodePage(
        body: String,
        kind: String,
        page: Int,
        limit: Int,
        serializer: kotlinx.serialization.DeserializationStrategy<T>,
    ): T {
        val root = json.parseToJsonElement(body) as? kotlinx.serialization.json.JsonObject
            ?: throw IOException("Invalid SoundCloud response")
        val collection = directCollection(body, kind)
        val next = (root["next_href"] as? kotlinx.serialization.json.JsonPrimitive)?.contentOrNull
        val normalized = kotlinx.serialization.json.JsonObject(
            root + mapOf(
                "collection" to collection,
                "page" to kotlinx.serialization.json.JsonPrimitive(page),
                "page_size" to kotlinx.serialization.json.JsonPrimitive(limit),
                "has_more" to kotlinx.serialization.json.JsonPrimitive(!next.isNullOrEmpty()),
            ),
        )
        return json.decodeFromJsonElement(serializer, normalized)
    }

    private fun <T> decodeObject(
        body: String,
        fallbackKind: String,
        serializer: kotlinx.serialization.DeserializationStrategy<T>,
    ): T {
        val root = json.parseToJsonElement(body) as? kotlinx.serialization.json.JsonObject
            ?: throw IOException("Invalid SoundCloud response")
        val normalized = if (root["urn"] != null) root else {
            val id = (root["id"] as? kotlinx.serialization.json.JsonPrimitive)?.contentOrNull
                ?: throw IOException("SoundCloud response has no id")
            val prefix = when (fallbackKind) {
                "track" -> "soundcloud:tracks:"
                "playlist" -> "soundcloud:playlists:"
                else -> "soundcloud:users:"
            }
            kotlinx.serialization.json.JsonObject(root + ("urn" to kotlinx.serialization.json.JsonPrimitive(prefix + id)))
        }
        return json.decodeFromJsonElement(serializer, normalized)
    }

    private fun id(urn: String): String {
        val value = urn.substringAfterLast(':')
        if (value.isBlank() || value == urn) throw IOException("Invalid SoundCloud id")
        return formEncode(value)
    }

    suspend fun searchTracks(q: String, page: Int, limit: Int): PagedTracks =
        decodePage(directText("/search/tracks?q=${formEncode(q)}&limit=$limit&offset=${page * limit}&linked_partitioning=true"), "track", page, limit, PagedTracks.serializer())

    suspend fun searchPlaylists(q: String, page: Int, limit: Int): PagedPlaylists =
        decodePage(directText("/search/playlists?q=${formEncode(q)}&limit=$limit&offset=${page * limit}&linked_partitioning=true"), "playlist", page, limit, PagedPlaylists.serializer())

    suspend fun searchUsers(q: String, page: Int, limit: Int): PagedUsers =
        decodePage(directText("/search/users?q=${formEncode(q)}&limit=$limit&offset=${page * limit}&linked_partitioning=true"), "user", page, limit, PagedUsers.serializer())

    suspend fun user(urn: String): Artist =
        decodeObject(directText("/users/${id(urn)}"), "user", Artist.serializer())

    suspend fun userTracks(urn: String, page: Int, limit: Int): PagedTracks =
        decodePage(directText("/users/${id(urn)}/tracks?limit=$limit&offset=${page * limit}&linked_partitioning=true"), "track", page, limit, PagedTracks.serializer())

    suspend fun userPlaylists(urn: String, page: Int, limit: Int): PagedPlaylists =
        decodePage(directText("/users/${id(urn)}/playlists?limit=$limit&offset=${page * limit}&linked_partitioning=true"), "playlist", page, limit, PagedPlaylists.serializer())

    suspend fun track(urn: String): Track =
        decodeObject(directText("/tracks/${id(urn)}"), "track", Track.serializer())

    suspend fun playlist(urn: String): Playlist =
        decodeObject(directText("/playlists/${id(urn)}"), "playlist", Playlist.serializer())

    suspend fun playlistTracks(urn: String, page: Int, limit: Int): PagedTracks =
        decodePage(directText("/playlists/${id(urn)}/tracks?limit=$limit&offset=${page * limit}&linked_partitioning=true"), "track", page, limit, PagedTracks.serializer())

    suspend fun relatedPage(urn: String, limit: Int, page: Int): PagedTracks =
        decodePage(directText("/tracks/${id(urn)}/related?limit=$limit&offset=${page * limit}&linked_partitioning=true"), "track", page, limit, PagedTracks.serializer())

    suspend fun tracksByIds(ids: List<String>): List<Track> {
        val rawIds = ids.map { it.removePrefix("soundcloud:tracks:") }
        val body = directText("/tracks?ids=${formEncode(rawIds.joinToString(","))}&limit=${ids.size}")
        return directCollection(body, "track").mapNotNull { item ->
            runCatching { json.decodeFromJsonElement(Track.serializer(), item) }.getOrNull()
        }
    }

    suspend fun likedTracks(page: Int, limit: Int): PagedTracks =
        decodePage(directText("/me/likes/tracks?limit=$limit&offset=${page * limit}&linked_partitioning=true", requiresLogin = true), "track", page, limit, PagedTracks.serializer())

    suspend fun myPlaylists(page: Int, limit: Int): PagedPlaylists =
        decodePage(directText("/me/playlists?limit=$limit&offset=${page * limit}&linked_partitioning=true", requiresLogin = true), "playlist", page, limit, PagedPlaylists.serializer())

    suspend fun likedPlaylists(page: Int, limit: Int): PagedPlaylists =
        decodePage(directText("/me/likes/playlists?limit=$limit&offset=${page * limit}&linked_partitioning=true", requiresLogin = true), "playlist", page, limit, PagedPlaylists.serializer())

    suspend fun meProfile(): MeProfile =
        decodeObject(directText("/me", requiresLogin = true), "user", MeProfile.serializer())

    suspend fun webProfiles(urn: String): List<WebProfile> {
        val root = json.parseToJsonElement(directText("/users/${id(urn)}/web-profiles"))
        return Api.decodeWebProfiles(root)
    }

    suspend fun authValid(): Boolean {
        val response = try {
            directText("/me", requiresLogin = true)
        } catch (e: HttpError) {
            if (e.code == 401) return false
            throw e
        }
        return response.isNotBlank()
    }

    suspend fun connectionOk(): Boolean =
        directText("/search/tracks?q=soundcloud&limit=1").isNotBlank()

    suspend fun resolve(url: String): ResolveResult {
        val body = directText("/resolve?url=${formEncode(url)}")
        val root = json.parseToJsonElement(body) as? kotlinx.serialization.json.JsonObject
            ?: throw IOException("Invalid SoundCloud resolve response")
        val kind = (root["kind"] as? kotlinx.serialization.json.JsonPrimitive)?.contentOrNull?.lowercase()
        val fallback = when (kind) {
            "track" -> "track"
            "playlist", "system-playlist" -> "playlist"
            else -> "user"
        }
        val result = decodeObject(body, fallback, ResolveResult.serializer())
        if (result.urn.startsWith("soundcloud:tracks:")) {
            Api.lastResolvedTrack = runCatching { decodeObject(body, "track", Track.serializer()) }.getOrNull()
        }
        return result
    }

    private suspend fun currentUserId(): String {
        val me = json.parseToJsonElement(directText("/me", requiresLogin = true)) as? kotlinx.serialization.json.JsonObject
            ?: throw IOException("Invalid SoundCloud profile")
        return (me["id"] as? kotlinx.serialization.json.JsonPrimitive)?.contentOrNull
            ?: throw IOException("SoundCloud profile has no id")
    }

    suspend fun favorite(urn: String, playlist: Boolean, liked: Boolean) {
        if (playlist && !urn.startsWith("soundcloud:playlists:")) throw IOException("Invalid SoundCloud playlist")
        if (!playlist && !urn.startsWith("soundcloud:tracks:")) throw IOException("Invalid SoundCloud track")
        val target = "/users/${currentUserId()}/favorites/${id(urn)}"
        directText(target, requiresLogin = true, method = if (liked) "PUT" else "DELETE")
    }

    private fun trackById(id: String): AnonTrack {
        val body = getWithFreshClientId { cid ->
            val token = Prefs.scWebToken.takeIf { it.isNotBlank() }?.let { "&oauth_token=${formEncode(it)}" }.orEmpty()
            "$SC_API_V2/tracks/$id?client_id=${formEncode(cid)}$token"
        }
        return json.decodeFromString(AnonTrack.serializer(), body)
    }

    private fun isProgressive(t: Transcoding) = t.format?.protocol == "progressive"

    private fun ranked(list: List<Transcoding>): List<Transcoding> {
        val usable = list.filter {
            val protocol = it.format?.protocol.orEmpty()
            (protocol == "progressive" || protocol == "hls") && !it.snipped && !it.url.contains("/preview") && it.url.isNotEmpty()
        }
        fun ordered(group: List<Transcoding>): List<Transcoding> {
            val byPreset = PRESETS.mapNotNull { p -> group.firstOrNull { it.preset == p } }
            return byPreset + group.filter { it !in byPreset }
        }
        return ordered(usable.filter(::isProgressive)) + ordered(usable.filterNot(::isProgressive))
    }

    private fun resolveTranscoding(t: Transcoding, auth: String?): String {
        fun target(cid: String): String {
            val sep = if (t.url.contains('?')) '&' else '?'
            val a = auth?.takeIf { it.isNotEmpty() }?.let { "&track_authorization=${formEncode(it)}" } ?: ""
            val token = Prefs.scWebToken.takeIf { it.isNotBlank() }?.let { "&oauth_token=${formEncode(it)}" }.orEmpty()
            return "${t.url}${sep}client_id=${formEncode(cid)}$a$token"
        }
        val body = getWithFreshClientId(::target)
        return json.decodeFromString(Resolved.serializer(), body).url
    }

    private fun parseTracks(body: String): List<Track> {
        val root = json.parseToJsonElement(body) as? kotlinx.serialization.json.JsonObject ?: return emptyList()
        val items = root["collection"] as? kotlinx.serialization.json.JsonArray ?: return emptyList()
        return items.mapNotNull { el ->
            val obj = (el as? kotlinx.serialization.json.JsonObject) ?: return@mapNotNull null
            val track = (obj["track"] as? kotlinx.serialization.json.JsonObject) ?: obj
            val urn = (track["urn"] as? kotlinx.serialization.json.JsonPrimitive)?.content
                ?: (track["id"] as? kotlinx.serialization.json.JsonPrimitive)?.content?.let { "soundcloud:tracks:$it" }
                ?: return@mapNotNull null
            val fixed = kotlinx.serialization.json.JsonObject(
                track + ("urn" to kotlinx.serialization.json.JsonPrimitive(urn)),
            )
            runCatching { json.decodeFromJsonElement(Track.serializer(), fixed) }.getOrNull()
        }
    }

    fun related(urn: String, limit: Int = 20, offset: Int = 0): List<Track> {
        if (!available() || !urn.startsWith("soundcloud:tracks:")) return emptyList()
        if (clientId == null) {
            AppScope.scope.launch { warmUp() }
            return emptyList()
        }
        val id = urn.substringAfterLast(':')
        return try {
            val url = "$SC_API_V2/tracks/$id/related?limit=$limit&offset=$offset"
            val body = runCatching { get("$url&client_id=${currentClientId()}") }.getOrElse {
                if (it is HttpError && it.code == 404) throw it
                get("$url&client_id=${refreshClientId()}")
            }
            val list = parseTracks(body).filter { it.urn.startsWith("soundcloud:tracks:") }
            failures = 0
            Logs.add("anon", "related $id → ${list.size}")
            list
        } catch (e: HttpError) {
            Logs.add("anon", "related $id HTTP ${e.code}")
            emptyList()
        } catch (e: Exception) {
            if (isNetworkFailure(e)) {
                val n = ++failures
                if (n >= FAIL_THRESHOLD) {
                    cooldownUntil = nowMillis() + COOLDOWN_MS
                    failures = 0
                }
            }
            Logs.add("anon", "related $id fail ${e::class.simpleName}")
            emptyList()
        }
    }

    fun sourceUrl(urn: String): String? {
        if (!available()) return null
        if (!urn.startsWith("soundcloud:tracks:")) return null
        if (clientId == null) {
            warmUp()
            if (clientId == null) return null
        }
        val id = urn.substringAfterLast(':')
        return try {
            val track = trackById(id)
            if (track.policy == "SNIP" || track.policy == "BLOCK") {
                Logs.add("anon", "$id policy ${track.policy}, skip")
                failures = 0
                return null
            }
            val options = ranked(track.media?.transcodings.orEmpty())
            if (options.isEmpty()) {
                Logs.add("anon", "$id no usable stream")
                failures = 0
                return null
            }
            for (t in options) {
                val url = runCatching { resolveTranscoding(t, track.track_authorization) }.getOrNull()
                if (!url.isNullOrEmpty()) {
                    failures = 0
                    val hls = !isProgressive(t)
                    Logs.add("anon", "$id → ${t.preset ?: "?"}${if (hls) " (hls)" else ""}")
                    return if (hls) HlsSource.wrap(url) else url
                }
            }
            failures = 0
            null
        } catch (e: HttpError) {
            failures = 0
            Logs.add("anon", "$id HTTP ${e.code}")
            null
        } catch (e: Exception) {
            if (!isNetworkFailure(e)) {
                Logs.add("anon", "$id skipped: ${e::class.simpleName}")
                return null
            }
            val n = ++failures
            Logs.add("anon", "$id fail ${e::class.simpleName}")
            if (n >= FAIL_THRESHOLD) {
                cooldownUntil = nowMillis() + COOLDOWN_MS
                failures = 0
                Logs.add("anon", "soundcloud.com unreachable, pause 5 min")
            }
            null
        }
    }
}
