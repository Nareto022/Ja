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

data class S