package io.go2d.core.animation

import io.go2d.core.math.Easing
import io.go2d.core.math.MathUtils
import kotlin.math.abs

/**
 * Keyframe-based animation core: tracks, clips, blending and state machines.
 * Pure Kotlin so animation logic is unit-testable without a GPU.
 */

enum class InterpolationType {
    STEP,
    LINEAR,
    CUBIC,
}

/** A single keyframe on a track. Values are stored as floats for generality. */
data class Keyframe(
    var time: Float,
    var value: Float,
    var easing: String = "linear",
    var interpolation: InterpolationType = InterpolationType.LINEAR,
)

/** Channel of an animation: a property path plus keyframes. */
class AnimationTrack(
    val propertyPath: String,
    val keyframes: MutableList<Keyframe> = mutableListOf(),
) {
    init {
        keyframes.sortBy { it.time }
    }

    fun addKeyframe(kf: Keyframe) {
        keyframes.add(kf)
        keyframes.sortBy { it.time }
    }

    fun removeKeyframeAt(time: Float, tolerance: Float = 0.001f): Boolean {
        val idx = keyframes.indexOfFirst { abs(it.time - time) <= tolerance }
        if (idx >= 0) {
            keyframes.removeAt(idx)
            return true
        }
        return false
    }

    fun moveKeyframe(fromIndex: Int, toTime: Float) {
        val kf = keyframes.removeAt(fromIndex)
        kf.time = kotlin.math.max(0f, toTime)
        keyframes.add(kf)
        keyframes.sortBy { it.time }
    }

    val duration: Float get() = keyframes.maxOfOrNull { it.time } ?: 0f

    /** Samples the track at [time]. */
    fun evaluate(time: Float): Float {
        if (keyframes.isEmpty()) return 0f
        if (keyframes.size == 1) return keyframes[0].value
        if (time <= keyframes.first().time) return keyframes.first().value
        if (time >= keyframes.last().time) return keyframes.last().value

        // Binary search for the surrounding pair.
        var lo = 0
        var hi = keyframes.size - 1
        while (hi - lo > 1) {
            val mid = (lo + hi) ushr 1
            if (keyframes[mid].time <= time) lo = mid else hi = mid
        }
        val a = keyframes[lo]
        val b = keyframes[hi]
        val span = b.time - a.time
        if (span <= 0f) return b.value
        val t = (time - a.time) / span
        return when (a.interpolation) {
            InterpolationType.STEP -> a.value
            InterpolationType.LINEAR -> {
                val eased = Easing.byName(a.easing)(t)
                MathUtils.lerp(a.value, b.value, eased)
            }
            InterpolationType.CUBIC -> {
                // Catmull-Rom with neighbour keys when available.
                val p0 = keyframes.getOrNull(lo - 1)?.value ?: a.value
                val p1 = a.value
                val p2 = b.value
                val p3 = keyframes.getOrNull(hi + 1)?.value ?: b.value
                catmullRom(p0, p1, p2, p3, t)
            }
        }
    }

    private fun catmullRom(p0: Float, p1: Float, p2: Float, p3: Float, t: Float): Float {
        val t2 = t * t
        val t3 = t2 * t
        return 0.5f * (
            (2f * p1) +
                (-p0 + p2) * t +
                (2f * p0 - 5f * p1 + 4f * p2 - p3) * t2 +
                (-p0 + 3f * p1 - 3f * p2 + p3) * t3
            )
    }
}

/** A named animation clip: a set of tracks plus loop metadata. */
class AnimationClip(
    val name: String,
    var loop: Boolean = true,
    var duration: Float = 0f,
    val tracks: MutableList<AnimationTrack> = mutableListOf(),
) {
    fun recomputeDuration() {
        duration = tracks.maxOfOrNull { it.duration } ?: 0f
    }

    fun track(path: String): AnimationTrack? = tracks.firstOrNull { it.propertyPath == path }

    fun ensureTrack(path: String): AnimationTrack =
        track(path) ?: AnimationTrack(path).also { tracks += it }

    /** Samples every track at [time] into [out] keyed by property path. */
    fun sample(time: Float, out: MutableMap<String, Float>) {
        val t = if (loop && duration > 0f) {
            var wrapped = time % duration
            if (wrapped < 0f) wrapped += duration
            wrapped
        } else {
            MathUtils.clamp(time, 0f, duration)
        }
        for (track in tracks) out[track.propertyPath] = track.evaluate(t)
    }

    fun copy(newName: String = name): AnimationClip {
        val clip = AnimationClip(newName, loop, duration)
        tracks.forEach { src ->
            val dst = AnimationTrack(src.propertyPath)
            src.keyframes.forEach { dst.keyframes += it.copy() }
            clip.tracks += dst
        }
        clip.recomputeDuration()
        return clip
    }
}

/** Playback state for one clip during blending. */
class ClipState(
    val clip: AnimationClip,
    var time: Float = 0f,
    var weight: Float = 1f,
    var speed: Float = 1f,
    var finished: Boolean = false,
)

/**
 * Animator: advances clip time, performs cross-fade blending between a
 * current and a next clip, and notifies listeners on completion.
 */
class Animator {

    private var current: ClipState? = null
    private var next: ClipState? = null
    private var blendTime = 0f
    private var blendDuration = 0f

    var speed: Float = 1f
    var onFinished: ((String) -> Unit)? = null
    var onStateChanged: ((from: String?, to: String) -> Unit)? = null

    val currentClipName: String? get() = current?.clip?.name
    val isPlaying: Boolean get() = current != null && current?.finished != true
    val currentWeight: Float get() = if (blendDuration > 0f) blendTime / blendDuration else 1f

    fun play(clip: AnimationClip, fadeDuration: Float = 0f, resetTime: Boolean = true) {
        if (current?.clip == clip && !resetTime) return
        onStateChanged?.invoke(current?.clip?.name, clip.name)
        if (fadeDuration > 0f && current != null) {
            next = ClipState(clip, time = if (resetTime) 0f else next?.time ?: 0f)
            blendTime = 0f
            blendDuration = fadeDuration
        } else {
            current = ClipState(clip, time = if (resetTime) 0f else current?.time ?: 0f)
            next = null
            blendDuration = 0f
            blendTime = 0f
        }
    }

    fun stop() {
        current = null
        next = null
        blendDuration = 0f
    }

    fun update(dt: Float) {
        val cur = current ?: return
        val scaled = dt * speed * cur.speed
        cur.time += scaled
        if (!cur.clip.loop && cur.time >= cur.clip.duration) {
            cur.time = cur.clip.duration
            if (!cur.finished) {
                cur.finished = true
                onFinished?.invoke(cur.clip.name)
            }
        }

        val nxt = next
        if (nxt != null) {
            nxt.time += dt * speed * nxt.speed
            blendTime += dt
            if (blendTime >= blendDuration) {
                current = nxt
                next = null
                blendDuration = 0f
                blendTime = 0f
            }
        }
    }

    /**
     * Produces the blended property values at the current time.
     * During a cross-fade both clips are sampled and lerped by blend weight.
     */
    fun sample(out: MutableMap<String, Float>) {
        out.clear()
        val cur = current ?: return
        val curValues = HashMap<String, Float>()
        cur.clip.sample(cur.time, curValues)

        val nxt = next
        if (nxt == null || blendDuration <= 0f) {
            out.putAll(curValues)
            return
        }

        val nextValues = HashMap<String, Float>()
        nxt.clip.sample(nxt.time, nextValues)
        val w = MathUtils.clamp(blendTime / blendDuration, 0f, 1f)
        val keys = curValues.keys + nextValues.keys
        for (key in keys) {
            val a = curValues[key] ?: nextValues[key] ?: 0f
            val b = nextValues[key] ?: curValues[key] ?: 0f
            out[key] = MathUtils.lerp(a, b, w)
        }
    }
}

// ---------------------------------------------------------------------------
// State machine
// ---------------------------------------------------------------------------

data class StateTransition(
    val from: String,
    val to: String,
    val condition: String,
    val fade: Float = 0.15f,
)

/**
 * Animation state machine: named states referencing clips, transitions with
 * simple string conditions evaluated by the host (scripting layer sets params).
 */
class AnimationStateMachine {

    class State(val name: String, val clipName: String, var speed: Float = 1f)

    private val states = LinkedHashMap<String, State>()
    private val transitions = mutableListOf<StateTransition>()
    private val parameters = HashMap<String, Any>()

    var currentState: String? = null
        private set
    var onStateChanged: ((from: String?, to: String) -> Unit)? = null

    val stateNames: List<String> get() = states.keys.toList()

    fun addState(name: String, clipName: String, speed: Float = 1f): State =
        State(name, clipName, speed).also { states[name] = it }

    fun addTransition(from: String, to: String, condition: String, fade: Float = 0.15f) {
        transitions += StateTransition(from, to, condition, fade)
    }

    fun setParameter(name: String, value: Any) {
        parameters[name] = value
    }

    fun getBool(name: String): Boolean = parameters[name] as? Boolean ?: false
    fun getFloat(name: String): Float = (parameters[name] as? Number)?.toFloat() ?: 0f
    fun getString(name: String): String = parameters[name] as? String ?: ""

    fun enter(stateName: String) {
        check(states.containsKey(stateName)) { "Unknown state: $stateName" }
        val from = currentState
        currentState = stateName
        onStateChanged?.invoke(from, stateName)
    }

    /**
     * Evaluates transitions from the current state.
     * Conditions support: `param`, `!param`, `param > value`, `param < value`,
     * `param == "value"`, `param != "value"` and `always`.
     */
    fun update(): StateTransition? {
        val from = currentState ?: return null
        for (t in transitions) {
            if (t.from != from && t.from != "*") continue
            if (evaluateCondition(t.condition)) {
                enter(t.to)
                return t
            }
        }
        return null
    }

    fun evaluateCondition(condition: String): Boolean {
        val c = condition.trim()
        if (c.isEmpty() || c == "always") return true

        val cmpOps = listOf("!=", ">=", "<=", "==", ">", "<")
        for (op in cmpOps) {
            val idx = c.indexOf(op)
            if (idx > 0) {
                val left = c.substring(0, idx).trim()
                val right = c.substring(idx + op.length).trim()
                return compare(left, op, right)
            }
        }
        if (c.startsWith("!")) return !truthy(c.substring(1).trim())
        return truthy(c)
    }

    private fun truthy(name: String): Boolean {
        val v = parameters[name] ?: return false
        return when (v) {
            is Boolean -> v
            is Number -> v.toFloat() != 0f
            is String -> v.isNotEmpty() && v != "false"
            else -> true
        }
    }

    private fun compare(left: String, op: String, right: String): Boolean {
        val lv = parameters[left]
        // Numeric comparison when possible.
        val ln = (lv as? Number)?.toFloat()
        val rn = right.toFloatOrNull()
        if (ln != null && rn != null) {
            return when (op) {
                "==" -> abs(ln - rn) < 1e-4f
                "!=" -> abs(ln - rn) >= 1e-4f
                ">" -> ln > rn
                "<" -> ln < rn
                ">=" -> ln >= rn
                "<=" -> ln <= rn
                else -> false
            }
        }
        val ls = lv?.toString() ?: ""
        return when (op) {
            "==" -> ls == right
            "!=" -> ls != right
            else -> false
        }
    }
}
