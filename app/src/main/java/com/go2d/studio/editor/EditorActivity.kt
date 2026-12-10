package com.go2d.studio.editor

import android.os.Bundle
import android.view.Menu
import android.view.MenuItem
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.go2d.studio.R
import com.go2d.studio.data.SceneDocumentStore
import com.go2d.studio.model.EditorMode
import com.go2d.studio.model.EditorState
import com.go2d.studio.render.StudioGLSurfaceView
import com.go2d.studio.ui.SceneTreeAdapter

/** Main editor screen: GL viewport + scene hierarchy + inspector. */
class EditorActivity : AppCompatActivity() {

    private lateinit var state: EditorState
    private lateinit var store: SceneDocumentStore
    private lateinit var viewport: StudioGLSurfaceView
    private lateinit var tree: SceneTreeAdapter
    private lateinit var treeList: RecyclerView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_editor)

        state = (application as com.go2d.studio.Go2DApplication).let { app ->
            EditorState()
        }
        store = SceneDocumentStore(this)

        viewport = findViewById(R.id.viewport)
        treeList = findViewById(R.id.scene_tree)
        tree = SceneTreeAdapter(
            onNodeClick = { id -> state.selectedNodeId = id },
            onNodeLongClick = { id, _ -> state.selectedNodeId = id }
        )
        treeList.layoutManager = LinearLayoutManager(this)
        treeList.adapter = tree
        state.onSelectionChanged = { tree.submit(state.activeScene.root, state.selectedNodeId) }

        populateSampleScene()
        tree.submit(state.activeScene.root, state.selectedNodeId)
    }

    /** Creates a small starter scene so the viewport is never empty. */
    private fun populateSampleScene() {
        val scene = state.activeScene
        val ground = scene.createNode("Ground")
        ground.addComponent(
            com.go2d.engine.scene.SpriteComponent(
                textureId = "ground.png", width = 200f, height = 12f
            )
        )
        ground.transform.position.set(0f, -6f)
        val player = scene.createNode("Player")
        player.addComponent(
            com.go2d.engine.scene.SpriteComponent(
                textureId = "hero.png", width = 16f, height = 16f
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
        menu.add(0, MENU_NEW, 0, "New scene")
        menu.add(0, MENU_OPEN, 1, "Open…")
        menu.add(0, MENU_SAVE, 2, "Save")
        menu.add(0, MENU_PLAY, 3, "Play")
        menu.add(0, MENU_ADD_SPRITE, 4, "Add sprite")
        menu.add(0, MENU_ADD_PLAYER, 5, "Add player")
        menu.add(0, MENU_MODE_SELECT, 6, "Select")
        menu.add(0, MENU_MODE_MOVE, 7, "Move")
        menu.add(0, MENU_TOGGLE_GRID, 8, "Toggle grid")
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        return when (item.itemId) {
            MENU_NEW -> { newScene(); true }
            MENU_OPEN -> { openScene(); true }
            MENU_SAVE -> { saveScene(); true }
            MENU_PLAY -> { playScene(); true }
            MENU_ADD_SPRITE -> { state.addSprite("hero.png"); refresh(); true }
            MENU_ADD_PLAYER -> { state.addPlayer(); refresh(); true }
            MENU_MODE_SELECT -> { state.mode = EditorMode.SELECT; true }
            MENU_MODE_MOVE -> { state.mode = EditorMode.MOVE; true }
            MENU_TOGGLE_GRID -> { state.showGrid = !state.showGrid; true }
            else -> super.onOptionsItemSelected(item)
        }
    }

    private fun newScene() {
        state.createScene("Untitled", store.newSceneFile("Untitled"))
        refresh()
    }

    private fun openScene() {
        val scenes = store.listScenes()
        if (scenes.isEmpty()) return
        val loaded = store.load(scenes.first())
        if (loaded != null) {
            state.activeScene = loaded
            refresh()
        }
    }

    private fun saveScene() {
        val target = state.sceneFile ?: store.newSceneFile(state.activeScene.name)
        if (store.save(state.activeScene, target)) state.dirty = false
    }

    private fun playScene() {
        startActivity(
            android.content.Intent(this, com.go2d.studio.editor.PlayActivity::class.java)
        )
    }

    private fun refresh() {
        tree.submit(state.activeScene.root, state.selectedNodeId)
        viewport.requestSceneRedraw()
    }

    companion object {
        private const val MENU_NEW = 1
        private const val MENU_OPEN = 2
        private const val MENU_SAVE = 3
        private const val MENU_PLAY = 4
        private const val MENU_ADD_SPRITE = 5
        private const val MENU_ADD_PLAYER = 6
        private const val MENU_MODE_SELECT = 7
        private const val MENU_MODE_MOVE = 8
        private const val MENU_TOGGLE_GRID = 9
    }
}
