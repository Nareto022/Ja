package com.example.engine.model

import androidx.compose.ui.graphics.Color
import com.example.ui.theme.*

enum class NoteType {
    TAP,
    HOLD,
    ROLL,
    MINE
}

enum class Judgment(
    val displayName: String,
    val windowMs: Double,
    val weight: Double,
    val scorePoints: Int,
    val lifeDelta: Float,
    val color: Color,
    val breaksCombo: Boolean
) {
    MARVELOUS("MARVELOUS", 22.5, 1.00, 1000, +0.025f, JudgeMarvelous, false),
    PERFECT("PERFECT", 45.0, 0.98, 850, +0.018f, JudgePerfect, false),
    GREAT("GREAT", 90.0, 0.70, 500, +0.008f, JudgeGreat, false),
    GOOD("GOOD", 135.0, 0.40, 200, 0.000f, JudgeGood, true),
    BOO("BOO", 180.0, 0.00, 0, -0.050f, JudgeBoo, true),
    MISS("MISS", 999.0, 0.00, 0, -0.095f, JudgeMiss, true);

    companion object {
        fun fromAbsOffsetMs(absMs: Double): Judgment = when {
            absMs <= MARVELOUS.windowMs -> MARVELOUS
            absMs <= PERFECT.windowMs -> PERFECT
            absMs <= GREAT.windowMs -> GREAT
            absMs <= GOOD.windowMs -> GOOD
            absMs <= BOO.windowMs -> BOO
            else -> MISS
        }
    }
}

enum class Grade(val label: String, val minAccuracy: Double, val color: Color) {
    AAAA("AAAA", 99.5, JudgeMarvelous),
    AAA("AAA", 98.0, JudgePerfect),
    AA("AA", 93.0, NeonCyan),
    A("A", 85.0, JudgeGreat),
    B("B", 75.0, JudgeGood),
    C("C", 65.0, SolarGold),
    D("D", 50.0, JudgeBoo),
    F("F", 0.0, JudgeMiss);

    companion object {
        fun fromAccuracy(accuracy: Double, failed: Boolean): Grade {
            if (failed) return F
            return entries.firstOrNull { accuracy >= it.minAccuracy } ?: F
        }
    }
}

enum class SynthStyle {
    SYNTHWAVE,
    FUNK_GROOVE,
    HYPER_TRANCE,
    CYBER_MATRIX,
    OMEGA_CORE
}

data class BpmSegment(
    val startBeat: Double,
    val bpm: Double
)

data class SvSegment(
    val startBeat: Double,
    val multiplier: Double
)

data class StopSegment(
    val beat: Double,
    val durationMs: Double
)

data class RawNote(
    val lane: Int,
    val beat: Double,
    val endBeat: Double = beat,
    val type: NoteType = NoteType.TAP
)

data class CompiledNote(
    val id: Int,
    val lane: Int,
    val beat: Double,
    val endBeat: Double,
    val type: NoteType,
    val timeMs: Double,
    val endTimeMs: Double,
    val visualBeat: Double,
    val endVisualBeat: Double,
    val snapDivision: Int
)

data class SongChart(
    val id: String,
    val title: String,
    val subtitle: String,
    val artist: String,
    val keyCount: Int,
    val difficultyName: String,
    val difficultyLevel: Int,
    val baseBpm: Double,
    val durationMs: Double,
    val bpmSegments: List<BpmSegment>,
    val svSegments: List<SvSegment>,
    val stops: List<StopSegment>,
    val notes: List<CompiledNote>,
    val synthStyle: SynthStyle,
    val accentColor: Color,
    val audioPath: String? = null
)

enum class NotePlayState {
    PENDING,
    HOLDING,
    COMPLETED,
    MISSED,
    EXPLODED
}

data class ActiveNoteRuntime(
    val note: CompiledNote,
    var state: NotePlayState = NotePlayState.PENDING,
    var lastTickTimeMs: Double = 0.0,
    var rollDecayRemainingMs: Double = 0.0,
    var headJudgment: Judgment? = null
)
data class HitTimingSample(
    val songTimeMs: Double,
    val offsetMs: Double,
    val judgment: Judgment,
    val lane: Int
)

data class LaneVisualState(
    val pressed: Boolean = false,
    val confirmedPulse: Float = 0f,
    val activeHoldOrRoll: Boolean = false,
    val rollCharge: Float = 0f,
    val mineFlash: Float = 0f
)

data class JudgmentPopup(
    val id: Long,
    val judgment: Judgment,
    val offsetMs: Double?,
    val combo: Int,
    val timestampMs: Double
)

data class RunResult(
    val chartId: String,
    val chartTitle: String,
    val keyCount: Int,
    val score: Long,
    val accuracyPercent: Double,
    val grade: Grade,
    val maxCombo: Int,
    val marvelousCount: Int,
    val perfectCount: Int,
    val greatCount: Int,
    val goodCount: Int,
    val booCount: Int,
    val missCount: Int,
    val minesHit: Int,
    val failed: Boolean,
    val timingSamples: List<HitTimingSample>,
    val autoplayUsed: Boolean // Tracked internally, never shown on gameplay HUD
)

object LaneColorPalette {
    private val fourKeyColors = listOf(HotMagenta, NeonCyan, ElectricLime, SolarGold)
    private val maniaPalette = listOf(
        NeonCyan,
        TextPrimary,
        HotMagenta,
        SolarGold,
        ElectricLime,
        ElectricViolet,
        Color(0xFFFF8C42),
        Color(0xFF00F5D4),
        Color(0xFF60A5FA)
    )

    fun colorForLane(lane: Int, keyCount: Int): Color {
        if (keyCount == 4) return fourKeyColors[lane % 4]
        if (keyCount <= 9) {
            val mid = keyCount / 2
            return if (keyCount % 2 == 1 && lane == mid) {
                SolarGold
            } else {
                val mirrored = if (lane < mid) lane else keyCount - 1 - lane
                maniaPalette[mirrored % maniaPalette.size]
            }
        }
        // 10K-18K dual-hand symmetrical coloring
        val half = keyCount / 2
        val localIndex = if (lane < half) lane else lane - half
        return maniaPalette[localIndex % maniaPalette.size]
    }

    fun snapColor(division: Int): Color = when (division) {
        4 -> Snap4th
        8 -> Snap8th
        12 -> Snap12th
        16 -> Snap16th
        24 -> Snap24th
        32 -> Snap32nd
        else -> Snap64th
    }
}
