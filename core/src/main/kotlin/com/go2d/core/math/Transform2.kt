package com.go2d.core.math

/**
 * Local 2D transform: translation, rotation (radians) and scale. Hierarchical
 * transforms are composed by [Node][com.go2d.engine.scene.Node] using a parent
 * matrix.
 */
class Transform2 {
    var position: Vector2 = Vector2()
    var rotation: Float = 0f
    var scale: Vector2 = Vector2(1f, 1f)

    /** Optional pivot in local units; rotation/scale are applied around it. */
    var pivot: Vector2 = Vector2()

    fun set(position: Vector2, rotation: Float, scale: Vector2): Transform2 {
        this.position.set(position)
        this.rotation = rotation
        this.scale.set(scale)
        return this
    }

    fun set(other: Transform2): Transform2 {
        position.set(other.position)
        rotation = other.rotation
        scale.set(other.scale)
        pivot.set(other.pivot)
        return this
    }

    fun clone(): Transform2 = Transform2().set(this)

    fun reset(): Transform2 {
        position.setZero()
        rotation = 0f
        scale.set(1f, 1f)
        pivot.setZero()
        return this
    }

    fun translate(dx: Float, dy: Float): Transform2 {
        position.x += dx
        position.y += dy
        return this
    }

    fun rotate(delta: Float): Transform2 {
        rotation = MathUtils.wrapAngle(rotation + delta)
        return this
    }

    fun translateLocal(dx: Float, dy: Float): Transform2 {
        val dir = Vector2(dx, dy).rotate(rotation)
        position.add(dir)
        return this
    }

    /** Local -> parent space matrix. */
    fun toMatrix(out: Matrix3): Matrix3 {
        out.setTransform(position, rotation, scale)
        if (!pivot.isZero()) {
            // Apply rotation/scale around the pivot:
            // M = T(pivot) * TRS * T(-pivot)
            val px = pivot.x
            val py = pivot.y
            out.translate(-px, -py)
            out.m02 += px
            out.m12 += py
        }
        return out
    }

    fun toMatrix(): Matrix3 = toMatrix(Matrix3())

    /** Parent -> local space. */
    fun invertedMatrix(out: Matrix3): Matrix3 {
        toMatrix(out)
        if (!out.invert()) out.identity()
        return out
    }

    fun transformPoint(local: Vector2, out: Vector2): Vector2 {
        toMatrix(_tmp).transform(local, out)
        return out
    }

    fun transformDirection(local: Vector2, out: Vector2): Vector2 {
        toMatrix(_tmp).transformDirection(local, out)
        return out
    }

    companion object {
        private val _tmp = Matrix3()

        fun compose(position: Vector2, rotation: Float, scale: Vector2): Transform2 =
            Transform2().set(position, rotation, scale)
    }

    override fun toString(): String =
        "Transform2(pos=$position, rot=${MathUtils.radToDeg(rotation)}deg, scale=$scale)"
}
