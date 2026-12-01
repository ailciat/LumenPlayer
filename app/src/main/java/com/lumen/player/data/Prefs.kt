package com.lumen.player.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException

enum class ThemeMode(val id: String) {
    SYSTEM("system"), LIGHT("light"), DARK("dark");

    companion object {
        fun from(value: String?) = entries.firstOrNull { it.id == value } ?: SYSTEM
    }
}

/** 字幕字号档位，落到 Media3 的 fontScale 上。 */
enum class SubtitleSize(val id: String, val scale: Float) {
    SMALL("small", 0.85f), MEDIUM("medium", 1.0f), LARGE("large", 1.25f);

    companion object {
        fun from(value: String?) = entries.firstOrNull { it.id == value } ?: MEDIUM
    }
}

/** 桌面长按快捷方式与「最近连接」用的设备记录：只存稳定标识与名字。 */
data class RecentDevice(val id: String, val name: String)

data class Settings(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val dynamicColor: Boolean = true,
    val rememberPosition: Boolean = true,
    val skipSeconds: Int = 10,
    val gesturesEnabled: Boolean = true,
    val autoLandscape: Boolean = true,
    val keepScreenOn: Boolean = true,
    val autoPlayNext: Boolean = true,
    /** 无痕播放：不写进度、不写历史。 */
    val incognito: Boolean = false,
    val subtitleSize: SubtitleSize = SubtitleSize.MEDIUM,
    /** 字幕距底部的高度，dp。 */
    val subtitleBottomDp: Int = 8,
    /** 给字幕加半透明底衬，亮背景画面下更易读。 */
    val subtitleBackground: Boolean = false,
    /** 字幕时间轴偏移，毫秒，可为负。 */
    val subtitleOffsetMs: Int = 0,
    /** 系统解码器报「不支持的格式」时，自动改用 libVLC 重播。 */
    val compatAuto: Boolean = true,
    /** 所有视频直接走 libVLC，用于排查或对付顽固文件。 */
    val compatAlways: Boolean = false,
    val ready: Boolean = false
)

private val Context.settingsStore: DataStore<Preferences> by preferencesDataStore(name = "lumen_settings")

object Prefs {
    private val KEY_THEME = stringPreferencesKey("theme_mode")
    private val KEY_DYNAMIC = booleanPreferencesKey("dynamic_color")
    private val KEY_RESUME = booleanPreferencesKey("remember_position")
    private val KEY_SKIP = intPreferencesKey("skip_seconds")
    private val KEY_GESTURE = booleanPreferencesKey("gestures")
    private val KEY_LANDSCAPE = booleanPreferencesKey("auto_landscape")
    private val KEY_SCREEN_ON = booleanPreferencesKey("keep_screen_on")
    private val KEY_AUTO_NEXT = booleanPreferencesKey("auto_next")
    private val KEY_INCOGNITO = booleanPreferencesKey("incognito")
    private val KEY_SUB_SIZE = stringPreferencesKey("subtitle_size")
    private val KEY_SUB_BOTTOM = intPreferencesKey("subtitle_bottom_dp")
    private val KEY_SUB_BG = booleanPreferencesKey("subtitle_background")
    private val KEY_SUB_OFFSET = intPreferencesKey("subtitle_offset_ms")
    private val KEY_COMPAT_AUTO = booleanPreferencesKey("compat_auto")
    private val KEY_COMPAT_ALWAYS = booleanPreferencesKey("compat_always")
    private val KEY_RECENT_DEVICES = stringPreferencesKey("recent_devices")

    fun settings(context: Context): Flow<Settings> =
        context.settingsStore.data
            .catch { cause -> if (cause is IOException) emit(emptyPreferences()) else throw cause }
            .map { prefs ->
                Settings(
                    themeMode = ThemeMode.from(prefs[KEY_THEME]),
                    dynamicColor = prefs[KEY_DYNAMIC] ?: true,
                    rememberPosition = prefs[KEY_RESUME] ?: true,
                    skipSeconds = prefs[KEY_SKIP] ?: 10,
                    gesturesEnabled = prefs[KEY_GESTURE] ?: true,
                    autoLandscape = prefs[KEY_LANDSCAPE] ?: true,
                    keepScreenOn = prefs[KEY_SCREEN_ON] ?: true,
                    autoPlayNext = prefs[KEY_AUTO_NEXT] ?: true,
                    incognito = prefs[KEY_INCOGNITO] ?: false,
                    subtitleSize = SubtitleSize.from(prefs[KEY_SUB_SIZE]),
                    subtitleBottomDp = prefs[KEY_SUB_BOTTOM] ?: 8,
                    subtitleBackground = prefs[KEY_SUB_BG] ?: false,
                    subtitleOffsetMs = prefs[KEY_SUB_OFFSET] ?: 0,
                    compatAuto = prefs[KEY_COMPAT_AUTO] ?: true,
                    compatAlways = prefs[KEY_COMPAT_ALWAYS] ?: false,
                    ready = true
                )
            }

    suspend fun setThemeMode(context: Context, mode: ThemeMode) {
        context.settingsStore.edit { it[KEY_THEME] = mode.id }
    }

    suspend fun setDynamicColor(context: Context, enabled: Boolean) {
        context.settingsStore.edit { it[KEY_DYNAMIC] = enabled }
    }

    suspend fun setRememberPosition(context: Context, enabled: Boolean) {
        context.settingsStore.edit { it[KEY_RESUME] = enabled }
    }

    suspend fun setSkipSeconds(context: Context, seconds: Int) {
        context.settingsStore.edit { it[KEY_SKIP] = seconds }
    }

    suspend fun setGestures(context: Context, enabled: Boolean) {
        context.settingsStore.edit { it[KEY_GESTURE] = enabled }
    }

    suspend fun setAutoLandscape(context: Context, enabled: Boolean) {
        context.settingsStore.edit { it[KEY_LANDSCAPE] = enabled }
    }

    suspend fun setKeepScreenOn(context: Context, enabled: Boolean) {
        context.settingsStore.edit { it[KEY_SCREEN_ON] = enabled }
    }

    suspend fun setAutoPlayNext(context: Context, enabled: Boolean) {
        context.settingsStore.edit { it[KEY_AUTO_NEXT] = enabled }
    }

    suspend fun setIncognito(context: Context, enabled: Boolean) {
        context.settingsStore.edit { it[KEY_INCOGNITO] = enabled }
    }

    suspend fun setSubtitleSize(context: Context, size: SubtitleSize) {
        context.settingsStore.edit { it[KEY_SUB_SIZE] = size.id }
    }

    suspend fun setSubtitleBottomDp(context: Context, dp: Int) {
        context.settingsStore.edit { it[KEY_SUB_BOTTOM] = dp.coerceIn(0, 64) }
    }

    suspend fun setSubtitleBackground(context: Context, enabled: Boolean) {
        context.settingsStore.edit { it[KEY_SUB_BG] = enabled }
    }

    /** 偏移限制在 ±10 分钟，避免误触把字幕推到看不见的地方。 */
    suspend fun setSubtitleOffsetMs(context: Context, millis: Int) {
        context.settingsStore.edit { it[KEY_SUB_OFFSET] = millis.coerceIn(-600_000, 600_000) }
    }

    suspend fun setCompatAuto(context: Context, enabled: Boolean) {
        context.settingsStore.edit { it[KEY_COMPAT_AUTO] = enabled }
    }

    suspend fun setCompatAlways(context: Context, enabled: Boolean) {
        context.settingsStore.edit { it[KEY_COMPAT_ALWAYS] = enabled }
    }

    /** 最近连接过的投屏设备，最新一条在最前，最多留 5 条。用单条字符串存顺序（DataStore 的 stringSet 无序）。 */
    fun recentDevices(context: Context): Flow<List<RecentDevice>> =
        context.settingsStore.data
            .catch { cause -> if (cause is IOException) emit(emptyPreferences()) else throw cause }
            .map { prefs ->
                val raw = prefs[KEY_RECENT_DEVICES] ?: return@map emptyList()
                raw.split('\n').mapNotNull { entry ->
                    val split = entry.indexOf('|')
                    if (split <= 0 || split == entry.lastIndex) null
                    else RecentDevice(entry.substring(0, split), entry.substring(split + 1))
                }
            }

    suspend fun pushRecentDevice(context: Context, id: String, name: String) {
        if (id.isBlank() || name.isBlank()) return
        // 设备名/标识里出现换行或竖线都会破坏串结构，这里直接剔除
        val safeId = id.replace('\n', ' ').replace('|', ' ').trim()
        val safeName = name.replace('\n', ' ').trim()
        context.settingsStore.edit { prefs ->
            val raw = prefs[KEY_RECENT_DEVICES].orEmpty()
            val current = raw.split('\n').filter { it.isNotBlank() && it.substringBefore('|') != safeId }
            val next = (listOf("$safeId|$safeName") + current).take(5).joinToString("\n")
            prefs[KEY_RECENT_DEVICES] = next
        }
    }

    suspend fun clearRecentDevices(context: Context) {
        context.settingsStore.edit { it.remove(KEY_RECENT_DEVICES) }
    }

    private fun positionKey(videoId: Long) = longPreferencesKey("pos_$videoId")

    /**
     * 与进度同时刻写下的「最后播放时间」，Wall-clock millis。
     * 单独一个 key 而不是把时间塞进 pos_ 值里：老版本的 pos_ 就是纯位置，
     * 改值格式会让升级用户的进度读不出来。
     */
    private fun playedKey(videoId: Long) = longPreferencesKey("played_$videoId")

    /** 小于 5 秒的位置没有记录价值，直接清除，避免「继续观看」列表堆积。 */
    suspend fun savePosition(context: Context, videoId: Long, positionMs: Long) {
        if (videoId <= 0L) return
        context.settingsStore.edit { prefs ->
            if (positionMs > 5_000L) {
                prefs[positionKey(videoId)] = positionMs
                prefs[playedKey(videoId)] = System.currentTimeMillis()
            } else {
                prefs.remove(positionKey(videoId))
                prefs.remove(playedKey(videoId))
            }
        }
    }

    suspend fun clearPosition(context: Context, videoId: Long) {
        if (videoId <= 0L) return
        context.settingsStore.edit { prefs ->
            prefs.remove(positionKey(videoId))
            prefs.remove(playedKey(videoId))
        }
    }

    suspend fun clearAllPositions(context: Context) {
        context.settingsStore.edit { prefs ->
            val keys = prefs.asMap().keys
                .filter { it.name.startsWith("pos_") || it.name.startsWith("played_") }
                .toList()
            keys.forEach { prefs.remove(it) }
        }
    }

    fun positions(context: Context): Flow<Map<Long, Long>> =
        context.settingsStore.data
            .catch { cause -> if (cause is IOException) emit(emptyPreferences()) else throw cause }
            .map { prefs ->
                buildMap {
                    prefs.asMap().forEach { (key, value) ->
                        if (key.name.startsWith("pos_") && value is Long) {
                            val id = key.name.removePrefix("pos_").toLongOrNull()
                            if (id != null) put(id, value)
                        }
                    }
                }
            }

    /** id → 最后一次播放的毫秒时间戳。升级前留下的记录没有时间，只能缺省。 */
    fun lastPlayed(context: Context): Flow<Map<Long, Long>> =
        context.settingsStore.data
            .catch { cause -> if (cause is IOException) emit(emptyPreferences()) else throw cause }
            .map { prefs ->
                buildMap {
                    prefs.asMap().forEach { (key, value) ->
                        if (key.name.startsWith("played_") && value is Long) {
                            val id = key.name.removePrefix("played_").toLongOrNull()
                            if (id != null) put(id, value)
                        }
                    }
                }
            }
}
