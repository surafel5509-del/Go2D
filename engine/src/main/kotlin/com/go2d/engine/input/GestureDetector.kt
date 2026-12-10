package com.go2d.engine.input

import com.go2d.core.math.MathUtils
import com.go2d.core.math.Vector2
import kotlin.math.abs
import kotlin.math.atan2

/**
 * Multi-touch gesture recognition: tap, double tap, long press, drag/pan,
 * fling, pinch zoom and rotation. Works on the shared [InputState].
 */
class GestureDetector {
    var longPressTimeout: Float = 0.5f
    var doubleTapTimeout: Float = 0.3f
    var dragSlop: Float = 8f
    var flingVelocityThreshold: Float = 100f
    var pinchEnabled: Boolean = true
    var rotateEnabled: Boolean = true
    var tapMaxDistance: Float = 12f

    var onTap: ((x: Float, y: Float, pointerId: Int) -> Unit)? = null
    var onDoubleTap: ((x: Float, y: Float, pointerId: Int) -> Unit)? = null
    var onLongPress: ((x: Float, y: Float, pointerId: Int) -> Unit)? = null
    var onDragStart: ((x: Float, y: Float, pointerId: Int) -> Unit)? = null
    var onDragMove: ((x: Float, y: Float, dx: Float, dy: Float, pointerId: Int) -> Unit)? = null
    var onDragEnd: ((x: Float, y: Float, velocityX: Float, velocityY: Float, pointerId: Int) -> Unit)? = null
    var onFling: ((x: Float, y: Float, velocityX: Float, velocityY: Float, pointerId: Int) -> Unit)? = null
    var onPinchStart: ((focusX: Float, focusY: Float, scale: Float) -> Unit)? = null
    var onPinchChange: ((focusX: Float, focusY: Float, scale: Float) -> Unit)? = null
    var onPinchEnd: (() -> Unit)? = null
    var onRotateStart: ((focusX: Float, focusY: Float, angleDeg: Float) -> Unit)? = null
    var onRotateChange: ((focusX: Float, focusY: Float, angleDeg: Float) -> Unit)? = null
    var onRotateEnd: (() -> Unit)? = null

    private var localTime: Float = 0f
    private val pressedIds = HashSet<Int>()
    private val pressStartTime = HashMap<Int, Float>()
    private var lastTapTime: Float = -10f
    private var lastTapX: Float = 0f
    private var lastTapY: Float = 0f
    private var longPressFired = false
    private var dragging = false
    private var dragPointerId = -1
    private var dragVelocityX = 0f
    private var dragVelocityY = 0f
    private var lastDragX = 0f
    private var lastDragY = 0f
    private var lastDragTime = 0f

    private var pinchStartDistance = 0f
    private var pinchStartAngle = 0f
    private var pinchActive = false
    private var rotateActive = false
    private var lastPinchScale = 1f
    private var lastRotateAngle = 0f

    fun update(state: InputState, dt: Float) {
        localTime += dt
        trackPresses(state)
        releasePointers(state)
        val down = state.pointers.values.filter { it.down }
        val downCount = down.size

        if (downCount >= 2 && pinchEnabled) {
            updatePinch(state, down[0], down[1])
        } else {
            if (pinchActive) { pinchActive = false; onPinchEnd?.invoke() }
            if (rotateActive) { rotateActive = false; onRotateEnd?.invoke() }
            updateSingleTouch(state, dt, down.firstOrNull())
        }
    }

    /** Remembers pointers that went down since the last update. */
    private fun trackPresses(state: InputState) {
        // Events first so a press+release inside one frame is still seen.
        for (i in 0 until state.events.size) {
            val e = state.events[i]
            if (e.type == InputEventType.POINTER_DOWN && e.pointerId !in pressedIds) {
                pressedIds.add(e.pointerId)
                pressStartTime[e.pointerId] = localTime
            }
        }
        for (p in state.pointers.values) {
            if (p.down && p.id !in pressedIds) {
                pressedIds.add(p.id)
                pressStartTime[p.id] = localTime
            }
        }
    }

    /** Fires release handling for pointers that are no longer down. */
    private fun releasePointers(state: InputState) {
        if (pressedIds.isEmpty()) return
        for (id in pressedIds.toList()) {
            val p = state.pointers[id]
            if (p == null || !p.down) {
                pressedIds.remove(id)
                pressStartTime.remove(id)
                handleRelease(p)
            }
        }
    }

    private fun updateSingleTouch(state: InputState, dt: Float, pointer: Pointer?) {
        if (pointer == null) {
            if (dragging) endDrag(pointerId = dragPointerId)
            longPressFired = false
            return
        }
        val id = pointer.id
        val pressStart = pressStartTime[id] ?: localTime
        if (!dragging) {
            if (pointer.distanceFromStart() > dragSlop) {
                dragging = true
                dragPointerId = id
                lastDragX = pointer.x; lastDragY = pointer.y
                lastDragTime = localTime
                dragVelocityX = 0f; dragVelocityY = 0f
                onDragStart?.invoke(pointer.x, pointer.y, id)
            } else if (!longPressFired && localTime - pressStart >= longPressTimeout) {
                longPressFired = true
                onLongPress?.invoke(pointer.x, pointer.y, id)
            }
        } else {
            val dx = pointer.x - lastDragX
            val dy = pointer.y - lastDragY
            val dtStep = (localTime - lastDragTime).coerceAtLeast(1e-4f)
            dragVelocityX = MathUtils.lerp(dragVelocityX, dx / dtStep, 0.4f)
            dragVelocityY = MathUtils.lerp(dragVelocityY, dy / dtStep, 0.4f)
            lastDragX = pointer.x; lastDragY = pointer.y
            lastDragTime = localTime
            onDragMove?.invoke(pointer.x, pointer.y, dx, dy, id)
        }
    }

    /** Public hook for platform layers that deliver up events directly. */
    fun onPointerUp(state: InputState, pointer: Pointer) {
        pressedIds.remove(pointer.id)
        pressStartTime.remove(pointer.id)
        handleRelease(pointer)
    }

    private fun handleRelease(pointer: Pointer?) {
        if (pointer == null) {
            if (dragging) endDrag(dragPointerId)
            return
        }
        if (dragging && pointer.id == dragPointerId) {
            endDrag(pointer.id)
            val speed = kotlin.math.sqrt(dragVelocityX * dragVelocityX + dragVelocityY * dragVelocityY)
            if (speed >= flingVelocityThreshold) {
                onFling?.invoke(pointer.x, pointer.y, dragVelocityX, dragVelocityY, pointer.id)
            }
            return
        }
        if (longPressFired) { longPressFired = false; return }
        if (pointer.distanceFromStart() <= tapMaxDistance) {
            val dt = localTime - lastTapTime
            val dist = kotlin.math.sqrt(
                (pointer.x - lastTapX) * (pointer.x - lastTapX) + (pointer.y - lastTapY) * (pointer.y - lastTapY)
            )
            if (dt <= doubleTapTimeout && dist <= tapMaxDistance * 2f) {
                onDoubleTap?.invoke(pointer.x, pointer.y, pointer.id)
                lastTapTime = -10f
            } else {
                onTap?.invoke(pointer.x, pointer.y, pointer.id)
                lastTapTime = localTime
                lastTapX = pointer.x
                lastTapY = pointer.y
            }
        }
    }

    private fun endDrag(pointerId: Int) {
        if (!dragging) return
        dragging = false
        dragPointerId = -1
        onDragEnd?.invoke(lastDragX, lastDragY, dragVelocityX, dragVelocityY, pointerId)
    }

    private fun updatePinch(state: InputState, a: Pointer, b: Pointer) {
        val dx = b.x - a.x
        val dy = b.y - a.y
        val distance = kotlin.math.sqrt(dx * dx + dy * dy)
        val angle = atan2(dy, dx)
        val focusX = (a.x + b.x) * 0.5f
        val focusY = (a.y + b.y) * 0.5f
        if (!pinchActive) {
            pinchActive = true
            pinchStartDistance = distance.coerceAtLeast(1f)
            lastPinchScale = 1f
            pinchStartAngle = angle
            lastRotateAngle = angle
            onPinchStart?.invoke(focusX, focusY, 1f)
            return
        }
        val scale = distance / pinchStartDistance
        if (abs(scale - lastPinchScale) > 0.001f) {
            lastPinchScale = scale
            onPinchChange?.invoke(focusX, focusY, scale)
        }
        if (rotateEnabled) {
            var delta = MathUtils.angleDelta(lastRotateAngle, angle)
            if (abs(delta) > 0.001f) {
                lastRotateAngle = angle
                if (!rotateActive) {
                    rotateActive = true
                    onRotateStart?.invoke(focusX, focusY, MathUtils.radToDeg(angle))
                }
                onRotateChange?.invoke(focusX, focusY, MathUtils.radToDeg(angle))
            }
        }
    }

    fun reset() {
        pressedIds.clear()
        pressStartTime.clear()
        localTime = 0f
        dragging = false
        pinchActive = false
        rotateActive = false
        longPressFired = false
        lastTapTime = -10f
        dragPointerId = -1
    }
}
