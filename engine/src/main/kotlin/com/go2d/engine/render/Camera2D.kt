package com.go2d.engine.render

import com.go2d.core.math.MathUtils
import com.go2d.core.math.Matrix3
import com.go2d.core.math.Rect
import com.go2d.core.math.Vector2

/**
 * 2D camera with zoom, rotation, bounds clamping and smooth follow. The camera
 * produces a view matrix (world -> camera) and an orthographic projection.
 */
class Camera2D(
    var viewportWidth: Float = 1280f,
    var viewportHeight: Float = 720f
) {
    var position: Vector2 = Vector2()
    var zoom: Float = 1f
    var rotation: Float = 0f
    var bounds: Rect? = null
    var smoothFollow: Boolean = true
    var followSpeed: Float = 6f
    var rotationEnabled: Boolean = true
    var zoomEnabled: Boolean = true

    private val viewMatrix = Matrix3()
    private val projMatrix = Matrix3()
    private val viewProj = Matrix3()
    private var viewDirty = true
    private var projDirty = true

    var target: Any? = null

    fun setViewport(width: Float, height: Float) {
        viewportWidth = width
        viewportHeight = height
        projDirty = true
    }

    fun applyZoom(value: Float) {
        zoom = MathUtils.clamp(value, 0.01f, 100f)
        projDirty = true
    }

    fun applyRotation(radians: Float) {
        rotation = MathUtils.wrapAngle(radians)
        viewDirty = true
    }

    fun setPosition(x: Float, y: Float) {
        position.set(x, y)
        viewDirty = true
        clampToBounds()
    }

    fun translate(dx: Float, dy: Float) {
        position.x += dx
        position.y += dy
        viewDirty = true
        clampToBounds()
    }

    /** Smoothly follows [targetPosition] using frame-rate independent damping. */
    fun follow(targetPosition: Vector2, dt: Float) {
        if (!smoothFollow) {
            setPosition(targetPosition.x, targetPosition.y)
            return
        }
        val t = MathUtils.damp(followSpeed, dt)
        position.x += (targetPosition.x - position.x) * t
        position.y += (targetPosition.y - position.y) * t
        viewDirty = true
        clampToBounds()
    }

    fun snapTo(targetPosition: Vector2) = setPosition(targetPosition.x, targetPosition.y)

    /** World -> camera/view space. */
    fun viewMatrix(): Matrix3 {
        if (viewDirty) {
            viewMatrix.identity()
            if (rotation != 0f) viewMatrix.rotate(-rotation)
            viewMatrix.translate(-position.x, -position.y)
            viewDirty = false
        }
        return viewMatrix
    }

    /** Orthographic projection: world units map to viewport pixels. */
    fun projectionMatrix(): Matrix3 {
        if (projDirty) {
            val halfW = viewportWidth * 0.5f / zoom
            val halfH = viewportHeight * 0.5f / zoom
            projMatrix.setOrtho(-halfW, halfW, -halfH, halfH)
            projDirty = false
        }
        return projMatrix
    }

    /** Combined view-projection used for rendering. */
    fun viewProjection(): Matrix3 {
        viewProjection(viewProj)
        return viewProj
    }

    fun viewProjection(out: Matrix3): Matrix3 = out.multiply(projectionMatrix(), viewMatrix())

    /** World -> normalized device coordinates (-1..1). */
    fun worldToNdc(world: Vector2, out: Vector2): Vector2 {
        val vp = viewProjection()
        out.set(
            vp.m00 * world.x + vp.m01 * world.y + vp.m02,
            vp.m10 * world.x + vp.m11 * world.y + vp.m12
        )
        return out
    }

    /** World -> screen pixels (y down). */
    fun worldToScreen(world: Vector2, out: Vector2): Vector2 {
        val ndc = worldToNdc(world, out)
        ndc.x = (ndc.x + 1f) * 0.5f * viewportWidth
        ndc.y = (1f - (ndc.y + 1f) * 0.5f) * viewportHeight
        return ndc
    }

    /** Screen pixels (y down) -> world. */
    fun screenToWorld(screen: Vector2, out: Vector2): Vector2 {
        val nx = screen.x / viewportWidth * 2f - 1f
        val ny = 1f - screen.y / viewportHeight * 2f
        val inv = projectionMatrix().inverted()
        val invView = viewMatrix().inverted()
        val tmp = Vector2()
        inv.transform(Vector2(nx, ny), tmp)
        invView.transform(tmp, out)
        return out
    }

    /** Axis-aligned world-space rectangle currently visible (unrotated). */
    fun visibleBounds(out: Rect): Rect {
        val halfW = viewportWidth * 0.5f / zoom
        val halfH = viewportHeight * 0.5f / zoom
        return if (rotation == 0f) {
            out.set(position.x - halfW, position.y - halfH, halfW * 2f, halfH * 2f)
        } else {
            // Conservative bounds covering the rotated view.
            val c = kotlin.math.cos(rotation)
            val s = kotlin.math.sin(rotation)
            val ex = kotlin.math.abs(c) * halfW + kotlin.math.abs(s) * halfH
            val ey = kotlin.math.abs(s) * halfW + kotlin.math.abs(c) * halfH
            out.set(position.x - ex, position.y - ey, ex * 2f, ey * 2f)
        }
    }

    /** Clamps camera position so the view stays inside [bounds]. */
    fun clampToBounds() {
        val b = bounds ?: return
        val halfW = viewportWidth * 0.5f / zoom
        val halfH = viewportHeight * 0.5f / zoom
        var x = position.x
        var y = position.y
        if (b.width >= halfW * 2f) x = MathUtils.clamp(x, b.left + halfW, b.right - halfW)
        else x = b.centerX
        if (b.height >= halfH * 2f) y = MathUtils.clamp(y, b.top + halfH, b.bottom - halfH)
        else y = b.centerY
        if (x != position.x || y != position.y) setPosition(x, y)
    }

    /** Zoom keeping [anchorWorld] stable. */
    fun zoomAt(anchorWorld: Vector2, newZoom: Float, out: Vector2) {
        val before = screenToWorld(out.set(viewportWidth * 0.5f, viewportHeight * 0.5f), Vector2())
        applyZoom(newZoom)
        val after = screenToWorld(out.set(viewportWidth * 0.5f, viewportHeight * 0.5f), Vector2())
        position.x += before.x - after.x
        position.y += before.y - after.y
        viewDirty = true
    }

    fun copy(): Camera2D = Camera2D(viewportWidth, viewportHeight).also {
        it.position.set(position)
        it.zoom = zoom
        it.rotation = rotation
        it.bounds = bounds?.clone()
        it.smoothFollow = smoothFollow
        it.followSpeed = followSpeed
    }

    override fun toString(): String =
        "Camera2D(pos=$position, zoom=$zoom, rot=${MathUtils.radToDeg(rotation)}°, ${viewportWidth}x${viewportHeight})"
}
