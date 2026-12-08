package com.marco.nuvoxtube

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class TubeShortsFeedGeneratorTest {

    @Test
    fun mixesSubscriptionsAndDiscoveryCapsPerChannelAndAvoidsConsecutiveCreators() {
        val subsPerChannel = (1..8).map { ch ->
            (1..8).map { idx ->
                shortVideo(
                    id = "sub_${ch}_$idx",
                    title = "Novedad canal suscripto $ch episodio $idx",
                    channel = "SubChannel$ch",
                    channelUrl = "https://www.youtube.com/@sub$ch"
                )
            }
        }
        val discoveryPerQuery = (1..6).map { q ->
            (1..6).map { idx ->
                shortVideo(
                    id = "disc_${q}_$idx",
                    title = "Descubrimiento categoria $q clip $idx",
                    channel = "DiscCreator_${q}_$idx",
                    channelUrl = "https://www.youtube.com/@disc_${q}_$idx"
                )
            }
        }

        val batch = TubeShortsFeedGenerator.assembleMixedBatch(
            rawSubPerChannel = subsPerChannel,
            rawDiscoveryPerQuery = discoveryPerQuery,
            batchSize = 24,
            previousTailChannelKey = "https://www.youtube.com/@sub1",
            rng = Random(42L)
        )

        assertEquals(24, batch.size)

        val subCount = batch.count { it.id.startsWith("sub_") }
        val discCount = batch.count { it.id.startsWith("disc_") }
        assertTrue("Suscripciones esperadas ~40-50%, fue $subCount/24", subCount in 10..12)
        assertTrue("Descubrimiento esperado ~50-60%, fue $discCount/24", discCount in 12..14)

        // Ningún canal puede superar 2 Shorts en el lote
        val countsByChannel = batch.groupingBy(TubeShortsFeedGenerator::channelKey).eachCount()
        assertTrue(countsByChannel.values.all { it <= TubeShortsFeedGenerator.MAX_SHORTS_PER_CHANNEL_PER_BATCH })

        // El primer Short respeta el último creador del lote anterior al paginar
        assertNotEquals("https://www.youtube.com/@sub1", TubeShortsFeedGenerator.channelKey(batch.first()))

        // Nunca hay dos Shorts consecutivos del mismo creador
        for (i in 0 until batch.lastIndex) {
            assertNotEquals(
                "Creador consecutivo repetido en índices $i y ${i + 1}",
                TubeShortsFeedGenerator.channelKey(batch[i]),
                TubeShortsFeedGenerator.channelKey(batch[i + 1])
            )
        }
    }

    @Test
    fun excludesSeenIdsAndRotatesOrderAcrossSeeds() {
        val subs = (1..4).map { ch ->
            (1..6).map { idx ->
                shortVideo(
                    id = "s_${ch}_$idx",
                    title = "Short suscripto $ch numero $idx",
                    channel = "Canal$ch",
                    channelUrl = "https://www.youtube.com/@canal$ch"
                )
            }
        }
        val disc = (1..4).map { q ->
            (1..8).map { idx ->
                shortVideo(
                    id = "d_${q}_$idx",
                    title = "Short descubierto $q numero $idx",
                    channel = "Creador_${q}_$idx",
                    channelUrl = "https://www.youtube.com/@creador_${q}_$idx"
                )
            }
        }

        val firstBatch = TubeShortsFeedGenerator.assembleMixedBatch(
            rawSubPerChannel = subs,
            rawDiscoveryPerQuery = disc,
            batchSize = 16,
            rng = Random(1001L)
        )
        val seenIds = firstBatch.mapTo(HashSet()) { it.id }

        val secondBatch = TubeShortsFeedGenerator.assembleMixedBatch(
            rawSubPerChannel = subs,
            rawDiscoveryPerQuery = disc,
            batchSize = 16,
            excludedIds = seenIds,
            previousTailChannelKey = TubeShortsFeedGenerator.channelKey(firstBatch.last()),
            rng = Random(2002L)
        )

        assertTrue(secondBatch.isNotEmpty())
        assertTrue("El segundo lote no debe repetir ningún videoId visto", secondBatch.none { it.id in seenIds })
        assertNotEquals(
            TubeShortsFeedGenerator.channelKey(firstBatch.last()),
            TubeShortsFeedGenerator.channelKey(secondBatch.first())
        )
    }

    private fun shortVideo(
        id: String,
        title: String,
        channel: String,
        channelUrl: String
    ) = TubeVideo(
        id = id,
        title = title,
        channel = channel,
        thumbnail = "https://i.ytimg.com/vi/$id/hqdefault.jpg",
        durationSeconds = 35,
        channelUrl = channelUrl,
        isShortForm = true
    )
}
