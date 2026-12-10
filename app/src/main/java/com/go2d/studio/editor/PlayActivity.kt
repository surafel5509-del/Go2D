package com.go2d.studio.editor

import android.os.Bundle
import android.view.KeyEvent
import androidx.appcompat.app.AppCompatActivity
import com.go2d.engine.input.InputEvent
import com.go2d.engine.input.InputMap
import com.go2d.engine.input.InputState
import com.go2d.engine.input.InputEventType
import com.go2d.engine.physics.BodyType
import com.go2d.engine.scene.PhysicsBodyComponent
import com.go2d.engine.scene.Scene
import com.go2d.studio.R
import com.go2d.studio.data.SceneDocumentStore
import com.go2d.studio.model.EditorState
import com.go2d.studio.render.StudioGLSurfaceView

/**
 * Play mode: loads the bundled sample scene, simulates it every frame and lets
 * the player move with WASD / the D-pad. Uses the same [StudioGLSurfaceView]
 * and scene renderer as the editor viewport.
 */
class PlayActivity : AppCompatActivity() {

    private lateinit var state: EditorState
    private lateinit var viewport: StudioGLSurfaceView
    private val inputState = InputState()
    private val inputMap = InputMap.defaultMap()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_play)

        state = EditorState(this)
        val store = SceneDocumentStore(this)
        val scene = store.loadFromAssets("scenes/sample.go2d.scene") ?: fallbackScene()
        state.setScene(scene)

        viewport = findViewById(R.id.play_viewport)
        viewport.bind(state)
    }

    override fun onResume() {
        super.onResume()
        viewport.resumeRendering()
    }

    override fun onPause() {
        viewport.pauseRendering()
        inputState.clear()
        super.onPause()
    }

    /** Minimal level used if the bundled scene asset is missing. */
    private fun fallbackScene(): Scene {
        val scene = Scene("PlayMode")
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
        return scene
    }

    // -----------------------------------------------------------------------
    // Input
    // -----------------------------------------------------------------------

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val engineCode = engineKeyCode(event.keyCode) ?: return super.dispatchKeyEvent(event)
        val type = when (event.action) {
            KeyEvent.ACTION_DOWN -> InputEventType.KEY_DOWN
            KeyEvent.ACTION_UP -> InputEventType.KEY_UP
            else -> return super.dispatchKeyEvent(event)
        }
        val repeated = event.repeatCount > 0
        if (!repeated || type == InputEventType.KEY_UP) {
            inputState.onEvent(InputEvent(type, keyCode = engineCode, time = System.nanoTime() / 1_000_000_000f))
        }
        if (type == InputEventType.KEY_DOWN) {
            applyMovement()
            // Edge state is consumed immediately; without this the jump action
            // would stay "just pressed" for every later key event.
            inputState.endFrame()
        }
        return true
    }

    /** Applies the currently held movement keys to the player body. */
    private fun applyMovement() {
        val body = playerBody() ?: return
        var fx = 0f
        if (inputMap.isDown(inputState, "left")) fx -= MOVE_FORCE
        if (inputMap.isDown(inputState, "right")) fx += MOVE_FORCE
        if (fx != 0f) body.applyForce(com.go2d.core.math.Vector2(fx, 0f))

        if (inputMap.isPressed(inputState, "jump") && isGrounded(body)) {
            body.applyLinearImpulse(com.go2d.core.math.Vector2(0f, JUMP_IMPULSE))
        }
    }

    /** True while the body is resting on (or very near) the ground. */
    private fun isGrounded(body: com.go2d.engine.physics.Body): Boolean =
        body.position.y < GROUND_LIMIT && kotlin.math.abs(body.linearVelocity.y) < 1.5f

    private fun playerBody(): com.go2d.engine.physics.Body? {
        val node = state.activeScene.root.findByName("Player") ?: return null
        val component = node.getComponent<PhysicsBodyComponent>(PhysicsBodyComponent.TYPE) ?: return null
        val body = component.body ?: return null
        return if (body.type == BodyType.DYNAMIC) body else null
    }

    /** Maps Android key codes onto the engine's (A/D/W/S + arrow) codes. */
    private fun engineKeyCode(androidCode: Int): Int? = when (androidCode) {
        KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_A -> 65
        KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_D -> 68
        KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_W -> 87
        KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_S -> 83
        KeyEvent.KEYCODE_SPACE -> 32
        KeyEvent.KEYCODE_ENTER -> 13
        KeyEvent.KEYCODE_ESCAPE -> 27
        else -> null
    }

    private companion object {
        const val MOVE_FORCE = 240f
        const val JUMP_IMPULSE = 90f
        const val GROUND_LIMIT = 12f
    }
}
