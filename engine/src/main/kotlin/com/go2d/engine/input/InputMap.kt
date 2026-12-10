package com.go2d.engine.input

import com.go2d.core.json.JsonValue
import com.go2d.core.json.add
import com.go2d.core.json.put
import com.go2d.core.json.putArray

enum class BindingType { KEY, MOUSE_BUTTON, POINTER, AXIS, GAMEPAD_BUTTON, GAMEPAD_AXIS }

class InputBinding(
    var type: BindingType = BindingType.KEY,
    var code: Int = 0,
    var axis: String = "",
    var label: String = "",
    var scale: Float = 1f
)

class InputAction(
    var name: String,
    var category: String = "Game",
    var bindings: ArrayList<InputBinding> = ArrayList(),
    var deadZone: Float = 0.1f,
    var valueType: ActionValueType = ActionValueType.BUTTON
) {
    enum class ActionValueType { BUTTON, AXIS_1D, AXIS_2D }

    fun addBinding(binding: InputBinding): InputAction { bindings.add(binding); return this }

    fun serialize(): JsonValue.Obj = JsonValue.Obj().apply {
        put("name", name); put("category", category); put("valueType", valueType.name)
        put("deadZone", deadZone)
        putArray("bindings") {
            for (b in bindings) {
                add(JsonValue.Obj().apply {
                    put("type", b.type.name); put("code", b.code); put("axis", b.axis)
                    put("label", b.label); put("scale", b.scale)
                })
            }
        }
    }
}

/**
 * Maps abstract actions to concrete keyboard/mouse/pointer bindings and
 * resolves them against [InputState].
 */
class InputMap {
    val actions = LinkedHashMap<String, InputAction>()

    fun addAction(action: InputAction): InputMap { actions[action.name] = action; return this }
    fun removeAction(name: String) { actions.remove(name) }
    fun action(name: String): InputAction? = actions[name]

    fun isDown(state: InputState, name: String): Boolean {
        val action = actions[name] ?: return false
        for (b in action.bindings) {
            when (b.type) {
                BindingType.KEY -> if (state.isKeyDown(b.code)) return true
                BindingType.MOUSE_BUTTON -> if (state.isDown(b.code)) return true
                BindingType.POINTER -> if (state.isDown(b.code)) return true
                BindingType.AXIS -> {
                    val parts = b.axis.split(':')
                    if (parts.size == 2) {
                        val v = state.axis(parts[0].trim().toInt(), parts[1].trim().toInt())
                        if (kotlin.math.abs(v) >= action.deadZone) return true
                    }
                }
                else -> {}
            }
        }
        return false
    }

    fun isPressed(state: InputState, name: String): Boolean {
        val action = actions[name] ?: return false
        for (b in action.bindings) {
            when (b.type) {
                BindingType.KEY -> if (state.isKeyPressed(b.code)) return true
                else -> {}
            }
        }
        return false
    }

    /** Axis value for a 1D action. */
    fun axis(state: InputState, name: String): Float {
        val action = actions[name] ?: return 0f
        var value = 0f
        for (b in action.bindings) {
            when (b.type) {
                BindingType.KEY -> if (state.isKeyDown(b.code)) value += b.scale
                BindingType.AXIS -> {
                    val parts = b.axis.split(':')
                    if (parts.size == 2) {
                        value += state.axis(parts[0].trim().toInt(), parts[1].trim().toInt()) * b.scale
                    }
                }
                else -> {}
            }
        }
        return value.coerceIn(-1f, 1f)
    }

    /** 2D axis (movement) from two 1D actions or bindings. */
    fun axis2D(state: InputState, name: String, out: com.go2d.core.math.Vector2): com.go2d.core.math.Vector2 {
        val action = actions[name] ?: return out.setZero()
        var x = 0f; var y = 0f
        for (b in action.bindings) {
            when (b.type) {
                BindingType.KEY -> if (state.isKeyDown(b.code)) {
                    when (b.code) {
                        87, 38 -> y += b.scale      // W / up
                        83, 40 -> y -= b.scale      // S / down
                        65, 37 -> x -= b.scale      // A / left
                        68, 39 -> x += b.scale      // D / right
                    }
                }
                BindingType.AXIS -> {
                    val parts = b.axis.split(':')
                    if (parts.size == 2) {
                        val v = state.axis(parts[0].trim().toInt(), parts[1].trim().toInt())
                        when (b.code) {
                            0 -> x += v * b.scale
                            1 -> y += v * b.scale
                        }
                    }
                }
                else -> {}
            }
        }
        return out.set(x.coerceIn(-1f, 1f), y.coerceIn(-1f, 1f))
    }

    fun serialize(): JsonValue.Obj = JsonValue.Obj().apply {
        putArray("actions") { for (a in actions.values) add(a.serialize()) }
    }

    companion object {
        fun defaultMap(): InputMap {
            val map = InputMap()
            fun action(name: String, category: String = "Game", vararg codes: Int) =
                InputAction(name, category).also { a ->
                    for (c in codes) a.addBinding(InputBinding(BindingType.KEY, c, label = keyName(c)))
                    map.addAction(a)
                }
            action("left", "Game", 65, 37)
            action("right", "Game", 68, 39)
            action("up", "Game", 87, 38)
            action("down", "Game", 83, 40)
            action("jump", "Game", 32, 87)
            action("attack", "Game", 74)
            action("interact", "Game", 69)
            action("pause", "UI", 27)
            action("ui_accept", "UI", 13, 32)
            action("ui_cancel", "UI", 27)
            return map
        }

        fun keyName(code: Int): String = when (code) {
            27 -> "Esc"; 13 -> "Enter"; 32 -> "Space"; 37 -> "Left"; 38 -> "Up"; 39 -> "Right"; 40 -> "Down"
            else -> if (code in 65..90) ('A' + (code - 65)).toString() else "Key $code"
        }
    }
}
