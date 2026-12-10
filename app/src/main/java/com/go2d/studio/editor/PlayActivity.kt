package com.go2d.studio.editor

import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import com.go2d.core.ecs.Engine
import com.go2d.core.ecs.EntitySystem
import com.go2d.engine.input.InputMap
import com.go2d.engine.input.InputState
import com.go2d.engine.render.Camera2D
import com.go2d.engine.scene.Scene
import com.go2d.engine.scene.SceneRenderer
import com.go2d.studio.R
import com.go2d.studio.render.StudioGLSurfaceView

/**
 * Play mode: runs the current scene headlessly and drives it with keyboard and
 * touch input. Uses the same [SceneRenderer] as the editor viewport.
 */
class PlayActivity : AppCompatActivity() {

    private lateinit var viewport: StudioGLSurfaceView
    private val state = InputState()
    private val map = InputMap.defaultMap()
    private val camera = Camera2D(640f, 360f)
    private val engine = Engine()
    private val scene = Scene("PlayMode")
    private val sceneRenderer = SceneRenderer(scene, camera = camera)

    /** Fixed-timestep accumulator so play mode matches the physics world. */
    private var accumulator = 0f
    private val fixedDt = 1f / 60f

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_play)
        viewport = findViewById(R.id.play_viewport)

        // The demo scene is generated once; a real build would load the
        // edited scene from the document store.
        val ground = scene.createNode("Ground")
        ground.addComponent(
            com.go2d.engine.scene.SpriteComponent(
                textureId = "ground.png", width = 200f, height = 12f
            )
        )
        val player = scene.createNode("Player")
        player.addComponent(
            com.go2d.engine.scene.SpriteComponent(
                textureId = "hero.png", width = 16f, height = 16f
            )
        )
        player.transform.position.set(0f, 12f)

        engine.addSystem(object : EntitySystem(0) {
            override fun update(dt: Float) {
                step(dt)
            }
        })
    }

    private fun step(dt: Float) {
        accumulator += dt
        var steps = 0
        while (accumulator >= fixedDt && steps < 8) {
            updateInput(fixedDt)
            sceneRenderer.update(fixedDt)
            steps++
            accumulator -= fixedDt
        }
    }

    private fun updateInput(dt: Float) {
        // Keyboard is mapped through the default action map; the touch layer is
        // wired to the virtual joystick by the platform input adapter.
        if (map.isDown(state, "left")) camera.position.x -= 120f * dt
        if (map.isDown(state, "right")) camera.position.x += 120f * dt
        if (map.isDown(state, "up")) camera.position.y += 120f * dt
        if (map.isDown(state, "down")) camera.position.y -= 120f * dt
    }

    override fun onPause() {
        super.onPause()
        state.clear()
    }
}
