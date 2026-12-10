package com.go2d.studio.render

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.View
import com.go2d.core.math.Rect
import com.go2d.engine.scene.Node
import com.go2d.engine.scene.SpriteComponent
import com.go2d.studio.model.EditorState

/**
 * 2D overlay drawn on top of the GL viewport: grid, selection outlines,
 * gizmo handles, physics debug shapes and the safe-frame. Uses a plain
 * [Canvas] so it can also be rasterized for thumbnails and exports.
 */
class EditorOverlayRenderer(private val state: EditorState) {

    private val gridPaint = Paint().apply {
        color = Color.argb(40, 255, 255, 255)
        strokeWidth = 1f
    }
    private val selectionPaint = Paint().apply {
        color = Color.argb(220, 120, 200, 255)
        style = Paint.Style.STROKE
        strokeWidth = 2f
    }
    private val boundsPaint = Paint().apply {
        color = Color.argb(160, 255, 200, 80)
        style = Paint.Style.STROKE
        strokeWidth = 1.5f
    }
    private val axisPaint = Paint().apply {
        color = Color.argb(200, 255, 120, 120)
        strokeWidth = 2f
    }
    private val labelPaint = Paint().apply {
        color = Color.WHITE
        textSize = 12f
    }

    fun draw(canvas: Canvas, view: View) {
        val w = view.width.toFloat()
        val h = view.height.toFloat()
        if (w <= 0f || h <= 0f) return

        if (state.showGrid) drawGrid(canvas, view, w, h)

        val node = state.selectedNode
        if (node != null) {
            drawSelection(canvas, view, node)
        }
        if (state.showPhysicsDebug) {
            // Physics debug data is emitted by the physics world; the editor
            // projects its primitives into screen space here.
            drawPhysicsDebug(canvas, view)
        }
        drawFrameInfo(canvas, view, w, h)
    }

    private fun drawGrid(canvas: Canvas, view: View, w: Float, h: Float) {
        val step = state.gridSize.coerceAtLeast(1f)
        var x = 0f
        while (x < w) {
            canvas.drawLine(x, 0f, x, h, gridPaint)
            x += step
        }
        var y = 0f
        while (y < h) {
            canvas.drawLine(0f, y, w, y, gridPaint)
            y += step
        }
    }

    private fun drawSelection(canvas: Canvas, view: View, node: Node) {
        val sprite = node.getComponent<SpriteComponent>(SpriteComponent.TYPE)
        val world = Rect()
        if (sprite != null) {
            sprite.worldBounds(node, world)
        } else {
            world.set(node.worldTransform.position.x, node.worldTransform.position.y, 32f, 32f)
        }
        val rect = toScreen(view, world)
        canvas.drawRect(rect, selectionPaint)

        // Origin cross.
        val origin = worldScreenPoint(view, node.worldTransform.position.x, node.worldTransform.position.y)
        canvas.drawLine(origin.x - 8f, origin.y, origin.x + 8f, origin.y, axisPaint)
        canvas.drawLine(origin.x, origin.y - 8f, origin.x, origin.y + 8f, axisPaint)

        canvas.drawText(node.name, rect.left, rect.top - 4f, labelPaint)
    }

    private fun drawPhysicsDebug(canvas: Canvas, view: View) {
        val path = Path()
        for (body in state.activeScene.physicsWorld.bodies) {
            for (fixture in body.fixtures) {
                val shape = fixture.shape
                if (shape.type == com.go2d.engine.physics.ShapeType.CIRCLE) {
                    val p = worldScreenPoint(view, body.position.x, body.position.y)
                    canvas.drawCircle(p.x, p.y, shape.radius, boundsPaint)
                } else {
                    path.reset()
                    val verts = shape.vertices
                    for (i in verts.indices) {
                        val wx = body.position.x + verts[i].x
                        val wy = body.position.y + verts[i].y
                        val p = worldScreenPoint(view, wx, wy)
                        if (i == 0) path.moveTo(p.x, p.y) else path.lineTo(p.x, p.y)
                    }
                    path.close()
                    canvas.drawPath(path, boundsPaint)
                }
            }
        }
    }

    private fun drawFrameInfo(canvas: Canvas, view: View, w: Float, h: Float) {
        val text = "mode=${state.mode} grid=${state.gridSize.toInt()} " +
            "nodes=${state.activeScene.root.descendants().size} " +
            "contacts=${state.activeScene.physicsWorld.activeContacts}"
        canvas.drawText(text, 12f, h - 12f, labelPaint)
    }

    // -- projection helpers -------------------------------------------------

    private fun worldScreenPoint(view: View, wx: Float, wy: Float): android.graphics.PointF {
        val cam = state.camera
        val halfW = view.width * 0.5f
        val halfH = view.height * 0.5f
        val zoom = cam.zoom.coerceAtLeast(0.0001f)
        val sx = (wx - cam.position.x) * zoom + halfW
        val sy = halfH - (wy - cam.position.y) * zoom
        return android.graphics.PointF(sx, sy)
    }

    private fun toScreen(view: View, world: Rect): RectF {
        val tl = worldScreenPoint(view, world.left, world.top)
        val br = worldScreenPoint(view, world.right, world.bottom)
        return RectF(tl.x, tl.y, br.x, br.y)
    }
}
