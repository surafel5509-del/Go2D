package com.go2d.test

import com.go2d.core.math.Color
import com.go2d.core.math.Easing
import com.go2d.core.math.MathUtils
import com.go2d.core.math.Matrix3
import com.go2d.core.math.Ray2
import com.go2d.core.math.RaycastHit
import com.go2d.core.math.Segment2
import com.go2d.core.math.Rect
import com.go2d.core.math.Random
import com.go2d.core.math.Transform2
import com.go2d.core.math.Vector2
import com.go2d.core.test.Assert
import com.go2d.core.test.TestRegistry

fun registerMathTests() {
    TestRegistry.suite("core.math") {
        test("Vector2 arithmetic") {
            val a = Vector2(3f, 4f)
            val b = Vector2(1f, 2f)
            val sum = a + b
            Assert.assertEquals(4f, sum.x, 1e-6f)
            Assert.assertEquals(6f, sum.y, 1e-6f)
            val diff = a - b
            Assert.assertEquals(2f, diff.x, 1e-6f)
            Assert.assertEquals(2f, diff.y, 1e-6f)
            val scaled = a * 2f
            Assert.assertEquals(6f, scaled.x, 1e-6f)
            Assert.assertEquals(8f, scaled.y, 1e-6f)
            Assert.assertEquals(25f, a.lengthSquared(), 1e-6f)
            Assert.assertEquals(5f, a.length(), 1e-5f)
            Assert.assertEquals(3f, a.dot(Vector2(1f, 0f)), 1e-6f)
            Assert.assertEquals(-4f, a.cross(Vector2(1f, 0f)), 1e-6f)
        }

        test("Vector2 mutation returns same instance (no hidden allocation)") {
            val v = Vector2(1f, 1f)
            val out = v.add(2f, 3f)
            Assert.assertTrue(out === v)
            Assert.assertEquals(3f, v.x, 1e-6f)
            Assert.assertEquals(4f, v.y, 1e-6f)
        }

        test("Vector2 lerp / normalize / clamp") {
            val l = Vector2.lerp(Vector2(0f, 0f), Vector2(10f, 20f), 0.25f)
            Assert.assertEquals(2.5f, l.x, 1e-5f)
            Assert.assertEquals(5f, l.y, 1e-5f)
            val n = Vector2(0f, 5f).normalized()
            Assert.assertEquals(1f, n.length(), 1e-5f)
            Assert.assertEquals(1f, n.y, 1e-5f)
            val c = Vector2(5f, -5f).clampLength(1f)
            Assert.assertEquals(1f, c.length(), 1e-6f)
            Assert.assertTrue(c.x > 0f)
            val d = Vector2(0f, 0f).distance(Vector2(3f, 4f))
            Assert.assertEquals(5f, d, 1e-5f)
        }

        test("MathUtils clamp / lerp / smoothstep / remap") {
            Assert.assertEquals(5f, MathUtils.clamp(9f, 0f, 5f), 1e-6f)
            Assert.assertEquals(1f, MathUtils.clamp01(1.5f), 1e-6f)
            Assert.assertEquals(0f, MathUtils.clamp01(-2f), 1e-6f)
            Assert.assertEquals(0.5f, MathUtils.lerp(0f, 1f, 0.5f), 1e-6f)
            Assert.assertEquals(0.5f, MathUtils.smoothstep(0f, 1f, 0.5f), 1e-4f)
            Assert.assertEquals(25f, MathUtils.remap(0.5f, 0f, 1f, 0f, 50f), 1e-5f)
            Assert.assertTrue(MathUtils.approx(1f, 1f + 1e-7f))
            Assert.assertFalse(MathUtils.approx(1f, 1.1f))
        }

        test("MathUtils angle helpers") {
            Assert.assertEquals(MathUtils.PI, MathUtils.degToRad(180f), 1e-5f)
            Assert.assertEquals(180f, MathUtils.radToDeg(MathUtils.PI), 1e-3f)
            val wrapped = MathUtils.wrapAngle(MathUtils.TWO_PI + 0.5f)
            Assert.assertBetween(wrapped, 0f, MathUtils.TWO_PI)
            Assert.assertEquals(0.5f, MathUtils.wrap(1.5f, 0f, 1f), 1e-5f)
            Assert.assertEquals(2, MathUtils.nextPowerOfTwo(2))
            Assert.assertEquals(8, MathUtils.nextPowerOfTwo(5))
        }

        test("Color ARGB round trip + lerp") {
            val c = Color(1f, 0f, 0f, 1f)
            val argb = c.toArgb()
            val back = Color.fromArgb(argb)
            Assert.assertEquals(1f, back.r, 1e-6f)
            Assert.assertEquals(0f, back.g, 1e-6f)
            Assert.assertEquals(0f, back.b, 1e-6f)
            val mid = Color.lerp(Color.BLACK, Color.WHITE, 0.5f)
            Assert.assertEquals(0.5f, mid.brightness(), 1e-5f)
            val parsed = Color.parse("#3366CC")
            Assert.assertNotNull(parsed)
            Assert.assertEquals(0x33, (parsed!!.r * 255f).toInt())
        }

        test("Rect contains / intersects / merge") {
            val r = Rect(0f, 0f, 10f, 10f)
            Assert.assertTrue(r.contains(5f, 5f))
            Assert.assertFalse(r.contains(11f, 5f))
            Assert.assertTrue(r.intersects(Rect(5f, 5f, 10f, 10f)))
            Assert.assertFalse(r.intersects(Rect(20f, 20f, 5f, 5f)))
            val merged = r.merge(Rect(8f, -4f, 4f, 4f))
            Assert.assertEquals(-4f, merged.y, 1e-6f)
            Assert.assertEquals(12f, merged.width, 1e-6f)
            Assert.assertEquals(14f, merged.height, 1e-6f)
        }

        test("Matrix3 transform and multiply") {
            val m = Matrix3().set(1f, 0f, 10f, 0f, 1f, 20f, 0f, 0f, 1f)
            val out = Vector2()
            m.transform(Vector2(1f, 1f), out)
            Assert.assertEquals(11f, out.x, 1e-5f)
            Assert.assertEquals(21f, out.y, 1e-5f)
            val dir = Vector2()
            m.transformDirection(Vector2(1f, 0f), dir)
            Assert.assertEquals(1f, dir.x, 1e-6f)
            Assert.assertEquals(0f, dir.y, 1e-6f)
            val a = Matrix3().set(2f, 0f, 0f, 0f, 2f, 0f, 0f, 0f, 1f)
            val b = Matrix3().set(1f, 0f, 3f, 0f, 1f, 4f, 0f, 0f, 1f)
            val c = Matrix3().multiply(a, b)
            Assert.assertEquals(2f, c.m00, 1e-6f)
            Assert.assertEquals(6f, c.m02, 1e-6f)
        }

        test("Transform2 compose / inverse") {
            val t = Transform2.compose(Vector2(2f, 3f), MathUtils.HALF_PI, Vector2(2f, 2f))
            val pOut = Vector2()
            t.transformPoint(Vector2(1f, 0f), pOut)
            val p = pOut
            Assert.assertEquals(2f, p.x, 1e-5f)
            Assert.assertEquals(5f, p.y, 1e-5f)
            val inv = t.invertedMatrix(Matrix3())
            val back = Vector2()
            inv.transform(p, back)
            Assert.assertEquals(1f, back.x, 1e-5f)
            Assert.assertEquals(0f, back.y, 1e-5f)
        }

        test("Easing endpoints and monotonicity") {
            for (name in listOf("linear", "quadIn", "quadOut", "cubicIn", "cubicOut",
                    "sineIn", "sineOut", "expoIn", "expoOut", "backOut", "bounceOut", "elasticOut")) {
                Assert.assertEquals(0f, Easing.apply(name, 0f), 1e-5f, "$name at 0")
                Assert.assertEquals(1f, Easing.apply(name, 1f), 1e-4f, "$name at 1")
            }
            var last = -1f
            for (i in 0..10) {
                val v = Easing.quadInOut(i / 10f)
                Assert.assertTrue(v >= last - 1e-6f, "quadInOut not monotonic at $i")
                last = v
            }
        }

        test("Random is deterministic for a seed") {
            val a = Random(1234)
            val b = Random(1234)
            for (i in 0 until 8) {
                Assert.assertEquals(a.nextFloat(), b.nextFloat(), 1e-7f)
                Assert.assertEquals(a.nextInt(100), b.nextInt(100))
            }
            val r = Random(7)
            for (i in 0 until 64) {
                val v = r.nextInt(4)
                Assert.assertTrue(v in 0..3)
            }
        }

        test("Ray2 intersect segment") {
            val ray = Ray2(Vector2(0f, 0f), Vector2(1f, 0f))
            val hit = RaycastHit()
            val t = Segment2(Vector2(2f, -1f), Vector2(2f, 1f)).intersectRay(ray, hit)
            Assert.assertTrue(hit.hit)
            Assert.assertEquals(2f, t, 1e-5f)
            Assert.assertEquals(2f, hit.point.x, 1e-5f)
            Assert.assertEquals(0f, hit.point.y, 1e-5f)
            val miss = RaycastHit()
            val t2 = Segment2(Vector2(-2f, -1f), Vector2(-2f, 1f)).intersectRay(ray, miss)
            Assert.assertEquals(-1f, t2, 1e-6f)
            Assert.assertFalse(miss.hit)
        }
    }
}
