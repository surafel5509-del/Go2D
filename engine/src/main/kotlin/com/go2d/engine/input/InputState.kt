package com.go2d.engine.input

import com.go2d.core.util.FastList

enum class PointerButton { NONE, PRIMARY, SECONDARY, MIDDLE, BACK, FORWARD }

class Pointer(
    val id: Int,
    var x: Float = 0f,
    var y: Float = 0f,
    var pressure: Float = 1f,
    var down: Boolean = false,
    var button: PointerButton = PointerButton.PRIMARY,
    var downTime: Float = 0f,
    var deltaX: Float = 0f,
    var deltaY: Float = 0f,
    var startX: Float = 0f,
    var startY: Float = 0f,
    var pointerType: Int = 0
) {
    val isMouse: Boolean get() = pointerType == 0
    val isTouch: Boolean get() = pointerType == 1

    fun distanceFromStart(): Float = kotlin.math.sqrt(
        (x - startX) * (x - startX) + (y - startY) * (y - startY)
    )
}

enum class InputEventType { KEY_DOWN, KEY_UP, POINTER_DOWN, POINTER_UP, POINTER_MOVE, POINTER_CANCEL, SCROLL }

class InputEvent(
    val type: InputEventType,
    val pointerId: Int = -1,
    val x: Float = 0f,
    val y: Float = 0f,
    val keyCode: Int = 0,
    val keyChar: Char = '\u0000',
    val scrollX: Float = 0f,
    val scrollY: Float = 0f,
    val button: PointerButton = PointerButton.NONE,
    val pressure: Float = 1f,
    val time: Float = 0f
)

/**
 * Mutable input state for the current frame. The platform layer feeds events;
 * gameplay reads the state. Tracks pointers, keyboard, mouse wheel and
 * just-pressed/just-released edges.
 */
class InputState {
    val pointers = LinkedHashMap<Int, Pointer>()
    val keysDown = HashSet<Int>()
    val keysJustPressed = HashSet<Int>()
    val keysJustReleased = HashSet<Int>()
    val events = FastList<InputEvent>(32)
    var scrollX: Float = 0f
    var scrollY: Float = 0f
    var time: Float = 0f
    var primaryPointerId: Int = -1
    var mouseX: Float = 0f
    var mouseY: Float = 0f
    var mouseInside: Boolean = true

    fun pointer(id: Int): Pointer? = pointers[id]
    fun primaryPointer(): Pointer? = pointers[primaryPointerId]

    fun isDown(pointerId: Int): Boolean = pointers[pointerId]?.down == true
    fun isPointerDown(): Boolean = pointers.values.any { it.down }

    fun isKeyDown(keyCode: Int): Boolean = keysDown.contains(keyCode)
    fun isKeyPressed(keyCode: Int): Boolean = keysJustPressed.contains(keyCode)
    fun isKeyReleased(keyCode: Int): Boolean = keysJustReleased.contains(keyCode)

    fun axis(negativeKey: Int, positiveKey: Int): Float =
        (if (isKeyDown(positiveKey)) 1f else 0f) - (if (isKeyDown(negativeKey)) 1f else 0f)

    fun consumeScroll(): Pair<Float, Float> {
        val s = Pair(scrollX, scrollY)
        scrollX = 0f; scrollY = 0f
        return s
    }

    /** Feeds a platform event. */
    fun onEvent(event: InputEvent) {
        events.add(event)
        time = event.time
        when (event.type) {
            InputEventType.POINTER_DOWN -> {
                val p = pointers.getOrPut(event.pointerId) { Pointer(event.pointerId) }
                p.x = event.x; p.y = event.y
                p.startX = event.x; p.startY = event.y
                p.deltaX = 0f; p.deltaY = 0f
                p.down = true; p.downTime = event.time
                p.pressure = event.pressure; p.button = event.button
                if (primaryPointerId == -1) primaryPointerId = event.pointerId
                if (p.pointerType == 0) { mouseX = event.x; mouseY = event.y }
            }
            InputEventType.POINTER_UP, InputEventType.POINTER_CANCEL -> {
                val p = pointers[event.pointerId]
                if (p != null) {
                    p.deltaX += event.x - p.x
                    p.deltaY += event.y - p.y
                    p.x = event.x; p.y = event.y
                    p.down = false
                    if (p.pointerType == 0) { mouseX = event.x; mouseY = event.y }
                }
                if (primaryPointerId == event.pointerId) {
                    primaryPointerId = pointers.values.firstOrNull { it.down }?.id ?: -1
                }
            }
            InputEventType.POINTER_MOVE -> {
                val p = pointers.getOrPut(event.pointerId) { Pointer(event.pointerId) }
                p.deltaX += event.x - p.x
                p.deltaY += event.y - p.y
                p.x = event.x; p.y = event.y
                p.pressure = event.pressure
                if (p.pointerType == 0) { mouseX = event.x; mouseY = event.y }
            }
            InputEventType.SCROLL -> { scrollX += event.scrollX; scrollY += event.scrollY }
            InputEventType.KEY_DOWN -> {
                if (!keysDown.contains(event.keyCode)) keysJustPressed.add(event.keyCode)
                keysDown.add(event.keyCode)
            }
            InputEventType.KEY_UP -> {
                keysDown.remove(event.keyCode)
                keysJustReleased.add(event.keyCode)
            }
        }
    }

    /** Ends the frame: clears edge state and per-frame pointer deltas. */
    fun endFrame() {
        keysJustPressed.clear()
        keysJustReleased.clear()
        for (p in pointers.values) { p.deltaX = 0f; p.deltaY = 0f }
        events.clear()
    }

    fun clear() {
        pointers.clear()
        keysDown.clear()
        keysJustPressed.clear()
        keysJustReleased.clear()
        events.clear()
        scrollX = 0f; scrollY = 0f
        primaryPointerId = -1
    }

    fun pointerCount(): Int = pointers.size
    fun downCount(): Int = pointers.values.count { it.down }

    fun snapshot(): List<InputEvent> = events.toList()
}
