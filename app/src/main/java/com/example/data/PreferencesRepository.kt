package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.deltaPrefsStore: DataStore<Preferences> by preferencesDataStore(name = "delta_prefs")

class PreferencesRepository(private val context: Context) {

    private object Keys {
        val BG_INTERVAL_HOURS = longPreferencesKey("bg_interval_hours")
        val WIFI_ONLY = booleanPreferencesKey("wifi_only")
        val PREFER_ROOT_SILENT = booleanPreferencesKey("prefer_root_silent")
        val AUTO_TRIM_CACHE = booleanPreferencesKey("auto_trim_cache")
        val CI_SIGNING = booleanPreferencesKey("ci_signing")
        val CI_DELTA_STEP = booleanPreferencesKey("ci_delta_step")
        val CI_UNIT_TESTS = booleanPreferencesKey("ci_unit_tests")
        val CI_AUTO_RELEASE = booleanPreferencesKey("ci_auto_release")
    }

    val preferencesFlow: Flow<DeltaPreferences> = context.deltaPrefsStore.data.map { prefs ->
        DeltaPreferences(
            backgroundIntervalHours = prefs[Keys.BG_INTERVAL_HOURS] ?: 6L,
            wifiOnly = prefs[Keys.WIFI_ONLY] ?: true,
            preferRootSilentInstall = prefs[Keys.PREFER_ROOT_SILENT] ?: true,
            autoTrimCacheBeforePatch = prefs[Keys.AUTO_TRIM_CACHE] ?: true,
            ciIncludeSigning = prefs[Keys.CI_SIGNING] ?: true,
            ciIncludeDeltaStep = prefs[Keys.CI_DELTA_STEP] ?: true,
            ciIncludeUnitTests = prefs[Keys.CI_UNIT_TESTS] ?: true,
            ciAutoReleaseOnTag = prefs[Keys.CI_AUTO_RELEASE] ?: true
        )
    }

    suspend fun updateBackgroundConfig(intervalHours: Long, wifiOnly: Boolean) {
        context.deltaPrefsStore.edit { prefs ->
            prefs[Keys.BG_INTERVAL_HOURS] = intervalHours
            prefs[Keys.WIFI_ONLY] = wifiOnly
        }
    }

    suspend fun updateInstallPreferences(preferRootSilent: Boolean, autoTrimCache: Boolean) {
        context.deltaPrefsStore.edit { prefs ->
            prefs[Keys.PREFER_ROOT_SILENT] = preferRootSilent
            prefs[Keys.AUTO_TRIM_CACHE] = autoTrimCache
        }
    }

    suspend fun updateCiOptions(
        signing: Boolean,
        deltaStep: Boolean,
        unitTests: Boolean,
        autoRelease: Boolean
    ) {
        context.deltaPrefsStore.edit { prefs ->
            prefs[Keys.CI_SIGNING] = signing
            prefs[Keys.CI_DELTA_STEP] = deltaStep
            prefs[Keys.CI_UNIT_TESTS] = unitTests
            prefs[Keys.CI_AUTO_RELEASE] = autoRelease
        }
    }
}
