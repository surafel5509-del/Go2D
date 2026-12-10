package com.go2d.core.test

import com.go2d.core.util.Stopwatch

/**
 * Zero-dependency test harness. Test files register [TestSuite] instances via
 * [register]; `com.go2d.test.RunAllTests` (in core/src/test) executes them and
 * exits non-zero on failure.
 */
class TestSuite(val name: String) {
    private val cases = ArrayList<TestCase>()

    fun test(description: String, block: () -> Unit) {
        cases.add(TestCase(description, block))
    }

    fun test(description: String, timeoutMs: Long, block: () -> Unit) {
        cases.add(TestCase(description, block, timeoutMs))
    }

    internal fun run(report: TestReport) {
        for (case in cases) {
            val sw = Stopwatch.startNew()
            try {
                case.block()
                report.pass(name, case.description, sw.elapsedMs())
            } catch (t: Throwable) {
                report.fail(name, case.description, t, sw.elapsedMs())
            }
        }
    }

    private data class TestCase(val description: String, val block: () -> Unit, val timeoutMs: Long = 30_000)
}

class TestReport {
    internal val results = ArrayList<Result>()
    var passed = 0
        private set
    var failed = 0
        private set
    var total = 0
        private set

    internal fun pass(suite: String, description: String, ms: Double) {
        results.add(Result(suite, description, true, null, ms))
        passed++; total++
    }

    internal fun fail(suite: String, description: String, t: Throwable, ms: Double) {
        results.add(Result(suite, description, false, t, ms))
        failed++; total++
    }

    internal data class Result(
        val suite: String,
        val description: String,
        val passed: Boolean,
        val error: Throwable?,
        val ms: Double
    )
}

object TestRegistry {
    private val suites = LinkedHashMap<String, TestSuite>()
    private val report = TestReport()

    fun register(suite: TestSuite): TestSuite {
        suites[suite.name] = suite
        return suite
    }

    fun suite(name: String, build: TestSuite.() -> Unit): TestSuite {
        val s = TestSuite(name)
        s.build()
        return register(s)
    }

    fun runAll(): TestReport {
        val r = TestReport()
        for (s in suites.values) s.run(r)
        return r
    }

    fun printReport(r: TestReport, verbose: Boolean = false) {
        for (res in r.results) {
            if (res.passed) {
                if (verbose) println("  PASS  ${res.suite} :: ${res.description} (${String.format("%.2f", res.ms)}ms)")
            } else {
                println("  FAIL  ${res.suite} :: ${res.description} (${String.format("%.2f", res.ms)}ms)")
                println("        ${res.error?.javaClass?.simpleName}: ${res.error?.message}")
                val stack = res.error?.stackTrace?.take(4)?.joinToString("\n        at ") { it.toString() }
                if (stack != null) println("        at $stack")
            }
        }
        println()
        println("Tests: ${r.total}, passed: ${r.passed}, failed: ${r.failed}")
    }
}

// ---------------------------------------------------------------------------
// Assertions
// ---------------------------------------------------------------------------
object Assert {
    fun fail(message: String): Nothing = throw AssertionError(message)

    fun assertTrue(condition: Boolean, message: String = "expected true") {
        if (!condition) throw AssertionError(message)
    }

    fun assertFalse(condition: Boolean, message: String = "expected false") {
        if (condition) throw AssertionError(message)
    }

    fun assertEquals(expected: Any?, actual: Any?, message: String = "values differ") {
        if (expected != actual) {
            throw AssertionError("$message: expected <$expected> but was <$actual>")
        }
    }

    fun assertEquals(expected: Double, actual: Double, epsilon: Double, message: String = "values differ") {
        if (kotlin.math.abs(expected - actual) > epsilon) {
            throw AssertionError("$message: expected <$expected> but was <$actual> (eps=$epsilon)")
        }
    }

    fun assertEquals(expected: Float, actual: Float, epsilon: Float = 1e-5f, message: String = "values differ") {
        if (kotlin.math.abs(expected - actual) > epsilon) {
            throw AssertionError("$message: expected <$expected> but was <$actual> (eps=$epsilon)")
        }
    }

    fun assertNear(expected: Float, actual: Float, epsilon: Float = 1e-5f, message: String = "values differ") =
        assertEquals(expected, actual, epsilon, message)

    fun assertNull(value: Any?, message: String = "expected null") {
        if (value != null) throw AssertionError("$message: was <$value>")
    }

    fun assertNotNull(value: Any?, message: String = "expected non-null") {
        if (value == null) throw AssertionError(message)
    }

    fun assertContains(haystack: String, needle: String, message: String = "string does not contain '$needle'") {
        if (!haystack.contains(needle)) throw AssertionError("$message: '$haystack'")
    }

    fun assertThrows(expected: Class<out Throwable>, block: () -> Unit): Throwable {
        try {
            block()
        } catch (t: Throwable) {
            if (expected.isInstance(t)) return t
            throw AssertionError("Expected ${expected.simpleName} but got ${t::class.simpleName}: ${t.message}")
        }
        throw AssertionError("Expected ${expected.simpleName} but nothing was thrown")
    }

    fun assertGreaterThan(actual: Float, threshold: Float, message: String = "expected > $threshold") {
        if (actual <= threshold) throw AssertionError("$message: was $actual")
    }

    fun assertLessThan(actual: Float, threshold: Float, message: String = "expected < $threshold") {
        if (actual >= threshold) throw AssertionError("$message: was $actual")
    }

    fun assertBetween(actual: Float, min: Float, max: Float, message: String = "out of range") {
        if (actual < min || actual > max) throw AssertionError("$message: $actual not in [$min, $max]")
    }

    fun assertArrayEquals(expected: FloatArray, actual: FloatArray, epsilon: Float = 1e-5f) {
        if (expected.size != actual.size) throw AssertionError("array size ${actual.size} != ${expected.size}")
        for (i in expected.indices) {
            if (kotlin.math.abs(expected[i] - actual[i]) > epsilon) {
                throw AssertionError("array[$i] expected ${expected[i]} but was ${actual[i]}")
            }
        }
    }

    fun <T> assertListEquals(expected: List<T>, actual: List<T>, message: String = "lists differ") {
        if (expected.size != actual.size) throw AssertionError("$message: size ${actual.size} != ${expected.size}")
        for (i in expected.indices) {
            if (expected[i] != actual[i]) throw AssertionError("$message: [$i] ${actual[i]} != ${expected[i]}")
        }
    }
}
