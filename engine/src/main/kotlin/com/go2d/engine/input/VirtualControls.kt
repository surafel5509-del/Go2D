package com.go2d.engine.input

import com.go2d.core.math.Vector2

/**
 * On-screen analog joystick. Touch-friendly with dynamic origin and dead zone.
 */
class VirtualJoystick(
    var id: String = "joystick",
    var centerX: Float = 100f,
    var centerY: Float = 100f,
    var radius: Float = 60f,
    var deadZone: Float = 0.12f,
    var dynamicOrigin: Boolean = true,
    var visible: Boolean = true
) {
    var activePointerId: Int = -1
    var value: Vector2 = Vector2()
    var knobOffset: Vector2 = Vector2()
    var magnitude: Float = 0f
    var angleDeg: Float = 0f
    var pressed: Boolean = false

    fun handleDown(pointerId: Int, x: Float, y: Float): Boolean {
        if (!visible) return false
        if (activePointerId != -1) return false
        if (Vector2(x - centerX, y - centerY).length() > radius * 1.6f) return false
        activePointerId = pointerId
        pressed = true
        if (dynamicOrigin) { centerX = x; centerY = y }
        updateValue(x, y)
        return true
    }

    fun handleMove(x: Float, y: Float) {
        if (!pressed) return
        updateValue(x, y)
    }

    fun handleUp(pointerId: Int): Boolean {
        if (activePointerId != pointerId) return false
        activePointerId = -1
        pressed = false
        value.setZero()
        knobOffset.setZero()
        magnitude = 0f
        angleDeg = 0f
        return true
    }

    private fun updateValue(x: Float, y: Float) {
        val dx = x - centerX
        val dy = y - centerY
        val dist = kotlin.math.sqrt(dx * dx + dy * dy)
        val clamped = kotlin.math.min(dist, radius)
        val nx = if (dist > 1e-5f) dx / dist else 0f
        val ny = if (dist > 1e-5f) dy / dist else 0f
        magnitude = clamped / radius
        if (magnitude < deadZone) {
            value.setZero()
            knobOffset.setZero()
            magnitude = 0f
            angleDeg = 0f
            return
        }
        val scaled = (magnitude - deadZone) / (1f - deadZone)
        value.set(nx * scaled, ny * scaled)
        knobOffset.set(nx * clamped, ny * clamped)
        // Compass convention: 0 deg = up (+y), 90 deg = right (+x).
        val deg = 90.0 - Math.toDegrees(kotlin.math.atan2(dy, dx).toDouble())
        angleDeg = ((deg % 360.0) + 360.0).toFloat() % 360f
    }

    fun reset() {
        activePointerId = -1
        pressed = false
        value.setZero()
        knobOffset.setZero()
        magnitude = 0f
        angleDeg = 0f
    }
}

/** On-screen button with press/hold semantics. */
class VirtualButton(
    var id: String = "button",
    var centerX: Float = 100f,
    var centerY: Float = 100f,
    var radius: Float = 44f,
    var label: String = "",
    var visible: Boolean = true
) {
    var pressed: Boolean = false
    var pressedThisFrame: Boolean = false
    var releasedThisFrame: Boolean = false
    var activePointerId: Int = -1
    var holdTime: Float = 0f

    fun handleDown(pointerId: Int, x: Float, y: Float): Boolean {
        if (!visible || activePointerId != -1) return false
        if (Vector2(x - centerX, y - centerY).length() > radius) return false
        activePointerId = pointerId
        pressed = true
        pressedThisFrame = true
        holdTime = 0f
        return true
    }

    fun handleMove(pointerId: Int, x: Float, y: Float) {
        if (activePointerId != pointerId) return
        if (Vector2(x - centerX, y - centerY).length() > radius * 1.4f) {
            release(pointerId)
        }
    }

    fun handleUp(pointerId: Int): Boolean {
        if (activePointerId != pointerId) return false
        release(pointerId)
        return true
    }

    private fun release(pointerId: Int) {
        activePointerId = -1
        pressed = false
        releasedThisFrame = true
    }

    fun update(dt: Float) {
        if (pressed) holdTime += dt
        pressedThisFrame = false
        releasedThisFrame = false
    }
}

/** Manages a set of virtual controls and routes touch events to them. */
class VirtualControlLayout {
    val joysticks = ArrayList<VirtualJoystick>()
    val buttons = ArrayList<VirtualButton>()
    var visible: Boolean = true

    fun addJoystick(joystick: VirtualJoystick) = joysticks.add(joystick)
    fun addButton(button: VirtualButton) = buttons.add(button)

    fun handleDown(state: InputState, pointerId: Int): Boolean {
        if (!visible) return false
        val p = state.pointer(pointerId) ?: return false
        for (j in joysticks) if (j.handleDown(pointerId, p.x, p.y)) return true
        for (b in buttons) if (b.handleDown(pointerId, p.x, p.y)) return true
        return false
    }

    fun handleMove(state: InputState, pointerId: Int) {
        val p = state.pointer(pointerId) ?: return
        for (j in joysticks) if (j.activePointerId == pointerId) j.handleMove(p.x, p.y)
        for (b in buttons) if (b.activePointerId == pointerId) b.handleMove(pointerId, p.x, p.y)
    }

    fun handleUp(state: InputState, pointerId: Int) {
        for (j in joysticks) j.handleUp(pointerId)
        for (b in buttons) b.handleUp(pointerId)
    }

    fun update(dt: Float) {
        for (b in buttons) b.update(dt)
    }

    fun reset() {
        joysticks.forEach { it.reset() }
        buttons.forEach {
            it.pressed = false; it.activePointerId = -1; it.holdTime = 0f
            it.pressedThisFrame = false; it.releasedThisFrame = false
        }
    }

    companion object {
        /** Standard mobile layout: left joystick + 2 action buttons. */
        fun standard(screenWidth: Float, screenHeight: Float): VirtualControlLayout {
            val layout = VirtualControlLayout()
            layout.addJoystick(VirtualJoystick("move", screenWidth * 0.18f, screenHeight * 0.78f, 70f))
            layout.addButton(VirtualButton("jump", screenWidth * 0.86f, screenHeight * 0.72f, 52f, "A"))
            layout.addButton(VirtualButton("attack", screenWidth * 0.72f, screenHeight * 0.84f, 44f, "B"))
            return layout
        }
    }
}
