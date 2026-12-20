package com.nyapic.core.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.nyapic.core.model.AppSettings
import com.nyapic.core.model.SortField
import com.nyapic.core.model.SortSpec
import com.nyapic.core.model.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private val Context.nyapicDataStore: DataStore<Preferences> by preferencesDataStore("nyapic")

class NyaPicStore(context: Context) {

    private val dataStore = context.applicationContext.nyapicDataStore
    private val json = Json { ignoreUnknownKeys = true }

    private object Keys {
        val roots = stringPreferencesKey("library_roots")
        val selected = stringPreferencesKey("selected_root")
        val theme = stringPreferencesKey("theme")
        val showNames = booleanPreferencesKey("show_media_names")
        val sortField = stringPreferencesKey("sort_field")
        val sortAscending = booleanPreferencesKey("sort_ascending")
        val groupBy = stringPreferencesKey("group_by")
        val expandedFolders = stringPreferencesKey("expanded_folders")
        val thumbnailCacheLimitMb = intPreferencesKey("thumbnail_cache_limit_mb")
    }

    val libraryRoots: Flow<List<String>> = dataStore.data.map { prefs ->
        parseRoots(prefs[Keys.roots])
    }

    val selectedRoot: Flow<String?> = dataStore.data.map { prefs ->
        prefs[Keys.selected]?.takeIf { it.isNotBlank() }
    }

    val settings: Flow<AppSettings> = dataStore.data.map { prefs ->
        AppSettings(
            theme = runCatching {
                ThemeMode.valueOf(prefs[Keys.theme] ?: ThemeMode.Light.name)
            }.getOrDefault(ThemeMode.Light),
            showMediaNames = prefs[Keys.showNames] ?: true,
            sort = SortSpec(
                field = runCatching {
                    SortField.valueOf(prefs[Keys.sortField] ?: SortField.Name.name)
                }.getOrDefault(SortField.Name),
                ascending = prefs[Keys.sortAscending] ?: true,
            ),
            groupBy = prefs[Keys.groupBy] ?: "None",
            thumbnailCacheLimitMb = prefs[Keys.thumbnailCacheLimitMb] ?: 1000,
        )
    }

    private fun parseRoots(raw: String?): List<String> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching { json.decodeFromString<List<String>>(raw) }.getOrDefault(emptyList())
    }

    val expandedFolders: Flow<Set<String>> = dataStore.data.map { prefs ->
        parseExpandedFolders(prefs[Keys.expandedFolders])
    }

    private fun parseExpandedFolders(raw: String?): Set<String> {
        if (raw.isNullOrBlank()) return emptySet()
        return runCatching {
            json.decodeFromString<List<String>>(raw)
        }.getOrDefault(emptyList()).toSet()
    }

    // 切换某个文件夹（key = "$root|$folderId"）的“展开子文件夹”状态，原子读写，可跨会话记忆
    suspend fun toggleExpandedFolder(key: String) {
        dataStore.edit { prefs ->
            val current = parseExpandedFolders(prefs[Keys.expandedFolders]).toMutableSet()
            if (key in current) current.remove(key) else current.add(key)
            prefs[Keys.expandedFolders] = json.encodeToString(current.toList())
        }
    }

    suspend fun addLibrary(root: String) {
        dataStore.edit { prefs ->
            val current = parseRoots(prefs[Keys.roots]).toMutableList()
            if (current.none { it == root }) current.add(root)
            prefs[Keys.roots] = json.encodeToString(current)
            prefs[Keys.selected] = root
        }
    }

    suspend fun selectLibrary(root: String) {
        dataStore.edit { prefs ->
            val current = parseRoots(prefs[Keys.roots])
            if (current.contains(root)) prefs[Keys.selected] = root
        }
    }

    suspend fun removeLibrary(root: String) {
        dataStore.edit { prefs ->
            val current = parseRoots(prefs[Keys.roots]).filterNot { it == root }
            prefs[Keys.roots] = json.encodeToString(current)
            if (prefs[Keys.selected] == root) {
                prefs[Keys.selected] = current.firstOrNull() ?: ""
            }
        }
    }

    suspend fun updateTheme(theme: ThemeMode) {
        dataStore.edit { prefs -> prefs[Keys.theme] = theme.name }
    }

    suspend fun updateShowMediaNames(show: Boolean) {
        dataStore.edit { prefs -> prefs[Keys.showNames] = show }
    }

    suspend fun updateSort(sort: SortSpec) {
        dataStore.edit { prefs ->
            prefs[Keys.sortField] = sort.field.name
            prefs[Keys.sortAscending] = sort.ascending
        }
    }

    suspend fun updateGroupBy(mode: String) {
        dataStore.edit { prefs -> prefs[Keys.groupBy] = mode }
    }

    suspend fun updateThumbnailCacheLimitMb(limitMb: Int) {
        dataStore.edit { prefs -> prefs[Keys.thumbnailCacheLimitMb] = limitMb }
    }

    /** 某个相册的分组方式；每个相册独立保存，与全局设置互不影响。 */
    fun albumGroupBy(albumId: Long): Flow<String> = dataStore.data.map { prefs ->
        prefs[albumGroupByKey(albumId)] ?: "None"
    }

    suspend fun updateAlbumGroupBy(albumId: Long, mode: String) {
        dataStore.edit { prefs -> prefs[albumGroupByKey(albumId)] = mode }
    }

    private fun albumGroupByKey(albumId: Long) =
        stringPreferencesKey("group_by_album_$albumId")

    /** 某个系统相册（以所在文件夹 nodeId 标识）的排序；与全局设置、普通相册互相独立。 */
    fun systemAlbumSort(nodeId: Long): Flow<SortSpec> = dataStore.data.map { prefs ->
        SortSpec(
            field = runCatching {
                SortField.valueOf(prefs[systemAlbumSortFieldKey(nodeId)] ?: SortField.Name.name)
            }.getOrDefault(SortField.Name),
            ascending = prefs[systemAlbumSortAscKey(nodeId)] ?: true,
        )
    }

    suspend fun updateSystemAlbumSort(nodeId: Long, sort: SortSpec) {
        dataStore.edit { prefs ->
            prefs[systemAlbumSortFieldKey(nodeId)] = sort.field.name
            prefs[systemAlbumSortAscKey(nodeId)] = sort.ascending
        }
    }

    /** 某个系统相册的分组方式；与全局设置、普通相册互相独立。 */
    fun systemAlbumGroupBy(nodeId: Long): Flow<String> = dataStore.data.map { prefs ->
        prefs[systemAlbumGroupByKey(nodeId)] ?: "None"
    }

    suspend fun updateSystemAlbumGroupBy(nodeId: Long, mode: String) {
        dataStore.edit { prefs -> prefs[systemAlbumGroupByKey(nodeId)] = mode }
    }

    private fun systemAlbumSortFieldKey(nodeId: Long) =
        stringPreferencesKey("sort_field_sys_album_$nodeId")

    private fun systemAlbumSortAscKey(nodeId: Long) =
        booleanPreferencesKey("sort_ascending_sys_album_$nodeId")

    private fun systemAlbumGroupByKey(nodeId: Long) =
        stringPreferencesKey("group_by_sys_album_$nodeId")

    suspend fun updateSettings(settings: AppSettings) {
        dataStore.edit { prefs ->
            prefs[Keys.theme] = settings.theme.name
            prefs[Keys.showNames] = settings.showMediaNames
            prefs[Keys.sortField] = settings.sort.field.name
            prefs[Keys.sortAscending] = settings.sort.ascending
        }
    }
}
