package com.go2d.studio.editor

import android.os.Bundle
import android.view.Menu
import android.view.MenuItem
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.appbar.MaterialToolbar
import com.go2d.studio.R
import com.go2d.studio.data.SceneDocumentStore
import com.go2d.studio.model.EditorMode
import com.go2d.studio.model.EditorState
import com.go2d.studio.render.EditorOverlayView
import com.go2d.studio.render.StudioGLSurfaceView
import com.go2d.studio.ui.SceneTreeAdapter

/** Main editor screen: GL viewport + scene hierarchy + inspector. */
class EditorActivity : AppCompatActivity() {

    private lateinit var state: EditorState
    private lateinit var store: SceneDocumentStore
    private lateinit var viewport: StudioGLSurfaceView
    private lateinit var overlay: EditorOverlayView
    private lateinit var tree: SceneTreeAdapter
    private lateinit var treeList: RecyclerView
    private lateinit var inspector: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_editor)

        val toolbar = findViewById<MaterialToolbar>(R.id.toolbar)
        setSupportActionBar(toolbar)

        state = EditorState(this)
        store = SceneDocumentStore(this)

        viewport = findViewById(R.id.viewport)
        overlay = findViewById(R.id.overlay)
        treeList = findViewById(R.id.scene_tree)
        inspector = findViewById(R.id.inspector)

        viewport.overlay = overlay
        viewport.bind(state)

        tree = SceneTreeAdapter(
            onNodeClick = { id -> state.selectedNodeId = id },
            onNodeLongClick = { id, _ -> state.selectedNodeId = id }
        )
        treeList.layoutManager = LinearLayoutManager(this)
        treeList.adapter = tree

        state.onSelectionChanged = {
            tree.submit(state.activeScene.root, state.selectedNodeId)
            updateInspector()
            overlay.invalidate()
            viewport.requestSceneRedraw()
        }

        populateSampleScene()
        tree.submit(state.activeScene.root, state.selectedNodeId)
        updateInspector()
    }

    override fun onResume() {
        super.onResume()
        viewport.resumeRendering()
    }

    override fun onPause() {
        viewport.pauseRendering()
        super.onPause()
    }

    /** Creates a small starter scene so the viewport is never empty. */
    private fun populateSampleScene() {
        val scene = state.activeScene
        val ground = scene.createNode("Ground")
        ground.addComponent(
            com.go2d.engine.scene.SpriteComponent(
                textureId = "textures/ground.png", width = 200f, height = 12f
            )
        )
        ground.transform.position.set(0f, -6f)

        val player = scene.createNode("Player")
        player.addComponent(
            com.go2d.engine.scene.SpriteComponent(
                textureId = "textures/hero.png", width = 16f, height = 16f
            )
        )
        player.transform.position.set(0f, 12f)

        val lamp = scene.createNode("Lamp", player)
        lamp.addComponent(
            com.go2d.engine.scene.LightComponent(
                light = com.go2d.engine.render.Light2D(
                    "lamp", "Lamp", com.go2d.engine.render.LightType.POINT
                ).also { it.range = 140f }
            )
        )
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menu.add(0, MENU_ADD_SPRITE, 0, "Add sprite")
        menu.add(0, MENU_ADD_PLAYER, 1, "Add player")
        menu.add(0, MENU_DELETE, 2, "Delete")
        menu.add(0, MENU_MODE_SELECT, 3, "Select")
        menu.add(0, MENU_MODE_MOVE, 4, "Move")
        menu.add(0, MENU_TOGGLE_GRID, 5, "Grid")
        menu.add(0, MENU_TOGGLE_DEBUG, 6, "Physics debug")
        menu.add(0, MENU_NEW, 7, "New scene")
        menu.add(0, MENU_OPEN, 8, "Open…")
        menu.add(0, MENU_SAVE, 9, "Save")
        menu.add(0, MENU_PLAY, 10, "Play")
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        return when (item.itemId) {
            MENU_NEW -> { newScene(); true }
            MENU_OPEN -> { openScene(); true }
            MENU_SAVE -> { saveScene(); true }
            MENU_PLAY -> { playScene(); true }
            MENU_ADD_SPRITE -> { state.addSprite("textures/hero.png"); refresh(); true }
            MENU_ADD_PLAYER -> { state.addPlayer(); refresh(); true }
            MENU_DELETE -> { state.deleteSelected(); refresh(); true }
            MENU_MODE_SELECT -> { state.mode = EditorMode.SELECT; true }
            MENU_MODE_MOVE -> { state.mode = EditorMode.MOVE; true }
            MENU_TOGGLE_GRID -> { state.showGrid = !state.showGrid; overlay.invalidate(); true }
            MENU_TOGGLE_DEBUG -> {
                state.showPhysicsDebug = !state.showPhysicsDebug
                overlay.invalidate()
                true
            }
            else -> super.onOptionsItemSelected(item)
        }
    }

    private fun newScene() {
        state.createScene("Untitled", store.newSceneFile("Untitled"))
        refresh()
    }

    private fun openScene() {
        store.ensureBundledScenes()
        val scenes = store.listScenes()
        if (scenes.isEmpty()) {
            Toast.makeText(this, "No scenes found", Toast.LENGTH_SHORT).show()
            return
        }
        val loaded = store.load(scenes.first())
        if (loaded != null) {
            state.setScene(loaded, scenes.first())
            refresh()
        }
    }

    private fun saveScene() {
        val target = state.sceneFile ?: store.newSceneFile(state.activeScene.name)
        if (store.save(state.activeScene, target)) {
            state.sceneFile = target
            Toast.makeText(this, "Saved ${target.name}", Toast.LENGTH_SHORT).show()
        } else {
            Toast.makeText(this, "Save failed", Toast.LENGTH_SHORT).show()
        }
    }

    private fun playScene() {
        startActivity(
            android.content.Intent(this, PlayActivity::class.java)
        )
    }

    private fun refresh() {
        tree.submit(state.activeScene.root, state.selectedNodeId)
        updateInspector()
        viewport.requestSceneRedraw()
    }

    private fun updateInspector() {
        val node = state.selectedNode
        inspector.text = if (node == null) {
            "No selection — tap a node in the viewport or the scene tree"
        } else {
            val pos = node.transform.position
            "id=${node.id}  name=${node.name}  " +
                "pos=(${pos.x.toInt()}, ${pos.y.toInt()})  " +
                "components=${node.componentCount}  children=${node.childCount}"
        }
    }

    companion object {
        private const val MENU_NEW = 1
        private const val MENU_OPEN = 2
        private const val MENU_SAVE = 3
        private const val MENU_PLAY = 4
        private const val MENU_ADD_SPRITE = 5
        private const val MENU_ADD_PLAYER = 6
        private const val MENU_DELETE = 7
        private const val MENU_MODE_SELECT = 8
        private const val MENU_MODE_MOVE = 9
        private const val MENU_TOGGLE_GRID = 10
        private const val MENU_TOGGLE_DEBUG = 11
    }
}
