package com.example

import com.example.engine.gameplay.GameplayEngine
import com.example.engine.model.*
import com.example.engine.settings.HitboxLayoutGenerator
import com.example.engine.timing.SampleCharts
import com.example.engine.timing.TimingEngine
import org.junit.Assert.*
import org.junit.Test

class Phase1EngineUnitTest {

    @Test
    fun `timing engine computes multi BPM and stop freeze accurately`() {
        val timing = TimingEngine(
            bpmSegmentsRaw = listOf(BpmSegment(0.0, 120.0), BpmSegment(4.0, 240.0)),
            svSegmentsRaw = listOf(SvSegment(0.0, 1.0), SvSegment(4.0, 1.5)),
            stopsRaw = listOf(StopSegment(2.0, 300.0))
        )

        // Beat 2.0 at 120 BPM = 1000ms (stop starts AFTER beat 2.0)
        assertEquals(1000.0, timing.beatToTimeMs(2.0), 0.1)
        // Inside stop at 1150ms -> beat stays frozen at 2.0
        val insideStop = timing.stateAtTimeMs(1150.0)
        assertTrue(insideStop.isStopped)
        assertEquals(2.0, insideStop.beat, 0.01)

        // Beat 4.0 = 2000ms + 300ms stop = 2300ms
        assertEquals(2300.0, timing.beatToTimeMs(4.0), 0.1)
        // Beat 6.0 = 2300ms + 2 * 250ms (240 BPM) = 2800ms
        assertEquals(2800.0, timing.beatToTimeMs(6.0), 0.1)
    }

    @Test
    fun `gameplay engine handles tap hold roll and mine correctly`() {
        val timing = TimingEngine(listOf(BpmSegment(0.0, 120.0)), emptyList(), emptyList())
        val notes = timing.compileNotes(
            listOf(
                RawNote(0, 1.0, 1.0, NoteType.TAP),       // 500ms
                RawNote(1, 2.0, 4.0, NoteType.HOLD),      // 1000ms..2000ms
                RawNote(2, 5.0, 7.0, NoteType.ROLL),      // 2500ms..3500ms
                RawNote(3, 8.0, 8.0, NoteType.MINE)       // 4000ms
            )
        )
        val chart = SongChart(
            id = "test", title = "Test", subtitle = "", artist = "",
            keyCount = 4, difficultyName = "TEST", difficultyLevel = 1,
            baseBpm = 120.0, durationMs = 5000.0,
            bpmSegments = timing.bpmSegments, svSegments = timing.svSegments,
            stops = emptyList(), notes = notes,
            synthStyle = SynthStyle.SYNTHWAVE, accentColor = com.example.ui.theme.NeonCyan
        )

        val engine = GameplayEngine(chart)
        // Hit Tap within Marvelous window (+8ms)
        engine.step(508.0)
        engine.onLaneDown(0, 508.0)
        engine.onLaneUp(0, 540.0)
        assertEquals(1, engine.marvelousCount)
        assertEquals(1, engine.combo)

        // Hold note: press at 1005ms, step to 2010ms, release
        engine.step(1005.0)
        engine.onLaneDown(1, 1005.0)
        engine.step(1500.0)
        engine.step(2010.0)
        engine.onLaneUp(1, 2010.0)
        assertEquals(2, engine.marvelousCount)
        assertEquals(NotePlayState.COMPLETED, engine.notesRuntime[1].state)

        // Roll note: press at 2500ms, re-tap at 2750ms, 3050ms, 3350ms, finish at 3520ms
        engine.step(2500.0)
        engine.onLaneDown(2, 2500.0)
        engine.onLaneUp(2, 2530.0)
        engine.step(2750.0)
        engine.onLaneDown(2, 2750.0)
        engine.onLaneUp(2, 2780.0)
        engine.step(3050.0)
        engine.onLaneDown(2, 3050.0)
        engine.onLaneUp(2, 3080.0)
        engine.step(3350.0)
        engine.onLaneDown(2, 3350.0)
        engine.step(3520.0)
        assertEquals(NotePlayState.COMPLETED, engine.notesRuntime[2].state)

        // Avoid Mine at 4000ms
        engine.step(4150.0)
        assertEquals(0, engine.minesHit)
        assertEquals(3, engine.combo)
    }

    @Test
    fun `hitbox layout generator builds 1K to 18K and splits 10K plus into two hand clusters`() {
        for (k in 1..18) {
            val portrait = HitboxLayoutGenerator.generateDefault(k, isLandscape = false)
            val landscape = HitboxLayoutGenerator.generateDefault(k, isLandscape = true)
            assertEquals(k, portrait.lanes.size)
            assertEquals(k, landscape.lanes.size)
        }

        val split18 = HitboxLayoutGenerator.generateDefault(18, isLandscape = false)
        // Left hand lanes 0..8 should all have centerX < 0.5, right hand lanes 9..17 > 0.5
        assertTrue(split18.lanes.take(9).all { it.centerX < 0.5f })
        assertTrue(split18.lanes.drop(9).all { it.centerX > 0.5f })
        // Dual rows should have distinct Y coordinates
        val distinctYs = split18.lanes.map { it.centerY }.distinct()
        assertEquals(2, distinctYs.size)
    }

    @Test
    fun `sample charts and sandbox charts compile cleanly for 1K to 18K`() {
        val builtIn = SampleCharts.getBuiltInCharts()
        assertEquals(5, builtIn.size)
        assertTrue(builtIn.any { it.keyCount == 18 })
        for (k in 1..18) {
            val sandbox = SampleCharts.buildCustomSandboxChart(k)
            assertEquals(k, sandbox.keyCount)
            assertTrue(sandbox.notes.isNotEmpty())
        }
    }
}
