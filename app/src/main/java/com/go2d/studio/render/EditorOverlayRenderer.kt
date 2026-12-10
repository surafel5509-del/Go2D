package com.go2d.studio.render

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PointF
import android.graphics.RectF
import android.view.View
import com.go2d.core.math.Rect
import com.go2d.engine.physics.ShapeType
import com.go2d.engine.scene.Node
import com.go2d.engine.scene.SpriteComponent
import com.go2d.studio.model.EditorState

/**
 * 2D overlay drawn on top of the GL viewport: grid, selection outlines,
 * gizmo handles, physics debug shapes and a status line. Pure [Canvas] drawing
 * so it can also be rasterized for thumbnails and exports.
 */
class EditorOverlayRenderer {

    private val gridPaint = Paint().apply {
        color = Color.argb(35, 255, 255, 255)
        strokeWidth = 1f
        isAntiAlias = false
    }
    private val selectionPaint = Paint().apply {
        color = Color.argb(230, 120, 200, 255)
        style = Paint.Style.STROKE
        strokeWidth = 2.5f
        isAntiAlias = true
    }
    private val boundsPaint = Paint().apply {
        color = Color.argb(170, 255, 200, 80)
        style = Paint.Style.STROKE
        strokeWidth = 1.5f
        isAntiAlias = true
    }
    private val axisPaint = Paint().apply {
        color = Color.argb(220, 255, 120, 120)
        strokeWidth = 2f
        isAntiAlias = true
    }
    private val labelPaint = Paint().apply {
        color = Color.WHITE
        textSize = 13f
        isAntiAlias = true
    }
    private val shadowPaint = Paint().apply {
        color = Color.argb(160, 0, 0, 0)
        textSize = 13f
    }

    fun draw(canvas: Canvas, view: View, state: EditorState) {
        val w = view.width.toFloat()
        val h = view.height.toFloat()
        if (w <= 0f || h <= 0f) return

        if (state.showGrid) drawGrid(canvas, w, h, state)

        val node = state.selectedNode
        if (node != null) drawSelection(canvas, view, state, node)

        if (state.showPhysicsDebug) drawPhysicsDebug(canvas, view, state)

        drawStatus(canvas, w, h, state)
    }

    private fun drawGrid(canvas: Canvas, w: Float, h: Float, state: EditorState) {
        val step = (state.gridSize * state.camera.zoom).coerceAtLeast(1f)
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

    private fun drawSelection(canvas: Canvas, view: View, state: EditorState, node: Node) {
        val sprite = node.getComponent<SpriteComponent>(SpriteComponent.TYPE)
        val world = Rect()
        if (sprite != null) {
            sprite.worldBounds(node, world)
        } else {
            world.set(node.worldTransform.position.x, node.worldTransform.position.y, 32f, 32f)
        }
        val rect = toScreen(view, state, world)
        canvas.drawRect(rect, selectionPaint)

        val origin = worldScreenPoint(view, state, node.worldTransform.position.x, node.worldTransform.position.y)
        canvas.drawLine(origin.x - 10f, origin.y, origin.x + 10f, origin.y, axisPaint)
        canvas.drawLine(origin.x, origin.y - 10f, origin.x, origin.y + 10f, axisPaint)

        val label = node.name
        canvas.drawText(label, rect.left + 4f, rect.top - 6f, shadowPaint)
        canvas.drawText(label, rect.left + 4f, rect.top - 6f, labelPaint)
    }

    private fun drawPhysicsDebug(canvas: Canvas, view: View, state: EditorState) {
        val path = Path()
        for (body in state.activeScene.physicsWorld.bodies) {
            for (fixture in body.fixtures) {
                val shape = fixture.shape
                if (shape.type == ShapeType.CIRCLE) {
                    val center = worldScreenPoint(view, state, body.position.x, body.position.y)
                    val edge = worldScreenPoint(view, state, body.position.x + shape.radius, body.position.y)
                    canvas.drawCircle(center.x, center.y, kotlin.math.abs(edge.x - center.x), boundsPaint)
                } else {
                    path.reset()
                    val c = kotlin.math.cos(body.angle)
                    val s = kotlin.math.sin(body.angle)
                    val verts = shape.vertices
                    for (i in verts.indices) {
                        val wx = body.position.x + verts[i].x * c - verts[i].y * s
                        val wy = body.position.y + verts[i].x * s + verts[i].y * c
                        val p = worldScreenPoint(view, state, wx, wy)
                        if (i == 0) path.moveTo(p.x, p.y) else path.lineTo(p.x, p.y)
                    }
                    path.close()
                    canvas.drawPath(path, boundsPaint)
                }
            }
        }
    }

    private fun drawStatus(canvas: Canvas, w: Float, h: Float, state: EditorState) {
        val text = "mode=${state.mode.name.lowercase()}  grid=${state.gridSize.toInt()}  " +
            "nodes=${state.activeScene.root.descendants().size}  " +
            "contacts=${state.activeScene.physicsWorld.activeContacts}  " +
            "lights=${state.activeScene.lightSystem.lightCount()}"
        canvas.drawText(text, 12f, h - 14f, shadowPaint)
        canvas.drawText(text, 12f, h - 14f, labelPaint)
    }

    // -- projection helpers -------------------------------------------------

    private fun worldScreenPoint(view: View, state: EditorState, wx: Float, wy: Float): PointF {
        val cam = state.camera
        val halfW = view.width * 0.5f
        val halfH = view.height * 0.5f
        val zoom = cam.zoom.coerceAtLeast(0.0001f)
        val sx = (wx - cam.position.x) * zoom + halfW
        val sy = halfH - (wy - cam.position.y) * zoom
        return PointF(sx, sy)
    }

    private fun toScreen(view: View, state: EditorState, world: Rect): RectF {
        val tl = worldScreenPoint(view, state, world.left, world.top)
        val br = worldScreenPoint(view, state, world.right, world.bottom)
        return RectF(tl.x, tl.y, br.x, br.y)
    }
}
