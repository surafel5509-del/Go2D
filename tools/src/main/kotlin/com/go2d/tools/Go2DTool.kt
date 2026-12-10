package com.go2d.tools

import com.go2d.core.Go2D

/**
 * Command line entry point for the Go2D tooling module.
 *
 * Usage:
 *   go2d demo                 run the headless engine smoke test
 *   go2d assets [dir]         generate the sample asset bundle (default: samples)
 *   go2d info                 print engine capabilities
 */
fun main(args: Array<String>) {
    when (args.firstOrNull()?.lowercase()) {
        "demo" -> mainDemo()
        "assets" -> mainAssets(args.getOrElse(1) { "samples" })
        "info" -> printInfo()
        else -> {
            printUsage(args.firstOrNull())
            kotlin.system.exitProcess(if (args.isEmpty()) 0 else 2)
        }
    }
}

private fun mainDemo() = runHeadlessDemo()

private fun mainAssets(dir: String) = runAssetGenerator(arrayOf(dir))

private fun printInfo() {
    println("Go2D ${Go2D.VERSION} tooling")
    println("image formats : ${Go2D.SUPPORTED_IMAGE_EXTENSIONS.joinToString(", ")}")
    println("audio formats : ${Go2D.SUPPORTED_AUDIO_EXTENSIONS.joinToString(", ")}")
    println("font formats  : ${Go2D.SUPPORTED_FONT_EXTENSIONS.joinToString(", ")}")
    println("vector formats: ${Go2D.SUPPORTED_VECTOR_EXTENSIONS.joinToString(", ")}")
    println("shader presets: ${com.go2d.engine.render.ShaderLibrary.presets.size}")
    println("script nodes : ${com.go2d.engine.script.BuiltinNodes.all().size}")
    println("scene format : ${com.go2d.engine.scene.SceneSerializer.SCENE_FORMAT}")
}

private fun printUsage(command: String?) {
    if (command != null) println("Unknown command: $command")
    println(
        """
        Usage: go2d <command> [args]

        Commands:
          demo              Run the headless engine smoke test
          assets [dir]      Generate the sample asset bundle
          info              Print engine capabilities
        """.trimIndent()
    )
}
