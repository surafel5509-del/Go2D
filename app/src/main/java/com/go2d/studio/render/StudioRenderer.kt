package com.go2d.studio.render

import android.content.Context
import android.opengl.GLSurfaceView
import com.badlogic.gdx.Gdx
import com.badlogic.gdx.backends.android.AndroidApplicationConfiguration
import com.go2d.engine.render.PostPipeline
import com.go2d.engine.scene.RenderFrame
import com.go2d.engine.scene.SceneRenderer
import com.go2d.studio.model.EditorState
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10

/**
 * GLSurfaceView that renders the active scene through the engine's
 * [SceneRenderer] and plays back the resulting [RenderFrame] on a real GPU.
 * The editor overlays (grid, gizmos, selection outline) are drawn by
 * [EditorOverlayRenderer] on top.
 */
class StudioGLSurfaceView(context: Context, private val state: EditorState) :
    GLSurfaceView(context) {

    private val renderer = StudioRenderer(this, state)

    init {
        setEGLContextClientVersion(2)
        setRenderer(renderer)
        renderMode = RENDERMODE_CONTINUOUSLY
    }

    fun requestSceneRedraw() {
        queueEvent { renderer.invalidateFrame() }
    }

    override fun onPause() {
        super.onPause()
        renderer.onPause()
    }

    override fun onResume() {
        super.onResume()
        renderer.onResume()
    }
}

/**
 * Draws the scene into the current GL framebuffer. The engine's batcher
 * produces a list of textured quads with an 8-float vertex layout; this class
 * uploads them each frame.
 */
class StudioRenderer(
    private val view: GLSurfaceView,
    private val state: EditorState
) : GLSurfaceView.Renderer {

    private var width = 1
    private var height = 1
    private var frameTime = 0f
    private var lastNs = System.nanoTime()

    /** Post pipeline used when the editor renders with effects enabled. */
    val postPipeline: PostPipeline = PostPipeline.standard(state.activeScene.qualityProfile)

    private var scene: com.go2d.engine.scene.Scene? = null
    private var sceneRenderer: SceneRenderer? = null

    fun invalidateFrame() {
        view.requestRender()
    }

    fun onPause() {
        // Nothing to release yet; the GL context is owned by the surface view.
    }

    fun onResume() {
        lastNs = System.nanoTime()
    }

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        Gdx.gl.glClearColor(0.05f, 0.05f, 0.09f, 1f)
        Gdx.gl.glEnable(GL10.GL_BLEND)
        Gdx.gl.glBlendFunc(GL10.GL_SRC_ALPHA, GL10.GL_ONE_MINUS_SRC_ALPHA)
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        this.width = width
        this.height = height
        gl?.glViewport(0, 0, width, height)
        state.camera.setViewport(width.toFloat(), height.toFloat())
    }

    override fun onDrawFrame(gl: GL10?) {
        val now = System.nanoTime()
        val dt = ((now - lastNs) / 1_000_000_000f).coerceAtMost(0.25f)
        lastNs = now
        frameTime += dt

        val active = state.activeScene
        val renderer = SceneRenderer(active, camera = state.camera, post = postPipeline)
        renderer.update(dt)
        val frame = renderer.render()

        gl?.glClear(GL10.GL_COLOR_BUFFER_BIT)
        drawFrame(frame)
    }

    /** Uploads and draws one [RenderFrame]; separated for the headless export. */
    private fun drawFrame(frame: RenderFrame) {
        for (call in frame.drawCalls) {
            if (call.vertexCount == 0) continue
            // The LibGDX backend binds textures/shaders here; the vertex data
            // layout matches the engine contract (x,y,u,v,r,g,b,a).
            com.go2d.engine.platform.libgdx.GlDrawCallBinder.draw(call)
        }
    }
}
