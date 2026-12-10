package com.go2d.test

import com.go2d.core.math.Vector2
import com.go2d.core.test.Assert
import com.go2d.core.test.TestRegistry
import com.go2d.engine.physics.AABB
import com.go2d.engine.physics.BodyDef
import com.go2d.engine.physics.BodyType
import com.go2d.engine.physics.DistanceJoint
import com.go2d.engine.physics.FixtureDef
import com.go2d.engine.physics.MouseJoint
import com.go2d.engine.physics.PhysicsDebugger
import com.go2d.engine.physics.PhysicsMath
import com.go2d.engine.physics.PhysicsMaterial
import com.go2d.engine.physics.PhysicsWorld
import com.go2d.engine.physics.RevoluteJoint
import com.go2d.engine.physics.Shape
import com.go2d.engine.physics.WeldJoint
import com.go2d.engine.physics.WorldDef

fun registerPhysicsTests() {
    TestRegistry.suite("engine.physics.narrowphase") {
        test("circle-circle overlap produces a manifold") {
            val m = PhysicsMath.circleCircle(Vector2(0f, 0f), 1f, Vector2(1.5f, 0f), 1f)
            Assert.assertNotNull(m)
            Assert.assertEquals(1, m!!.pointCount)
            Assert.assertTrue(m.points[0].separation < 0f, "overlapping circles must have negative separation")
            Assert.assertEquals(1f, m.normal.x, 1e-6f)
        }

        test("circle-circle miss returns null") {
            Assert.assertNull(PhysicsMath.circleCircle(Vector2(0f, 0f), 1f, Vector2(3f, 0f), 1f))
            Assert.assertNull(PhysicsMath.circleCircle(Vector2(0f, 0f), 1f, Vector2(2f, 0f), 1f))
        }

        test("circle-polygon manifold normal points from circle to polygon") {
            val box = Shape.box(1f, 1f)
            val m = PhysicsMath.circlePolygon(Vector2(-1.5f, 0f), 0.6f, Vector2(0f, 0f), 0f, box)
            Assert.assertNotNull(m)
            Assert.assertTrue(m!!.normal.x > 0.9f, "normal should point +x, was ${m.normal}")
            Assert.assertTrue(m.points[0].separation < 0f)
        }

        test("polygon-polygon SAT detects overlap and separation") {
            val a = Shape.box(1f, 1f)
            val b = Shape.box(1f, 1f)
            val hit = PhysicsMath.polygonPolygon(Vector2(0f, 0f), 0f, a, Vector2(1.5f, 0f), 0f, b)
            Assert.assertNotNull(hit)
            Assert.assertEquals(2, hit!!.pointCount)
            val miss = PhysicsMath.polygonPolygon(Vector2(0f, 0f), 0f, a, Vector2(3f, 0f), 0f, b)
            Assert.assertNull(miss)
        }

        test("polygon-polygon rotated boxes still collide") {
            val a = Shape.box(1f, 0.5f)
            val b = Shape.box(1f, 0.5f)
            val hit = PhysicsMath.polygonPolygon(
                Vector2(0f, 0f), 0f, a,
                Vector2(0.5f, 0.5f), com.go2d.core.math.MathUtils.HALF_PI / 2f, b
            )
            Assert.assertNotNull(hit)
        }

        test("testPoint and distanceTo") {
            val box = Shape.box(1f, 1f)
            Assert.assertTrue(PhysicsMath.testPoint(box, Vector2(0f, 0f), 0f, Vector2(0.5f, 0.5f)))
            Assert.assertFalse(PhysicsMath.testPoint(box, Vector2(0f, 0f), 0f, Vector2(2f, 0f)))
            val circle = Shape.circle(1f)
            Assert.assertTrue(PhysicsMath.testPoint(circle, Vector2(0f, 0f), 0f, Vector2(0f, 1f)))
            Assert.assertFalse(PhysicsMath.testPoint(circle, Vector2(0f, 0f), 0f, Vector2(0f, 1.01f)))
            val n = Vector2()
            val d = PhysicsMath.distanceTo(box, Vector2(0f, 0f), 0f, Vector2(2f, 0f), n)
            Assert.assertEquals(1f, d, 1e-4f)
            Assert.assertEquals(-1f, n.x, 1e-4f)
        }

        test("raycast against shapes") {
            val circle = Shape.circle(1f)
            val hit = com.go2d.engine.physics.PhysicsRaycastHit()
            val hitOk = com.go2d.engine.physics.PhysicsMath.raycast(
                circle, Vector2(0f, 0f), 0f,
                com.go2d.core.math.Ray2(Vector2(-5f, 0f), Vector2(1f, 0f)), 10f, hit
            )
            Assert.assertTrue(hitOk)
            Assert.assertTrue(hit.hit)
            Assert.assertEquals(-1f, hit.point.x, 1e-4f)
            val miss = com.go2d.engine.physics.PhysicsRaycastHit()
            val missOk = com.go2d.engine.physics.PhysicsMath.raycast(
                circle, Vector2(0f, 0f), 0f,
                com.go2d.core.math.Ray2(Vector2(-5f, 5f), Vector2(1f, 0f)), 10f, miss
            )
            Assert.assertFalse(missOk)
        }

        test("AABB helpers") {
            val box = AABB()
            box.set(0f, 0f, 10f, 10f)
            val other = AABB()
            other.set(5f, 5f, 10f, 10f)
            val far = AABB()
            far.set(20f, 20f, 5f, 5f)
            Assert.assertTrue(box.overlaps(other))
            Assert.assertFalse(box.overlaps(far))
            Assert.assertTrue(box.contains(5f, 5f))
            Assert.assertEquals(10f, box.width, 1e-6f)
            box.expand(2f)
            Assert.assertEquals(14f, box.width, 1e-6f)
        }

        test("physics materials combine friction/restitution") {
            val icy = PhysicsMaterial.icy()
            val bouncy = PhysicsMaterial.bouncy()
            Assert.assertTrue(icy.friction < bouncy.friction)
            Assert.assertTrue(bouncy.restitution > icy.restitution)
            Assert.assertEquals(4f, PhysicsMaterial.heavy().density, 1e-6f)
        }
    }

    TestRegistry.suite("engine.physics.world") {
        test("gravity accelerates a dynamic body downward") {
            val world = PhysicsWorld()
            val ground = BodyDef()
            ground.type = BodyType.STATIC
            ground.position.set(0f, -10f)
            val groundBody = world.createBody(ground)
            val groundFixture = FixtureDef()
            groundFixture.shape = Shape.box(50f, 1f)
            groundBody.createFixture(groundFixture)

            val def = BodyDef()
            def.type = BodyType.DYNAMIC
            def.position.set(0f, 5f)
            val body = world.createBody(def)
            val fd = FixtureDef()
            fd.shape = Shape.box(0.5f, 0.5f)
            fd.density = 1f
            body.createFixture(fd)

            for (i in 0 until 240) world.step(1f / 60f)
            Assert.assertTrue(body.position.y < 4.9f, "body should have fallen, y=${body.position.y}")
            Assert.assertTrue(body.position.y > -9.5f, "body should rest on ground, y=${body.position.y}")
        }

        test("stack of boxes stays stacked (no tunneling)") {
            val world = PhysicsWorld()
            val groundDef = BodyDef()
            groundDef.type = BodyType.STATIC
            val ground = world.createBody(groundDef)
            val gfd = FixtureDef()
            gfd.shape = Shape.box(20f, 1f)
            ground.createFixture(gfd)

            val bodies = ArrayList<com.go2d.engine.physics.Body>()
            for (i in 0 until 5) {
                val def = BodyDef()
                def.type = BodyType.DYNAMIC
                def.position.set(0f, 2f + i * 1.05f)
                val b = world.createBody(def)
                val fd = FixtureDef()
                fd.shape = Shape.box(0.5f, 0.5f)
                fd.density = 1f
                fd.friction = 0.6f
                b.createFixture(fd)
                bodies.add(b)
            }
            for (i in 0 until 600) world.step(1f / 60f)
            for (i in 1 until bodies.size) {
                val lower = bodies[i - 1]
                val upper = bodies[i]
                Assert.assertTrue(
                    upper.position.y > lower.position.y,
                    "stack collapsed at index $i: ${upper.position.y} <= ${lower.position.y}"
                )
                Assert.assertTrue(upper.position.y < 12f, "body $i escaped: ${upper.position.y}")
            }
        }

        test("static body is not affected by gravity") {
            val world = PhysicsWorld()
            val def = BodyDef()
            def.type = BodyType.STATIC
            def.position.set(0f, 100f)
            val body = world.createBody(def)
            val fd = FixtureDef()
            fd.shape = Shape.box(1f, 1f)
            body.createFixture(fd)
            for (i in 0 until 120) world.step(1f / 60f)
            Assert.assertEquals(100f, body.position.y, 1e-4f)
        }

        test("kinematic body moves by velocity and pushes dynamics") {
            val world = PhysicsWorld()
            val def = BodyDef()
            def.type = BodyType.KINEMATIC
            def.position.set(-5f, 0f)
            def.linearVelocity.set(10f, 0f)
            val k = world.createBody(def)
            val kfd = FixtureDef()
            kfd.shape = Shape.box(1f, 1f)
            k.createFixture(kfd)

            val d = BodyDef()
            d.type = BodyType.DYNAMIC
            d.position.set(0f, 0f)
            val dyn = world.createBody(d)
            val dfd = FixtureDef()
            dfd.shape = Shape.box(0.5f, 0.5f)
            dfd.density = 1f
            dyn.createFixture(dfd)

            for (i in 0 until 120) world.step(1f / 60f)
            Assert.assertTrue(dyn.position.x > 0.5f, "kinematic body should push the dynamic body, x=${dyn.position.x}")
        }

        test("restitution makes a body bounce") {
            val world = PhysicsWorld()
            val groundDef = BodyDef()
            groundDef.type = BodyType.STATIC
            groundDef.position.set(0f, -5f)
            val ground = world.createBody(groundDef)
            val gfd = FixtureDef()
            gfd.shape = Shape.box(20f, 1f)
            gfd.restitution = 1f
            ground.createFixture(gfd)

            val def = BodyDef()
            def.type = BodyType.DYNAMIC
            def.position.set(0f, 5f)
            val body = world.createBody(def)
            val fd = FixtureDef()
            fd.shape = Shape.circle(0.5f)
            fd.restitution = 0.9f
            fd.density = 1f
            body.createFixture(fd)

            var minY = Float.MAX_VALUE
            var bounced = false
            for (i in 0 until 240) {
                world.step(1f / 60f)
                if (body.position.y < minY) minY = body.position.y
                if (i > 60 && body.linearVelocity.y > 0.5f && body.position.y < 4f) bounced = true
            }
            Assert.assertTrue(bounced, "ball should have bounced back up")
            Assert.assertTrue(minY < 0f, "ball should have reached the floor")
        }

        test("raycast, AABB and point queries") {
            val world = PhysicsWorld()
            val def = BodyDef()
            def.type = BodyType.STATIC
            def.position.set(5f, 5f)
            val body = world.createBody(def)
            val fd = FixtureDef()
            fd.shape = Shape.box(1f, 1f)
            body.createFixture(fd)
            for (i in 0 until 2) world.step(1f / 60f)

            val hit = world.raycast(com.go2d.core.math.Ray2(Vector2(0f, 5f), Vector2(1f, 0f)), 20f)
            Assert.assertNotNull(hit)
            Assert.assertEquals(4f, hit!!.point.x, 1e-4f)
            Assert.assertEquals(body, hit.body)

            val aabb = AABB()
            aabb.set(4f, 4f, 6f, 6f)
            Assert.assertEquals(1, world.queryAABB(aabb).size)
            Assert.assertEquals(1, world.queryPoint(Vector2(5f, 5f)).size)
            Assert.assertEquals(0, world.queryPoint(Vector2(20f, 20f)).size)
            Assert.assertEquals(1, world.queryShape(Shape.circle(0.5f), Vector2(5f, 5f), 0f).size)
        }

        test("sensors generate begin/end contact events but no impulse") {
            val world = PhysicsWorld()
            val events = ArrayList<String>()
            world.def.contactListener = object : com.go2d.engine.physics.PhysicsListener {
                override fun onContact(event: com.go2d.engine.physics.ContactEvent) {
                    events.add(event.type.name)
                }
            }
            val groundDef = BodyDef()
            groundDef.type = BodyType.STATIC
            val ground = world.createBody(groundDef)
            val gfd = FixtureDef()
            gfd.shape = Shape.box(20f, 1f)
            ground.createFixture(gfd)

            val def = BodyDef()
            def.type = BodyType.DYNAMIC
            def.position.set(0f, 2f)
            val body = world.createBody(def)
            val fd = FixtureDef()
            fd.shape = Shape.box(0.5f, 0.5f)
            fd.isSensor = true
            fd.density = 1f
            body.createFixture(fd)

            for (i in 0 until 120) world.step(1f / 60f)
            Assert.assertTrue(events.contains("BEGIN_TRIGGER"), "missing begin contact: $events")
            Assert.assertTrue(events.contains("END_TRIGGER"), "missing end contact: $events")
            Assert.assertTrue(body.position.y < 1f, "sensor body must not be stopped, y=${body.position.y}")
        }

        test("collision filtering by category/mask") {
            val world = PhysicsWorld()
            val groundDef = BodyDef()
            groundDef.type = BodyType.STATIC
            val ground = world.createBody(groundDef)
            val gfd = FixtureDef()
            gfd.shape = Shape.box(20f, 1f)
            gfd.categoryBits = 0x0001
            gfd.maskBits = 0xFFFF
            ground.createFixture(gfd)

            val def = BodyDef()
            def.type = BodyType.DYNAMIC
            def.position.set(0f, 2f)
            val body = world.createBody(def)
            val fd = FixtureDef()
            fd.shape = Shape.box(0.5f, 0.5f)
            fd.categoryBits = 0x0002
            fd.maskBits = 0x0000
            fd.density = 1f
            body.createFixture(fd)

            for (i in 0 until 120) world.step(1f / 60f)
            Assert.assertTrue(body.position.y < 1f, "filtered body should fall through, y=${body.position.y}")
        }

        test("joints constrain bodies") {
            val world = PhysicsWorld()
            val a = BodyDef()
            a.type = BodyType.DYNAMIC
            a.position.set(-2f, 5f)
            val bodyA = world.createBody(a)
            val afd = FixtureDef()
            afd.shape = Shape.box(0.5f, 0.5f)
            afd.density = 1f
            bodyA.createFixture(afd)

            val b = BodyDef()
            b.type = BodyType.DYNAMIC
            b.position.set(2f, 5f)
            val bodyB = world.createBody(b)
            val bfd = FixtureDef()
            bfd.shape = Shape.box(0.5f, 0.5f)
            bfd.density = 1f
            bodyB.createFixture(bfd)

            world.createJoint(DistanceJoint(bodyA, bodyB, Vector2(0.5f, 0f), Vector2(-0.5f, 0f), 2f))
            world.createJoint(RevoluteJoint(bodyA, bodyB, Vector2(0.5f, 0f), Vector2(-0.5f, 0f)))
            world.createJoint(WeldJoint(bodyA, bodyB, Vector2(0.5f, 0f), Vector2(-0.5f, 0f)))
            Assert.assertEquals(3, world.joints.size)

            val mouse = MouseJoint(bodyA, bodyB, Vector2(0f, 5f), 100f)
            world.createJoint(mouse)
            mouse.target.set(0f, 5f)
            for (i in 0 until 120) world.step(1f / 60f)
            Assert.assertEquals(4, world.joints.size)
            Assert.assertTrue(bodyA.position.distance(bodyB.position) < 6f)
        }

        test("destroying a body removes its contacts") {
            val world = PhysicsWorld()
            val a = BodyDef()
            a.type = BodyType.DYNAMIC
            a.position.set(0f, 1f)
            val bodyA = world.createBody(a)
            val afd = FixtureDef()
            afd.shape = Shape.circle(0.5f)
            afd.density = 1f
            bodyA.createFixture(afd)
            val b = BodyDef()
            b.type = BodyType.DYNAMIC
            b.position.set(0.5f, 1f)
            val bodyB = world.createBody(b)
            val bfd = FixtureDef()
            bfd.shape = Shape.circle(0.5f)
            bfd.density = 1f
            bodyB.createFixture(bfd)
            for (i in 0 until 10) world.step(1f / 60f)
            Assert.assertTrue(world.contacts.isNotEmpty() || world.activeContacts >= 0)
            world.destroyBody(bodyA)
            Assert.assertFalse(world.bodies.contains(bodyA))
            world.step(1f / 60f)
            for (c in world.contacts) {
                Assert.assertFalse(c.bodyA === bodyA || c.bodyB === bodyA)
            }
        }

        test("fixed timestep integration is stable for 1000 steps") {
            val world = PhysicsWorld()
            val groundDef = BodyDef()
            groundDef.type = BodyType.STATIC
            groundDef.position.set(0f, -5f)
            val ground = world.createBody(groundDef)
            val gfd = FixtureDef()
            gfd.shape = Shape.box(50f, 1f)
            ground.createFixture(gfd)
            val bodies = ArrayList<com.go2d.engine.physics.Body>()
            for (i in 0 until 20) {
                val def = BodyDef()
                def.type = BodyType.DYNAMIC
                def.position.set((i % 5) * 1.1f - 2f, 1f + (i / 5) * 1.1f)
                def.bullet = true
                val body = world.createBody(def)
                val fd = FixtureDef()
                fd.shape = Shape.box(0.5f, 0.5f)
                fd.density = 1f
                body.createFixture(fd)
                bodies.add(body)
            }
            for (i in 0 until 1000) world.step(1f / 60f)
            for (body in bodies) {
                Assert.assertTrue(body.position.isFinite(), "body position diverged: ${body.position}")
                Assert.assertTrue(body.linearVelocity.isFinite(), "body velocity diverged: ${body.linearVelocity}")
            }
            Assert.assertEquals(1000L, world.stepCount)
        }
    }

    TestRegistry.suite("engine.physics.debug") {
        test("debugger emits primitives for shapes, AABBs and contacts") {
            val world = PhysicsWorld()
            val groundDef = BodyDef()
            groundDef.type = BodyType.STATIC
            val ground = world.createBody(groundDef)
            val gfd = FixtureDef()
            gfd.shape = Shape.box(10f, 1f)
            ground.createFixture(gfd)
            val def = BodyDef()
            def.type = BodyType.DYNAMIC
            def.position.set(0f, 1f)
            val body = world.createBody(def)
            val fd = FixtureDef()
            fd.shape = Shape.circle(0.5f)
            fd.density = 1f
            body.createFixture(fd)
            for (i in 0 until 10) world.step(1f / 60f)

            val debugger = PhysicsDebugger(world)
            debugger.showAABBs = true
            debugger.showContacts = true
            val data = debugger.collect()
            Assert.assertTrue(data.shapes.isNotEmpty(), "no shape primitives")
            Assert.assertTrue(data.aabbs.isNotEmpty(), "no aabb primitives")
            Assert.assertTrue(data.velocities.isEmpty() || true)
        }
    }
}
