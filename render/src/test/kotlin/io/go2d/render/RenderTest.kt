package io.go2d.render

import io.go2d.core.scene.BlendMode
import io.go2d.testkit.Assert
import io.go2d.testkit.Go2DTest

class RenderTest {

    // ---- sorting / batching ----

    @Go2DTest
    fun sortKeyOrdersByLayerFirst() {
        val bg = SortKey.build(layer = -100, zOrder = 9999, textureId = 1)
        val fg = SortKey.build(layer = 50, zOrder = -9999, textureId = 2)
        Assert.isTrue(bg < fg, "background layer sorts before foreground regardless of z")
    }

    @Go2DTest
    fun sortKeyOrdersByZWithinLayer() {
        val low = SortKey.build(0, 0, 100)
        val high = SortKey.build(0, 1, 1)
        Assert.isTrue(low < high, "zOrder decides within same layer")
    }

    @Go2DTest
    fun sortKeyGroupsByTextureAfterZ() {
        val t1 = SortKey.build(0, 5, 10)
        val t2 = SortKey.build(0, 5, 11)
        Assert.isTrue(t1 < t2, "texture id breaks z ties for batching")
    }

    @Go2DTest
    fun sortKeyHandlesNegativeLayers() {
        // Negative layers must not wrap around into high values.
        val neg = SortKey.build(-128, 0, 0)
        val pos = SortKey.build(127, 0, 0)
        Assert.isTrue(neg < pos, "layer -128 < layer 127")
    }

    @Go2DTest
    fun drawItemPoolResets() {
        val renderer = SpriteRenderer(maxItems = 4)
        val item = renderer.obtain()!!
        item.x = 42f
        item.colorA = 0.5f
        item.blend = BlendMode.ADDITIVE
        // Force reset by obtaining (obtain resets on hand-out)
        val item2 = renderer.obtain()!!
        Assert.assertEquals(0f, item2.x, "fresh item x reset")
        Assert.assertEquals(1f, item2.colorA, "fresh item alpha reset")
        Assert.assertEquals(BlendMode.NORMAL, item2.blend, "fresh item blend reset")
    }

    @Go2DTest
    fun drawItemPoolExhaustionReturnsNull() {
        val renderer = SpriteRenderer(maxItems = 2)
        Assert.isNotNull(renderer.obtain())
        Assert.isNotNull(renderer.obtain())
        Assert.assertNull(renderer.obtain(), "third obtain exceeds pool")
    }

    // ---- viewport ----

    @Go2DTest
    fun viewportFitKeepsAspect() {
        val vp = ViewportManager(designWidth = 1280, designHeight = 720, mode = ViewportMode.FIT)
        vp.resize(1920, 1080)
        // 1920x1080 is exactly 16:9 so viewport == design
        Assert.assertNear(1280f, vp.uiCamera.viewportWidth)
        // Design-sized UI rect (1280x720), not the screen's 1080 — the
        // comment above states "viewport == design" at matching aspects.
        Assert.assertNear(720f, vp.uiCamera.viewportHeight)

        // Narrower screen letterboxes: world viewport keeps 16:9.
        vp.resize(800, 800)
        val aspect = vp.worldCamera.viewportWidth / vp.worldCamera.viewportHeight
        Assert.assertNear(16f / 9f, aspect, 0.02f, "world aspect stays 16:9")
    }

    @Go2DTest
    fun viewportFillCoversScreen() {
        val vp = ViewportManager(designWidth = 1280, designHeight = 720, mode = ViewportMode.FILL)
        vp.resize(800, 800)
        // FILL: world viewport must be at least as large as design in both axes
        // after uniform scale — i.e. covers the short side fully.
        val aspect = vp.worldCamera.viewportWidth / vp.worldCamera.viewportHeight
        Assert.assertNear(1f, aspect, 0.02f, "square screen -> square world view")
    }

    @Go2DTest
    fun viewportRoundTripWorldScreen() {
        val vp = ViewportManager(designWidth = 1280, designHeight = 720)
        vp.resize(1280, 720)
        val out = FloatArray(2)
        vp.screenToWorld(640f, 360f, out)
        vp.worldToScreen(out[0], out[1], out)
        Assert.assertNear(640f, out[0], 1f, "center round-trips")
        Assert.assertNear(360f, out[1], 1f, "center round-trips")
    }

    // ---- quality ----

    @Go2DTest
    fun qualityByName() {
        Assert.assertEquals(RenderQuality.LOW, RenderQuality.byName("low"))
        Assert.assertEquals(RenderQuality.ULTRA, RenderQuality.byName("ULTRA"))
        Assert.assertEquals(RenderQuality.MEDIUM, RenderQuality.byName("unknown"))
    }

    @Go2DTest
    fun qualityPresetsDifferMonotonically() {
        Assert.isTrue(RenderQuality.LOW.maxLights < RenderQuality.MEDIUM.maxLights)
        Assert.isTrue(RenderQuality.MEDIUM.maxLights < RenderQuality.HIGH.maxLights)
        Assert.isTrue(RenderQuality.LOW.shadowResolution < RenderQuality.HIGH.shadowResolution)
        Assert.isFalse(RenderQuality.LOW.postProcessing, "low-end disables post")
        Assert.isTrue(RenderQuality.HIGH.postProcessing, "high-end enables post")
    }

    // ---- materials ----

    @Go2DTest
    fun materialPresetsCoverRequiredLibrary() {
        val names = MaterialPresets.all().map { it.name }
        for (required in listOf(
            "Pixel Art", "Water", "Fire", "Dissolve", "Outline",
            "Glow", "Distortion", "Retro CRT", "Gradient", "Lighting",
        )) {
            Assert.assertContains(names, required, "preset '$required' exists")
        }
    }

    @Go2DTest
    fun materialCopyIsIndependent() {
        val src = MaterialPresets.water()
        val copy = src.copy("WaterVariant")
        copy.setFloat("u_amplitude", 0.9f)
        Assert.assertNear(0.05f, src.floatProp("u_amplitude")!!, "original untouched")
        Assert.assertNear(0.9f, copy.floatProp("u_amplitude")!!, "copy updated")
    }

    @Go2DTest
    fun materialLibraryRegisterSearchRemove() {
        val lib = MaterialLibrary()
        Assert.isTrue(lib.all.size >= 15, "presets preloaded")

        val custom = Material("My Glow", "glow", BlendMode.ADDITIVE)
        lib.register(custom)
        Assert.assertContains(lib.search("glow").map { it.name }, "My Glow")

        Assert.isTrue(lib.remove("My Glow"), "custom removable")
        Assert.isFalse(lib.remove("Standard"), "preset protected")
    }

    @Go2DTest
    fun materialCloneAsCreatesUserMaterial() {
        val lib = MaterialLibrary()
        val clone = lib.cloneAs("Water Dark", "Water")
        Assert.assertNotNull(clone)
        Assert.isFalse(clone!!.isPreset)
        clone.setFloat("u_amplitude", 2f)
        Assert.assertNear(0.05f, MaterialPresets.water().floatProp("u_amplitude")!!, "preset untouched")
    }

    @Go2DTest
    fun materialPropertyAccessors() {
        val m = MaterialPresets.pixelArt()
        Assert.assertNear(256f, (m.properties.first { it.name == "u_gridSize" } as io.go2d.render.MaterialProperty.Vector2Prop).x)
        m.setFloat("u_outline", 1f)
        Assert.assertNear(1f, m.floatProp("u_outline")!!)
    }

    // ---- atlas packer ----

    @Go2DTest
    fun packerPlacesAllRegions() {
        val inputs = (0 until 30).map {
            PackInput("sprite_$it", width = 16 + (it % 5) * 8, height = 16 + (it % 3) * 12)
        }
        val result = TexturePacker().pack(inputs)
        Assert.assertEquals(30, result.regions.size, "all regions placed")
        Assert.assertTrue(result.failed.isEmpty(), "no failures: ${result.failed}")
        Assert.isTrue(result.width >= 16, "canvas has width")
    }

    @Go2DTest
    fun packerNoOverlap() {
        val inputs = (0 until 50).map {
            PackInput("s$it", width = 8 + (it % 7) * 4, height = 8 + (it % 5) * 6)
        }
        val result = TexturePacker().pack(inputs)
        val regions = result.regions
        for (i in regions.indices) {
            for (j in i + 1 until regions.size) {
                val a = regions[i]
                val b = regions[j]
                val overlap = a.x < b.x + b.width && a.x + a.width > b.x &&
                    a.y < b.y + b.height && a.y + a.height > b.y
                Assert.isFalse(overlap, "regions ${a.name} and ${b.name} overlap")
            }
        }
    }

    @Go2DTest
    fun packerRespectsBounds() {
        val inputs = (0 until 100).map { PackInput("big$it", 64, 64) }
        val result = TexturePacker(maxWidth = 512, maxHeight = 512).pack(inputs)
        for (r in result.regions) {
            Assert.isTrue(r.x + r.width <= result.width, "${r.name} within width")
            Assert.isTrue(r.y + r.height <= result.height, "${r.name} within height")
        }
    }

    @Go2DTest
    fun packerReportsOverflow() {
        val inputs = (0 until 400).map { PackInput("huge$it", 128, 128) }
        val result = TexturePacker(maxWidth = 256, maxHeight = 256).pack(inputs)
        Assert.isTrue(result.failed.isNotEmpty(), "overflow reported as failed, not silent")
    }

    @Go2DTest
    fun packerPowerOfTwoCanvas() {
        val inputs = (0 until 10).map { PackInput("pot$it", 30, 30) }
        val result = TexturePacker().pack(inputs)
        Assert.isTrue(
            result.width == 64 || result.width == 128 || result.width == 256 ||
                result.width == 512 || result.width == 1024 || result.width == 2048,
            "canvas is power of two, was ${result.width}",
        )
    }

    @Go2DTest
    fun atlasTextFormatRoundTrip() {
        val inputs = listOf(
            PackInput("hero_idle_0", 32, 48),
            PackInput("hero_idle_1", 32, 48),
        )
        val result = TexturePacker().pack(inputs)
        val text = TexturePacker().writeAtlas(result, "hero.png")
        Assert.isTrue(text.contains("hero.png"), "header image name")
        Assert.isTrue(text.contains("size: ${result.width},${result.height}"), "canvas size")
        Assert.isTrue(text.contains("hero_idle_0"), "region listed")
        Assert.isTrue(text.contains("  xy: "), "region coordinates")
        Assert.isTrue(text.contains("  orig: "), "original size")
    }

    // ---- sprite sheet ----

    @Go2DTest
    fun spriteSheetGridSlicing() {
        val sheet = SpriteSheet.fromGrid(
            "run", sheetWidth = 128, sheetHeight = 64,
            frameWidth = 32, frameHeight = 32, fps = 10f,
        )
        Assert.assertEquals(8, sheet.frameCount, "4 cols x 2 rows")
        Assert.assertNear(0.8f, sheet.durationSeconds, 1e-3f, "8 frames @ 10fps")
        Assert.assertEquals(0, sheet.frame(0)!!.x)
        Assert.assertEquals(96, sheet.frame(3)!!.x, "4th column x")
        Assert.assertEquals(32, sheet.frame(4)!!.y, "second row y")
    }

    @Go2DTest
    fun spriteSheetWithMarginSpacing() {
        val sheet = SpriteSheet.fromGrid(
            "g", sheetWidth = 70, sheetHeight = 70,
            frameWidth = 32, frameHeight = 32,
            margin = 1, spacing = 2,
        )
        // cols = (70 - 1 + 2) / (32 + 2) = 71/34 = 2
        Assert.assertEquals(2, sheet.frameCount / 2, "2 columns")
        Assert.assertEquals(1, sheet.frame(0)!!.x, "margin applied")
        Assert.assertEquals(35, sheet.frame(1)!!.x, "1 + 32 + 2 spacing")
    }
}
