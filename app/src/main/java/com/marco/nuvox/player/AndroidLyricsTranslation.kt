package com.marco.nuvox.player

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.google.android.gms.tasks.Task
import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.common.model.RemoteModelManager
import com.google.mlkit.nl.languageid.LanguageIdentification
import com.google.mlkit.nl.translate.TranslateRemoteModel
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.TranslatorOptions
import java.io.File
import java.util.concurrent.Executor
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull

internal class AndroidLyricsTranslation(private val context: Context) : LyricsTranslationEngine {
    override val cacheNamespace = "ml-kit-17.0.3"
    override val languages = listOf("es", "en", "pt", "fr", "it", "de", "ja", "ko")

    override suspend fun detectLanguage(sample: String): String? {
        val identifier = LanguageIdentification.getClient()
        return try {
            identifier.identifyLanguage(sample).awaitResult().substringBefore('-').takeUnless { it == "und" }
        } finally {
            identifier.close()
        }
    }

    override suspend fun translateLines(lines: List<String>, source: String, target: String): List<String> =
        AndroidLyricsModels.access.withLock {
            val models = RemoteModelManager.getInstance()
            val missing = listOf(source, target).distinct().filterNot { it == "en" }
                .map { TranslateRemoteModel.Builder(it).build() }
                .filterNot { models.isModelDownloaded(it).awaitResult() }
            if (missing.isNotEmpty()) {
                if (!hasInternetWifi()) {
                    throw LyricsTranslationUnavailable("Conectate a Wi‑Fi para descargar el modelo y reintenta.")
                }
                val conditions = DownloadConditions.Builder().requireWifi().build()
                val downloaded = withTimeoutOrNull(90_000) {
                    missing.forEach { model -> models.download(model, conditions).awaitResult() }
                    true
                }
                if (downloaded == null) {
                    throw LyricsTranslationUnavailable("La descarga del modelo sigue pendiente. Reintenta en unos minutos.")
                }
            }
            val options = TranslatorOptions.Builder().setSourceLanguage(source).setTargetLanguage(target).build()
            val translator = Translation.getClient(options)
            try {
                lines.map { translator.translate(it).awaitResult() }
            } finally {
                translator.close()
            }
        }

    private fun hasInternetWifi(): Boolean {
        val manager = context.getSystemService(ConnectivityManager::class.java) ?: return false
        val capabilities = manager.getNetworkCapabilities(manager.activeNetwork) ?: return false
        return capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) &&
            capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }
}

internal object AndroidLyricsModels {
    val access = Mutex()

    suspend fun downloaded(): List<String> = RemoteModelManager.getInstance()
        .getDownloadedModels(TranslateRemoteModel::class.java).awaitResult()
        .map { it.language }.filterNot { it == "en" }.distinct().sorted()

    suspend fun delete(language: String) {
        require(language != "en")
        access.withLock {
            RemoteModelManager.getInstance()
                .deleteDownloadedModel(TranslateRemoteModel.Builder(language).build()).awaitResult()
        }
    }
}

private val taskExecutor = Executor { it.run() }

private suspend fun <T> Task<T>.awaitResult(): T = suspendCancellableCoroutine { continuation ->
    addOnCompleteListener(taskExecutor) { task ->
        if (task.isCanceled) continuation.cancel()
        else if (task.isSuccessful) continuation.resume(task.result)
        else continuation.resumeWithException(task.exception ?: IllegalStateException("Falló ML Kit"))
    }
}

private var translator: LyricsTranslator? = null

@Synchronized
internal fun androidLyricsTranslator(context: Context): LyricsTranslator =
    translator ?: LyricsTranslator(
        AndroidLyricsTranslation(context.applicationContext),
        LyricsTranslationCache(File(context.cacheDir, "lyrics-translations"))
    ).also { translator = it }
