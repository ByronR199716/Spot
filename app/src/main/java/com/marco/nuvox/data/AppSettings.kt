package com.marco.nuvox.data

import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import android.webkit.CookieManager
import androidx.annotation.OptIn
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.cache.Cache
import com.marco.nuvox.player.PlaybackQueue
import com.marco.nuvox.util.PlatformLog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.lang.reflect.Modifier
import java.util.concurrent.CopyOnWriteArrayList

data class GoogleAccountProfile(
    val id: String,
    val name: String,
    val email: String = "",
    val colorHex: Long = 0xFF1ED760,
    val photoUrl: String = "",
    val createdAt: Long = System.currentTimeMillis()
)

object AppSettings {

    enum class VideoOpenMode { ASK, AUDIO, VIDEO }

    enum class PlayerLayoutStyle(val label: String, val shortLabel: String) {
        CLASSIC("Clásico (Carátula centrada)", "Clásico"),
        FULLSCREEN_SPOTIFY("Pantalla completa (Inmersivo estilo Spotify)", "Spotify Inmersivo")
    }

    enum class StreamingQuality(val label: String) {
        HIGH("Alta (256 kbps)"),
        NORMAL("Normal (128 kbps)"),
        DATA_SAVER("Ahorro de datos (64 kbps)")
    }

    private const val PREFS = "nuvox_settings"
    private const val ACCOUNTS_PREFS = "nuvox_accounts_store"

    private const val K_VIDEO_MODE = "video_open_mode"
    private const val K_MAX_VIDEO_HEIGHT = "max_video_height"
    private const val K_SKIP_SILENCE = "skip_silence"
    private const val K_SPEED = "playback_speed"
    private const val K_DEBUG_LOGS = "debug_logs"
    private const val K_RESUME_HEADPHONES = "resume_on_headphones"
    private const val K_AUTOPLAY = "autoplay"
    private const val K_GAPLESS = "gapless_playback"
    private const val K_CROSSFADE_SECONDS = "crossfade_seconds"
    private const val K_PODCAST_VIDEO_PREVIEW = "podcast_video_preview"
    private const val K_PODCAST_PREVIEW_METERED = "podcast_preview_on_metered"
    private const val K_INCOGNITO_MODE = "security_incognito_mode"

    private const val K_PLAYER_LAYOUT_STYLE = "player_layout_style"
    private const val K_CATALOG_COUNTRY = "catalog_country_code"
    private const val K_ACCENT_COLOR_HEX = "accent_color_hex"
    private const val K_PURE_BLACK_AMOLED = "pure_black_amoled"
    private const val K_SPONSORBLOCK_ENABLED = "sponsorblock_enabled"
    private const val K_VOICE_LANGUAGE = "voice_language"
    private const val K_ONBOARDING_COMPLETED = "onboarding_completed_v1"

    // Nuevas claves de apariencia, reproductor, letras, audio y privacidad
    private const val K_DYNAMIC_ARTWORK_COLOR = "dynamic_artwork_color"
    private const val K_ARTWORK_CORNER_RADIUS = "artwork_corner_radius_dp"
    private const val K_GRID_COLUMNS_MODE = "grid_columns_mode"
    private const val K_ANIMATE_TRANSITIONS = "animate_transitions"
    private const val K_KEEP_SCREEN_ON_LYRICS = "keep_screen_on_lyrics"
    private const val K_LYRICS_FONT_SIZE = "lyrics_font_size_sp"
    private const val K_LYRICS_CENTERED = "lyrics_centered"
    private const val K_DEFAULT_LYRICS_OFFSET = "default_lyrics_offset_ms"
    private const val K_WIFI_QUALITY = "wifi_streaming_quality"
    private const val K_MOBILE_QUALITY = "mobile_streaming_quality"
    private const val K_VOLUME_NORMALIZATION = "volume_normalization"
    private const val K_PAUSE_ON_ZERO_VOLUME = "pause_on_zero_volume"
    private const val K_PODCAST_DEFAULT_SPEED = "podcast_default_speed"
    private const val K_PODCAST_SKIP_SECONDS = "podcast_skip_seconds"
    private const val K_MAX_RECENT_SONGS = "max_recent_songs_shown"
    private const val K_SAVE_SEARCH_HISTORY = "save_search_history"

    private const val K_ACCOUNTS_JSON = "accounts_list_json"
    private const val K_ACTIVE_ACCOUNT_ID = "active_account_id"
    private const val K_SNAPSHOT_PREFIX = "session_snapshot_"

    private val ACCOUNT_COLORS = listOf(
        0xFF1ED760L,
        0xFF3B82F6L,
        0xFFA855F7L,
        0xFFF59E0BL,
        0xFFEC4899L,
        0xFF14B8A6L
    )

    val AVAILABLE_ACCENT_COLORS: List<Pair<Long, String>> = listOf(
        0xFF1ED760L to "Verde Nuvox",
        0xFF3B82F6L to "Azul Eléctrico",
        0xFFA855F7L to "Violeta Neón",
        0xFFFF4081L to "Rosa Intenso",
        0xFFF59E0BL to "Ámbar Dorado",
        0xFFFF5252L to "Rojo Coral",
        0xFF14B8A6L to "Turquesa Cyber",
        0xFF6366F1L to "Índigo Profundo",
        0xFFFF6D00L to "Naranja Solar",
        0xFFE5E7EBL to "Blanco Minimal"
    )

    val AVAILABLE_COUNTRIES: List<Pair<String, String>> = listOf(
        "AR" to "Argentina (es-AR)",
        "UY" to "Uruguay (es-UY)",
        "CL" to "Chile (es-CL)",
        "CO" to "Colombia (es-CO)",
        "PE" to "Perú (es-PE)",
        "MX" to "México (es-MX)",
        "ES" to "España (es-ES)",
        "US" to "Estados Unidos / Global (en-US)",
        "BR" to "Brasil (pt-BR)"
    )

    private var prefs: SharedPreferences? = null

    // Scope propio para tareas de limpieza en segundo plano (historial local por perfil)
    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private fun clearGuestRecentsAsync(context: Context) {
        val appCtx = context.applicationContext
        ioScope.launch { runCatching { RecentsStore.clearGuestRecents(appCtx) } }
    }

    private var accountPrefs: SharedPreferences? = null
    private val listeners = CopyOnWriteArrayList<() -> Unit>()
    private val trackedSessionPrefNames = CopyOnWriteArrayList<String>()

    var videoOpenMode by mutableStateOf(VideoOpenMode.ASK)
        private set

    var maxVideoHeight by mutableIntStateOf(0)
        private set

    var skipSilence by mutableStateOf(false)
        private set

    var playbackSpeed by mutableFloatStateOf(1f)
        private set

    var debugLogs by mutableStateOf(false)
        private set

    var resumeOnHeadphones by mutableStateOf(false)
        private set

    var autoplay by mutableStateOf(true)
        private set

    var gaplessPlayback by mutableStateOf(true)
        private set

    var crossfadeSeconds by mutableIntStateOf(0)
        private set

    var podcastVideoPreview by mutableStateOf(true)
        private set

    var podcastPreviewOnMetered by mutableStateOf(false)
        private set

    var incognitoMode by mutableStateOf(false)
        private set

    var playerLayoutStyle by mutableStateOf(PlayerLayoutStyle.CLASSIC)
        private set

    var catalogCountry by mutableStateOf("AR")
        private set

    var accentColorHex by mutableLongStateOf(0xFF1ED760L)
        private set

    var pureBlackAmoled by mutableStateOf(false)
        private set

    var sponsorBlockEnabled by mutableStateOf(true)
        private set

    var voiceLanguageCode by mutableStateOf("ES")
        private set

    var dynamicArtworkColor by mutableStateOf(true)
        private set

    var artworkCornerRadiusDp by mutableIntStateOf(12)
        private set

    var gridColumnsMode by mutableIntStateOf(2)
        private set

    var animateTransitions by mutableStateOf(true)
        private set

    var keepScreenOnLyrics by mutableStateOf(true)
        private set

    var lyricsFontSizeSp by mutableIntStateOf(22)
        private set

    var lyricsCentered by mutableStateOf(false)
        private set

    var defaultLyricsOffsetMs by mutableLongStateOf(0L)
        private set

    var wifiStreamingQuality by mutableStateOf(StreamingQuality.HIGH)
        private set

    var mobileStreamingQuality by mutableStateOf(StreamingQuality.NORMAL)
        private set

    var volumeNormalization by mutableStateOf(false)
        private set

    var pauseOnZeroVolume by mutableStateOf(false)
        private set

    var podcastDefaultSpeed by mutableFloatStateOf(1f)
        private set

    var podcastSkipSeconds by mutableIntStateOf(15)
        private set

    var maxRecentSongsShown by mutableIntStateOf(15)
        private set

    var saveSearchHistory by mutableStateOf(true)
        private set

    var hasCompletedOnboarding by mutableStateOf(true)
        private set

    val showOnboardingOverlay: Boolean
        get() = !hasCompletedOnboarding

    var googleAccounts by mutableStateOf<List<GoogleAccountProfile>>(emptyList())
        private set

    var activeAccountId by mutableStateOf<String?>(null)
        private set

    var hasPendingNewAccount by mutableStateOf(false)
        private set

    val activeAccount: GoogleAccountProfile?
        get() = googleAccounts.firstOrNull { it.id == activeAccountId }

    fun init(context: Context) {
        if (prefs != null) return

        val appCtx = context.applicationContext

        PlatformLog.sink = AndroidLogSink
        NuvoxLog.enabled = { debugLogs }
        YTMusicApi.sessionStorageFactory = { ctx ->
            val base = (ctx as? Context) ?: appCtx
            EncryptedSessionStorage(AndroidSessionStorage(SessionTrackingContext(base)))
        }
        KeyValueStores.factory = { ctx, name -> AndroidKeyValueStore(ctx as Context, name) }

        val p = appCtx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        prefs = p
        videoOpenMode = runCatching {
            VideoOpenMode.valueOf(p.getString(K_VIDEO_MODE, null) ?: VideoOpenMode.ASK.name)
        }.getOrDefault(VideoOpenMode.ASK)
        maxVideoHeight = p.getInt(K_MAX_VIDEO_HEIGHT, 0)
        skipSilence = p.getBoolean(K_SKIP_SILENCE, false)
        playbackSpeed = p.getFloat(K_SPEED, 1f)
        debugLogs = p.getBoolean(K_DEBUG_LOGS, false)
        resumeOnHeadphones = p.getBoolean(K_RESUME_HEADPHONES, false)
        autoplay = p.getBoolean(K_AUTOPLAY, true)
        gaplessPlayback = p.getBoolean(K_GAPLESS, true)
        crossfadeSeconds = p.getInt(K_CROSSFADE_SECONDS, 0).coerceIn(0, 12)
        podcastVideoPreview = p.getBoolean(K_PODCAST_VIDEO_PREVIEW, true)
        podcastPreviewOnMetered = p.getBoolean(K_PODCAST_PREVIEW_METERED, false)
        incognitoMode = p.getBoolean(K_INCOGNITO_MODE, false)

        playerLayoutStyle = runCatching {
            PlayerLayoutStyle.valueOf(
                p.getString(K_PLAYER_LAYOUT_STYLE, null) ?: PlayerLayoutStyle.CLASSIC.name
            )
        }.getOrDefault(PlayerLayoutStyle.CLASSIC)
        catalogCountry = p.getString(K_CATALOG_COUNTRY, "AR") ?: "AR"
        accentColorHex = p.getLong(K_ACCENT_COLOR_HEX, 0xFF1ED760L)
        pureBlackAmoled = p.getBoolean(K_PURE_BLACK_AMOLED, false)
        sponsorBlockEnabled = p.getBoolean(K_SPONSORBLOCK_ENABLED, true)
        voiceLanguageCode = p.getString(K_VOICE_LANGUAGE, "ES") ?: "ES"
        hasCompletedOnboarding = p.getBoolean(K_ONBOARDING_COMPLETED, false)

        dynamicArtworkColor = p.getBoolean(K_DYNAMIC_ARTWORK_COLOR, true)
        artworkCornerRadiusDp = p.getInt(K_ARTWORK_CORNER_RADIUS, 12)
        gridColumnsMode = p.getInt(K_GRID_COLUMNS_MODE, 2).coerceIn(2, 3)
        animateTransitions = p.getBoolean(K_ANIMATE_TRANSITIONS, true)
        keepScreenOnLyrics = p.getBoolean(K_KEEP_SCREEN_ON_LYRICS, true)
        lyricsFontSizeSp = p.getInt(K_LYRICS_FONT_SIZE, 22).coerceIn(16, 32)
        lyricsCentered = p.getBoolean(K_LYRICS_CENTERED, false)
        defaultLyricsOffsetMs = p.getLong(K_DEFAULT_LYRICS_OFFSET, 0L)
        wifiStreamingQuality = runCatching {
            StreamingQuality.valueOf(p.getString(K_WIFI_QUALITY, null) ?: StreamingQuality.HIGH.name)
        }.getOrDefault(StreamingQuality.HIGH)
        mobileStreamingQuality = runCatching {
            StreamingQuality.valueOf(p.getString(K_MOBILE_QUALITY, null) ?: StreamingQuality.NORMAL.name)
        }.getOrDefault(StreamingQuality.NORMAL)
        volumeNormalization = p.getBoolean(K_VOLUME_NORMALIZATION, false)
        pauseOnZeroVolume = p.getBoolean(K_PAUSE_ON_ZERO_VOLUME, false)
        podcastDefaultSpeed = p.getFloat(K_PODCAST_DEFAULT_SPEED, 1f)
        podcastSkipSeconds = p.getInt(K_PODCAST_SKIP_SECONDS, 15)
        maxRecentSongsShown = p.getInt(K_MAX_RECENT_SONGS, 15).coerceIn(10, 50)
        saveSearchHistory = p.getBoolean(K_SAVE_SEARCH_HISTORY, true)

        val accP = appCtx.getSharedPreferences(ACCOUNTS_PREFS, Context.MODE_PRIVATE)
        accountPrefs = accP
        loadAccountsFromPrefs()
        syncAccountsState(appCtx)
        publishActiveProfile()
    }

    /** Avisa a :core qué perfil está activo, para aislar el historial local por cuenta. */
    private fun publishActiveProfile() {
        RecentsStore.setActiveProfile(activeAccountId)
    }

    private class EncryptedSessionStorage(
        private val delegate: SessionStorage
    ) : SessionStorage {
        override fun getString(key: String): String? {
            val raw = delegate.getString(key) ?: return null
            val decrypted = AppSecurity.decrypt(raw)
            if (decrypted != null && !raw.startsWith("ENCv1:")) {
                delegate.putString(key, AppSecurity.encrypt(decrypted) ?: decrypted)
            }
            return decrypted
        }

        override fun putString(key: String, value: String) {
            val encrypted = AppSecurity.encrypt(value) ?: value
            delegate.putString(key, encrypted)
        }

        override fun remove(key: String) {
            delegate.remove(key)
        }
    }

    private class SessionTrackingContext(base: Context) : ContextWrapper(base) {
        override fun getApplicationContext(): Context = this

        override fun getSharedPreferences(name: String?, mode: Int): SharedPreferences {
            if (!name.isNullOrBlank() && name != PREFS && name != ACCOUNTS_PREFS) {
                if (!trackedSessionPrefNames.contains(name)) {
                    trackedSessionPrefNames.add(name)
                }
            }
            return super.getSharedPreferences(name, mode)
        }
    }

    fun updateIncognitoMode(value: Boolean) {
        if (incognitoMode == value) return
        incognitoMode = value
        prefs?.edit()?.putBoolean(K_INCOGNITO_MODE, value)?.apply()
        notifyChanged()
    }

    fun updatePlayerLayoutStyle(value: PlayerLayoutStyle) {
        if (playerLayoutStyle == value) return
        playerLayoutStyle = value
        prefs?.edit()?.putString(K_PLAYER_LAYOUT_STYLE, value.name)?.apply()
        notifyChanged()
    }

    fun updateCatalogCountry(countryCode: String) {
        val clean = countryCode.uppercase().trim().ifBlank { "AR" }
        if (catalogCountry == clean) return
        catalogCountry = clean
        prefs?.edit()?.putString(K_CATALOG_COUNTRY, clean)?.apply()
        notifyChanged()
    }

    fun updateAccentColorHex(hex: Long) {
        if (accentColorHex == hex) return
        accentColorHex = hex
        prefs?.edit()?.putLong(K_ACCENT_COLOR_HEX, hex)?.apply()
        notifyChanged()
    }

    fun updatePureBlackAmoled(value: Boolean) {
        if (pureBlackAmoled == value) return
        pureBlackAmoled = value
        prefs?.edit()?.putBoolean(K_PURE_BLACK_AMOLED, value)?.apply()
        notifyChanged()
    }

    fun updateSponsorBlockEnabled(value: Boolean) {
        if (sponsorBlockEnabled == value) return
        sponsorBlockEnabled = value
        prefs?.edit()?.putBoolean(K_SPONSORBLOCK_ENABLED, value)?.apply()
        notifyChanged()
    }

    fun updateVoiceLanguageCode(code: String) {
        if (voiceLanguageCode == code) return
        voiceLanguageCode = code
        prefs?.edit()?.putString(K_VOICE_LANGUAGE, code)?.apply()
        notifyChanged()
    }

    fun updateDynamicArtworkColor(value: Boolean) {
        if (dynamicArtworkColor == value) return
        dynamicArtworkColor = value
        prefs?.edit()?.putBoolean(K_DYNAMIC_ARTWORK_COLOR, value)?.apply()
        notifyChanged()
    }

    fun updateArtworkCornerRadiusDp(value: Int) {
        if (artworkCornerRadiusDp == value) return
        artworkCornerRadiusDp = value
        prefs?.edit()?.putInt(K_ARTWORK_CORNER_RADIUS, value)?.apply()
        notifyChanged()
    }

    fun updateGridColumnsMode(value: Int) {
        val clamped = value.coerceIn(2, 3)
        if (gridColumnsMode == clamped) return
        gridColumnsMode = clamped
        prefs?.edit()?.putInt(K_GRID_COLUMNS_MODE, clamped)?.apply()
        notifyChanged()
    }

    fun updateAnimateTransitions(value: Boolean) {
        if (animateTransitions == value) return
        animateTransitions = value
        prefs?.edit()?.putBoolean(K_ANIMATE_TRANSITIONS, value)?.apply()
        notifyChanged()
    }

    fun updateKeepScreenOnLyrics(value: Boolean) {
        if (keepScreenOnLyrics == value) return
        keepScreenOnLyrics = value
        prefs?.edit()?.putBoolean(K_KEEP_SCREEN_ON_LYRICS, value)?.apply()
        notifyChanged()
    }

    fun updateLyricsFontSizeSp(value: Int) {
        val clamped = value.coerceIn(16, 32)
        if (lyricsFontSizeSp == clamped) return
        lyricsFontSizeSp = clamped
        prefs?.edit()?.putInt(K_LYRICS_FONT_SIZE, clamped)?.apply()
        notifyChanged()
    }

    fun updateLyricsCentered(value: Boolean) {
        if (lyricsCentered == value) return
        lyricsCentered = value
        prefs?.edit()?.putBoolean(K_LYRICS_CENTERED, value)?.apply()
        notifyChanged()
    }

    fun updateDefaultLyricsOffsetMs(value: Long) {
        if (defaultLyricsOffsetMs == value) return
        defaultLyricsOffsetMs = value
        prefs?.edit()?.putLong(K_DEFAULT_LYRICS_OFFSET, value)?.apply()
        notifyChanged()
    }

    fun updateWifiStreamingQuality(value: StreamingQuality) {
        if (wifiStreamingQuality == value) return
        wifiStreamingQuality = value
        prefs?.edit()?.putString(K_WIFI_QUALITY, value.name)?.apply()
        notifyChanged()
    }

    fun updateMobileStreamingQuality(value: StreamingQuality) {
        if (mobileStreamingQuality == value) return
        mobileStreamingQuality = value
        prefs?.edit()?.putString(K_MOBILE_QUALITY, value.name)?.apply()
        notifyChanged()
    }

    fun updateVolumeNormalization(value: Boolean) {
        if (volumeNormalization == value) return
        volumeNormalization = value
        prefs?.edit()?.putBoolean(K_VOLUME_NORMALIZATION, value)?.apply()
        notifyChanged()
    }

    fun updatePauseOnZeroVolume(value: Boolean) {
        if (pauseOnZeroVolume == value) return
        pauseOnZeroVolume = value
        prefs?.edit()?.putBoolean(K_PAUSE_ON_ZERO_VOLUME, value)?.apply()
        notifyChanged()
    }

    fun updatePodcastDefaultSpeed(value: Float) {
        if (podcastDefaultSpeed == value) return
        podcastDefaultSpeed = value
        prefs?.edit()?.putFloat(K_PODCAST_DEFAULT_SPEED, value)?.apply()
        notifyChanged()
    }

    fun updatePodcastSkipSeconds(value: Int) {
        if (podcastSkipSeconds == value) return
        podcastSkipSeconds = value
        prefs?.edit()?.putInt(K_PODCAST_SKIP_SECONDS, value)?.apply()
        notifyChanged()
    }

    fun updateMaxRecentSongsShown(value: Int) {
        val clamped = value.coerceIn(10, 50)
        if (maxRecentSongsShown == clamped) return
        maxRecentSongsShown = clamped
        prefs?.edit()?.putInt(K_MAX_RECENT_SONGS, clamped)?.apply()
        notifyChanged()
    }

    fun updateSaveSearchHistory(value: Boolean) {
        if (saveSearchHistory == value) return
        saveSearchHistory = value
        prefs?.edit()?.putBoolean(K_SAVE_SEARCH_HISTORY, value)?.apply()
        notifyChanged()
    }

    fun markOnboardingCompleted() {
        hasCompletedOnboarding = true
        prefs?.edit()?.putBoolean(K_ONBOARDING_COMPLETED, true)?.apply()
        notifyChanged()
    }

    fun completeOnboarding() {
        markOnboardingCompleted()
    }

    fun triggerOnboardingReplay() {
        hasCompletedOnboarding = false
        prefs?.edit()?.putBoolean(K_ONBOARDING_COMPLETED, false)?.apply()
        notifyChanged()
    }

    fun syncAccountsState(context: Context) {
        val loggedIn = YTMusicApi.isLoggedIn()
        if (loggedIn) {
            if (googleAccounts.isEmpty()) {
                val photo = YTMusicApi.getProfilePhotoUrl().orEmpty()
                val defaultProfile = GoogleAccountProfile(
                    id = "acc_${System.currentTimeMillis()}",
                    name = "Cuenta Principal",
                    email = "Sesión de Google vinculada",
                    colorHex = ACCOUNT_COLORS[0],
                    photoUrl = photo
                )
                googleAccounts = listOf(defaultProfile)
                activeAccountId = defaultProfile.id
                saveAccountsToPrefs()
                saveSessionSnapshot(context, defaultProfile.id)
            } else if (activeAccountId == null) {
                val first = googleAccounts.first()
                activeAccountId = first.id
                saveAccountsToPrefs()
                if (!hasSnapshot(first.id)) {
                    saveSessionSnapshot(context, first.id)
                }
            } else {
                val activeId = activeAccountId!!
                if (!hasSnapshot(activeId)) {
                    saveSessionSnapshot(context, activeId)
                }
            }
        } else if (!hasPendingNewAccount) {
            val currentId = activeAccountId
            if (currentId != null && hasSnapshot(currentId)) {
                val restored = restoreSessionSnapshot(context, currentId)
                if (!restored || !YTMusicApi.isLoggedIn()) {
                    activeAccountId = null
                    saveAccountsToPrefs()
                }
            } else if (currentId != null) {
                activeAccountId = null
                saveAccountsToPrefs()
            }
        }
    }

    fun prepareForAddAccount(context: Context) {
        activeAccountId?.let { currentId ->
            if (YTMusicApi.isLoggedIn()) {
                saveSessionSnapshot(context, currentId)
            }
        }
        hasPendingNewAccount = true
        activeAccountId = null
        saveAccountsToPrefs()

        runCatching { YTMusicApi.logout(context) }
        clearWebViewCookies()
        notifyChanged()
    }

    fun onLoginDetected(context: Context): GoogleAccountProfile? {
        if (!YTMusicApi.isLoggedIn()) return null

        val currentPhoto = YTMusicApi.getProfilePhotoUrl().orEmpty()
        if (hasPendingNewAccount || activeAccountId == null || googleAccounts.isEmpty()) {
            hasPendingNewAccount = false
            val nextNumber = googleAccounts.size + 1
            val color = ACCOUNT_COLORS[(nextNumber - 1) % ACCOUNT_COLORS.size]
            val newProfile = GoogleAccountProfile(
                id = "acc_${System.currentTimeMillis()}",
                name = if (nextNumber == 1) "Cuenta Principal" else "Cuenta $nextNumber",
                email = "Tocá el lápiz para agregar tu correo o alias",
                colorHex = color,
                photoUrl = currentPhoto
            )
            googleAccounts = googleAccounts + newProfile
            clearGuestRecentsAsync(context)
            activeAccountId = newProfile.id
            saveAccountsToPrefs()
            saveSessionSnapshot(context, newProfile.id)
            notifyChanged()
            return newProfile
        } else {
            val activeId = activeAccountId!!
            if (currentPhoto.isNotBlank()) {
                updateAccountPhoto(activeId, currentPhoto)
            }
            saveSessionSnapshot(context, activeId)
            return null
        }
    }

    fun updateAccountPhoto(accountId: String, photoUrl: String) {
        if (photoUrl.isBlank()) return
        var changed = false
        googleAccounts = googleAccounts.map { acc ->
            if (acc.id == accountId && acc.photoUrl != photoUrl) {
                changed = true
                acc.copy(photoUrl = photoUrl)
            } else acc
        }
        if (changed) {
            saveAccountsToPrefs()
            notifyChanged()
        }
    }

    fun updateAccountPhoto(context: Context, accountId: String, photoUrl: String) {
        updateAccountPhoto(accountId, photoUrl)
    }

    fun switchToAccount(context: Context, targetAccountId: String): Boolean {
        val target = googleAccounts.firstOrNull { it.id == targetAccountId } ?: return false

        val currentId = activeAccountId
        if (currentId != null && currentId != targetAccountId && YTMusicApi.isLoggedIn()) {
            saveSessionSnapshot(context, currentId)
        }

        hasPendingNewAccount = false

        runCatching { YTMusicApi.logout(context) }
        clearWebViewCookies()

        val restored = restoreSessionSnapshot(context, target.id)
        if (restored) {
            clearGuestRecentsAsync(context)
            activeAccountId = target.id
            if (target.photoUrl.isNotBlank()) {
                runCatching { YTMusicApi.cacheProfilePhotoUrl(context, target.photoUrl) }
            }
            saveAccountsToPrefs()
            notifyChanged()
        }
        return restored && YTMusicApi.isLoggedIn()
    }

    fun switchToGuestMode(context: Context) {
        activeAccountId?.let { currentId ->
            if (YTMusicApi.isLoggedIn()) {
                saveSessionSnapshot(context, currentId)
            }
        }
        hasPendingNewAccount = false
        clearGuestRecentsAsync(context)
        activeAccountId = null
        saveAccountsToPrefs()
        runCatching { YTMusicApi.logout(context) }
        clearWebViewCookies()
        notifyChanged()
    }

    fun updateAccountProfile(accountId: String, newName: String, newEmail: String) {
        val trimmedName = newName.trim().ifEmpty { "Cuenta de Google" }
        val trimmedEmail = newEmail.trim().ifEmpty { "Sesión de Google vinculada" }
        googleAccounts = googleAccounts.map { acc ->
            if (acc.id == accountId) {
                acc.copy(name = trimmedName, email = trimmedEmail)
            } else {
                acc
            }
        }
        saveAccountsToPrefs()
        notifyChanged()
    }

    fun removeAccount(context: Context, accountId: String) {
        val wasActive = (activeAccountId == accountId)
        googleAccounts = googleAccounts.filterNot { it.id == accountId }
        accountPrefs?.edit()?.remove(K_SNAPSHOT_PREFIX + accountId)?.apply()
        val appCtx = context.applicationContext
        ioScope.launch { runCatching { RecentsStore.clearAccountRecents(appCtx, accountId) } }

        if (wasActive) {
            val nextAccount = googleAccounts.firstOrNull()
            if (nextAccount != null) {
                switchToAccount(context, nextAccount.id)
            } else {
                activeAccountId = null
                saveAccountsToPrefs()
                runCatching { YTMusicApi.logout(context) }
                clearWebViewCookies()
            }
        } else {
            saveAccountsToPrefs()
        }
        notifyChanged()
    }

    private fun hasSnapshot(accountId: String): Boolean {
        val raw = accountPrefs?.getString(K_SNAPSHOT_PREFIX + accountId, null)
        return !raw.isNullOrBlank()
    }

    private fun discoverSessionPrefNames(context: Context): Set<String> {
        val names = LinkedHashSet<String>()
        names.add(YTMusicApi.PREFS_NAME)
        names.addAll(trackedSessionPrefNames)

        runCatching {
            val dir = File(context.applicationContext.applicationInfo.dataDir, "shared_prefs")
            dir.listFiles()?.forEach { file ->
                if (file.extension == "xml") {
                    val baseName = file.nameWithoutExtension
                    val isExcluded = baseName == PREFS ||
                            baseName == ACCOUNTS_PREFS ||
                            baseName.startsWith("WebView") ||
                            baseName.startsWith("org.chromium") ||
                            baseName.startsWith("com.google.android.gms") ||
                            baseName.contains("episode_progress", ignoreCase = true)
                    if (!isExcluded) {
                        names.add(baseName)
                    }
                }
            }
        }
        return names
    }

    fun saveSessionSnapshot(context: Context, accountId: String) {
        val root = JSONObject()

        val prefsObj = JSONObject()
        val prefNames = discoverSessionPrefNames(context)
        prefNames.forEach { prefName ->
            val sp = context.applicationContext.getSharedPreferences(prefName, Context.MODE_PRIVATE)
            val all = sp.all
            if (all.isNotEmpty()) {
                val entries = JSONObject()
                all.forEach { (k, v) ->
                    val entry = JSONObject()
                    when (v) {
                        is String -> {
                            entry.put("type", "string")
                            entry.put("value", AppSecurity.decrypt(v) ?: v)
                        }
                        is Boolean -> {
                            entry.put("type", "bool")
                            entry.put("value", v)
                        }
                        is Int -> {
                            entry.put("type", "int")
                            entry.put("value", v)
                        }
                        is Long -> {
                            entry.put("type", "long")
                            entry.put("value", v)
                        }
                        is Float -> {
                            entry.put("type", "float")
                            entry.put("value", v.toDouble())
                        }
                    }
                    if (entry.has("type")) {
                        entries.put(k, entry)
                    }
                }
                prefsObj.put(prefName, entries)
            }
        }
        root.put("prefs", prefsObj)

        val webViewCookie = runCatching {
            CookieManager.getInstance().getCookie("https://music.youtube.com")
        }.getOrNull().orEmpty()
        root.put("webview_cookie", webViewCookie)

        val apiFieldsObj = JSONObject()
        runCatching {
            val apiClass = YTMusicApi::class.java
            val instance = apiClass.getDeclaredField("INSTANCE").apply { isAccessible = true }.get(null)
            apiClass.declaredFields.forEach { field ->
                val mods = field.modifiers
                if (!Modifier.isFinal(mods) && field.name != "INSTANCE" && field.name != "sessionStorageFactory") {
                    field.isAccessible = true
                    val target = if (Modifier.isStatic(mods)) null else instance
                    when (val v = field.get(target)) {
                        null -> {
                            val fObj = JSONObject()
                            fObj.put("type", "null")
                            apiFieldsObj.put(field.name, fObj)
                        }
                        is String -> {
                            val fObj = JSONObject()
                            fObj.put("type", "string")
                            fObj.put("value", v)
                            apiFieldsObj.put(field.name, fObj)
                        }
                        is Boolean -> {
                            val fObj = JSONObject()
                            fObj.put("type", "bool")
                            fObj.put("value", v)
                            apiFieldsObj.put(field.name, fObj)
                        }
                    }
                }
            }
        }
        root.put("api_fields", apiFieldsObj)

        val encryptedSnapshot = AppSecurity.encrypt(root.toString()) ?: root.toString()
        accountPrefs?.edit()?.putString(K_SNAPSHOT_PREFIX + accountId, encryptedSnapshot)?.apply()
    }

    private fun restoreSessionSnapshot(context: Context, accountId: String): Boolean {
        val rawStored = accountPrefs?.getString(K_SNAPSHOT_PREFIX + accountId, null) ?: return false
        val decryptedJson = AppSecurity.decrypt(rawStored) ?: return false

        return runCatching {
            val root = JSONObject(decryptedJson)

            val prefsObj = root.optJSONObject("prefs")
            if (prefsObj != null) {
                val keys = prefsObj.keys()
                while (keys.hasNext()) {
                    val prefName = keys.next()
                    val sp = context.applicationContext.getSharedPreferences(prefName, Context.MODE_PRIVATE)
                    val editor = sp.edit().clear()
                    val entries = prefsObj.optJSONObject(prefName)
                    if (entries != null) {
                        val entryKeys = entries.keys()
                        while (entryKeys.hasNext()) {
                            val k = entryKeys.next()
                            val item = entries.optJSONObject(k) ?: continue
                            when (item.optString("type")) {
                                "string" -> {
                                    val plain = item.optString("value")
                                    editor.putString(k, AppSecurity.encrypt(plain) ?: plain)
                                }
                                "bool" -> editor.putBoolean(k, item.optBoolean("value"))
                                "int" -> editor.putInt(k, item.optInt("value"))
                                "long" -> editor.putLong(k, item.optLong("value"))
                                "float" -> editor.putFloat(k, item.optDouble("value").toFloat())
                            }
                        }
                    }
                    editor.apply()
                }
            }

            val apiFieldsObj = root.optJSONObject("api_fields")
            if (apiFieldsObj != null) {
                runCatching {
                    val apiClass = YTMusicApi::class.java
                    val instance = apiClass.getDeclaredField("INSTANCE").apply { isAccessible = true }.get(null)
                    apiClass.declaredFields.forEach { field ->
                        if (apiFieldsObj.has(field.name)) {
                            field.isAccessible = true
                            val target = if (Modifier.isStatic(field.modifiers)) null else instance
                            val item = apiFieldsObj.optJSONObject(field.name)
                            if (item != null) {
                                when (item.optString("type")) {
                                    "null" -> field.set(target, null)
                                    "string" -> field.set(target, item.optString("value"))
                                    "bool" -> field.set(target, item.optBoolean("value"))
                                }
                            }
                        }
                    }
                }
            }

            val savedWebViewCookie = root.optString("webview_cookie", "")
            if (savedWebViewCookie.isNotBlank()) {
                runCatching {
                    val cm = CookieManager.getInstance()
                    savedWebViewCookie.split(";").forEach { part ->
                        val trimmed = part.trim()
                        if (trimmed.isNotBlank()) {
                            cm.setCookie("https://music.youtube.com", trimmed)
                        }
                    }
                    cm.flush()
                }
            }

            runCatching { YTMusicApi.restoreSession(context.applicationContext) }

            true
        }.getOrDefault(false)
    }

    private fun clearWebViewCookies() {
        runCatching {
            val cookieManager = CookieManager.getInstance()
            cookieManager.removeAllCookies(null)
            cookieManager.flush()
        }
    }

    private fun loadAccountsFromPrefs() {
        val p = accountPrefs ?: return
        activeAccountId = p.getString(K_ACTIVE_ACCOUNT_ID, null)
        val rawStored = p.getString(K_ACCOUNTS_JSON, null)
        val raw = AppSecurity.decrypt(rawStored)
        if (raw.isNullOrBlank()) {
            googleAccounts = emptyList()
            return
        }
        val list = mutableListOf<GoogleAccountProfile>()
        runCatching {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                list.add(
                    GoogleAccountProfile(
                        id = obj.getString("id"),
                        name = obj.getString("name"),
                        email = obj.optString("email", ""),
                        colorHex = obj.optLong("colorHex", 0xFF1ED760L),
                        photoUrl = obj.optString("photoUrl", ""),
                        createdAt = obj.optLong("createdAt", System.currentTimeMillis())
                    )
                )
            }
        }
        googleAccounts = list
    }

    private fun saveAccountsToPrefs() {
        publishActiveProfile()
        val p = accountPrefs ?: return
        val arr = JSONArray()
        googleAccounts.forEach { acc ->
            val obj = JSONObject().apply {
                put("id", acc.id)
                put("name", acc.name)
                put("email", acc.email)
                put("colorHex", acc.colorHex)
                put("photoUrl", acc.photoUrl)
                put("createdAt", acc.createdAt)
            }
            arr.put(obj)
        }
        val encryptedList = AppSecurity.encrypt(arr.toString()) ?: arr.toString()
        p.edit()
            .putString(K_ACCOUNTS_JSON, encryptedList)
            .putString(K_ACTIVE_ACCOUNT_ID, activeAccountId)
            .apply()
    }

    fun updateVideoOpenMode(value: VideoOpenMode) {
        videoOpenMode = value
        prefs?.edit()?.putString(K_VIDEO_MODE, value.name)?.apply()
        notifyChanged()
    }

    fun updateMaxVideoHeight(value: Int) {
        maxVideoHeight = value
        prefs?.edit()?.putInt(K_MAX_VIDEO_HEIGHT, value)?.apply()
        notifyChanged()
    }

    fun updateSkipSilence(value: Boolean) {
        skipSilence = value
        prefs?.edit()?.putBoolean(K_SKIP_SILENCE, value)?.apply()
        notifyChanged()
    }

    fun updatePlaybackSpeed(value: Float) {
        playbackSpeed = value
        prefs?.edit()?.putFloat(K_SPEED, value)?.apply()
        notifyChanged()
    }

    fun updateDebugLogs(value: Boolean) {
        debugLogs = value
        prefs?.edit()?.putBoolean(K_DEBUG_LOGS, value)?.apply()
        notifyChanged()
    }

    fun updateResumeOnHeadphones(value: Boolean) {
        resumeOnHeadphones = value
        prefs?.edit()?.putBoolean(K_RESUME_HEADPHONES, value)?.apply()
        notifyChanged()
    }

    fun updateAutoplay(value: Boolean) {
        if (autoplay == value) return
        autoplay = value
        prefs?.edit()?.putBoolean(K_AUTOPLAY, value)?.apply()
        runCatching { PlaybackQueue.setAutoplayEnabled(value) }
        notifyChanged()
    }

    fun updateGaplessPlayback(value: Boolean) {
        if (gaplessPlayback == value) return
        gaplessPlayback = value
        prefs?.edit()?.putBoolean(K_GAPLESS, value)?.apply()
        notifyChanged()
    }

    fun updateCrossfadeSeconds(value: Int) {
        val clamped = value.coerceIn(0, 12)
        if (crossfadeSeconds == clamped) return
        crossfadeSeconds = clamped
        prefs?.edit()?.putInt(K_CROSSFADE_SECONDS, clamped)?.apply()
        notifyChanged()
    }

    fun updatePodcastVideoPreview(value: Boolean) {
        if (podcastVideoPreview == value) return
        podcastVideoPreview = value
        prefs?.edit()?.putBoolean(K_PODCAST_VIDEO_PREVIEW, value)?.apply()
        notifyChanged()
    }

    fun updatePodcastPreviewOnMetered(value: Boolean) {
        if (podcastPreviewOnMetered == value) return
        podcastPreviewOnMetered = value
        prefs?.edit()?.putBoolean(K_PODCAST_PREVIEW_METERED, value)?.apply()
        notifyChanged()
    }

    fun addListener(listener: () -> Unit): () -> Unit {
        listeners.add(listener)
        return { listeners.remove(listener) }
    }

    private fun notifyChanged() {
        publishActiveProfile()
        listeners.forEach { it() }
    }
}

@OptIn(UnstableApi::class)
object CacheTools {
    private var mediaCache: Cache? = null
    private var mediaCacheDir: File? = null

    fun register(cache: Cache, dir: File) {
        mediaCache = cache
        mediaCacheDir = dir
    }

    fun sizeBytes(context: Context): Long = dirSize(context.cacheDir)

    fun clear(context: Context) {
        mediaCache?.let { cache ->
            cache.keys.toList().forEach { key ->
                runCatching { cache.removeResource(key) }
            }
        }
        val keep = mediaCacheDir?.canonicalPath
        context.cacheDir.listFiles()?.forEach { f ->
            val path = runCatching { f.canonicalPath }.getOrNull() ?: return@forEach
            if (keep != null && (keep == path || keep.startsWith(path + File.separator))) {
                return@forEach
            }
            f.deleteRecursively()
        }
    }

    private fun dirSize(dir: File): Long =
        dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
}

fun formatBytes(bytes: Long): String {
    if (bytes < 1024) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024) return "%.0f KB".format(kb)
    val mb = kb / 1024.0
    if (mb < 1024) return "%.1f MB".format(mb)
    return "%.2f GB".format(mb / 1024.0)
}