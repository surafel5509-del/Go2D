package com.go2d.studio.data

import android.content.Context
import com.go2d.core.json.Json
import com.go2d.core.util.Logger
import com.go2d.engine.scene.Scene
import com.go2d.engine.scene.SceneSerializer
import com.go2d.studio.model.EditorState
import java.io.File

/**
 * Loads and saves `.go2d.scene` / `.go2d.prefab` documents. All file IO runs
 * off the main thread by contract (callers use a coroutine dispatcher).
 */
class SceneDocumentStore(private val context: Context) {

    private val recentsDir: File
        get() = File(context.filesDir, "scenes").apply { mkdirs() }

    fun save(scene: Scene, file: File): Boolean {
        return try {
            val json = Json.pretty(SceneSerializer.serializeScene(scene))
            file.parentFile?.mkdirs()
            file.writeText(json)
            Logger.d(TAG, "Saved ${file.name} (${json.length} bytes)")
            true
        } catch (t: Throwable) {
            Logger.e(TAG, "Failed to save ${file.path}", t)
            false
        }
    }

    fun load(file: File): Scene? {
        return try {
            val text = file.readText()
            val obj = Json.parseObject(text)
            val scene = SceneSerializer.deserializeScene(obj)
            Logger.d(TAG, "Loaded ${file.name}: ${scene.root.descendants().size} nodes")
            scene
        } catch (t: Throwable) {
            Logger.e(TAG, "Failed to load ${file.path}", t)
            null
        }
    }

    fun loadOrCreate(name: String): Scene = Scene(name)

    fun newSceneFile(name: String): File = File(recentsDir, "$name.go2d.scene")

    fun listScenes(): List<File> =
        recentsDir.listFiles { f -> f.name.endsWith(".go2d.scene") }?.sortedBy { it.name } ?: emptyList()

    fun exportScene(state: EditorState, target: File): Boolean =
        save(state.activeScene, target)

    companion object {
        private const val TAG = "SceneDocumentStore"
    }
}
