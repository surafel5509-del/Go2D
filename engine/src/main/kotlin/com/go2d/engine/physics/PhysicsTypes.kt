package com.go2d.engine.physics

import com.go2d.core.json.JsonValue
import com.go2d.core.json.put
import com.go2d.core.math.MathUtils
import com.go2d.core.math.Vector2

enum class BodyType { STATIC, KINEMATIC, DYNAMIC }

enum class ShapeType { CIRCLE, POLYGON }

/** Physics surface properties. */
class PhysicsMaterial(
    var id: String = "default",
    var name: String = "Default",
    var friction: Float = 0.4f,
    var restitution: Float = 0.1f,
    var density: Float = 1f,
    var frictionCombine: CombineMode = CombineMode.AVERAGE,
    var restitutionCombine: CombineMode = CombineMode.AVERAGE,
    var restitutionThreshold: Float = 1f
) {
    enum class CombineMode { AVERAGE, MIN, MAX, MULTIPLY }

    fun combineFriction(other: PhysicsMaterial): Float = when (frictionCombine) {
        CombineMode.AVERAGE -> (friction + other.friction) * 0.5f
        CombineMode.MIN -> minOf(friction, other.friction)
        CombineMode.MAX -> maxOf(friction, other.friction)
        CombineMode.MULTIPLY -> friction * other.friction
    }

    fun combineRestitution(other: PhysicsMaterial): Float = when (restitutionCombine) {
        CombineMode.AVERAGE -> (restitution + other.restitution) * 0.5f
        CombineMode.MIN -> minOf(restitution, other.restitution)
        CombineMode.MAX -> maxOf(restitution, other.restitution)
        CombineMode.MULTIPLY -> restitution * other.restitution
    }

    fun serialize(): JsonValue.Obj = JsonValue.Obj().apply {
        put("id", id); put("name", name)
        put("friction", friction); put("restitution", restitution); put("density", density)
    }

    companion object {
        fun default(): PhysicsMaterial = PhysicsMaterial()
        fun bouncy(): PhysicsMaterial = PhysicsMaterial("bouncy", "Bouncy", friction = 0.2f, restitution = 0.85f)
        fun icy(): PhysicsMaterial = PhysicsMaterial("icy", "Icy", friction = 0.02f, restitution = 0.05f)
        fun heavy(): PhysicsMaterial = PhysicsMaterial("heavy", "Heavy", friction = 0.7f, restitution = 0.05f, density = 4f)
    }
}

/**
 * Collision shape. Polygons are convex, CCW, with a centroid at the origin of
 * local space. Boxes are created with half-extents.
 */
class Shape(val type: ShapeType) {
    var radius: Float = 0f
    var vertices: Array<Vector2> = emptyArray()
    var normals: Array<Vector2> = emptyArray()
    var centroid: Vector2 = Vector2()
    var area: Float = 0f
    var id: Long = 0L

    fun computeNormals() {
        if (type != ShapeType.POLYGON || vertices.size < 3) return
        normals = Array(vertices.size) { Vector2() }
        for (i in vertices.indices) {
            val a = vertices[i]
            val b = vertices[(i + 1) % vertices.size]
            val edge = Vector2(b.x - a.x, b.y - a.y)
            // CCW winding: the outward normal is (edge.y, -edge.x).
            val n = Vector2(edge.y, -edge.x)
            n.normalize()
            normals[i] = n
        }
    }

    fun computeCentroidAndArea() {
        if (type == ShapeType.CIRCLE) {
            centroid.setZero()
            area = Math.PI.toFloat() * radius * radius
            return
        }
        var cx = 0f; var cy = 0f
        var a = 0f
        val n = vertices.size
        for (i in 0 until n) {
            val p = vertices[i]
            val q = vertices[(i + 1) % n]
            val cross = p.x * q.y - q.x * p.y
            a += cross
            cx += (p.x + q.x) * cross
            cy += (p.y + q.y) * cross
        }
        a *= 0.5f
        if (kotlin.math.abs(a) < 1e-8f) {
            area = 0f; centroid.setZero(); return
        }
        centroid.set(cx / (6f * a), cy / (6f * a))
        area = kotlin.math.abs(a)
        // Ensure CCW
        if (a < 0f) {
            vertices.reverse()
            computeNormals()
            computeCentroidAndArea()
        }
    }

    /** Translates vertices so the centroid is at the origin (Box2D convention). */
    fun recenter() {
        if (type != ShapeType.POLYGON) return
        computeCentroidAndArea()
        for (v in vertices) { v.x -= centroid.x; v.y -= centroid.y }
        centroid.setZero()
    }

    fun transformedVertices(angle: Float, out: Array<Vector2>): Array<Vector2> {
        val c = kotlin.math.cos(angle)
        val s = kotlin.math.sin(angle)
        for (i in out.indices) {
            val v = vertices.getOrNull(i) ?: Vector2()
            out[i].set(v.x * c - v.y * s, v.x * s + v.y * c)
        }
        return out
    }

    fun supportPoint(direction: Vector2, angle: Float, out: Vector2): Vector2 {
        if (type == ShapeType.CIRCLE) {
            out.set(direction.x * radius, direction.y * radius)
            return out
        }
        val c = kotlin.math.cos(angle)
        val s = kotlin.math.sin(angle)
        var bestDot = -Float.MAX_VALUE
        var best = vertices[0]
        for (v in vertices) {
            val wx = v.x * c - v.y * s
            val wy = v.x * s + v.y * c
            val d = wx * direction.x + wy * direction.y
            if (d > bestDot) { bestDot = d; best = v }
        }
        out.set(best.x * c - best.y * s, best.x * s + best.y * c)
        return out
    }

    fun copy(): Shape {
        val s = Shape(type)
        s.radius = radius
        s.vertices = Array(vertices.size) { vertices[it].clone() }
        s.normals = Array(normals.size) { normals[it].clone() }
        s.centroid = centroid.clone()
        s.area = area
        // Defensive: shapes built before area computation still get a mass.
        if (s.area <= 0f) s.computeCentroidAndArea()
        return s
    }

    companion object {
        fun circle(radius: Float): Shape = Shape(ShapeType.CIRCLE).also {
            it.radius = radius
            it.area = Math.PI.toFloat() * radius * radius
        }

        fun box(halfWidth: Float, halfHeight: Float): Shape {
            val s = Shape(ShapeType.POLYGON)
            s.vertices = arrayOf(
                Vector2(-halfWidth, -halfHeight),
                Vector2(halfWidth, -halfHeight),
                Vector2(halfWidth, halfHeight),
                Vector2(-halfWidth, halfHeight)
            )
            s.computeNormals()
            s.computeCentroidAndArea()
            return s
        }

        fun polygon(vertices: Array<Vector2>): Shape {
            val s = Shape(ShapeType.POLYGON)
            s.vertices = Array(vertices.size) { vertices[it].clone() }
            s.computeNormals()
            s.computeCentroidAndArea()
            s.recenter()
            return s
        }

        fun rectangle(width: Float, height: Float): Shape = box(width * 0.5f, height * 0.5f)

        /** Regular polygon. */
        fun regularPolygon(radius: Float, sides: Int): Shape {
            val verts = Array(sides) { i ->
                val a = i.toFloat() / sides * MathUtils.TWO_PI
                Vector2(kotlin.math.cos(a) * radius, kotlin.math.sin(a) * radius)
            }
            return polygon(verts)
        }
    }
}

class FixtureDef {
    var shape: Shape = Shape.circle(0.5f)
    var density: Float = 1f
    var friction: Float = 0.4f
    var restitution: Float = 0.1f
    var isSensor: Boolean = false
    var categoryBits: Int = 0x0001
    var maskBits: Int = 0xFFFF
    var groupIndex: Int = 0
    var material: PhysicsMaterial = PhysicsMaterial.default()
    var userData: Any? = null

    fun copy(): FixtureDef {
        val f = FixtureDef()
        f.shape = shape.copy()
        f.density = density; f.friction = friction; f.restitution = restitution
        f.isSensor = isSensor
        f.categoryBits = categoryBits; f.maskBits = maskBits; f.groupIndex = groupIndex
        f.material = material
        f.userData = userData
        return f
    }
}

class BodyDef {
    var type: BodyType = BodyType.DYNAMIC
    var position: Vector2 = Vector2()
    var angle: Float = 0f
    var linearVelocity: Vector2 = Vector2()
    var angularVelocity: Float = 0f
    var gravityScale: Float = 1f
    var linearDamping: Float = 0f
    var angularDamping: Float = 0f
    var fixedRotation: Boolean = false
    var bullet: Boolean = false
    var awake: Boolean = true
    var active: Boolean = true
    var allowSleep: Boolean = true
    var userData: Any? = null
    var name: String = "Body"

    fun copy(): BodyDef {
        val d = BodyDef()
        d.type = type; d.position = position.clone(); d.angle = angle
        d.linearVelocity = linearVelocity.clone(); d.angularVelocity = angularVelocity
        d.gravityScale = gravityScale; d.linearDamping = linearDamping
        d.angularDamping = angularDamping; d.fixedRotation = fixedRotation
        d.bullet = bullet; d.awake = awake; d.active = active
        d.allowSleep = allowSleep; d.userData = userData; d.name = name
        return d
    }
}

/** Contact/trigger event payload. */
class ContactEvent(
    val type: EventType,
    val bodyA: Body,
    val bodyB: Body,
    val fixtureA: Fixture,
    val fixtureB: Fixture,
    val contact: Contact?
) {
    enum class EventType { BEGIN_CONTACT, END_CONTACT, BEGIN_TRIGGER, END_TRIGGER }
}

/** Callback interface for physics events. */
interface PhysicsListener {
    fun onContact(event: ContactEvent) {}
}

/** Ray cast result in physics space. */
class PhysicsRaycastHit {
    var hit: Boolean = false
    var body: Body? = null
    var fixture: Fixture? = null
    var point: Vector2 = Vector2()
    var normal: Vector2 = Vector2()
    var fraction: Float = 0f
    var userData: Any? = null
}

/** AABB query result. */
class PhysicsQueryHit {
    var body: Body? = null
    var fixture: Fixture? = null
}
