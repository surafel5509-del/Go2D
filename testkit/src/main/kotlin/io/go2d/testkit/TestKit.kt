package io.go2d.testkit

/**
 * Minimal, dependency-free test framework used by Go2D's module tests.
 *
 * The framework intentionally mirrors the shape of JUnit (`@Test`, assertions,
 * a reflective runner) so tests are familiar, but it has zero external
 * dependencies which allows the whole test suite to run on a bare JVM.
 *
 * Run: `io.go2d.testkit.TestRunner <fully.qualified.TestClass> [...]`
 * Exit code 0 when everything passed, 1 otherwise.
 */
@Target(AnnotationTarget.FUNCTION)
@Retention(AnnotationRetention.RUNTIME)
annotation class Go2DTest(val name: String = "")

@Target(AnnotationTarget.FUNCTION)
@Retention(AnnotationRetention.RUNTIME)
annotation class BeforeEach

@Target(AnnotationTarget.FUNCTION)
@Retention(AnnotationRetention.RUNTIME)
annotation class AfterEach

/** Thrown by assertion helpers. Carries a readable message for the report. */
class TestAssertionError(message: String) : AssertionError(message)

object Assert {
    fun isTrue(condition: Boolean, message: String = "expected condition to be true") {
        if (!condition) throw TestAssertionError(message)
    }

    fun assertTrue(condition: Boolean, message: String = "expected condition to be true") =
        isTrue(condition, message)

    fun isFalse(condition: Boolean, message: String = "expected condition to be false") {
        if (condition) throw TestAssertionError(message)
    }

    fun <T> assertEquals(expected: T, actual: T, message: String = "") {
        if (expected != actual) {
            val prefix = if (message.isEmpty()) "" else "$message: "
            throw TestAssertionError("${prefix}expected <$expected> but was <$actual>")
        }
    }

    fun <T> assertNotEquals(unexpected: T, actual: T, message: String = "") {
        if (unexpected == actual) {
            val prefix = if (message.isEmpty()) "" else "$message: "
            throw TestAssertionError("${prefix}did not expect <$actual>")
        }
    }

    fun <T> isNotNull(value: T?, message: String = "expected non-null value"): T =
        assertNotNull(value, message)

    fun <T> assertNotNull(value: T?, message: String = "expected non-null value"): T {
        if (value == null) throw TestAssertionError(message)
        return value
    }

    fun <T> assertNull(value: T?, message: String = "expected null but was <$value>") {
        if (value != null) throw TestAssertionError(message)
    }

    fun <T> assertSame(expected: T, actual: T, message: String = "") {
        if (expected !== actual) {
            val prefix = if (message.isEmpty()) "" else "$message: "
            throw TestAssertionError("${prefix}expected same instance")
        }
    }

    fun fail(message: String): Nothing = throw TestAssertionError(message)

    /** Asserts [actual] lies within [epsilon] of [expected] (floating point). */
    fun assertNear(expected: Double, actual: Double, message: String, epsilon: Double = 1e-6) =
        assertNear(expected, actual, epsilon, message)

    fun assertNear(expected: Double, actual: Double, epsilon: Double = 1e-6, message: String = "") {
        if (Math.abs(expected - actual) > epsilon) {
            val prefix = if (message.isEmpty()) "" else "$message: "
            throw TestAssertionError("${prefix}expected <$expected> ± <$epsilon> but was <$actual>")
        }
    }

    fun assertNear(expected: Float, actual: Float, message: String, epsilon: Float = 1e-4f) =
        assertNear(expected, actual, epsilon, message)

    fun assertNear(expected: Float, actual: Float, epsilon: Float = 1e-4f, message: String = "") {
        if (Math.abs(expected - actual) > epsilon) {
            val prefix = if (message.isEmpty()) "" else "$message: "
            throw TestAssertionError("${prefix}expected <$expected> ± <$epsilon> but was <$actual>")
        }
    }

    /** Asserts [block] throws an instance of [T] and returns it. */
    inline fun <reified T : Throwable> assertThrows(message: String = "", block: () -> Unit): T {
        try {
            block()
        } catch (t: Throwable) {
            if (t is T) return t
            throw TestAssertionError(
                (if (message.isEmpty()) "" else "$message: ") +
                    "expected ${T::class.simpleName} but was ${t::class.simpleName}: ${t.message}"
            )
        }
        throw TestAssertionError(
            (if (message.isEmpty()) "" else "$message: ") +
                "expected ${T::class.simpleName} but nothing was thrown"
        )
    }

    /** Asserts a collection contains [element]. */
    fun <T> assertContains(collection: Collection<T>, element: T, message: String = "") {
        if (!collection.contains(element)) {
            val prefix = if (message.isEmpty()) "" else "$message: "
            throw TestAssertionError("${prefix}expected to contain <$element>, was <$collection>")
        }
    }

    /** Asserts two collections contain the same elements regardless of order. */
    fun <T> assertSameElements(expected: Collection<T>, actual: Collection<T>, message: String = "") {
        val missing = expected.filterNot { actual.contains(it) }
        val extra = actual.filterNot { expected.contains(it) }
        if (missing.isNotEmpty() || extra.isNotEmpty()) {
            val prefix = if (message.isEmpty()) "" else "$message: "
            throw TestAssertionError("${prefix}missing=$missing extra=$extra")
        }
    }
}

/** Thrown when a test class cannot be instantiated or is malformed. */
class TestFrameworkException(message: String) : RuntimeException(message)
