package com.go2d.studio.model

import com.go2d.core.ecs.Engine
import com.go2d.core.math.Vector2
import com.go2d.engine.assets.AssetLibrary
import com.go2d.engine.physics.BodyType
import com.go2d.engine.physics.Shape
import com.go2d.engine.render.Camera2D
import com.go2d.engine.scene.Node
import com.go2d.engine.scene.Scene
import com.go2d.engine.scene.SceneRenderer
import com.go2d.engine.scene.ShapeComponent
import com.go2d.engine.scene.ShapeKind
import com.go2d.engine.scene.SpriteComponent
import java.io.File

/** Tool mode the editor is currently in. */
enum class EditorMode { SELECT, MOVE, SCALE, ROTATE, TILE, LIGHT }

/** Selection + camera state shared between the viewport and the panels. */
class EditorState {
    val engine = Engine()
    val camera = Camera2D(1280f, 720f)
    var mode: EditorMode = EditorMode.SELECT
    var gridSnap: Boolean = true
    var gridSize: Float = 32f
    var showGrid: Boolean = true
    var showPhysicsDebug: Boolean = true
    var showLights: Boolean = true
    var snapRotationDeg: Float = 15f

    /** Currently open scene file, or null for an unsaved scene. */
    var sceneFile: File? = null
    var dirty: Boolean = false

    var selectedNodeId: Long = -1L
        set(value) {
            field = value
            onSelectionChanged?.invoke()
        }

    var onSelectionChanged: (() -> Unit)? = null

    val scene: Scene = Scene("Untitled")
    val renderer: SceneRenderer = SceneRenderer(scene, camera = camera)
    val library: AssetLibrary = AssetLibrary(File("library").absolutePath)

    val selectedNode: Node?
        get() = if (selectedNodeId >= 0) scene.root.findById(selectedNodeId) else null

    fun createScene(name: String, file: File? = null): Scene {
        val s = Scene(name)
        val renderer = SceneRenderer(s, camera = camera)
        activeScene = s
        activeRenderer = renderer
        sceneFile = file
        dirty = false
        selectedNodeId = -1L
        return s
    }

    var activeScene: Scene = scene
        private set
    var activeRenderer: SceneRenderer = renderer
        private set

    /** Snaps a world position to the grid when snapping is enabled. */
    fun snap(position: Vector2): Vector2 {
        if (!gridSnap) return position
        position.x = Math.round(position.x / gridSize) * gridSize
        position.y = Math.round(position.y / gridSize) * gridSize
        return position
    }

    /** Creates a new sprite node under the current scene root. */
    fun addSprite(textureId: String, name: String = "Sprite", x: Float = 0f, y: Float = 0f): Node {
        val node = activeScene.createNode(name)
        node.addComponent(SpriteComponent(textureId = textureId, width = 32f, height = 32f))
        val p = Vector2(x, y)
        snap(p)
        node.transform.position.set(p.x, p.y)
        selectedNodeId = node.id
        dirty = true
        return node
    }

    /** Creates a new shape node (used for triggers and colliders). */
    fun addShape(kind: ShapeKind, name: String = "Shape", x: Float = 0f, y: Float = 0f): Node {
        val node = activeScene.createNode(name)
        node.addComponent(ShapeComponent(kind = kind, width = 32f, height = 32f))
        val p = Vector2(x, y)
        snap(p)
        node.transform.position.set(p.x, p.y)
        selectedNodeId = node.id
        dirty = true
        return node
    }

    /** Creates a default player prefab: sprite + dynamic circle body. */
    fun addPlayer(x: Float = 0f, y: Float = 32f): Node {
        val node = activeScene.createNode("Player")
        node.addComponent(SpriteComponent(textureId = "hero.png", width = 16f, height = 16f))
        node.addComponent(
            com.go2d.engine.scene.PhysicsBodyComponent().also { c ->
                c.bodyDef.type = BodyType.DYNAMIC
                c.fixtureDefs.add(
                    com.go2d.engine.physics.FixtureDef().also {
                        it.shape = Shape.circle(8f)
                        it.density = 1f
                        it.friction = 0.6f
                    }
                )
            }
        )
        node.transform.position.set(x, y)
        selectedNodeId = node.id
        dirty = true
        return node
    }
}
