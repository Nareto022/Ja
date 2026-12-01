package com.example.engine.timing

import com.example.engine.model.*
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Deterministic timing engine supporting multi-BPM segments, StepMania-style Stops,
 * and Scroll Velocity (SV) multipliers.
 */
class TimingEngine(
    bpmSegmentsRaw: List<BpmSegment>,
    svSegmentsRaw: List<SvSegment>,
    stopsRaw: List<StopSegment>
) {
    val bpmSegments: List<BpmSegment> = bpmSegmentsRaw
        .ifEmpty { listOf(BpmSegment(0.0, 120.0)) }
        .sortedBy { it.startBeat }

    val svSegments: List<SvSegment> = svSegmentsRaw
        .ifEmpty { listOf(SvSegment(0.0, 1.0)) }
        .sortedBy { it.startBeat }

    val stops: List<StopSegment> = stopsRaw
        .sortedBy { it.beat }

    fun bpmAtBeat(beat: Double): Double {
        var current = bpmSegments.first().bpm
        for (seg in bpmSegments) {
            if (seg.startBeat <= beat + 1e-6) current = seg.bpm else break
        }
        return current
    }

    fun svAtBeat(beat: Double): Double {
        var current = svSegments.first().multiplier
        for (seg in svSegments) {
            if (seg.startBeat <= beat + 1e-6) current = seg.multiplier else break
        }
        return current
    }

    /**
     * Converts a musical beat to exact song timestamp in milliseconds.
     * Notes placed exactly on a stop beat hit as the stop begins; beats strictly after
     * the stop are delayed by stop.durationMs.
     */
    fun beatToTimeMs(targetBeat: Double): Double {
        var timeMs = 0.0
        var prevBeat = 0.0
        var currentBpm = bpmSegments.first().bpm

        for (i in 1 until bpmSegments.size) {
            val seg = bpmSegments[i]
            if (seg.startBeat >= targetBeat) break
            val deltaBeats = seg.startBeat - prevBeat
            if (deltaBeats > 0.0) {
                timeMs += deltaBeats * (60_000.0 / currentBpm)
            }
            prevBeat = seg.startBeat
            currentBpm = seg.bpm
        }

        val remainingBeats = targetBeat - prevBeat
        timeMs += remainingBeats * (60_000.0 / currentBpm)

        for (stop in stops) {
            if (stop.beat < targetBeat - 1e-6) {
                timeMs += stop.durationMs
            } else {
                break
            }
        }
        return timeMs
    }

    /**
     * Maps a beat into SV-warped visual beat space for rendering scrolling notes.
     */
    fun beatToVisualBeat(targetBeat: Double): Double {
        var visual = 0.0
        var prevBeat = 0.0
        var currentSv = svSegments.first().multiplier

        for (i in 1 until svSegments.size) {
            val seg = svSegments[i]
            if (seg.startBeat >= targetBeat) break
            val delta = seg.startBeat - prevBeat
            visual += delta * currentSv
            prevBeat = seg.startBeat
            currentSv = seg.multiplier
        }
        visual += (targetBeat - prevBeat) * currentSv
        return visual
    }

    /**
     * Given the current song playback timestamp (ms), computes:
     * - current musical beat (frozen on stop.beat during a stop)
     * - current visual beat (SV-warped)
     * - active BPM
     * - whether playback is currently inside a Stop freeze
     */
    data class PlaybackTimingState(
        val beat: Double,
        val visualBeat: Double,
        val bpm: Double,
        val isStopped: Boolean
    )

    fun stateAtTimeMs(timeMs: Double): PlaybackTimingState {
        if (timeMs < 0.0) {
            val firstBpm = bpmSegments.first().bpm
            val beat = timeMs / (60_000.0 / firstBpm)
            return PlaybackTimingState(
                beat = beat,
                visualBeat = beat * svSegments.first().multiplier,
                bpm = firstBpm,
                isStopped = false
            )
        }

        // Subtract stops encountered before timeMs, or freeze if inside a stop
        var remainingStopAdjustedMs = timeMs
        for (stop in stops) {
            val stopStartTime = beatToTimeMs(stop.beat)
            if (timeMs < stopStartTime) break
            if (timeMs <= stopStartTime + stop.durationMs) {
                val vBeat = beatToVisualBeat(stop.beat)
                return PlaybackTimingState(
                    beat = stop.beat,
                    visualBeat = vBeat,
                    bpm = bpmAtBeat(stop.beat),
                    isStopped = true
                )
            }
            remainingStopAdjustedMs -= stop.durationMs
        }

        var accumulatedMs = 0.0
        var prevBeat = 0.0
        var currentBpm = bpmSegments.first().bpm

        for (i in 1 until bpmSegments.size) {
            val seg = bpmSegments[i]
            val segDurationMs = (seg.startBeat - prevBeat) * (60_000.0 / currentBpm)
            if (accumulatedMs + segDurationMs >= remainingStopAdjustedMs) {
                val localMs = remainingStopAdjustedMs - accumulatedMs
                val beat = prevBeat + localMs / (60_000.0 / currentBpm)
                return PlaybackTimingState(
                    beat = beat,
                    visualBeat = beatToVisualBeat(beat),
                    bpm = currentBpm,
                    isStopped = false
                )
            }
            accumulatedMs += segDurationMs
            prevBeat = seg.startBeat
            currentBpm = seg.bpm
        }

        val localMs = remainingStopAdjustedMs - accumulatedMs
        val beat = prevBeat + localMs / (60_000.0 / currentBpm)
        return PlaybackTimingState(
            beat = beat,
            visualBeat = beatToVisualBeat(beat),
            bpm = currentBpm,
            isStopped = false
        )
    }

    fun compileNotes(rawNotes: List<RawNote>): List<CompiledNote> {
        return rawNotes
            .sortedWith(compareBy<RawNote> { it.beat }.thenBy { it.lane })
            .mapIndexed { index, raw ->
                val timeMs = beatToTimeMs(raw.beat)
                val endTimeMs = if (raw.endBeat > raw.beat) beatToTimeMs(raw.endBeat) else timeMs
                CompiledNote(
                    id = index,
                    lane = raw.lane,
                    beat = raw.beat,
                    endBeat = raw.endBeat,
                    type = raw.type,
                    timeMs = timeMs,
                    endTimeMs = endTimeMs,
                    visualBeat = beatToVisualBeat(raw.beat),
                    endVisualBeat = if (raw.endBeat > raw.beat) beatToVisualBeat(raw.endBeat) else beatToVisualBeat(raw.beat),
                    snapDivision = computeSnapDivision(raw.beat)
                )
            }
    }

    companion object {
        fun computeSnapDivision(beat: Double): Int {
            val frac = beat - kotlin.math.floor(beat)
            val candidates = intArrayOf(4, 8, 12, 16, 24, 32, 64)
            for (div in candidates) {
                val stepsPerBeat = div / 4.0
                val scaled = frac * stepsPerBeat
                if (abs(scaled - scaled.roundToInt()) < 0.02) {
                    return div
                }
            }
            return 64
        }
    }
}
