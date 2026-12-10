package com.go2d.studio.render

import android.content.Context
import android.graphics.Canvas
import android.util.AttributeSet
import android.view.View
import com.go2d.studio.model.EditorState

/** Transparent view that draws the editor overlay above the GL viewport. */
class EditorOverlayView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    var state: EditorState? = null
    private val renderer = EditorOverlayRenderer()

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val editor = state ?: return
        renderer.draw(canvas, this, editor)
    }
}
