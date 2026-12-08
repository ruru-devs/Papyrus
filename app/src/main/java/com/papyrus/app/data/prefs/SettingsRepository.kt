package com.papyrus.app.data.prefs

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.papyrus.app.model.ReaderPreferences
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private val Context.dataStore by preferencesDataStore(name = "papyrus_settings")

data class AuthSession(
    val serverUrl: String = "",
    val token: String = "",
    val username: String = "",
    val role: String = "user",
    val avatarBase64: String = ""
) {
    val isSignedIn: Boolean get() = token.isNotBlank() && username.isNotBlank()
    val isRoot: Boolean get() = role.equals("root", ignoreCase = true)
}

class SettingsRepository(private val context: Context) {

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    private object Keys {
        val READER_PREFS = stringPreferencesKey("reader_prefs_json")
        val LAST_DOC_ID = stringPreferencesKey("last_opened_doc_id")
        val SERVER_URL = stringPreferencesKey("server_url")
        val AUTH_TOKEN = stringPreferencesKey("auth_token")
        val AUTH_USER = stringPreferencesKey("auth_username")
        val AUTH_ROLE = stringPreferencesKey("auth_role")
        val AUTH_AVATAR = stringPreferencesKey("auth_avatar")
        val FOLDER_URIS = stringSetPreferencesKey("library_folder_uris")
        val GROUP_SHARE_MAP = stringPreferencesKey("group_note_sharing_json")
    }

    val readerPreferencesFlow: Flow<ReaderPreferences> = context.dataStore.data.map { prefs ->
        prefs[Keys.READER_PREFS]?.let {
            runCatching { json.decodeFromString<ReaderPreferences>(it) }.getOrNull()
        } ?: ReaderPreferences()
    }

    val authSessionFlow: Flow<AuthSession> = context.dataStore.data.map { prefs ->
        val storedUrl = prefs[Keys.SERVER_URL].orEmpty()
        AuthSession(
            serverUrl = storedUrl.ifBlank { com.papyrus.app.AppContainer.DEFAULT_SERVER_URL },
            token = prefs[Keys.AUTH_TOKEN].orEmpty(),
            username = prefs[Keys.AUTH_USER].orEmpty(),
            role = prefs[Keys.AUTH_ROLE] ?: "user",
            avatarBase64 = prefs[Keys.AUTH_AVATAR].orEmpty()
        )
    }

    val lastOpenedDocIdFlow: Flow<String?> = context.dataStore.data.map { it[Keys.LAST_DOC_ID] }

    val folderUrisFlow: Flow<Set<String>> = context.dataStore.data.map { it[Keys.FOLDER_URIS] ?: emptySet() }

    val groupNoteSharingFlow: Flow<Map<String, Boolean>> = context.dataStore.data.map { prefs ->
        prefs[Keys.GROUP_SHARE_MAP]?.let {
            runCatching { json.decodeFromString<Map<String, Boolean>>(it) }.getOrNull()
        } ?: emptyMap()
    }

    suspend fun getReaderPreferences(): ReaderPreferences = readerPreferencesFlow.first()

    suspend fun updateReaderPreferences(transform: (ReaderPreferences) -> ReaderPreferences) {
        context.dataStore.edit { prefs ->
            val current = prefs[Keys.READER_PREFS]?.let {
                runCatching { json.decodeFromString<ReaderPreferences>(it) }.getOrNull()
            } ?: ReaderPreferences()
            prefs[Keys.READER_PREFS] = json.encodeToString(transform(current))
        }
    }

    suspend fun setLastOpenedDocId(docId: String?) {
        context.dataStore.edit { prefs ->
            if (docId == null) prefs.remove(Keys.LAST_DOC_ID) else prefs[Keys.LAST_DOC_ID] = docId
        }
    }

    suspend fun setServerUrl(url: String) {
        context.dataStore.edit { it[Keys.SERVER_URL] = url.trim() }
    }

    suspend fun setAuthSession(token: String, username: String, role: String, avatarBase64: String) {
        context.dataStore.edit {
            it[Keys.AUTH_TOKEN] = token
            it[Keys.AUTH_USER] = username
            it[Keys.AUTH_ROLE] = role
            it[Keys.AUTH_AVATAR] = avatarBase64
        }
    }

    suspend fun clearAuthSession() {
        context.dataStore.edit {
            it.remove(Keys.AUTH_TOKEN)
            it.remove(Keys.AUTH_USER)
            it.remove(Keys.AUTH_ROLE)
            it.remove(Keys.AUTH_AVATAR)
        }
    }

    suspend fun addFolderUri(uri: String) {
        context.dataStore.edit { prefs ->
            val next = (prefs[Keys.FOLDER_URIS] ?: emptySet()) + uri
            prefs[Keys.FOLDER_URIS] = next
        }
    }

    suspend fun removeFolderUri(uri: String) {
        context.dataStore.edit { prefs ->
            val next = (prefs[Keys.FOLDER_URIS] ?: emptySet()) - uri
            prefs[Keys.FOLDER_URIS] = next
        }
    }

    suspend fun setGroupAutoShareNotes(groupId: String, enabled: Boolean) {
        context.dataStore.edit { prefs ->
            val current = prefs[Keys.GROUP_SHARE_MAP]?.let {
                runCatching { json.decodeFromString<Map<String, Boolean>>(it) }.getOrNull()
            } ?: emptyMap()
            prefs[Keys.GROUP_SHARE_MAP] = json.encodeToString(current + (groupId to enabled))
        }
    }
}
