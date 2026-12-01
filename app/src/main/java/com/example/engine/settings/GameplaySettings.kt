package com.example.engine.settings

import kotlin.math.ceil

enum class PlayOrientation(val label: String) {
    AUTO("Auto"),
    PORTRAIT("Vertical"),
    LANDSCAPE("Horizontal")
}

enum class HitboxShape(val label: String) {
    ROUNDED_PAD("Pad"),
    CIRCLE("Círculo"),
    PILL_KEY("Tecla")
}

enum class HapticStrength(val label: String, val durationMs: Long, val amplitude: Int) {
    OFF("Off", 0L, 0),
    LIGHT("Suave", 10L, 70),
    MEDIUM("Media", 16L, 140),
    HEAVY("Fuerte", 24L, 220)
}

/**
 * Normalized hitbox coordinates in [0f..1f] relative to the playfield container.
 */
data class HitboxLaneRect(
    val lane: Int,
    val centerX: Float,
    val centerY: Float,
    val width: Float,
    val height: Float
)

data class HitboxProfile(
    val keyCount: Int,
    val isLandscape: Boolean,
    val lanes: List<HitboxLaneRect>
)

data class GameplayConfig(
    val scrollSpeed: Float = 2.0f,
    val downscroll: Boolean = true,
    val middlescroll: Boolean = false,
    val orientation: PlayOrientation = PlayOrientation.PORTRAIT,
    val audioOffsetMs: Int = 0,
    val touchOffsetMs: Int = 0,
    val hitboxOpacity: Float = 0.38f,
    val hitboxScale: Float = 1.0f,
    val hitboxShape: HitboxShape = HitboxShape.ROUNDED_PAD,
    val slideTouchEnabled: Boolean = true,
    val edgeGuardDp: Float = 10f,
    val hapticStrength: HapticStrength = HapticStrength.MEDIUM,
    val autoplayEnabled: Boolean = false, // Stealth: never displayed during gameplay
    val musicVolume: Float = 0.85f,
    val hitsoundVolume: Float = 0.80f,
    val noFailPractice: Boolean = false,
    val lockSystemGestures: Boolean = true
)

object HitboxLayoutGenerator {

    fun generateDefault(
        keyCount: Int,
        isLandscape: Boolean,
        scale: Float = 1.0f
    ): HitboxProfile {
        val clampedKeys = keyCount.coerceIn(1, 18)
        val clampedScale = scale.coerceIn(0.65f, 1.45f)
        val rects = mutableListOf<HitboxLaneRect>()

        if (clampedKeys <= 9) {
            // Single ergonomic bottom row, wider than visual receptors
            val horizontalSpan = if (isLandscape) 0.82f else 0.94f
            val leftMargin = (1f - horizontalSpan) / 2f
            val baseSlotW = horizontalSpan / clampedKeys
            val padW = (baseSlotW * 0.94f * clampedScale).coerceAtMost(baseSlotW * 1.15f)
            val padH = ((if (isLandscape) 0.34f else 0.24f) * clampedScale).coerceIn(0.14f, 0.40f)
            val centerY = if (isLandscape) 0.78f else 0.83f

            for (i in 0 until clampedKeys) {
                val cx = leftMargin + baseSlotW * (i + 0.5f)
                rects += HitboxLaneRect(
                    lane = i,
                    centerX = cx,
                    centerY = centerY,
                    width = padW,
                    height = padH
                )
            }
        } else {
            // 10K-18K: Two-hand split dual-row layout so 10+ fingers never crowd
            val leftCount = clampedKeys / 2
            val rightCount = clampedKeys - leftCount

            fun buildHandCluster(
                startLane: Int,
                count: Int,
                regionStartX: Float,
                regionEndX: Float
            ) {
                val topRowCount = count / 2
                val bottomRowCount = count - topRowCount
                val regionW = regionEndX - regionStartX

                val topY = if (isLandscape) 0.56f else 0.65f
                val bottomY = if (isLandscape) 0.82f else 0.86f
                val rowH = ((if (isLandscape) 0.22f else 0.17f) * clampedScale).coerceIn(0.11f, 0.25f)

                val bottomSlotW = regionW / bottomRowCount.coerceAtLeast(1)
                val topSlotW = regionW / topRowCount.coerceAtLeast(1)

                // Lower row gets first half of the hand's keys, upper row gets upper keys
                for (local in 0 until bottomRowCount) {
                    val laneIdx = startLane + local
                    val cx = regionStartX + bottomSlotW * (local + 0.5f)
                    rects += HitboxLaneRect(
                        lane = laneIdx,
                        centerX = cx,
                        centerY = bottomY,
                        width = (bottomSlotW * 0.92f * clampedScale).coerceAtMost(bottomSlotW * 1.08f),
                        height = rowH
                    )
                }
                for (local in 0 until topRowCount) {
                    val laneIdx = startLane + bottomRowCount + local
                    val cx = regionStartX + topSlotW * (local + 0.5f)
                    rects += HitboxLaneRect(
                        lane = laneIdx,
                        centerX = cx,
                        centerY = topY,
                        width = (topSlotW * 0.92f * clampedScale).coerceAtMost(topSlotW * 1.08f),
                        height = rowH
                    )
                }
            }

            val sideGap = if (isLandscape) 0.08f else 0.03f
            buildHandCluster(0, leftCount, 0.02f, 0.5f - sideGap / 2f)
            buildHandCluster(leftCount, rightCount, 0.5f + sideGap / 2f, 0.98f)
        }

        return HitboxProfile(
            keyCount = clampedKeys,
            isLandscape = isLandscape,
            lanes = rects.sortedBy { it.lane }
        )
    }
}
