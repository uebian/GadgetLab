package me.bocheng.gadgetlab.settings

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.preferencesDataStore
import java.io.IOException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map

private val Context.appSettingsDataStore by preferencesDataStore(
    name = "settings",
)

data class AppSettings(
    val showNonDefaultAospGadgets: Boolean = false,
)

class AppSettingsStore(context: Context) {
    private val dataStore = context.appSettingsDataStore

    val settings: Flow<AppSettings> = dataStore.data
        .catch { error ->
            if (error is IOException) emit(emptyPreferences()) else throw error
        }
        .map { preferences ->
            AppSettings(
                showNonDefaultAospGadgets =
                    preferences[SHOW_NON_DEFAULT_AOSP_GADGETS] ?: false,
            )
        }

    suspend fun setShowNonDefaultAospGadgets(enabled: Boolean) {
        dataStore.edit { preferences ->
            preferences[SHOW_NON_DEFAULT_AOSP_GADGETS] = enabled
        }
    }

    private companion object {
        val SHOW_NON_DEFAULT_AOSP_GADGETS =
            booleanPreferencesKey("show_non_default_aosp_gadgets")
    }
}

fun shouldShowGadget(
    gadgetName: String,
    showNonDefaultAospGadgets: Boolean,
): Boolean = showNonDefaultAospGadgets || gadgetName == DEFAULT_AOSP_GADGET

const val DEFAULT_AOSP_GADGET = "g1"
