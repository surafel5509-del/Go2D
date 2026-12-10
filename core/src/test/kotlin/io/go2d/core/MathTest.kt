package io.go2d.core

import io.go2d.core.math.Camera2D
import io.go2d.core.math.ColorF
import io.go2d.core.math.Easing
import io.go2d.core.math.MathUtils
import io.go2d.core.math.Rect
import io.go2d.core.math.Vec2
import io.go2d.testkit.Assert
import io.go2d.testkit.Go2DTest

class MathTest {

    @Go2DTest
    fun vec2Basics() {
        val v = Vec2(3f, 4f)
        Assert.assertNear(5f, v.len())
        Assert.assertNear(25f, v.len2())
        v.nor()
        Assert.assertNear(1f, v.len())
        val w = Vec2(1f, 0f).rotate(90f)
        Assert.assertNear(0f, w.x, 1e-4f)
        Assert.assertNear(1f, w.y, 1e-4f)
    }

    @Go2DTest
    fun vec2DotAndCross() {
        Assert.assertNear(0f, Vec2(1f, 0f).dot(Vec2(0f, 1f)))
        Assert.assertNear(1f, Vec2(1f, 0f).cross(Vec2(0f, 1f)))
        Assert.assertNear(-1f, Vec2(0f, 1f).cross(Vec2(1f, 0f)))
    }

    @Go2DTest
    fun rectOverlapAndContains() {
        val a = Rect(0f, 0f, 10f, 10f)
        val b = Rect(5f, 5f, 10f, 10f)
        val c = Rect(20f, 20f, 5f, 5f)
        Assert.isTrue(a.overlaps(b), "a overlaps b")
        Assert.isFalse(a.overlaps(c), "a does not overlap c")
        Assert.isTrue(a.contains(5f, 5f), "contains point")
        Assert.isFalse(a.contains(15f, 15f), "excludes outside point")
    }

    @Go2DTest
    fun rectMerge() {
        val a = Rect(0f, 0f, 10f, 10f)
        val b = Rect(20f, 5f, 10f, 10f)
        val m = a.merge(b)
        Assert.assertEquals(0f, m.x)
        Assert.assertEquals(30f, m.right)
        Assert.assertEquals(15f, m.top)
    }

    @Go2DTest
    fun clampAndLerp() {
        Assert.assertEquals(5f, MathUtils.clamp(10f, 0f, 5f))
        Assert.assertEquals(0f, MathUtils.clamp(-3f, 0f, 5f))
        Assert.assertNear(1.5f, MathUtils.lerp(1f, 2f, 0.5f))
    }

    @Go2DTest
    fun lerpAngleShortestPath() {
        // From 350° to 10° should go forward 20°, not back 340°.
        val result = MathUtils.lerpAngle(350f, 10f, 0.5f)
        // Result may be 0° or 360° depending on wrap; both are the same angle.
        val normalized = ((result % 360f) + 360f) % 360f
        Assert.assertNear(0f, normalized, 1e-3f, "halfway between 350 and 10 is 0/360")
    }

    @Go2DTest
    fun powerOfTwo() {
        Assert.assertEquals(1, MathUtils.nextPowerOfTwo(1))
        Assert.assertEquals(8, MathUtils.nextPowerOfTwo(5))
        Assert.assertEquals(1024, MathUtils.nextPowerOfTwo(1000))
        Assert.isTrue(MathUtils.isPowerOfTwo(64))
        Assert.isFalse(MathUtils.isPowerOfTwo(50))
    }

    @Go2DTest
    fun expDampConverges() {
        var v = 0f
        repeat(200) { v = MathUtils.expDamp(v, 10f, 8f, 1f / 60f) }
        Assert.assertNear(10f, v, 0.01f, "converges to target")
    }

    @Go2DTest
    fun cameraVisibility() {
        val cam = Camera2D().apply {
            position.set(0f, 0f)
            viewportWidth = 16f
            viewportHeight = 9f
        }
        Assert.isTrue(cam.isVisible(0f, 0f), "center visible")
        Assert.isFalse(cam.isVisible(100f, 0f), "far away not visible")
        Assert.isTrue(cam.isVisible(Rect(-2f, -2f, 4f, 4f)), "rect at center visible")
    }

    @Go2DTest
    fun cameraFollowSmoothing() {
        val cam = Camera2D()
        cam.position.set(0f, 0f)
        repeat(300) { cam.follow(10f, 5f, 6f, 1f / 60f) }
        Assert.assertNear(10f, cam.position.x, 0.05f)
        Assert.assertNear(5f, cam.position.y, 0.05f)
    }

    @Go2DTest
    fun colorHexRoundTrip() {
        val c = ColorF().setHex("#FF8000")
        Assert.assertNear(1f, c.r)
        Assert.assertNear(128f / 255f, c.g, 0.01f)
        Assert.assertNear(0f, c.b)
        Assert.assertEquals("#FF8000", c.toHex())

        val short = ColorF().setHex("#0F0")
        Assert.assertNear(0f, short.r)
        Assert.assertNear(1f, short.g)
    }

    @Go2DTest
    fun easingBounds() {
        for (name in Easing.NAMES) {
            val f = Easing.byName(name)
            Assert.assertNear(0f, f(0f), 0.02f, "$name at 0")
            Assert.assertNear(1f, f(1f), 0.02f, "$name at 1")
        }
    }

    @Go2DTest
    fun easingMonotonicLinear() {
        var prev = -1f
        for (i in 0..10) {
            val v = Easing.linear(i / 10f)
            Assert.isTrue(v >= prev, "linear is monotonic")
            prev = v
        }
    }
}
