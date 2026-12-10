package com.go2d.engine.animation

import com.go2d.core.json.JsonValue
import com.go2d.core.json.add
import com.go2d.core.json.put
import com.go2d.core.json.putArray
import com.go2d.core.math.MathUtils
import com.go2d.core.math.Transform2
import com.go2d.core.math.Vector2
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/**
 * 2D skeletal animation: bone hierarchy, poses, per-bone tracks and a two-bone
 * IK solver. Serialization uses a documented JSON schema that can be produced
 * by external tools (Spine-compatible export is supported by converters).
 */
class Bone(
    var name: String,
    var parentIndex: Int = -1,
    var position: Vector2 = Vector2(),
    var rotationDeg: Float = 0f,
    var length: Float = 0f,
    var scaleX: Float = 1f,
    var scaleY: Float = 1f
) {
    fun copy(): Bone = Bone(name, parentIndex, position.clone(), rotationDeg, length, scaleX, scaleY)
}

class Skeleton(var name: String = "Skeleton") {
    val bones = ArrayList<Bone>()

    fun addBone(bone: Bone): Skeleton { bones.add(bone); return this }
    fun boneIndex(name: String): Int = bones.indexOfFirst { it.name == name }
    fun bone(name: String): Bone? = bones.getOrNull(boneIndex(name))
    fun boneCount(): Int = bones.size

    /** World-space transform for each bone given a local pose. */
    fun worldTransforms(pose: Pose, out: Array<Transform2>) {
        for (i in bones.indices) {
            val bone = bones[i]
            val local = pose.transforms[i]
            if (bone.parentIndex < 0) {
                out[i].set(local.position, local.rotation, local.scale)
            } else {
                val parent = out[bone.parentIndex]
                composeChild(parent, local, out[i])
            }
        }
    }

    private fun composeChild(parent: Transform2, local: Transform2, out: Transform2) {
        val c = cos(parent.rotation)
        val s = sin(parent.rotation)
        val px = local.position.x * parent.scale.x
        val py = local.position.y * parent.scale.y
        out.position.set(
            parent.position.x + px * c - py * s,
            parent.position.y + px * s + py * c
        )
        out.rotation = parent.rotation + local.rotation
        out.scale.set(parent.scale.x * local.scale.x, parent.scale.y * local.scale.y)
    }

    /** Creates a neutral pose from bind-pose bone transforms. */
    fun bindPose(): Pose {
        val pose = Pose(bones.size)
        for (i in bones.indices) {
            val b = bones[i]
            pose.transforms[i].set(b.position, MathUtils.degToRad(b.rotationDeg), com.go2d.core.math.Vector2(b.scaleX, b.scaleY))
        }
        return pose
    }

    fun copy(): Skeleton = Skeleton(name).also { s -> bones.forEach { s.addBone(it.copy()) } }

    fun serialize(): JsonValue.Obj {
        val obj = JsonValue.Obj()
        obj.put("name", name)
        obj.putArray("bones") {
            for (b in bones) {
                add(JsonValue.Obj().apply {
                    put("name", b.name)
                    put("parentIndex", b.parentIndex)
                    put("x", b.position.x); put("y", b.position.y)
                    put("rotationDeg", b.rotationDeg); put("length", b.length)
                    put("scaleX", b.scaleX); put("scaleY", b.scaleY)
                })
            }
        }
        return obj
    }

    companion object {
        fun deserialize(obj: JsonValue.Obj): Skeleton {
            val s = Skeleton(obj.str("name") ?: "Skeleton")
            obj.arr("bones")?.items?.forEach { item ->
                val o = item.asObject() ?: return@forEach
                s.addBone(
                    Bone(
                        o.str("name") ?: "bone",
                        o.int("parentIndex") ?: -1,
                        Vector2(o.num("x")?.toFloat() ?: 0f, o.num("y")?.toFloat() ?: 0f),
                        o.num("rotationDeg")?.toFloat() ?: 0f,
                        o.num("length")?.toFloat() ?: 0f,
                        o.num("scaleX")?.toFloat() ?: 1f,
                        o.num("scaleY")?.toFloat() ?: 1f
                    )
                )
            }
            return s
        }

        /** Simple humanoid helper for tests/prototyping. */
        fun humanoid(): Skeleton {
            val s = Skeleton("humanoid")
            s.addBone(Bone("root", -1, Vector2(0f, 0f), 0f, 0f))
            s.addBone(Bone("spine", 0, Vector2(0f, 20f), 0f, 20f))
            s.addBone(Bone("head", 1, Vector2(0f, 20f), 0f, 12f))
            s.addBone(Bone("armL", 1, Vector2(-10f, 15f), 20f, 18f))
            s.addBone(Bone("armR", 1, Vector2(10f, 15f), -20f, 18f))
            s.addBone(Bone("legL", 0, Vector2(-8f, 0f), 5f, 22f))
            s.addBone(Bone("legR", 0, Vector2(8f, 0f), -5f, 22f))
            return s
        }
    }
}

/** Local pose: one transform per bone. */
class Pose(var boneCount: Int) {
    val transforms: Array<Transform2> = Array(boneCount) { Transform2() }

    fun setIdentity() {
        for (t in transforms) t.reset()
        for (t in transforms) t.scale.set(1f, 1f)
    }

    fun copy(): Pose = Pose(boneCount).also {
        for (i in transforms.indices) it.transforms[i].set(transforms[i])
    }

    fun lerp(a: Pose, b: Pose, t: Float) {
        val n = minOf(a.transforms.size, b.transforms.size, transforms.size)
        for (i in 0 until n) {
            val ta = a.transforms[i]
            val tb = b.transforms[i]
            transforms[i].position.set(
                MathUtils.lerp(ta.position.x, tb.position.x, t),
                MathUtils.lerp(ta.position.y, tb.position.y, t)
            )
            transforms[i].rotation = ta.rotation + MathUtils.angleDelta(ta.rotation, tb.rotation) * t
            transforms[i].scale.set(
                MathUtils.lerp(ta.scale.x, tb.scale.x, t),
                MathUtils.lerp(ta.scale.y, tb.scale.y, t)
            )
        }
    }
}

/** Per-bone animation track (position or rotation). */
class BoneTrack(
    var boneName: String,
    var property: String,
    var track: Track<*>
) {
    fun copy(): BoneTrack = BoneTrack(boneName, property, track.copy())
}

class SkeletonAnimation(
    var name: String = "SkeletonAnimation",
    var duration: Float = 1f,
    var loop: Boolean = true
) {
    val tracks = ArrayList<BoneTrack>()

    fun addTrack(track: BoneTrack): SkeletonAnimation {
        tracks.add(track)
        val d = track.track.duration()
        if (d > duration) duration = d
        return this
    }

    fun sample(time: Float): Map<String, Any?> {
        val out = LinkedHashMap<String, Any?>()
        for (t in tracks) {
            val v = t.track.sample(time) ?: continue
            out["${t.boneName}.${t.property}"] = v
        }
        return out
    }

    fun copy(): SkeletonAnimation = SkeletonAnimation(name, duration, loop).also {
        tracks.forEach { t -> it.addTrack(t.copy()) }
    }
}

/** Plays a [SkeletonAnimation] into a [Pose]. */
class SkeletonPlayer(val skeleton: Skeleton) {
    var animation: SkeletonAnimation? = null
    var time: Float = 0f
    var speed: Float = 1f
    var playing: Boolean = true
    var loop: Boolean = true
    var onComplete: (() -> Unit)? = null

    private val world: Array<Transform2> = Array(skeleton.boneCount()) { Transform2() }

    fun loadAnimation(animation: SkeletonAnimation?) {
        this.animation = animation
        time = 0f
    }

    fun update(dt: Float): Pose {
        val anim = animation
        val pose = skeleton.bindPose()
        if (anim != null && playing) {
            time += dt * speed
            val duration = if (anim.duration > 0f) anim.duration else 1f
            if (time >= duration) {
                if (loop) time %= duration else { time = duration; playing = false; onComplete?.invoke() }
            }
            val sample = anim.sample(time)
            for ((key, value) in sample) {
                val dot = key.lastIndexOf('.')
                if (dot <= 0) continue
                val boneName = key.substring(0, dot)
                val property = key.substring(dot + 1)
                val index = skeleton.boneIndex(boneName)
                if (index < 0) continue
                when (property) {
                    "rotation" -> {
                        val r = (value as? Number)?.toFloat() ?: continue
                        pose.transforms[index].rotation = MathUtils.degToRad(r)
                    }
                    "rotationDeg" -> {
                        val r = (value as? Number)?.toFloat() ?: continue
                        pose.transforms[index].rotation = MathUtils.degToRad(r)
                    }
                    "position" -> {
                        val v = value as? Vector2 ?: continue
                        pose.transforms[index].position.set(v)
                    }
                    "x" -> {
                        val v = (value as? Number)?.toFloat() ?: continue
                        pose.transforms[index].position.x = v
                    }
                    "y" -> {
                        val v = (value as? Number)?.toFloat() ?: continue
                        pose.transforms[index].position.y = v
                    }
                }
            }
        }
        skeleton.worldTransforms(pose, world)
        return pose
    }

    fun seek(t: Float) { time = MathUtils.clamp(t, 0f, animation?.duration ?: 1f) }
}

/**
 * Two-bone IK: computes world rotations for a root/mid chain reaching a target.
 * Used for procedural aiming, feet placement and weapon pointing.
 */
object TwoBoneIK {
    data class Result(
        var rootRotation: Float = 0f,
        var midRotation: Float = 0f,
        var reached: Boolean = true
    )

    fun solve(
        rootPos: Vector2,
        midPos: Vector2,
        target: Vector2,
        lengthA: Float,
        lengthB: Float,
        bendDirection: Float = 1f,
        pole: Vector2? = null
    ): Result {
        val result = Result()
        val toTarget = Vector2(target.x - rootPos.x, target.y - rootPos.y)
        var dist = toTarget.length()
        val maxReach = lengthA + lengthB - 1e-4f
        if (dist > maxReach) {
            toTarget.mul(maxReach / dist)
            dist = maxReach
            result.reached = false
        }
        if (dist < 1e-5f) {
            result.rootRotation = atan2(midPos.y - rootPos.y, midPos.x - rootPos.x)
            result.midRotation = 0f
            return result
        }
        val dirAngle = atan2(toTarget.y, toTarget.x)
        // Law of cosines for the root angle offset.
        val cosA = (lengthA * lengthA + dist * dist - lengthB * lengthB) / (2f * lengthA * dist)
        val angleA = MathUtils.clamp(cosA, -1f, 1f).let { kotlin.math.acos(it.toDouble()).toFloat() }
        val sign = if (bendDirection >= 0f) 1f else -1f
        result.rootRotation = dirAngle + angleA * sign
        // Mid joint rotation relative to root.
        val cosB = (lengthA * lengthA + lengthB * lengthB - dist * dist) / (2f * lengthA * lengthB)
        val angleB = kotlin.math.acos(MathUtils.clamp(cosB, -1f, 1f).toDouble()).toFloat()
        result.midRotation = (Math.PI.toFloat() - angleB) * sign
        return result
    }
}
