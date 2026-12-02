package com.example.engine.importer

import com.example.engine.model.*
import java.io.File

object SmImporter {
    fun parse(text: String, file: File): List<SongChart> {
        val clean = text.lineSequence().joinToString("\n") { it.substringBefore("//") }
        val tags = HashMap<String, String>()
        val blocks = ArrayList<String>()
        for (part in clean.split(";")) {
            val s = part.trim()
            if (!s.startsWith("#")) continue
            val i = s.indexOf(':')
            if (i < 0) continue
            val key = s.substring(1, i).trim().uppercase()
            val value = s.substring(i + 1)
            if (key == "NOTES") blocks.add(value) else tags[key] = value.trim()
        }

        val bpms = (tags["BPMS"] ?: "0=120").split(",").mapNotNull {
            val p = it.trim().split("=")
            val b = p.getOrNull(0)?.trim()?.toDoubleOrNull()
            val v = p.getOrNull(1)?.trim()?.toDoubleOrNull()
            if (b != null && v != null && v > 0) b to v else null
        }.sortedBy { it.first }.toMutableList()
        if (bpms.isEmpty()) bpms.add(0.0 to 120.0)
        if (bpms.first().first > 0.0) bpms.add(0, 0.0 to bpms.first().second)
        val segments = bpms.map { BpmSegment(it.first, it.second) }
        val offsetMs = (tags["OFFSET"]?.toDoubleOrNull() ?: 0.0) * 1000.0

        fun beatToMs(beat: Double): Double {
            var ms = 0.0
            var pb = bpms[0].first
            var pbpm = bpms[0].second
            for (i in 1 until bpms.size) {
                val (b, bpm) = bpms[i]
                if (b >= beat) break
                ms += (b - pb) * 60000.0 / pbpm
                pb = b; pbpm = bpm
            }
            return ms + (beat - pb) * 60000.0 / pbpm
        }

        val audio = tags["MUSIC"]?.let { File(file.parentFile, it) }
            ?.takeIf { it.exists() }?.absolutePath
        val result = ArrayList<SongChart>()

        blocks.forEachIndexed { idx, block ->
            val f = block.split(":")
            if (f.size < 6) return@forEachIndexed
            if (f[0].trim().startsWith("lights")) return@forEachIndexed
            val data = f[5]
            val measures = data.split(",").map { m ->
                m.lines().map { it.trim() }.filter { it.isNotEmpty() }
            }
            val cols = measures.firstOrNull { it.isNotEmpty() }?.first()?.length ?: 4
            val keys = cols.coerceIn(1, 18)
            val open = arrayOfNulls<Triple<NoteType, Double, Double>>(keys)
            val notes = ArrayList<ParsedNote>()

            measures.forEachIndexed { mi, rows ->
                rows.forEachIndexed { ri, row ->
                    val beat = mi * 4.0 + ri * 4.0 / rows.size
                    val t = beatToMs(beat) - offsetMs
                    for (lane in 0 until minOf(keys, row.length)) {
                        when (row[lane]) {
                            '1' -> notes.add(ParsedNote(lane, NoteType.TAP, t, t, beat, beat))
                            'M' -> notes.add(ParsedNote(lane, NoteType.MINE, t, t, beat, beat))
                            '2' -> open[lane] = Triple(NoteType.HOLD, beat, t)
                            '4' -> open[lane] = Triple(NoteType.ROLL, beat, t)
                            '3' -> open[lane]?.let { o ->
                                notes.add(ParsedNote(lane, o.first, o.third, t, o.second, beat))
                                open[lane] = null
                            }
                        }
                    }
                }
            }

            val diffName = f[2].trim().ifBlank { f[1].trim().ifBlank { "Chart" } }
            ChartBuilder.build(
                id = "imp:" + file.absolutePath + "#" + idx,
                title = tags["TITLE"] ?: "Sin titulo",
                artist = tags["ARTIST"] ?: "",
                diffName = diffName, keys = keys, segments = segments,
                notes = notes, audioPath = audio,
                level = f[3].trim().toIntOrNull()
            )?.let { result.add(it) }
        }
        return result
    }
}
