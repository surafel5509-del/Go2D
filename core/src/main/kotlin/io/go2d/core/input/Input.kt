package io.go2d.core.input

/**
 * Input abstraction: action maps, touch gestures and virtual controls.
 * Platform layers (Android / desktop) feed raw events in; gameplay reads
 * semantic actions.
 */

enum class KeyCode {
    A, B, C, D, E, F, G, H, I, J, K, L, M, N, O, P, Q, R, S, T, U, V, W, X, Y, Z,
    NUM_0, NUM_1, NUM_2, NUM_3, NUM_4, NUM_5, NUM_6, NUM_7, NUM_8, NUM_9,
    SPACE, ENTER, ESCAPE, TAB, BACKSPACE, DELETE,
    LEFT, RIGHT, UP, DOWN,
    SHIFT, CTRL, ALT,
    F1, F2, F3, F4, F5,
}

enum class MouseButton { LEFT, RIGHT, MIDDLE }

data class TouchEvent(
    val pointerId: Int,
    val x: Float,
    val y: Float,
    val dx: Float = 0f,
    val dy: Float = 0f,
    val kind: Kind,
) {
    enum class Kind { DOWN, MOVE, UP, CANCEL }
}

data class GestureEvent(
    val kind: Kind,
    val x: Float,
    val y: Float,
    val amount: Float = 0f,
    val pointerCount: Int = 1,
) {
    enum class Kind { TAP, DOUBLE_TAP, LONG_PRESS, DRAG, FLING, PINCH, PAN }
}

/** A bindable action: a name plus the inputs that trigger it. */
data class InputAction(
    val name: String,
    val keys: Set<KeyCode> = emptySet(),
    val buttons: Set<MouseButton> = emptySet(),
    val axis: String = "",           // "horizontal", "vertical", "" for digital
    val axisDirection: Int = 0,      // -1 / +1
    val touchZone: RectF? = null,    // on-screen button region (normalized 0..1)
)

data class RectF(val x: Float, val y: Float, val width: Float, val height: Float) {
    fun contains(px: Float, py: Float): Boolean =
        px >= x && px <= x + width && py >= y && py <= y + height
}

/**
 * Central input state. Platform code calls the `on*` callbacks; gameplay
 * queries [isActionPressed], [getAxis] etc.
 */
class InputSystem {

    val actions = LinkedHashMap<String, InputAction>()
    private val heldKeys = HashSet<KeyCode>()
    private val heldButtons = HashSet<MouseButton>()
    private val heldActions = HashSet<String>()
    private val pressedThisFrame = HashSet<String>()
    private val releasedThisFrame = HashSet<String>()

    val touches = mutableListOf<TouchEvent>()
    private val touchesDown = HashMap<Int, TouchEvent>()

    var mouseX: Float = 0f
    var mouseY: Float = 0f
    var mouseDeltaX: Float = 0f
    var mouseDeltaY: Float = 0f
    var scrollDelta: Float = 0f

    private val axisValues = HashMap<String, Float>()

    /** Raw event hooks so the editor can intercept input first. */
    var onKey: ((KeyCode, Boolean) -> Boolean)? = null
    var onTouch: ((TouchEvent) -> Boolean)? = null
    var onGesture: ((GestureEvent) -> Unit)? = null

    fun registerDefaultActions() {
        register(InputAction("horizontal_neg", keys = setOf(KeyCode.A, KeyCode.LEFT), axis = "horizontal", axisDirection = -1))
        register(InputAction("horizontal_pos", keys = setOf(KeyCode.D, KeyCode.RIGHT), axis = "horizontal", axisDirection = 1))
        register(InputAction("vertical_neg", keys = setOf(KeyCode.S, KeyCode.DOWN), axis = "vertical", axisDirection = -1))
        register(InputAction("vertical_pos", keys = setOf(KeyCode.W, KeyCode.UP), axis = "vertical", axisDirection = 1))
        register(InputAction("jump", keys = setOf(KeyCode.SPACE)))
        register(InputAction("fire", buttons = setOf(MouseButton.LEFT)))
        register(InputAction("pause", keys = setOf(KeyCode.ESCAPE)))
    }

    fun register(action: InputAction) {
        actions[action.name] = action
    }

    fun unregister(name: String) {
        actions.remove(name)
        heldActions.remove(name)
    }

    // ---- platform feeds ----

    fun onKey(key: KeyCode, down: Boolean): Boolean {
        if (onKey?.invoke(key, down) == true) return true
        if (down) heldKeys += key else heldKeys -= key
        updateActionState()
        return false
    }

    fun onMouseButton(button: MouseButton, down: Boolean) {
        if (down) heldButtons += button else heldButtons -= button
        updateActionState()
    }

    fun onMouseMove(x: Float, y: Float) {
        mouseDeltaX = x - mouseX
        mouseDeltaY = y - mouseY
        mouseX = x
        mouseY = y
    }

    fun onScroll(delta: Float) {
        scrollDelta += delta
    }

    fun onTouch(event: TouchEvent): Boolean {
        if (onTouch?.invoke(event) == true) return true
        touches.removeAll { it.pointerId == event.pointerId }
        when (event.kind) {
            TouchEvent.Kind.DOWN -> touchesDown[event.pointerId] = event
            TouchEvent.Kind.UP, TouchEvent.Kind.CANCEL -> touchesDown.remove(event.pointerId)
            TouchEvent.Kind.MOVE -> Unit
        }
        touches += event
        // Virtual buttons from touch zones.
        if (event.kind == TouchEvent.Kind.DOWN) {
            for (a in actions.values) {
                val zone = a.touchZone ?: continue
                if (zone.contains(event.x, event.y)) {
                    heldActions += a.name
                    pressedThisFrame += a.name
                }
            }
        } else if (event.kind == TouchEvent.Kind.UP || event.kind == TouchEvent.Kind.CANCEL) {
            for (a in actions.values) {
                if (a.touchZone != null && a.name in heldActions) {
                    // Only release if no other finger is inside the zone.
                    val stillInside = touchesDown.values.any { t ->
                        a.touchZone!!.contains(t.x, t.y)
                    }
                    if (!stillInside) {
                        heldActions -= a.name
                        releasedThisFrame += a.name
                    }
                }
            }
        }
        updateActionState()
        return false
    }

    fun gesture(event: GestureEvent) {
        onGesture?.invoke(event)
    }

    private fun updateActionState() {
        for ((name, action) in actions) {
            val keyHeld = action.keys.any { it in heldKeys }
            val btnHeld = action.buttons.any { it in heldButtons }
            val touchHeld = action.touchZone != null && touchesDown.values.any { action.touchZone!!.contains(it.x, it.y) }
            val isDown = keyHeld || btnHeld || touchHeld
            if (isDown && name !in heldActions) pressedThisFrame += name
            if (!isDown && name in heldActions) releasedThisFrame += name
            if (isDown) heldActions += name else heldActions -= name
        }
        // Axis accumulation.
        for ((axis, _) in axisValues) axisValues[axis] = 0f
        for (action in actions.values) {
            if (action.axis.isEmpty()) continue
            val down = action.keys.any { it in heldKeys } ||
                action.touchZone?.let { z -> touchesDown.values.any { z.contains(it.x, it.y) } } == true
            if (down) {
                val cur = axisValues[action.axis] ?: 0f
                axisValues[action.axis] = (cur + action.axisDirection).coerceIn(-1f, 1f)
            }
        }
    }

    // ---- gameplay queries ----

    fun isActionDown(name: String): Boolean = name in heldActions
    fun wasActionPressed(name: String): Boolean = name in pressedThisFrame
    fun wasActionReleased(name: String): Boolean = name in releasedThisFrame
    fun isKeyDown(key: KeyCode): Boolean = key in heldKeys
    fun getAxis(name: String): Float = axisValues[name] ?: 0f

    /** Movement vector from horizontal/vertical axes (normalized). */
    fun getMoveVector(outX: FloatArray, outY: FloatArray) {
        val x = getAxis("horizontal")
        val y = getAxis("vertical")
        val len = kotlin.math.sqrt(x * x + y * y)
        if (len > 1f) {
            outX[0] = x / len
            outY[0] = y / len
        } else {
            outX[0] = x
            outY[0] = y
        }
    }

    /** Clears per-frame state; call once at end of frame. */
    fun endFrame() {
        pressedThisFrame.clear()
        releasedThisFrame.clear()
        touches.removeAll { it.kind == TouchEvent.Kind.UP || it.kind == TouchEvent.Kind.CANCEL }
        mouseDeltaX = 0f
        mouseDeltaY = 0f
        scrollDelta = 0f
    }

    fun reset() {
        heldKeys.clear()
        heldButtons.clear()
        heldActions.clear()
        pressedThisFrame.clear()
        releasedThisFrame.clear()
        touches.clear()
        touchesDown.clear()
        axisValues.clear()
    }
}

/** On-screen control layout (saved per project for touch-first games). */
data class VirtualControlLayout(
    val buttons: MutableList<VirtualButton> = mutableListOf(),
    val stick: VirtualStick? = null,
) {
    data class VirtualButton(
        var action: String = "",
        var label: String = "",
        var x: Float = 0.85f,
        var y: Float = 0.2f,
        var radius: Float = 0.07f,
    )

    data class VirtualStick(
        var actionX: String = "horizontal",
        var actionY: String = "vertical",
        var x: Float = 0.15f,
        var y: Float = 0.25f,
        var radius: Float = 0.1f,
    )
}
