package com.go2d.engine.scene

import com.go2d.core.json.JsonValue
import com.go2d.core.json.put
import com.go2d.core.math.Color
import com.go2d.core.math.MathUtils
import com.go2d.core.math.Rect
import com.go2d.core.math.Vector2
import com.go2d.engine.animation.AnimationStateMachine
import com.go2d.engine.animation.SpriteSheet
import com.go2d.engine.animation.SpriteSheetAnimation
import com.go2d.engine.physics.Body
import com.go2d.engine.physics.BodyDef
import com.go2d.engine.physics.FixtureDef
import com.go2d.engine.physics.PhysicsWorld
import com.go2d.engine.physics.Shape
import com.go2d.engine.render.BlendMode
import com.go2d.engine.render.Camera2D
import com.go2d.engine.render.Light2D
import com.go2d.engine.render.LightType
import com.go2d.engine.render.ParticleEmitter
import com.go2d.engine.render.ParticleEmitterConfig
import com.go2d.engine.render.TextureRegion
import com.go2d.engine.render.TileMap

/** Base component contract. */
interface Component {
    val type: String
    fun onAdd(node: Node) {}
    fun onRemove(node: Node) {}
    fun update(node: Node, dt: Float) {}
    fun copy(): Component
    fun serialize(): JsonValue.Obj = JsonValue.Obj().apply { this.put("type", type) }
}

// ---------------------------------------------------------------------------
// Sprite
// ---------------------------------------------------------------------------

class SpriteComponent(
    var textureId: String = "",
    var region: TextureRegion = TextureRegion.full(""),
    var color: Color = Color.WHITE.clone(),
    var opacity: Float = 1f,
    var flipX: Boolean = false,
    var flipY: Boolean = false,
    var shaderId: String = "sprite",
    var materialId: String = "",
    var blendMode: BlendMode = BlendMode.NORMAL,
    var sortOrder: Int = 0,
    var normalMapId: String = "",
    var emission: Float = 0f,
    var width: Float = 32f,
    var height: Float = 32f,
    var originX: Float = 0.5f,
    var originY: Float = 0.5f,
    var rotationDeg: Float = 0f,
    var visible: Boolean = true,
    var useRegionSize: Boolean = true
) : Component {
    override val type: String get() = TYPE

    fun worldBounds(node: Node, out: Rect): Rect {
        // A region only carries real dimensions when it points at a texture;
        // untextured regions (regionWidth == 1) fall back to the component size.
        val hasRegionSize = useRegionSize && region.textureId.isNotEmpty() && region.width > 0
        val w = if (hasRegionSize) region.width.toFloat() else width
        val h = if (hasRegionSize) region.height.toFloat() else height
        val pos = node.worldPosition(Vector2())
        val left = pos.x - w * originX
        val top = pos.y - h * originY
        return out.set(left, top, w, h)
    }

    override fun update(node: Node, dt: Float) {}

    override fun copy(): Component = SpriteComponent(
        textureId, region.clone(), color.clone(), opacity, flipX, flipY, shaderId, materialId,
        blendMode, sortOrder, normalMapId, emission, width, height, originX, originY,
        rotationDeg, visible, useRegionSize
    )

    override fun serialize(): JsonValue.Obj = JsonValue.Obj().apply {
        this.put("type", type)
        this.put("textureId", textureId)
        this.put("region", region.serialize())
        this.put("color", color.toArgb())
        this.put("opacity", opacity)
        this.put("flipX", flipX); this.put("flipY", flipY)
        this.put("shaderId", shaderId); this.put("materialId", materialId)
        this.put("blendMode", blendMode.name)
        this.put("sortOrder", sortOrder)
        this.put("normalMapId", normalMapId)
        this.put("emission", emission)
        this.put("width", width); this.put("height", height)
        this.put("originX", originX); this.put("originY", originY)
        this.put("rotationDeg", rotationDeg)
        this.put("visible", visible)
        this.put("useRegionSize", useRegionSize)
    }

    companion object {
        const val TYPE = "sprite"

        fun deserialize(obj: JsonValue.Obj): SpriteComponent {
            val c = SpriteComponent()
            c.textureId = obj.str("textureId") ?: ""
            TextureRegion.deserialize(obj.obj("region"))?.let { c.region = it }
            // Older scenes stored an empty textureId on the region; keep the
            // batcher's texture key in sync with the component.
            if (c.region.textureId.isEmpty() && c.textureId.isNotEmpty()) {
                c.region.textureId = c.textureId
            }
            obj.int("color")?.let { c.color = Color.fromArgb(it) }
            c.opacity = obj.num("opacity")?.toFloat() ?: 1f
            c.flipX = obj.bool("flipX") ?: false
            c.flipY = obj.bool("flipY") ?: false
            c.shaderId = obj.str("shaderId") ?: "sprite"
            c.materialId = obj.str("materialId") ?: ""
            c.blendMode = BlendMode.fromName(obj.str("blendMode") ?: "NORMAL")
            c.sortOrder = obj.int("sortOrder") ?: 0
            c.normalMapId = obj.str("normalMapId") ?: ""
            c.emission = obj.num("emission")?.toFloat() ?: 0f
            c.width = obj.num("width")?.toFloat() ?: 32f
            c.height = obj.num("height")?.toFloat() ?: 32f
            c.originX = obj.num("originX")?.toFloat() ?: 0.5f
            c.originY = obj.num("originY")?.toFloat() ?: 0.5f
            c.rotationDeg = obj.num("rotationDeg")?.toFloat() ?: 0f
            c.visible = obj.bool("visible") ?: true
            c.useRegionSize = obj.bool("useRegionSize") ?: true
            return c
        }
    }
}

// ---------------------------------------------------------------------------
// Camera
// ---------------------------------------------------------------------------

class CameraComponent(
    var camera: Camera2D = Camera2D(1280f, 720f),
    var followTarget: Node? = null,
    var priority: Int = 0,
    var viewportMode: com.go2d.engine.render.ViewportMode = com.go2d.engine.render.ViewportMode.FIT,
    var clearColor: Color = Color(0.05f, 0.05f, 0.09f, 1f),
    var useClearColor: Boolean = true,
    var orthographic: Boolean = true,
    var postPipelineId: String = "default"
) : Component {
    override val type: String get() = TYPE

    override fun update(node: Node, dt: Float) {
        val target = followTarget ?: return
        val p = target.worldPosition(Vector2())
        camera.follow(p, dt)
    }

    override fun copy(): Component = CameraComponent(
        camera.copy(), followTarget, priority, viewportMode, clearColor.clone(),
        useClearColor, orthographic, postPipelineId
    )

    companion object {
        const val TYPE = "camera"
    }
}

// ---------------------------------------------------------------------------
// Lighting
// ---------------------------------------------------------------------------

class LightComponent(
    var light: Light2D = Light2D(),
    var followNode: Boolean = true,
    var offset: Vector2 = Vector2()
) : Component {
    override val type: String get() = TYPE

    override fun update(node: Node, dt: Float) {
        if (followNode) {
            val p = node.worldPosition(Vector2())
            light.position.set(p.x + offset.x, p.y + offset.y)
        }
    }

    override fun copy(): Component = LightComponent(light.copy(), followNode, offset.clone())

    companion object {
        const val TYPE = "light"
    }
}

class OccluderComponent(
    var points: ArrayList<Vector2> = ArrayList(),
    var enabled: Boolean = true,
    var castShadows: Boolean = true,
    var twoSided: Boolean = true
) : Component {
    override val type: String get() = TYPE

    fun addPoint(x: Float, y: Float) { points.add(Vector2(x, y)) }

    override fun copy(): Component = OccluderComponent(
        ArrayList(points.map { it.clone() }), enabled, castShadows, twoSided
    )

    companion object {
        const val TYPE = "occluder"
    }
}

// ---------------------------------------------------------------------------
// Particles
// ---------------------------------------------------------------------------

class ParticleComponent(
    var config: ParticleEmitterConfig = ParticleEmitterConfig(),
    var autoplay: Boolean = true,
    var followNode: Boolean = true,
    var offset: Vector2 = Vector2()
) : Component {
    override val type: String get() = TYPE
    var emitter: ParticleEmitter? = null

    override fun onAdd(node: Node) {
        val p = node.worldPosition(Vector2())
        val e = ParticleEmitter(config, Vector2(p.x + offset.x, p.y + offset.y))
        e.emitting = autoplay
        emitter = e
        // Scenes drive their emitters through the shared particle system.
        node.scene?.particleSystem?.addEmitter(e)
    }

    override fun onRemove(node: Node) {
        val e = emitter
        if (e != null) node.scene?.particleSystem?.removeEmitter(e)
        emitter = null
    }

    override fun update(node: Node, dt: Float) {
        val e = emitter ?: return
        if (followNode) {
            val p = node.worldPosition(Vector2())
            e.position.set(p.x + offset.x, p.y + offset.y)
        }
        // When the component is not in a scene there is no system to tick it.
        if (node.scene == null) e.update(dt)
    }

    override fun copy(): Component = ParticleComponent(config.copy(), autoplay, followNode, offset.clone())

    companion object {
        const val TYPE = "particle"
    }
}

// ---------------------------------------------------------------------------
// Animation
// ---------------------------------------------------------------------------

class AnimationComponent(
    var clips: LinkedHashMap<String, com.go2d.engine.animation.AnimationClip> = LinkedHashMap(),
    var spriteSheet: SpriteSheet? = null,
    var defaultClip: String = "",
    var playOnStart: Boolean = true,
    var speed: Float = 1f,
    var syncSpriteComponent: Boolean = true
) : Component {
    override val type: String get() = TYPE
    var time: Float = 0f
    var playing: Boolean = false
    var loop: Boolean = true
    var currentTime: Float = 0f

    fun play(name: String? = null) {
        if (name != null && clips.containsKey(name)) currentClip = name
        playing = true
        time = 0f
    }

    private var currentClip: String = ""

    fun activeClip(): com.go2d.engine.animation.AnimationClip? =
        if (currentClip.isNotEmpty()) clips[currentClip] else clips[defaultClip] ?: clips.values.firstOrNull()

    override fun update(node: Node, dt: Float) {
        val clip = activeClip()
        if (clip != null && playing) {
            time += dt * speed
            if (time > clip.duration) {
                if (loop) time %= clip.duration else { time = clip.duration; playing = false }
            }
            currentTime = time
            if (syncSpriteComponent) {
                val sprite = node.getComponent<SpriteComponent>(SpriteComponent.TYPE)
                if (sprite != null && spriteSheet != null) {
                    val anim = spriteSheet!!.animation(clip.name)
                    if (anim != null) {
                        sprite.region = spriteSheet!!.sample(clip.name, time)
                    }
                }
            }
        }
    }

    override fun copy(): Component = AnimationComponent(
        LinkedHashMap(clips.mapValues { it.value.copy() }),
        spriteSheet?.copy(), defaultClip, playOnStart, speed, syncSpriteComponent
    )

    companion object {
        const val TYPE = "animation"
    }
}

// ---------------------------------------------------------------------------
// Physics
// ---------------------------------------------------------------------------

class PhysicsBodyComponent(
    var bodyDef: BodyDef = BodyDef(),
    var fixtureDefs: ArrayList<FixtureDef> = ArrayList(),
    var syncMode: SyncMode = SyncMode.DYNAMIC,
    var positionOffset: Vector2 = Vector2(),
    var autoCreate: Boolean = true
) : Component {
    override val type: String get() = TYPE
    var body: Body? = null

    enum class SyncMode { DYNAMIC, KINEMATIC, STATIC }

    override fun onAdd(node: Node) {
        val world = node.scenePhysicsWorld ?: return
        if (!autoCreate) return
        val def = bodyDef.copy()
        if (syncMode == SyncMode.KINEMATIC) def.type = com.go2d.engine.physics.BodyType.KINEMATIC
        if (syncMode == SyncMode.STATIC) def.type = com.go2d.engine.physics.BodyType.STATIC
        val p = node.worldPosition(Vector2())
        def.position.set(p.x + positionOffset.x, p.y + positionOffset.y)
        def.angle = node.worldRotation()
        val b = world.createBody(def)
        for (fd in fixtureDefs) b.createFixture(fd.copy())
        body = b
    }

    override fun onRemove(node: Node) {
        val b = body ?: return
        node.scenePhysicsWorld?.destroyBody(b)
        body = null
    }

    override fun update(node: Node, dt: Float) {
        val b = body ?: return
        val mode = when (syncMode) {
            SyncMode.DYNAMIC -> com.go2d.engine.physics.BodyType.DYNAMIC
            SyncMode.KINEMATIC -> com.go2d.engine.physics.BodyType.KINEMATIC
            SyncMode.STATIC -> com.go2d.engine.physics.BodyType.STATIC
        }
        if (mode == com.go2d.engine.physics.BodyType.DYNAMIC) {
            // Physics drives the node.
            node.transform.position.set(b.position.x - positionOffset.x, b.position.y - positionOffset.y)
            node.transform.rotation = b.angle
            node.updateWorldTransform(false)
        } else {
            // Node drives the body (kinematic/static authoring).
            val p = node.worldPosition(Vector2())
            b.position.set(p.x + positionOffset.x, p.y + positionOffset.y)
            b.angle = node.worldRotation()
            b.linearVelocity.set(0f, 0f)
            b.angularVelocity = 0f
        }
    }

    override fun copy(): Component = PhysicsBodyComponent(
        bodyDef.copy(),
        ArrayList(fixtureDefs.map { it.copy() }),
        syncMode, positionOffset.clone(), autoCreate
    )

    companion object {
        const val TYPE = "physics_body"
    }
}

// ---------------------------------------------------------------------------
// Scripting
// ---------------------------------------------------------------------------

class ScriptComponent(
    var graphId: String = "",
    var graphName: String = "",
    var autoStart: Boolean = true,
    var exposedVariables: LinkedHashMap<String, Any?> = LinkedHashMap()
) : Component {
    override val type: String get() = TYPE
    var instance: com.go2d.engine.script.ScriptInstance? = null

    override fun copy(): Component = ScriptComponent(
        graphId, graphName, autoStart, LinkedHashMap(exposedVariables)
    )

    companion object {
        const val TYPE = "script"
    }
}

// ---------------------------------------------------------------------------
// Tilemap
// ---------------------------------------------------------------------------

class TileMapComponent(
    var tileMap: TileMap = TileMap(),
    var layer: Int = 0,
    var visible: Boolean = true
) : Component {
    override val type: String get() = TYPE

    override fun copy(): Component = TileMapComponent(tileMap, layer, visible)

    companion object {
        const val TYPE = "tilemap"
    }
}

// ---------------------------------------------------------------------------
// Audio
// ---------------------------------------------------------------------------

class AudioSourceComponent(
    var soundId: String = "",
    var bus: String = "sfx",
    var autoplay: Boolean = false,
    var loop: Boolean = false,
    var volume: Float = 1f,
    var pitch: Float = 1f,
    var pan: Float = 0f,
    var spatial: Boolean = false,
    var minDistance: Float = 100f,
    var maxDistance: Float = 1000f
) : Component {
    override val type: String get() = TYPE
    var handle: com.go2d.engine.audio.SoundHandle? = null

    override fun copy(): Component = AudioSourceComponent(
        soundId, bus, autoplay, loop, volume, pitch, pan, spatial, minDistance, maxDistance
    )

    companion object {
        const val TYPE = "audio_source"
    }
}

class AudioListenerComponent(
    var active: Boolean = true,
    var bus: String = "master"
) : Component {
    override val type: String get() = TYPE

    override fun copy(): Component = AudioListenerComponent(active, bus)

    companion object {
        const val TYPE = "audio_listener"
    }
}

// ---------------------------------------------------------------------------
// Text / shapes
// ---------------------------------------------------------------------------

class LabelComponent(
    var text: String = "Label",
    var fontId: String = "",
    var size: Float = 24f,
    var color: Color = Color.WHITE.clone(),
    var align: TextAlign = TextAlign.LEFT,
    var outlineColor: Color = Color.BLACK.clone(),
    var outlineWidth: Float = 0f,
    var shadowColor: Color = Color(0f, 0f, 0f, 0.5f),
    var shadowOffset: Vector2 = Vector2(1f, 1f),
    var lineSpacing: Float = 1.2f,
    var maxWidth: Float = 0f
) : Component {
    override val type: String get() = TYPE

    enum class TextAlign { LEFT, CENTER, RIGHT, JUSTIFY }

    override fun copy(): Component = LabelComponent(
        text, fontId, size, color.clone(), align, outlineColor.clone(), outlineWidth,
        shadowColor.clone(), shadowOffset.clone(), lineSpacing, maxWidth
    )

    companion object {
        const val TYPE = "label"
    }
}

enum class ShapeKind { RECT, CIRCLE, TRIANGLE, LINE, RING }

class ShapeComponent(
    var kind: ShapeKind = ShapeKind.RECT,
    var width: Float = 32f,
    var height: Float = 32f,
    var radius: Float = 16f,
    var color: Color = Color.WHITE.clone(),
    var filled: Boolean = true,
    var thickness: Float = 2f,
    var rotationDeg: Float = 0f
) : Component {
    override val type: String get() = TYPE

    override fun copy(): Component = ShapeComponent(
        kind, width, height, radius, color.clone(), filled, thickness, rotationDeg
    )

    companion object {
        const val TYPE = "shape"
    }
}

// ---------------------------------------------------------------------------
// Registry
// ---------------------------------------------------------------------------

/** Component factory registry used by scene serialization. */
object ComponentRegistry {
    fun create(type: String, obj: JsonValue.Obj): Component? = deserializeComponent(obj)

    fun types(): Set<String> = setOf(
        SpriteComponent.TYPE, CameraComponent.TYPE, LightComponent.TYPE, OccluderComponent.TYPE,
        ParticleComponent.TYPE, AnimationComponent.TYPE, PhysicsBodyComponent.TYPE, ScriptComponent.TYPE,
        TileMapComponent.TYPE, AudioSourceComponent.TYPE, AudioListenerComponent.TYPE,
        LabelComponent.TYPE, ShapeComponent.TYPE
    )
}
