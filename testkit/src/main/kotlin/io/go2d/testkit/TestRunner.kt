package io.go2d.testkit

import kotlin.reflect.full.declaredFunctions
import kotlin.reflect.full.findAnnotation
import kotlin.reflect.full.primaryConstructor

/**
 * Reflective test runner. Discovers `@Go2DTest` functions on each class,
 * runs `@BeforeEach` / `@AfterEach` around them, and prints a report.
 *
 * Usage:
 *   java -cp ... io.go2d.testkit.TestRunner io.go2d.core.SomeTest [...]
 * or with a class name prefix to discover all matching test classes:
 *   java -cp ... io.go2d.testkit.TestRunner --scan io.go2d.core
 */
data class TestResult(
    val className: String,
    val testName: String,
    val passed: Boolean,
    val durationMs: Long,
    val failure: Throwable?,
)

class TestRunnerReport(val results: List<TestResult>) {
    val passedCount: Int get() = results.count { it.passed }
    val failedCount: Int get() = results.count { !it.passed }
    val totalDurationMs: Long get() = results.sumOf { it.durationMs }
    val allPassed: Boolean get() = results.isNotEmpty() && failedCount == 0

    fun render(): String = buildString {
        appendLine()
        appendLine("==================== Go2D Test Report ====================")
        for (r in results) {
            val status = if (r.passed) "PASS" else "FAIL"
            appendLine(String.format("  [%s] %s.%s (%d ms)", status, r.className, r.testName, r.durationMs))
            if (!r.passed && r.failure != null) {
                appendLine("         ${r.failure::class.simpleName}: ${r.failure.message}")
                r.failure.stackTrace.take(6).forEach { appendLine("           at $it") }
            }
        }
        appendLine("---------------------------------------------------------")
        appendLine(
            "  ${passedCount} passed, $failedCount failed, " +
                "${results.size} total in ${totalDurationMs} ms"
        )
        appendLine("=========================================================")
    }
}

object TestRunner {

    fun run(classes: List<Class<*>>): TestRunnerReport {
        val results = mutableListOf<TestResult>()
        for (cls in classes) {
            results += runClass(cls)
        }
        return TestRunnerReport(results)
    }

    fun runClass(cls: Class<*>): List<TestResult> {
        val kClass = cls.kotlin
        val testFns = kClass.declaredFunctions
            .filter { it.findAnnotation<Go2DTest>() != null }
            .sortedBy { it.name }
        if (testFns.isEmpty()) return emptyList()

        val beforeFns = kClass.declaredFunctions.filter { it.findAnnotation<BeforeEach>() != null }
        val afterFns = kClass.declaredFunctions.filter { it.findAnnotation<AfterEach>() != null }

        val results = mutableListOf<TestResult>()
        for (fn in testFns) {
            val instance = instantiate(cls)
            var failure: Throwable? = null
            val start = System.nanoTime()
            try {
                beforeFns.forEach { it.call(instance) }
                fn.call(instance)
            } catch (t: Throwable) {
                failure = unwrap(t)
            } finally {
                try {
                    afterFns.forEach { it.call(instance) }
                } catch (t: Throwable) {
                    if (failure == null) failure = unwrap(t)
                }
            }
            val durationMs = (System.nanoTime() - start) / 1_000_000
            results += TestResult(
                className = cls.name,
                testName = fn.findAnnotation<Go2DTest>()?.name?.takeIf { it.isNotEmpty() } ?: fn.name,
                passed = failure == null,
                durationMs = durationMs,
                failure = failure,
            )
        }
        return results
    }

    private fun instantiate(cls: Class<*>): Any {
        val kClass = cls.kotlin
        val ctor = kClass.primaryConstructor
            ?: throw TestFrameworkException("Test class ${cls.name} needs a no-arg constructor")
        return ctor.callBy(emptyMap())
    }

    private fun unwrap(t: Throwable): Throwable {
        // InvocationTargetException wraps the real assertion error.
        var cur = t
        var guard = 0
        while (cur is java.lang.reflect.InvocationTargetException && cur.targetException != null && guard++ < 8) {
            cur = cur.targetException
        }
        return cur
    }

    /** Entry point: explicit class names or --scan <package prefix>. */
    @JvmStatic
    fun main(args: Array<String>) {
        require(args.isNotEmpty()) {
            "Usage: TestRunner <TestClass> [...] | TestRunner --scan <package.prefix>"
        }
        val classes = mutableListOf<Class<*>>()
        if (args[0] == "--scan") {
            require(args.size >= 2) { "--scan requires a package prefix" }
            classes += discover(args[1])
        } else {
            args.forEach { classes += Class.forName(it) }
        }
        require(classes.isNotEmpty()) { "No test classes found" }

        val report = run(classes)
        println(report.render())
        kotlin.system.exitProcess(if (report.allPassed) 0 else 1)
    }

    /**
     * Scans the compiled output directory of the current class loader for
     * classes under [packagePrefix] whose names end with "Test".
     */
    fun discover(packagePrefix: String): List<Class<*>> {
        val prefixPath = packagePrefix.replace('.', '/')
        val roots = System.getProperty("java.class.path", "").split(System.getProperty("path.separator"))
        val found = linkedSetOf<Class<*>>()
        for (root in roots) {
            val dir = java.io.File(root, prefixPath)
            if (!dir.isDirectory) continue
            dir.walkTopDown()
                .filter { it.isFile && it.extension == "class" && !it.name.contains('$') }
                .forEach { file ->
                    val rel = file.relativeTo(java.io.File(root)).path
                        .removeSuffix(".class")
                        .replace(java.io.File.separatorChar, '.')
                    if (rel.startsWith(packagePrefix) && rel.endsWith("Test")) {
                        try {
                            found += Class.forName(rel)
                        } catch (_: Throwable) {
                            // Ignore classes that fail to load (e.g. missing deps).
                        }
                    }
                }
        }
        return found.toList()
    }
}
