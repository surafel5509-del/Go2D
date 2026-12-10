package com.go2d.engine.scene

import com.go2d.core.math.Matrix3
import com.go2d.core.math.Rect
import com.go2d.core.math.Transform2
import com.go2d.core.math.Vector2
import com.go2d.core.util.IdGenerator

/**
 * Scene node: hierarchical transform + component container. Nodes form the
 * scene tree; components carry data/behaviour.
 */
class Node(val id: Long, var name: String = "Node") {
    var active: Boolean = true
    var parent: Node? = null
    val children = ArrayList<Node>()
    val components = LinkedHashMap<String, Component>()
    val transform = Transform2()
    var worldTransform: Transform2 = Transform2()
    var worldMatrix: Matrix3 = Matrix3()
    val tags = LinkedHashSet<String>()
    var layer: Int = 0
    var prefabSource: String? = null
    var prefabInstance: Boolean = false
    var editorOnly: Boolean = false
    /** Owning scene, set when the node is attached to a scene root. */
    var scene: com.go2d.engine.scene.Scene? = null
    /** Physics world of the owning scene (null when detached). */
    val scenePhysicsWorld: com.go2d.engine.physics.PhysicsWorld? get() = scene?.physicsWorld

    val childCount: Int get() = children.size
    val componentCount: Int get() = components.size
    val root: Node get() = generateSequence(this) { it.parent }.last()
    val isRoot: Boolean get() = parent == null
    val path: String get() = buildString {
        val stack = ArrayList<String>()
        var n: Node? = this@Node
        while (n != null) { stack.add(n.name); n = n.parent }
        for (i in stack.indices.reversed()) {
            append('/')
            append(stack[i])
        }
    }

    fun addChild(child: Node): Node {
        if (child.parent === this) return child
        child.parent?.children?.remove(child)
        child.parent = this
        children.add(child)
        refreshWorldTransforms()
        return child
    }

    fun addChild(child: Node, index: Int): Node {
        if (child.parent === this) return child
        child.parent?.children?.remove(child)
        child.parent = this
        children.add(index.coerceIn(0, children.size), child)
        refreshWorldTransforms()
        return child
    }

    /**
     * Recomputes world transforms from the root of this node's tree downwards.
     * Called after structural changes so newly attached children immediately
     * see correct parent transforms.
     */
    fun refreshWorldTransforms() {
        val chain = ArrayList<Node>(8)
        var n: Node? = this
        while (n != null) { chain.add(n); n = n.parent }
        for (i in chain.indices.reversed()) chain[i].updateWorldTransform(false)
    }

    fun removeChild(child: Node): Boolean {
        val removed = children.remove(child)
        if (removed) {
            child.parent = null
        }
        return removed
    }

    fun detachFromParent(): Node {
        parent?.removeChild(this)
        return this
    }

    fun child(name: String): Node? = children.firstOrNull { it.name == name }

    fun find(path: String): Node? {
        if (path.isEmpty() || path == ".") return this
        val parts = path.trim('/').split('/')
        var current = this
        if (parts[0] == name || parts[0].isEmpty()) {
            // absolute-ish
        }
        for (part in parts) {
            if (part.isEmpty() || part == ".") continue
            if (part == "..") { current = current.parent ?: return null; continue }
            val next = current.children.firstOrNull { it.name == part } ?: return null
            current = next
        }
        return current
    }

    fun findByName(name: String): Node? {
        if (this.name == name) return this
        for (child in children) {
            val found = child.findByName(name)
            if (found != null) return found
        }
        return null
    }

    fun findById(id: Long): Node? {
        if (this.id == id) return this
        for (child in children) {
            val found = child.findById(id)
            if (found != null) return found
        }
        return null
    }

    fun descendants(out: MutableList<Node> = ArrayList()): MutableList<Node> {
        for (child in children) {
            out.add(child)
            child.descendants(out)
        }
        return out
    }

    fun addComponent(component: Component): Component {
        components[component.type] = component
        // Components may read the world transform in onAdd (physics bodies,
        // emitters), so make sure it is current before attaching.
        updateWorldTransform(false)
        component.onAdd(this)
        return component
    }

    fun removeComponent(type: String): Component? {
        val c = components.remove(type) ?: return null
        c.onRemove(this)
        return c
    }

    @Suppress("UNCHECKED_CAST")
    fun <T : Component> getComponent(type: String): T? = components[type] as? T

    fun hasComponent(type: String): Boolean = components.containsKey(type)

    @Suppress("UNCHECKED_CAST")
    fun <T : Component> getOrAddComponent(type: String, factory: () -> T): T {
        val existing = components[type]
        if (existing != null) return existing as T
        val c = factory()
        components[type] = c
        c.onAdd(this)
        return c
    }

    fun updateWorldTransform(recursive: Boolean = false) {
        val p = parent
        if (p == null) {
            worldTransform.set(transform)
        } else {
            compose(p.worldTransform, transform, worldTransform)
        }
        // Combine with parent world matrix for actual rendering.
        if (p != null) {
            val local = Matrix3()
            transform.toMatrix(local)
            worldMatrix.multiply(p.worldMatrix, local)
        } else {
            transform.toMatrix(worldMatrix)
        }
        if (recursive) for (child in children) child.updateWorldTransform(true)
    }

    fun worldPosition(out: Vector2): Vector2 = out.set(worldTransform.position.x, worldTransform.position.y)
    fun worldRotation(): Float = worldTransform.rotation
    fun worldScale(): Vector2 = worldTransform.scale

    fun setWorldPosition(position: Vector2) {
        val p = parent
        if (p == null) {
            transform.position.set(position)
        } else {
            val local = Matrix3()
            p.worldTransform.invertedMatrix(local)
            val out = Vector2()
            local.transform(position, out)
            transform.position.set(out)
        }
        updateWorldTransform(true)
    }

    fun update(dt: Float) {
        if (!active) return
        for (component in components.values) component.update(this, dt)
        for (child in children) child.update(dt)
    }

    fun setActiveRecursive(active: Boolean) {
        this.active = active
        for (child in children) child.setActiveRecursive(active)
    }

    fun clone(recursive: Boolean = true): Node {
        val copy = Node(IdGenerator.nextId(), name)
        copy.active = active
        copy.layer = layer
        copy.transform.set(transform)
        copy.tags.addAll(tags)
        copy.prefabSource = prefabSource
        copy.prefabInstance = prefabInstance
        copy.editorOnly = editorOnly
        for ((type, component) in components) {
            copy.components[type] = component.copy()
        }
        if (recursive) {
            for (child in children) copy.addChild(child.clone(true))
        }
        copy.updateWorldTransform(true)
        return copy
    }

    fun collectByType(type: String, out: MutableList<Node>) {
        if (hasComponent(type)) out.add(this)
        for (child in children) child.collectByType(type, out)
    }

    fun boundsWorld(out: Rect): Rect {
        // Conservative bounds from descendants' sprite components.
        var minX = Float.MAX_VALUE; var minY = Float.MAX_VALUE
        var maxX = -Float.MAX_VALUE; var maxY = -Float.MAX_VALUE
        var found = false
        for (node in listOf(this) + descendants()) {
            val sprite = node.getComponent<SpriteComponent>(SpriteComponent.TYPE)
            if (sprite != null) {
                val b = sprite.worldBounds(node, Rect())
                if (b.width <= 0f || b.height <= 0f) continue
                found = true
                if (b.left < minX) minX = b.left
                if (b.top < minY) minY = b.top
                if (b.right > maxX) maxX = b.right
                if (b.bottom > maxY) maxY = b.bottom
            }
        }
        return if (!found) out.set(worldTransform.position.x, worldTransform.position.y, 0f, 0f)
        else out.set(minX, minY, maxX - minX, maxY - minY)
    }

    override fun toString(): String = "Node($id, $name, ${components.size} components, ${children.size} children)"

    companion object {
        fun create(name: String): Node = Node(IdGenerator.nextId(), name)

        private fun compose(parent: Transform2, local: Transform2, out: Transform2) {
            val c = kotlin.math.cos(parent.rotation)
            val s = kotlin.math.sin(parent.rotation)
            val px = local.position.x * parent.scale.x
            val py = local.position.y * parent.scale.y
            out.position.set(
                parent.position.x + px * c - py * s,
                parent.position.y + px * s + py * c
            )
            out.rotation = parent.rotation + local.rotation
            out.scale.set(parent.scale.x * local.scale.x, parent.scale.y * local.scale.y)
            out.pivot.set(local.pivot)
        }
    }
}
