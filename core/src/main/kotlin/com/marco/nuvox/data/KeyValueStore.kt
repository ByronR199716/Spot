package com.marco.nuvox.data

import com.marco.nuvox.util.PlatformLog
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.jsonObject
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/**
 * Almacén clave-valor mínimo, independiente de Android. Lo usan los stores que
 * antes dependían de SharedPreferences (hoy: EpisodeProgressStore).
 *
 * - Android: `AndroidKeyValueStore` (en :app) envuelve SharedPreferences con el
 *   MISMO nombre de archivo de siempre, así los datos del teléfono se conservan.
 * - PC: [JsonFileKeyValueStore] guarda un archivo `<nombre>.json`.
 */
// Lote E: clave compartida para el filtro de contenido explícito (uso escolar)
const val KEY_FILTER_EXPLICIT_CONTENT = "filterExplicitContent"

interface KeyValueEditor {
    fun putString(key: String, value: String)
    fun putBoolean(key: String, value: Boolean)
    fun remove(key: String)
    /** Ojo: en SharedPreferences, `clear` se aplica antes que los `put` del mismo `edit`. */
    fun clear()
}

interface KeyValueStore {
    fun getString(key: String): String?
    fun getBoolean(key: String, default: Boolean): Boolean
    /** Todas las entradas cuyo valor es texto. */
    fun getAllStrings(): Map<String, String>
    /** Aplica todos los cambios del bloque juntos (un solo guardado). */
    fun edit(block: KeyValueEditor.() -> Unit)
}

/**
 * Fábrica de [KeyValueStore] por nombre.
 *
 * - Android: [factory] se configura en `AppSettings.init` (recibe el Context).
 * - PC: pasar una carpeta (`File`) como `context`, o fijar [baseDir] al arrancar
 *   (ej. `%APPDATA%\Nuvox\prefs`). Se crea `<carpeta>\<nombre>.json`.
 */
object KeyValueStores {
    @Volatile
    var factory: ((context: Any, name: String) -> KeyValueStore)? = null

    @Volatile
    var baseDir: File? = null

    private val fileStores = HashMap<String, KeyValueStore>()

    fun get(context: Any, name: String): KeyValueStore {
        (context as? File)?.let { return fileStore(File(it, "$name.json")) }
        factory?.let { return it(context, name) }
        baseDir?.let { return fileStore(File(it, "$name.json")) }
        throw IllegalStateException(
            "KeyValueStores sin configurar: en Android falta AppSettings.init(); en PC pasar una carpeta o fijar baseDir"
        )
    }

    // Una sola instancia por archivo: guarda el estado en memoria.
    private fun fileStore(file: File): KeyValueStore = synchronized(fileStores) {
        fileStores.getOrPut(file.absoluteFile.path) { JsonFileKeyValueStore(file) }
    }
}

/** Implementación para PC: un archivo JSON con valores de texto o booleanos. */
class JsonFileKeyValueStore(private val file: File) : KeyValueStore {
    private val lock = Any()
    private var data: MutableMap<String, JsonPrimitive>? = null

    // Siempre llamar dentro de synchronized(lock).
    private fun load(): MutableMap<String, JsonPrimitive> {
        data?.let { return it }
        val map = LinkedHashMap<String, JsonPrimitive>()
        if (file.exists()) {
            try {
                val obj = Json.parseToJsonElement(file.readText(Charsets.UTF_8)).jsonObject
                for ((k, v) in obj) {
                    if (v is JsonPrimitive && v !is JsonNull) map[k] = v
                }
            } catch (e: Exception) {
                PlatformLog.e("NuvoxKeyValue", "Archivo ilegible (${file.name}), se aparta y se empieza vacío: ${e.message}")
                runCatching { file.renameTo(File(file.path + ".corrupto")) }
                map.clear()
            }
        }
        data = map
        return map
    }

    override fun getString(key: String): String? = synchronized(lock) {
        val p = load()[key]
        if (p != null && p.isString) p.content else null
    }

    override fun getBoolean(key: String, default: Boolean): Boolean = synchronized(lock) {
        val p = load()[key]
        if (p != null && !p.isString) p.booleanOrNull ?: default else default
    }

    override fun getAllStrings(): Map<String, String> = synchronized(lock) {
        load().filterValues { it.isString }.mapValues { it.value.content }
    }

    override fun edit(block: KeyValueEditor.() -> Unit) {
        synchronized(lock) {
            val map = load()
            val editor = object : KeyValueEditor {
                override fun putString(key: String, value: String) { map[key] = JsonPrimitive(value) }
                override fun putBoolean(key: String, value: Boolean) { map[key] = JsonPrimitive(value) }
                override fun remove(key: String) { map.remove(key) }
                override fun clear() { map.clear() }
            }
            editor.block()
            save(map)
        }
    }

    private fun save(map: Map<String, JsonPrimitive>) {
        try {
            file.absoluteFile.parentFile?.mkdirs()
            val tmp = File(file.path + ".tmp")
            tmp.writeText(JsonObject(map).toString(), Charsets.UTF_8)
            Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING)
        } catch (e: Exception) {
            PlatformLog.e("NuvoxKeyValue", "No se pudo guardar ${file.name}: ${e.message}")
        }
    }
}
