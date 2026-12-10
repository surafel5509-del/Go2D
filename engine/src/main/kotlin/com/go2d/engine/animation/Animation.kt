package com.go2d.engine.animation

import com.go2d.core.json.JsonValue
import com.go2d.core.json.add
import com.go2d.core.json.put
import com.go2d.core.json.putArray
import com.go2d.core.math.Color
import com.go2d.core.math.Easing
import com.go2d.core.math.MathUtils
import com.go2d.core.math.Vector2

/** Type-specific interpolation used by animation tracks. */
interface ValueInterpolator<T> {
    fun interpolate(a: T, b: T, t: Float): T
    fun copy(value: T): T
}

object FloatInterpolator : ValueInterpolator<Float> {
    override fun interpolate(a: Float, b: Float, t: Float): Float = a + (b - a) * t
    override fun copy(value: Float): Float = value
}

object Vector2Interpolator : ValueInterpolator<Vector2> {
    override fun interpolate(a: Vector2, b: Vector2, t: Float): Vector2 = a.clone().lerp(b, t)
    override fun copy(value: Vector2): Vector2 = value.clone()
}

object ColorInterpolator : ValueInterpolator<Color> {
    override fun interpolate(a: Color, b: Color, t: Float): Color = a.clone().lerp(b, t)
    override fun copy(value: Color): Color = value.clone()
}

object BoolInterpolator : ValueInterpolator<Boolean> {
    override fun interpolate(a: Boolean, b: Boolean, t: Float): Boolean = if (t < 1f) a else b
    override fun copy(value: Boolean): Boolean = value
}

object StringInterpolator : ValueInterpolator<String> {
    override fun interpolate(a: String, b: String, t: Float): String = if (t < 1f) a else b
    override fun copy(value: String): String = value
}

class Keyframe<T>(
    var time: Float,
    var value: T,
    var easing: String = "linear",
    var tangentIn: Float = 0f,
    var tangentOut: Float = 0f
)

/** A named track of keyframes for one property. */
class Track<T>(
    var property: String,
    var interpolator: ValueInterpolator<T>
) {
    val keys = ArrayList<Keyframe<T>>()

    fun add(time: Float, value: T, easing: String = "linear"): Track<T> {
        val k = Keyframe(time, value, easing)
        var inserted = false
        for (i in keys.indices) {
            if (k.time < keys[i].time) { keys.add(i, k); inserted = true; break }
        }
        if (!inserted) keys.add(k)
        return this
    }

    fun addKey(key: Keyframe<T>): Track<T> {
        keys.add(key)
        keys.sortBy { it.time }
        return this
    }

    fun sample(time: Float): T? {
        if (keys.isEmpty()) return null
        if (time <= keys.first().time) return interpolator.copy(keys.first().value)
        if (time >= keys.last().time) return interpolator.copy(keys.last().value)
        for (i in 1 until keys.size) {
            val a = keys[i - 1]
            val b = keys[i]
            if (time <= b.time) {
                val span = b.time - a.time
                if (span <= 1e-6f) return interpolator.copy(b.value)
                val t = (time - a.time) / span
                val eased = Easing.apply(b.easing, t)
                return interpolator.interpolate(a.value, b.value, eased)
            }
        }
        return interpolator.copy(keys.last().value)
    }

    fun duration(): Float = keys.lastOrNull()?.time ?: 0f

    fun copy(): Track<T> = Track(property, interpolator).also {
        for (k in keys) it.keys.add(Keyframe(k.time, interpolator.copy(k.value), k.easing, k.tangentIn, k.tangentOut))
    }

    fun serialize(type: String): JsonValue.Obj {
        val obj = JsonValue.Obj()
        obj.put("property", property)
        obj.put("type", type)
        obj.putArray("keys") {
            for (k in keys) {
                add(JsonValue.Obj().apply {
                    put("time", k.time)
                    put("easing", k.easing)
                    put("tangentIn", k.tangentIn)
                    put("tangentOut", k.tangentOut)
                    when (type) {
                        "float" -> put("value", (k.value as Number).toDouble())
                        "bool" -> put("value", k.value as Boolean)
                        "string" -> put("value", k.value as String)
                        "vec2" -> {
                            val v = k.value as Vector2
                            putArray("value") { add(v.x.toDouble()); add(v.y.toDouble()) }
                        }
                        "color" -> put("value", (k.value as Color).toArgb())
                    }
                })
            }
        }
        return obj
    }
}

class AnimationEvent(
    var name: String,
    var time: Float,
    var stringParam: String = "",
    var floatParam: Float = 0f,
    var intParam: Int = 0,
    var boolParam: Boolean = false
)

/** A playable animation clip with typed tracks and events. */
class AnimationClip(
    var name: String = "Clip",
    var duration: Float = 1f,
    var loop: Boolean = true,
    var fps: Float = 30f
) {
    val tracks = ArrayList<Track<*>>(8)
    val events = ArrayList<AnimationEvent>(4)

    fun <T> addTrack(track: Track<T>): AnimationClip {
        tracks.add(track)
        if (track.duration() > duration) duration = track.duration()
        return this
    }

    fun addEvent(event: AnimationEvent): AnimationClip {
        events.add(event)
        events.sortBy { it.time }
        return this
    }

    fun trackNames(): List<String> = tracks.map { it.property }

    /** Samples all tracks at [time] into a property map. */
    fun sample(time: Float): Map<String, Any?> {
        val out = LinkedHashMap<String, Any?>()
        for (track in tracks) {
            val value = track.sample(time) ?: continue
            out[track.property] = value
        }
        return out
    }

    /** Events that fall within (lastTime, time]. */
    fun eventsBetween(lastTime: Float, time: Float): List<AnimationEvent> {
        val out = ArrayList<AnimationEvent>()
        for (e in events) {
            val inRange = if (time >= lastTime) e.time > lastTime && e.time <= time
            else e.time > lastTime || e.time <= time
            if (inRange) out.add(e)
        }
        return out
    }

    fun copy(): AnimationClip = AnimationClip(name, duration, loop, fps).also {
        for (t in tracks) it.tracks.add(t.copy())
        for (e in events) it.events.add(AnimationEvent(e.name, e.time, e.stringParam, e.floatParam, e.intParam, e.boolParam))
    }

    fun serialize(): JsonValue.Obj {
        val obj = JsonValue.Obj()
        obj.put("name", name); obj.put("duration", duration); obj.put("loop", loop); obj.put("fps", fps)
        obj.putArray("tracks") {
            for (t in tracks) {
                val type = when {
                    t.interpolator === Vector2Interpolator -> "vec2"
                    t.interpolator === ColorInterpolator -> "color"
                    t.interpolator === BoolInterpolator -> "bool"
                    t.interpolator === StringInterpolator -> "string"
                    else -> "float"
                }
                add(t.serialize(type))
            }
        }
        obj.putArray("events") {
            for (e in events) {
                add(JsonValue.Obj().apply {
                    put("name", e.name); put("time", e.time)
                    put("stringParam", e.stringParam); put("floatParam", e.floatParam)
                    put("intParam", e.intParam); put("boolParam", e.boolParam)
                })
            }
        }
        return obj
    }

    companion object {
        fun deserialize(obj: JsonValue.Obj): AnimationClip {
            val clip = AnimationClip(
                obj.str("name") ?: "Clip",
                obj.num("duration")?.toFloat() ?: 1f,
                obj.bool("loop") ?: true,
                obj.num("fps")?.toFloat() ?: 30f
            )
            obj.arr("tracks")?.items?.forEach { item ->
                val t = item.asObject() ?: return@forEach
                val property = t.str("property") ?: return@forEach
                val type = t.str("type") ?: "float"
                val track: Track<*> = when (type) {
                    "vec2" -> Track<Vector2>(property, Vector2Interpolator)
                    "color" -> Track<Color>(property, ColorInterpolator)
                    "bool" -> Track<Boolean>(property, BoolInterpolator)
                    "string" -> Track<String>(property, StringInterpolator)
                    else -> Track<Float>(property, FloatInterpolator)
                }
                t.arr("keys")?.items?.forEach { k ->
                    val ko = k.asObject() ?: return@forEach
                    val time = ko.num("time")?.toFloat() ?: return@forEach
                    val easing = ko.str("easing") ?: "linear"
                    when (track.interpolator) {
                        is Vector2Interpolator -> {
                            val arr = ko.arr("value")
                            val v = if (arr != null && arr.items.size >= 2)
                                Vector2(arr.items[0].asFloat() ?: 0f, arr.items[1].asFloat() ?: 0f) else Vector2()
                            @Suppress("UNCHECKED_CAST")
                            (track as Track<Vector2>).add(time, v, easing)
                        }
                        is ColorInterpolator -> {
                            @Suppress("UNCHECKED_CAST")
                            (track as Track<Color>).add(time, Color.fromArgb(ko.int("value") ?: 0xFFFFFFFF.toInt()), easing)
                        }
                        is BoolInterpolator -> {
                            @Suppress("UNCHECKED_CAST")
                            (track as Track<Boolean>).add(time, ko.bool("value") ?: false, easing)
                        }
                        is StringInterpolator -> {
                            @Suppress("UNCHECKED_CAST")
                            (track as Track<String>).add(time, ko.str("value") ?: "", easing)
                        }
                        else -> {
                            @Suppress("UNCHECKED_CAST")
                            (track as Track<Float>).add(time, ko.num("value")?.toFloat() ?: 0f, easing)
                        }
                    }
                }
                clip.addTrack(track)
            }
            obj.arr("events")?.items?.forEach { e ->
                val eo = e.asObject() ?: return@forEach
                clip.addEvent(
                    AnimationEvent(
                        eo.str("name") ?: "event",
                        eo.num("time")?.toFloat() ?: 0f,
                        eo.str("stringParam") ?: "",
                        eo.num("floatParam")?.toFloat() ?: 0f,
                        eo.int("intParam") ?: 0,
                        eo.bool("boolParam") ?: false
                    )
                )
            }
            return clip
        }
    }
}

/**
 * Timeline player: play/pause/seek, speed control, loop modes, event dispatch
 * and completion signals.
 */
class AnimationTimeline {
    var clip: AnimationClip? = null
    var time: Float = 0f
    var speed: Float = 1f
    var playing: Boolean = false
    var loop: Boolean = true
    var pingPong: Boolean = false
    var direction: Int = 1
    var onEvent: ((AnimationEvent) -> Unit)? = null
    var onComplete: (() -> Unit)? = null
    var onLoop: (() -> Unit)? = null

    val duration: Float get() = clip?.duration ?: 0f
    val isFinished: Boolean get() = !playing && time >= duration
    val progress: Float get() = if (duration > 0f) MathUtils.clamp01(time / duration) else 0f

    fun loadClip(clip: AnimationClip?) {
        this.clip = clip
        time = 0f
        direction = 1
    }

    fun play() { playing = true; if (time >= duration) { time = 0f; direction = 1 } }
    fun pause() { playing = false }
    fun stop() { playing = false; time = 0f; direction = 1 }
    fun seek(t: Float) { time = MathUtils.clamp(t, 0f, duration) }
    fun seekFraction(f: Float) { seek(f * duration) }

    fun update(dt: Float) {
        val c = clip ?: return
        if (!playing) return
        val last = time
        var next = time + dt * speed * direction
        val events = c.eventsBetween(if (direction >= 0) last else next, if (direction >= 0) next else last)
        for (e in events) onEvent?.invoke(e)

        if (next >= c.duration) {
            if (pingPong && direction > 0) {
                next = c.duration - (next - c.duration)
                direction = -1
                onLoop?.invoke()
            } else if (loop) {
                next = next % c.duration
                onLoop?.invoke()
            } else {
                next = c.duration
                playing = false
                onComplete?.invoke()
            }
        } else if (next < 0f) {
            if (pingPong && direction < 0) {
                next = -next
                direction = 1
                onLoop?.invoke()
            } else if (loop) {
                next = c.duration + next
                onLoop?.invoke()
            } else {
                next = 0f
                playing = false
                onComplete?.invoke()
            }
        }
        time = next
    }

    /** Samples the current clip at [time]. */
    fun sample(): Map<String, Any?> = clip?.sample(time) ?: emptyMap()

    /** Samples with wrapping (for looping clips). */
    fun sampleWrapped(): Map<String, Any?> {
        val c = clip ?: return emptyMap()
        val t = if (c.duration > 0f) MathUtils.wrap(time, 0f, c.duration) else 0f
        return c.sample(t)
    }
}
