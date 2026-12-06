package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.dsp.DspEngine
import com.example.model.CustomPlaylist
import com.example.model.EqPreset
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private val Context.sonicRadarDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "sonic_radar_prefs"
)

data class SonicRadarSettings(
    val eqEnabled: Boolean = true,
    val limiterEnabled: Boolean = true,
    val activePresetName: String = "Flat",
    val preampDb: Float = 0f,
    val bandsDb: List<Float> = List(10) { 0f },
    val customPresets: List<EqPreset> = emptyList(),
    val visualizerEnabled: Boolean = true,
    val demucsApiUrl: String = "",
    val customPlaylists: List<CustomPlaylist> = emptyList()
)

class PreferencesRepository(private val context: Context) {

    private val json = Json { ignoreUnknownKeys = true }

    private object Keys {
        val EQ_ENABLED = booleanPreferencesKey("eq_enabled")
        val LIMITER_ENABLED = booleanPreferencesKey("limiter_enabled")
        val ACTIVE_PRESET = stringPreferencesKey("active_preset_name")
        val PREAMP_DB = floatPreferencesKey("preamp_db")
        val BANDS_JSON = stringPreferencesKey("bands_db_json")
        val CUSTOM_PRESETS_JSON = stringPreferencesKey("custom_presets_json")
        val VISUALIZER_ENABLED = booleanPreferencesKey("visualizer_enabled")
        val DEMUCS_API_URL = stringPreferencesKey("demucs_api_url")
        val PLAYLISTS_JSON = stringPreferencesKey("custom_playlists_json")
    }

    val settingsFlow: Flow<SonicRadarSettings> = context.sonicRadarDataStore.data.map { prefs ->
        val bandsList = prefs[Keys.BANDS_JSON]?.let { raw ->
            runCatching { json.decodeFromString<List<Float>>(raw) }.getOrNull()
        }?.takeIf { it.size == 10 } ?: List(10) { 0f }

        val customPresets = prefs[Keys.CUSTOM_PRESETS_JSON]?.let { raw ->
            runCatching { json.decodeFromString<List<EqPreset>>(raw) }.getOrNull()
        } ?: emptyList()

        val playlists = prefs[Keys.PLAYLISTS_JSON]?.let { raw ->
            runCatching { json.decodeFromString<List<CustomPlaylist>>(raw) }.getOrNull()
        } ?: emptyList()

        SonicRadarSettings(
            eqEnabled = prefs[Keys.EQ_ENABLED] ?: true,
            limiterEnabled = prefs[Keys.LIMITER_ENABLED] ?: true,
            activePresetName = prefs[Keys.ACTIVE_PRESET] ?: DspEngine.BUILT_IN_PRESETS.first().name,
            preampDb = prefs[Keys.PREAMP_DB] ?: 0f,
            bandsDb = bandsList,
            customPresets = customPresets,
            visualizerEnabled = prefs[Keys.VISUALIZER_ENABLED] ?: true,
            demucsApiUrl = prefs[Keys.DEMUCS_API_URL] ?: "",
            customPlaylists = playlists
        )
    }

    suspend fun saveEqState(
        eqEnabled: Boolean,
        limiterEnabled: Boolean,
        presetName: String,
        preampDb: Float,
        bandsDb: List<Float>
    ) {
        context.sonicRadarDataStore.edit { prefs ->
            prefs[Keys.EQ_ENABLED] = eqEnabled
            prefs[Keys.LIMITER_ENABLED] = limiterEnabled
            prefs[Keys.ACTIVE_PRESET] = presetName
            prefs[Keys.PREAMP_DB] = preampDb
            prefs[Keys.BANDS_JSON] = json.encodeToString(bandsDb)
        }
    }

    suspend fun saveCustomPreset(preset: EqPreset) {
        context.sonicRadarDataStore.edit { prefs ->
            val current = prefs[Keys.CUSTOM_PRESETS_JSON]?.let {
                runCatching { json.decodeFromString<List<EqPreset>>(it) }.getOrNull()
            } ?: emptyList()
            val updated = current.filterNot { it.name.equals(preset.name, ignoreCase = true) } +
                preset.copy(isBuiltIn = false)
            prefs[Keys.CUSTOM_PRESETS_JSON] = json.encodeToString(updated)
            prefs[Keys.ACTIVE_PRESET] = preset.name
            prefs[Keys.PREAMP_DB] = preset.preampDb
            prefs[Keys.BANDS_JSON] = json.encodeToString(preset.bandsDb)
        }
    }

    suspend fun deleteCustomPreset(name: String) {
        context.sonicRadarDataStore.edit { prefs ->
            val current = prefs[Keys.CUSTOM_PRESETS_JSON]?.let {
                runCatching { json.decodeFromString<List<EqPreset>>(it) }.getOrNull()
            } ?: emptyList()
            val updated = current.filterNot { it.name == name }
            prefs[Keys.CUSTOM_PRESETS_JSON] = json.encodeToString(updated)
        }
    }

    suspend fun setVisualizerEnabled(enabled: Boolean) {
        context.sonicRadarDataStore.edit { prefs ->
            prefs[Keys.VISUALIZER_ENABLED] = enabled
        }
    }

    suspend fun setDemucsApiUrl(url: String) {
        context.sonicRadarDataStore.edit { prefs ->
            prefs[Keys.DEMUCS_API_URL] = url.trim()
        }
    }

    suspend fun saveCustomPlaylists(playlists: List<CustomPlaylist>) {
        context.sonicRadarDataStore.edit { prefs ->
            prefs[Keys.PLAYLISTS_JSON] = json.encodeToString(playlists)
        }
    }
}
