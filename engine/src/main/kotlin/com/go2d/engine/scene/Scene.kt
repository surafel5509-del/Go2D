package com.go2d.engine.scene

import com.go2d.core.math.Color
import com.go2d.core.math.Vector2
import com.go2d.core.util.Logger
import com.go2d.engine.assets.AssetLibrary
import com.go2d.engine.audio.AudioEngine
import com.go2d.engine.physics.PhysicsWorld
import com.go2d.engine.render.Light2D
import com.go2d.engine.render.LightSystem
import com.go2d.engine.render.LightType
import com.go2d.engine.render.Occluder2D
import com.go2d.engine.render.ParticleSystem
import com.go2d.engine.render.QualityProfile
import com.go2d.engine.script.ScriptHost
import com.go2d.engine.script.ScriptRuntime

/**
 * A scene: node tree + physics world + lighting + particles + scripts + audio.
 * Scenes are serialized as `.go2d.scene` JSON and instantiated as prefabs.
 */
class Scene(var name: String = "Scene") {
    val root: Node = Node.create("root")
    val physicsWorld: PhysicsWorld = PhysicsWorld()
    val lightSystem: LightSystem = LightSystem()
    val particleSystem: ParticleSystem = ParticleSystem()
    val scriptRuntime: ScriptRuntime = ScriptRuntime()

    var backgroundColor: Color = Color(0.05f, 0.05f, 0.09f, 1f)
    var qualityProfile: QualityProfile = QualityProfile.MEDIUM
    var timeScale: Float = 1f
    var gravity: Vector2 = Vector2(0f, -9.81f)
    var assetLibrary: AssetLibrary? = null
    var audioEngine: AudioEngine? = null
    var mainCameraId: Long = -1
    var mainCameraNode: Node? = null
    var active: Boolean = true
    var scriptHost: ScriptHost = object : ScriptHost {}
    var version: Int = 1
    var description: String = ""
    var author: String = ""
    var tags: LinkedHashSet<String> = LinkedHashSet()

    init {
        root.scene = this
        physicsWorld.def.gravity.set(gravity)
    }

    fun attach(node: Node, parent: Node = root): Node {
        parent.addChild(node)
        attachRecursive(node)
        return node
    }

    private fun attachRecursive(node: Node) {
        node.scene = this
        for (child in node.children) attachRecursive(child)
    }

    fun detach(node: Node) {
        node.detachFromParent()
        detachRecursive(node)
    }

    private fun detachRecursive(node: Node) {
        node.scene = null
        for (child in node.children) detachRecursive(child)
    }

    fun createNode(name: String, parent: Node = root): Node {
        val node = Node.create(name)
        attach(node, parent)
        return node
    }

    fun findNode(name: String): Node? = root.findByName(name)
    fun findById(id: Long): Node? = root.findById(id)
    fun find(path: String): Node? = root.find(path)

    fun nodesWithComponent(type: String): List<Node> {
        val out = ArrayList<Node>()
        root.collectByType(type, out)
        return out
    }

    fun update(dt: Float) {
        if (!active) return
        val scaled = dt * timeScale
        // Refresh world transforms first so components (lights, cameras,
        // physics bodies, sprites) read this frame's hierarchy.
        root.updateWorldTransform(true)
        root.update(scaled)
        physicsWorld.step(scaled)
        particleSystem.update(scaled)
        syncLights()
        lightSystem.update(scaled)
        scriptRuntime.update(scaled)
    }

    private fun syncLights() {
        lightSystem.clearLights()
        lightSystem.clearOccluders()
        val lights = nodesWithComponent(LightComponent.TYPE)
        for (n in lights) {
            val c = n.getComponent<LightComponent>(LightComponent.TYPE) ?: continue
            if (!c.light.enabled) continue
            lightSystem.addLight(c.light.copy())
        }
        val occluders = nodesWithComponent(OccluderComponent.TYPE)
        for (n in occluders) {
            val c = n.getComponent<OccluderComponent>(OccluderComponent.TYPE) ?: continue
            if (!c.enabled) continue
            val occ = Occluder2D(c.hashCode().toString(), ArrayList(), c.enabled, c.castShadows, c.twoSided)
            val matrix = n.worldMatrix
            val tmp = Vector2()
            for (p in c.points) {
                matrix.transform(p, tmp)
                occ.addPoint(tmp.x, tmp.y)
            }
            lightSystem.addOccluder(occ)
        }
    }

    /** Updates audio sources/listener. */
    fun updateAudio(dt: Float, listenerNode: Node? = null) {
        val engine = audioEngine ?: return
        val listenerPos = listenerNode?.worldPosition(Vector2()) ?: Vector2()
        engine.update(dt, listenerPos)
        for (n in nodesWithComponent(AudioSourceComponent.TYPE)) {
            val c = n.getComponent<AudioSourceComponent>(AudioSourceComponent.TYPE) ?: continue
            if (c.handle == null && c.autoplay) {
                val pos = n.worldPosition(Vector2())
                c.handle = engine.play(c.soundId, com.go2d.engine.audio.AudioOptions(
                    volume = c.volume, pitch = c.pitch, pan = c.pan, loop = c.loop,
                    busName = c.bus, positional = c.spatial, position = pos,
                    minDistance = c.minDistance, maxDistance = c.maxDistance
                ))
            }
        }
    }

    /** Picks the active camera (highest priority, or mainCameraNode). */
    fun activeCameraNode(): Node? {
        mainCameraNode?.let { if (it.active) return it }
        val cameras = nodesWithComponent(CameraComponent.TYPE)
        if (cameras.isEmpty()) return null
        var best = cameras[0]
        var bestPriority = Int.MIN_VALUE
        for (n in cameras) {
            val c = n.getComponent<CameraComponent>(CameraComponent.TYPE) ?: continue
            if (c.priority > bestPriority) { bestPriority = c.priority; best = n }
        }
        return best
    }

    fun setMainCamera(node: Node?) {
        mainCameraNode = node
        mainCameraId = node?.id ?: -1
    }

    fun clear() {
        root.children.clear()
        physicsWorld.clear()
        particleSystem.clear()
        scriptRuntime.clear()
        lightSystem.clearLights()
        lightSystem.clearOccluders()
    }

    fun stats(): String = "Scene('$name', nodes=${root.descendants().size + 1}, bodies=${physicsWorld.bodies.size}, " +
        "lights=${lightSystem.lightCount()}, emitters=${particleSystem.emitters.size})"
}
