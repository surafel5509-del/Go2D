package com.go2d.studio.data

import android.content.Context
import com.go2d.core.json.Json
import com.go2d.core.util.Logger
import com.go2d.engine.scene.Scene
import com.go2d.engine.scene.SceneSerializer
import java.io.File

/**
 * Loads and saves `.go2d.scene` / `.go2d.prefab` documents. All file IO is
 * expected to run off the main thread (callers use a background dispatcher).
 */
class SceneDocumentStore(private val context: Context) {

    private val scenesDir: File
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
            val scene = SceneSerializer.deserializeScene(Json.parseObject(file.readText()))
            Logger.d(TAG, "Loaded ${file.name}: ${scene.root.descendants().size} nodes")
            scene
        } catch (t: Throwable) {
            Logger.e(TAG, "Failed to load ${file.path}", t)
            null
        }
    }

    /** Loads a scene bundled in the APK's `assets/` folder. */
    fun loadFromAssets(path: String): Scene? {
        return try {
            val text = context.assets.open(path).bufferedReader().use { it.readText() }
            val scene = SceneSerializer.deserializeScene(Json.parseObject(text))
            Logger.d(TAG, "Loaded bundled asset $path: ${scene.root.descendants().size} nodes")
            scene
        } catch (t: Throwable) {
            Logger.e(TAG, "Failed to load bundled asset $path", t)
            null
        }
    }

    /** Copies the bundled sample scenes into internal storage on first run. */
    fun ensureBundledScenes(): List<File> {
        val out = ArrayList<File>()
        try {
            val names = context.assets.list("scenes")?.toList() ?: emptyList()
            for (name in names) {
                if (!name.endsWith(".go2d.scene")) continue
                val target = File(scenesDir, name)
                if (!target.exists()) {
                    context.assets.open("scenes/$name").use { input ->
                        target.outputStream().use { input.copyTo(it) }
                    }
                }
                out.add(target)
            }
        } catch (t: Throwable) {
            Logger.e(TAG, "Failed to unpack bundled scenes", t)
        }
        return out
    }

    fun newSceneFile(name: String): File = File(scenesDir, "$name.go2d.scene")

    fun listScenes(): List<File> =
        scenesDir.listFiles { f -> f.name.endsWith(".go2d.scene") }
            ?.sortedBy { it.name }
            ?: emptyList()

    companion object {
        private const val TAG = "SceneDocumentStore"
    }
}
