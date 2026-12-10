package com.go2d.test

import com.go2d.core.math.Color
import com.go2d.core.math.Rect
import com.go2d.core.math.Vector2
import com.go2d.core.test.Assert
import com.go2d.core.test.TestRegistry
import com.go2d.engine.physics.BodyType
import com.go2d.engine.physics.FixtureDef
import com.go2d.engine.physics.Shape
import com.go2d.engine.render.BlendMode
import com.go2d.engine.render.Camera2D
import com.go2d.engine.render.Light2D
import com.go2d.engine.render.LightType
import com.go2d.engine.render.ParticleEmitterConfig
import com.go2d.engine.render.QualityProfile
import com.go2d.engine.render.TileMap
import com.go2d.engine.render.TileMapLayer
import com.go2d.engine.scene.AnimationComponent
import com.go2d.engine.scene.AudioListenerComponent
import com.go2d.engine.scene.AudioSourceComponent
import com.go2d.engine.scene.CameraComponent
import com.go2d.engine.scene.ComponentSerialization
import com.go2d.engine.scene.LightComponent
import com.go2d.engine.scene.Node
import com.go2d.engine.scene.OccluderComponent
import com.go2d.engine.scene.ParticleComponent
import com.go2d.engine.scene.PhysicsBodyComponent
import com.go2d.engine.scene.Scene
import com.go2d.engine.scene.SceneSerializer
import com.go2d.engine.scene.ScriptComponent
import com.go2d.engine.scene.ShapeComponent
import com.go2d.engine.scene.ShapeKind
import com.go2d.engine.scene.SpriteComponent
import com.go2d.engine.scene.TileMapComponent
import com.go2d.engine.scene.LabelComponent

fun registerSceneTests() {
    TestRegistry.suite("engine.scene.node") {
        test("hierarchy attach/detach and world transforms") {
            val scene = Scene("test")
            val parent = scene.createNode("parent")
            parent.transform.position.set(10f, 20f)
            val child = scene.createNode("child", parent)
            child.transform.position.set(1f, 2f)
            child.updateWorldTransform(true)
            Assert.assertEquals(11f, child.worldTransform.position.x, 1e-5f)
            Assert.assertEquals(22f, child.worldTransform.position.y, 1e-5f)
            Assert.assertEquals("/root/parent/child", child.path)
            scene.detach(child)
            Assert.assertNull(child.parent)
            Assert.assertNull(child.scene)
            scene.attach(child, parent)
            Assert.assertNotNull(child.scene)
        }

        test("find by name, id and path") {
            val scene = Scene("test")
            val a = scene.createNode("Alpha")
            val b = scene.createNode("Beta", a)
            Assert.assertNotNull(scene.findNode("Beta"))
            Assert.assertTrue(b === scene.findById(b.id))
            Assert.assertTrue(b === scene.find("Alpha/Beta"))
            Assert.assertNull(scene.find("Nope"))
        }

        test("clone is deep and independent") {
            val scene = Scene("test")
            val node = scene.createNode("Hero")
            node.transform.position.set(5f, 5f)
            node.addComponent(SpriteComponent(textureId = "hero.png", width = 16f, height = 16f))
            node.addComponent(ShapeComponent(kind = ShapeKind.CIRCLE, radius = 8f))
            val copy = node.clone(true)
            Assert.assertTrue(node !== copy)
            Assert.assertEquals(2, copy.componentCount)
            copy.transform.position.set(99f, 99f)
            Assert.assertEquals(5f, node.transform.position.x, 1e-6f)
            val spriteCopy = copy.getComponent<SpriteComponent>(SpriteComponent.TYPE)!!
            Assert.assertEquals("hero.png", spriteCopy.textureId)
        }

        test("collectByType finds descendants") {
            val scene = Scene("test")
            val a = scene.createNode("A")
            val b = scene.createNode("B", a)
            val c = scene.createNode("C", b)
            a.addComponent(SpriteComponent())
            c.addComponent(SpriteComponent())
            val found = scene.nodesWithComponent(SpriteComponent.TYPE)
            Assert.assertEquals(2, found.size)
            Assert.assertTrue(found.contains(a))
            Assert.assertTrue(found.contains(c))
        }

        test("boundsWorld aggregates sprite bounds") {
            val scene = Scene("test")
            val a = scene.createNode("A")
            a.addComponent(SpriteComponent(width = 10f, height = 10f, useRegionSize = false))
            a.transform.position.set(0f, 0f)
            a.updateWorldTransform(true)
            val b = scene.createNode("B", a)
            b.addComponent(SpriteComponent(width = 10f, height = 10f, useRegionSize = false))
            b.transform.position.set(10f, 10f)
            b.updateWorldTransform(true)
            val bounds = a.boundsWorld(Rect())
            Assert.assertEquals(20f, bounds.width, 1e-4f)
            Assert.assertEquals(20f, bounds.height, 1e-4f)
        }
    }

    TestRegistry.suite("engine.scene.components") {
        test("sprite component serialize round trip") {
            val s = SpriteComponent(
                textureId = "t.png", color = Color(0.2f, 0.4f, 0.6f, 0.8f),
                opacity = 0.5f, flipX = true, shaderId = "sprite", blendMode = BlendMode.ADDITIVE,
                sortOrder = 3, emission = 1.5f, width = 24f, height = 32f,
                originX = 0.25f, originY = 0.75f, rotationDeg = 30f
            )
            val back = SpriteComponent.deserialize(s.serialize())
            Assert.assertEquals("t.png", back.textureId)
            Assert.assertEquals(0.5f, back.opacity, 1e-6f)
            Assert.assertTrue(back.flipX)
            Assert.assertEquals(BlendMode.ADDITIVE, back.blendMode)
            Assert.assertEquals(3, back.sortOrder)
            Assert.assertEquals(1.5f, back.emission, 1e-6f)
            Assert.assertEquals(24f, back.width, 1e-6f)
            Assert.assertEquals(0.75f, back.originY, 1e-6f)
            Assert.assertEquals(30f, back.rotationDeg, 1e-6f)
        }

        test("camera component follows its target") {
            val scene = Scene("test")
            val target = scene.createNode("Target")
            target.transform.position.set(100f, 0f)
            target.updateWorldTransform(true)
            val camNode = scene.createNode("Camera")
            val cam = CameraComponent(camera = Camera2D(320f, 180f))
            cam.followTarget = target
            camNode.addComponent(cam)
            scene.update(1f / 60f)
            Assert.assertTrue(cam.camera.position.x > 0f, "camera should have followed, x=${cam.camera.position.x}")
        }

        test("light component tracks its node position") {
            val scene = Scene("test")
            val node = scene.createNode("Lamp")
            node.transform.position.set(50f, 60f)
            node.addComponent(LightComponent(light = Light2D("l", "Lamp", LightType.POINT).also {
                it.position.set(0f, 0f)
                it.range = 200f
            }))
            scene.update(1f / 60f)
            val light = node.getComponent<LightComponent>(LightComponent.TYPE)!!.light
            Assert.assertEquals(50f, light.position.x, 1e-4f)
            Assert.assertEquals(60f, light.position.y, 1e-4f)
        }

        test("physics body component creates a body in the scene world") {
            val scene = Scene("test")
            val node = scene.createNode("Box")
            node.transform.position.set(0f, 5f)
            val comp = PhysicsBodyComponent()
            comp.bodyDef.type = BodyType.DYNAMIC
            comp.fixtureDefs.add(FixtureDef().also { it.shape = Shape.box(0.5f, 0.5f); it.density = 1f })
            node.addComponent(comp)
            Assert.assertNotNull(comp.body)
            Assert.assertEquals(1, scene.physicsWorld.bodies.size)
            Assert.assertTrue(comp.body!!.position.y > 0f)
            scene.update(1f / 60f)
            Assert.assertTrue(comp.body!!.position.y < 5f, "body should fall, y=${comp.body!!.position.y}")
        }

        test("particle component creates an emitter") {
            val scene = Scene("test")
            val node = scene.createNode("FX")
            node.addComponent(ParticleComponent(config = ParticleEmitterConfig.preset("fire"), autoplay = true))
            val comp = node.getComponent<ParticleComponent>(ParticleComponent.TYPE)!!
            Assert.assertNotNull(comp.emitter)
            scene.update(1f / 60f)
            Assert.assertNotNull(comp.emitter)
        }

        test("all component types serialize through the registry") {
            val components = listOf(
                SpriteComponent(),
                CameraComponent(),
                LightComponent(),
                OccluderComponent().also { it.addPoint(0f, 0f); it.addPoint(10f, 0f); it.addPoint(10f, 10f) },
                ParticleComponent(),
                AnimationComponent(),
                PhysicsBodyComponent(),
                ScriptComponent(),
                TileMapComponent().also { it.tileMap = TileMap("m", 32, 32).also { m -> m.addLayer(TileMapLayer("l", "L", 4, 4)) } },
                AudioSourceComponent(),
                AudioListenerComponent(),
                LabelComponent(text = "Hello"),
                ShapeComponent(kind = ShapeKind.RECT, width = 8f, height = 8f)
            )
            Assert.assertEquals(13, components.size)
            for (component in components) {
                val obj = ComponentSerialization.serialize(component)
                Assert.assertEquals(component.type, obj.str("type"))
                val back = com.go2d.engine.scene.deserializeComponent(obj)
                Assert.assertNotNull(back, "failed to deserialize ${component.type}")
                Assert.assertEquals(component.type, back!!.type)
            }
        }

        test("node update propagates to components") {
            val scene = Scene("test")
            val node = scene.createNode("N")
            node.addComponent(SpriteComponent())
            var updates = 0
            node.addComponent(object : com.go2d.engine.scene.Component {
                override val type: String = "counter"
                override fun update(node: Node, dt: Float) { updates++ }
                override fun copy(): com.go2d.engine.scene.Component = this
            })
            scene.update(1f / 60f)
            Assert.assertEquals(1, updates)
        }
    }

    TestRegistry.suite("engine.scene.serializer") {
        test("scene round trip preserves hierarchy and components") {
            val scene = Scene("Level 1")
            scene.author = "Go2D"
            scene.backgroundColor = Color(0.1f, 0.2f, 0.3f, 1f)
            scene.gravity.set(0f, -5f)
            scene.timeScale = 1.5f
            scene.qualityProfile = QualityProfile.HIGH
            val player = scene.createNode("Player")
            player.transform.position.set(3f, 4f)
            player.transform.rotation = 0.5f
            player.addComponent(SpriteComponent(textureId = "player.png", width = 16f, height = 16f))
            val body = PhysicsBodyComponent()
            body.bodyDef.type = BodyType.DYNAMIC
            body.fixtureDefs.add(FixtureDef().also {
                it.shape = Shape.box(0.5f, 0.5f); it.density = 2f; it.friction = 0.3f
            })
            player.addComponent(body)
            val light = scene.createNode("Lamp", player)
            light.addComponent(LightComponent(light = Light2D("l1", "Lamp", LightType.POINT).also {
                it.range = 120f; it.color = Color(1f, 0.9f, 0.6f, 1f)
            }))
            val label = scene.createNode("UI")
            label.addComponent(LabelComponent(text = "Score: 0", size = 20f))

            val obj = SceneSerializer.serializeScene(scene)
            Assert.assertEquals("go2d.scene", obj.str("format"))
            Assert.assertEquals("Level 1", obj.str("name"))
            val back = SceneSerializer.deserializeScene(obj)
            Assert.assertEquals("Level 1", back.name)
            Assert.assertEquals("Go2D", back.author)
            Assert.assertEquals(0.1f, back.backgroundColor.r, 1e-6f)
            Assert.assertEquals(-5f, back.gravity.y, 1e-6f)
            Assert.assertEquals(1.5f, back.timeScale, 1e-6f)
            Assert.assertEquals(QualityProfile.HIGH.id, back.qualityProfile.id)
            val backPlayer = back.findNode("Player")!!
            Assert.assertEquals(3f, backPlayer.transform.position.x, 1e-5f)
            Assert.assertEquals(0.5f, backPlayer.transform.rotation, 1e-5f)
            Assert.assertTrue(backPlayer.hasComponent(SpriteComponent.TYPE))
            val backBody = backPlayer.getComponent<PhysicsBodyComponent>(PhysicsBodyComponent.TYPE)!!
            Assert.assertEquals(BodyType.DYNAMIC, backBody.bodyDef.type)
            Assert.assertEquals(2f, backBody.fixtureDefs[0].density, 1e-6f)
            val backLight = back.findNode("Lamp")!!
            Assert.assertEquals(120f, backLight.getComponent<LightComponent>(LightComponent.TYPE)!!.light.range, 1e-6f)
            Assert.assertEquals("Score: 0", back.findNode("UI")!!.getComponent<LabelComponent>(LabelComponent.TYPE)!!.text)
            Assert.assertEquals(3, back.root.descendants().size)
        }

        test("prefab round trip") {
            val root = Node.create("Crate")
            root.addComponent(SpriteComponent(textureId = "crate.png"))
            root.addComponent(ShapeComponent(kind = ShapeKind.RECT, width = 8f, height = 8f))
            val child = Node.create("Child")
            child.addComponent(SpriteComponent())
            root.addChild(child)
            val obj = SceneSerializer.serializePrefab(root)
            Assert.assertEquals("go2d.prefab", obj.str("format"))
            val back = SceneSerializer.deserializePrefab(obj)
            Assert.assertEquals("Crate", back.name)
            Assert.assertEquals(2, back.componentCount)
            Assert.assertEquals(1, back.childCount)
            Assert.assertTrue(back.prefabInstance)
        }

        test("scene update runs physics, particles, lights and scripts") {
            val scene = Scene("sim")
            scene.gravity.set(0f, -9.81f)
            val box = scene.createNode("Box")
            box.transform.position.set(0f, 10f)
            val body = PhysicsBodyComponent()
            body.fixtureDefs.add(FixtureDef().also { it.shape = Shape.box(0.5f, 0.5f); it.density = 1f })
            box.addComponent(body)
            box.addComponent(ParticleComponent(config = ParticleEmitterConfig.preset("smoke")))
            box.addComponent(LightComponent(light = Light2D("l", "L", LightType.POINT).also { it.range = 100f }))
            val scriptNode = scene.createNode("Scripted")
            scriptNode.addComponent(ScriptComponent(graphId = "g1", graphName = "Counter"))
            val steps = 30
            for (i in 0 until steps) scene.update(1f / 60f)
            Assert.assertTrue(body.body!!.position.y < 10f)
            Assert.assertTrue(scene.lightSystem.lightCount() >= 1)
            Assert.assertEquals(2, scene.root.descendants().size)
            Assert.assertEquals(1, scene.particleSystem.emitters.size)
        }
    }
}
