package com.go2d.engine.physics

import com.go2d.core.math.MathUtils
import com.go2d.core.math.Ray2
import com.go2d.core.math.Vector2
import com.go2d.core.util.Logger
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

class WorldDef {
    var gravity: Vector2 = Vector2(0f, -9.81f)
    var velocityIterations: Int = 8
    var positionIterations: Int = 3
    var warmStarting: Boolean = true
    var continuousPhysics: Boolean = true
    var allowSleep: Boolean = true
    var sleepThreshold: Float = 0.5f
    var timeToSleep: Float = 0.5f
    var maxLinearVelocity: Float = 100f
    var maxAngularVelocity: Float = 360f * MathUtils.DEG2RAD
    var baumgarte: Float = 0.2f
    var allowedPenetration: Float = 0.01f
    var timeStep: Float = 1f / 60f
    var subStepping: Boolean = false
    var contactListener: PhysicsListener? = null
}

class AABB {
    var minX: Float = 0f
    var minY: Float = 0f
    var maxX: Float = 0f
    var maxY: Float = 0f

    fun set(minX: Float, minY: Float, maxX: Float, maxY: Float) {
        this.minX = minX; this.minY = minY; this.maxX = maxX; this.maxY = maxY
    }

    fun overlaps(other: AABB): Boolean =
        minX <= other.maxX && maxX >= other.minX && minY <= other.maxY && maxY >= other.minY

    fun expand(margin: Float) {
        minX -= margin; minY -= margin; maxX += margin; maxY += margin
    }

    fun contains(x: Float, y: Float): Boolean = x in minX..maxX && y in minY..maxY

    val width: Float get() = maxX - minX
    val height: Float get() = maxY - minY

    companion object {
        fun of(shape: Shape, position: Vector2, angle: Float): AABB =
            PhysicsMath.aabbOf(shape, position, angle, AABB())
    }
}

class Fixture(
    val id: Long,
    val body: Body,
    val def: FixtureDef
) {
    val shape: Shape = def.shape.copy()
    var density: Float = def.density
    var friction: Float = def.friction
    var restitution: Float = def.restitution
    var isSensor: Boolean = def.isSensor
    var categoryBits: Int = def.categoryBits
    var maskBits: Int = def.maskBits
    var groupIndex: Int = def.groupIndex
    var userData: Any? = def.userData
    var aabb: AABB = AABB.of(shape, body.position, body.angle)

    fun updateAABB() {
        PhysicsMath.aabbOf(shape, body.position, body.angle, aabb)
    }

    fun testPoint(point: Vector2): Boolean = PhysicsMath.testPoint(shape, body.position, body.angle, point)

    fun raycast(ray: Ray2, maxDistance: Float, out: PhysicsRaycastHit): Boolean {
        if (!PhysicsMath.raycast(shape, body.position, body.angle, ray, maxDistance, out)) return false
        out.fixture = this
        out.body = body
        out.userData = userData
        return true
    }
}

class Body(
    val id: Long,
    val def: BodyDef
) {
    var world: PhysicsWorld? = null
    var position: Vector2 = def.position.clone()
    var angle: Float = def.angle
    var linearVelocity: Vector2 = def.linearVelocity.clone()
    var angularVelocity: Float = def.angularVelocity
    var force: Vector2 = Vector2()
    var torque: Float = 0f
    var gravityScale: Float = def.gravityScale
    var linearDamping: Float = def.linearDamping
    var angularDamping: Float = def.angularDamping
    var fixedRotation: Boolean = def.fixedRotation
    var bullet: Boolean = def.bullet
    var awake: Boolean = def.awake
    var active: Boolean = def.active
    var allowSleep: Boolean = def.allowSleep
    var userData: Any? = def.userData
    var name: String = def.name

    var type: BodyType = def.type
    var mass: Float = 0f
    var invMass: Float = 0f
    var inertia: Float = 0f
    var invInertia: Float = 0f

    val fixtures = ArrayList<Fixture>(4)
    internal var sleepTime: Float = 0f

    fun createFixture(fixtureDef: FixtureDef): Fixture {
        val f = Fixture(PhysicsWorld.allocateFixtureId(), this, fixtureDef)
        fixtures.add(f)
        if (type == BodyType.DYNAMIC) resetMassData()
        f.updateAABB()
        return f
    }

    fun removeFixture(fixture: Fixture) {
        fixtures.remove(fixture)
        if (type == BodyType.DYNAMIC) resetMassData()
    }

    fun resetMassData() {
        var totalMass = 0f
        var totalInertia = 0f
        for (f in fixtures) {
            val m = f.density * f.shape.area
            totalMass += m
            // Parallel axis: I = Icm + m * d^2, using centroid of shape.
            val d2 = f.shape.centroid.lengthSquared()
            totalInertia += m * d2 + m * f.shape.area * 0.08333f * 4f
        }
        if (totalMass <= 0f) {
            mass = 0f; invMass = 0f; inertia = 0f; invInertia = 0f
        } else {
            mass = totalMass
            invMass = 1f / totalMass
            inertia = if (fixedRotation) 0f else max(totalInertia, 1e-6f)
            invInertia = if (fixedRotation) 0f else 1f / inertia
        }
    }

    fun setTransform(position: Vector2, angle: Float) {
        this.position.set(position)
        this.angle = angle
        for (f in fixtures) f.updateAABB()
    }

    fun moveTo(position: Vector2) = setTransform(position, angle)
    fun rotateTo(angle: Float) = setTransform(position, angle)

    fun getWorldPoint(local: Vector2, out: Vector2): Vector2 {
        val c = kotlin.math.cos(angle)
        val s = kotlin.math.sin(angle)
        return out.set(
            position.x + local.x * c - local.y * s,
            position.y + local.x * s + local.y * c
        )
    }

    fun getWorldVector(local: Vector2, out: Vector2): Vector2 {
        val c = kotlin.math.cos(angle)
        val s = kotlin.math.sin(angle)
        return out.set(local.x * c - local.y * s, local.x * s + local.y * c)
    }

    fun getLocalPoint(world: Vector2, out: Vector2): Vector2 {
        val dx = world.x - position.x
        val dy = world.y - position.y
        val c = kotlin.math.cos(-angle)
        val s = kotlin.math.sin(-angle)
        return out.set(dx * c - dy * s, dx * s + dy * c)
    }

    fun getVelocityFromWorldPoint(worldPoint: Vector2, out: Vector2): Vector2 {
        val rx = worldPoint.x - position.x
        val ry = worldPoint.y - position.y
        return out.set(linearVelocity.x - angularVelocity * ry, linearVelocity.y + angularVelocity * rx)
    }

    fun applyForce(force: Vector2, point: Vector2? = null) {
        if (type != BodyType.DYNAMIC) return
        this.force.add(force)
        if (point != null) {
            torque += (point.x - position.x) * force.y - (point.y - position.y) * force.x
        }
    }

    fun applyLinearImpulse(impulse: Vector2, point: Vector2? = null) {
        if (type != BodyType.DYNAMIC) return
        linearVelocity.x += impulse.x * invMass
        linearVelocity.y += impulse.y * invMass
        if (point != null) {
            angularVelocity += invInertia * ((point.x - position.x) * impulse.y - (point.y - position.y) * impulse.x)
        }
    }

    fun applyAngularImpulse(impulse: Float) {
        if (type != BodyType.DYNAMIC) return
        angularVelocity += invInertia * impulse
    }

    fun applyTorque(t: Float) { if (type == BodyType.DYNAMIC) torque += t }

    fun isDynamic(): Boolean = type == BodyType.DYNAMIC
    fun isStatic(): Boolean = type == BodyType.STATIC

    fun synchronizeFixtures() {
        for (f in fixtures) f.updateAABB()
    }

    fun shouldCollide(other: Body): Boolean {
        if (type != BodyType.DYNAMIC && other.type != BodyType.DYNAMIC) return false
        if (type == BodyType.STATIC && other.type == BodyType.STATIC) return false
        for (fa in fixtures) {
            for (fb in other.fixtures) {
                if (fa.groupIndex != 0 && fa.groupIndex == fb.groupIndex) {
                    if (fa.groupIndex > 0) return true else continue
                }
                if ((fa.categoryBits and fb.maskBits) != 0 && (fb.categoryBits and fa.maskBits) != 0) return true
            }
        }
        return false
    }

    fun wake(awake: Boolean) {
        this.awake = awake
        if (awake) sleepTime = 0f
    }

    fun isActive(): Boolean = active && awake
}

class Contact(
    val bodyA: Body,
    val bodyB: Body,
    val fixtureA: Fixture,
    val fixtureB: Fixture
) {
    val manifold = Manifold()
    var friction: Float = 0.4f
    var restitution: Float = 0f
    var touching: Boolean = false
    var sensor: Boolean = false
    var enabled: Boolean = true
    /** Restitution bias captured at the start of the velocity solve. */
    var restitutionBias: Float = 0f
    var normalImpulse0: Float = 0f
    var normalImpulse1: Float = 0f
    var tangentImpulse0: Float = 0f
    var tangentImpulse1: Float = 0f
    var pointId0: Int = -1
    var pointId1: Int = -1
    var islandFlag: Boolean = false
    var toiFlag: Boolean = false
    var key: Long = 0L

    fun update() {
        sensor = fixtureA.isSensor || fixtureB.isSensor
        friction = sqrt(fixtureA.friction * fixtureB.friction)
        val matA = fixtureA.def.material
        val matB = fixtureB.def.material
        restitution = maxOf(matA.combineRestitution(matB), fixtureA.restitution * fixtureB.restitution)
        if (restitution < 0f) restitution = 0f
        if (restitution > 1f) restitution = 1f
    }

    fun matches(other: Contact): Boolean =
        (fixtureA.id == other.fixtureA.id && fixtureB.id == other.fixtureB.id) ||
            (fixtureA.id == other.fixtureB.id && fixtureB.id == other.fixtureA.id)
}

// ---------------------------------------------------------------------------
// Joints
// ---------------------------------------------------------------------------

abstract class Joint(
    val bodyA: Body,
    val bodyB: Body
) {
    var userData: Any? = null
    var collideConnected: Boolean = false
    var active: Boolean = true
    var islandFlag: Boolean = false
    abstract fun solveVelocity(dt: Float)
    abstract fun solvePosition(dt: Float)
}

class DistanceJoint(
    bodyA: Body, bodyB: Body,
    var localAnchorA: Vector2, var localAnchorB: Vector2,
    var length: Float,
    var frequencyHz: Float = 0f,
    var dampingRatio: Float = 0f
) : Joint(bodyA, bodyB) {
    private var gamma: Float = 0f
    private var bias: Float = 0f
    private var impulse: Float = 0f
    private val pa = Vector2()
    private val pb = Vector2()
    private val ra = Vector2()
    private val rb = Vector2()
    private val n = Vector2()
    private val va = Vector2()
    private val vb = Vector2()

    override fun solveVelocity(dt: Float) {
        bodyA.getWorldPoint(localAnchorA, pa)
        bodyB.getWorldPoint(localAnchorB, pb)
        ra.set(pa.x - bodyA.position.x, pa.y - bodyA.position.y)
        rb.set(pb.x - bodyB.position.x, pb.y - bodyB.position.y)
        n.set(pb.x - pa.x, pb.y - pa.y)
        val len = n.length()
        if (len < 1e-6f) return
        n.mul(1f / len)
        bodyA.getVelocityFromWorldPoint(pa, va)
        bodyB.getVelocityFromWorldPoint(pb, vb)
        val vn = (vb.x - va.x) * n.x + (vb.y - va.y) * n.y
        val mass = bodyA.invMass + bodyB.invMass
        if (mass <= 0f) return
        var lambda = -vn / mass
        if (frequencyHz > 0f) {
            val omega = MathUtils.TWO_PI * frequencyHz
            val k = mass * omega * omega
            val c = 2f * mass * dampingRatio * omega
            gamma = dt * (c + dt * k)
            if (gamma > 0f) {
                bias = (len - length) * dt * k * 0.2f
                lambda = -(vn + bias) / (mass + gamma)
            }
        }
        impulse += lambda
        val px = n.x * lambda
        val py = n.y * lambda
        bodyA.linearVelocity.x -= px * bodyA.invMass
        bodyA.linearVelocity.y -= py * bodyA.invMass
        bodyB.linearVelocity.x += px * bodyB.invMass
        bodyB.linearVelocity.y += py * bodyB.invMass
    }

    override fun solvePosition(dt: Float) {
        bodyA.getWorldPoint(localAnchorA, pa)
        bodyB.getWorldPoint(localAnchorB, pb)
        val dx = pb.x - pa.x
        val dy = pb.y - pa.y
        val len = sqrt(dx * dx + dy * dy)
        if (len < 1e-6f) return
        val error = len - length
        val mass = bodyA.invMass + bodyB.invMass
        if (mass <= 0f) return
        val c = error * 0.2f / mass
        bodyA.position.x += dx / len * c * bodyA.invMass
        bodyA.position.y += dy / len * c * bodyA.invMass
        bodyB.position.x -= dx / len * c * bodyB.invMass
        bodyB.position.y -= dy / len * c * bodyB.invMass
    }
}

class RevoluteJoint(
    bodyA: Body, bodyB: Body,
    var localAnchorA: Vector2, var localAnchorB: Vector2,
    var referenceAngle: Float = 0f,
    var enableLimit: Boolean = false,
    var lowerAngle: Float = 0f,
    var upperAngle: Float = 0f,
    var enableMotor: Boolean = false,
    var motorSpeed: Float = 0f,
    var maxMotorTorque: Float = 0f
) : Joint(bodyA, bodyB) {
    private val pa = Vector2()
    private val pb = Vector2()
    private val impulse = Vector2()
    private var angularImpulse: Float = 0f
    private val va = Vector2()
    private val vb = Vector2()
    private val ra = Vector2()
    private val rb = Vector2()

    override fun solveVelocity(dt: Float) {
        bodyA.getWorldPoint(localAnchorA, pa)
        bodyB.getWorldPoint(localAnchorB, pb)
        ra.set(pa.x - bodyA.position.x, pa.y - bodyA.position.y)
        rb.set(pb.x - bodyB.position.x, pb.y - bodyB.position.y)
        bodyA.getVelocityFromWorldPoint(pa, va)
        bodyB.getVelocityFromWorldPoint(pb, vb)
        val massX = bodyA.invMass + bodyB.invMass + bodyA.invInertia * ra.y * ra.y + bodyB.invInertia * rb.y * rb.y
        val massY = bodyA.invMass + bodyB.invMass + bodyA.invInertia * ra.x * ra.x + bodyB.invInertia * rb.x * rb.x
        val massM = bodyA.invInertia + bodyB.invInertia
        val vx = vb.x - va.x
        val vy = vb.y - va.y
        val lambdaX = -vx / massX
        val lambdaY = -vy / massY
        impulse.x += lambdaX
        impulse.y += lambdaY
        bodyA.linearVelocity.x -= lambdaX * bodyA.invMass
        bodyA.linearVelocity.y -= lambdaY * bodyA.invMass
        bodyB.linearVelocity.x += lambdaX * bodyB.invMass
        bodyB.linearVelocity.y += lambdaY * bodyB.invMass

        if (enableMotor && massM > 0f) {
            val dw = bodyB.angularVelocity - bodyA.angularVelocity - motorSpeed
            var li = -dw / massM
            val maxImpulse = maxMotorTorque * dt
            val old = angularImpulse
            angularImpulse = MathUtils.clamp(angularImpulse + li, -maxImpulse, maxImpulse)
            li = angularImpulse - old
            bodyA.angularVelocity -= li * bodyA.invInertia
            bodyB.angularVelocity += li * bodyB.invInertia
        }

        if (enableLimit && massM > 0f) {
            val angle = bodyB.angle - bodyA.angle - referenceAngle
            if (angle < lowerAngle) {
                val err = angle - lowerAngle
                val li = -err * 0.2f / massM
                bodyA.angularVelocity -= li * bodyA.invInertia
                bodyB.angularVelocity += li * bodyB.invInertia
            } else if (angle > upperAngle) {
                val err = angle - upperAngle
                val li = -err * 0.2f / massM
                bodyA.angularVelocity -= li * bodyA.invInertia
                bodyB.angularVelocity += li * bodyB.invInertia
            }
        }
    }

    override fun solvePosition(dt: Float) {
        bodyA.getWorldPoint(localAnchorA, pa)
        bodyB.getWorldPoint(localAnchorB, pb)
        val dx = pb.x - pa.x
        val dy = pb.y - pa.y
        val mass = bodyA.invMass + bodyB.invMass
        if (mass > 0f) {
            bodyA.position.x += dx * 0.2f * bodyA.invMass / mass
            bodyA.position.y += dy * 0.2f * bodyA.invMass / mass
            bodyB.position.x -= dx * 0.2f * bodyB.invMass / mass
            bodyB.position.y -= dy * 0.2f * bodyB.invMass / mass
        }
    }
}

class WeldJoint(
    bodyA: Body, bodyB: Body,
    var localAnchorA: Vector2, var localAnchorB: Vector2,
    var referenceAngle: Float = 0f,
    var frequencyHz: Float = 0f,
    var dampingRatio: Float = 0f
) : Joint(bodyA, bodyB) {
    private val pa = Vector2()
    private val pb = Vector2()
    private val ra = Vector2()
    private val rb = Vector2()

    override fun solveVelocity(dt: Float) {
        bodyA.getWorldPoint(localAnchorA, pa)
        bodyB.getWorldPoint(localAnchorB, pb)
        ra.set(pa.x - bodyA.position.x, pa.y - bodyA.position.y)
        rb.set(pb.x - bodyB.position.x, pb.y - bodyB.position.y)
        val massX = bodyA.invMass + bodyB.invMass + bodyA.invInertia * ra.y * ra.y + bodyB.invInertia * rb.y * rb.y
        val massY = bodyA.invMass + bodyB.invMass + bodyA.invInertia * ra.x * ra.x + bodyB.invInertia * rb.x * rb.x
        val va = bodyA.getVelocityFromWorldPoint(pa, Vector2())
        val vb = bodyB.getVelocityFromWorldPoint(pb, Vector2())
        val lambdaX = -(vb.x - va.x) / massX
        val lambdaY = -(vb.y - va.y) / massY
        bodyA.linearVelocity.x -= lambdaX * bodyA.invMass
        bodyA.linearVelocity.y -= lambdaY * bodyA.invMass
        bodyB.linearVelocity.x += lambdaX * bodyB.invMass
        bodyB.linearVelocity.y += lambdaY * bodyB.invMass
        val massM = bodyA.invInertia + bodyB.invInertia
        if (massM > 0f) {
            val err = bodyB.angle - bodyA.angle - referenceAngle
            val li = -err * 0.2f / massM
            bodyA.angularVelocity -= li * bodyA.invInertia
            bodyB.angularVelocity += li * bodyB.invInertia
        }
    }

    override fun solvePosition(dt: Float) {
        bodyA.getWorldPoint(localAnchorA, pa)
        bodyB.getWorldPoint(localAnchorB, pb)
        val dx = pb.x - pa.x
        val dy = pb.y - pa.y
        val mass = bodyA.invMass + bodyB.invMass
        if (mass > 0f) {
            bodyA.position.x += dx * 0.2f * bodyA.invMass / mass
            bodyA.position.y += dy * 0.2f * bodyA.invMass / mass
            bodyB.position.x -= dx * 0.2f * bodyB.invMass / mass
            bodyB.position.y -= dy * 0.2f * bodyB.invMass / mass
        }
    }
}

class MouseJoint(
    bodyA: Body, bodyB: Body,
    var target: Vector2,
    var maxForce: Float = 1000f,
    var frequencyHz: Float = 5f,
    var dampingRatio: Float = 0.7f
) : Joint(bodyA, bodyB) {
    private val pb = Vector2()
    private val va = Vector2()
    private val rb = Vector2()

    override fun solveVelocity(dt: Float) {
        bodyB.getWorldPoint(Vector2(0f, 0f), pb)
        rb.set(pb.x - bodyB.position.x, pb.y - bodyB.position.y)
        bodyB.getVelocityFromWorldPoint(pb, va)
        val dx = pb.x - target.x
        val dy = pb.y - target.y
        val omega = MathUtils.TWO_PI * frequencyHz
        val k = bodyB.mass * omega * omega
        val c = 2f * bodyB.mass * dampingRatio * omega
        var fx = -k * dx - c * va.x
        var fy = -k * dy - c * va.y
        val f = sqrt(fx * fx + fy * fy)
        if (f > maxForce) {
            fx *= maxForce / f
            fy *= maxForce / f
        }
        bodyB.linearVelocity.x += fx * bodyB.invMass * dt
        bodyB.linearVelocity.y += fy * bodyB.invMass * dt
    }

    override fun solvePosition(dt: Float) {}
}

// ---------------------------------------------------------------------------
// World
// ---------------------------------------------------------------------------

class PhysicsWorld(val def: WorldDef = WorldDef()) {
    val bodies = ArrayList<Body>(64)
    val joints = ArrayList<Joint>(32)
    val contacts = ArrayList<Contact>(128)
    private val contactMap = HashMap<Long, Contact>(128)
    private val listeners = ArrayList<PhysicsListener>(4)
    var time: Float = 0f
    var stepCount: Long = 0
    var broadphaseChecks: Int = 0
        private set
    var narrowphaseChecks: Int = 0
        private set
    var activeContacts: Int = 0
        private set

    private val tmpRay = Ray2()
    private val tmpHit = PhysicsRaycastHit()
    private val aabbQueryResults = ArrayList<Fixture>()

    init {
        listeners.add(object : PhysicsListener {})
    }

    fun addListener(listener: PhysicsListener) { listeners.add(listener) }
    fun removeListener(listener: PhysicsListener) { listeners.remove(listener) }

    fun createBody(bodyDef: BodyDef): Body {
        val body = Body(nextBodyId++, bodyDef)
        body.world = this
        bodies.add(body)
        if (body.type == BodyType.DYNAMIC) body.resetMassData()
        return body
    }

    fun destroyBody(body: Body) {
        for (f in body.fixtures.toList()) body.removeFixture(f)
        val toRemove = contacts.filter { it.bodyA === body || it.bodyB === body }
        for (c in toRemove) {
            emitEndContact(c)
            contacts.remove(c)
            contactMap.remove(c.key)
        }
        bodies.remove(body)
    }

    fun createJoint(joint: Joint): Joint {
        joints.add(joint)
        return joint
    }

    fun destroyJoint(joint: Joint) { joints.remove(joint) }

    fun step(dt: Float) {
        if (dt <= 0f) return
        stepCount++
        time += dt

        // 1. Broad + narrow phase.
        val newContacts = ArrayList<Contact>(128)
        broadphaseChecks = 0
        narrowphaseChecks = 0
        val oldMap = HashMap(contactMap)
        contactMap.clear()

        for (i in bodies.indices) {
            val a = bodies[i]
            if (!a.active) continue
            a.synchronizeFixtures()
            for (j in i + 1 until bodies.size) {
                val b = bodies[j]
                if (!b.active) continue
                if (!a.shouldCollide(b)) continue
                broadphaseChecks++
                if (!aabbOverlapBodies(a, b)) continue
                narrowphaseChecks++
                for (fa in a.fixtures) {
                    for (fb in b.fixtures) {
                        if (!fa.aabb.overlaps(fb.aabb)) continue
                        if (!filterPasses(fa, fb)) continue
                        val key = contactKey(fa, fb)
                        val existing = oldMap[key]
                        var contact = existing
                        if (contact == null) {
                            contact = Contact(a, b, fa, fb)
                            contact.update()
                        }
                        val manifold = collideFixtures(contact)
                        if (manifold == null) {
                            if (existing != null && existing.touching) emitEndContact(existing)
                            continue
                        }
                        contact.manifold.normal.set(manifold.normal)
                        contact.manifold.pointCount = manifold.pointCount
                        for (p in 0 until manifold.pointCount) {
                            contact.manifold.points[p].position.set(manifold.points[p].position)
                            contact.manifold.points[p].normal.set(manifold.points[p].normal)
                            contact.manifold.points[p].separation = manifold.points[p].separation
                            contact.manifold.points[p].id = manifold.points[p].id
                        }
                        contact.key = key
                        if (contactMap[key] == null) {
                            contactMap[key] = contact
                            newContacts.add(contact)
                            if (!contact.touching) emitBeginContact(contact)
                            contact.touching = true
                        } else {
                            newContacts.add(contact)
                        }
                    }
                }
            }
        }

        // Remove stale contacts.
        val stale = contacts.filter { it !in contactMap.values }
        for (c in stale) {
            if (c.touching) emitEndContact(c)
        }
        contacts.clear()
        contacts.addAll(newContacts)
        activeContacts = contacts.count { it.touching && !it.sensor }

        // Warm starting.
        if (def.warmStarting) {
            for (c in contacts) {
                if (!c.touching || c.sensor) continue
                warmStart(c)
            }
        }

        // 2. Integrate forces.
        for (body in bodies) {
            if (body.type != BodyType.DYNAMIC || !body.awake) continue
            body.linearVelocity.x += (def.gravity.x * body.gravityScale + body.force.x * body.invMass) * dt
            body.linearVelocity.y += (def.gravity.y * body.gravityScale + body.force.y * body.invMass) * dt
            body.angularVelocity += body.torque * body.invInertia * dt
            // damping
            val ld = 1f / (1f + dt * body.linearDamping)
            val ad = 1f / (1f + dt * body.angularDamping)
            body.linearVelocity.x *= ld
            body.linearVelocity.y *= ld
            body.angularVelocity *= ad
            clampVelocity(body)
        }

        // 3. Velocity solve (contacts + joints). Restitution bias is captured
        // once per step from the pre-solve approach velocity so later
        // iterations do not erode the bounce.
        for (c in contacts) {
            if (c.sensor) continue
            val n = c.manifold.normal
            val p = c.manifold.points.getOrNull(0) ?: continue
            val a = c.bodyA
            val b = c.bodyB
            val rax = p.position.x - a.position.x
            val ray = p.position.y - a.position.y
            val rbx = p.position.x - b.position.x
            val rby = p.position.y - b.position.y
            val vax = a.linearVelocity.x - a.angularVelocity * ray
            val vay = a.linearVelocity.y + a.angularVelocity * rax
            val vbx = b.linearVelocity.x - b.angularVelocity * rby
            val vby = b.linearVelocity.y + b.angularVelocity * rbx
            val vn0 = (vbx - vax) * n.x + (vby - vay) * n.y
            c.restitutionBias = if (vn0 < -def.restitutionThreshold()) -c.restitution * vn0 else 0f
        }
        repeat(def.velocityIterations) {
            for (c in contacts) solveContactVelocity(c, dt)
            for (j in joints) if (j.active) j.solveVelocity(dt)
        }

        // 4. Integrate positions.
        for (body in bodies) {
            if (body.type == BodyType.STATIC || !body.awake) continue
            body.position.x += body.linearVelocity.x * dt
            body.position.y += body.linearVelocity.y * dt
            body.angle += body.angularVelocity * dt
            body.force.setZero()
            body.torque = 0f
        }

        // 5. Position solve.
        repeat(def.positionIterations) {
            for (c in contacts) solveContactPosition(c, dt)
            for (j in joints) if (j.active) j.solvePosition(dt)
        }

        // 6. Refresh AABBs.
        for (body in bodies) body.synchronizeFixtures()

        // 7. Sleeping bookkeeping (simple threshold).
        if (def.allowSleep) updateSleep(dt)
    }

    private fun updateSleep(dt: Float) {
        for (body in bodies) {
            if (body.type != BodyType.DYNAMIC || !body.allowSleep) continue
            val speedSq = body.linearVelocity.lengthSquared() + body.angularVelocity * body.angularVelocity
            if (speedSq < def.sleepThreshold * def.sleepThreshold) {
                body.sleepTime += dt
                if (body.sleepTime > def.timeToSleep) body.awake = false
            } else {
                body.sleepTime = 0f
                body.awake = true
            }
        }
    }

    private fun clampVelocity(body: Body) {
        val maxV = def.maxLinearVelocity
        if (body.linearVelocity.lengthSquared() > maxV * maxV) {
            body.linearVelocity.normalize()
            body.linearVelocity.mul(maxV)
        }
        val maxW = def.maxAngularVelocity
        body.angularVelocity = MathUtils.clamp(body.angularVelocity, -maxW, maxW)
    }

    private fun aabbOverlapBodies(a: Body, b: Body): Boolean {
        for (fa in a.fixtures) {
            for (fb in b.fixtures) {
                if (fa.aabb.overlaps(fb.aabb)) return true
            }
        }
        return false
    }

    private fun filterPasses(fa: Fixture, fb: Fixture): Boolean {
        if (fa.groupIndex != 0 && fa.groupIndex == fb.groupIndex) {
            return fa.groupIndex > 0
        }
        return (fa.categoryBits and fb.maskBits) != 0 && (fb.categoryBits and fa.maskBits) != 0
    }

    private fun collideFixtures(contact: Contact): Manifold? {
        val fa = contact.fixtureA
        val fb = contact.fixtureB
        if (fa.shape.type == ShapeType.CIRCLE && fb.shape.type == ShapeType.CIRCLE) {
            return PhysicsMath.circleCircle(fa.body.position, fa.shape.radius, fb.body.position, fb.shape.radius)
        }
        if (fa.shape.type == ShapeType.CIRCLE && fb.shape.type == ShapeType.POLYGON) {
            return PhysicsMath.circlePolygon(fa.body.position, fa.shape.radius, fb.body.position, fb.body.angle, fb.shape)
        }
        if (fa.shape.type == ShapeType.POLYGON && fb.shape.type == ShapeType.CIRCLE) {
            val m = PhysicsMath.circlePolygon(fb.body.position, fb.shape.radius, fa.body.position, fa.body.angle, fa.shape)
            if (m != null) m.normal.mul(-1f)
            return m
        }
        return PhysicsMath.polygonPolygon(
            fa.body.position, fa.body.angle, fa.shape,
            fb.body.position, fb.body.angle, fb.shape
        )
    }

    private fun warmStart(c: Contact) {
        // Reuse accumulated impulses when the manifold feature ids persist.
        val n = c.manifold.normal
        for (i in 0 until c.manifold.pointCount) {
            val p = c.manifold.points[i]
            val had = (i == 0 && c.pointId0 == p.id) || (i == 1 && c.pointId1 == p.id)
            val ni = if (had) (if (i == 0) c.normalImpulse0 else c.normalImpulse1) else 0f
            val ti = if (had) (if (i == 0) c.tangentImpulse0 else c.tangentImpulse1) else 0f
            applyContactImpulse(c, p.position, n, ni, tangentOf(n), ti)
        }
        if (c.manifold.pointCount > 0) {
            c.pointId0 = c.manifold.points[0].id
            if (c.manifold.pointCount > 1) c.pointId1 = c.manifold.points[1].id
        }
    }

    private fun tangentOf(n: Vector2): Vector2 = Vector2(-n.y, n.x)

    private fun applyContactImpulse(c: Contact, point: Vector2, normal: Vector2, ni: Float, tangent: Vector2, ti: Float) {
        val a = c.bodyA
        val b = c.bodyB
        val px = normal.x * ni + tangent.x * ti
        val py = normal.y * ni + tangent.y * ti
        a.linearVelocity.x -= px * a.invMass
        a.linearVelocity.y -= py * a.invMass
        a.angularVelocity -= a.invInertia * ((point.x - a.position.x) * py - (point.y - a.position.y) * px)
        b.linearVelocity.x += px * b.invMass
        b.linearVelocity.y += py * b.invMass
        b.angularVelocity += b.invInertia * ((point.x - b.position.x) * py - (point.y - b.position.y) * px)
    }

    private fun solveContactVelocity(c: Contact, dt: Float) {
        if (c.sensor) return
        val a = c.bodyA
        val b = c.bodyB
        val n = c.manifold.normal
        val tangent = tangentOf(n)
        for (i in 0 until c.manifold.pointCount) {
            val p = c.manifold.points[i]
            val rax = p.position.x - a.position.x
            val ray = p.position.y - a.position.y
            val rbx = p.position.x - b.position.x
            val rby = p.position.y - b.position.y
            val vax = a.linearVelocity.x - a.angularVelocity * ray
            val vay = a.linearVelocity.y + a.angularVelocity * rax
            val vbx = b.linearVelocity.x - b.angularVelocity * rby
            val vby = b.linearVelocity.y + b.angularVelocity * rbx
            val vx = vbx - vax
            val vy = vby - vay
            val vn = vx * n.x + vy * n.y
            val kn = a.invMass + b.invMass +
                a.invInertia * rax * rax + b.invInertia * rbx * rbx
            // Note: using r^2 gives a conservative mass; proper cross terms used below.
            val crossA = rax * n.y - ray * n.x
            val crossB = rbx * n.y - rby * n.x
            val massN = a.invMass + b.invMass + a.invInertia * crossA * crossA + b.invInertia * crossB * crossB
            if (massN <= 0f) continue

            val bias = c.restitutionBias

            var lambdaN = -(vn - bias) / massN
            val oldN = if (i == 0) c.normalImpulse0 else c.normalImpulse1
            val newN = max(oldN + lambdaN, 0f)
            lambdaN = newN - oldN
            if (i == 0) c.normalImpulse0 = newN else c.normalImpulse1 = newN

            val crossTA = rax * tangent.y - ray * tangent.x
            val crossTB = rbx * tangent.y - rby * tangent.x
            val massT = a.invMass + b.invMass + a.invInertia * crossTA * crossTA + b.invInertia * crossTB * crossTB
            val vt = vx * tangent.x + vy * tangent.y
            var lambdaT = if (massT > 0f) -vt / massT else 0f
            val maxFriction = c.friction * newN
            val oldT = if (i == 0) c.tangentImpulse0 else c.tangentImpulse1
            val newT = MathUtils.clamp(oldT + lambdaT, -maxFriction, maxFriction)
            lambdaT = newT - oldT
            if (i == 0) c.tangentImpulse0 = newT else c.tangentImpulse1 = newT

            applyContactImpulse(c, p.position, n, lambdaN, tangent, lambdaT)
        }
    }

    private fun solveContactPosition(c: Contact, dt: Float) {
        if (c.sensor) return
        val a = c.bodyA
        val b = c.bodyB
        val n = c.manifold.normal
        val mass = a.invMass + b.invMass
        if (mass <= 0f) return
        for (i in 0 until c.manifold.pointCount) {
            val p = c.manifold.points[i]
            val sep = p.separation
            if (sep > -def.allowedPenetration) continue
            val error = -sep - def.allowedPenetration
            val cx = n.x * error * def.baumgarte
            val cy = n.y * error * def.baumgarte
            a.position.x -= cx * a.invMass / mass
            a.position.y -= cy * a.invMass / mass
            b.position.x += cx * b.invMass / mass
            b.position.y += cy * b.invMass / mass
        }
    }

    private fun emitBeginContact(c: Contact) {
        val type = if (c.sensor) ContactEvent.EventType.BEGIN_TRIGGER else ContactEvent.EventType.BEGIN_CONTACT
        dispatch(ContactEvent(type, c.bodyA, c.bodyB, c.fixtureA, c.fixtureB, c))
    }

    private fun emitEndContact(c: Contact) {
        c.touching = false
        val type = if (c.sensor) ContactEvent.EventType.END_TRIGGER else ContactEvent.EventType.END_CONTACT
        dispatch(ContactEvent(type, c.bodyA, c.bodyB, c.fixtureA, c.fixtureB, c))
    }

    private fun dispatch(event: ContactEvent) {
        // WorldDef.listener is the authoritative listener; `listeners` is the
        // multi-listener extension point. Avoid notifying the same instance twice.
        val defListener = def.contactListener
        if (defListener != null && listeners.none { it === defListener }) {
            try {
                defListener.onContact(event)
            } catch (t: Throwable) {
                Logger.e("PhysicsWorld", "Listener failed", t)
            }
        }
        for (l in listeners) {
            try {
                l.onContact(event)
            } catch (t: Throwable) {
                Logger.e("PhysicsWorld", "Listener failed", t)
            }
        }
    }

    // -----------------------------------------------------------------------
    // Queries
    // -----------------------------------------------------------------------

    /** Casts a ray; returns the closest hit or null. */
    fun raycast(ray: Ray2, maxDistance: Float = Float.MAX_VALUE): PhysicsRaycastHit? {
        var best: PhysicsRaycastHit? = null
        val hit = PhysicsRaycastHit()
        for (body in bodies) {
            if (!body.active) continue
            for (f in body.fixtures) {
                hit.hit = false
                if (f.raycast(ray, maxDistance, hit)) {
                    if (best == null || hit.fraction < best!!.fraction) {
                        val copy = PhysicsRaycastHit()
                        copy.hit = true
                        copy.body = hit.body
                        copy.fixture = hit.fixture
                        copy.point.set(hit.point)
                        copy.normal.set(hit.normal)
                        copy.fraction = hit.fraction
                        copy.userData = hit.userData
                        best = copy
                    }
                }
            }
        }
        return best
    }

    /** Ray from point A to point B. */
    fun raycastBetween(a: Vector2, b: Vector2): PhysicsRaycastHit? {
        val dir = Vector2(b.x - a.x, b.y - a.y)
        val dist = dir.length()
        if (dist < 1e-6f) return null
        dir.mul(1f / dist)
        return raycast(Ray2(a.clone(), dir), dist)
    }

    fun queryAABB(aabb: AABB): List<Fixture> {
        aabbQueryResults.clear()
        for (body in bodies) {
            if (!body.active) continue
            for (f in body.fixtures) {
                if (f.aabb.overlaps(aabb)) aabbQueryResults.add(f)
            }
        }
        return ArrayList(aabbQueryResults)
    }

    fun queryPoint(point: Vector2): List<Fixture> {
        val out = ArrayList<Fixture>()
        for (body in bodies) {
            if (!body.active) continue
            for (f in body.fixtures) {
                if (f.aabb.contains(point.x, point.y) && f.testPoint(point)) out.add(f)
            }
        }
        return out
    }

    fun queryShape(shape: Shape, position: Vector2, angle: Float): List<Fixture> {
        val aabb = AABB.of(shape, position, angle)
        return queryAABB(aabb).filter { PhysicsMath.collide(shape, position, angle, it.shape, it.body.position, it.body.angle) != null }
    }

    fun clear() {
        bodies.clear()
        joints.clear()
        contacts.clear()
        contactMap.clear()
        time = 0f
        stepCount = 0
    }

    fun stats(): String =
        "PhysicsWorld(bodies=${bodies.size}, joints=${joints.size}, contacts=$activeContacts, steps=$stepCount, broad=$broadphaseChecks, narrow=$narrowphaseChecks)"

    companion object {
        private var nextBodyId = 1L
        var nextFixtureId = 1L
            private set

        fun contactKey(a: Body, b: Body): Long {
            val lo = minOf(a.id, b.id)
            val hi = maxOf(a.id, b.id)
            return (lo shl 32) or hi
        }

        fun allocateFixtureId(): Long = nextFixtureId++

        fun contactKey(a: Fixture, b: Fixture): Long {
            val lo = minOf(a.id, b.id)
            val hi = maxOf(a.id, b.id)
            return (lo shl 32) or hi
        }
    }
}

private fun WorldDef.restitutionThreshold(): Float = 1f

/** Creates a static ground body. */
fun PhysicsWorld.addGround(width: Float = 1000f, y: Float = 0f): Body {
    val body = createBody(BodyDef().apply { type = BodyType.STATIC; position.set(0f, y) })
    body.createFixture(FixtureDef().apply {
        shape = Shape.box(width * 0.5f, 10f)
        friction = 0.8f
        restitution = 0.05f
    })
    return body
}

/** Creates a dynamic box body. */
fun PhysicsWorld.addBox(
    x: Float, y: Float, width: Float, height: Float,
    density: Float = 1f, friction: Float = 0.4f, restitution: Float = 0.1f
): Body {
    val body = createBody(BodyDef().apply {
        type = BodyType.DYNAMIC
        position.set(x, y)
    })
    body.createFixture(FixtureDef().apply {
        shape = Shape.rectangle(width, height)
        this.density = density
        this.friction = friction
        this.restitution = restitution
    })
    return body
}

/** Creates a dynamic circle body. */
fun PhysicsWorld.addCircle(
    x: Float, y: Float, radius: Float,
    density: Float = 1f, friction: Float = 0.4f, restitution: Float = 0.2f
): Body {
    val body = createBody(BodyDef().apply {
        type = BodyType.DYNAMIC
        position.set(x, y)
    })
    body.createFixture(FixtureDef().apply {
        shape = Shape.circle(radius)
        this.density = density
        this.friction = friction
        this.restitution = restitution
    })
    return body
}
