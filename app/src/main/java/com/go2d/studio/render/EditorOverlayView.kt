package com.go2d.studio.render

import android.content.Context
import android.graphics.Canvas
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import com.go2d.core.math.Rect
import com.go2d.core.math.Vector2
import com.go2d.engine.scene.Node
import com.go2d.engine.scene.SpriteComponent
import com.go2d.studio.model.EditorState

/**
 * Transparent view that draws the editor overlay above the GL viewport and
 * turns taps into node selection. Non-clickable by default, so taps that miss
 * every node fall through to the viewport.
 */
class EditorOverlayView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    var state: EditorState? = null
    private val renderer = EditorOverlayRenderer()

    private val tap = Vector2()
    private val bounds = Rect()

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val editor = state ?: return
        renderer.draw(canvas, this, editor)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.action != MotionEvent.ACTION_DOWN) return false
        val editor = state ?: return false
        editor.camera.screenToWorld(Vector2(event.x, event.y), tap)
        // Topmost node wins: descendants are in creation order, so scan back.
        val nodes = editor.activeScene.root.descendants()
        for (i in nodes.indices.reversed()) {
            val node = nodes[i]
            if (!node.active) continue
            if (hitTest(editor, node)) {
                editor.selectedNodeId = node.id
                return true
            }
        }
        return false
    }

    private fun hitTest(editor: EditorState, node: Node): Boolean {
        val sprite = node.getComponent<SpriteComponent>(SpriteComponent.TYPE)
        if (sprite != null) {
            sprite.worldBounds(node, bounds)
        } else {
            bounds.set(
                node.worldTransform.position.x,
                node.worldTransform.position.y,
                editor.gridSize,
                editor.gridSize
            )
        }
        return bounds.contains(tap.x, tap.y)
    }
}
