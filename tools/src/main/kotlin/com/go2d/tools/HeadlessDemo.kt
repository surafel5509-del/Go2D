package com.go2d.tools

import com.go2d.core.json.Json
import com.go2d.core.math.Color
import com.go2d.core.math.Vector2
import com.go2d.engine.animation.AnimationClip
import com.go2d.engine.animation.FloatInterpolator
import com.go2d.engine.animation.Track
import com.go2d.engine.physics.BodyDef
import com.go2d.engine.physics.BodyType
import com.go2d.engine.physics.FixtureDef
import com.go2d.engine.physics.Shape
import com.go2d.engine.render.Camera2D
import com.go2d.engine.render.Light2D
import com.go2d.engine.render.LightType
import com.go2d.engine.render.ParticleEmitterConfig
import com.go2d.engine.scene.LightComponent
import com.go2d.engine.scene.ParticleComponent
import com.go2d.engine.scene.PhysicsBodyComponent
import com.go2d.engine.scene.Scene
import com.go2d.engine.scene.SceneRenderer
import com.go2d.engine.scene.SpriteComponent
import com.go2d.engine.script.NodeGraph
import com.go2d.engine.script.NodeInstance
import com.go2d.engine.script.Wire

/**
 * Headless end-to-end smoke test: builds a small platformer scene, simulates
 * it, renders it through [SceneRenderer] and prints a report. Exits non-zero
 * if any invariant breaks, so it doubles as a CI gate.
 */
fun main() = runHeadlessDemo()

/** Entry point body, callable from the `go2d` CLI. */
fun runHeadlessDemo() {
    val scene = buildScene()
    val camera = Camera2D(320f, 180f)
    camera.position.set(0f, 60f)
    val renderer = SceneRenderer(scene, camera = camera)

    val frames = 600
    val dt = 1f / 60f
    var firstFrame = ""
    var lastFrame = ""
    for (i in 0 until frames) {
        renderer.update(dt)
        val frame = renderer.render()
        if (i == 0) firstFrame = frame.stats()
        lastFrame = frame.stats()
        // Keep the camera glued to the player.
        scene.findNode("Player")?.let { camera.follow(it.worldPosition(Vector2()), dt) }
    }

    val player = scene.findNode("Player")
    val body = player?.getComponent<PhysicsBodyComponent>(PhysicsBodyComponent.TYPE)?.body
    val script = scene.scriptRuntime.instances.firstOrNull()
    val scriptTicks = (script?.getVariablePublic("ticks") as? Number)?.toInt() ?: -1

    println("=== Go2D headless demo ===")
    println("scene          : ${scene.name}")
    println("nodes          : ${scene.root.descendants().size}")
    println("physics bodies : ${scene.physicsWorld.bodies.size}")
    println("contacts       : ${scene.physicsWorld.activeContacts}")
    println("lights         : ${scene.lightSystem.lightCount()}")
    println("particle emit. : ${scene.particleSystem.emitters.size} (active ${scene.particleSystem.totalActive})")
    println("script ticks   : $scriptTicks")
    println("player y       : ${body?.position?.y}")
    println("frame 0        : $firstFrame")
    println("frame ${frames - 1}      : $lastFrame")

    val problems = ArrayList<String>()
    if (scene.physicsWorld.bodies.size < 2) problems += "expected at least 2 physics bodies"
    if (scene.lightSystem.lightCount() < 1) problems += "expected at least one light"
    if (scene.particleSystem.emitters.size < 1) problems += "expected at least one emitter"
    if (scriptTicks < frames) problems += "script update chain did not run every frame ($scriptTicks/$frames)"
    if (body == null || body.position.y > 12f) problems += "player did not fall under gravity"
    if (body != null && body.position.y < -50f) problems += "player fell through the world"
    if (renderer.lastFrame?.drawCalls.isNullOrEmpty()) problems += "renderer produced no draw calls"

    if (problems.isEmpty()) {
        println("RESULT         : OK")
    } else {
        println("RESULT         : FAILED")
        for (p in problems) println("  - $p")
        kotlin.system.exitProcess(1)
    }
}

/** Builds the demo scene: ground, player, lamp, particles and a script. */
fun buildScene(): Scene {
    val scene = Scene("HeadlessDemo")
    scene.author = "Go2D"
    scene.backgroundColor = Color(0.08f, 0.09f, 0.14f, 1f)
    scene.gravity.set(0f, -20f)

    // Ground.
    val ground = scene.createNode("Ground")
    ground.addComponent(SpriteComponent(textureId = "ground.png", width = 400f, height = 24f).also {
        it.color = Color(0.25f, 0.55f, 0.35f, 1f)
    })
    ground.addComponent(PhysicsBodyComponent().also { c ->
        c.bodyDef.type = BodyType.STATIC
        c.fixtureDefs.add(FixtureDef().also {
            it.shape = Shape.box(200f, 12f)
            it.friction = 0.8f
        })
    })
    ground.transform.position.set(0f, -12f)

    // Player.
    val player = scene.createNode("Player")
    player.addComponent(SpriteComponent(textureId = "hero.png", width = 16f, height = 16f).also {
        it.color = Color(0.95f, 0.8f, 0.25f, 1f)
    })
    player.addComponent(PhysicsBodyComponent().also { c ->
        c.bodyDef.type = BodyType.DYNAMIC
        c.fixtureDefs.add(FixtureDef().also {
            it.shape = Shape.circle(8f)
            it.density = 1f
            it.restitution = 0.2f
            it.friction = 0.6f
        })
    })
    player.transform.position.set(0f, 20f)

    // Lamp.
    val lamp = scene.createNode("Lamp", player)
    lamp.addComponent(LightComponent(light = Light2D("lamp", "Lamp", LightType.POINT).also {
        it.range = 120f
        it.color = Color(1f, 0.9f, 0.6f, 1f)
        it.intensity = 1.2f
    }))

    // Particles.
    val fx = scene.createNode("FX", player)
    fx.addComponent(ParticleComponent(config = ParticleEmitterConfig.preset("smoke"), autoplay = true))

    // Script: counts update frames.
    val graph = NodeGraph("demo", "Counter")
    graph.addNode(NodeInstance("update", "event.Update"))
    graph.addNode(NodeInstance("inc", "var.Increment").also { it.setInput("name", "ticks") })
    graph.addWire(Wire("w1", "update", "execOut", "inc", "execIn").also { it.isExecution = true })
    val instance = scene.scriptRuntime.create(graph)
    instance.start()

    // A little animation data so the clip pipeline is exercised too.
    val clip = AnimationClip("idle", 1f)
    clip.addTrack(Track<Float>("glow", FloatInterpolator).also {
        it.add(0f, 0.2f); it.add(0.5f, 1f); it.add(1f, 0.2f)
    })
    check(clip.sample(0.5f)["glow"] == 1f) { "animation clip sampling failed" }
    check(Json.parseObject(Json.stringify(clip.serialize())).str("name") == "idle")

    return scene
}
