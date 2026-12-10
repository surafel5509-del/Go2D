package com.go2d.test

import com.go2d.core.math.Color
import com.go2d.core.math.MathUtils
import com.go2d.core.math.Rect
import com.go2d.core.math.Vector2
import com.go2d.core.test.Assert
import com.go2d.core.test.TestRegistry
import com.go2d.engine.render.BlendMode
import com.go2d.engine.render.Camera2D
import com.go2d.engine.render.Light2D
import com.go2d.engine.render.LightSystem
import com.go2d.engine.render.LightType
import com.go2d.engine.render.Material
import com.go2d.engine.render.Occluder2D
import com.go2d.engine.render.ParallaxBackground
import com.go2d.engine.render.ParallaxLayer
import com.go2d.engine.render.ParticleEmitter
import com.go2d.engine.render.ParticleEmitterConfig
import com.go2d.engine.render.ParticleSystem
import com.go2d.engine.render.PostEffect
import com.go2d.engine.render.PostPipeline
import com.go2d.engine.render.QualityProfile
import com.go2d.engine.render.ShaderLibrary
import com.go2d.engine.render.SpriteBatch
import com.go2d.engine.render.TextureAtlas
import com.go2d.engine.render.MaxRectsPacker
import com.go2d.engine.render.TextureRegion
import com.go2d.engine.render.TileMap
import com.go2d.engine.render.TileMapLayer
import com.go2d.engine.render.Viewport
import com.go2d.engine.render.ViewportMode
import com.go2d.engine.render.VisibilityCuller

fun registerRenderTests() {
    TestRegistry.suite("engine.render.viewport") {
        test("FIT preserves aspect ratio with letterbox offsets") {
            val layout = Viewport.compute(ViewportMode.FIT, 1600f, 900f, 1280f, 720f)
            Assert.assertEquals(1.25f, layout.scale, 1e-5f)
            Assert.assertEquals(0f, layout.offsetX, 1e-5f)
            Assert.assertEquals(0f, layout.offsetY, 1e-5f)
            Assert.assertEquals(1600f, layout.contentWidth, 1f)
            Assert.assertEquals(900f, layout.contentHeight, 1f)
        }

        test("FIT letterboxes on a taller-than-world screen") {
            val layout = Viewport.compute(ViewportMode.FIT, 800f, 1200f, 1280f, 720f)
            Assert.assertEquals(800f / 1280f, layout.scale, 1e-5f)
            Assert.assertEquals(0f, layout.offsetX, 1f)
            Assert.assertTrue(layout.offsetY > 0f, "expected vertical letterbox")
            Assert.assertEquals(800f, layout.contentWidth, 1f)
            Assert.assertEquals(450f, layout.contentHeight, 1f)
        }

        test("FILL crops and EXPAND reveals more world") {
            val fill = Viewport.compute(ViewportMode.FILL, 1600f, 900f, 1280f, 720f)
            Assert.assertEquals(1.25f, fill.scale, 1e-5f)
            val expand = Viewport.compute(ViewportMode.EXPAND, 1600f, 900f, 1280f, 720f)
            Assert.assertEquals(1.25f, expand.scale, 1e-5f)
            Assert.assertEquals(1600f / 1.25f, expand.worldWidth, 1e-5f)
            Assert.assertEquals(900f / 1.25f, expand.worldHeight, 1e-5f)
        }

        test("STRETCH ignores aspect ratio") {
            val layout = Viewport.compute(ViewportMode.STRETCH, 1600f, 900f, 1280f, 720f)
            Assert.assertEquals(1.25f, layout.scale, 1e-5f)
            Assert.assertEquals(1600f, layout.contentWidth, 1f)
        }
    }

    TestRegistry.suite("engine.render.camera") {
        test("world <-> screen projection round trip") {
            val cam = Camera2D(1280f, 720f)
            cam.position.set(0f, 0f)
            cam.applyZoom(1f)
            val screen = Vector2()
            cam.worldToScreen(Vector2(100f, 50f), screen)
            Assert.assertEquals(640f + 100f, screen.x, 1e-3f)
            Assert.assertEquals(360f - 50f, screen.y, 1e-3f)
            val world = Vector2()
            cam.screenToWorld(screen, world)
            Assert.assertEquals(100f, world.x, 1e-3f)
            Assert.assertEquals(50f, world.y, 1e-3f)
        }

        test("zoom scales world units to pixels") {
            val cam = Camera2D(1280f, 720f)
            cam.applyZoom(2f)
            val screen = Vector2()
            cam.worldToScreen(Vector2(100f, 0f), screen)
            Assert.assertEquals(640f + 200f, screen.x, 1e-3f)
        }

        test("camera bounds clamp the view position") {
            val cam = Camera2D(1280f, 720f)
            cam.bounds = Rect(-500f, -500f, 1000f, 1000f)
            cam.setPosition(5000f, 5000f)
            cam.clampToBounds()
            Assert.assertTrue(cam.position.x <= 0f, "camera should clamp to bounds center, was ${cam.position.x}")
        }

        test("visible bounds match the viewport size") {
            val cam = Camera2D(1280f, 720f)
            val bounds = Rect()
            cam.visibleBounds(bounds)
            Assert.assertEquals(1280f, bounds.width, 1e-2f)
            Assert.assertEquals(720f, bounds.height, 1e-2f)
            Assert.assertEquals(-640f, bounds.x, 1e-2f)
            Assert.assertEquals(-360f, bounds.y, 1e-2f)
        }
    }

    TestRegistry.suite("engine.render.batch") {
        test("same texture draws batch into one call") {
            val batch = SpriteBatch()
            batch.begin()
            val region = TextureRegion.full("atlas")
            for (i in 0 until 50) {
                batch.draw(region, i * 8f, 0f, 8f, 8f)
            }
            val calls = batch.end()
            Assert.assertEquals(1, calls.size)
            Assert.assertEquals(50, calls[0].quadCount)
            Assert.assertEquals("atlas", calls[0].textureId)
        }

        test("layer change forces a new draw call") {
            val batch = SpriteBatch()
            batch.begin()
            val region = TextureRegion.full("atlas")
            batch.draw(region, 0f, 0f, 8f, 8f, layer = 0)
            batch.draw(region, 16f, 0f, 8f, 8f, layer = 1)
            val calls = batch.end()
            Assert.assertEquals(2, calls.size)
            Assert.assertEquals(0, calls[0].layer)
            Assert.assertEquals(1, calls[1].layer)
        }

        test("vertex layout is 8 floats per vertex") {
            val batch = SpriteBatch()
            batch.begin()
            batch.draw(TextureRegion.full("t"), 0f, 0f, 16f, 16f)
            val calls = batch.end()
            Assert.assertEquals(4, calls[0].vertexCount)
            Assert.assertEquals(32, calls[0].vertices.size)
            Assert.assertEquals(6, calls[0].indexCount)
        }

        test("blend mode is carried into the draw call") {
            val batch = SpriteBatch()
            batch.begin()
            batch.draw(TextureRegion.full("t"), 0f, 0f, 8f, 8f, blend = BlendMode.ADDITIVE)
            val calls = batch.end()
            Assert.assertEquals(BlendMode.ADDITIVE, calls[0].blendMode)
        }

        test("batching honours maxQuadsPerCall") {
            val batch = SpriteBatch(maxQuadsPerCall = 4)
            batch.begin()
            val region = TextureRegion.full("t")
            for (i in 0 until 10) batch.draw(region, i * 8f, 0f, 8f, 8f)
            val calls = batch.end()
            Assert.assertEquals(3, calls.size)
            Assert.assertEquals(4, calls[0].quadCount)
            Assert.assertEquals(4, calls[1].quadCount)
            Assert.assertEquals(2, calls[2].quadCount)
        }

        test("draw without begin() throws") {
            val batch = SpriteBatch()
            Assert.assertThrows(IllegalStateException::class.java) {
                batch.draw(TextureRegion.full("t"), 0f, 0f, 8f, 8f)
            }
        }
    }

    TestRegistry.suite("engine.render.atlas") {
        test("packer places regions without overlap") {
            val packer = MaxRectsPacker(512, 512)
            val regions = ArrayList<TextureRegion>()
            for (i in 0 until 12) {
                val r = packer.insert("r$i", 64, 64)
                Assert.assertNotNull(r, "packing $i failed")
                regions.add(r!!)
            }
            Assert.assertEquals(12, regions.size)
            for (i in regions.indices) {
                for (j in i + 1 until regions.size) {
                    val a = regions[i]
                    val b = regions[j]
                    val ax = (a.u * 512).toInt(); val ay = (a.v * 512).toInt()
                    val bx = (b.u * 512).toInt(); val by = (b.v * 512).toInt()
                    val overlap = ax < bx + b.regionWidth && ax + a.regionWidth > bx &&
                        ay < by + b.regionHeight && ay + a.regionHeight > by
                    Assert.assertFalse(overlap, "regions $i and $j overlap")
                }
            }
            Assert.assertTrue(packer.occupancy > 0f)
            Assert.assertTrue(packer.usedWidth in 1..512)
        }

        test("atlas serialize round trip") {
            val atlas = TextureAtlas("UI", "ui.png", 256, 256)
            atlas.addRegion("button", TextureRegion("ui.png", 0f, 0f, 0.25f, 0.125f, 64, 32))
            atlas.addRegion("panel", TextureRegion("ui.png", 0f, 0.125f, 0.5f, 0.625f, 128, 128))
            val obj = atlas.serialize()
            val back = TextureAtlas.deserialize(obj)
            Assert.assertNotNull(back)
            Assert.assertEquals("UI", back!!.name)
            Assert.assertEquals(2, back.regionCount())
            Assert.assertTrue(back.hasRegion("button"))
            val r = back.getRegion("panel")!!
            Assert.assertEquals(128f, r.width.toFloat(), 1e-5f)
            Assert.assertEquals(128f, r.height.toFloat(), 1e-5f)
        }
    }

    TestRegistry.suite("engine.render.material") {
        test("material presets exist and carry shader params") {
            val names = listOf("default", "unlit", "additive", "multiply", "glass", "water", "fire", "dissolve", "outline", "pixelate")
            for (n in names) {
                Assert.assertNotNull(Material.preset(n), "missing material preset $n")
            }
            val m = Material.preset("default")
            Assert.assertEquals("sprite", m.shaderId)
        }

        test("material serialize round trip") {
            val m = Material("m1", "Hero")
            m.baseTextureId = "hero.png"
            m.shaderId = "sprite"
            m.setParam("timeScale", 2.5f)
            m.tint = Color(0.5f, 0.25f, 1f, 0.8f)
            val back = Material.deserialize(m.serialize())
            Assert.assertNotNull(back)
            Assert.assertEquals("hero.png", back!!.baseTextureId)
            Assert.assertEquals(2.5f, back.param("timeScale"), 1e-6f)
            Assert.assertEquals(0.5f, back.tint.r, 1e-6f)
        }

        test("shader library exposes the built-in presets") {
            Assert.assertTrue(ShaderLibrary.presets.size >= 10, "expected >= 10 shaders, got ${ShaderLibrary.presets.size}")
            val ids = ShaderLibrary.presets.map { it.id }
            for (required in listOf("sprite", "unlit", "additive", "lighting", "blur", "bloom", "post", "fxaa", "distortion", "noise")) {
                Assert.assertTrue(ids.contains(required), "missing shader $required")
            }
            for (preset in ShaderLibrary.presets) {
                Assert.assertTrue(preset.vertexSource.isNotBlank(), "${preset.id} has empty vertex source")
                Assert.assertTrue(preset.fragmentSource.isNotBlank(), "${preset.id} has empty fragment source")
                val program = preset.toProgram()
                Assert.assertEquals(preset.id, program.id)
            }
        }
    }

    TestRegistry.suite("engine.render.particles") {
        test("emitter spawns and expires particles") {
            val config = ParticleEmitterConfig("fx", "Fire")
            config.emissionRate = 100f
            config.lifetime = 0.5f
            config.maxParticles = 64
            config.speed = 50f
            config.startSize = 8f
            config.endSize = 2f
            val emitter = ParticleEmitter(config, Vector2(0f, 0f))
            emitter.emitting = true
            var sawActive = false
            for (i in 0 until 60) {
                emitter.update(1f / 60f)
                if (emitter.activeCount > 0) sawActive = true
            }
            Assert.assertTrue(sawActive, "emitter never spawned particles")
            Assert.assertTrue(emitter.activeCount <= 64)
        }

        test("particle presets cover the built-in effects") {
            for (name in listOf("fire", "smoke", "spark", "magic", "explosion", "rain", "snow", "bubbles", "blood", "muzzle")) {
                val c = ParticleEmitterConfig.preset(name)
                Assert.assertTrue(c.maxParticles > 0, "preset $name has no particle budget")
                Assert.assertTrue(c.lifetime > 0f, "preset $name has non-positive lifetime")
            }
        }

        test("particle system budget is enforced") {
            val system = ParticleSystem(maxParticles = 32)
            val config = ParticleEmitterConfig("fx", "fx")
            config.emissionRate = 1000f
            config.maxParticles = 100
            val emitter = system.createEmitter(config, Vector2())
            for (i in 0 until 30) system.update(1f / 60f)
            Assert.assertTrue(emitter.activeCount <= 32, "budget exceeded: ${emitter.activeCount}")
        }

        test("one-shot emitter finishes") {
            val config = ParticleEmitterConfig("burst", "burst")
            config.oneShot = true
            config.duration = 0.2f
            config.emissionRate = 20f
            config.lifetime = 0.4f
            config.maxParticles = 16
            val emitter = ParticleEmitter(config, Vector2())
            for (i in 0 until 120) emitter.update(1f / 60f)
            Assert.assertTrue(emitter.finished || emitter.activeCount == 0)
        }
    }

    TestRegistry.suite("engine.render.lighting") {
        test("point light attenuation falls off with distance") {
            val light = Light2D("l", "L", LightType.POINT)
            light.range = 100f
            Assert.assertEquals(1f, light.attenuationAt(0f), 1e-6f)
            Assert.assertTrue(light.attenuationAt(50f) < 1f)
            Assert.assertEquals(0f, light.attenuationAt(100f), 1e-6f)
            Assert.assertEquals(0f, light.attenuationAt(200f), 1e-6f)
        }

        test("light system computes shadows from occluders") {
            val system = LightSystem()
            val light = Light2D("l1", "Lamp", LightType.POINT)
            light.position.set(0f, 0f)
            light.range = 400f
            light.castShadows = true
            system.addLight(light)
            val occ = Occluder2D("wall", ArrayList(), true, true, true)
            occ.addPoint(-20f, 20f)
            occ.addPoint(20f, 20f)
            occ.addPoint(20f, -20f)
            occ.addPoint(-20f, -20f)
            system.addOccluder(occ)
            val data = system.compute(Rect(-500f, -500f, 1000f, 1000f), 0f)
            Assert.assertEquals(1, data.lights.size)
            Assert.assertEquals(1, data.shadows.size)
            Assert.assertTrue(data.shadows[0].pointCount >= 3)
        }

        test("a point behind an occluder is not lit") {
            val system = LightSystem()
            val light = Light2D("l1", "Lamp", LightType.POINT)
            light.position.set(-100f, 0f)
            light.range = 300f
            system.addLight(light)
            val occ = Occluder2D("wall", ArrayList(), true, true, true)
            occ.addPoint(-50f, 50f)
            occ.addPoint(50f, 50f)
            occ.addPoint(50f, -50f)
            occ.addPoint(-50f, -50f)
            system.addOccluder(occ)
            val view = Rect(-500f, -500f, 1000f, 1000f)
            val data = system.compute(view, 0f)
            val litBehind = system.isPointLit(Vector2(150f, 0f), data.lights[0], view)
            val litFront = system.isPointLit(Vector2(-200f, 0f), data.lights[0], view)
            Assert.assertFalse(litBehind, "point behind occluder should be shadowed")
            Assert.assertTrue(litFront, "point on the light side should be lit")
        }

        test("flicker modulates intensity at render time") {
            val system = LightSystem()
            val light = Light2D("f", "Flicker", LightType.POINT)
            light.intensity = 1f
            light.flickerEnabled = true
            light.flickerAmount = 0.5f
            system.addLight(light)
            system.update(1f / 60f)
            Assert.assertTrue(light.flickerFactor in 0.5f..1f, "flicker factor ${light.flickerFactor}")
        }
    }

    TestRegistry.suite("engine.render.post") {
        test("pipeline expands multi-pass effects") {
            val pipeline = PostPipeline()
            pipeline.add(PostEffect.bloom(intensity = 1f))
            pipeline.add(PostEffect.fxaa())
            val passes = pipeline.buildPasses()
            Assert.assertEquals(2, passes.size)
            Assert.assertEquals("bloom", passes[0].shaderId)
            Assert.assertEquals("fxaa", passes[1].shaderId)
        }

        test("standard pipeline matches the quality profile") {
            val low = PostPipeline.standard(QualityProfile.LOW)
            val high = PostPipeline.standard(QualityProfile.HIGH)
            Assert.assertTrue(low.size() > 0)
            Assert.assertTrue(high.size() >= low.size())
            Assert.assertTrue(high.has("Bloom"))
        }

        test("effect params are readable and copyable") {
            val e = PostEffect.gaussianBlur(radius = 4f, passes = 3)
            Assert.assertEquals(4f, e.get("radius"), 1e-6f)
            Assert.assertEquals(3, e.passes)
            val copy = e.copy()
            Assert.assertEquals(e.get("radius"), copy.get("radius"), 1e-6f)
        }

        test("color grading effect exposes its params") {
            val e = PostEffect.colorGrading()
            Assert.assertTrue(e.has("brightness") || e.has("contrast") || e.has("saturation"))
        }
    }

    TestRegistry.suite("engine.render.tilemap") {
        test("layer fill, get/set and collision flags") {
            val layer = TileMapLayer("ground", "Ground", 16, 12, collision = true)
            layer.fill(7)
            Assert.assertEquals(7, layer.getTile(3, 4))
            layer.setTile(3, 4, 2)
            Assert.assertEquals(2, layer.getTile(3, 4))
            Assert.assertTrue(layer.collision && layer.getTile(3, 4) != 0)
            Assert.assertEquals(0, layer.getTile(20, 20))
            Assert.assertEquals(16 * 12, layer.usedTileCount())
            Assert.assertEquals(16, layer.width)
            Assert.assertEquals(12, layer.height)
        }

        test("tilemap world <-> tile conversion") {
            val map = TileMap("Level", 32, 32)
            val tile = Vector2()
            map.worldToTile(Vector2(40f, 70f), tile)
            Assert.assertEquals(1f, tile.x, 1e-6f)
            Assert.assertEquals(2f, tile.y, 1e-6f)
            val world = Vector2()
            map.tileToWorld(1, 2, world)
            Assert.assertEquals(48f, world.x, 1e-5f)
            Assert.assertEquals(80f, world.y, 1e-5f)
        }

        test("tilemap serialize round trip") {
            val map = TileMap("Level", 32, 32)
            val layer = TileMapLayer("ground", "Ground", 8, 8, collision = true)
            layer.fill(5)
            map.addLayer(layer)
            map.collisionLayerId = "ground"
            val obj = map.serialize()
            Assert.assertEquals("Level", obj.str("name"))
            val layerObj = obj.arr("layers")!!.items[0].asObject()!!
            val back = TileMapLayer.deserialize(layerObj)
            Assert.assertNotNull(back)
            Assert.assertEquals("ground", back!!.id)
            Assert.assertEquals(5, back.getTile(0, 0))
            Assert.assertTrue(back.collision)
            Assert.assertEquals(8, back.width)
        }
    }

    TestRegistry.suite("engine.render.misc") {
        test("parallax layers scroll at different rates") {
            val bg = ParallaxBackground()
            val far = ParallaxLayer(textureId = "far")
            val near = ParallaxLayer(textureId = "near")
            far.scrollFactorX = 0.1f
            near.scrollFactorX = 0.5f
            far.velocityX = 10f
            near.velocityX = 50f
            bg.addLayer(far)
            bg.addLayer(near)
            bg.update(1f)
            Assert.assertTrue(near.offsetX > far.offsetX)
            Assert.assertEquals(2, bg.layers.size)
            Assert.assertEquals(10f, far.offsetX, 1e-5f)
            Assert.assertEquals(50f, near.offsetX, 1e-5f)
        }

        test("visibility culler removes off-screen items") {
            val view = Rect(0f, 0f, 100f, 100f)
            val items = listOf(
                Rect(10f, 10f, 20f, 20f),
                Rect(200f, 200f, 20f, 20f),
                Rect(50f, 50f, 20f, 20f)
            )
            val visible = VisibilityCuller.cullRects(items, view)
            Assert.assertEquals(2, visible.size)
            Assert.assertTrue(VisibilityCuller.isVisible(Rect(0f, 0f, 100f, 100f), view))
            Assert.assertFalse(VisibilityCuller.isVisible(Rect(300f, 0f, 10f, 10f), view))
            Assert.assertTrue(VisibilityCuller.isCircleVisible(150f, 50f, 60f, view))
            Assert.assertFalse(VisibilityCuller.isCircleVisible(300f, 50f, 10f, view))
        }

        test("quality presets are ordered by cost") {
            val low = QualityProfile.LOW
            val medium = QualityProfile.MEDIUM
            val high = QualityProfile.HIGH
            Assert.assertTrue(low.maxParticles <= medium.maxParticles)
            Assert.assertTrue(medium.maxParticles <= high.maxParticles)
            Assert.assertTrue(low.maxLights <= high.maxLights)
            Assert.assertEquals("low", QualityProfile.byId("low").id)
            Assert.assertEquals("medium", QualityProfile.byId("nope").id)
        }
    }
}
