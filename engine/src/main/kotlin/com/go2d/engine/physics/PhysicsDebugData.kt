package com.go2d.engine.physics

import com.go2d.core.math.Color
import com.go2d.core.math.Vector2

enum class DebugPrimitiveType { POLYGON, CIRCLE, AABB, SEGMENT, POINT, ARROW, TEXT }

class DebugPrimitive(
    var type: DebugPrimitiveType,
    var color: Color = Color.GREEN.clone(),
    var points: ArrayList<Vector2> = ArrayList(),
    var radius: Float = 0f,
    var text: String = "",
    var alpha: Float = 1f,
    var filled: Boolean = false,
    var lineWidth: Float = 1f
) {
    fun clear() {
        points.clear()
        text = ""
        radius = 0f
    }
}

/** Snapshot of physics state for the visual debugger. */
class PhysicsDebugData {
    val shapes = ArrayList<DebugPrimitive>()
    val contacts = ArrayList<DebugPrimitive>()
    val aabbs = ArrayList<DebugPrimitive>()
    val velocities = ArrayList<DebugPrimitive>()
    val joints = ArrayList<DebugPrimitive>()
    val labels = ArrayList<DebugPrimitive>()

    fun clear() {
        shapes.clear(); contacts.clear(); aabbs.clear()
        velocities.clear(); joints.clear(); labels.clear()
    }
}

/**
 * Collects visual physics debugging data. The editor renders these primitives
 * with the sprite batcher; the core data is fully testable on JVM.
 */
class PhysicsDebugger(val world: PhysicsWorld) {
    var showShapes: Boolean = true
    var showAABBs: Boolean = false
    var showContacts: Boolean = true
    var showNormals: Boolean = true
    var showVelocities: Boolean = false
    var showJoints: Boolean = true
    var showBroadphase: Boolean = false
    var showSensors: Boolean = true
    var showStatic: Boolean = true

    private val data = PhysicsDebugData()

    fun collect(): PhysicsDebugData {
        data.clear()
        for (body in world.bodies) {
            if (!body.active) continue
            if (body.type == BodyType.STATIC && !showStatic) continue
            if (showAABBs) {
                for (f in body.fixtures) {
                    val p = DebugPrimitive(DebugPrimitiveType.AABB, Color(0.2f, 0.8f, 0.3f, 0.5f))
                    p.points.add(Vector2(f.aabb.minX, f.aabb.minY))
                    p.points.add(Vector2(f.aabb.maxX, f.aabb.minY))
                    p.points.add(Vector2(f.aabb.maxX, f.aabb.maxY))
                    p.points.add(Vector2(f.aabb.minX, f.aabb.maxY))
                    data.aabbs.add(p)
                }
            }
            if (showShapes) {
                for (f in body.fixtures) {
                    if (f.isSensor && !showSensors) continue
                    val color = when {
                        f.isSensor -> Color(0.3f, 0.5f, 1f, 0.6f)
                        body.type == BodyType.STATIC -> Color(0.4f, 0.9f, 0.5f, 0.8f)
                        body.type == BodyType.KINEMATIC -> Color(1f, 0.8f, 0.2f, 0.8f)
                        body.awake -> Color(0.3f, 0.8f, 1f, 0.8f)
                        else -> Color(0.5f, 0.5f, 0.6f, 0.5f)
                    }
                    val p = DebugPrimitive(
                        if (f.shape.type == ShapeType.CIRCLE) DebugPrimitiveType.CIRCLE else DebugPrimitiveType.POLYGON,
                        color
                    )
                    if (f.shape.type == ShapeType.CIRCLE) {
                        p.points.add(body.position.clone())
                        p.radius = f.shape.radius
                    } else {
                        val c = kotlin.math.cos(body.angle)
                        val s = kotlin.math.sin(body.angle)
                        for (v in f.shape.vertices) {
                            p.points.add(Vector2(
                                body.position.x + v.x * c - v.y * s,
                                body.position.y + v.x * s + v.y * c
                            ))
                        }
                    }
                    data.shapes.add(p)
                }
            }
            if (showVelocities && body.type == BodyType.DYNAMIC) {
                val p = DebugPrimitive(DebugPrimitiveType.ARROW, Color(1f, 0.4f, 0.3f, 0.9f))
                p.points.add(body.position.clone())
                p.points.add(Vector2(
                    body.position.x + body.linearVelocity.x * 0.1f,
                    body.position.y + body.linearVelocity.y * 0.1f
                ))
                data.velocities.add(p)
            }
        }

        if (showContacts) {
            for (c in world.contacts) {
                if (!c.touching) continue
                for (i in 0 until c.manifold.pointCount) {
                    val p = DebugPrimitive(DebugPrimitiveType.POINT, Color(1f, 0.2f, 0.2f, 0.9f))
                    p.points.add(c.manifold.points[i].position.clone())
                    p.radius = 3f
                    data.contacts.add(p)
                    if (showNormals) {
                        val n = DebugPrimitive(DebugPrimitiveType.ARROW, Color(1f, 1f, 0.2f, 0.8f))
                        val pt = c.manifold.points[i].position
                        val nn = c.manifold.normal
                        n.points.add(pt.clone())
                        n.points.add(Vector2(pt.x + nn.x * 20f, pt.y + nn.y * 20f))
                        data.contacts.add(n)
                    }
                }
            }
        }

        if (showJoints) {
            for (j in world.joints) {
                val p = DebugPrimitive(DebugPrimitiveType.SEGMENT, Color(0.9f, 0.5f, 1f, 0.8f))
                p.points.add(j.bodyA.position.clone())
                p.points.add(j.bodyB.position.clone())
                data.joints.add(p)
            }
        }
        return data
    }
}
