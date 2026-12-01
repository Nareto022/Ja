package com.example.engine.gameplay

import com.example.engine.model.*
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Pure Kotlin gameplay state machine for 1K-18K rhythm charts.
 * Supports Tap, Hold, Roll, and Mine notes, Stealth Autoplay, StepMania life/accuracy/grade,
 * and configurable hold release tolerance for mobile touchscreens.
 */
class GameplayEngine(
    val chart: SongChart,
    private val autoplayEnabled: Boolean = false,
    private val noFailPractice: Boolean = false,
    private val holdReleaseToleranceMs: Double = 140.0,
    private val rollTimeoutMs: Double = 390.0
) {
    sealed interface FeedbackEvent {
        data class NoteHit(val lane: Int, val judgment: Judgment) : FeedbackEvent
        data class HoldTick(val lane: Int) : FeedbackEvent
        data class MineExploded(val lane: Int) : FeedbackEvent
    }

    val notesRuntime: MutableList<ActiveNoteRuntime> =
        chart.notes.map { ActiveNoteRuntime(it) }.toMutableList()

    val laneStates: Array<LaneVisualState> = Array(chart.keyCount) { LaneVisualState() }
    private val laneHeldByPlayer = BooleanArray(chart.keyCount)
    private val laneAutoReleaseAtMs = DoubleArray(chart.keyCount) { -1.0 }
    private val laneAutoRollNextTapMs = DoubleArray(chart.keyCount) { -1.0 }

    var health: Float = 0.55f
        private set
    var failed: Boolean = false
        private set
    var score: Long = 0L
        private set
    var combo: Int = 0
        private set
    var maxCombo: Int = 0
        private set

    var marvelousCount = 0; private set
    var perfectCount = 0; private set
    var greatCount = 0; private set
    var goodCount = 0; private set
    var booCount = 0; private set
    var missCount = 0; private set
    var minesHit = 0; private set

    private var totalWeightEarned = 0.0
    private var totalJudgedObjects = 0
    private var nextPopupId = 1L

    var latestPopup: JudgmentPopup? = null
        private set

    val timingSamples = mutableListOf<HitTimingSample>()
    var songFinished: Boolean = false
        private set

    private val pendingFeedback = mutableListOf<FeedbackEvent>()
    private var lastStepTimeMs: Double? = null

    fun drainFeedbackEvents(): List<FeedbackEvent> {
        if (pendingFeedback.isEmpty()) return emptyList()
        val copy = pendingFeedback.toList()
        pendingFeedback.clear()
        return copy
    }

    fun accuracyPercent(): Double {
        if (totalJudgedObjects == 0) return 100.0
        return ((totalWeightEarned / totalJudgedObjects) * 100.0).coerceIn(0.0, 100.0)
    }

    fun step(songTimeMs: Double) {
        val prevTime = lastStepTimeMs ?: songTimeMs
        val dtMs = (songTimeMs - prevTime).coerceIn(0.0, 80.0)
        lastStepTimeMs = songTimeMs

        // Decay visual pulses
        for (i in laneStates.indices) {
            val s = laneStates[i]
            val nextConfirm = max(0f, s.confirmedPulse - (dtMs / 160.0).toFloat())
            val nextMine = max(0f, s.mineFlash - (dtMs / 260.0).toFloat())
            if (nextConfirm != s.confirmedPulse || nextMine != s.mineFlash) {
                laneStates[i] = s.copy(confirmedPulse = nextConfirm, mineFlash = nextMine)
            }
        }

        // Stealth Autoplay simulation (no HUD badge ever displayed)
        if (autoplayEnabled) {
            runAutoplayStep(songTimeMs)
        }

        // Process active Holds, Rolls, Mines, and late Misses
        for (runtime in notesRuntime) {
            val note = runtime.note
            when (runtime.state) {
                NotePlayState.PENDING -> {
                    if (note.type == NoteType.MINE) {
                        if (songTimeMs > note.timeMs + 110.0) {
                            runtime.state = NotePlayState.COMPLETED
                        }
                    } else if (songTimeMs > note.timeMs + Judgment.BOO.windowMs) {
                        // Missed note
                        runtime.state = NotePlayState.MISSED
                        registerMiss(note.lane, songTimeMs)
                    }
                }

                NotePlayState.HOLDING -> {
                    if (note.type == NoteType.HOLD) {
                        if (!laneHeldByPlayer[note.lane] && !autoplayEnabled) {
                            // Released before end?
                            if (songTimeMs < note.endTimeMs - holdReleaseToleranceMs) {
                                runtime.state = NotePlayState.MISSED
                                registerHoldOrRollDrop(note.lane, songTimeMs)
                                continue
                            }
                        }
                        if (songTimeMs >= note.endTimeMs) {
                            runtime.state = NotePlayState.COMPLETED
                            score += 400
                            health = (health + 0.015f).coerceIn(0f, 1f)
                            pulseLaneConfirm(note.lane)
                            pendingFeedback += FeedbackEvent.HoldTick(note.lane)
                        } else if (songTimeMs - runtime.lastTickTimeMs >= 130.0) {
                            runtime.lastTickTimeMs = songTimeMs
                            score += 45
                        }
                    } else if (note.type == NoteType.ROLL) {
                        runtime.rollDecayRemainingMs -= dtMs
                        if (songTimeMs >= note.endTimeMs) {
                            runtime.state = NotePlayState.COMPLETED
                            score += 500
                            health = (health + 0.02f).coerceIn(0f, 1f)
                            pulseLaneConfirm(note.lane)
                            pendingFeedback += FeedbackEvent.HoldTick(note.lane)
                        } else if (runtime.rollDecayRemainingMs <= 0.0 && songTimeMs < note.endTimeMs - 110.0) {
                            runtime.state = NotePlayState.MISSED
                            registerHoldOrRollDrop(note.lane, songTimeMs)
                        } else if (songTimeMs - runtime.lastTickTimeMs >= 130.0) {
                            runtime.lastTickTimeMs = songTimeMs
                            score += 55
                        }
                    }
                }

                else -> Unit
            }
        }

        // Refresh active hold/roll glow per lane
        for (lane in 0 until chart.keyCount) {
            val activeHold = notesRuntime.firstOrNull {
                it.note.lane == lane && it.state == NotePlayState.HOLDING
            }
            val rollCharge = if (activeHold?.note?.type == NoteType.ROLL) {
                (activeHold.rollDecayRemainingMs / rollTimeoutMs).toFloat().coerceIn(0f, 1f)
            } else 0f
            laneStates[lane] = laneStates[lane].copy(
                activeHoldOrRoll = activeHold != null,
                rollCharge = rollCharge
            )
        }

        if (songTimeMs >= chart.durationMs) {
            songFinished = true
        }
    }

    fun onLaneDown(lane: Int, inputTimeMs: Double) {
        if (lane !in 0 until chart.keyCount || failed) return
        laneHeldByPlayer[lane] = true
        laneStates[lane] = laneStates[lane].copy(pressed = true)

        // 1) Check if an active ROLL in this lane needs re-tapping
        val activeRoll = notesRuntime.firstOrNull {
            it.note.lane == lane && it.note.type == NoteType.ROLL && it.state == NotePlayState.HOLDING
        }
        if (activeRoll != null) {
            activeRoll.rollDecayRemainingMs = rollTimeoutMs
            score += 80
            pulseLaneConfirm(lane)
            pendingFeedback += FeedbackEvent.HoldTick(lane)
            return
        }

        // 2) Check for MINE collision inside mine window
        val mineHit = notesRuntime.firstOrNull {
            it.note.lane == lane &&
                it.note.type == NoteType.MINE &&
                it.state == NotePlayState.PENDING &&
                abs(inputTimeMs - it.note.timeMs) <= 95.0
        }
        if (mineHit != null) {
            mineHit.state = NotePlayState.EXPLODED
            minesHit++
            combo = 0
            applyHealthDelta(-0.14f)
            laneStates[lane] = laneStates[lane].copy(mineFlash = 1f)
            latestPopup = JudgmentPopup(
                id = nextPopupId++,
                judgment = Judgment.BOO,
                offsetMs = null,
                combo = 0,
                timestampMs = inputTimeMs
            )
            pendingFeedback += FeedbackEvent.MineExploded(lane)
            return
        }

        // 3) Find closest pending hittable note in lane
        val candidate = notesRuntime
            .filter {
                it.note.lane == lane &&
                    it.state == NotePlayState.PENDING &&
                    it.note.type != NoteType.MINE &&
                    abs(inputTimeMs - it.note.timeMs) <= Judgment.BOO.windowMs
            }
            .minByOrNull { abs(inputTimeMs - it.note.timeMs) }
            ?: return

        val signedOffsetMs = inputTimeMs - candidate.note.timeMs
        val judgment = Judgment.fromAbsOffsetMs(abs(signedOffsetMs))
        candidate.headJudgment = judgment

        registerHit(lane, judgment, signedOffsetMs, inputTimeMs)

        when (candidate.note.type) {
            NoteType.TAP -> {
                candidate.state = if (judgment == Judgment.BOO) NotePlayState.MISSED else NotePlayState.COMPLETED
            }
            NoteType.HOLD -> {
                if (judgment == Judgment.BOO) {
                    candidate.state = NotePlayState.MISSED
                } else {
                    candidate.state = NotePlayState.HOLDING
                    candidate.lastTickTimeMs = inputTimeMs
                }
            }
            NoteType.ROLL -> {
                if (judgment == Judgment.BOO) {
                    candidate.state = NotePlayState.MISSED
                } else {
                    candidate.state = NotePlayState.HOLDING
                    candidate.lastTickTimeMs = inputTimeMs
                    candidate.rollDecayRemainingMs = rollTimeoutMs
                }
            }
            NoteType.MINE -> Unit
        }
    }

    fun onLaneUp(lane: Int, inputTimeMs: Double) {
        if (lane !in 0 until chart.keyCount) return
        laneHeldByPlayer[lane] = false
        laneStates[lane] = laneStates[lane].copy(pressed = false)

        // Immediately check any holding HOLD note in this lane
        val activeHold = notesRuntime.firstOrNull {
            it.note.lane == lane && it.note.type == NoteType.HOLD && it.state == NotePlayState.HOLDING
        }
        if (activeHold != null) {
            if (inputTimeMs >= activeHold.note.endTimeMs - holdReleaseToleranceMs) {
                activeHold.state = NotePlayState.COMPLETED
                score += 400
                health = (health + 0.015f).coerceIn(0f, 1f)
                pulseLaneConfirm(lane)
            } else {
                activeHold.state = NotePlayState.MISSED
                registerHoldOrRollDrop(lane, inputTimeMs)
            }
        }
    }

    private fun runAutoplayStep(songTimeMs: Double) {
        // Release completed tap presses
        for (lane in 0 until chart.keyCount) {
            val relAt = laneAutoReleaseAtMs[lane]
            if (relAt > 0.0 && songTimeMs >= relAt) {
                laneAutoReleaseAtMs[lane] = -1.0
                onLaneUp(lane, songTimeMs)
            }
        }

        // Hit pending notes right on beat
        for (runtime in notesRuntime) {
            val n = runtime.note
            if (runtime.state == NotePlayState.PENDING && n.type != NoteType.MINE) {
                if (songTimeMs >= n.timeMs - 1.5) {
                    onLaneDown(n.lane, n.timeMs)
                    if (n.type == NoteType.TAP) {
                        laneAutoReleaseAtMs[n.lane] = songTimeMs + 55.0
                    } else if (n.type == NoteType.HOLD) {
                        laneAutoReleaseAtMs[n.lane] = n.endTimeMs + 10.0
                    } else if (n.type == NoteType.ROLL) {
                        laneAutoReleaseAtMs[n.lane] = n.endTimeMs + 10.0
                        laneAutoRollNextTapMs[n.lane] = songTimeMs + 160.0
                    }
                }
            } else if (runtime.state == NotePlayState.HOLDING && n.type == NoteType.ROLL) {
                val nextTap = laneAutoRollNextTapMs[n.lane]
                if (nextTap > 0.0 && songTimeMs >= nextTap && songTimeMs < n.endTimeMs) {
                    laneAutoRollNextTapMs[n.lane] = songTimeMs + 160.0
                    onLaneDown(n.lane, songTimeMs)
                }
            }
        }
    }

    private fun registerHit(lane: Int, judgment: Judgment, signedOffsetMs: Double, inputTimeMs: Double) {
        when (judgment) {
            Judgment.MARVELOUS -> marvelousCount++
            Judgment.PERFECT -> perfectCount++
            Judgment.GREAT -> greatCount++
            Judgment.GOOD -> goodCount++
            Judgment.BOO -> booCount++
            Judgment.MISS -> missCount++
        }
        totalWeightEarned += judgment.weight
        totalJudgedObjects++

        if (judgment.breaksCombo) {
            combo = 0
        } else {
            combo++
            maxCombo = max(maxCombo, combo)
            pulseLaneConfirm(lane)
        }

        val comboBonus = min(combo, 50) * 8
        score += judgment.scorePoints + if (!judgment.breaksCombo) comboBonus else 0
        applyHealthDelta(judgment.lifeDelta)

        timingSamples += HitTimingSample(
            songTimeMs = inputTimeMs,
            offsetMs = signedOffsetMs,
            judgment = judgment,
            lane = lane
        )

        latestPopup = JudgmentPopup(
            id = nextPopupId++,
            judgment = judgment,
            offsetMs = signedOffsetMs,
            combo = combo,
            timestampMs = inputTimeMs
        )
        pendingFeedback += FeedbackEvent.NoteHit(lane, judgment)
    }

    private fun registerMiss(lane: Int, timeMs: Double) {
        missCount++
        totalJudgedObjects++
        combo = 0
        applyHealthDelta(Judgment.MISS.lifeDelta)
        latestPopup = JudgmentPopup(
            id = nextPopupId++,
            judgment = Judgment.MISS,
            offsetMs = null,
            combo = 0,
            timestampMs = timeMs
        )
    }

    private fun registerHoldOrRollDrop(lane: Int, timeMs: Double) {
        combo = 0
        applyHealthDelta(-0.06f)
        latestPopup = JudgmentPopup(
            id = nextPopupId++,
            judgment = Judgment.BOO,
            offsetMs = null,
            combo = 0,
            timestampMs = timeMs
        )
    }

    private fun applyHealthDelta(delta: Float) {
        health = (health + delta).coerceIn(0f, 1f)
        if (health <= 0.0001f && !noFailPractice && !autoplayEnabled) {
            failed = true
        }
    }

    private fun pulseLaneConfirm(lane: Int) {
        laneStates[lane] = laneStates[lane].copy(confirmedPulse = 1f)
    }

    fun buildRunResult(): RunResult {
        val acc = accuracyPercent()
        return RunResult(
            chartId = chart.id,
            chartTitle = chart.title,
            keyCount = chart.keyCount,
            score = score,
            accuracyPercent = acc,
            grade = Grade.fromAccuracy(acc, failed),
            maxCombo = maxCombo,
            marvelousCount = marvelousCount,
            perfectCount = perfectCount,
            greatCount = greatCount,
            goodCount = goodCount,
            booCount = booCount,
            missCount = missCount,
            minesHit = minesHit,
            failed = failed,
            timingSamples = timingSamples.toList(),
            autoplayUsed = autoplayEnabled
        )
    }
}
