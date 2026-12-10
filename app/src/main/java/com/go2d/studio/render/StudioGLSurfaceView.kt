package com.go2d.studio.render

import android.content.Context
import android.opengl.GLSurfaceView
import android.util.AttributeSet
import com.go2d.studio.model.EditorState

/**
 * GL viewport for the editor. Declared in XML, so it exposes the standard
 * `(Context, AttributeSet)` constructor; the [EditorState] is bound after
 * inflation with [bind].
 */
class StudioGLSurfaceView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : GLSurfaceView(context, attrs) {

    val renderer = StudioRenderer(this)

    /** Drawn on top of the GL surface (grid, selection, gizmos). */
    var overlay: EditorOverlayView? = null

    init {
        setEGLContextClientVersion(2)
        setRenderer(renderer)
        renderMode = RENDERMODE_CONTINUOUSLY
    }

    fun bind(state: EditorState) {
        renderer.state = state
        overlay?.state = state
        renderer.onError = { message ->
            context.let { ctx ->
                android.widget.Toast.makeText(ctx, message, android.widget.Toast.LENGTH_LONG).show()
            }
        }
    }

    /** Forces a single redraw (used after scene edits). */
    fun requestSceneRedraw() {
        requestRender()
    }

    fun pauseRendering() = onPause()

    fun resumeRendering() = onResume()
}
