package com.smartbattery.admin

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.adminDataStore: DataStore<Preferences> by preferencesDataStore(name = "sba_admin")

/**
 * The Database secret lives ONLY here — in this phone's own DataStore.
 * It is never sent anywhere except to Firebase itself (as ?auth=),
 * never written to a file, and never logged.
 */
class AdminStore(private val context: Context) {

    private object Keys {
        val SECRET = stringPreferencesKey("admin_secret")
    }

    /** The saved secret, or null when none was entered yet. */
    val secret: Flow<String?> = context.adminDataStore.data.map { prefs ->
        prefs[Keys.SECRET]?.takeIf { it.isNotBlank() }
    }

    /**
     * Reads the secret straight from DataStore (suspend). Use this
     * inside save/load calls — the ViewModel's `secret` StateFlow can
     * lag behind DataStore, and reading it made "সেভ করো" /
     * "বর্তমান মান পড়ো" silently do nothing when it was still null.
     */
    suspend fun getSecret(): String? = secret.first()

    suspend fun saveSecret(secret: String) {
        context.adminDataStore.edit { it[Keys.SECRET] = secret.trim() }
    }

    suspend fun clearSecret() {
        context.adminDataStore.edit { it.remove(Keys.SECRET) }
    }
}
