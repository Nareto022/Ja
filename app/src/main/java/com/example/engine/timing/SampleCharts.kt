package com.example.engine.timing

import com.example.engine.model.*
import com.example.ui.theme.*
import kotlin.math.max

object SampleCharts {

    fun getBuiltInCharts(): List<SongChart> = listOf(
        buildNeonVelocity4K(),
        buildFunkyCrossover6K(),
        buildHyperCascade9K(),
        buildDualMatrix12K(),
        buildOmegaOverload18K()
    )

    fun buildCustomSandboxChart(keyCount: Int): SongChart {
        val clampedKeys = keyCount.coerceIn(1, 18)
        val bpmSegments = listOf(
            BpmSegment(0.0, 136.0),
            BpmSegment(32.0, 154.0)
        )
        val svSegments = listOf(
            SvSegment(0.0, 1.0),
            SvSegment(32.0, 1.25),
            SvSegment(48.0, 1.0)
        )
        val stops = listOf(
            StopSegment(31.5, 220.0)
        )
        val engine = TimingEngine(bpmSegments, svSegments, stops)
        val raw = mutableListOf<RawNote>()

        // Warmup single-note staircase across all lanes
        var beat = 4.0
        var lane = 0
        while (beat < 28.0) {
            if (beat == 12.0 || beat == 20.0) {
                // Hold note showcase
                raw += RawNote(lane % clampedKeys, beat, beat + 1.5, NoteType.HOLD)
                if (clampedKeys >= 2) {
                    raw += RawNote((lane + clampedKeys / 2) % clampedKeys, beat, beat + 1.5, NoteType.HOLD)
                }
                beat += 2.0
            } else {
                raw += RawNote(lane % clampedKeys, beat, beat, NoteType.TAP)
                if (clampedKeys >= 6 && (beat * 2).toInt() % 4 == 0) {
                    // Add chord on opposite hand
                    raw += RawNote((lane + clampedKeys / 2) % clampedKeys, beat, beat, NoteType.TAP)
                }
                beat += 0.5
            }
            lane++
        }

        // Roll note + mine showcase before BPM jump
        raw += RawNote(0, 28.0, 30.5, NoteType.ROLL)
        if (clampedKeys >= 2) {
            raw += RawNote(clampedKeys - 1, 29.0, 29.0, NoteType.MINE)
        }

        // Fast 16th/8th stream section at 154 BPM
        beat = 32.0
        while (beat < 64.0) {
            val l1 = ((beat * 2).toInt()) % clampedKeys
            raw += RawNote(l1, beat, beat, NoteType.TAP)
            if (clampedKeys >= 4 && ((beat * 2).toInt() % 3 == 0)) {
                val l2 = (l1 + max(1, clampedKeys / 2)) % clampedKeys
                raw += RawNote(l2, beat, beat, NoteType.TAP)
            }
            if (clampedKeys >= 10 && ((beat * 2).toInt() % 8 == 0)) {
                // Simultaneous multi-finger chord
                raw += RawNote(1 % clampedKeys, beat, beat, NoteType.TAP)
                raw += RawNote((clampedKeys - 2).coerceAtLeast(0), beat, beat, NoteType.TAP)
            }
            beat += 0.5
        }

        val compiled = engine.compileNotes(raw.distinctBy { it.lane to it.beat })
        val durationMs = engine.beatToTimeMs(68.0)

        return SongChart(
            id = "sandbox_${clampedKeys}k",
            title = "Sandbox ${clampedKeys}K Lab",
            subtitle = "Prueba libre de multitouch $clampedKeys teclas",
            artist = "PulseStep Synth",
            keyCount = clampedKeys,
            difficultyName = "${clampedKeys}K CUSTOM",
            difficultyLevel = (clampedKeys + 2).coerceAtMost(20),
            baseBpm = 136.0,
            durationMs = durationMs,
            bpmSegments = bpmSegments,
            svSegments = svSegments,
            stops = stops,
            notes = compiled,
            synthStyle = SynthStyle.CYBER_MATRIX,
            accentColor = NeonCyan
        )
    }

    private fun buildNeonVelocity4K(): SongChart {
        val bpmSegments = listOf(
            BpmSegment(0.0, 138.0),
            BpmSegment(32.0, 164.0),
            BpmSegment(56.0, 138.0)
        )
        val svSegments = listOf(
            SvSegment(0.0, 1.0),
            SvSegment(24.0, 0.75),
            SvSegment(32.0, 1.35),
            SvSegment(56.0, 1.0)
        )
        val stops = listOf(
            StopSegment(31.5, 240.0)
        )
        val engine = TimingEngine(bpmSegments, svSegments, stops)
        val raw = mutableListOf<RawNote>()

        // Intro groove (beats 4..16)
        val introPattern = listOf(
            0 to 4.0, 1 to 4.5, 2 to 5.0, 3 to 5.5,
            2 to 6.0, 1 to 6.5, 0 to 7.0, 3 to 7.5,
            0 to 8.0, 2 to 8.5, 1 to 9.0, 3 to 9.5,
            1 to 10.0, 2 to 10.5, 0 to 11.0, 3 to 11.0
        )
        introPattern.forEach { (l, b) -> raw += RawNote(l, b) }

        // Holds + Mine hazard (beats 12..24)
        raw += RawNote(0, 12.0, 14.0, NoteType.HOLD)
        raw += RawNote(3, 12.0, 14.0, NoteType.HOLD)
        raw += RawNote(1, 13.0, 13.0, NoteType.MINE)
        raw += RawNote(2, 15.0, 15.0, NoteType.TAP)
        raw += RawNote(1, 16.0, 17.5, NoteType.HOLD)
        raw += RawNote(2, 18.0, 19.5, NoteType.HOLD)
        raw += RawNote(0, 20.0, 22.0, NoteType.ROLL)
        raw += RawNote(3, 21.0, 21.0, NoteType.MINE)

        // Slow SV buildup (beats 24..31.5)
        var b = 24.0
        var idx = 0
        while (b <= 31.5) {
            raw += RawNote(idx % 4, b)
            if (idx % 4 == 0) raw += RawNote((idx + 2) % 4, b)
            b += 0.5
            idx++
        }

        // High BPM drop (beats 32..56)
        b = 32.0
        idx = 0
        val dropSeq = intArrayOf(0, 2, 1, 3, 2, 0, 3, 1)
        while (b < 56.0) {
            val l = dropSeq[idx % dropSeq.size]
            raw += RawNote(l, b)
            if (idx % 8 == 0) {
                raw += RawNote((l + 1) % 4, b)
            }
            if (idx % 16 == 12) {
                raw += RawNote((l + 2) % 4, b, b, NoteType.MINE)
            }
            b += 0.25
            idx++
        }

        // Outro holds (beats 56..64)
        raw += RawNote(0, 56.0, 58.0, NoteType.HOLD)
        raw += RawNote(3, 56.0, 58.0, NoteType.HOLD)
        raw += RawNote(1, 59.0, 61.0, NoteType.HOLD)
        raw += RawNote(2, 59.0, 61.0, NoteType.HOLD)
        raw += RawNote(0, 62.0)
        raw += RawNote(1, 62.5)
        raw += RawNote(2, 63.0)
        raw += RawNote(3, 63.5)

        val compiled = engine.compileNotes(raw.distinctBy { it.lane to it.beat })
        return SongChart(
            id = "neon_velocity_4k",
            title = "Neon Velocity",
            subtitle = "BPM Shift + SV + Stop + Roll + Mines",
            artist = "KuroBeat",
            keyCount = 4,
            difficultyName = "HARD 4K",
            difficultyLevel = 9,
            baseBpm = 138.0,
            durationMs = engine.beatToTimeMs(66.0),
            bpmSegments = bpmSegments,
            svSegments = svSegments,
            stops = stops,
            notes = compiled,
            synthStyle = SynthStyle.SYNTHWAVE,
            accentColor = NeonCyan
        )
    }

    private fun buildFunkyCrossover6K(): SongChart {
        val bpmSegments = listOf(BpmSegment(0.0, 128.0))
        val svSegments = listOf(SvSegment(0.0, 1.0), SvSegment(32.0, 1.15))
        val engine = TimingEngine(bpmSegments, svSegments, emptyList())
        val raw = mutableListOf<RawNote>()

        val seq = intArrayOf(0, 1, 2, 5, 4, 3, 1, 4)
        var b = 4.0
        var i = 0
        while (b < 58.0) {
            if (i % 16 == 8) {
                raw += RawNote(0, b, b + 1.5, NoteType.HOLD)
                raw += RawNote(5, b, b + 1.5, NoteType.HOLD)
                b += 2.0
            } else {
                raw += RawNote(seq[i % seq.size], b)
                if (i % 6 == 0) raw += RawNote((seq[i % seq.size] + 3) % 6, b)
                b += if (i % 4 == 3) 0.25 else 0.5
            }
            i++
        }
        raw += RawNote(2, 58.0, 60.5, NoteType.ROLL)
        raw += RawNote(3, 58.0, 60.5, NoteType.ROLL)

        return SongChart(
            id = "funky_crossover_6k",
            title = "Funky Crossover",
            subtitle = "Sincopado estilo FNF en 6 teclas",
            artist = "VexPulse",
            keyCount = 6,
            difficultyName = "FUNK 6K",
            difficultyLevel = 11,
            baseBpm = 128.0,
            durationMs = engine.beatToTimeMs(64.0),
            bpmSegments = bpmSegments,
            svSegments = svSegments,
            stops = emptyList(),
            notes = engine.compileNotes(raw.distinctBy { it.lane to it.beat }),
            synthStyle = SynthStyle.FUNK_GROOVE,
            accentColor = HotMagenta
        )
    }

    private fun buildHyperCascade9K(): SongChart {
        val bpmSegments = listOf(BpmSegment(0.0, 152.0))
        val svSegments = listOf(SvSegment(0.0, 1.0))
        val engine = TimingEngine(bpmSegments, svSegments, emptyList())
        val raw = mutableListOf<RawNote>()

        var b = 4.0
        var step = 0
        while (b < 60.0) {
            val l = step % 9
            raw += RawNote(l, b)
            if (step % 8 == 0) {
                // 3-note chord across left, center, right
                raw += RawNote(1, b)
                raw += RawNote(4, b)
                raw += RawNote(7, b)
            } else if (step % 12 == 5) {
                raw += RawNote((l + 4) % 9, b, b + 1.0, NoteType.HOLD)
            }
            b += 0.5
            step++
        }

        return SongChart(
            id = "hyper_cascade_9k",
            title = "Hyper Cascade",
            subtitle = "Escaleras y acordes de 9 teclas",
            artist = "AetherWave",
            keyCount = 9,
            difficultyName = "MANIA 9K",
            difficultyLevel = 14,
            baseBpm = 152.0,
            durationMs = engine.beatToTimeMs(64.0),
            bpmSegments = bpmSegments,
            svSegments = svSegments,
            stops = emptyList(),
            notes = engine.compileNotes(raw.distinctBy { it.lane to it.beat }),
            synthStyle = SynthStyle.HYPER_TRANCE,
            accentColor = ElectricLime
        )
    }

    private fun buildDualMatrix12K(): SongChart {
        val bpmSegments = listOf(BpmSegment(0.0, 140.0), BpmSegment(32.0, 156.0))
        val svSegments = listOf(SvSegment(0.0, 1.0), SvSegment(32.0, 1.2))
        val engine = TimingEngine(bpmSegments, svSegments, emptyList())
        val raw = mutableListOf<RawNote>()

        var b = 4.0
        var i = 0
        while (b < 60.0) {
            val leftLane = i % 6
            val rightLane = 6 + (5 - (i % 6))
            raw += RawNote(leftLane, b)
            if (i % 2 == 0) raw += RawNote(rightLane, b)
            if (i % 16 == 4) {
                raw += RawNote(0, b, b + 1.5, NoteType.HOLD)
                raw += RawNote(11, b, b + 1.5, NoteType.HOLD)
            }
            b += 0.5
            i++
        }

        return SongChart(
            id = "dual_matrix_12k",
            title = "Dual Matrix",
            subtitle = "Split automático 2 filas · 12 teclas",
            artist = "HexDrive",
            keyCount = 12,
            difficultyName = "SPLIT 12K",
            difficultyLevel = 16,
            baseBpm = 140.0,
            durationMs = engine.beatToTimeMs(64.0),
            bpmSegments = bpmSegments,
            svSegments = svSegments,
            stops = emptyList(),
            notes = engine.compileNotes(raw.distinctBy { it.lane to it.beat }),
            synthStyle = SynthStyle.CYBER_MATRIX,
            accentColor = SolarGold
        )
    }

    private fun buildOmegaOverload18K(): SongChart {
        val bpmSegments = listOf(BpmSegment(0.0, 132.0))
        val svSegments = listOf(SvSegment(0.0, 1.0))
        val engine = TimingEngine(bpmSegments, svSegments, emptyList())
        val raw = mutableListOf<RawNote>()

        var b = 4.0
        var i = 0
        while (b < 60.0) {
            val leftLane = i % 9
            val rightLane = 9 + ((i * 2) % 9)
            raw += RawNote(leftLane, b)
            raw += RawNote(rightLane, b)
            if (i % 8 == 0) {
                // 4-finger symmetric burst
                raw += RawNote((leftLane + 3) % 9, b)
                raw += RawNote(9 + ((rightLane + 4) % 9), b)
            }
            if (i % 16 == 10) {
                raw += RawNote(4, b, b + 1.5, NoteType.ROLL)
                raw += RawNote(13, b, b + 1.5, NoteType.ROLL)
            }
            b += 0.5
            i++
        }

        return SongChart(
            id = "omega_overload_18k",
            title = "Omega Overload",
            subtitle = "Prueba extrema multitouch 18 teclas",
            artist = "NyxCore",
            keyCount = 18,
            difficultyName = "OMEGA 18K",
            difficultyLevel = 20,
            baseBpm = 132.0,
            durationMs = engine.beatToTimeMs(64.0),
            bpmSegments = bpmSegments,
            svSegments = svSegments,
            stops = emptyList(),
            notes = engine.compileNotes(raw.distinctBy { it.lane to it.beat }),
            synthStyle = SynthStyle.OMEGA_CORE,
            accentColor = ElectricViolet
        )
    }
}
