package com.go2d.tools

import com.go2d.core.json.Json
import com.go2d.engine.assets.AssetDatabase
import com.go2d.engine.assets.AssetImporter
import com.go2d.engine.assets.AssetLibrary
import com.go2d.engine.assets.AssetLicense
import com.go2d.engine.assets.AssetType
import com.go2d.engine.assets.ImportSettings
import com.go2d.engine.audio.AudioSynth
import com.go2d.engine.audio.WavCodec
import com.go2d.engine.physics.BodyDef
import com.go2d.engine.physics.BodyType
import com.go2d.engine.physics.FixtureDef
import com.go2d.engine.physics.Shape
import com.go2d.engine.render.Light2D
import com.go2d.engine.render.LightType
import com.go2d.engine.render.TextureRegion
import com.go2d.engine.scene.LightComponent
import com.go2d.engine.scene.PhysicsBodyComponent
import com.go2d.engine.scene.Scene
import com.go2d.engine.scene.SceneSerializer
import com.go2d.engine.scene.SpriteComponent
import com.go2d.engine.script.NodeGraph
import com.go2d.engine.script.NodeInstance
import com.go2d.engine.script.Wire
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO

/**
 * Generates the sample asset bundle under a target directory: procedural PNG
 * textures, synthesized WAV sound effects, a starter scene and a starter
 * script, then imports everything into an [AssetLibrary] and writes an
 * attribution report.
 */
fun main(args: Array<String>) = runAssetGenerator(args)

/** Entry point body, callable from the `go2d` CLI. */
fun runAssetGenerator(args: Array<String>) {
    val root = File(args.getOrElse(0) { "samples" })
    val count = generate(root)
    println("Generated $count assets under ${root.absolutePath}")
}

fun generate(root: File): Int {
    root.mkdirs()
    val textures = File(root, "textures").apply { mkdirs() }
    val audio = File(root, "audio").apply { mkdirs() }
    val scenes = File(root, "scenes").apply { mkdirs() }
    val scripts = File(root, "scripts").apply { mkdirs() }

    var count = 0

    // --- Textures -----------------------------------------------------------
    writePng(File(textures, "hero.png"), 64, 64) { x, y ->
        val edge = x < 4 || y < 4 || x >= 60 || y >= 60
        if (edge) 0xFF000000.toInt() or (0xFF shl 24)
        else (0xFF shl 24) or (255 shl 16) or ((160 + x * 2) shl 8) or (60 + y)
    }
    count++
    writePng(File(textures, "ground.png"), 64, 64) { x, y ->
        val stripe = ((x / 8) + (y / 8)) % 2 == 0
        val c = if (stripe) 0x3E7D4F else 0x2F5E3B
        (0xFF shl 24) or (c shl 16) or (c shl 8) or c
    }
    count++
    writePng(File(textures, "particles.png"), 32, 32) { x, y ->
        val dx = x - 15.5f
        val dy = y - 15.5f
        val d = kotlin.math.sqrt(dx * dx + dy * dy) / 16f
        val a = (255f * (1f - d).coerceIn(0f, 1f)).toInt()
        (a shl 24) or (255 shl 16) or (220 shl 8) or 160
    }
    count++

    // --- Audio --------------------------------------------------------------
    val synth = AudioSynth
    for (name in listOf("blip", "jump", "pickup", "hit")) {
        val pcm = synth.clip(name, 22050)
        File(audio, "$name.wav").writeBytes(WavCodec.encode(pcm, 16))
        count++
    }
    val music = synth.musicLoop("ambient", 22050, bars = 2)
    File(audio, "ambient.wav").writeBytes(WavCodec.encode(music, 16))
    count++

    // --- Scene --------------------------------------------------------------
    val scene = Scene("Sample Level")
    scene.author = "Go2D"
    scene.description = "Starter scene produced by the Go2D asset generator."
    scene.gravity.set(0f, -20f)
    val ground = scene.createNode("Ground")
    ground.addComponent(
        SpriteComponent(
            textureId = "textures/ground.png",
            region = TextureRegion.full("textures/ground.png", 200, 12),
            width = 200f, height = 12f
        )
    )
    ground.addComponent(PhysicsBodyComponent().also { c ->
        c.bodyDef.type = BodyType.STATIC
        c.fixtureDefs.add(FixtureDef().also { it.shape = Shape.box(100f, 6f) })
    })
    ground.transform.position.set(0f, -6f)
    val player = scene.createNode("Player")
    player.addComponent(
        SpriteComponent(
            textureId = "textures/hero.png",
            region = TextureRegion.full("textures/hero.png", 16, 16),
            width = 16f, height = 16f
        )
    )
    player.addComponent(PhysicsBodyComponent().also { c ->
        c.bodyDef.type = BodyType.DYNAMIC
        c.fixtureDefs.add(FixtureDef().also {
            it.shape = Shape.circle(8f); it.density = 1f; it.restitution = 0.2f
        })
    })
    player.transform.position.set(0f, 12f)
    val lamp = scene.createNode("Lamp", player)
    lamp.addComponent(LightComponent(light = Light2D("lamp", "Lamp", LightType.POINT).also {
        it.range = 140f
    }))
    File(scenes, "sample.go2d.scene").writeText(Json.pretty(SceneSerializer.serializeScene(scene)))
    count++

    // --- Script -------------------------------------------------------------
    val graph = NodeGraph("sample", "Counter")
    graph.addNode(NodeInstance("update", "event.Update"))
    graph.addNode(NodeInstance("inc", "var.Increment").also { it.setInput("name", "ticks") })
    graph.addWire(Wire("w1", "update", "execOut", "inc", "execIn").also { it.isExecution = true })
    File(scripts, "counter.go2d.script").writeText(Json.pretty(graph.serialize()))
    count++

    // --- Import into a library ---------------------------------------------
    val library = AssetLibrary(File(root, "library").absolutePath)
    val importer = AssetImporter(library.database)
    val settings = ImportSettings().also {
        it.targetFolder = ""
        it.license = AssetLicense.CC0
        it.author = "Go2D"
    }
    val files = listOf(
        File(textures, "hero.png"), File(textures, "ground.png"), File(textures, "particles.png"),
        File(audio, "blip.wav"), File(audio, "jump.wav"), File(audio, "pickup.wav"),
        File(audio, "hit.wav"), File(audio, "ambient.wav"),
        File(scenes, "sample.go2d.scene"), File(scripts, "counter.go2d.script")
    )
    var imported = 0
    for (f in files) {
        val result = importer.import(f, settings)
        if (result.success) imported++ else println("  ! ${f.name}: ${result.errors}")
    }
    library.save()
    File(root, "ATTRIBUTIONS.md").writeText(library.database.attributionReport())
    println("  imported $imported/${files.size} files, types=${library.allTypes().size}")

    return count + imported
}

/** Minimal procedural PNG writer (no external dependencies). */
private fun writePng(file: File, width: Int, height: Int, color: (Int, Int) -> Int) {
    val image = BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB)
    for (y in 0 until height) {
        for (x in 0 until width) {
            image.setRGB(x, y, color(x, y))
        }
    }
    ImageIO.write(image, "png", file)
}
