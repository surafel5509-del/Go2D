package com.go2d.test

import com.go2d.core.test.TestRegistry
import com.go2d.core.test.TestReport

/**
 * Entry point for the JVM verification pipeline (build-core.sh).
 *
 * Runs every registered [com.go2d.core.test.TestSuite] from :core and :engine,
 * prints a per-case report and exits non-zero if any case failed. This is the
 * "real" verification step: nothing here is a stub.
 */
fun main(args: Array<String>) {
    AllSuites.registerAll()
    val verbose = args.contains("-v") || args.contains("--verbose")
    println("==============================================================")
    println(" Go2D engine test suite")
    println("==============================================================")

    val started = System.nanoTime()
    val report: TestReport = TestRegistry.runAll()
    val elapsedMs = (System.nanoTime() - started) / 1_000_000.0

    TestRegistry.printReport(report, verbose)

    println("Time   : ${String.format("%.1f", elapsedMs)} ms")

    if (report.failed > 0) {
        println("RESULT : FAILED (${report.failed} case(s))")
        kotlin.system.exitProcess(1)
    } else {
        println("RESULT : PASSED")
    }
}
