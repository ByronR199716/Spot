package com.marco.nuvox.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import java.io.File

/**
 * Fábrica común de DataStore por nombre de archivo (reemplaza a los
 * `preferencesDataStore(name = ...)` atados a Context de cada store).
 *
 * - Un solo DataStore por nombre en todo el proceso (DataStore no admite
 *   dos instancias activas sobre el mismo archivo).
 * - Android: el archivo es EL MISMO que usaba `preferencesDataStore`:
 *   `<filesDir>/datastore/<nombre>.preferences_pb`. Los datos del teléfono
 *   no se pierden. La carpeta se deduce del `context` que ya reciben los
 *   stores (se pide `getApplicationContext().getFilesDir()` sin importar
 *   clases de Android, para que :core siga siendo Kotlin/JVM puro).
 * - PC: pasar una carpeta (`File`) como `context`, o fijar [baseDir] una vez
 *   al arrancar (ej. `%APPDATA%\Nuvox\datastore`).
 */
object NuvoxDataStores {

    /** Carpeta donde viven los archivos. Si es null, se deduce del context. */
    @Volatile
    var baseDir: File? = null

    private val lock = Any()
    private val stores = HashMap<String, DataStore<Preferences>>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun get(context: Any, name: String): DataStore<Preferences> = synchronized(lock) {
        stores.getOrPut(name) {
            val dir = resolveDir(context)
            PreferenceDataStoreFactory.create(
                scope = scope,
                produceFile = { File(dir, "$name.preferences_pb") }
            )
        }
    }

    private fun resolveDir(context: Any): File {
        baseDir?.let { return it }
        val dir = if (context is File) context else androidDatastoreDir(context)
        dir.mkdirs()
        baseDir = dir
        return dir
    }

    private fun androidDatastoreDir(context: Any): File {
        try {
            val appContext = context.javaClass.getMethod("getApplicationContext").invoke(context) ?: context
            val filesDir = appContext.javaClass.getMethod("getFilesDir").invoke(appContext) as File
            return File(filesDir, "datastore")
        } catch (e: Exception) {
            throw IllegalStateException(
                "NuvoxDataStores: no se pudo deducir la carpeta de datos. " +
                    "Pasá un Context de Android, una carpeta (File) o fijá NuvoxDataStores.baseDir.", e
            )
        }
    }
}
