package com.example.data.cache

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.data.model.FavoriteFolderBookmark
import com.example.data.model.FavoriteFolderBookmarkList
import com.example.data.model.MediaSourceConfig
import com.example.data.model.MediaSourceConfigList
import com.example.data.model.SortOrder
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

data class SlideshowPlan(
    val intervalSeconds: Int = 5,
    val shuffle: Boolean = false,
    val loop: Boolean = true,
    val smoothMotion: Boolean = true
)

private val Context.driveCineDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "drivecine_prefs"
)

class PlaybackPrefsStore(
    private val context: Context
) {
    private val moshi = Moshi.Builder()
        .addLast(KotlinJsonAdapterFactory())
        .build()
    private val sourcesAdapter = moshi.adapter(MediaSourceConfigList::class.java)
    private val bookmarksAdapter = moshi.adapter(FavoriteFolderBookmarkList::class.java)

    private val keyIsGridView = booleanPreferencesKey("is_grid_view")
    private val keyGridColumns = intPreferencesKey("grid_columns")
    private val keySortOrder = stringPreferencesKey("sort_order")
    private val keyUseExternalPlayer = booleanPreferencesKey("use_external_player")
    private val keySlideshowInterval = intPreferencesKey("slideshow_interval_sec")
    private val keySlideshowShuffle = booleanPreferencesKey("slideshow_shuffle")
    private val keySlideshowLoop = booleanPreferencesKey("slideshow_loop")
    private val keySlideshowMotion = booleanPreferencesKey("slideshow_motion")
    private val keySavedSourcesJson = stringPreferencesKey("saved_media_sources_json")
    private val keyShowHiddenFiles = booleanPreferencesKey("show_hidden_files")
    private val keyFavoriteBookmarksJson = stringPreferencesKey("favorite_bookmarks_json")
    private val keyVaultGalleryView = booleanPreferencesKey("vault_gallery_view")
    private val keyVaultGridColumns = intPreferencesKey("vault_grid_columns")

    val showHiddenFilesFlow: Flow<Boolean> = context.driveCineDataStore.data.map { prefs ->
        prefs[keyShowHiddenFiles] ?: false
    }

    val isGridViewFlow: Flow<Boolean> = context.driveCineDataStore.data.map { prefs ->
        prefs[keyIsGridView] ?: true
    }

    // Default to 3 items side-by-side; user-adjustable between 2 and 5 columns
    val gridColumnsFlow: Flow<Int> = context.driveCineDataStore.data.map { prefs ->
        (prefs[keyGridColumns] ?: DEFAULT_GRID_COLUMNS).coerceIn(MIN_GRID_COLUMNS, MAX_GRID_COLUMNS)
    }

    val vaultGalleryViewFlow: Flow<Boolean> = context.driveCineDataStore.data.map { prefs ->
        prefs[keyVaultGalleryView] ?: true
    }

    val vaultGridColumnsFlow: Flow<Int> = context.driveCineDataStore.data.map { prefs ->
        (prefs[keyVaultGridColumns] ?: 3).coerceIn(2, 4)
    }

    val useExternalPlayerFlow: Flow<Boolean> = context.driveCineDataStore.data.map { prefs ->
        prefs[keyUseExternalPlayer] ?: false
    }

    val slideshowPlanFlow: Flow<SlideshowPlan> = context.driveCineDataStore.data.map { prefs ->
        SlideshowPlan(
            intervalSeconds = (prefs[keySlideshowInterval] ?: 5).coerceIn(2, 30),
            shuffle = prefs[keySlideshowShuffle] ?: false,
            loop = prefs[keySlideshowLoop] ?: true,
            smoothMotion = prefs[keySlideshowMotion] ?: true
        )
    }

    val sortOrderFlow: Flow<SortOrder> = context.driveCineDataStore.data.map { prefs ->
        val raw = prefs[keySortOrder]
        SortOrder.entries.firstOrNull { it.name == raw } ?: SortOrder.MODIFIED_DESC
    }

    val savedSourcesFlow: Flow<List<MediaSourceConfig>> = context.driveCineDataStore.data.map { prefs ->
        val raw = prefs[keySavedSourcesJson].orEmpty()
        if (raw.isBlank()) {
            emptyList()
        } else {
            runCatching { sourcesAdapter.fromJson(raw)?.sources.orEmpty() }
                .getOrDefault(emptyList())
        }
    }

    val favoriteBookmarksFlow: Flow<List<FavoriteFolderBookmark>> = context.driveCineDataStore.data.map { prefs ->
        val raw = prefs[keyFavoriteBookmarksJson].orEmpty()
        if (raw.isBlank()) {
            emptyList()
        } else {
            runCatching { bookmarksAdapter.fromJson(raw)?.bookmarks.orEmpty() }
                .getOrDefault(emptyList())
        }
    }

    val playbackPositionsFlow: Flow<Map<String, Long>> = context.driveCineDataStore.data.map { prefs ->
        buildMap {
            prefs.asMap().forEach { (key, value) ->
                if (key.name.startsWith(POSITION_PREFIX) && value is Long && value > 0L) {
                    put(key.name.removePrefix(POSITION_PREFIX), value)
                }
            }
        }
    }

    suspend fun setGridView(isGrid: Boolean) {
        context.driveCineDataStore.edit { prefs ->
            prefs[keyIsGridView] = isGrid
        }
    }

    suspend fun setGridColumns(columns: Int) {
        context.driveCineDataStore.edit { prefs ->
            prefs[keyGridColumns] = columns.coerceIn(MIN_GRID_COLUMNS, MAX_GRID_COLUMNS)
        }
    }

    suspend fun setVaultGalleryView(isGallery: Boolean) {
        context.driveCineDataStore.edit { prefs ->
            prefs[keyVaultGalleryView] = isGallery
        }
    }

    suspend fun setVaultGridColumns(columns: Int) {
        context.driveCineDataStore.edit { prefs ->
            prefs[keyVaultGridColumns] = columns.coerceIn(2, 4)
        }
    }

    suspend fun setUseExternalPlayer(useExternal: Boolean) {
        context.driveCineDataStore.edit { prefs ->
            prefs[keyUseExternalPlayer] = useExternal
        }
    }

    suspend fun setSlideshowPlan(plan: SlideshowPlan) {
        context.driveCineDataStore.edit { prefs ->
            prefs[keySlideshowInterval] = plan.intervalSeconds.coerceIn(2, 30)
            prefs[keySlideshowShuffle] = plan.shuffle
            prefs[keySlideshowLoop] = plan.loop
            prefs[keySlideshowMotion] = plan.smoothMotion
        }
    }

    suspend fun setShowHiddenFiles(showHidden: Boolean) {
        context.driveCineDataStore.edit { prefs ->
            prefs[keyShowHiddenFiles] = showHidden
        }
    }

    suspend fun setSortOrder(order: SortOrder) {
        context.driveCineDataStore.edit { prefs ->
            prefs[keySortOrder] = order.name
        }
    }

    suspend fun saveMediaSources(sources: List<MediaSourceConfig>) {
        val json = runCatching { sourcesAdapter.toJson(MediaSourceConfigList(sources)) }.getOrNull() ?: return
        context.driveCineDataStore.edit { prefs ->
            prefs[keySavedSourcesJson] = json
        }
    }

    suspend fun saveFavoriteBookmarks(bookmarks: List<FavoriteFolderBookmark>) {
        val json = runCatching {
            bookmarksAdapter.toJson(FavoriteFolderBookmarkList(bookmarks))
        }.getOrNull() ?: return
        context.driveCineDataStore.edit { prefs ->
            prefs[keyFavoriteBookmarksJson] = json
        }
    }

    suspend fun savePlaybackPosition(fileId: String, positionMs: Long, durationMs: Long) {
        if (!SAFE_ID_REGEX.matches(fileId)) return
        val key = longPreferencesKey("$POSITION_PREFIX$fileId")
        context.driveCineDataStore.edit { prefs ->
            val finished = durationMs > 0L && positionMs >= (durationMs * 0.95).toLong()
            if (positionMs < 3_000L || finished) {
                prefs.remove(key)
            } else {
                prefs[key] = positionMs
            }
        }
    }

    companion object {
        const val DEFAULT_GRID_COLUMNS = 3
        const val MIN_GRID_COLUMNS = 2
        const val MAX_GRID_COLUMNS = 5
        private const val POSITION_PREFIX = "pos_"
        private val SAFE_ID_REGEX = Regex("^[a-zA-Z0-9_-]{4,128}$")
    }
}
