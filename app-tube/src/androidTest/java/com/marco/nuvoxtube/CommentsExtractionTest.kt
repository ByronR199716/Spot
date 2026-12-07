package com.marco.nuvoxtube

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.marco.nuvox.data.OkHttpDownloaderImpl
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.localization.ContentCountry
import org.schabi.newpipe.extractor.localization.Localization

/**
 * Prueba de integración de los comentarios reales. Corre en el dispositivo
 * porque NewPipe descarga HTML de YouTube.
 */
@RunWith(AndroidJUnit4::class)
class CommentsExtractionTest {

    @Test
    fun fetchCommentsFromRealVideo() {
        if (NewPipe.getDownloader() == null) {
            NewPipe.init(
                OkHttpDownloaderImpl(OkHttpClient()),
                Localization("es", "AR"),
                ContentCountry("AR")
            )
        }

        val page = YouTubeCommentsApi.fetchComments("dQw4w9WgXcQ", limit = 5)
        println(
            "COMENTARIOS: size=${page.comments.size} total=${page.totalCount} " +
                "disabled=${page.disabled}"
        )
        page.comments.forEach { comment ->
            println(
                "COMENTARIO: ${comment.author} | ${comment.published} | " +
                    "likes=${comment.likes} | pinned=${comment.pinned} | " +
                    "hearted=${comment.heartedByUploader} | ${comment.text.take(80)}"
            )
        }

        assertTrue("YouTube no devolvió comentarios", page.comments.isNotEmpty())
        assertTrue(
            "El HTML no se convirtió a texto plano",
            page.comments.none { it.text.contains("<") }
        )
        assertTrue(
            "Los comentarios llegaron vacíos",
            page.comments.all { it.text.isNotBlank() }
        )

        val more = YouTubeCommentsApi.fetchMoreComments("dQw4w9WgXcQ")
        assertTrue("No llegó la segunda página de comentarios", more != null)
        assertTrue("La segunda página vino vacía", more!!.comments.isNotEmpty())
        assertTrue(
            "La segunda página repite comentarios de la primera",
            more.comments.none { fresh -> page.comments.any { it.id == fresh.id } }
        )
    }

    @Test
    fun shortsAreRealShortFormVideos() = runBlocking {
        if (NewPipe.getDownloader() == null) {
            NewPipe.init(
                OkHttpDownloaderImpl(OkHttpClient()),
                Localization("es", "AR"),
                ContentCountry("AR")
            )
        }

        val shorts = YouTubeSearchApi.searchShorts(limit = 12)
        println("SHORTS: ${shorts.size}")
        shorts.forEach { println("SHORT: ${it.title} | ${it.channel} | ${it.durationText}") }
        assertTrue("Muy pocos Shorts (${shorts.size})", shorts.size >= 5)
        assertTrue(
            "Hay Shorts duplicados",
            shorts.map { it.id }.distinct().size == shorts.size
        )
    }

    @Test
    fun channelVideosFromRealChannel() {
        if (NewPipe.getDownloader() == null) {
            NewPipe.init(
                OkHttpDownloaderImpl(OkHttpClient()),
                Localization("es", "AR"),
                ContentCountry("AR")
            )
        }

        val sample = YouTubeSearchApi.searchVideos("noticias", limit = 5)
            .firstOrNull { it.channelUrl.isNotBlank() }
        assertTrue("La búsqueda no devolvió canales", sample != null)

        val videos = YouTubeSearchApi.channelVideos(sample!!.channelUrl, limit = 5)
        println("CANAL ${sample.channel}: ${videos.size} videos")
        videos.forEach { println("CANAL VIDEO: ${it.title}") }
        assertTrue("El canal no devolvió videos", videos.isNotEmpty())
    }
}
