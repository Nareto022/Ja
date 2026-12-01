package com.example.engine.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.pulseDataStore: DataStore<Preferences> by preferencesDataStore(name = "pulsestep_prefs")

class SettingsRepository(private val context: Context) {

    private object Keys {
        val SCROLL_SPEED = floatPreferencesKey("scroll_speed")
        val DOWNSCROLL = booleanPreferencesKey("downscroll")
        val MIDDLESCROLL = booleanPreferencesKey("middlescroll")
        val ORIENTATION = stringPreferencesKey("orientation")
        val AUDIO_OFFSET_MS = intPreferencesKey("audio_offset_ms")
        val TOUCH_OFFSET_MS = intPreferencesKey("touch_offset_ms")
        val HITBOX_OPACITY = floatPreferencesKey("hitbox_opacity")
        val HITBOX_SCALE = floatPreferencesKey("hitbox_scale")
        val HITBOX_SHAPE = stringPreferencesKey("hitbox_shape")
        val SLIDE_TOUCH = booleanPreferencesKey("slide_touch")
        val EDGE_GUARD_DP = floatPreferencesKey("edge_guard_dp")
        val HAPTIC_STRENGTH = stringPreferencesKey("haptic_strength")
        val AUTOPLAY_ENABLED = booleanPreferencesKey("autoplay_enabled")
        val MUSIC_VOLUME = floatPreferencesKey("music_volume")
        val HITSOUND_VOLUME = floatPreferencesKey("hitsound_volume")
        val NO_FAIL_PRACTICE = booleanPreferencesKey("no_fail_practice")
        val LOCK_SYSTEM_GESTURES = booleanPreferencesKey("lock_system_gestures")
    }

    private fun hitboxKey(keyCount: Int, isLandscape: Boolean): Preferences.Key<String> =
        stringPreferencesKey("hitbox_profile_${keyCount}_${if (isLandscape) "land" else "port"}")

    val configFlow: Flow<GameplayConfig> = context.pulseDataStore.data.map { prefs ->
        GameplayConfig(
            scrollSpeed = prefs[Keys.SCROLL_SPEED] ?: 2.0f,
            downscroll = prefs[Keys.DOWNSCROLL] ?: true,
            middlescroll = prefs[Keys.MIDDLESCROLL] ?: false,
            orientation = prefs[Keys.ORIENTATION]?.let { runCatching { PlayOrientation.valueOf(it) }.getOrNull() }
                ?: PlayOrientation.PORTRAIT,
            audioOffsetMs = prefs[Keys.AUDIO_OFFSET_MS] ?: 0,
            touchOffsetMs = prefs[Keys.TOUCH_OFFSET_MS] ?: 0,
            hitboxOpacity = prefs[Keys.HITBOX_OPACITY] ?: 0.38f,
            hitboxScale = prefs[Keys.HITBOX_SCALE] ?: 1.0f,
            hitboxShape = prefs[Keys.HITBOX_SHAPE]?.let { runCatching { HitboxShape.valueOf(it) }.getOrNull() }
                ?: HitboxShape.ROUNDED_PAD,
            slideTouchEnabled = prefs[Keys.SLIDE_TOUCH] ?: true,
            edgeGuardDp = prefs[Keys.EDGE_GUARD_DP] ?: 10f,
            hapticStrength = prefs[Keys.HAPTIC_STRENGTH]?.let { runCatching { HapticStrength.valueOf(it) }.getOrNull() }
                ?: HapticStrength.MEDIUM,
            autoplayEnabled = prefs[Keys.AUTOPLAY_ENABLED] ?: false,
            musicVolume = prefs[Keys.MUSIC_VOLUME] ?: 0.85f,
            hitsoundVolume = prefs[Keys.HITSOUND_VOLUME] ?: 0.80f,
            noFailPractice = prefs[Keys.NO_FAIL_PRACTICE] ?: false,
            lockSystemGestures = prefs[Keys.LOCK_SYSTEM_GESTURES] ?: true
        )
    }

    suspend fun updateConfig(transform: (GameplayConfig) -> GameplayConfig) {
        context.pulseDataStore.edit { prefs ->
            val current = GameplayConfig(
                scrollSpeed = prefs[Keys.SCROLL_SPEED] ?: 2.0f,
                downscroll = prefs[Keys.DOWNSCROLL] ?: true,
                middlescroll = prefs[Keys.MIDDLESCROLL] ?: false,
                orientation = prefs[Keys.ORIENTATION]?.let { runCatching { PlayOrientation.valueOf(it) }.getOrNull() }
                    ?: PlayOrientation.PORTRAIT,
                audioOffsetMs = prefs[Keys.AUDIO_OFFSET_MS] ?: 0,
                touchOffsetMs = prefs[Keys.TOUCH_OFFSET_MS] ?: 0,
                hitboxOpacity = prefs[Keys.HITBOX_OPACITY] ?: 0.38f,
                hitboxScale = prefs[Keys.HITBOX_SCALE] ?: 1.0f,
                hitboxShape = prefs[Keys.HITBOX_SHAPE]?.let { runCatching { HitboxShape.valueOf(it) }.getOrNull() }
                    ?: HitboxShape.ROUNDED_PAD,
                slideTouchEnabled = prefs[Keys.SLIDE_TOUCH] ?: true,
                edgeGuardDp = prefs[Keys.EDGE_GUARD_DP] ?: 10f,
                hapticStrength = prefs[Keys.HAPTIC_STRENGTH]?.let { runCatching { HapticStrength.valueOf(it) }.getOrNull() }
                    ?: HapticStrength.MEDIUM,
                autoplayEnabled = prefs[Keys.AUTOPLAY_ENABLED] ?: false,
                musicVolume = prefs[Keys.MUSIC_VOLUME] ?: 0.85f,
                hitsoundVolume = prefs[Keys.HITSOUND_VOLUME] ?: 0.80f,
                noFailPractice = prefs[Keys.NO_FAIL_PRACTICE] ?: false,
                lockSystemGestures = prefs[Keys.LOCK_SYSTEM_GESTURES] ?: true
            )
            val next = transform(current)
            prefs[Keys.SCROLL_SPEED] = next.scrollSpeed
            prefs[Keys.DOWNSCROLL] = next.downscroll
            prefs[Keys.MIDDLESCROLL] = next.middlescroll
            prefs[Keys.ORIENTATION] = next.orientation.name
            prefs[Keys.AUDIO_OFFSET_MS] = next.audioOffsetMs
            prefs[Keys.TOUCH_OFFSET_MS] = next.touchOffsetMs
            prefs[Keys.HITBOX_OPACITY] = next.hitboxOpacity
            prefs[Keys.HITBOX_SCALE] = next.hitboxScale
            prefs[Keys.HITBOX_SHAPE] = next.hitboxShape.name
            prefs[Keys.SLIDE_TOUCH] = next.slideTouchEnabled
            prefs[Keys.EDGE_GUARD_DP] = next.edgeGuardDp
            prefs[Keys.HAPTIC_STRENGTH] = next.hapticStrength.name
            prefs[Keys.AUTOPLAY_ENABLED] = next.autoplayEnabled
            prefs[Keys.MUSIC_VOLUME] = next.musicVolume
            prefs[Keys.HITSOUND_VOLUME] = next.hitsoundVolume
            prefs[Keys.NO_FAIL_PRACTICE] = next.noFailPractice
            prefs[Keys.LOCK_SYSTEM_GESTURES] = next.lockSystemGestures
        }
    }

    fun hitboxProfileFlow(keyCount: Int, isLandscape: Boolean, defaultScale: Float): Flow<HitboxProfile> {
        val key = hitboxKey(keyCount, isLandscape)
        return context.pulseDataStore.data.map { prefs ->
            val raw = prefs[key]
            if (raw.isNullOrBlank()) {
                HitboxLayoutGenerator.generateDefault(keyCount, isLandscape, defaultScale)
            } else {
                decodeProfile(keyCount, isLandscape, raw)
                    ?: HitboxLayoutGenerator.generateDefault(keyCount, isLandscape, defaultScale)
            }
        }
    }

    suspend fun saveHitboxProfile(profile: HitboxProfile) {
        val serialized = profile.lanes.joinToString(";") { lane ->
            "${lane.lane},${lane.centerX},${lane.centerY},${lane.width},${lane.height}"
        }
        context.pulseDataStore.edit { prefs ->
            prefs[hitboxKey(profile.keyCount, profile.isLandscape)] = serialized
        }
    }

    suspend fun resetHitboxProfile(keyCount: Int, isLandscape: Boolean) {
        context.pulseDataStore.edit { prefs ->
            prefs.remove(hitboxKey(keyCount, isLandscape))
        }
    }

    private fun decodeProfile(keyCount: Int, isLandscape: Boolean, raw: String): HitboxProfile? {
        return runCatching {
            val lanes = raw.split(";").mapNotNull { entry ->
                val parts = entry.split(",")
                if (parts.size != 5) null
                else HitboxLaneRect(
                    lane = parts[0].toInt(),
                    centerX = parts[1].toFloat(),
                    centerY = parts[2].toFloat(),
                    width = parts[3].toFloat(),
                    height = parts[4].toFloat()
                )
            }
            if (lanes.size == keyCount) HitboxProfile(keyCount, isLandscape, lanes.sortedBy { it.lane })
            else null
        }.getOrNull()
    }
}
