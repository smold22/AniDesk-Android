package ru.anidesk.app.core.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(name = "anidesk_settings")

class SettingsStore(private val context: Context) {

    private val THEME = intPreferencesKey("theme")
    private val DEFAULT_QUALITY = intPreferencesKey("default_quality")
    private val ORIENTATION_LOCK = booleanPreferencesKey("player_only_horizontal_orientation")
    private val AUTO_PLAY = booleanPreferencesKey("auto_play")
    private val VIEW_TYPE = intPreferencesKey("view_type")
    private val PLAYBACK_SPEED = intPreferencesKey("playback_speed")
    private val REWIND_TIME = intPreferencesKey("rewind_time")
    private val PLAYBACK_POSITIONS = stringSetPreferencesKey("playback_positions")
    private val DUBBER_SOURCES = stringSetPreferencesKey("dubber_sources")
    private val API_ENDPOINT = stringPreferencesKey("api_endpoint")
    private val PROVIDER_MODE = stringPreferencesKey("provider_mode")
    private val ACTIVE_ACCOUNT = intPreferencesKey("active_account")
    private val DOWNLOADED_EPISODES = stringSetPreferencesKey("downloaded_episodes")
    private val NEW_EPISODES_ENABLED = booleanPreferencesKey("new_episodes_notifications_enabled")
    private val EPISODE_BASELINE = stringSetPreferencesKey("episode_baseline")
    private val EPISODE_BASELINE_INITIALIZED = booleanPreferencesKey("episode_baseline_initialized")
    private val NOTIFICATION_SEEN = stringSetPreferencesKey("notification_seen_ids")
    private val NOTIFICATIONS_INITIALIZED = booleanPreferencesKey("notifications_initialized")
    private val SERVER_PREFS_VERSION = intPreferencesKey("server_notification_prefs_version")
    private val SEASONAL_DECORATIONS_ENABLED = booleanPreferencesKey("seasonal_decorations_enabled")

    /** 0 = системная, 1 = светлая, 2 = тёмная */
    val theme: Flow<Int> = context.settingsDataStore.data.map { it[THEME] ?: 0 }

    /** 0 = авто, 1080, 720, 480, 360 */
    val defaultQuality: Flow<Int> = context.settingsDataStore.data.map { it[DEFAULT_QUALITY] ?: 0 }

    /** Только горизонтальная ориентация плеера */
    val orientationLock: Flow<Boolean> = context.settingsDataStore.data.map { it[ORIENTATION_LOCK] ?: false }

    /** Автовоспроизведение следующей серии */
    val autoPlay: Flow<Boolean> = context.settingsDataStore.data.map { it[AUTO_PLAY] ?: true }

    /** 0 = сетка, 1 = список */
    val viewType: Flow<Int> = context.settingsDataStore.data.map { it[VIEW_TYPE] ?: 0 }

    /** Индекс скорости воспроизведения в SPEED_OPTIONS (по умолчанию 3 = 1.0x) */
    val playbackSpeed: Flow<Int> = context.settingsDataStore.data.map { it[PLAYBACK_SPEED] ?: 3 }

    /** Интервал пропуска в секундах */
    val rewindTime: Flow<Int> = context.settingsDataStore.data.map { it[REWIND_TIME] ?: 85 }

    /** Выбранный хост API Anixart */
    val apiEndpoint: Flow<String> = context.settingsDataStore.data.map {
        normalizeApiHost(it[API_ENDPOINT] ?: DEFAULT_API_ENDPOINT)
    }

    /** Режим источника данных: 0 = авто, 1 = только Anixart, 2 = только YummyAnime */
    val providerMode: Flow<Int> = context.settingsDataStore.data.map {
        it[PROVIDER_MODE]?.toIntOrNull()?.coerceIn(0, 2) ?: 0
    }

    /** Активный аккаунт для истории, избранного и оценок: 0 = Anixart, 1 = YummyAnime */
    val activeAccount: Flow<Int> = context.settingsDataStore.data.map {
        it[ACTIVE_ACCOUNT]?.coerceIn(0, 1) ?: 0
    }

    /** Праздничное оформление: гирлянда, снегопад, призраки, паутина */
    val seasonalDecorationsEnabled: Flow<Boolean> = context.settingsDataStore.data.map {
        it[SEASONAL_DECORATIONS_ENABLED] ?: true
    }

    suspend fun setTheme(value: Int) {
        context.settingsDataStore.edit { it[THEME] = value }
    }

    suspend fun setDefaultQuality(value: Int) {
        context.settingsDataStore.edit { it[DEFAULT_QUALITY] = value }
    }

    suspend fun setOrientationLock(value: Boolean) {
        context.settingsDataStore.edit { it[ORIENTATION_LOCK] = value }
    }

    suspend fun setAutoPlay(value: Boolean) {
        context.settingsDataStore.edit { it[AUTO_PLAY] = value }
    }

    suspend fun setViewType(value: Int) {
        context.settingsDataStore.edit { it[VIEW_TYPE] = value }
    }

    suspend fun setPlaybackSpeed(value: Int) {
        context.settingsDataStore.edit { it[PLAYBACK_SPEED] = value }
    }

    suspend fun setRewindTime(value: Int) {
        context.settingsDataStore.edit { it[REWIND_TIME] = value }
    }

    suspend fun setApiEndpoint(value: String) {
        context.settingsDataStore.edit { it[API_ENDPOINT] = normalizeApiHost(value) }
    }

    suspend fun setSeasonalDecorationsEnabled(value: Boolean) {
        context.settingsDataStore.edit { it[SEASONAL_DECORATIONS_ENABLED] = value }
    }

    suspend fun setProviderMode(value: Int) {
        context.settingsDataStore.edit { it[PROVIDER_MODE] = value.coerceIn(0, 2).toString() }
    }

    suspend fun setActiveAccount(value: Int) {
        context.settingsDataStore.edit { it[ACTIVE_ACCOUNT] = value.coerceIn(0, 1) }
    }

    /** Уведомления о новых сериях */
    val newEpisodesEnabled: Flow<Boolean> =
        context.settingsDataStore.data.map { it[NEW_EPISODES_ENABLED] ?: true }

    suspend fun setNewEpisodesEnabled(value: Boolean) {
        context.settingsDataStore.edit { it[NEW_EPISODES_ENABLED] = value }
    }

    /** Базовая линия серий: releaseId -> последний известный episodes_released. */
    val episodeBaseline: Flow<Map<Int, Int>> =
        context.settingsDataStore.data.map { prefs ->
            prefs[EPISODE_BASELINE]
                ?.mapNotNull { entry ->
                    val id = entry.substringBefore('=').toIntOrNull() ?: return@mapNotNull null
                    val count = entry.substringAfter('=', "").toIntOrNull() ?: return@mapNotNull null
                    id to count
                }
                ?.toMap()
                ?: emptyMap()
        }

    suspend fun setEpisodeBaseline(value: Map<Int, Int>) {
        context.settingsDataStore.edit { prefs ->
            prefs[EPISODE_BASELINE] = value.map { (id, count) -> "$id=$count" }.toSet()
        }
    }

    /** Прошла ли первая синхронизация базовой линии серий из закладок. */
    suspend fun getEpisodeBaselineInitialized(): Boolean =
        context.settingsDataStore.data.first()[EPISODE_BASELINE_INITIALIZED] ?: false

    suspend fun setEpisodeBaselineInitialized(value: Boolean) {
        context.settingsDataStore.edit { prefs -> prefs[EPISODE_BASELINE_INITIALIZED] = value }
    }

    /** id серверных уведомлений, которые уже были показаны (тип:notificationId). */
    val notifiedNotificationIds: Flow<Set<String>> =
        context.settingsDataStore.data.map { it[NOTIFICATION_SEEN] ?: emptySet() }

    suspend fun getNotifiedNotificationIds(): Set<String> =
        context.settingsDataStore.data.first()[NOTIFICATION_SEEN] ?: emptySet()

    suspend fun setNotifiedNotificationIds(ids: Set<String>) {
        context.settingsDataStore.edit { prefs ->
            prefs[NOTIFICATION_SEEN] = ids
        }
    }

    /** Прошла ли первая "молчаливая" инициализация фида уведомлений. */
    val notificationsInitialized: Flow<Boolean> =
        context.settingsDataStore.data.map { it[NOTIFICATIONS_INITIALIZED] ?: false }

    suspend fun setNotificationsInitialized(value: Boolean) {
        context.settingsDataStore.edit { prefs ->
            prefs[NOTIFICATIONS_INITIALIZED] = value
        }
    }

    /** Версия серверных настроек уведомлений, применённых приложением. */
    suspend fun getServerNotificationPrefsVersion(): Int =
        context.settingsDataStore.data.first()[SERVER_PREFS_VERSION] ?: 0

    suspend fun setServerNotificationPrefsVersion(value: Int) {
        context.settingsDataStore.edit { prefs ->
            prefs[SERVER_PREFS_VERSION] = value
        }
    }

    /** Скачанные эпизоды: set из строк "key=contentUri". */
    val downloadedEpisodes: Flow<Set<String>> =
        context.settingsDataStore.data.map { it[DOWNLOADED_EPISODES] ?: emptySet() }

    suspend fun getDownloadedEpisodes(): Set<String> =
        context.settingsDataStore.data.first()[DOWNLOADED_EPISODES] ?: emptySet()

    suspend fun isEpisodeDownloaded(key: String): Boolean =
        context.settingsDataStore.data.first()[DOWNLOADED_EPISODES]
            ?.any { it.startsWith("$key=") } == true

    suspend fun setEpisodeDownloaded(key: String, uri: String) {
        context.settingsDataStore.edit { prefs ->
            val entries = prefs[DOWNLOADED_EPISODES]?.toMutableSet() ?: mutableSetOf()
            entries.removeAll { it.startsWith("$key=") }
            entries.add("$key=$uri")
            prefs[DOWNLOADED_EPISODES] = entries
        }
    }

    suspend fun removeEpisodeDownloaded(key: String): String? {
        var removedUri: String? = null
        context.settingsDataStore.edit { prefs ->
            val entries = prefs[DOWNLOADED_EPISODES]?.toMutableSet() ?: return@edit
            val entry = entries.firstOrNull { it.startsWith("$key=") }
            removedUri = entry?.substringAfter('=')
            entries.removeAll { it.startsWith("$key=") }
            prefs[DOWNLOADED_EPISODES] = entries
        }
        return removedUri
    }

    /** Убирает отметки о всех скачанных сериях тайтла (любой источник). */
    suspend fun removeDownloadedForRelease(releaseId: Int) {
        context.settingsDataStore.edit { prefs ->
            val entries = prefs[DOWNLOADED_EPISODES] ?: return@edit
            prefs[DOWNLOADED_EPISODES] = entries.filterNot { it.startsWith("$releaseId:") }.toSet()
        }
    }

    suspend fun getPlaybackPosition(key: String): Long {
        val data = context.settingsDataStore.data.first()
        return data[PLAYBACK_POSITIONS]
            ?.firstOrNull { it.startsWith("$key=") }
            ?.substringAfter('=')
            ?.toLongOrNull()
            ?: 0L
    }

    suspend fun setPlaybackPosition(key: String, ms: Long) {
        context.settingsDataStore.edit { prefs ->
            val entries = prefs[PLAYBACK_POSITIONS]?.toMutableSet() ?: mutableSetOf()
            entries.removeAll { it.startsWith("$key=") }
            entries.add("$key=$ms")
            prefs[PLAYBACK_POSITIONS] = entries
        }
    }

    suspend fun clearPlaybackPosition(key: String) {
        context.settingsDataStore.edit { prefs ->
            val entries = prefs[PLAYBACK_POSITIONS]?.toMutableSet() ?: return@edit
            entries.removeAll { it.startsWith("$key=") }
            prefs[PLAYBACK_POSITIONS] = entries
        }
    }

    suspend fun getDubberSource(releaseId: Int): Pair<Int?, Int?> {
        val data = context.settingsDataStore.data.first()
        val entries = data[DUBBER_SOURCES] ?: return null to null
        val dubber = entries.firstOrNull { it.startsWith("$releaseId:dubber=") }
            ?.substringAfter('=')?.toIntOrNull()
        val source = entries.firstOrNull { it.startsWith("$releaseId:source=") }
            ?.substringAfter('=')?.toIntOrNull()
        return dubber to source
    }

    suspend fun setDubberSource(releaseId: Int, dubberId: Int, sourceId: Int) {
        context.settingsDataStore.edit { prefs ->
            val entries = prefs[DUBBER_SOURCES]?.toMutableSet() ?: mutableSetOf()
            entries.removeAll { it.startsWith("$releaseId:") }
            entries.add("$releaseId:dubber=$dubberId")
            entries.add("$releaseId:source=$sourceId")
            prefs[DUBBER_SOURCES] = entries
        }
    }

    companion object {
        const val DEFAULT_API_ENDPOINT = "api.anixsekai.com"

        /** Доступные эндпоинты API (host -> подпись) */
        val API_ENDPOINTS = listOf(
            "api.anixsekai.com" to "api.anixsekai.com (основной)",
            "api.anixart.app" to "api.anixart.app (резерв)",
            "api-s.anixsekai.com" to "api-s.anixsekai.com (резерв)",
            "baproxy-demo.ds1nc.ru" to "baproxy-demo.ds1nc.ru (Резервный)",
        )

        private val SUPPORTED_API_HOSTS = API_ENDPOINTS.map { it.first }.toSet()

        /** Достаёт host из значения вида `https://host/path` или просто `host`. */
        fun apiHost(value: String): String = value.trim()
            .substringAfter("://", value)
            .substringBefore('/')
            .substringBefore(':')
            .lowercase()

        /**
         * Хосты, которых больше нет в списке (например, заблокированный
         * api.anixart.tv), заменяем основным, чтобы приложение не ходило
         * в заведомо нерабочий API.
         */
        fun normalizeApiHost(value: String): String {
            val host = apiHost(value)
            return if (host in SUPPORTED_API_HOSTS) host else DEFAULT_API_ENDPOINT
        }

        fun apiBaseUrl(host: String): String = "https://$host"
    }
}
