package com.marco.nuvox.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchDiscoveryCatalogTest {

    @Test
    fun catalogsContainAllRequiredAndroidHubsAndCategories() {
        val hubKinds = SearchDiscoveryCatalog.topHubs.map { it.kind }.toSet()
        assertEquals(
            setOf(
                SearchDiscoveryCatalog.ExploreHubKind.MUSIC,
                SearchDiscoveryCatalog.ExploreHubKind.PODCASTS,
                SearchDiscoveryCatalog.ExploreHubKind.AUDIOBOOKS,
                SearchDiscoveryCatalog.ExploreHubKind.LIVE_SESSIONS
            ),
            hubKinds
        )
        assertEquals(3, SearchDiscoveryCatalog.hashtagDiscoveryItems.size)
        assertEquals(15, SearchDiscoveryCatalog.podcastHomeCategories.size)
        assertEquals(13, SearchDiscoveryCatalog.podcastSpotlightCategories.size)
        assertEquals(7, SearchDiscoveryCatalog.podcastCategoryGroups.size)
        assertEquals(16, SearchDiscoveryCatalog.audiobookCategories.size)
        assertEquals(4, SearchDiscoveryCatalog.featuredAudiobookPreviews.size)
        assertEquals(5, SearchDiscoveryCatalog.liveSessionPresets.size)
        assertTrue(SearchDiscoveryCatalog.podcastChartCountries.contains("Argentina"))
    }

    @Test
    fun audiobookQueryBuilderAvoidsDuplicatingKeyword() {
        assertEquals(emptyList<String>(), SearchDiscoveryCatalog.buildAudiobookSearchQueries("   "))
        assertEquals(
            listOf("audiolibro borges español", "audiolibro borges"),
            SearchDiscoveryCatalog.buildAudiobookSearchQueries("borges")
        )
        assertEquals(
            listOf("audiolibro el principito", "audiolibro el principito español"),
            SearchDiscoveryCatalog.buildAudiobookSearchQueries("audiolibro el principito")
        )
    }

    @Test
    fun liveSessionQueryBuilderPreservesExistingLiveTerms() {
        assertEquals(emptyList<String>(), SearchDiscoveryCatalog.buildLiveSessionSearchQueries(" "))
        assertEquals(
            listOf("soda stereo en vivo concierto", "soda stereo unplugged sesion"),
            SearchDiscoveryCatalog.buildLiveSessionSearchQueries("soda stereo")
        )
        assertEquals(
            listOf("charly garcia MTV Unplugged"),
            SearchDiscoveryCatalog.buildLiveSessionSearchQueries("charly garcia MTV Unplugged")
        )
    }

    @Test
    fun songQuickFilterMatchesAndroidThresholds() {
        val shortClean = SearchResult("1", "Tema Corto", "Artista", 180, "", "", "3:00", "", isExplicit = false)
        val longLive = SearchResult("2", "Tema (En Vivo)", "Banda", 320, "", "", "5:20", "", isExplicit = true)
        val acoustic = SearchResult("3", "Sesión Acústica", "Cantante", 210, "", "", "3:30", "", isExplicit = false)
        val songs = listOf(shortClean, longLive, acoustic)

        assertEquals(songs, SearchDiscoveryCatalog.filterSongsByQuickFilter(songs, SearchDiscoveryCatalog.SongQuickFilterKind.ALL))
        assertEquals(listOf(shortClean, acoustic), SearchDiscoveryCatalog.filterSongsByQuickFilter(songs, SearchDiscoveryCatalog.SongQuickFilterKind.SHORT))
        assertEquals(listOf(longLive), SearchDiscoveryCatalog.filterSongsByQuickFilter(songs, SearchDiscoveryCatalog.SongQuickFilterKind.EXTENDED))
        assertEquals(listOf(longLive, acoustic), SearchDiscoveryCatalog.filterSongsByQuickFilter(songs, SearchDiscoveryCatalog.SongQuickFilterKind.LIVE_REMIX))
        assertEquals(listOf(shortClean, acoustic), SearchDiscoveryCatalog.filterSongsByQuickFilter(songs, SearchDiscoveryCatalog.SongQuickFilterKind.CLEAN))
    }

    @Test
    fun filterMoodCategoriesRanksMatchesAndDeduplicates() {
        val sections = listOf(
            MoodGenreSection(
                "Estados",
                listOf(
                    MoodGenreCategory("Pop latino", "p1", 0xFFE8115BL, "b1"),
                    MoodGenreCategory("Rock nacional", "p2", 0xFF1E3264L, "b2"),
                    MoodGenreCategory("Pop", "p3", 0xFFE040FBL, "b3")
                )
            ),
            MoodGenreSection(
                "Géneros",
                listOf(
                    MoodGenreCategory("Pop latino", "p1", 0xFFE8115BL, "b1")
                )
            )
        )
        val filtered = SearchDiscoveryCatalog.filterMoodCategories(sections, "pop")
        assertEquals(setOf("Pop latino", "Pop"), filtered.map { it.title }.toSet())
        assertEquals(2, filtered.size)
        assertFalse(filtered.any { it.title == "Rock nacional" })
    }

    @Test
    fun parsePodcastChartJsonParsesEntriesAndMovement() {
        val raw = """
            [
              {"showName":"La Cruda","showPublisher":"Spotify Studios","showImageUrl":"https://img/1.jpg","chartRankMove":"UP","showUri":"uri:1"},
              {"showName":"La Fórmula","showPublisher":"Mili Hadad","showImageUrl":"https://img/2.jpg","chartRankMove":"DOWN","showUri":"uri:2"},
              {"showName":"Clank!","showPublisher":"Clank","showImageUrl":"https://img/3.jpg","chartRankMove":"UNCHANGED","showUri":"uri:3"}
            ]
        """.trimIndent()
        val parsed = SearchDiscoveryCatalog.parsePodcastChartJson(raw)
        assertEquals(3, parsed.size)
        assertEquals(SearchDiscoveryCatalog.PodcastRankMovement.UP, parsed[0].movement)
        assertEquals(SearchDiscoveryCatalog.PodcastRankMovement.DOWN, parsed[1].movement)
        assertEquals(SearchDiscoveryCatalog.PodcastRankMovement.UNCHANGED, parsed[2].movement)
        assertEquals("La Fórmula", parsed[1].title)
    }

    @Test
    fun resolveMoodAccentColorKeepsValidRawAndMapsKnownFallbacks() {
        assertEquals(0xFF123456L, SearchDiscoveryCatalog.resolveMoodAccentColor("Otro", 0xFF123456L))
        assertEquals(0xFFE040FBL, SearchDiscoveryCatalog.resolveMoodAccentColor("Pop", 0xFF2A2A2AL))
        assertEquals(0xFF8AB4F8L, SearchDiscoveryCatalog.resolveMoodAccentColor("Relajación", null))
    }
}
