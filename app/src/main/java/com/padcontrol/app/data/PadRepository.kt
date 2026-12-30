package com.padcontrol.app.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.padcontrol.app.model.AppSettings
import com.padcontrol.app.model.CalibrationConfig
import com.padcontrol.app.model.CursorConfig
import com.padcontrol.app.model.CursorShape
import com.padcontrol.app.model.DefaultMappings
import com.padcontrol.app.model.PadAction
import com.padcontrol.app.model.PadButton
import com.padcontrol.app.model.StickRole
import com.padcontrol.app.model.SwipeDirection
import com.padcontrol.app.model.TouchActionType
import com.padcontrol.app.model.TouchPointMapping
import com.padcontrol.app.model.TouchProfile
import com.padcontrol.app.model.WorkMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject

private val Context.padDataStore: DataStore<Preferences> by preferencesDataStore(name = "padcontrol_prefs")

class PadRepository(private val context: Context) {

    private object Keys {
        val APP_SETTINGS = stringPreferencesKey("app_settings_json")
        val CURSOR_CONFIG = stringPreferencesKey("cursor_config_json")
        val BUTTON_MAP = stringPreferencesKey("button_map_json")
        val TOUCH_PROFILES = stringPreferencesKey("touch_profiles_json")
        val CALIBRATION = stringPreferencesKey("calibration_json")
    }

    val appSettingsFlow: Flow<AppSettings> = context.padDataStore.data.map { prefs ->
        decodeAppSettings(prefs[Keys.APP_SETTINGS])
    }

    val cursorConfigFlow: Flow<CursorConfig> = context.padDataStore.data.map { prefs ->
        decodeCursorConfig(prefs[Keys.CURSOR_CONFIG])
    }

    val buttonMapFlow: Flow<Map<PadButton, PadAction>> = context.padDataStore.data.map { prefs ->
        decodeButtonMap(prefs[Keys.BUTTON_MAP])
    }

    val touchProfilesFlow: Flow<List<TouchProfile>> = context.padDataStore.data.map { prefs ->
        decodeTouchProfiles(prefs[Keys.TOUCH_PROFILES])
    }

    val calibrationFlow: Flow<CalibrationConfig> = context.padDataStore.data.map { prefs ->
        decodeCalibration(prefs[Keys.CALIBRATION])
    }

    suspend fun updateAppSettings(transform: (AppSettings) -> AppSettings) {
        context.padDataStore.edit { prefs ->
            val current = decodeAppSettings(prefs[Keys.APP_SETTINGS])
            prefs[Keys.APP_SETTINGS] = encodeAppSettings(transform(current))
        }
    }

    suspend fun updateCursorConfig(transform: (CursorConfig) -> CursorConfig) {
        context.padDataStore.edit { prefs ->
            val current = decodeCursorConfig(prefs[Keys.CURSOR_CONFIG])
            prefs[Keys.CURSOR_CONFIG] = encodeCursorConfig(transform(current))
        }
    }

    suspend fun resetCursorConfig() {
        context.padDataStore.edit { prefs ->
            prefs[Keys.CURSOR_CONFIG] = encodeCursorConfig(CursorConfig())
        }
    }

    suspend fun updateButtonAction(button: PadButton, action: PadAction) {
        context.padDataStore.edit { prefs ->
            val current = decodeButtonMap(prefs[Keys.BUTTON_MAP]).toMutableMap()
            current[button] = action
            prefs[Keys.BUTTON_MAP] = encodeButtonMap(current)
        }
    }

    suspend fun resetButtonMap() {
        context.padDataStore.edit { prefs ->
            prefs[Keys.BUTTON_MAP] = encodeButtonMap(DefaultMappings.defaultButtonMap())
        }
    }

    suspend fun saveTouchProfiles(profiles: List<TouchProfile>) {
        context.padDataStore.edit { prefs ->
            prefs[Keys.TOUCH_PROFILES] = encodeTouchProfiles(profiles)
        }
    }

    suspend fun upsertTouchProfile(profile: TouchProfile) {
        context.padDataStore.edit { prefs ->
            val list = decodeTouchProfiles(prefs[Keys.TOUCH_PROFILES]).toMutableList()
            val idx = list.indexOfFirst { it.id == profile.id }
            if (idx >= 0) list[idx] = profile else list.add(profile)
            prefs[Keys.TOUCH_PROFILES] = encodeTouchProfiles(list)
        }
    }

    suspend fun deleteTouchProfile(profileId: String) {
        if (profileId == "default") return
        context.padDataStore.edit { prefs ->
            val list = decodeTouchProfiles(prefs[Keys.TOUCH_PROFILES]).filterNot { it.id == profileId }
            prefs[Keys.TOUCH_PROFILES] = encodeTouchProfiles(list)
        }
    }

    suspend fun updateCalibration(transform: (CalibrationConfig) -> CalibrationConfig) {
        context.padDataStore.edit { prefs ->
            val current = decodeCalibration(prefs[Keys.CALIBRATION])
            prefs[Keys.CALIBRATION] = encodeCalibration(transform(current))
        }
    }

    suspend fun exportAllToJson(): String {
        val prefs = context.padDataStore.data.first()
        return JSONObject().apply {
            put("version", 1)
            put("appSettings", JSONObject(encodeAppSettings(decodeAppSettings(prefs[Keys.APP_SETTINGS]))))
            put("cursorConfig", JSONObject(encodeCursorConfig(decodeCursorConfig(prefs[Keys.CURSOR_CONFIG]))))
            put("buttonMap", JSONObject(encodeButtonMap(decodeButtonMap(prefs[Keys.BUTTON_MAP]))))
            put("touchProfiles", JSONArray(encodeTouchProfiles(decodeTouchProfiles(prefs[Keys.TOUCH_PROFILES]))))
            put("calibration", JSONObject(encodeCalibration(decodeCalibration(prefs[Keys.CALIBRATION]))))
        }.toString(2)
    }

    suspend fun importAllFromJson(jsonText: String): Result<Unit> = runCatching {
        val root = JSONObject(jsonText)
        context.padDataStore.edit { prefs ->
            root.optJSONObject("appSettings")?.let {
                prefs[Keys.APP_SETTINGS] = encodeAppSettings(decodeAppSettings(it.toString()))
            }
            root.optJSONObject("cursorConfig")?.let {
                prefs[Keys.CURSOR_CONFIG] = encodeCursorConfig(decodeCursorConfig(it.toString()))
            }
            root.optJSONObject("buttonMap")?.let {
                prefs[Keys.BUTTON_MAP] = encodeButtonMap(decodeButtonMap(it.toString()))
            }
            root.optJSONArray("touchProfiles")?.let {
                prefs[Keys.TOUCH_PROFILES] = encodeTouchProfiles(decodeTouchProfiles(it.toString()))
            }
            root.optJSONObject("calibration")?.let {
                prefs[Keys.CALIBRATION] = encodeCalibration(decodeCalibration(it.toString()))
            }
        }
    }

    suspend fun resetAll() {
        context.padDataStore.edit { it.clear() }
    }

    // ==================== JSON 编解码 ====================

    private fun encodeAppSettings(s: AppSettings): String = JSONObject().apply {
        put("mappingEnabled", s.mappingEnabled)
        put("workMode", s.workMode.name)
        put("bootAutoPrompt", s.bootAutoPrompt)
        put("targetDeviceId", s.targetDeviceId)
        put("activeProfileId", s.activeProfileId)
        put("autoSwitchProfileByApp", s.autoSwitchProfileByApp)
        put("darkThemeMode", s.darkThemeMode)
        put("dpadCursorFallback", s.dpadCursorFallback)
        put("leftStickRole", s.leftStickRole.name)
        put("rightStickRole", s.rightStickRole.name)
        put("useRootJoystick", s.useRootJoystick)
    }.toString()

    private fun decodeAppSettings(raw: String?): AppSettings {
        if (raw.isNullOrBlank()) return AppSettings()
        return runCatching {
            val o = JSONObject(raw)
            AppSettings(
                mappingEnabled = o.optBoolean("mappingEnabled", true),
                workMode = runCatching { WorkMode.valueOf(o.optString("workMode", WorkMode.MOUSE.name)) }.getOrDefault(WorkMode.MOUSE),
                bootAutoPrompt = o.optBoolean("bootAutoPrompt", true),
                targetDeviceId = o.optInt("targetDeviceId", -1),
                activeProfileId = o.optString("activeProfileId", "default"),
                autoSwitchProfileByApp = o.optBoolean("autoSwitchProfileByApp", true),
                darkThemeMode = o.optInt("darkThemeMode", 0),
                dpadCursorFallback = o.optBoolean(
                    "dpadCursorFallback",
                    android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.UPSIDE_DOWN_CAKE
                ),
                leftStickRole = runCatching { StickRole.valueOf(o.optString("leftStickRole", StickRole.CURSOR.name)) }.getOrDefault(StickRole.CURSOR),
                rightStickRole = runCatching { StickRole.valueOf(o.optString("rightStickRole", StickRole.SCROLL.name)) }.getOrDefault(StickRole.SCROLL),
                useRootJoystick = o.optBoolean("useRootJoystick", false)
            )
        }.getOrDefault(AppSettings())
    }

    private fun encodeCursorConfig(c: CursorConfig): String = JSONObject().apply {
        put("deadzone", c.deadzone.toDouble())
        put("maxSpeedPxPerSec", c.maxSpeedPxPerSec.toDouble())
        put("gamma", c.gamma.toDouble())
        put("fineMultiplier", c.fineMultiplier.toDouble())
        put("fastMultiplier", c.fastMultiplier.toDouble())
        put("autoHideMs", c.autoHideMs)
        put("doubleClickMs", c.doubleClickMs)
        put("longPressMs", c.longPressMs)
        put("cursorSizeDp", c.cursorSizeDp.toDouble())
        put("cursorColorArgb", c.cursorColorArgb)
        put("cursorAlpha", c.cursorAlpha.toDouble())
        put("cursorShape", c.cursorShape.name)
        put("scrollSpeed", c.scrollSpeed.toDouble())
    }.toString()

    private fun decodeCursorConfig(raw: String?): CursorConfig {
        if (raw.isNullOrBlank()) return CursorConfig()
        return runCatching {
            val o = JSONObject(raw)
            CursorConfig(
                deadzone = o.optDouble("deadzone", 0.12).toFloat(),
                maxSpeedPxPerSec = o.optDouble("maxSpeedPxPerSec", 1800.0).toFloat(),
                gamma = o.optDouble("gamma", 1.6).toFloat(),
                fineMultiplier = o.optDouble("fineMultiplier", 0.25).toFloat(),
                fastMultiplier = o.optDouble("fastMultiplier", 2.0).toFloat(),
                autoHideMs = o.optLong("autoHideMs", 3000L),
                doubleClickMs = o.optLong("doubleClickMs", 250L),
                longPressMs = o.optLong("longPressMs", 500L),
                cursorSizeDp = o.optDouble("cursorSizeDp", 26.0).toFloat(),
                cursorColorArgb = o.optInt("cursorColorArgb", 0xFF38BDF8.toInt()),
                cursorAlpha = o.optDouble("cursorAlpha", 0.92).toFloat(),
                cursorShape = runCatching { CursorShape.valueOf(o.optString("cursorShape", CursorShape.ARROW.name)) }.getOrDefault(CursorShape.ARROW),
                scrollSpeed = o.optDouble("scrollSpeed", 1.0).toFloat()
            )
        }.getOrDefault(CursorConfig())
    }

    private fun encodeButtonMap(map: Map<PadButton, PadAction>): String = JSONObject().apply {
        map.forEach { (k, v) -> put(k.name, v.name) }
    }.toString()

    private fun decodeButtonMap(raw: String?): Map<PadButton, PadAction> {
        val base = DefaultMappings.defaultButtonMap().toMutableMap()
        if (raw.isNullOrBlank()) return base
        runCatching {
            val o = JSONObject(raw)
            PadButton.entries.forEach { btn ->
                val v = o.optString(btn.name, "")
                if (v.isNotEmpty()) {
                    runCatching { base[btn] = PadAction.valueOf(v) }
                }
            }
        }
        return base
    }

    private fun encodeTouchProfiles(list: List<TouchProfile>): String = JSONArray().apply {
        list.forEach { p ->
            put(JSONObject().apply {
                put("id", p.id)
                put("name", p.name)
                put("packageName", p.packageName)
                put("mappings", JSONArray().apply {
                    p.mappings.forEach { m ->
                        put(JSONObject().apply {
                            put("id", m.id)
                            put("button", m.button.name)
                            put("label", m.label)
                            put("xNorm", m.xNorm.toDouble())
                            put("yNorm", m.yNorm.toDouble())
                            put("actionType", m.actionType.name)
                            put("durationMs", m.durationMs)
                            put("swipeDistanceNorm", m.swipeDistanceNorm.toDouble())
                            put("swipeDirection", m.swipeDirection.name)
                            put("rapidIntervalMs", m.rapidIntervalMs)
                            put("radiusNorm", m.radiusNorm.toDouble())
                            put("isLandscape", m.isLandscape)
                        })
                    }
                })
            })
        }
    }.toString()

    private fun decodeTouchProfiles(raw: String?): List<TouchProfile> {
        if (raw.isNullOrBlank()) return DefaultMappings.defaultTouchProfiles()
        return runCatching {
            val arr = JSONArray(raw)
            val result = mutableListOf<TouchProfile>()
            for (i in 0 until arr.length()) {
                val po = arr.getJSONObject(i)
                val mArr = po.optJSONArray("mappings") ?: JSONArray()
                val mappings = mutableListOf<TouchPointMapping>()
                for (j in 0 until mArr.length()) {
                    val mo = mArr.getJSONObject(j)
                    val btn = runCatching { PadButton.valueOf(mo.getString("button")) }.getOrNull() ?: continue
                    mappings.add(
                        TouchPointMapping(
                            id = mo.optString("id", "m_${i}_$j"),
                            button = btn,
                            label = mo.optString("label", btn.label),
                            xNorm = mo.optDouble("xNorm", 0.5).toFloat().coerceIn(0f, 1f),
                            yNorm = mo.optDouble("yNorm", 0.5).toFloat().coerceIn(0f, 1f),
                            actionType = runCatching { TouchActionType.valueOf(mo.optString("actionType", TouchActionType.TAP.name)) }.getOrDefault(TouchActionType.TAP),
                            durationMs = mo.optLong("durationMs", 60L),
                            swipeDistanceNorm = mo.optDouble("swipeDistanceNorm", 0.18).toFloat(),
                            swipeDirection = runCatching { SwipeDirection.valueOf(mo.optString("swipeDirection", SwipeDirection.UP.name)) }.getOrDefault(SwipeDirection.UP),
                            rapidIntervalMs = mo.optLong("rapidIntervalMs", 120L),
                            radiusNorm = mo.optDouble("radiusNorm", 0.14).toFloat().coerceIn(0.05f, 0.35f),
                            isLandscape = mo.optBoolean("isLandscape", false)
                        )
                    )
                }
                result.add(
                    TouchProfile(
                        id = po.optString("id", "profile_$i"),
                        name = po.optString("name", "自定义方案"),
                        packageName = po.optString("packageName", ""),
                        mappings = mappings
                    )
                )
            }
            if (result.isEmpty()) DefaultMappings.defaultTouchProfiles() else result
        }.getOrDefault(DefaultMappings.defaultTouchProfiles())
    }

    private fun encodeCalibration(c: CalibrationConfig): String = JSONObject().apply {
        put("leftOffsetX", c.leftOffsetX.toDouble())
        put("leftOffsetY", c.leftOffsetY.toDouble())
        put("rightOffsetX", c.rightOffsetX.toDouble())
        put("rightOffsetY", c.rightOffsetY.toDouble())
        put("triggerThreshold", c.triggerThreshold.toDouble())
        put("swapRightStickAxes", c.swapRightStickAxes)
    }.toString()

    private fun decodeCalibration(raw: String?): CalibrationConfig {
        if (raw.isNullOrBlank()) return CalibrationConfig()
        return runCatching {
            val o = JSONObject(raw)
            CalibrationConfig(
                leftOffsetX = o.optDouble("leftOffsetX", 0.0).toFloat(),
                leftOffsetY = o.optDouble("leftOffsetY", 0.0).toFloat(),
                rightOffsetX = o.optDouble("rightOffsetX", 0.0).toFloat(),
                rightOffsetY = o.optDouble("rightOffsetY", 0.0).toFloat(),
                triggerThreshold = o.optDouble("triggerThreshold", 0.25).toFloat(),
                swapRightStickAxes = o.optBoolean("swapRightStickAxes", false)
            )
        }.getOrDefault(CalibrationConfig())
    }
}
