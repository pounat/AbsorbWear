package com.barnabas.absorb.wear.api

import com.barnabas.absorb.wear.auth.Credentials

/**
 * Builds cover-art URLs for direct fetch from the watch.
 *
 * Audiobookshelf serves `/api/items/:id/cover`; BookOrbit serves a
 * watch-sized square `/api/v1/books/:id/thumbnail`. Auth (bearer token + any
 * reverse-proxy headers) is attached as request headers by the caller, not
 * embedded here. We request a watch-sized width so we don't pull
 * full-resolution covers over a possibly Bluetooth-proxied connection — ABS
 * resizes server-side and ignores the param on older versions, so it's
 * always safe.
 */
object CoverArt {

    // On BookOrbit a podcast is kept by the Absorb companion, under the same
    // address, and its id is a UUID where a BookOrbit book's is a number.
    private val showId = Regex("^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$")

    fun url(creds: Credentials, itemId: String, width: Int = 240): String {
        val base = creds.serverUrl.removeSuffix("/")
        // An episode can come as "<show>-<episode>".
        val show = if (itemId.length > 37 && itemId[36] == '-') itemId.substring(0, 36) else itemId
        if (creds.isBookOrbit && showId.matches(show)) {
            val version = CoverVersions.of(itemId)
            val url = "${CompanionPodcasts.base(creds.serverUrl)}/media/cover/$show"
            return if (version > 0L) "$url?ts=$version" else url
        }
        val url = if (creds.isBookOrbit) {
            "$base/api/v1/books/$itemId/thumbnail?medium=audio"
        } else {
            "$base/api/items/$itemId/cover?width=$width"
        }
        // It gives a changed cover a new address, so the image cache fetches
        // it instead of handing back the old one. BookOrbit refuses any query
        // parameter it doesn't know, so it gets its own cover-version one,
        // "t"; Audiobookshelf ignores the extra "ts".
        val version = CoverVersions.of(itemId)
        if (version <= 0L) return url
        return if (creds.isBookOrbit) "$url&t=$version" else "$url&ts=$version"
    }
}
