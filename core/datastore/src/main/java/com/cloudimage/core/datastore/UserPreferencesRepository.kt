package com.cloudimage.core.datastore

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStoreFile
import com.cloudimage.core.model.RotationSettings
import com.cloudimage.core.model.RotationTarget
import com.cloudimage.core.model.ThemeMode
import com.cloudimage.core.model.UserPreferences
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

private object PreferencesKeys {
    val SFW_ONLY = booleanPreferencesKey("sfw_only")
    val DYNAMIC_COLORS = booleanPreferencesKey("dynamic_colors_enabled")
    val GRID_COLUMNS = intPreferencesKey("grid_columns")
    val ONBOARDING_COMPLETED = booleanPreferencesKey("onboarding_completed")
    val PROVIDER_KEY_IDS = stringSetPreferencesKey("provider_key_ids")

    // Wallpaper auto-rotation (v1.0.3).
    val ROTATION_ENABLED = booleanPreferencesKey("rotation_enabled")
    val ROTATION_INTERVAL = intPreferencesKey("rotation_interval_minutes")
    val ROTATION_WIFI_ONLY = booleanPreferencesKey("rotation_wifi_only")
    val ROTATION_TARGET = stringPreferencesKey("rotation_target")
    val LAST_ROTATION_KEY = stringPreferencesKey("last_rotation_key")

    // Muzei source state (v1.0.4).
    val MUZEI_CURSOR = intPreferencesKey("muzei_cursor")
    val MUZEI_FEED_PAGE = intPreferencesKey("muzei_feed_page")

    // Browse feed source pinning (v1.0.6). Empty string = merged feed.
    val BROWSE_SOURCE_ID = stringPreferencesKey("browse_source_id")

    // Search history (v1.0.9): newline-joined, most recent first. The
    // field is single-line so a query can never contain the separator.
    val SEARCH_HISTORY = stringPreferencesKey("search_history")

    // UI-audit R16: one history per search scope. The browse tab's
    // source search reads SOURCES, the Search tab's web engine reads WEB.
    // The v1.0.9 key above IS the web scope's — a scope split that
    // migrated existing installs would have deleted a year of history,
    // so the original key stays the web ledger and only the sources
    // scope gets a new one. Same newline-joined format: recency is the
    // order, and the single-line field keeps a query from ever
    // containing the separator.
    val SOURCES_SEARCH_HISTORY = stringPreferencesKey("sources_search_history")

    // Per-extension enable/disable (v1.0.9 Part 3). An id in the set is
    // disabled — everything else (including never-seen ids) is enabled.
    val DISABLED_SOURCES = stringSetPreferencesKey("disabled_source_ids")

    // UI-audit R09: the apply target the user last picked in the viewer
    // ("HOME" / "LOCK" / "BOTH"), so the main button can apply there
    // directly next time. Stored by name; unknown values read as null.
    val LAST_APPLY_TARGET = stringPreferencesKey("last_apply_target")

    // UI-audit R11: the Appearance section's theme mode — "SYSTEM",
    // "LIGHT", "DARK" or "AMOLED", stored by name like the rotation
    // target. Unknown values read as SYSTEM.
    val THEME_MODE = stringPreferencesKey("theme_mode")
}

/** How many past searches survive; the newest replace the oldest. */
private const val SEARCH_HISTORY_LIMIT = 10

/** A stored search longer than this is trimmed — the field stays one glance long. */
private const val MAX_QUERY_LENGTH = 64

/** Collapses every whitespace run inside a query to single spaces. */
private val WHITESPACE = Regex("\\s+")

private const val PREFERENCES_FILE = "user_preferences"
private const val PROVIDER_KEY_PREFIX = "provider_key."

/**
 * Reads the rotation knobs out of a preferences snapshot. Unknown or stale
 * values (a cadence this build no longer offers, a target name from a
 * settings backup) degrade to defaults instead of crashing or blocking.
 */
private fun Preferences.toRotationSettings(): RotationSettings {
    val interval =
        this[PreferencesKeys.ROTATION_INTERVAL]
            ?.takeIf { it in RotationSettings.INTERVAL_CHOICES_MINUTES }
            ?: RotationSettings.DEFAULT_INTERVAL_MINUTES
    val target =
        this[PreferencesKeys.ROTATION_TARGET]
            ?.let { stored -> runCatching { RotationTarget.valueOf(stored) }.getOrNull() }
            ?: RotationTarget.HOME
    return RotationSettings(
        enabled = this[PreferencesKeys.ROTATION_ENABLED] ?: false,
        intervalMinutes = interval,
        wifiOnly = this[PreferencesKeys.ROTATION_WIFI_ONLY] ?: false,
        target = target,
    )
}

/**
 * Reads and writes user settings via Preferences DataStore.
 *
 * DataStore (the modern SharedPreferences replacement) writes asynchronously to
 * disk and exposes a [Flow], so the UI always reflects the latest persisted
 * state. A corrupted file degrades to defaults instead of crashing the app.
 */
@Singleton
class UserPreferencesRepository
    @Inject
    constructor(
        private val dataStore: DataStore<Preferences>,
    ) {
        /** Emits the current settings on subscribe and after every change. */
        val preferences: Flow<UserPreferences> =
            dataStore.data
                .catch { exception ->
                    if (exception is IOException) {
                        emit(emptyPreferences())
                    } else {
                        throw exception
                    }
                }.map { prefs ->
                    UserPreferences(
                        sfwOnly = prefs[PreferencesKeys.SFW_ONLY] ?: true,
                        dynamicColorsEnabled = prefs[PreferencesKeys.DYNAMIC_COLORS] ?: true,
                        gridColumns = prefs[PreferencesKeys.GRID_COLUMNS] ?: 2,
                        onboardingCompleted = prefs[PreferencesKeys.ONBOARDING_COMPLETED] ?: false,
                        rotation = prefs.toRotationSettings(),
                        browseSourceId = prefs[PreferencesKeys.BROWSE_SOURCE_ID].orEmpty(),
                        themeMode =
                            prefs[PreferencesKeys.THEME_MODE]
                                ?.let { stored -> runCatching { ThemeMode.valueOf(stored) }.getOrNull() }
                                ?: ThemeMode.SYSTEM,
                    )
                }

        suspend fun setSfwOnly(enabled: Boolean) {
            dataStore.edit { it[PreferencesKeys.SFW_ONLY] = enabled }
        }

        suspend fun setDynamicColorsEnabled(enabled: Boolean) {
            dataStore.edit { it[PreferencesKeys.DYNAMIC_COLORS] = enabled }
        }

        /** UI-audit R11: the Appearance section's theme-mode choice. */
        suspend fun setThemeMode(mode: ThemeMode) {
            dataStore.edit { it[PreferencesKeys.THEME_MODE] = mode.name }
        }

        suspend fun setGridColumns(columns: Int) {
            dataStore.edit { it[PreferencesKeys.GRID_COLUMNS] = columns.coerceIn(minimumValue = 1, maximumValue = 4) }
        }

        /** Marks the first-run welcome flow as finished. Never un-finished. */
        suspend fun setOnboardingCompleted() {
            dataStore.edit { it[PreferencesKeys.ONBOARDING_COMPLETED] = true }
        }

        // ---- Browse feed source pinning (v1.0.6) ----

        /** Pins the browse feed to one source; null (or blank) clears the pin. */
        suspend fun setBrowseSourceId(sourceId: String?) {
            dataStore.edit {
                it[PreferencesKeys.BROWSE_SOURCE_ID] = sourceId.orEmpty()
            }
        }

        // ---- Search history (v1.0.9; scope split in UI-audit R16) ----

        /**
         * UI-audit R16: one search ledger per scope. The pre-R16 single
         * history is now the WEB scope's ledger (same stored key), so an
         * existing install keeps everything it ever searched on the Search
         * tab; the SOURCES scope starts empty — a term searched inside a
         * source was never what the web field should suggest, and the other
         * way round (F30).
         */
        enum class SearchScope {
            /** The Search tab's global web image engine. */
            WEB,

            /** The browse tab's search-inside-your-sources. */
            SOURCES,
        }

        /**
         * Past committed searches, most recent first, at
         * [SEARCH_HISTORY_LIMIT] entries. Blank entries never appear.
         *
         * Declared BEFORE the scoped [searchHistory] function on purpose:
         * the function reads [webSearchHistory], and a property
         * initializer that ran first would see it uninitialized.
         */
        private val webSearchHistory: Flow<List<String>> =
            dataStore.data
                .catch { exception ->
                    if (exception is IOException) {
                        emit(emptyPreferences())
                    } else {
                        throw exception
                    }
                }.map { prefs ->
                    prefs[PreferencesKeys.SEARCH_HISTORY]
                        ?.split('\n')
                        ?.filter { it.isNotBlank() }
                        .orEmpty()
                }

        val searchHistory: Flow<List<String>> = webSearchHistory

        /** The scoped ledger the two search models each call home (R16). */
        fun searchHistory(scope: SearchScope): Flow<List<String>> =
            when (scope) {
                SearchScope.WEB -> webSearchHistory
                SearchScope.SOURCES -> sourcesHistory
            }

        /** The sources scope's ledger — same format, same discipline, its own key. */
        private val sourcesHistory: Flow<List<String>> =
            dataStore.data
                .catch { exception ->
                    if (exception is IOException) {
                        emit(emptyPreferences())
                    } else {
                        throw exception
                    }
                }.map { prefs ->
                    prefs[PreferencesKeys.SOURCES_SEARCH_HISTORY]
                        ?.split('\n')
                        ?.filter { it.isNotBlank() }
                        .orEmpty()
                }

        /**
         * Records one committed search into [scope]'s ledger: moved to the
         * front, deduplicated, capped. Recording only happens on explicit
         * commits (IME submit, suggestion or history tap) — never per
         * keystroke, so the history reads as searches the user chose, not
         * prefixes they typed past.
         */
        suspend fun addSearchQuery(
            query: String,
            scope: SearchScope = SearchScope.WEB,
        ) {
            val normalized =
                query
                    .trim()
                    .replace('\n', ' ')
                    .replace(WHITESPACE, " ")
                    .take(MAX_QUERY_LENGTH)
            if (normalized.isEmpty()) return
            when (scope) {
                SearchScope.WEB -> addToWebHistory(normalized)
                SearchScope.SOURCES -> addToSourcesHistory(normalized)
            }
        }

        private suspend fun addToWebHistory(normalized: String) {
            dataStore.edit { prefs ->
                val current =
                    prefs[PreferencesKeys.SEARCH_HISTORY]
                        ?.split('\n')
                        ?.filter { it.isNotBlank() }
                        .orEmpty()
                prefs[PreferencesKeys.SEARCH_HISTORY] =
                    (listOf(normalized) + current.filter { it != normalized })
                        .take(SEARCH_HISTORY_LIMIT)
                        .joinToString(separator = "\n")
            }
        }

        private suspend fun addToSourcesHistory(normalized: String) {
            dataStore.edit { prefs ->
                val current =
                    prefs[PreferencesKeys.SOURCES_SEARCH_HISTORY]
                        ?.split('\n')
                        ?.filter { it.isNotBlank() }
                        .orEmpty()
                prefs[PreferencesKeys.SOURCES_SEARCH_HISTORY] =
                    (listOf(normalized) + current.filter { it != normalized })
                        .take(SEARCH_HISTORY_LIMIT)
                        .joinToString(separator = "\n")
            }
        }

        /** Clears one scope's stored searches; [clearSearchHistory] clears the web's. */
        suspend fun clearSearchHistory(scope: SearchScope = SearchScope.WEB) {
            dataStore.edit {
                it.remove(
                    when (scope) {
                        SearchScope.WEB -> PreferencesKeys.SEARCH_HISTORY
                        SearchScope.SOURCES -> PreferencesKeys.SOURCES_SEARCH_HISTORY
                    },
                )
            }
        }

        // ---- Per-extension enable/disable (v1.0.9 Part 3) ----

        /**
         * The disabled source ids. Absent means enabled — a source that
         * has never been toggled (fresh install, restored backup) starts
         * enabled without ever touching this set.
         */
        val disabledSources: Flow<Set<String>> =
            dataStore.data
                .catch { exception ->
                    if (exception is IOException) {
                        emit(emptyPreferences())
                    } else {
                        throw exception
                    }
                }.map { it[PreferencesKeys.DISABLED_SOURCES].orEmpty() }

        /** Stores one source's enablement; disabling adds its id, enabling removes it. */
        suspend fun setSourceEnabled(
            sourceId: String,
            enabled: Boolean,
        ) {
            dataStore.edit { prefs ->
                val current = prefs[PreferencesKeys.DISABLED_SOURCES].orEmpty()
                prefs[PreferencesKeys.DISABLED_SOURCES] =
                    if (enabled) current - sourceId else current + sourceId
            }
        }

        // ---- Wallpaper auto-rotation (v1.0.3) ----

        suspend fun setRotationEnabled(enabled: Boolean) {
            dataStore.edit { it[PreferencesKeys.ROTATION_ENABLED] = enabled }
        }

        /** Only the offered cadences are stored; anything else falls back to the default. */
        suspend fun setRotationInterval(minutes: Int) {
            dataStore.edit {
                it[PreferencesKeys.ROTATION_INTERVAL] =
                    minutes.takeIf { candidate -> candidate in RotationSettings.INTERVAL_CHOICES_MINUTES }
                        ?: RotationSettings.DEFAULT_INTERVAL_MINUTES
            }
        }

        suspend fun setRotationWifiOnly(wifiOnly: Boolean) {
            dataStore.edit { it[PreferencesKeys.ROTATION_WIFI_ONLY] = wifiOnly }
        }

        suspend fun setRotationTarget(target: RotationTarget) {
            dataStore.edit { it[PreferencesKeys.ROTATION_TARGET] = target.name }
        }

        /** Where the rotator left off: "providerId/wallpaperId" of the last pick. */
        val lastRotationKey: Flow<String?> =
            dataStore.data
                .catch { exception ->
                    if (exception is IOException) {
                        emit(emptyPreferences())
                    } else {
                        throw exception
                    }
                }.map { it[PreferencesKeys.LAST_ROTATION_KEY] }

        suspend fun setLastRotationKey(key: String) {
            dataStore.edit { it[PreferencesKeys.LAST_ROTATION_KEY] = key }
        }

        // ---- Apply-target memory (UI-audit R09) ----

        /**
         * The target the user last picked in the viewer's apply sheet:
         * "HOME", "LOCK" or "BOTH". Null until the first pick — the main
         * button opens the sheet then, and applies directly afterwards.
         * The name is stored as a plain string so this module keeps no
         * dependency on the data layer's enum; the caller maps it back.
         */
        val lastApplyTarget: Flow<String?> =
            dataStore.data
                .catch { exception ->
                    if (exception is IOException) {
                        emit(emptyPreferences())
                    } else {
                        throw exception
                    }
                }.map { it[PreferencesKeys.LAST_APPLY_TARGET] }

        suspend fun setLastApplyTarget(targetName: String) {
            dataStore.edit { it[PreferencesKeys.LAST_APPLY_TARGET] = targetName }
        }

        // ---- Muzei source (v1.0.4) ----

        /**
         * Where the Muzei carousel left off: index of the favorite the next
         * batch starts from (taken modulo the favorites count on read, so
         * un-favoriting can never leave a dangling cursor).
         */
        val muzeiCursor: Flow<Int> =
            dataStore.data
                .catch { exception ->
                    if (exception is IOException) {
                        emit(emptyPreferences())
                    } else {
                        throw exception
                    }
                }.map { it[PreferencesKeys.MUZEI_CURSOR] ?: 0 }

        suspend fun setMuzeiCursor(cursor: Int) {
            dataStore.edit { it[PreferencesKeys.MUZEI_CURSOR] = cursor }
        }

        /**
         * The feed page the Muzei source serves next, for installs with no
         * saved wallpapers yet. Wraps back to 1 when a source runs dry.
         */
        val muzeiFeedPage: Flow<Int> =
            dataStore.data
                .catch { exception ->
                    if (exception is IOException) {
                        emit(emptyPreferences())
                    } else {
                        throw exception
                    }
                }.map { it[PreferencesKeys.MUZEI_FEED_PAGE] ?: 1 }

        suspend fun setMuzeiFeedPage(page: Int) {
            dataStore.edit { it[PreferencesKeys.MUZEI_FEED_PAGE] = page.coerceAtLeast(1) }
        }

        /** The stored API key of every provider, keyed by provider id. */
        val providerApiKeys: Flow<Map<String, String>> =
            dataStore.data
                .catch { exception ->
                    if (exception is IOException) {
                        emit(emptyPreferences())
                    } else {
                        throw exception
                    }
                }.map { prefs ->
                    val ids = prefs[PreferencesKeys.PROVIDER_KEY_IDS].orEmpty()
                    ids
                        .mapNotNull { id ->
                            prefs[stringPreferencesKey(PROVIDER_KEY_PREFIX + id)]?.let { id to it }
                        }.toMap()
                }

        /** Stores (or replaces, with a blank key clears) the key of one provider. */
        suspend fun setProviderApiKey(
            providerId: String,
            apiKey: String,
        ) {
            dataStore.edit { prefs ->
                val ids = prefs[PreferencesKeys.PROVIDER_KEY_IDS].orEmpty()
                if (apiKey.isBlank()) {
                    prefs.remove(stringPreferencesKey(PROVIDER_KEY_PREFIX + providerId))
                    prefs[PreferencesKeys.PROVIDER_KEY_IDS] = ids - providerId
                } else {
                    prefs[stringPreferencesKey(PROVIDER_KEY_PREFIX + providerId)] = apiKey
                    prefs[PreferencesKeys.PROVIDER_KEY_IDS] = ids + providerId
                }
            }
        }
    }

@Module
@InstallIn(SingletonComponent::class)
internal object DatastoreModule {
    @Provides
    @Singleton
    fun provideDataStore(
        @ApplicationContext context: Context,
    ): DataStore<Preferences> =
        PreferenceDataStoreFactory.create(
            produceFile = { context.preferencesDataStoreFile(PREFERENCES_FILE) },
        )
}
