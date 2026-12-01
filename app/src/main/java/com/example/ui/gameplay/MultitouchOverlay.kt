package com.example.ui.gameplay

import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.IntSize
import com.example.engine.settings.HitboxLaneRect
import com.example.engine.settings.HitboxProfile
import kotlin.math.hypot

/**
 * Low-latency 10+ finger multitouch modifier using raw awaitPointerEventScope.
 * Supports:
 * - Independent tracking per PointerId (10+ simultaneous fingers)
 * - Automatic Slide Touch ("toque deslizante") across lanes without lifting
 * - Anti-accidental edge guard ignoring palm/bezel touches near borders
 * - Multi-finger per-lane refcounting so releasing one finger won't drop another holding the same lane
 */
fun Modifier.rhythmMultitouch(
    hitboxProfile: HitboxProfile,
    slideTouchEnabled: Boolean,
    edgeGuardPx: Float,
    onLaneDown: (lane: Int) -> Unit,
    onLaneUp: (lane: Int) -> Unit,
    onActivePointersChanged: ((Map<PointerId, Offset>) -> Unit)? = null
): Modifier = this.pointerInput(hitboxProfile, slideTouchEnabled, edgeGuardPx) {
    val activePointerLane = mutableMapOf<PointerId, Int>()
    val activePointerPositions = mutableMapOf<PointerId, Offset>()

    fun isEdgeBlocked(pos: Offset, size: IntSize): Boolean {
        if (edgeGuardPx <= 0f) return false
        return pos.x < edgeGuardPx ||
            pos.x > size.width - edgeGuardPx ||
            pos.y > size.height - edgeGuardPx
    }

    fun hitTestLane(pos: Offset, size: IntSize): Int? {
        if (size.width == 0 || size.height == 0) return null
        val nx = pos.x / size.width.toFloat()
        val ny = pos.y / size.height.toFloat()

        var bestLane: Int? = null
        var bestDist = Float.MAX_VALUE
        for (rect in hitboxProfile.lanes) {
            if (rect.containsNormalized(nx, ny)) {
                val dist = hypot(nx - rect.centerX, ny - rect.centerY)
                if (dist < bestDist) {
                    bestDist = dist
                    bestLane = rect.lane
                }
            }
        }
        return bestLane
    }

    fun laneStillHeldByAnotherPointer(lane: Int, excluding: PointerId): Boolean {
        return activePointerLane.any { (pid, activeLane) -> pid != excluding && activeLane == lane }
    }

    awaitPointerEventScope {
        while (true) {
            val event = awaitPointerEvent()
            val containerSize = size

            for (change in event.changes) {
                val pid = change.id
                val pos = change.position

                if (change.pressed && !change.previousPressed) {
                    // Pointer DOWN
                    if (!isEdgeBlocked(pos, containerSize)) {
                        val lane = hitTestLane(pos, containerSize)
                        activePointerPositions[pid] = pos
                        if (lane != null) {
                            val wasAlreadyHeld = laneStillHeldByAnotherPointer(lane, pid)
                            activePointerLane[pid] = lane
                            if (!wasAlreadyHeld) {
                                onLaneDown(lane)
                            }
                        }
                        change.consume()
                    }
                } else if (change.pressed && change.previousPressed) {
                    // Pointer MOVE
                    if (activePointerPositions.containsKey(pid)) {
                        activePointerPositions[pid] = pos
                        if (slideTouchEnabled) {
                            val prevLane = activePointerLane[pid]
                            val newLane = hitTestLane(pos, containerSize)
                            if (newLane != prevLane) {
                                if (prevLane != null && !laneStillHeldByAnotherPointer(prevLane, pid)) {
                                    onLaneUp(prevLane)
                                }
                                if (newLane != null) {
                                    val newAlreadyHeld = laneStillHeldByAnotherPointer(newLane, pid)
                                    activePointerLane[pid] = newLane
                                    if (!newAlreadyHeld) {
                                        onLaneDown(newLane)
                                    }
                                } else {
                                    activePointerLane.remove(pid)
                                }
                            }
                        }
                        change.consume()
                    }
                } else if (!change.pressed && change.previousPressed) {
                    // Pointer UP / CANCEL
                    activePointerPositions.remove(pid)
                    val prevLane = activePointerLane.remove(pid)
                    if (prevLane != null && !laneStillHeldByAnotherPointer(prevLane, pid)) {
                        onLaneUp(prevLane)
                    }
                    change.consume()
                }
            }

            onActivePointersChanged?.invoke(activePointerPositions.toMap())
        }
    }
}

private fun HitboxLaneRect.containsNormalized(nx: Float, ny: Float): Boolean {
    val halfW = width / 2f
    val halfH = height / 2f
    return nx >= centerX - halfW &&
        nx <= centerX + halfW &&
        ny >= centerY - halfH &&
        ny <= centerY + halfH
}
