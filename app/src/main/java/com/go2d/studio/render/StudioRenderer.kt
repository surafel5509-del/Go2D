package com.go2d.studio.render

import android.opengl.GLES20
import android.opengl.GLSurfaceView
import com.go2d.core.util.Logger
import com.go2d.engine.render.PostPipeline
import com.go2d.engine.scene.Scene
import com.go2d.engine.scene.SceneRenderer
import com.go2d.studio.model.EditorState
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10

/**
 * Advances and draws the active scene on the GL thread.
 *
 * The scene is stepped here (rather than on the UI thread) so that rendering
 * and simulation stay in lock-step; UI edits are small and applied through
 * [state] between frames. Any GL failure is reported through [onError] instead
 * of propagating, so a driver problem degrades the viewport rather than
 * crashing the app.
 */
class StudioRenderer(private val view: GLSurfaceView) : GLSurfaceView.Renderer {

    @Volatile
    var state: EditorState? = null

    /** Invoked on the UI thread when the renderer hits a non-recoverable error. */
    var onError: ((String) -> Unit)? = null

    private val postPipeline = PostPipeline()
    private var cachedScene: Scene? = null
    private var cachedRenderer: SceneRenderer? = null
    private var width = 1
    private var height = 1
    private var lastNs = System.nanoTime()
    private var ready = false

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        try {
            GlDrawCallBinder.init(view.context)
            GLES20.glClearColor(0.05f, 0.05f, 0.09f, 1f)
            GLES20.glEnable(GLES20.GL_BLEND)
            GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA)
            ready = true
        } catch (t: Throwable) {
            Logger.e(TAG, "GL init failed", t)
            ready = false
            report("OpenGL initialisation failed: ${t.message ?: t::class.java.simpleName}")
        }
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        this.width = width.coerceAtLeast(1)
        this.height = height.coerceAtLeast(1)
        GLES20.glViewport(0, 0, this.width, this.height)
        state?.camera?.setViewport(this.width.toFloat(), this.height.toFloat())
    }

    override fun onDrawFrame(gl: GL10?) {
        if (!ready) {
            GLES20.glClearColor(0.05f, 0.05f, 0.09f, 1f)
            GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)
            return
        }
        val editor = state ?: return
        try {
            val now = System.nanoTime()
            val dt = ((now - lastNs) / 1_000_000_000f).coerceIn(0f, 0.05f)
            lastNs = now

            val renderer = rendererFor(editor)
            renderer.update(dt)
            val frame = renderer.render()

            GLES20.glViewport(0, 0, width, height)
            GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)
            GlDrawCallBinder.draw(view.context, frame, editor.camera)
        } catch (t: Throwable) {
            Logger.e(TAG, "Render failed", t)
            report("Render error: ${t.message ?: t::class.java.simpleName}")
        }
    }

    private fun rendererFor(editor: EditorState): SceneRenderer {
        if (cachedScene !== editor.activeScene || cachedRenderer == null) {
            cachedScene = editor.activeScene
            cachedRenderer = SceneRenderer(
                editor.activeScene,
                camera = editor.camera,
                post = postPipeline
            )
        }
        return cachedRenderer!!
    }

    private fun report(message: String) {
        val callback = onError ?: return
        view.post { callback(message) }
    }

    private companion object {
        const val TAG = "StudioRenderer"
    }
}
