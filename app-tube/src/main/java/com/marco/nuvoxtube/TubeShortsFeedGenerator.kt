package com.marco.nuvoxtube

import android.content.Context
import com.marco.nuvox.data.OkHttpDownloaderImpl
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.schabi.newpipe.extractor.NewPipe
import java.util.Locale
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.roundToInt
import kotlin.random.Random

/**
 * Generador variado de lotes para `FeedMode.SHORTS`:
 *
 * - Mezcla ~45% suscripciones (rotando todos los canales suscriptos en mazos barajados)
 *   + ~55% descubrimiento (intereses recientes de historial/Me gusta, categorías variadas
 *   y tendencias rotativas en español/general).
 * - Limita a máximo 1–2 Shorts por canal por lote.
 * - Intercala con round-robin ponderado evitando creadores consecutivos (incluso entre lotes
 *   al paginar mediante [previousTailChannelKey]).
 * - Registra los `videoId` ya mostrados en memoria y en sesión para evitar repeticiones al
 *   refrescar o cargar más lotes, rotando la semilla en cada carga.
 */
internal class TubeShortsFeedGenerator(context: Context) {

    private val sessionPrefs = context.applicationContext
        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val lock = Any()
    private val seenIds = LinkedHashSet<String>()
    private val subscriptionDeck = ArrayDeque<String>()
    private val categoryDeck = ArrayDeque<String>()
    private val trendingDeck = ArrayDeque<String>()
    private val interestDeck = ArrayDeque<String>()

    private val rotationCounter = AtomicLong(0L)

    init {
        val initialCounter = sessionPrefs.getLong(KEY_ROTATION_COUNTER, 0L)
        val seedBase = initialCounter + (System.currentTimeMillis() and 0xFFFFL)
        rotationCounter.set(seedBase)

        val rawSeen = sessionPrefs.getString(KEY_SEEN_IDS, null).orEmpty()
        if (rawSeen.isNotBlank()) {
            synchronized(lock) {
                rawSeen.split(',')
                    .map { it.trim() }
                    .filter { it.isNotEmpty() }
                    .takeLast(MAX_PERSISTED_SEEN_IDS)
                    .forEach { seenIds.add(it) }
            }
        }
    }

    fun invalidateSubscriptionDeck() {
        synchronized(lock) {
            subscriptionDeck.clear()
        }
    }

    fun markSeen(videoId: String) {
        val clean = videoId.trim()
        if (clean.isEmpty()) return
        val shouldPersist: Boolean
        synchronized(lock) {
            seenIds.remove(clean)
            seenIds.add(clean)
            trimSeenLocked(MAX_MEMORY_SEEN_IDS)
            shouldPersist = seenIds.size % 6 == 0
        }
        if (shouldPersist) persistSessionSnapshotAsync()
    }

    private fun markBatchServed(videos: List<TubeVideo>, stepSeed: Long) {
        if (videos.isEmpty()) return
        val snapshotIds: List<String>
        synchronized(lock) {
            for (video in videos) {
                val id = video.id.trim()
                if (id.isNotEmpty()) {
                    seenIds.remove(id)
                    seenIds.add(id)
                }
            }
            trimSeenLocked(MAX_MEMORY_SEEN_IDS)
            snapshotIds = seenIds.toList().takeLast(MAX_PERSISTED_SEEN_IDS)
        }
        sessionPrefs.edit()
            .putString(KEY_SEEN_IDS, snapshotIds.joinToString(","))
            .putLong(KEY_ROTATION_COUNTER, stepSeed)
            .apply()
    }

    private fun persistSessionSnapshotAsync() {
        val snapshotIds: List<String>
        val counter = rotationCounter.get()
        synchronized(lock) {
            snapshotIds = seenIds.toList().takeLast(MAX_PERSISTED_SEEN_IDS)
        }
        sessionPrefs.edit()
            .putString(KEY_SEEN_IDS, snapshotIds.joinToString(","))
            .putLong(KEY_ROTATION_COUNTER, counter)
            .apply()
    }

    private fun trimSeenLocked(maxSize: Int) {
        val iterator = seenIds.iterator()
        while (seenIds.size > maxSize && iterator.hasNext()) {
            iterator.next()
            iterator.remove()
        }
    }

    suspend fun loadBatch(
        query: String = "",
        batchSize: Int = DEFAULT_BATCH_SIZE,
        subscriptions: List<TubeSubscription>,
        history: List<TubeVideo>,
        liked: List<TubeVideo>,
        watchLater: List<TubeVideo>,
        excludeIds: Set<String> = emptySet(),
        excludeTitles: Set<String> = emptySet(),
        previousTailChannelKey: String? = null
    ): List<TubeVideo> = withContext(Dispatchers.IO) {
        val step = rotationCounter.incrementAndGet()
        val seed = mixSeed(step xor System.nanoTime())
        val rng = Random(seed)

        val seenSnapshot: List<String> = synchronized(lock) { seenIds.toList() }
        val strictExcluded = HashSet<String>(seenSnapshot.size + excludeIds.size).apply {
            addAll(seenSnapshot)
            addAll(excludeIds)
        }

        val cleanQuery = query.trim()
        if (cleanQuery.isNotEmpty()) {
            val searched = buildQueryShortsBatch(
                query = cleanQuery,
                batchSize = batchSize,
                rng = rng,
                strictExcluded = strictExcluded,
                hardExcluded = excludeIds,
                recentSeenTail = seenSnapshot.takeLast(RECENT_SEEN_PROTECT_COUNT).toSet(),
                excludeTitles = excludeTitles,
                previousTailChannelKey = previousTailChannelKey
            )
            markBatchServed(searched, step)
            return@withContext searched
        }

        val sampledSubscriptions = drawSubscriptionsForBatch(
            subscriptions = subscriptions,
            count = SAMPLED_SUBSCRIPTIONS_PER_BATCH,
            rng = rng
        )
        val sampledSubKeys = sampledSubscriptions.mapTo(HashSet()) { subscriptionKey(it) }

        val discoveryQueries = buildDiscoveryQueriesForBatch(
            history = history,
            liked = liked,
            watchLater = watchLater,
            sampledSubKeys = sampledSubKeys,
            step = step,
            rng = rng
        )

        val rawSubPerChannel: List<List<TubeVideo>>
        val rawDiscoveryPerQuery: List<List<TubeVideo>>

        coroutineScope {
            val subDeferred = async {
                fetchSubscriptionCandidates(sampledSubscriptions, rng)
            }
            val discDeferred = async {
                fetchDiscoveryCandidates(discoveryQueries, step, rng)
            }
            rawSubPerChannel = subDeferred.await()
            rawDiscoveryPerQuery = discDeferred.await()
        }

        var batch = assembleMixedBatch(
            rawSubPerChannel = rawSubPerChannel,
            rawDiscoveryPerQuery = rawDiscoveryPerQuery,
            batchSize = batchSize,
            excludedIds = strictExcluded,
            excludedTitles = excludeTitles,
            previousTailChannelKey = previousTailChannelKey,
            rng = rng
        )

        // Si el usuario ya vio casi todo el catálogo reciente y el filtro estricto dejó muy pocos Shorts,
        // relajamos los vistos más antiguos conservando bloqueados los ítems actuales en pantalla y los últimos vistos.
        if (batch.size < MIN_ACCEPTABLE_BATCH && seenSnapshot.isNotEmpty()) {
            synchronized(lock) {
                trimSeenLocked(RECENT_SEEN_PROTECT_COUNT)
            }
            val relaxedExcluded = HashSet<String>(excludeIds.size + RECENT_SEEN_PROTECT_COUNT).apply {
                addAll(excludeIds)
                addAll(seenSnapshot.takeLast(RECENT_SEEN_PROTECT_COUNT))
            }
            batch = assembleMixedBatch(
                rawSubPerChannel = rawSubPerChannel,
                rawDiscoveryPerQuery = rawDiscoveryPerQuery,
                batchSize = batchSize,
                excludedIds = relaxedExcluded,
                excludedTitles = excludeTitles,
                previousTailChannelKey = previousTailChannelKey,
                rng = Random(seed xor 0x5A5A5A5AL)
            )
        }

        // Respaldo adicional si todas las búsquedas rápidas devolvieron vacío por red inestable.
        if (batch.isEmpty()) {
            val fallbackRaw = timedShortsCall("shorts/fallback", 3_000L) {
                // searchShorts es suspend; aquí buscamos con searchVideos + filtro short-form
                YouTubeSearchApi.searchVideos("shorts virales #shorts", includeShorts = true, limit = 24)
            }.orEmpty().mapNotNull(::asShortCandidate)
            val relaxedExcluded = HashSet<String>(excludeIds).apply {
                addAll(seenSnapshot.takeLast(20))
            }
            batch = assembleMixedBatch(
                rawSubPerChannel = emptyList(),
                rawDiscoveryPerQuery = listOf(fallbackRaw),
                batchSize = batchSize,
                excludedIds = relaxedExcluded,
                excludedTitles = excludeTitles,
                previousTailChannelKey = previousTailChannelKey,
                rng = rng
            )
        }

        markBatchServed(batch, step)
        batch
    }

    private suspend fun buildQueryShortsBatch(
        query: String,
        batchSize: Int,
        rng: Random,
        strictExcluded: Set<String>,
        hardExcluded: Set<String>,
        recentSeenTail: Set<String>,
        excludeTitles: Set<String>,
        previousTailChannelKey: String?
    ): List<TubeVideo> = coroutineScope {
        val variants = listOf(
            "$query #shorts",
            "$query shorts"
        ).distinct()

        val searchJobs = variants.map { q ->
            async {
                timedShortsCall("shorts/query $q") {
                    YouTubeSearchApi.searchVideos(q, includeShorts = true, limit = 20)
                }.orEmpty().mapNotNull(::asShortCandidate)
            }
        }
        val directJob = async {
            withTimeoutOrNull(2_500L) {
                runCatching {
                    YouTubeSearchApi.searchShorts(query = query, limit = 16, subscriptions = emptyList())
                }.onFailure { if (it is CancellationException) throw it }.getOrDefault(emptyList())
            }.orEmpty().map { it.copy(isShortForm = true) }
        }

        val perQuery = searchJobs.awaitAll() + listOf(directJob.await())
        var batch = assembleMixedBatch(
            rawSubPerChannel = emptyList(),
            rawDiscoveryPerQuery = perQuery,
            batchSize = batchSize,
            excludedIds = strictExcluded,
            excludedTitles = excludeTitles,
            previousTailChannelKey = previousTailChannelKey,
            rng = rng
        )
        if (batch.size < MIN_ACCEPTABLE_BATCH) {
            batch = assembleMixedBatch(
                rawSubPerChannel = emptyList(),
                rawDiscoveryPerQuery = perQuery,
                batchSize = batchSize,
                excludedIds = hardExcluded + recentSeenTail,
                excludedTitles = excludeTitles,
                previousTailChannelKey = previousTailChannelKey,
                rng = rng
            )
        }
        batch
    }

    private fun drawSubscriptionsForBatch(
        subscriptions: List<TubeSubscription>,
        count: Int,
        rng: Random
    ): List<TubeSubscription> {
        if (subscriptions.isEmpty() || count <= 0) return emptyList()
        val byKey = LinkedHashMap<String, TubeSubscription>()
        for (sub in subscriptions) {
            val key = subscriptionKey(sub)
            if (key.isNotBlank()) byKey.putIfAbsent(key, sub)
        }
        if (byKey.isEmpty()) return emptyList()
        val targetCount = minOf(count, byKey.size)

        val selectedKeys = ArrayList<String>(targetCount)
        synchronized(lock) {
            subscriptionDeck.removeAll { it !in byKey }
            while (selectedKeys.size < targetCount) {
                if (subscriptionDeck.isEmpty()) {
                    val refill = byKey.keys
                        .filter { it !in selectedKeys }
                        .ifEmpty { byKey.keys.toList() }
                        .shuffled(rng)
                    subscriptionDeck.addAll(refill)
                }
                val next = subscriptionDeck.removeFirstOrNull() ?: break
                if (next in byKey && next !in selectedKeys) {
                    selectedKeys.add(next)
                }
            }
        }
        return selectedKeys.mapNotNull { byKey[it] }.shuffled(rng)
    }

    private fun buildDiscoveryQueriesForBatch(
        history: List<TubeVideo>,
        liked: List<TubeVideo>,
        watchLater: List<TubeVideo>,
        sampledSubKeys: Set<String>,
        step: Long,
        rng: Random
    ): List<String> {
        val queries = LinkedHashSet<String>()

        // 1. Semillas por intereses recientes (historial, Me gusta y Ver más tarde).
        val interestCandidates = extractInterestQueries(
            history = history,
            liked = liked,
            watchLater = watchLater,
            sampledSubKeys = sampledSubKeys,
            rng = rng
        )
        drawFromDeck(
            deck = interestDeck,
            pool = interestCandidates,
            count = 2,
            rng = rng
        ).forEach { queries.add(it) }

        // 2. Categorías variadas en español/general (mazo rotativo sin repetición prematura).
        drawFromDeck(
            deck = categoryDeck,
            pool = SHORTS_CATEGORY_POOL,
            count = 3,
            rng = rng
        ).forEach { queries.add(it) }

        // 3. Tendencias rotativas en español y regional/general.
        val countryName = runCatching {
            val locale = NewPipe.getPreferredLocalization()
            val countryCode = NewPipe.getPreferredContentCountry().countryCode
            Locale.forLanguageTag("und-$countryCode")
                .getDisplayCountry(Locale.forLanguageTag(locale.localizationCode))
                .trim()
        }.getOrDefault("")

        val trendingPool = buildList {
            addAll(SHORTS_TRENDING_POOL)
            if (countryName.isNotBlank()) {
                add("shorts virales $countryName #shorts")
                add("tendencias $countryName #shorts")
            }
        }
        val trendingCount = if (queries.size <= 3) 2 else 1
        drawFromDeck(
            deck = trendingDeck,
            pool = trendingPool,
            count = trendingCount,
            rng = rng
        ).forEach { queries.add(it) }

        // Pequeña variación adicional si faltan consultas para cubrir el lote.
        if (queries.size < 6) {
            drawFromDeck(
                deck = categoryDeck,
                pool = SHORTS_CATEGORY_POOL,
                count = 6 - queries.size,
                rng = rng
            ).forEach { queries.add(it) }
        }

        // Rotamos el orden de las consultas según la semilla actual.
        return queries.toList().shuffled(Random(rng.nextLong() xor step))
    }

    private fun extractInterestQueries(
        history: List<TubeVideo>,
        liked: List<TubeVideo>,
        watchLater: List<TubeVideo>,
        sampledSubKeys: Set<String>,
        rng: Random
    ): List<String> {
        val recentVideos = (history.take(20) + liked.take(20) + watchLater.take(10))
            .distinctBy { it.id }
        if (recentVideos.isEmpty()) return emptyList()

        val channelQueries = recentVideos
            .filter { channelKey(it) !in sampledSubKeys }
            .map { it.channel.trim() }
            .filter { it.length in 3..36 && !it.equals("YouTube", ignoreCase = true) }
            .distinctBy { it.lowercase() }
            .shuffled(rng)
            .take(8)
            .map { "$it #shorts" }

        val titleKeywordQueries = recentVideos
            .shuffled(rng)
            .mapNotNull { extractTopicKeywords(it.title) }
            .distinctBy { it.lowercase() }
            .take(8)
            .map { "$it #shorts" }

        return (channelQueries + titleKeywordQueries).distinct()
    }

    private fun extractTopicKeywords(title: String): String? {
        val words = title
            .lowercase()
            .replace(Regex("""#[a-z0-9_áéíóúüñ]+"""), " ")
            .replace(Regex("""[^a-záéíóúüñ0-9\s]"""), " ")
            .split(Regex("""\s+"""))
            .map { it.trim() }
            .filter { word ->
                word.length >= 4 &&
                    word !in STOP_WORDS &&
                    !word.all(Char::isDigit)
            }
            .distinct()
        if (words.size < 2) return null
        return words.take(3).joinToString(" ")
    }

    private fun drawFromDeck(
        deck: ArrayDeque<String>,
        pool: List<String>,
        count: Int,
        rng: Random
    ): List<String> {
        if (pool.isEmpty() || count <= 0) return emptyList()
        val uniquePool = pool.distinct()
        val target = minOf(count, uniquePool.size)
        val drawn = ArrayList<String>(target)
        val poolSet = uniquePool.toSet()

        synchronized(lock) {
            deck.removeAll { it !in poolSet }
            while (drawn.size < target) {
                if (deck.isEmpty()) {
                    val refill = uniquePool
                        .filter { it !in drawn }
                        .ifEmpty { uniquePool }
                        .shuffled(rng)
                    deck.addAll(refill)
                }
                val item = deck.removeFirstOrNull() ?: break
                if (item in poolSet && item !in drawn) {
                    drawn.add(item)
                }
            }
        }
        return drawn
    }

    private suspend fun fetchSubscriptionCandidates(
        sampledSubscriptions: List<TubeSubscription>,
        rng: Random
    ): List<List<TubeVideo>> = coroutineScope {
        if (sampledSubscriptions.isEmpty()) return@coroutineScope emptyList()
        val collected = ArrayList<List<TubeVideo>>(sampledSubscriptions.size)
        for (chunk in sampledSubscriptions.chunked(SUBSCRIPTION_FETCH_CONCURRENCY)) {
            val chunkResults = chunk.map { sub ->
                async {
                    val raw = if (sub.channelUrl.isNotBlank()) {
                        timedShortsCall("shorts/sub ${sub.channel}") {
                            YouTubeSearchApi.channelShorts(sub.channelUrl, limit = 10)
                        }.orEmpty()
                    } else {
                        timedShortsCall("shorts/sub-query ${sub.channel}") {
                            YouTubeSearchApi.searchVideos("${sub.channel} #shorts", includeShorts = true, limit = 12)
                        }.orEmpty()
                            .filter(sub::matches)
                            .mapNotNull(::asShortCandidate)
                    }
                    val enriched = raw.map { video ->
                        video.copy(
                            channelUrl = video.channelUrl.ifBlank { sub.channelUrl },
                            channelAvatar = video.channelAvatar.ifBlank { sub.avatar },
                            isShortForm = true
                        )
                    }
                    weightedOrderChannelShorts(enriched, rng)
                }
            }.awaitAll()
            collected.addAll(chunkResults)
        }
        collected
    }

    private suspend fun fetchDiscoveryCandidates(
        queries: List<String>,
        step: Long,
        rng: Random
    ): List<List<TubeVideo>> = coroutineScope {
        val jobs = queries.map { q ->
            async {
                val results = timedShortsCall("shorts/disc $q") {
                    YouTubeSearchApi.searchVideos(q, includeShorts = true, limit = 18)
                }.orEmpty()
                val validShorts = results.mapNotNull(::asShortCandidate)
                // Prioriza Shorts explícitos (/shorts/) pero rota el orden en cada carga
                val explicit = validShorts.filter { it.durationSeconds in 0..75 }.shuffled(rng)
                val longer = validShorts.filter { it.durationSeconds > 75 }.shuffled(rng)
                explicit + longer
            }
        }.toMutableList()

        // En rotaciones alternas sumamos también el descubridor regional de Shorts de YouTubeSearchApi
        if (step % 2L == 1L) {
            jobs += async {
                withTimeoutOrNull(2_200L) {
                    runCatching {
                        YouTubeSearchApi.searchShorts(query = "", limit = 10, subscriptions = emptyList())
                    }.onFailure { if (it is CancellationException) throw it }.getOrDefault(emptyList())
                }.orEmpty().map { it.copy(isShortForm = true) }.shuffled(rng)
            }
        }

        jobs.awaitAll()
    }

    /**
     * Ordena los Shorts de un canal favoreciendo los más recientes pero con variación aleatoria,
     * para que nunca salgan siempre exactamente en orden estático 0, 1, 2...
     */
    private fun weightedOrderChannelShorts(videos: List<TubeVideo>, rng: Random): List<TubeVideo> {
        if (videos.size <= 1) return videos
        return videos.take(10)
            .mapIndexed { idx, video ->
                // Peso decreciente suave por frescura + jitter aleatorio amplio
                val freshnessScore = (10 - idx) * 0.55 + rng.nextDouble(0.0, 4.2)
                video to freshnessScore
            }
            .sortedByDescending { it.second }
            .map { it.first }
    }

    private fun asShortCandidate(video: TubeVideo): TubeVideo? {
        val isShort = video.isShortForm || (video.durationSeconds in 1..MAX_SHORT_DURATION_SECONDS)
        if (!isShort) return null
        return if (video.isShortForm) video else video.copy(isShortForm = true)
    }

    private suspend fun <T> timedShortsCall(
        label: String,
        timeoutMs: Long = SOURCE_TIMEOUT_MS,
        block: () -> T
    ): T? = withTimeoutOrNull(timeoutMs) {
        try {
            OkHttpDownloaderImpl.cancellableExtraction(block)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            YouTubeSearchApi.logError(label, e)
            null
        }
    }

    private data class TaggedCandidate(
        val video: TubeVideo,
        val creatorKey: String,
        val fromSubscription: Boolean
    )

    companion object {
        private const val PREFS_NAME = "nuvox_tube_shorts_session"
        private const val KEY_SEEN_IDS = "seen_short_ids_v1"
        private const val KEY_ROTATION_COUNTER = "shorts_rotation_counter_v1"

        internal const val DEFAULT_BATCH_SIZE = 24
        private const val MIN_ACCEPTABLE_BATCH = 8
        internal const val MAX_SHORTS_PER_CHANNEL_PER_BATCH = 2
        private const val SAMPLED_SUBSCRIPTIONS_PER_BATCH = 9
        private const val SUBSCRIPTION_FETCH_CONCURRENCY = 4
        private const val SUBSCRIPTION_TARGET_RATIO = 0.45
        private const val MAX_SHORT_DURATION_SECONDS = 85
        private const val SOURCE_TIMEOUT_MS = 2_400L

        private const val MAX_MEMORY_SEEN_IDS = 500
        private const val MAX_PERSISTED_SEEN_IDS = 240
        private const val RECENT_SEEN_PROTECT_COUNT = 36

        internal fun channelKey(video: TubeVideo): String =
            video.channelUrl.trim().trimEnd('/').lowercase()
                .ifBlank { video.channel.trim().lowercase() }
                .ifBlank { video.id }

        /**
         * Construye el lote final mezclando:
         * - ~45% suscripciones (entre 40% y 50% cuando hay candidatos disponibles)
         * - ~55% descubrimiento (entre 50% y 60%, o completando el lote si hay pocas suscripciones)
         * - Máximo [MAX_SHORTS_PER_CHANNEL_PER_BATCH] (2) Shorts por canal en todo el lote
         * - Intercalado round-robin ponderado sin dos Shorts seguidos del mismo creador.
         */
        internal fun assembleMixedBatch(
            rawSubPerChannel: List<List<TubeVideo>>,
            rawDiscoveryPerQuery: List<List<TubeVideo>>,
            batchSize: Int = DEFAULT_BATCH_SIZE,
            excludedIds: Set<String> = emptySet(),
            excludedTitles: Set<String> = emptySet(),
            previousTailChannelKey: String? = null,
            rng: Random = Random.Default
        ): List<TubeVideo> {
            if (batchSize <= 0) return emptyList()

            val usedIds = HashSet<String>(excludedIds)
            val usedTitles = HashSet<String>(excludedTitles)
            val perChannelCount = HashMap<String, Int>()

            fun canAccept(video: TubeVideo): Boolean {
                if (video.id.isBlank() || video.id in usedIds) return false
                val normTitle = YouTubeSearchApi.normalizedTitle(video.title)
                if (normTitle.length >= 6 && normTitle in usedTitles) return false
                val chKey = channelKey(video)
                if ((perChannelCount[chKey] ?: 0) >= MAX_SHORTS_PER_CHANNEL_PER_BATCH) return false
                return true
            }

            fun accept(video: TubeVideo) {
                usedIds.add(video.id)
                val normTitle = YouTubeSearchApi.normalizedTitle(video.title)
                if (normTitle.length >= 6) usedTitles.add(normTitle)
                val chKey = channelKey(video)
                perChannelCount[chKey] = (perChannelCount[chKey] ?: 0) + 1
            }

            val targetSubs = (batchSize * SUBSCRIPTION_TARGET_RATIO).roundToInt().coerceIn(0, batchSize)
            val targetDiscovery = batchSize - targetSubs

            val subQueues = rawSubPerChannel
                .filter { it.isNotEmpty() }
                .shuffled(rng)
                .map { ArrayDeque(it) }

            val discQueues = rawDiscoveryPerQuery
                .filter { it.isNotEmpty() }
                .shuffled(rng)
                .map { ArrayDeque(it) }

            val selectedSubs = ArrayList<TubeVideo>(targetSubs)
            val selectedDiscovery = ArrayList<TubeVideo>(batchSize)

            var subProgress = true
            while (selectedSubs.size < targetSubs && subProgress) {
                subProgress = false
                for (queue in subQueues) {
                    if (selectedSubs.size >= targetSubs) break
                    while (queue.isNotEmpty()) {
                        val candidate = queue.removeFirst()
                        if (canAccept(candidate)) {
                            accept(candidate)
                            selectedSubs.add(candidate)
                            subProgress = true
                            break
                        }
                    }
                }
            }

            val desiredDiscovery = targetDiscovery + (targetSubs - selectedSubs.size)
            var discProgress = true
            while (selectedDiscovery.size < desiredDiscovery && discProgress) {
                discProgress = false
                for (queue in discQueues) {
                    if (selectedDiscovery.size >= desiredDiscovery) break
                    while (queue.isNotEmpty()) {
                        val candidate = queue.removeFirst()
                        if (canAccept(candidate)) {
                            accept(candidate)
                            selectedDiscovery.add(candidate)
                            discProgress = true
                            break
                        }
                    }
                }
            }

            var topUpProgress = true
            while (selectedSubs.size + selectedDiscovery.size < batchSize && topUpProgress) {
                topUpProgress = false
                for (queue in subQueues) {
                    if (selectedSubs.size + selectedDiscovery.size >= batchSize) break
                    while (queue.isNotEmpty()) {
                        val candidate = queue.removeFirst()
                        if (canAccept(candidate)) {
                            accept(candidate)
                            selectedSubs.add(candidate)
                            topUpProgress = true
                            break
                        }
                    }
                }
            }

            return interleaveAvoidingConsecutiveCreators(
                subscriptionVideos = selectedSubs,
                discoveryVideos = selectedDiscovery,
                previousTailChannelKey = previousTailChannelKey,
                rng = rng
            )
        }

        private fun interleaveAvoidingConsecutiveCreators(
            subscriptionVideos: List<TubeVideo>,
            discoveryVideos: List<TubeVideo>,
            previousTailChannelKey: String?,
            rng: Random
        ): List<TubeVideo> {
            val pool = ArrayList<TaggedCandidate>(subscriptionVideos.size + discoveryVideos.size)
            subscriptionVideos.forEach { pool.add(TaggedCandidate(it, channelKey(it), fromSubscription = true)) }
            discoveryVideos.forEach { pool.add(TaggedCandidate(it, channelKey(it), fromSubscription = false)) }
            if (pool.size <= 1) return pool.map { it.video }

            pool.shuffle(rng)

            val remainingPerCreator = HashMap<String, Int>()
            for (item in pool) {
                remainingPerCreator[item.creatorKey] = (remainingPerCreator[item.creatorKey] ?: 0) + 1
            }

            val result = ArrayList<TubeVideo>(pool.size)
            var lastCreator = previousTailChannelKey?.takeIf { it.isNotBlank() }
            var lastWasSubscription: Boolean? = null

            while (pool.isNotEmpty()) {
                val remSubs = pool.count { it.fromSubscription }
                val subRatio = remSubs.toDouble() / pool.size.toDouble()

                val targetSubProbability = when (lastWasSubscription) {
                    true -> (subRatio * 0.65).coerceIn(0.0, 0.85)
                    false -> (subRatio * 1.35).coerceIn(0.15, 0.90)
                    null -> subRatio
                }
                val preferSubscription = rng.nextDouble() < targetSubProbability

                val nonRepeatingIndices = pool.indices.filter { idx ->
                    pool[idx].creatorKey != lastCreator
                }
                val candidateIndices = nonRepeatingIndices.ifEmpty { pool.indices.toList() }

                var bestIndex = candidateIndices.first()
                var bestScore = Double.NEGATIVE_INFINITY

                for (idx in candidateIndices) {
                    val item = pool[idx]
                    val creatorLeft = remainingPerCreator[item.creatorKey] ?: 1
                    val antiCollisionBonus = (creatorLeft - 1) * 4.0
                    val sourceBalanceBonus = if (item.fromSubscription == preferSubscription) 2.2 else 0.0
                    val jitter = rng.nextDouble(0.0, 1.5)
                    val score = antiCollisionBonus + sourceBalanceBonus + jitter
                    if (score > bestScore) {
                        bestScore = score
                        bestIndex = idx
                    }
                }

                val chosen = pool.removeAt(bestIndex)
                result.add(chosen.video)
                val updatedCount = (remainingPerCreator[chosen.creatorKey] ?: 1) - 1
                if (updatedCount <= 0) {
                    remainingPerCreator.remove(chosen.creatorKey)
                } else {
                    remainingPerCreator[chosen.creatorKey] = updatedCount
                }
                lastCreator = chosen.creatorKey
                lastWasSubscription = chosen.fromSubscription
            }

            return result
        }

        private fun subscriptionKey(subscription: TubeSubscription): String =
            subscription.channelUrl.trim().trimEnd('/').lowercase()
                .ifBlank { subscription.channel.trim().lowercase() }

        private fun mixSeed(value: Long): Long {
            var z = value + 0x9E3779B97F4A7C15UL.toLong()
            z = (z xor (z ushr 30)) * 0xBF58476D1CE4E5B9UL.toLong()
            z = (z xor (z ushr 27)) * 0x94D049BB133111EBUL.toLong()
            return z xor (z ushr 31)
        }

        private val SHORTS_TRENDING_POOL = listOf(
            "shorts virales hoy #shorts",
            "tendencias español #shorts",
            "lo mas visto hoy #shorts",
            "trending #shorts",
            "videos cortos virales #shorts",
            "novedades virales #shorts",
            "shorts populares español",
            "viral clips #shorts"
        )

        private val SHORTS_CATEGORY_POOL = listOf(
            "datos curiosos #shorts",
            "ciencia explicada #shorts",
            "tecnologia gadgets #shorts",
            "humor comedia español #shorts",
            "recetas rapidas #shorts",
            "historia curiosidades #shorts",
            "futbol jugadas #shorts",
            "cine curiosidades #shorts",
            "astronomia espacio #shorts",
            "programacion tips #shorts",
            "animales divertidos #shorts",
            "viajes lugares increibles #shorts",
            "videojuegos clips #shorts",
            "musica en vivo #shorts",
            "trucos cocina #shorts",
            "deportes momentos epicos #shorts",
            "naturaleza increible #shorts",
            "inteligencia artificial #shorts",
            "arte proceso creativo #shorts",
            "psicologia curiosidades #shorts",
            "formula 1 #shorts",
            "lifehacks ideas #shorts",
            "misterios reales #shorts",
            "arquitectura diseno #shorts",
            "fotografia trucos #shorts",
            "experimentos ciencia #shorts",
            "cultura general #shorts",
            "autos motor #shorts"
        )

        private val STOP_WORDS = setOf(
            "para", "como", "este", "esta", "estos", "estas", "todo", "todos", "toda", "todas",
            "pero", "porque", "cuando", "donde", "quien", "cual", "sobre", "entre", "desde",
            "hasta", "hace", "hacer", "hizo", "tiene", "tienen", "solo", "mas", "muy", "mejor",
            "peor", "nuevo", "nueva", "nuevos", "nuevas", "video", "videos", "short", "shorts",
            "oficial", "official", "parte", "capitulo", "episodio", "completo", "completa",
            "español", "espanol", "latino", "with", "from", "that", "this", "what", "your"
        )
    }
}
