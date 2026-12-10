package com.go2d.engine.animation

import com.go2d.core.math.Color
import com.go2d.core.math.MathUtils
import com.go2d.core.math.Vector2

enum class ParameterType { FLOAT, INT, BOOL, STRING, TRIGGER }

class Parameter(
    var name: String,
    var type: ParameterType,
    var floatValue: Float = 0f,
    var intValue: Int = 0,
    var boolValue: Boolean = false,
    var stringValue: String = ""
) {
    fun setFloat(v: Float) { floatValue = v }
    fun setInt(v: Int) { intValue = v }
    fun setBool(v: Boolean) { boolValue = v }
    fun setString(v: String) { stringValue = v }
    fun trigger() { boolValue = true }

    fun consumeTrigger(): Boolean {
        val v = boolValue
        boolValue = false
        return v
    }
}

enum class ParamOperator { EQUALS, NOT_EQUALS, GREATER, LESS, GREATER_EQUAL, LESS_EQUAL, TRIGGER, NOT_TRIGGER }

class Transition(
    var from: String,
    var to: String,
    var duration: Float = 0.25f,
    var parameter: String = "",
    var op: ParamOperator = ParamOperator.EQUALS,
    var floatValue: Float = 0f,
    var boolValue: Boolean = false,
    var stringValue: String = "",
    var hasExitTime: Boolean = false,
    var exitTime: Float = 0.95f,
    var priority: Int = 0
)

class State(
    var name: String,
    var clip: AnimationClip? = null,
    var speed: Float = 1f,
    var loop: Boolean = true,
    var transitions: ArrayList<Transition> = ArrayList()
) {
    fun addTransition(t: Transition): State { transitions.add(t); return this }
}

/**
 * Animation state machine with parameters, conditions, exit times and
 * cross-fade transitions. Samples produce a blended property map.
 */
class AnimationStateMachine {
    val states = LinkedHashMap<String, State>()
    val parameters = LinkedHashMap<String, Parameter>()
    var currentStateName: String? = null
    var previousStateName: String? = null
    var transitionTime: Float = 0f
    var transitionDuration: Float = 0f
    var isTransitioning: Boolean = false
    var onStateChanged: ((String) -> Unit)? = null

    private var currentClip: AnimationClip? = null
    private var previousClip: AnimationClip? = null
    private var currentTime: Float = 0f
    private var previousTime: Float = 0f

    fun addState(state: State): AnimationStateMachine { states[state.name] = state; return this }

    fun defineFloat(name: String, default: Float = 0f) { parameters[name] = Parameter(name, ParameterType.FLOAT, floatValue = default) }
    fun defineInt(name: String, default: Int = 0) { parameters[name] = Parameter(name, ParameterType.INT, intValue = default) }
    fun defineBool(name: String, default: Boolean = false) { parameters[name] = Parameter(name, ParameterType.BOOL, boolValue = default) }
    fun defineString(name: String, default: String = "") { parameters[name] = Parameter(name, ParameterType.STRING, stringValue = default) }
    fun defineTrigger(name: String) { parameters[name] = Parameter(name, ParameterType.TRIGGER, boolValue = false) }

    fun setFloat(name: String, value: Float) { parameters[name]?.setFloat(value) }
    fun setInt(name: String, value: Int) { parameters[name]?.setInt(value) }
    fun setBool(name: String, value: Boolean) { parameters[name]?.setBool(value) }
    fun setString(name: String, value: String) { parameters[name]?.setString(value) }
    fun setTrigger(name: String) { parameters[name]?.trigger() }

    fun play(name: String, fade: Float = 0.25f) {
        val state = states[name] ?: return
        if (currentStateName == name && !isTransitioning) return
        previousStateName = currentStateName
        previousClip = currentClip
        previousTime = currentTime
        currentStateName = name
        currentClip = state.clip
        currentTime = 0f
        transitionDuration = fade.coerceAtLeast(0f)
        transitionTime = 0f
        isTransitioning = transitionDuration > 0f
        onStateChanged?.invoke(name)
    }

    fun update(dt: Float): Map<String, Any?> {
        val state = states[currentStateName] ?: return emptyMap()
        currentTime += dt * state.speed
        val clip = currentClip
        if (clip != null && clip.duration > 0f) {
            if (currentTime > clip.duration) {
                if (state.loop) currentTime %= clip.duration else currentTime = clip.duration
            }
        }
        if (isTransitioning) {
            transitionTime += dt
            if (transitionTime >= transitionDuration) {
                isTransitioning = false
                previousClip = null
            }
        }
        // Evaluate transitions.
        evaluateTransitions(state)
        val current = clip?.sample(currentTime) ?: emptyMap()
        if (isTransitioning && previousClip != null) {
            val previous = previousClip!!.sample(previousTime.coerceAtMost(previousClip!!.duration))
            return blendMaps(previous, current, MathUtils.clamp01(transitionTime / transitionDuration))
        }
        return current
    }

    private fun evaluateTransitions(state: State) {
        val candidates = state.transitions
            .filter { conditionMet(it) && (!it.hasExitTime || state.clip == null || currentTime / state.clip!!.duration >= it.exitTime) }
            .sortedByDescending { it.priority }
        val t = candidates.firstOrNull() ?: return
        play(t.to, t.duration)
    }

    private fun conditionMet(t: Transition): Boolean {
        val p = parameters[t.parameter] ?: return t.op == ParamOperator.NOT_TRIGGER
        return when (t.op) {
            ParamOperator.EQUALS -> when (p.type) {
                ParameterType.FLOAT -> MathUtils.approx(p.floatValue, t.floatValue, 1e-4f)
                ParameterType.INT -> p.intValue == t.floatValue.toInt()
                ParameterType.BOOL -> p.boolValue == t.boolValue
                ParameterType.STRING -> p.stringValue == t.stringValue
                ParameterType.TRIGGER -> p.boolValue
            }
            ParamOperator.NOT_EQUALS -> when (p.type) {
                ParameterType.FLOAT -> !MathUtils.approx(p.floatValue, t.floatValue, 1e-4f)
                ParameterType.INT -> p.intValue != t.floatValue.toInt()
                ParameterType.BOOL -> p.boolValue != t.boolValue
                ParameterType.STRING -> p.stringValue != t.stringValue
                ParameterType.TRIGGER -> !p.boolValue
            }
            ParamOperator.GREATER -> p.floatValue > t.floatValue
            ParamOperator.LESS -> p.floatValue < t.floatValue
            ParamOperator.GREATER_EQUAL -> p.floatValue >= t.floatValue
            ParamOperator.LESS_EQUAL -> p.floatValue <= t.floatValue
            ParamOperator.TRIGGER -> p.consumeTrigger()
            ParamOperator.NOT_TRIGGER -> !p.boolValue
        }
    }

    fun currentState(): State? = states[currentStateName]

    companion object {
        /** Blends two property maps numerically where possible. */
        fun blendMaps(a: Map<String, Any?>, b: Map<String, Any?>, t: Float): Map<String, Any?> {
            val out = LinkedHashMap<String, Any?>()
            val keys = LinkedHashSet<String>()
            keys.addAll(a.keys); keys.addAll(b.keys)
            for (key in keys) {
                val va = a[key]
                val vb = b[key]
                out[key] = when {
                    va is Float && vb is Float -> MathUtils.lerp(va, vb, t)
                    va is Vector2 && vb is Vector2 -> Vector2.lerp(va, vb, t)
                    va is Color && vb is Color -> Color.lerp(va, vb, t)
                    va is Int && vb is Int -> MathUtils.lerp(va.toFloat(), vb.toFloat(), t).toInt()
                    else -> if (t < 0.5f) va ?: vb else vb ?: va
                }
            }
            return out
        }
    }
}

/** 1D blend tree: blends clips by a scalar parameter. */
class BlendTree1D(val name: String = "BlendTree") {
    class Item(var clip: AnimationClip, var threshold: Float)

    val items = ArrayList<Item>()
    var parameter: String = "blend"

    fun add(clip: AnimationClip, threshold: Float): BlendTree1D {
        items.add(Item(clip, threshold))
        items.sortBy { it.threshold }
        return this
    }

    /** Blends the two clips surrounding [value]. */
    fun sample(value: Float, time: Float): Map<String, Any?> {
        if (items.isEmpty()) return emptyMap()
        if (items.size == 1) return items[0].clip.sample(time)
        var lower = items[0]
        var upper = items[items.size - 1]
        for (i in 0 until items.size - 1) {
            if (value >= items[i].threshold && value <= items[i + 1].threshold) {
                lower = items[i]; upper = items[i + 1]; break
            }
        }
        if (value <= items.first().threshold) return items.first().clip.sample(time)
        if (value >= items.last().threshold) return items.last().clip.sample(time)
        val span = upper.threshold - lower.threshold
        val t = if (span <= 1e-6f) 0f else (value - lower.threshold) / span
        return AnimationStateMachine.blendMaps(lower.clip.sample(time), upper.clip.sample(time), t)
    }
}
