package com.example.ui.gameplay

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.engine.gameplay.GameplayEngine
import com.example.engine.model.*
import com.example.engine.settings.GameplayConfig
import com.example.engine.settings.HitboxProfile
import com.example.engine.settings.HitboxShape
import com.example.engine.timing.TimingEngine
import com.example.ui.theme.*
import kotlin.math.*

@Composable
fun PlayfieldCanvas(
    engine: GameplayEngine,
    timingEngine: TimingEngine,
    config: GameplayConfig,
    hitboxProfile: HitboxProfile,
    songTimeMs: Double,
    frameTick: Long,
    modifier: Modifier = Modifier
) {
    val textMeasurer = rememberTextMeasurer()

    Canvas(modifier = modifier.fillMaxSize()) {
        // Touch frameTick so Compose invalidates draw on every frame
        @Suppress("UNUSED_VARIABLE")
        val tick = frameTick

        val w = size.width
        val h = size.height
        val keyCount = engine.chart.keyCount

        // Determine playfield lane geometry
        val maxPlayfieldFraction = when {
            config.middlescroll -> if (keyCount <= 6) 0.56f else 0.72f
            keyCount <= 4 -> 0.74f
            keyCount <= 8 -> 0.88f
            else -> 0.96f
        }
        val playfieldWidth = (w * maxPlayfieldFraction).coerceAtMost(h * 1.15f)
        val laneWidth = playfieldWidth / keyCount
        val playfieldLeft = (w - playfieldWidth) / 2f

        val receptorY = if (config.downscroll) h * 0.78f else h * 0.19f
        val scrollDir = if (config.downscroll) -1f else 1f // -1 means notes come from top down toward bottom receptor
        val pixelsPerBeat = (h * 0.175f) * config.scrollSpeed

        val timingState = timingEngine.stateAtTimeMs(songTimeMs)
        val currentVisualBeat = timingState.visualBeat

        // 1. Playfield lane backdrop & dividers
        drawRect(
            color = VoidBlack.copy(alpha = if (config.middlescroll) 0.84f else 0.72f),
            topLeft = Offset(playfieldLeft, 0f),
            size = Size(playfieldWidth, h)
        )

        for (lane in 0 until keyCount) {
            val laneX = playfieldLeft + lane * laneWidth
            val laneColor = LaneColorPalette.colorForLane(lane, keyCount)
            val laneState = engine.laneStates[lane]

            if (laneState.pressed || laneState.activeHoldOrRoll) {
                drawRect(
                    brush = Brush.verticalGradient(
                        colors = if (config.downscroll) {
                            listOf(Color.Transparent, laneColor.copy(alpha = 0.22f))
                        } else {
                            listOf(laneColor.copy(alpha = 0.22f), Color.Transparent)
                        },
                        startY = if (config.downscroll) receptorY - h * 0.45f else receptorY,
                        endY = if (config.downscroll) receptorY + 40f else receptorY + h * 0.45f
                    ),
                    topLeft = Offset(laneX, 0f),
                    size = Size(laneWidth, h)
                )
            }

            if (laneState.mineFlash > 0.01f) {
                drawRect(
                    color = CrimsonAlert.copy(alpha = laneState.mineFlash * 0.45f),
                    topLeft = Offset(laneX, 0f),
                    size = Size(laneWidth, h)
                )
            }

            if (lane > 0) {
                val isCenterSplit = keyCount >= 10 && lane == keyCount / 2
                drawLine(
                    color = if (isCenterSplit) NeonCyan.copy(alpha = 0.45f) else BorderSubtle.copy(alpha = 0.45f),
                    start = Offset(laneX, 0f),
                    end = Offset(laneX, h),
                    strokeWidth = if (isCenterSplit) 2.5f else 1f
                )
            }
        }

        // Playfield outer border glow
        drawLine(
            color = NeonCyan.copy(alpha = 0.45f),
            start = Offset(playfieldLeft, 0f),
            end = Offset(playfieldLeft, h),
            strokeWidth = 2f
        )
        drawLine(
            color = HotMagenta.copy(alpha = 0.45f),
            start = Offset(playfieldLeft + playfieldWidth, 0f),
            end = Offset(playfieldLeft + playfieldWidth, h),
            strokeWidth = 2f
        )

        // 2. Beat gridlines
        val minBeat = floor(timingState.beat - 4.0).toInt().coerceAtLeast(0)
        val maxBeat = ceil(timingState.beat + 12.0).toInt()
        for (b in minBeat..maxBeat) {
            val vb = timingEngine.beatToVisualBeat(b.toDouble())
            val y = receptorY + (vb - currentVisualBeat).toFloat() * pixelsPerBeat * scrollDir
            if (y in -20f..(h + 20f)) {
                val isMeasure = b % 4 == 0
                drawLine(
                    color = if (isMeasure) TextSecondary.copy(alpha = 0.28f) else BorderSubtle.copy(alpha = 0.16f),
                    start = Offset(playfieldLeft, y),
                    end = Offset(playfieldLeft + playfieldWidth, y),
                    strokeWidth = if (isMeasure) 2f else 1f
                )
            }
        }

        // 3. Receptors (Normal / Pressed / Confirmed)
        val noteSize = (laneWidth * 0.74f).coerceIn(22f, 86f)
        for (lane in 0 until keyCount) {
            val cx = playfieldLeft + laneWidth * (lane + 0.5f)
            val laneColor = LaneColorPalette.colorForLane(lane, keyCount)
            val laneState = engine.laneStates[lane]

            drawReceptor(
                lane = lane,
                keyCount = keyCount,
                center = Offset(cx, receptorY),
                noteSize = noteSize,
                laneColor = laneColor,
                state = laneState
            )
        }

        // 4. Notes (Holds & Rolls first, then Taps & Mines on top)
        val activeTimeSeconds = (songTimeMs / 1000.0).toFloat()
        for (runtime in engine.notesRuntime) {
            if (runtime.state == NotePlayState.COMPLETED || runtime.state == NotePlayState.EXPLODED) continue
            val note = runtime.note
            if (note.type != NoteType.HOLD && note.type != NoteType.ROLL) continue

            val headVb = if (runtime.state == NotePlayState.HOLDING) {
                currentVisualBeat
            } else {
                note.visualBeat
            }
            val headY = receptorY + (headVb - currentVisualBeat).toFloat() * pixelsPerBeat * scrollDir
            val tailY = receptorY + (note.endVisualBeat - currentVisualBeat).toFloat() * pixelsPerBeat * scrollDir

            val minY = min(headY, tailY)
            val maxY = max(headY, tailY)
            if (maxY < -noteSize || minY > h + noteSize) continue

            val cx = playfieldLeft + laneWidth * (note.lane + 0.5f)
            val laneColor = LaneColorPalette.colorForLane(note.lane, keyCount)
            val alpha = if (runtime.state == NotePlayState.MISSED) 0.30f else 0.92f
            val bodyWidth = noteSize * 0.52f

            drawSustainBody(
                centerX = cx,
                headY = headY,
                tailY = tailY,
                bodyWidth = bodyWidth,
                isRoll = note.type == NoteType.ROLL,
                isHolding = runtime.state == NotePlayState.HOLDING,
                baseColor = if (note.type == NoteType.ROLL) SolarGold else laneColor,
                alpha = alpha,
                timeSec = activeTimeSeconds
            )

            // Draw note head on top of hold body
            drawNoteHead(
                lane = note.lane,
                keyCount = keyCount,
                center = Offset(cx, headY),
                noteSize = noteSize,
                color = if (note.type == NoteType.ROLL) SolarGold else LaneColorPalette.snapColor(note.snapDivision),
                accentColor = laneColor,
                alpha = if (runtime.state == NotePlayState.MISSED) 0.35f else 1f
            )
        }

        // Tap & Mine notes
        for (runtime in engine.notesRuntime) {
            if (runtime.state != NotePlayState.PENDING) continue
            val note = runtime.note
            if (note.type == NoteType.HOLD || note.type == NoteType.ROLL) continue

            val y = receptorY + (note.visualBeat - currentVisualBeat).toFloat() * pixelsPerBeat * scrollDir
            if (y < -noteSize || y > h + noteSize) continue

            val cx = playfieldLeft + laneWidth * (note.lane + 0.5f)
            if (note.type == NoteType.MINE) {
                drawMine(Offset(cx, y), noteSize * 0.44f, activeTimeSeconds)
            } else {
                drawNoteHead(
                    lane = note.lane,
                    keyCount = keyCount,
                    center = Offset(cx, y),
                    noteSize = noteSize,
                    color = LaneColorPalette.snapColor(note.snapDivision),
                    accentColor = LaneColorPalette.colorForLane(note.lane, keyCount),
                    alpha = 1f
                )
            }
        }

        // 5. Touch Hitbox Zones Visualization (respecting opacity & shape)
        if (config.hitboxOpacity > 0.02f) {
            drawHitboxOverlayGuides(
                hitboxProfile = hitboxProfile,
                engine = engine,
                opacity = config.hitboxOpacity,
                shape = config.hitboxShape,
                textMeasurer = textMeasurer
            )
        }
    }
}

private fun DrawScope.drawReceptor(
    lane: Int,
    keyCount: Int,
    center: Offset,
    noteSize: Float,
    laneColor: Color,
    state: LaneVisualState
) {
    val scale = if (state.pressed) 0.88f else 1.0f
    val rSize = noteSize * scale

    // Confirmed hit ring shockwave
    if (state.confirmedPulse > 0.02f) {
        val ringRadius = noteSize * (0.65f + (1f - state.confirmedPulse) * 0.65f)
        drawCircle(
            color = laneColor.copy(alpha = state.confirmedPulse * 0.85f),
            radius = ringRadius,
            center = center,
            style = Stroke(width = 4.dp.toPx() * state.confirmedPulse)
        )
        drawCircle(
            color = Color.White.copy(alpha = state.confirmedPulse * 0.45f),
            radius = noteSize * 0.5f,
            center = center
        )
    }

    if (state.activeHoldOrRoll) {
        drawCircle(
            color = laneColor.copy(alpha = 0.35f),
            radius = noteSize * 0.72f,
            center = center
        )
    }

    val strokeColor = if (state.pressed) Color.White else laneColor.copy(alpha = 0.78f)
    val fillAlpha = if (state.pressed) 0.45f else 0.14f

    if (keyCount == 4) {
        val angle = arrowRotationFor4K(lane)
        rotate(degrees = angle, pivot = center) {
            val path = buildArrowPath(center, rSize * 0.52f)
            drawPath(path, color = laneColor.copy(alpha = fillAlpha))
            drawPath(path, color = strokeColor, style = Stroke(width = 2.5.dp.toPx()))
        }
    } else {
        // Sleek geometric receptor rounded frame for 1K-3K & 5K-18K
        val half = rSize * 0.46f
        val rectH = (rSize * 0.62f).coerceAtLeast(16f)
        drawRoundRect(
            color = laneColor.copy(alpha = fillAlpha),
            topLeft = Offset(center.x - half, center.y - rectH / 2f),
            size = Size(half * 2f, rectH),
            cornerRadius = CornerRadius(8.dp.toPx())
        )
        drawRoundRect(
            color = strokeColor,
            topLeft = Offset(center.x - half, center.y - rectH / 2f),
            size = Size(half * 2f, rectH),
            cornerRadius = CornerRadius(8.dp.toPx()),
            style = Stroke(width = 2.dp.toPx())
        )
    }
}

private fun DrawScope.drawNoteHead(
    lane: Int,
    keyCount: Int,
    center: Offset,
    noteSize: Float,
    color: Color,
    accentColor: Color,
    alpha: Float
) {
    if (keyCount == 4) {
        val angle = arrowRotationFor4K(lane)
        rotate(degrees = angle, pivot = center) {
            val path = buildArrowPath(center, noteSize * 0.50f)
            drawPath(path, color = color.copy(alpha = alpha))
            drawPath(path, color = Color.White.copy(alpha = alpha * 0.85f), style = Stroke(width = 1.8.dp.toPx()))
        }
    } else {
        val halfW = noteSize * 0.46f
        val noteH = (noteSize * 0.54f).coerceAtLeast(14f)
        drawRoundRect(
            brush = Brush.verticalGradient(
                colors = listOf(Color.White.copy(alpha = alpha * 0.9f), color.copy(alpha = alpha)),
                startY = center.y - noteH / 2f,
                endY = center.y + noteH / 2f
            ),
            topLeft = Offset(center.x - halfW, center.y - noteH / 2f),
            size = Size(halfW * 2f, noteH),
            cornerRadius = CornerRadius(7.dp.toPx())
        )
        drawRoundRect(
            color = accentColor.copy(alpha = alpha),
            topLeft = Offset(center.x - halfW, center.y - noteH / 2f),
            size = Size(halfW * 2f, noteH),
            cornerRadius = CornerRadius(7.dp.toPx()),
            style = Stroke(width = 1.5.dp.toPx())
        )
    }
}

private fun DrawScope.drawSustainBody(
    centerX: Float,
    headY: Float,
    tailY: Float,
    bodyWidth: Float,
    isRoll: Boolean,
    isHolding: Boolean,
    baseColor: Color,
    alpha: Float,
    timeSec: Float
) {
    val top = min(headY, tailY)
    val bottom = max(headY, tailY)
    val height = (bottom - top).coerceAtLeast(4f)
    val left = centerX - bodyWidth / 2f

    drawRoundRect(
        color = baseColor.copy(alpha = alpha * if (isHolding) 0.65f else 0.36f),
        topLeft = Offset(left, top),
        size = Size(bodyWidth, height),
        cornerRadius = CornerRadius(bodyWidth * 0.35f)
    )

    // Core beam
    val coreW = bodyWidth * 0.36f
    drawRect(
        color = Color.White.copy(alpha = alpha * if (isHolding) 0.85f else 0.45f),
        topLeft = Offset(centerX - coreW / 2f, top),
        size = Size(coreW, height)
    )

    // Roll animated stripes
    if (isRoll) {
        val spacing = 22f
        val offset = (timeSec * 140f) % spacing
        var y = top + offset
        while (y < bottom - 6f) {
            drawLine(
                color = Color.White.copy(alpha = alpha * 0.8f),
                start = Offset(left + 3f, y),
                end = Offset(left + bodyWidth - 3f, y - 8f),
                strokeWidth = 3f,
                cap = StrokeCap.Round
            )
            y += spacing
        }
    }
}

private fun DrawScope.drawMine(center: Offset, radius: Float, timeSec: Float) {
    rotate(degrees = timeSec * 110f, pivot = center) {
        val spikes = 8
        val path = Path()
        for (i in 0 until spikes * 2) {
            val angle = (i * PI / spikes).toFloat()
            val r = if (i % 2 == 0) radius * 1.15f else radius * 0.58f
            val px = center.x + cos(angle) * r
            val py = center.y + sin(angle) * r
            if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
        }
        path.close()
        drawPath(path, color = CrimsonAlert)
        drawPath(path, color = Color.White.copy(alpha = 0.85f), style = Stroke(width = 1.6.dp.toPx()))
    }
    drawCircle(
        color = VoidBlack,
        radius = radius * 0.32f,
        center = center
    )
}

private fun DrawScope.drawHitboxOverlayGuides(
    hitboxProfile: HitboxProfile,
    engine: GameplayEngine,
    opacity: Float,
    shape: HitboxShape,
    textMeasurer: TextMeasurer
) {
    val w = size.width
    val h = size.height
    for (rect in hitboxProfile.lanes) {
        val laneColor = LaneColorPalette.colorForLane(rect.lane, hitboxProfile.keyCount)
        val laneState = engine.laneStates.getOrNull(rect.lane)
        val pressed = laneState?.pressed == true
        val boxW = rect.width * w
        val boxH = rect.height * h
        val left = rect.centerX * w - boxW / 2f
        val top = rect.centerY * h - boxH / 2f

        val fillAlpha = if (pressed) (opacity + 0.35f).coerceAtMost(0.85f) else opacity * 0.45f
        val borderAlpha = if (pressed) 0.95f else (opacity + 0.2f).coerceAtMost(0.75f)

        when (shape) {
            HitboxShape.ROUNDED_PAD -> {
                drawRoundRect(
                    color = laneColor.copy(alpha = fillAlpha),
                    topLeft = Offset(left, top),
                    size = Size(boxW, boxH),
                    cornerRadius = CornerRadius(14.dp.toPx())
                )
                drawRoundRect(
                    color = laneColor.copy(alpha = borderAlpha),
                    topLeft = Offset(left, top),
                    size = Size(boxW, boxH),
                    cornerRadius = CornerRadius(14.dp.toPx()),
                    style = Stroke(width = if (pressed) 2.5.dp.toPx() else 1.2.dp.toPx())
                )
            }
            HitboxShape.CIRCLE -> {
                val radius = min(boxW, boxH) * 0.48f
                val center = Offset(rect.centerX * w, rect.centerY * h)
                drawCircle(color = laneColor.copy(alpha = fillAlpha), radius = radius, center = center)
                drawCircle(
                    color = laneColor.copy(alpha = borderAlpha),
                    radius = radius,
                    center = center,
                    style = Stroke(width = if (pressed) 2.5.dp.toPx() else 1.2.dp.toPx())
                )
            }
            HitboxShape.PILL_KEY -> {
                val radius = min(boxW, boxH) * 0.45f
                drawRoundRect(
                    color = laneColor.copy(alpha = fillAlpha),
                    topLeft = Offset(left, top),
                    size = Size(boxW, boxH),
                    cornerRadius = CornerRadius(radius)
                )
                drawRoundRect(
                    color = laneColor.copy(alpha = borderAlpha),
                    topLeft = Offset(left, top),
                    size = Size(boxW, boxH),
                    cornerRadius = CornerRadius(radius),
                    style = Stroke(width = if (pressed) 2.5.dp.toPx() else 1.2.dp.toPx())
                )
            }
        }

        val label = "${rect.lane + 1}"
        val measured = textMeasurer.measure(
            text = label,
            style = TextStyle(
                fontSize = if (hitboxProfile.keyCount >= 12) 10.sp else 12.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White.copy(alpha = (opacity + 0.35f).coerceAtMost(0.9f))
            )
        )
        drawText(
            textLayoutResult = measured,
            topLeft = Offset(
                rect.centerX * w - measured.size.width / 2f,
                rect.centerY * h - measured.size.height / 2f
            )
        )
    }
}

private fun arrowRotationFor4K(lane: Int): Float = when (lane) {
    0 -> 90f    // Left
    1 -> 0f     // Down
    2 -> 180f   // Up
    else -> -90f // Right
}

private fun buildArrowPath(center: Offset, radius: Float): Path {
    // Base arrow pointing DOWN, rotated by arrowRotationFor4K
    return Path().apply {
        moveTo(center.x, center.y + radius) // tip
        lineTo(center.x - radius, center.y - radius * 0.05f)
        lineTo(center.x - radius * 0.42f, center.y - radius * 0.05f)
        lineTo(center.x - radius * 0.42f, center.y - radius * 0.85f)
        lineTo(center.x + radius * 0.42f, center.y - radius * 0.85f)
        lineTo(center.x + radius * 0.42f, center.y - radius * 0.05f)
        lineTo(center.x + radius, center.y - radius * 0.05f)
        close()
    }
}
