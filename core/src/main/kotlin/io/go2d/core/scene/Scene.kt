package io.go2d.core.scene

import io.go2d.core.ecs.Component
import io.go2d.core.ecs.Engine
import io.go2d.core.ecs.Entity
import io.go2d.core.math.ColorF
import io.go2d.core.math.Rect
import io.go2d.core.math.Vec2

/** Render layer; higher layers draw later (on top). */
enum class RenderLayer(val order: Int) {
    BACKGROUND(-100),
    PARALLAX(-50),
    DEFAULT(0),
    FOREGROUND(50),
    UI(100),
    OVERLAY(200),
    DEBUG(300),
}

/** Blend modes supported by the forward renderer. */
enum class BlendMode {
    NORMAL,
    ADDITIVE,
    MULTIPLY,
    SCREEN,
    /** Premultiplied alpha for particles. */
    PREMULTIPLIED,
}

// ---------------------------------------------------------------------------
// Components
// ---------------------------------------------------------------------------

/** Local transform of a scene object (position, rotation, scale). */
class TransformComponent(
    var x: Float = 0f,
    var y: Float = 0f,
    var rotation: Float = 0f,
    var scaleX: Float = 1f,
    var scaleY: Float = 1f,
) : Component {
    val position: Vec2 get() = Vec2(x, y) // convenience view; prefer direct fields in hot code

    fun setPosition(x: Float, y: Float) {
        this.x = x
        this.y = y
    }

    fun setScale(sx: Float, sy: Float) {
        scaleX = sx
        scaleY = sy
    }

    fun copyFrom(other: TransformComponent) {
        x = other.x
        y = other.y
        rotation = other.rotation
        scaleX = other.scaleX
        scaleY = other.scaleY
    }
}

/** Hierarchical parenting. Root objects have parentId = null. */
class HierarchyComponent(
    var parentId: Int? = null,
    val childIds: MutableList<Int> = mutableListOf(),
) : Component

/** Sprite renderer state. */
class SpriteComponent(
    var assetPath: String = "",
    var width: Float = 1f,
    var height: Float = 1f,
    var originX: Float = 0.5f,
    var originY: Float = 0.5f,
    var tint: ColorF = ColorF.WHITE.copy(),
    var layer: RenderLayer = RenderLayer.DEFAULT,
    var zOrder: Int = 0,
    var flipX: Boolean = false,
    var flipY: Boolean = false,
    var visible: Boolean = true,
    var blend: BlendMode = BlendMode.NORMAL,
) : Component {
    val bounds: Rect
        get() = Rect(x = -width * originX, y = -height * originY, width = width, height = height)
}

/** Axis-aligned box collider referencing physics body at runtime. */
class BoxColliderComponent(
    var halfWidth: Float = 0.5f,
    var halfHeight: Float = 0.5f,
    var offsetX: Float = 0f,
    var offsetY: Float = 0f,
    var isTrigger: Boolean = false,
    var collisionLayer: Int = 1,
    var collisionMask: Int = -1,
) : Component

class CircleColliderComponent(
    var radius: Float = 0.5f,
    var offsetX: Float = 0f,
    var offsetY: Float = 0f,
    var isTrigger: Boolean = false,
    var collisionLayer: Int = 1,
    var collisionMask: Int = -1,
) : Component

/** Marks an entity as a camera target / main camera. */
class CameraComponent(
    var priority: Int = 0,
    var smoothing: Float = 0f,
    var lookAhead: Float = 0f,
    var zoom: Float = 1f,
) : Component

/** Attached animation player state. */
class AnimatorComponent(
    var clipName: String = "",
    var playing: Boolean = false,
    var speed: Float = 1f,
    var time: Float = 0f,
    var loop: Boolean = true,
    var finished: Boolean = false,
) : Component

/** Simple script hook: references a visual script or code script by id. */
class ScriptComponent(
    var scriptId: String = "",
    var enabled: Boolean = true,
    val properties: MutableMap<String, String> = mutableMapOf(),
) : Component

/** Particle emitter reference. */
class ParticleEmitterComponent(
    var preset: String = "dust",
    var playing: Boolean = true,
    var burst: Boolean = false,
    var seed: Int = 0,
) : Component

/** Audio source attached to an object (positional playback). */
class AudioSourceComponent(
    var clipPath: String = "",
    var volume: Float = 1f,
    var loop: Boolean = false,
    var playOnStart: Boolean = false,
    var spatial: Boolean = true,
) : Component

/** Text label rendered by the UI/text pass. */
class TextComponent(
    var text: String = "",
    var font: String = "default",
    var size: Float = 1f,
    var color: ColorF = ColorF.WHITE.copy(),
    var layer: RenderLayer = RenderLayer.UI,
) : Component

/** Health example gameplay component used by templates and tests. */
class HealthComponent(
    var current: Float = 100f,
    var max: Float = 100f,
    var invulnerable: Boolean = false,
) : Component {
    val isDead: Boolean get() = current <= 0f
    fun damage(amount: Float): Float {
        if (invulnerable) return 0f
        val applied = minOf(amount, current)
        current -= applied
        return applied
    }

    fun heal(amount: Float): Float {
        val applied = minOf(amount, max - current)
        current += applied
        return applied
    }
}

class ScoreComponent(
    var score: Int = 0,
) : Component {
    fun add(points: Int) {
        score += points
    }
}

// ---------------------------------------------------------------------------
// Scene
// ---------------------------------------------------------------------------

/**
 * A Scene owns an [Engine] plus editor-facing metadata (name, path, grid).
 * Scenes are serialized to JSON for save/reload and prefab extraction.
 */
class Scene(val name: String = "untitled") {

    val engine = Engine()
    var gridVisible: Boolean = true
    var gridSize: Float = 1f
    var snapToGrid: Boolean = false
    var backgroundColor: ColorF = ColorF(0.09f, 0.10f, 0.12f, 1f)

    private var nextLocalId = 1
    /** Stable string ids used by serialization (entity id -> stable uuid). */
    val stableIds = HashMap<Int, String>()

    fun newEntity(name: String = "Object"): Entity {
        val e = engine.createEntity()
        e.add(TransformComponent())
        e.add(HierarchyComponent())
        stableIds[e.id] = "obj_${nextLocalId++}"
        e.add(NameComponent(name))
        return e
    }

    fun spawn(name: String, x: Float, y: Float): Entity {
        val e = newEntity(name)
        e.require<io.go2d.core.scene.TransformComponent>().setPosition(x, y)
        return e
    }

    fun destroy(entity: Entity) {
        // Detach children first so hierarchy never dangles.
        entity.get<HierarchyComponent>()?.childIds?.toList()?.forEach { childId ->
            engine.getEntity(childId)?.let { child ->
                child.get<HierarchyComponent>()?.parentId = null
            }
        }
        entity.get<HierarchyComponent>()?.parentId?.let { parentId ->
            engine.getEntity(parentId)?.get<HierarchyComponent>()?.childIds?.remove(entity.id)
        }
        stableIds.remove(entity.id)
        engine.destroyEntity(entity)
    }

    fun addChild(parent: Entity, child: Entity) {
        val childHierarchy = child.get<HierarchyComponent>() ?: return
        childHierarchy.parentId?.let { old ->
            engine.getEntity(old)?.get<HierarchyComponent>()?.childIds?.remove(child.id)
        }
        childHierarchy.parentId = parent.id
        val parentHierarchy = parent.get<HierarchyComponent>()
        if (parentHierarchy != null && !parentHierarchy.childIds.contains(child.id)) {
            parentHierarchy.childIds += child.id
        }
    }

    fun roots(): List<Entity> = engine.getEntities(
        io.go2d.core.ecs.Family.allOf(HierarchyComponent::class, TransformComponent::class)
    ).filter { it.get<HierarchyComponent>()?.parentId == null }

    fun findByName(name: String): Entity? =
        engine.getEntities(io.go2d.core.ecs.Family.allOf(NameComponent::class))
            .firstOrNull { it.get<NameComponent>()?.name == name }

    fun findByStableId(stableId: String): Entity? =
        stableIds.entries.firstOrNull { it.value == stableId }?.key?.let { engine.getEntity(it) }

    /** Computes the world transform by walking parents. */
    fun worldTransform(entity: Entity): WorldTransform {
        val local = entity.get<TransformComponent>() ?: return WorldTransform()
        var wx = local.x
        var wy = local.y
        var rot = local.rotation
        var sx = local.scaleX
        var sy = local.scaleY
        var parentId = entity.get<HierarchyComponent>()?.parentId
        val guard = 0
        var depth = 0
        while (parentId != null && depth < 64) {
            val parent = engine.getEntity(parentId) ?: break
            val pt = parent.get<TransformComponent>() ?: break
            // Simplified: rotate child position by parent rotation, then translate.
            val rad = Math.toRadians(rot.toDouble())
            val cos = kotlin.math.cos(rad).toFloat()
            val sin = kotlin.math.sin(rad).toFloat()
            val rx = wx * cos - wy * sin
            val ry = wx * sin + wy * cos
            wx = rx * pt.scaleX + pt.x
            wy = ry * pt.scaleY + pt.y
            rot += pt.rotation
            sx *= pt.scaleX
            sy *= pt.scaleY
            parentId = parent.get<HierarchyComponent>()?.parentId
            depth++
        }
        return WorldTransform(wx, wy, rot, sx, sy)
    }

    fun clear() {
        engine.clear()
        stableIds.clear()
    }
}

data class WorldTransform(
    val x: Float = 0f,
    val y: Float = 0f,
    val rotation: Float = 0f,
    val scaleX: Float = 1f,
    val scaleY: Float = 1f,
)

/** Display name of a scene object (editor + serialization). */
class NameComponent(var name: String = "Object") : Component

// ---------------------------------------------------------------------------
// Undo / redo
// ---------------------------------------------------------------------------

/** A reversible edit command; the editor pushes these onto an [UndoStack]. */
interface EditCommand {
    val label: String
    fun undo()
    fun redo()
}

/**
 * Command-pattern undo/redo with coalescing support so drag operations
 * produce a single entry instead of hundreds.
 */
class UndoStack(val limit: Int = 200) {

    private val undoList = ArrayDeque<EditCommand>()
    private val redoList = ArrayDeque<EditCommand>()
    private var coalescingKey: String? = null

    var onChange: ((Boolean) -> Unit)? = null

    val canUndo: Boolean get() = undoList.isNotEmpty()
    val canRedo: Boolean get() = redoList.isNotEmpty()
    val undoLabel: String? get() = undoList.lastOrNull()?.label
    val redoLabel: String? get() = redoList.lastOrNull()?.label
    val size: Int get() = undoList.size

    /**
     * Applies [command] immediately and records it, so callers follow the
     * "execute then record" convention used by professional editors.
     */
    fun push(command: EditCommand, coalesceKey: String? = null) {
        command.redo()
        if (coalesceKey != null && coalesceKey == coalescingKey) {
            // Merge with previous: keep the oldest undo, replace newest redo state.
            val previous = undoList.removeLast()
            undoList.addLast(MergedCommand(previous, command))
        } else {
            undoList.addLast(command)
            while (undoList.size > limit) undoList.removeFirst()
        }
        coalescingKey = coalesceKey
        redoList.clear()
        onChange?.invoke(true)
    }

    /** Breaks the current coalescing run (call on pointer-up etc.). */
    fun breakCoalescing() {
        coalescingKey = null
    }

    fun undo(): Boolean {
        breakCoalescing()
        val cmd = undoList.removeLastOrNull() ?: return false
        cmd.undo()
        redoList.addLast(cmd)
        onChange?.invoke(false)
        return true
    }

    fun redo(): Boolean {
        breakCoalescing()
        val cmd = redoList.removeLastOrNull() ?: return false
        cmd.redo()
        undoList.addLast(cmd)
        onChange?.invoke(true)
        return true
    }

    fun clear() {
        undoList.clear()
        redoList.clear()
        coalescingKey = null
        onChange?.invoke(false)
    }

    private class MergedCommand(val first: EditCommand, val second: EditCommand) : EditCommand {
        override val label: String get() = second.label
        override fun undo() {
            second.undo()
            first.undo()
        }

        override fun redo() {
            first.redo()
            second.redo()
        }
    }
}
