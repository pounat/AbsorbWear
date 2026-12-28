package com.barnabas.absorb.wear.api

import com.barnabas.absorb.wear.api.AbsorbHttpClient.Result
import com.barnabas.absorb.wear.auth.Credentials
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import java.net.URI
import java.util.concurrent.ConcurrentHashMap

/**
 * Podcasts on BookOrbit, which has none of its own. The Absorb companion
 * beside the server keeps them and answers at Audiobookshelf's own paths and
 * in its shapes, so the Audiobookshelf code serves them through [client].
 */
object CompanionPodcasts {

    const val LIBRARY_ID = "companion-podcasts"

    private const val KNOWN_FOR_MS = 5 * 60_000L

    // A show's id is a UUID where a BookOrbit book's is a number.
    private val SHOW = Regex("^[0-9a-fA-F]{8}(?:-[0-9a-fA-F]{4}){3}-[0-9a-fA-F]{12}$")

    private class Answer(val here: Boolean, val atMs: Long)

    private val answers = ConcurrentHashMap<String, Answer>()

    fun isShow(creds: Credentials, itemId: String): Boolean = creds.isBookOrbit && SHOW.matches(itemId)

    /** Where the companion's podcasts are, for a server at [serverUrl]. */
    fun base(serverUrl: String): String {
        val clean = serverUrl.trim().removeSuffix("/")
        val origin = runCatching { URI(clean).let { "${it.scheme}://${it.rawAuthority}" } }.getOrDefault(clean)
        return "$origin/absorb/companion/podcasts"
    }

    fun client(creds: Credentials) = AbsorbHttpClient(creds, baseUrl = base(creds.serverUrl))

    /** The client that answers Audiobookshelf's paths for [itemId]. */
    fun clientFor(creds: Credentials, itemId: String): AbsorbHttpClient =
        if (isShow(creds, itemId)) client(creds) else AbsorbHttpClient(creds)

    /** An episode's audio at an address that does not run out. */
    fun fileUrl(creds: Credentials, showId: String, episodeId: String): String =
        "${base(creds.serverUrl)}/media/file/$showId/$episodeId"

    /** The show and episode in a "<show>-<episode>" key, or null for a book. */
    fun splitKey(creds: Credentials, key: String): Pair<String, String>? {
        if (key.length <= 37 || key[36] != '-') return null
        val show = key.substring(0, 36)
        return if (isShow(creds, show)) show to key.substring(37) else null
    }

    /** What bookmarks are kept under: an episode has its own on the companion. */
    fun bookmarkKey(creds: Credentials, itemId: String, episodeId: String?): String =
        if (episodeId != null && isShow(creds, itemId)) "$itemId-$episodeId" else itemId

    /** Whether this account has podcasts here. Remembered for a few minutes,
     *  so a server without a companion is not asked on every screen. */
    suspend fun available(creds: Credentials): Boolean {
        if (!creds.isBookOrbit) return false
        val key = "${creds.serverUrl}|${creds.username}"
        val known = answers[key]
        if (known != null && System.currentTimeMillis() - known.atMs < KNOWN_FOR_MS) return known.here
        val r = client(creds).get("/api/libraries", JsonElement.serializer())
        // Out of reach, or restarting, says nothing about what it has.
        if (r is Result.Failed && (r.code == 0 && r.message != AbsorbHttpClient.BAD_SHAPE || r.code >= 500)) return known?.here ?: false
        val here = (((r as? Result.Ok)?.value as? JsonObject)?.get("libraries") as? JsonArray).orEmpty().isNotEmpty()
        answers[key] = Answer(here, System.currentTimeMillis())
        return here
    }
}
