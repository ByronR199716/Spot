package com.marco.nuvoxtube

import com.marco.nuvox.util.PlatformLog as Log
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.Page
import org.schabi.newpipe.extractor.comments.CommentsExtractor
import org.schabi.newpipe.extractor.comments.CommentsInfo
import org.schabi.newpipe.extractor.comments.CommentsInfoItem

/** Un comentario ya listo para dibujar en Compose. */
data class TubeComment(
    val id: String,
    val author: String,
    val avatar: String,
    val text: String,
    val published: String,
    val likes: String,
    val pinned: Boolean,
    val heartedByUploader: Boolean,
    val replyCount: Int
)

/**
 * Resultado de pedir los comentarios de un video.
 *
 * [disabled] se usa cuando el dueño del video cerró los comentarios; en ese
 * caso no es un error, simplemente no hay nada para mostrar.
 */
data class TubeCommentsPage(
    val comments: List<TubeComment>,
    val totalCount: Int,
    val disabled: Boolean,
    val hasMore: Boolean = false
)

/**
 * Comentarios reales de YouTube a través de NewPipeExtractor.
 *
 * Es bloqueante: hay que llamarlo desde `Dispatchers.IO`.
 */
object YouTubeCommentsApi {

    private const val TAG = "NuvoxTubeComments"
    private const val WATCH_BASE = "https://www.youtube.com/watch?v="

    private val service
        get() = NewPipe.getService(0)

    /**
     * Caché en memoria: al volver al encabezado del video (o al rotar) no se
     * vuelve a pedir todo a YouTube.
     */
    private val cache = object : LinkedHashMap<String, TubeCommentsPage>(8, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, TubeCommentsPage>?) =
            size > 8
    }

    /** Página siguiente de cada video, para el botón "Ver más comentarios". */
    private val nextPages = object : LinkedHashMap<String, Page>(8, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Page>?) = size > 8
    }

    /** Páginas de respuestas por comentario (`videoId:commentId`). */
    private val replyPages = object : LinkedHashMap<String, Page>(128, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Page>?) = size > 128
    }

    /** Caché en memoria de respuestas ya cargadas. */
    private val repliesCache = object : LinkedHashMap<String, List<TubeComment>>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, List<TubeComment>>?) = size > 64
    }

    fun fetchComments(videoId: String, limit: Int = 20): TubeCommentsPage {
        synchronized(cache) { cache[videoId] }?.let { return it }

        val page = fetchCommentsFromNetwork(videoId, limit)
        synchronized(cache) { cache[videoId] = page }
        return page
    }

    /**
     * Pide la siguiente página de comentarios. Devuelve `null` si ya no hay
     * más o si YouTube falló; la UI simplemente deja de mostrar el botón.
     */
    fun fetchMoreComments(videoId: String, limit: Int = 20): TubeCommentsPage? {
        val next = synchronized(nextPages) { nextPages[videoId] } ?: return null

        val more = runCatching {
            CommentsInfo.getMoreItems(service, WATCH_BASE + videoId, next)
        }.onFailure {
            Log.w(TAG, "No se pudo traer la página siguiente de $videoId", it)
        }.getOrNull() ?: return null

        synchronized(nextPages) {
            val following = more.nextPage
            if (following != null) nextPages[videoId] = following else nextPages.remove(videoId)
        }

        val fresh = more.items
            .asSequence()
            .mapNotNull { it.toTubeComment(videoId) }
            .take(limit)
            .toList()

        val merged = synchronized(cache) {
            val existing = cache[videoId]
            if (existing != null) {
                val all = (existing.comments + fresh).distinctBy { it.id }
                val updated = existing.copy(
                    comments = all,
                    hasMore = more.nextPage != null
                )
                cache[videoId] = updated
                updated
            } else null
        }

        return merged?.let { TubeCommentsPage(fresh, it.totalCount, disabled = false, hasMore = it.hasMore) }
            ?: TubeCommentsPage(fresh, totalCount = -1, disabled = false, hasMore = more.nextPage != null)
    }

    private fun fetchCommentsFromNetwork(videoId: String, limit: Int): TubeCommentsPage {
        val extractor: CommentsExtractor =
            service.getCommentsExtractor(WATCH_BASE + videoId)
        extractor.fetchPage()

        val disabled = runCatching { extractor.isCommentsDisabled }.getOrDefault(false)
        if (disabled) {
            synchronized(nextPages) { nextPages.remove(videoId) }
            return TubeCommentsPage(
                comments = emptyList(),
                totalCount = 0,
                disabled = true,
                hasMore = false
            )
        }

        val totalCount = runCatching { extractor.commentsCount }.getOrDefault(-1)

        val comments = extractor.initialPage.items
            .asSequence()
            .mapNotNull { it.toTubeComment(videoId) }
            .take(limit)
            .toList()

        val nextPage = extractor.initialPage.nextPage
        synchronized(nextPages) {
            if (nextPage != null) nextPages[videoId] = nextPage else nextPages.remove(videoId)
        }

        Log.d(
            TAG,
            "Comentarios de $videoId: ${comments.size} (total=$totalCount, " +
                "cerrados=$disabled, más=${nextPage != null})"
        )
        return TubeCommentsPage(
            comments = comments,
            totalCount = totalCount,
            disabled = false,
            hasMore = nextPage != null
        )
    }

    /**
     * Carga las respuestas de un comentario cuando YouTube entregó una página de respuestas.
     */
    fun fetchReplies(videoId: String, commentId: String, limit: Int = 20): List<TubeComment> {
        val key = "$videoId:$commentId"
        synchronized(repliesCache) { repliesCache[key] }?.let { return it }
        val page = synchronized(replyPages) { replyPages[key] } ?: return emptyList()

        val more = runCatching {
            CommentsInfo.getMoreItems(service, WATCH_BASE + videoId, page)
        }.onFailure {
            Log.w(TAG, "No se pudieron traer las respuestas de $commentId", it)
        }.getOrNull() ?: return emptyList()

        val loaded = more.items
            .asSequence()
            .mapNotNull { it.toTubeComment(videoId) }
            .take(limit)
            .toList()
        synchronized(repliesCache) { repliesCache[key] = loaded }
        return loaded
    }

    private fun CommentsInfoItem.toTubeComment(videoId: String): TubeComment? {
        val author = runCatching { uploaderName }.getOrNull()?.trim().orEmpty()
            .ifBlank { "Usuario de YouTube" }

        val body = runCatching { commentText }.getOrNull()
            ?.let { htmlToPlainText(it.content.orEmpty()) }
            ?.trim()
            .orEmpty()
        if (body.isBlank()) return null

        val avatar = runCatching {
            uploaderAvatars.maxByOrNull { it.height }?.url
        }.getOrNull().orEmpty()

        val dateText = runCatching { uploadDate }.getOrNull()
        val published = YouTubeSearchApi.relativeSpanishDate(dateText)
            ?: runCatching { textualUploadDate }.getOrNull()?.trim().orEmpty()

        val likesText = runCatching { textualLikeCount }.getOrNull()?.trim().orEmpty()
            .ifBlank {
                val count = runCatching { likeCount }.getOrDefault(0)
                if (count > 0) formatLikes(count) else ""
            }

        val id = runCatching { commentId }.getOrNull().orEmpty()
            .ifBlank { author + body.hashCode() }
        val repliesPage = runCatching { replies }.getOrNull()
        if (repliesPage != null) {
            synchronized(replyPages) { replyPages["$videoId:$id"] = repliesPage }
        }

        return TubeComment(
            id = id,
            author = author,
            avatar = avatar,
            text = body,
            published = published,
            likes = likesText,
            pinned = runCatching { isPinned }.getOrDefault(false),
            heartedByUploader = runCatching { isHeartedByUploader }.getOrDefault(false),
            replyCount = runCatching { replyCount }.getOrDefault(0)
        )
    }

    private fun formatLikes(count: Int): String = when {
        count >= 1_000_000 -> "${compact(count / 1_000_000.0)} M"
        count >= 1_000 -> "${compact(count / 1_000.0)} mil"
        else -> count.toString()
    }

    private fun compact(value: Double): String =
        if (value >= 10 || value % 1.0 == 0.0) "%.0f".format(value) else "%.1f".format(value)

    /**
     * El comentario llega como HTML de NewPipe (`<a>`, `<br>`, emojis como
     * `<img alt="…">`). Compose dibuja texto plano, así que se convierte sin
     * perder los saltos de línea ni el texto de los enlaces.
     */
    internal fun htmlToPlainText(html: String): String {
        if (html.isBlank()) return ""
        var text = html
        text = text.replace(Regex("""<br\s*/?>""", RegexOption.IGNORE_CASE), "\n")
        text = text.replace(
            Regex("""<img[^>]*alt="([^"]*)"[^>]*>""", RegexOption.IGNORE_CASE),
            "$1"
        )
        text = text.replace(Regex("""</(?:p|div)>""", RegexOption.IGNORE_CASE), "\n")
        text = text.replace(Regex("""<[^>]+>"""), "")
        text = text
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&apos;", "'")
            .replace("&nbsp;", " ")
        return text.trim()
    }
}
