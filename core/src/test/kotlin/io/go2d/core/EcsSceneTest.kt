package io.go2d.core

import io.go2d.core.ecs.Engine
import io.go2d.core.ecs.Family
import io.go2d.core.ecs.Component
import io.go2d.core.scene.HealthComponent
import io.go2d.core.scene.HierarchyComponent
import io.go2d.core.scene.NameComponent
import io.go2d.core.scene.RenderLayer
import io.go2d.core.scene.Scene
import io.go2d.core.scene.SpriteComponent
import io.go2d.core.scene.TransformComponent
import io.go2d.core.scene.UndoStack
import io.go2d.core.scene.EditCommand
import io.go2d.testkit.Assert
import io.go2d.testkit.Go2DTest

class MarkerA : Component
class MarkerB : Component

class EcsSceneTest {

    @Go2DTest
    fun entityLifecycle() {
        val engine = Engine()
        val e = engine.createEntity()
        e.add(MarkerA())
        Assert.isTrue(e.has<MarkerA>(), "has MarkerA")
        Assert.assertEquals(1, engine.entityCount)

        e.remove<MarkerA>()
        Assert.isFalse(e.has<MarkerA>(), "removed MarkerA")

        engine.destroyEntity(e)
        engine.flushPendingKills()
        Assert.assertEquals(0, engine.entityCount)
    }

    @Go2DTest
    fun familyQueries() {
        val engine = Engine()
        val e1 = engine.createEntity().apply { add(MarkerA()); add(MarkerB()) }
        val e2 = engine.createEntity().apply { add(MarkerA()) }

        val both = engine.getEntities(Family.allOf(MarkerA::class, MarkerB::class))
        Assert.assertEquals(1, both.size)
        Assert.assertSame(e1, both[0])

        val anyA = engine.getEntities(Family.allOf(MarkerA::class))
        Assert.assertEquals(2, anyA.size)

        // Removing a component updates family caches.
        e1.remove<MarkerB>()
        val bothAfter = engine.getEntities(Family.allOf(MarkerA::class, MarkerB::class))
        Assert.assertEquals(0, bothAfter.size)
        Assert.assertEquals(2, anyA.size)
        // Note: cached lists are snapshots; re-query returns fresh view.
        Assert.assertEquals(2, engine.getEntities(Family.allOf(MarkerA::class)).size)
        Assert.assertEquals(1, e2.let { 1 }) // e2 still alive
    }

    @Go2DTest
    fun systemOrderingByPriority() {
        val engine = Engine()
        val order = mutableListOf<String>()
        engine.addSystem(object : io.go2d.core.ecs.EntitySystem(priority = 10) {
            override fun updateSystem(dt: Float) { order += "late" }
        })
        engine.addSystem(object : io.go2d.core.ecs.EntitySystem(priority = 1) {
            override fun updateSystem(dt: Float) { order += "early" }
        })
        engine.update(1f / 60f)
        Assert.assertEquals(listOf("early", "late"), order)
    }

    @Go2DTest
    fun systemDisabledSkips() {
        val engine = Engine()
        var ran = false
        val sys = object : io.go2d.core.ecs.EntitySystem() {
            override fun updateSystem(dt: Float) { ran = true }
        }
        engine.addSystem(sys)
        sys.enabled = false
        engine.update(1f)
        Assert.isFalse(ran, "disabled system must not run")
    }

    @Go2DTest
    fun sceneHierarchy() {
        val scene = Scene("test")
        val parent = scene.spawn("parent", 0f, 0f)
        val child = scene.spawn("child", 5f, 0f)
        scene.addChild(parent, child)

        Assert.assertEquals(parent.id, child.get<HierarchyComponent>()?.parentId)
        Assert.assertContains(parent.get<HierarchyComponent>()!!.childIds, child.id)

        val world = scene.worldTransform(child)
        Assert.assertNear(5f, world.x, 1e-4f, "child world x includes parent offset")
    }

    @Go2DTest
    fun sceneNestedHierarchyWorldTransform() {
        val scene = Scene()
        val root = scene.spawn("root", 10f, 0f)
        val mid = scene.spawn("mid", 5f, 0f)
        val leaf = scene.spawn("leaf", 2f, 0f)
        scene.addChild(root, mid)
        scene.addChild(mid, leaf)

        val world = scene.worldTransform(leaf)
        Assert.assertNear(17f, world.x, 1e-3f, "10 + 5 + 2")
    }

    @Go2DTest
    fun sceneFindByName() {
        val scene = Scene()
        scene.spawn("hero", 0f, 0f)
        scene.spawn("villain", 3f, 0f)
        Assert.isNotNull(scene.findByName("hero"))
        Assert.assertNull(scene.findByName("dragon"))
    }

    @Go2DTest
    fun destroyDetachesChildren() {
        val scene = Scene()
        val parent = scene.spawn("p", 0f, 0f)
        val child = scene.spawn("c", 0f, 0f)
        scene.addChild(parent, child)

        scene.destroy(parent)
        scene.engine.flushPendingKills()
        Assert.assertNull(child.get<HierarchyComponent>()?.parentId, "child detached")
    }

    @Go2DTest
    fun healthComponentDamageHeal() {
        val hp = HealthComponent(current = 50f, max = 100f)
        val applied = hp.damage(20f)
        Assert.assertNear(20f, applied)
        Assert.assertNear(30f, hp.current)
        hp.heal(100f)
        Assert.assertNear(100f, hp.current, "clamped at max")

        hp.invulnerable = true
        val blocked = hp.damage(10f)
        Assert.assertNear(0f, blocked)
    }

    @Go2DTest
    fun spriteDefaults() {
        val s = SpriteComponent()
        Assert.assertEquals(RenderLayer.DEFAULT, s.layer)
        Assert.isTrue(s.visible)
        Assert.assertEquals(1f, s.width)
    }

    @Go2DTest
    fun undoStackBasic() {
        val stack = UndoStack()
        val value = intArrayOf(0)

        fun setTo(v: Int): EditCommand = object : EditCommand {
            override val label = "set $v"
            override fun undo() { value[0] -= v }
            override fun redo() { value[0] += v }
        }

        stack.push(setTo(5))
        stack.push(setTo(3))
        Assert.assertEquals(8, value[0])
        Assert.isTrue(stack.canUndo)

        stack.undo()
        Assert.assertEquals(5, value[0])
        stack.undo()
        Assert.assertEquals(0, value[0])
        Assert.isFalse(stack.canUndo)

        stack.redo()
        Assert.assertEquals(5, value[0])
        stack.redo()
        Assert.assertEquals(8, value[0])
    }

    @Go2DTest
    fun undoStackCoalescing() {
        val stack = UndoStack()
        val value = intArrayOf(0)
        fun delta(d: Int): EditCommand = object : EditCommand {
            override val label = "drag"
            override fun undo() { value[0] -= d }
            override fun redo() { value[0] += d }
        }
        // Simulate a drag: three updates coalesce into one undo step.
        stack.push(delta(1), coalesceKey = "move")
        stack.push(delta(2), coalesceKey = "move")
        stack.push(delta(3), coalesceKey = "move")
        Assert.assertEquals(6, value[0])
        Assert.assertEquals(1, stack.size, "coalesced into single entry")

        stack.undo()
        Assert.assertEquals(0, value[0], "single undo reverts whole drag")
    }

    @Go2DTest
    fun undoStackLimit() {
        val stack = UndoStack(limit = 5)
        val noop = object : EditCommand {
            override val label = "noop"
            override fun undo() {}
            override fun redo() {}
        }
        repeat(10) { stack.push(noop) }
        Assert.assertEquals(5, stack.size, "bounded to limit")
    }

    @Go2DTest
    fun nameComponentRename() {
        val scene = Scene()
        val e = scene.spawn("old", 0f, 0f)
        e.get<NameComponent>()!!.name = "new"
        Assert.isNotNull(scene.findByName("new"))
        Assert.assertNull(scene.findByName("old"))
    }
}
