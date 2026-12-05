package id.penjagaanak.core.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/** Profil orang tua di perangkat ini. Kosong = belum pairing. */
data class ParentProfile(
    val displayName: String? = null,
    val childId: String? = null,
    val childName: String? = null,
) {
    /** Sudah terhubung dengan perangkat anak? */
    val isPaired: Boolean get() = !childId.isNullOrBlank()
}

/**
 * Menyimpan profil orang tua secara lokal.
 *
 * Catatan keamanan: hanya berisi nama panggilan dan ID anak (bukan rahasia).
 * Token sesi tidak disimpan di sini — lihat SECURITY-PRIVACY.md.
 */
interface ProfileStore {
    val profile: Flow<ParentProfile>
    suspend fun setDisplayName(name: String?)
    suspend fun setChild(childId: String?, childName: String?)
    suspend fun clear()
}

private val Context.profileDataStore: DataStore<Preferences> by preferencesDataStore(name = "profil_orangtua")

@Singleton
class DataStoreProfileStore @Inject constructor(
    private val context: Context,
) : ProfileStore {

    private val displayNameKey = stringPreferencesKey("display_name")
    private val childIdKey = stringPreferencesKey("child_id")
    private val childNameKey = stringPreferencesKey("child_name")

    override val profile: Flow<ParentProfile> = context.profileDataStore.data.map { prefs ->
        ParentProfile(
            displayName = prefs[displayNameKey]?.takeIf { it.isNotBlank() },
            childId = prefs[childIdKey]?.takeIf { it.isNotBlank() },
            childName = prefs[childNameKey]?.takeIf { it.isNotBlank() },
        )
    }

    override suspend fun setDisplayName(name: String?) {
        context.profileDataStore.edit { prefs ->
            val trimmed = name?.trim()
            if (trimmed.isNullOrEmpty()) prefs.remove(displayNameKey) else prefs[displayNameKey] = trimmed
        }
    }

    override suspend fun setChild(childId: String?, childName: String?) {
        context.profileDataStore.edit { prefs ->
            val id = childId?.trim()
            if (id.isNullOrEmpty()) prefs.remove(childIdKey) else prefs[childIdKey] = id
            val name = childName?.trim()
            if (name.isNullOrEmpty()) prefs.remove(childNameKey) else prefs[childNameKey] = name
        }
    }

    override suspend fun clear() {
        context.profileDataStore.edit { it.clear() }
    }
}
