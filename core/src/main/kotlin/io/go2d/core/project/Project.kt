package io.go2d.core.project

import io.go2d.core.animation.AnimationClip
import io.go2d.core.animation.AnimationTrack
import io.go2d.core.animation.InterpolationType
import io.go2d.core.animation.Keyframe
import io.go2d.core.events.Console
import io.go2d.core.math.ColorF
import io.go2d.core.particles.EmitterConfig
import io.go2d.core.particles.ColorStop
import io.go2d.core.scripting.ScriptGraph
import io.go2d.core.scripting.GraphEdge
import io.go2d.core.scripting.GraphNode
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Project data model, serialized with kotlinx-serialization.
 * File layout inside a project directory:
 *
 *   MyGame/
 *     project.json          <- ProjectManifest
 *     scenes/<name>.scene.json  <- SceneDocument
 *     assets/               <- imported assets
 *     scripts/              <- GoScript files + visual script graphs
 *     export/               <- build outputs
 */

@Serializable
data class ProjectManifest(
    val schemaVersion: Int = SCHEMA_VERSION,
    val name: String,
    val packageName: String = "io.go2d.game",
    val versionName: String = "0.1.0",
    val versionCode: Int = 1,
    val entryScene: String = "scenes/main.scene.json",
    val resolutionWidth: Int = 1280,
    val resolutionHeight: Int = 720,
    val pixelArt: Boolean = false,
    val targetFps: Int = 60,
    val orientation: String = "landscape", // landscape | portrait | sensor
    val qualityPreset: String = "medium",  // low | medium | high
    val gravityX: Float = 0f,
    val gravityY: Float = -9.8f,
    val fixedTimestep: Float = 1f / 60f,
    val backgroundColor: String = "#171A1F",
    val plugins: List<String> = emptyList(),
    val createdAtEpochMs: Long = 0L,
    val lastOpenedEpochMs: Long = 0L,
) {
    companion object {
        const val SCHEMA_VERSION = 3
    }
}

// ---------------------------------------------------------------------------
// Scene document (editor-facing, JSON round-trip)
// ---------------------------------------------------------------------------

@Serializable
data class TransformData(
    var x: Float = 0f,
    var y: Float = 0f,
    var rotation: Float = 0f,
    var scaleX: Float = 1f,
    var scaleY: Float = 1f,
)

@Serializable
data class SpriteData(
    var assetPath: String = "",
    var width: Float = 1f,
    var height: Float = 1f,
    var originX: Float = 0.5f,
    var originY: Float = 0.5f,
    var tint: String = "#FFFFFF",
    var layer: String = "DEFAULT",
    var zOrder: Int = 0,
    var flipX: Boolean = false,
    var flipY: Boolean = false,
    var visible: Boolean = true,
    var blend: String = "NORMAL",
)

@Serializable
data class BoxColliderData(
    var halfWidth: Float = 0.5f,
    var halfHeight: Float = 0.5f,
    var offsetX: Float = 0f,
    var offsetY: Float = 0f,
    var isTrigger: Boolean = false,
    var collisionLayer: Int = 1,
    var collisionMask: Int = -1,
)

@Serializable
data class CircleColliderData(
    var radius: Float = 0.5f,
    var offsetX: Float = 0f,
    var offsetY: Float = 0f,
    var isTrigger: Boolean = false,
    var collisionLayer: Int = 1,
    var collisionMask: Int = -1,
)

@Serializable
data class AnimatorData(
    var clipName: String = "",
    var playing: Boolean = false,
    var speed: Float = 1f,
    var loop: Boolean = true,
)

@Serializable
data class ScriptData(
    var scriptId: String = "",
    var enabled: Boolean = true,
    val properties: MutableMap<String, String> = mutableMapOf(),
)

@Serializable
data class ParticleEmitterData(
    var preset: String = "dust",
    var playing: Boolean = true,
    var burst: Boolean = false,
    var seed: Int = 0,
)

@Serializable
data class AudioSourceData(
    var clipPath: String = "",
    var volume: Float = 1f,
    var loop: Boolean = false,
    var playOnStart: Boolean = false,
    var spatial: Boolean = true,
)

@Serializable
data class HealthData(var current: Float = 100f, var max: Float = 100f)

@Serializable
data class ScoreData(var score: Int = 0)

@Serializable
data class ObjectDocument(
    val id: String,                       // stable id used by edges/prefabs
    var name: String = "Object",
    var parentId: String? = null,
    var prefabSource: String? = null,
    var transform: TransformData = TransformData(),
    var sprite: SpriteData? = null,
    var boxCollider: BoxColliderData? = null,
    var circleCollider: CircleColliderData? = null,
    var animator: AnimatorData? = null,
    var script: ScriptData? = null,
    var particleEmitter: ParticleEmitterData? = null,
    var audio: AudioSourceData? = null,
    var health: HealthData? = null,
    var score: ScoreData? = null,
    var tags: List<String> = emptyList(),
    var active: Boolean = true,
)

@Serializable
data class SceneDocument(
    val schemaVersion: Int = ProjectManifest.SCHEMA_VERSION,
    var name: String = "untitled",
    var gridSize: Float = 1f,
    var gridVisible: Boolean = true,
    var snapToGrid: Boolean = false,
    var backgroundColor: String = "#171A1F",
    val objects: MutableList<ObjectDocument> = mutableListOf(),
    val prefabInstances: MutableList<PrefabInstanceData> = mutableListOf(),
) {
    fun objectById(id: String): ObjectDocument? = objects.firstOrNull { it.id == id }
}

@Serializable
data class PrefabInstanceData(
    val prefabPath: String,
    var x: Float = 0f,
    var y: Float = 0f,
    var instanceId: String = "",
)

// ---------------------------------------------------------------------------
// Asset metadata (stored in assets/index.json)
// ---------------------------------------------------------------------------

@Serializable
data class AssetRecord(
    val path: String,
    val type: String,            // texture | sprite_sheet | sound | music | font | shader | material | prefab | particle | script | scene
    var displayName: String = "",
    var tags: List<String> = emptyList(),
    var folder: String = "/",
    var source: String = "imported", // imported | generated | template
    var license: String = "",
    var attribution: String = "",
    var width: Int = 0,
    var height: Int = 0,
    var durationSeconds: Float = 0f,
    var hash: String = "",
    var importedAtEpochMs: Long = 0L,
)

@Serializable
data class AssetIndex(
    val schemaVersion: Int = ProjectManifest.SCHEMA_VERSION,
    val assets: MutableList<AssetRecord> = mutableListOf(),
) {
    fun byFolder(folder: String): List<AssetRecord> = assets.filter { it.folder == folder }
    fun byType(type: String): List<AssetRecord> = assets.filter { it.type == type }
    fun search(query: String): List<AssetRecord> {
        val q = query.trim()
        if (q.isEmpty()) return assets.toList()
        return assets.filter {
            it.displayName.contains(q, true) ||
                it.path.contains(q, true) ||
                it.tags.any { t -> t.contains(q, true) }
        }
    }

    fun upsert(record: AssetRecord) {
        val idx = assets.indexOfFirst { it.path == record.path }
        if (idx >= 0) assets[idx] = record else assets += record
    }

    fun remove(path: String): Boolean = assets.removeAll { it.path == path }
}

// ---------------------------------------------------------------------------
// Animation document
// ---------------------------------------------------------------------------

@Serializable
data class KeyframeData(
    var time: Float = 0f,
    var value: Float = 0f,
    var easing: String = "linear",
    var interpolation: String = "LINEAR",
)

@Serializable
data class TrackData(
    var propertyPath: String = "",
    val keyframes: MutableList<KeyframeData> = mutableListOf(),
)

@Serializable
data class AnimationDocument(
    var name: String = "clip",
    var loop: Boolean = true,
    var duration: Float = 0f,
    val tracks: MutableList<TrackData> = mutableListOf(),
) {
    fun toClip(): AnimationClip {
        val clip = AnimationClip(name, loop, duration)
        tracks.forEach { td ->
            val track = AnimationTrack(td.propertyPath)
            td.keyframes.forEach { kf ->
                track.keyframes += Keyframe(
                    kf.time, kf.value, kf.easing,
                    runCatching { InterpolationType.valueOf(kf.interpolation) }
                        .getOrDefault(InterpolationType.LINEAR),
                )
            }
            clip.tracks += track
        }
        clip.recomputeDuration()
        return clip
    }

    companion object {
        fun fromClip(clip: AnimationClip): AnimationDocument {
            val doc = AnimationDocument(clip.name, clip.loop, clip.duration)
            clip.tracks.forEach { track ->
                val td = TrackData(track.propertyPath)
                track.keyframes.forEach { kf ->
                    td.keyframes += KeyframeData(kf.time, kf.value, kf.easing, kf.interpolation.name)
                }
                doc.tracks += td
            }
            return doc
        }
    }
}

// ---------------------------------------------------------------------------
// Visual script document
// ---------------------------------------------------------------------------

@Serializable
data class NodeData(
    var id: Int = 0,
    var type: String = "",
    var x: Float = 0f,
    var y: Float = 0f,
    val properties: MutableMap<String, String> = mutableMapOf(),
)

@Serializable
data class EdgeData(
    var fromNode: Int = 0,
    var fromPort: String = "",
    var toNode: Int = 0,
    var toPort: String = "",
)

@Serializable
data class VisualScriptDocument(
    var name: String = "script",
    val nodes: MutableList<NodeData> = mutableListOf(),
    val edges: MutableList<EdgeData> = mutableListOf(),
    val variables: MutableMap<String, String> = mutableMapOf(),
) {
    fun toGraph(): ScriptGraph {
        val g = ScriptGraph(name)
        nodes.forEach { n ->
            val node = g.addNode(n.type, n.x, n.y, n.id)
            n.properties.forEach { (k, v) -> node.properties[k] = v }
        }
        edges.forEach { e -> g.connect(e.fromNode, e.fromPort, e.toNode, e.toPort) }
        variables.forEach { (k, v) -> g.variables[k] = v }
        return g
    }

    companion object {
        fun fromGraph(graph: ScriptGraph): VisualScriptDocument {
            val doc = VisualScriptDocument(graph.name)
            graph.nodes.values.forEach { n ->
                doc.nodes += NodeData(
                    id = n.id, type = n.type, x = n.x, y = n.y,
                    properties = n.properties.mapValues { it.value.toString() }.toMutableMap(),
                )
            }
            graph.edges.forEach { e ->
                doc.edges += EdgeData(e.fromNode, e.fromPort, e.toNode, e.toPort)
            }
            graph.variables.forEach { (k, v) -> doc.variables[k] = v.toString() }
            return doc
        }
    }
}

// ---------------------------------------------------------------------------
// Particle document
// ---------------------------------------------------------------------------

@Serializable
data class ColorStopData(var time: Float = 0f, var r: Float = 1f, var g: Float = 1f, var b: Float = 1f, var a: Float = 1f)

@Serializable
data class ParticleDocument(
    var name: String = "preset",
    var maxParticles: Int = 256,
    var emissionRate: Float = 20f,
    var burstCount: Int = 0,
    var duration: Float = 0f,
    var prewarm: Boolean = false,
    var lifetimeMin: Float = 0.8f,
    var lifetimeMax: Float = 1.6f,
    var shape: String = "POINT",
    var shapeWidth: Float = 1f,
    var shapeHeight: Float = 1f,
    var radius: Float = 0.5f,
    var speedMin: Float = 1f,
    var speedMax: Float = 2f,
    var direction: Float = 90f,
    var spread: Float = 25f,
    var gravityX: Float = 0f,
    var gravityY: Float = -9.8f,
    var startSize: Float = 0.3f,
    var endSize: Float = 0.05f,
    var sizeCurve: String = "linear",
    var startRotation: Float = 0f,
    var rotationRandom: Boolean = true,
    var angularVelocityMin: Float = -90f,
    var angularVelocityMax: Float = 90f,
    val colorStops: MutableList<ColorStopData> = mutableListOf(),
    var additive: Boolean = false,
    var texture: String = "particle_default",
    var worldSpace: Boolean = true,
) {
    fun toConfig(): EmitterConfig = EmitterConfig().apply {
        maxParticles = this@ParticleDocument.maxParticles
        emissionRate = this@ParticleDocument.emissionRate
        burstCount = this@ParticleDocument.burstCount
        duration = this@ParticleDocument.duration
        prewarm = this@ParticleDocument.prewarm
        lifetimeMin = this@ParticleDocument.lifetimeMin
        lifetimeMax = this@ParticleDocument.lifetimeMax
        shape = runCatching { EmitterConfig.Shape.valueOf(this@ParticleDocument.shape) }
            .getOrDefault(EmitterConfig.Shape.POINT)
        shapeWidth = this@ParticleDocument.shapeWidth
        shapeHeight = this@ParticleDocument.shapeHeight
        radius = this@ParticleDocument.radius
        speedMin = this@ParticleDocument.speedMin
        speedMax = this@ParticleDocument.speedMax
        direction = this@ParticleDocument.direction
        spread = this@ParticleDocument.spread
        gravityX = this@ParticleDocument.gravityX
        gravityY = this@ParticleDocument.gravityY
        startSize = this@ParticleDocument.startSize
        endSize = this@ParticleDocument.endSize
        sizeCurve = this@ParticleDocument.sizeCurve
        startRotation = this@ParticleDocument.startRotation
        rotationRandom = this@ParticleDocument.rotationRandom
        angularVelocityMin = this@ParticleDocument.angularVelocityMin
        angularVelocityMax = this@ParticleDocument.angularVelocityMax
        colorStops.clear()
        this@ParticleDocument.colorStops.forEach {
            colorStops += ColorStop(it.time, ColorF(it.r, it.g, it.b, it.a))
        }
        additive = this@ParticleDocument.additive
        texture = this@ParticleDocument.texture
        worldSpace = this@ParticleDocument.worldSpace
    }

    companion object {
        fun fromConfig(name: String, c: EmitterConfig): ParticleDocument = ParticleDocument(
            name = name,
            maxParticles = c.maxParticles,
            emissionRate = c.emissionRate,
            burstCount = c.burstCount,
            duration = c.duration,
            prewarm = c.prewarm,
            lifetimeMin = c.lifetimeMin,
            lifetimeMax = c.lifetimeMax,
            shape = c.shape.name,
            shapeWidth = c.shapeWidth,
            shapeHeight = c.shapeHeight,
            radius = c.radius,
            speedMin = c.speedMin,
            speedMax = c.speedMax,
            direction = c.direction,
            spread = c.spread,
            gravityX = c.gravityX,
            gravityY = c.gravityY,
            startSize = c.startSize,
            endSize = c.endSize,
            sizeCurve = c.sizeCurve,
            startRotation = c.startRotation,
            rotationRandom = c.rotationRandom,
            angularVelocityMin = c.angularVelocityMin,
            angularVelocityMax = c.angularVelocityMax,
            colorStops = c.colorStops.map { ColorStopData(it.time, it.color.r, it.color.g, it.color.b, it.color.a) }
                .toMutableList(),
            additive = c.additive,
            texture = c.texture,
            worldSpace = c.worldSpace,
        )
    }
}

// ---------------------------------------------------------------------------
// JSON facade
// ---------------------------------------------------------------------------

/**
 * Single entry point for project JSON IO. Uses kotlinx-serialization with
 * pretty-printing so files stay diff-friendly in version control.
 */
object ProjectJson {
    val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        encodeDefaults = true
        explicitNulls = false
    }

    fun writeManifest(m: ProjectManifest): String = json.encodeToString(m)
    fun readManifest(s: String): ProjectManifest = decode(s)

    fun writeScene(s: SceneDocument): String = json.encodeToString(s)
    fun readScene(s: String): SceneDocument = decode(s)

    fun writeAssets(a: AssetIndex): String = json.encodeToString(a)
    fun readAssets(s: String): AssetIndex = decode(s)

    fun writeAnimation(a: AnimationDocument): String = json.encodeToString(a)
    fun readAnimation(s: String): AnimationDocument = decode(s)

    fun writeVisualScript(v: VisualScriptDocument): String = json.encodeToString(v)
    fun readVisualScript(s: String): VisualScriptDocument = decode(s)

    fun writeParticle(p: ParticleDocument): String = json.encodeToString(p)
    fun readParticle(s: String): ParticleDocument = decode(s)

    private inline fun <reified T> decode(s: String): T = try {
        json.decodeFromString(s)
    } catch (e: Exception) {
        Console.error("Failed to parse ${T::class.simpleName}: ${e.message}", "project")
        throw e
    }
}

/**
 * SceneDocument <-> runtime Scene conversion lives in :runtime (needs ECS
 * wiring); this object provides the pure-data operations used by both sides.
 */
object SceneDocumentOps {

    fun newObjectId(existing: Collection<String>): String {
        var i = 1
        while ("obj_$i" in existing) i++
        return "obj_$i"
    }

    fun addChild(doc: SceneDocument, parentId: String, childId: String) {
        val child = doc.objectById(childId) ?: return
        child.parentId?.let { old ->
            doc.objectById(old)?.let { /* removal handled below */ }
        }
        // Detach from previous parent's implicit list (children derived from parentId).
        child.parentId = parentId
    }

    fun childrenOf(doc: SceneDocument, objectId: String): List<ObjectDocument> =
        doc.objects.filter { it.parentId == objectId }

    fun roots(doc: SceneDocument): List<ObjectDocument> =
        doc.objects.filter { it.parentId == null }

    /** Deletes an object and its whole subtree. Returns deleted ids. */
    fun deleteSubtree(doc: SceneDocument, objectId: String): List<String> {
        val toDelete = ArrayDeque<String>()
        toDelete.addLast(objectId)
        val deleted = mutableListOf<String>()
        while (toDelete.isNotEmpty()) {
            val id = toDelete.removeFirst()
            childrenOf(doc, id).forEach { toDelete.addLast(it.id) }
            deleted += id
        }
        doc.objects.removeAll { it.id in deleted }
        return deleted
    }

    /** Detaches a subtree (children move up to the deleted node's parent). */
    fun deleteKeepChildren(doc: SceneDocument, objectId: String) {
        val node = doc.objectById(objectId) ?: return
        val newParent = node.parentId
        childrenOf(doc, objectId).forEach { it.parentId = newParent }
        doc.objects.removeAll { it.id == objectId }
    }

    fun duplicate(doc: SceneDocument, objectId: String, suffix: String = " (Copy)"): String? {
        val src = doc.objectById(objectId) ?: return null
        val idMap = LinkedHashMap<String, String>()
        val subtree = ArrayDeque<ObjectDocument>()
        subtree.addLast(src)
        val copies = mutableListOf<ObjectDocument>()
        while (subtree.isNotEmpty()) {
            val obj = subtree.removeFirst()
            val newId = newObjectId(doc.objects.map { it.id } + copies.map { it.id })
            idMap[obj.id] = newId
            val copy = obj.copy(
                id = newId,
                name = if (obj.id == objectId) obj.name + suffix else obj.name,
                parentId = obj.parentId?.let { idMap[it] }, // may be unresolved yet; fixed below
            )
            copies += copy
            childrenOf(doc, obj.id).forEach { subtree.addLast(it) }
        }
        // Fix parent links: children of copied nodes map through idMap.
        copies.forEach { c ->
            val srcObj = src.let { findOriginal(doc, idMap, c.id) }
            if (c.parentId != null && idMap.values.contains(c.parentId).not()) {
                // parent not in subtree -> attach to same parent as source
                c.parentId = srcObj?.parentId
            }
        }
        doc.objects += copies
        return idMap[objectId]
    }

    private fun findOriginal(doc: SceneDocument, idMap: Map<String, String>, newId: String): ObjectDocument? {
        val oldId = idMap.entries.firstOrNull { it.value == newId }?.key ?: return null
        return doc.objectById(oldId)
    }

    fun instantiatePrefab(doc: SceneDocument, prefabPath: String, x: Float, y: Float, instanceId: String): String {
        val id = newObjectId(doc.objects.map { it.id } + listOf(instanceId))
        val obj = ObjectDocument(
            id = id,
            name = prefabPath.substringAfterLast('/').removeSuffix(".prefab.json"),
            transform = TransformData(x = x, y = y),
            prefabSource = prefabPath,
        )
        doc.objects += obj
        doc.prefabInstances += PrefabInstanceData(prefabPath, x, y, id)
        return id
    }
}
