package com.marco.nuvoxtube

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

data class SavedTubeAccount(
    val id: String,
    val name: String,
    val handle: String = "",
    val photoUrl: String = "",
    val cookie: String
) {
    fun toProfile(): TubeAccountProfile = TubeAccountProfile(
        name = name.ifBlank { TubeAccountStore.DEFAULT_ACCOUNT_NAME },
        handle = handle,
        photoUrl = photoUrl
    )
}

internal class TubeAccountStore(context: Context) {

    private val storage = TubeSessionStorage(context.applicationContext)

    fun getAccounts(): List<SavedTubeAccount> {
        val raw = storage.getString(KEY_ACCOUNTS).orEmpty()
        if (raw.isBlank()) return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            buildList {
                for (i in 0 until array.length()) {
                    val obj = array.optJSONObject(i) ?: continue
                    val id = obj.optString("id").trim()
                    val cookie = obj.optString("cookie").trim()
                    if (id.isNotEmpty() && cookie.isNotEmpty()) {
                        add(
                            SavedTubeAccount(
                                id = id,
                                name = obj.optString("name").trim().ifBlank { DEFAULT_ACCOUNT_NAME },
                                handle = obj.optString("handle").trim(),
                                photoUrl = obj.optString("photoUrl").trim(),
                                cookie = cookie
                            )
                        )
                    }
                }
            }
        }.getOrDefault(emptyList())
    }

    fun getActiveAccountId(): String? = storage.getString(KEY_ACTIVE_ID)?.trim()?.takeIf { it.isNotEmpty() }

    fun getActiveAccount(): SavedTubeAccount? {
        val accounts = getAccounts()
        if (accounts.isEmpty()) return null
        val activeId = getActiveAccountId() ?: return null
        return accounts.firstOrNull { it.id == activeId }
    }

    fun setActiveAccountId(id: String?) {
        if (id.isNullOrBlank()) {
            storage.remove(KEY_ACTIVE_ID)
        } else {
            storage.putString(KEY_ACTIVE_ID, id.trim())
        }
    }

    fun findById(id: String): SavedTubeAccount? = getAccounts().firstOrNull { it.id == id }

    /**
     * Migra una sesión única previa (almacenada en YTMusicApi / SharedPreferences legacy)
     * cuando aún no existen cuentas guardadas en [TubeAccountStore], y garantiza que
     * [getActiveAccountId] apunte a una cuenta válida si ya había cuentas registradas.
     */
    fun migrateLegacySessionIfNeeded(
        legacyCookie: String?,
        legacyName: String?,
        legacyHandle: String?,
        legacyPhotoUrl: String?
    ): List<SavedTubeAccount> {
        val existing = getAccounts()
        val cleanCookie = legacyCookie?.trim().orEmpty()
        if (existing.isNotEmpty()) {
            val activeId = getActiveAccountId()
            if (activeId != null && existing.none { it.id == activeId }) {
                val matched = cleanCookie.takeIf { it.isNotEmpty() }
                    ?.let { cookie -> existing.firstOrNull { it.cookie == cookie } }
                    ?: existing.first()
                setActiveAccountId(matched.id)
            } else if (activeId == null && cleanCookie.isNotEmpty()) {
                val matched = existing.firstOrNull { it.cookie == cleanCookie }
                if (matched != null) {
                    setActiveAccountId(matched.id)
                } else {
                    return upsertAccount(
                        SavedTubeAccount(
                            id = UUID.randomUUID().toString(),
                            name = legacyName?.trim().orEmpty().ifBlank { DEFAULT_ACCOUNT_NAME },
                            handle = legacyHandle?.trim().orEmpty(),
                            photoUrl = legacyPhotoUrl?.trim().orEmpty(),
                            cookie = cleanCookie
                        ),
                        makeActive = true
                    )
                }
            }
            return existing
        }

        if (cleanCookie.isEmpty()) return emptyList()

        val migrated = SavedTubeAccount(
            id = UUID.randomUUID().toString(),
            name = legacyName?.trim().orEmpty().ifBlank { DEFAULT_ACCOUNT_NAME },
            handle = legacyHandle?.trim().orEmpty(),
            photoUrl = legacyPhotoUrl?.trim().orEmpty(),
            cookie = cleanCookie
        )
        return upsertAccount(migrated, makeActive = true)
    }

    fun upsertAccount(account: SavedTubeAccount, makeActive: Boolean = true): List<SavedTubeAccount> {
        val current = getAccounts().toMutableList()
        val matchingIndices = current.indices.filter { idx -> isSameAccount(current[idx], account) }

        val merged: SavedTubeAccount
        if (matchingIndices.isNotEmpty()) {
            val firstIndex = matchingIndices.first()
            val matches = matchingIndices.map { current[it] }
            val primary = matches.first()

            val incomingName = account.name.trim()
            val resolvedName = incomingName.takeIf { it.isNotEmpty() && it != DEFAULT_ACCOUNT_NAME }
                ?: matches.firstNotNullOfOrNull {
                    it.name.trim().takeIf { n -> n.isNotEmpty() && n != DEFAULT_ACCOUNT_NAME }
                }
                ?: incomingName.ifBlank { primary.name.ifBlank { DEFAULT_ACCOUNT_NAME } }

            val resolvedHandle = account.handle.trim().ifBlank {
                matches.firstNotNullOfOrNull { it.handle.trim().takeIf(String::isNotEmpty) }.orEmpty()
            }
            val resolvedPhoto = account.photoUrl.trim().ifBlank {
                matches.firstNotNullOfOrNull { it.photoUrl.trim().takeIf(String::isNotEmpty) }.orEmpty()
            }
            val resolvedCookie = account.cookie.trim().ifBlank { primary.cookie }

            merged = SavedTubeAccount(
                id = primary.id,
                name = resolvedName,
                handle = resolvedHandle,
                photoUrl = resolvedPhoto,
                cookie = resolvedCookie
            )
            current[firstIndex] = merged
            for (dupIndex in matchingIndices.drop(1).asReversed()) {
                current.removeAt(dupIndex)
            }
        } else {
            merged = SavedTubeAccount(
                id = account.id.trim().ifBlank { UUID.randomUUID().toString() },
                name = account.name.trim().ifBlank { DEFAULT_ACCOUNT_NAME },
                handle = account.handle.trim(),
                photoUrl = account.photoUrl.trim(),
                cookie = account.cookie.trim()
            )
            current.add(merged)
        }

        saveAccounts(current)
        if (makeActive) setActiveAccountId(merged.id)
        return current.toList()
    }

    fun removeAccount(id: String): List<SavedTubeAccount> {
        val wasActive = getActiveAccountId() == id
        val updated = getAccounts().filterNot { it.id == id }
        saveAccounts(updated)
        if (wasActive) {
            setActiveAccountId(updated.firstOrNull()?.id)
        } else if (updated.isEmpty()) {
            setActiveAccountId(null)
        }
        return updated
    }

    private fun isSameAccount(existing: SavedTubeAccount, incoming: SavedTubeAccount): Boolean {
        if (existing.id.isNotBlank() && existing.id == incoming.id) return true
        if (incoming.handle.isNotBlank() && existing.handle.equals(incoming.handle.trim(), ignoreCase = true)) {
            return true
        }
        if (incoming.cookie.isNotBlank() && existing.cookie == incoming.cookie.trim()) return true
        return false
    }

    private fun saveAccounts(accounts: List<SavedTubeAccount>) {
        if (accounts.isEmpty()) {
            storage.remove(KEY_ACCOUNTS)
            return
        }
        val array = JSONArray()
        accounts.forEach { acc ->
            array.put(
                JSONObject().apply {
                    put("id", acc.id)
                    put("name", acc.name)
                    put("handle", acc.handle)
                    put("photoUrl", acc.photoUrl)
                    put("cookie", acc.cookie)
                }
            )
        }
        storage.putString(KEY_ACCOUNTS, array.toString())
    }

    companion object {
        internal const val DEFAULT_ACCOUNT_NAME = "Cuenta de YouTube"
        private const val KEY_ACCOUNTS = "tube_saved_accounts_v1"
        private const val KEY_ACTIVE_ID = "tube_active_account_id_v1"
    }
}
