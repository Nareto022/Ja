package com.example.engine.importer

import com.example.engine.model.*
import com.example.ui.theme.NeonCyan
import java.io.File
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

data class ParsedNote(
    val lane: Int, val type: NoteType,
    val timeMs: Double, val endTimeMs: Double,
    val beat: Double, val endBeat: Double
)

object ChartBuilder {
    private val divisions = intArrayOf(4, 8, 12, 16, 24, 32, 48, 64)

    fun build(
        id: String, title: String, artist: String, diffName: String,
        keys: Int, segments: List<BpmSegment>, notes: List<ParsedNote>,
        audioPath: String?, gridOrigin: Double = 0.0, level: Int? = null
    ): SongChart? {
        if (notes.isEmpty() || segments.isEmpty()) return null
        val sorted = notes.sortedBy { it.timeMs }
        val compiled = sorted.mapIndexed { i, n ->
            CompiledNote(
                id = i, lane = n.lane, beat = n.beat, endBeat = n.endBeat,
                type = n.type, timeMs = n.timeMs, endTimeMs = n.endTimeMs,
                visualBeat = n.beat, endVisualBeat = n.endBeat,
                snapDivision = snapOf(n.beat, segments, gridOrigin)
            )
        }
        val last = sorted.maxOf { max(it.timeMs, it.endTimeMs) }
        val seconds = max(1.0, last / 1000.0)
        val lvl = level ?: (sorted.size / seconds * 1.5).roundToInt().coerceIn(1, 30)
        return SongChart(
            id = id, title = title, subtitle = "", artist = artist,
            keyCount = keys, difficultyName = diffName, difficultyLevel = lvl,
            baseBpm = segments.first().bpm, durationMs = last + 2000.0,
            bpmSegments = segments, svSegments = emptyList(), stops = emptyList(),
            notes = compiled, synthStyle = SynthStyle.SYNTHWAVE,
            accentColor = NeonCyan, audioPath = audioPath
        )
    }

    private fun snapOf(beat: Double, segs: List<BpmSegment>, gridOrigin: Double): Int {
        val seg = segs.lastOrNull { it.startBeat <= beat + 1e-6 } ?: segs.first()
        val origin = if (seg === segs.first()) seg.startBeat + gridOrigin else seg.startBeat
        val rel = beat - origin
        for (d in divisions) {
            val q = rel / (4.0 / d)
            if (abs(q - q.roundToInt()) < 0.04) return d
        }
        return 64
    }
}

/** osu!mania (.osu), de 1K a 18K */
object OsuMania {
    fun parse(text: String, file: File): SongChart? {
        var section = ""
        val general = HashMap<String, String>()
        val meta = HashMap<String, String>()
        val diff = HashMap<String, String>()
        val pts = ArrayList<Pair<Double, Double>>()
        val hits = ArrayList<String>()

        for (raw in text.lineSequence()) {
            val line = raw.trim()
            if (line.isEmpty() || line.startsWith("//")) continue
            if (line.startsWith("[") && line.endsWith("]")) {
                section = line.substring(1, line.length - 1); continue
            }
            when (section) {
                "General", "Metadata", "Difficulty" -> {
                    val i = line.indexOf(':')
                    if (i > 0) {
                        val k = line.substring(0, i).trim()
                        val v = line.substring(i + 1).trim()
                        when (section) {
                            "General" -> general[k] = v
                            "Metadata" -> meta[k] = v
                            else -> diff[k] = v
                        }
                    }
                }
                "TimingPoints" -> {
                    val p = line.split(",")
                    val t = p.getOrNull(0)?.trim()?.toDoubleOrNull()
                    val bl = p.getOrNull(1)?.trim()?.toDoubleOrNull()
                    val uninherited = p.getOrNull(6)?.trim() != "0"
                    if (t != null && bl != null && bl > 0 && uninherited) pts.add(t to bl)
                }
                "HitObjects" -> hits.add(line)
            }
        }
        if (general["Mode"] != "3") return null
        val keys = diff["CircleSize"]?.toDoubleOrNull()?.toInt()?.coerceIn(1, 18) ?: return null

        pts.sortBy { it.first }
        val starts = ArrayList<Triple<Double, Double, Double>>()
        if (pts.isEmpty()) starts.add(Triple(0.0, 0.0, 120.0))
        for ((i, p) in pts.withIndex()) {
            val bpm = 60000.0 / p.second
            if (i == 0) starts.add(Triple(0.0, 0.0, bpm)) else {
                val (pm, pb, pbpm) = starts.last()
                val t = max(p.first, pm)
                starts.add(Triple(t, pb + (t - pm) * pbpm / 60000.0, bpm))
            }
        }
        fun msToBeat(t: Double): Double {
            val s = starts.lastOrNull { it.first <= t } ?: starts.first()
            return s.second + (t - s.first) * s.third / 60000.0
        }
        val segments = starts.map { BpmSegment(it.second, it.third) }
            .asReversed().distinctBy { it.startBeat }.asReversed()
        val gridOrigin = pts.firstOrNull()?.let { msToBeat(max(0.0, it.first)) } ?: 0.0

        val notes = hits.mapNotNull { l ->
            val p = l.split(",")
            if (p.size < 4) return@mapNotNull null
            val x = p[0].toDoubleOrNull() ?: return@mapNotNull null
            val t = p[2].toDoubleOrNull() ?: return@mapNotNull null
            val type = p[3].toIntOrNull() ?: return@mapNotNull null
            val lane = (x * keys / 512.0).toInt().coerceIn(0, keys - 1)
            if ((type and 128) != 0) {
                val end = p.getOrNull(5)?.substringBefore(":")?.toDoubleOrNull() ?: t
                ParsedNote(lane, NoteType.HOLD, t, end, msToBeat(t), msToBeat(end))
            } else {
                ParsedNote(lane, NoteType.TAP, t, t, msToBeat(t), msToBeat(t))
            }
        }

        val audio = general["AudioFilename"]
            ?.let { File(file.parentFile, it) }?.takeIf { it.exists() }?.absolutePath
        return ChartBuilder.build(
            id = "imp:" + file.absolutePath,
            title = meta["TitleUnicode"]?.takeIf { it.isNotBlank() } ?: meta["Title"] ?: "Sin titulo",
            artist = meta["ArtistUnicode"]?.takeIf { it.isNotBlank() } ?: meta["Artist"] ?: "",
            diffName = meta["Version"] ?: "osu",
            keys = keys, segments = segments, notes = notes,
            audioPath = audio, gridOrigin = gridOrigin
        )
    }
}
