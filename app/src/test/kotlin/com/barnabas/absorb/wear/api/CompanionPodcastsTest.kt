package com.barnabas.absorb.wear.api

import com.barnabas.absorb.wear.auth.Credentials
import com.barnabas.absorb.wear.playback.AbsLocalPlayback
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CompanionPodcastsTest {

    private val show = "8f2c11aa-0b1c-4d2e-9f30-a1b2c3d4e5f6"
    private val episode = "e5d02b77-1111-4222-8333-444455556666"
    private val bookOrbit = creds(Credentials.BACKEND_BOOKORBIT)
    private val abs = creds("abs")

    private fun creds(backend: String) = Credentials(
        serverUrl = "https://books.example.com:8443/",
        accessToken = "t",
        username = "reader",
        backend = backend,
    )

    @Test
    fun onlyAShowOnBookOrbitGoesToTheCompanion() {
        assertTrue(CompanionPodcasts.isShow(bookOrbit, show))
        assertFalse(CompanionPodcasts.isShow(bookOrbit, "1234"))
        // Audiobookshelf's own ids are UUIDs too.
        assertFalse(CompanionPodcasts.isShow(abs, show))
    }

    @Test
    fun theCompanionIsAtTheServersOrigin() {
        assertEquals("https://books.example.com:8443/absorb/companion/podcasts", CompanionPodcasts.base(bookOrbit.serverUrl))
        assertEquals("http://10.0.0.5/absorb/companion/podcasts", CompanionPodcasts.base("http://10.0.0.5/books/"))
        assertEquals(
            "https://books.example.com:8443/absorb/companion/podcasts/media/file/$show/$episode",
            CompanionPodcasts.fileUrl(bookOrbit, show, episode),
        )
    }

    @Test
    fun anEpisodesBookmarkKeyComesApartAgain() {
        val key = CompanionPodcasts.bookmarkKey(bookOrbit, show, episode)
        assertEquals("$show-$episode", key)
        assertEquals(show to episode, CompanionPodcasts.splitKey(bookOrbit, key))
        assertNull(CompanionPodcasts.splitKey(bookOrbit, "1234"))
        assertNull(CompanionPodcasts.splitKey(abs, key))
        assertEquals("li_1", CompanionPodcasts.bookmarkKey(abs, "li_1", "ep_1"))
    }

    @Test
    fun aSessionIdNamesItsShowAndEpisode() {
        assertEquals(show to episode, AbsLocalPlayback.itemOf(AbsLocalPlayback.newSessionId(show, episode)))
        assertEquals("li_1" to null, AbsLocalPlayback.itemOf(AbsLocalPlayback.newSessionId("li_1")))
    }

    @Test
    fun booksAndEpisodesTakeTurns() {
        assertEquals(listOf("a", "1", "b", "c"), takeTurns(listOf("a", "b", "c"), listOf("1")))
        assertEquals(listOf("1", "2"), takeTurns(emptyList(), listOf("1", "2")))
    }
}
