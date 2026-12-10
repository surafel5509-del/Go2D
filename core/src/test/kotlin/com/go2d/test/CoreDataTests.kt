package com.go2d.test

import com.go2d.core.ecs.Component
import com.go2d.core.ecs.ComponentMapper
import com.go2d.core.ecs.ComponentTypeRegistry
import com.go2d.core.ecs.Engine
import com.go2d.core.ecs.Entity
import com.go2d.core.ecs.EntitySystem
import com.go2d.core.ecs.Family
import com.go2d.core.ecs.IteratingSystem
import com.go2d.core.json.Json
import com.go2d.core.json.JsonValue
import com.go2d.core.json.put
import com.go2d.core.test.Assert
import com.go2d.core.test.TestRegistry
import com.go2d.core.util.CommandStack
import com.go2d.core.util.FastList
import com.go2d.core.util.FPSCounter
import com.go2d.core.util.ObjectPool
import com.go2d.core.util.RingBuffer
import com.go2d.core.util.Scheduler
import com.go2d.core.util.Stopwatch
import kotlin.math.abs

class Position(var x: Float = 0f, var y: Float = 0f) : Component

class Velocity(var dx: Float = 0f, var dy: Float = 0f) : Component

class CounterComponent(var hits: Int = 0) : Component

fun registerDataTests() {
    TestRegistry.suite("core.json") {
        test("parse + stringify object round trip") {
            val text = """{"name":"Go2D","version":2,"pi":3.5,"ok":true,"nested":{"a":[1,2,3]},"n":null}"""
            val obj = Json.parseObject(text)
            Assert.assertEquals("Go2D", obj.str("name"))
            Assert.assertEquals(2, obj.int("version"))
            Assert.assertEquals(3.5, obj.num("pi") ?: 0.0, 1e-9)
            Assert.assertEquals(true, obj.bool("ok"))
            Assert.assertTrue(obj.get("n") is JsonValue.Null)
            val nested = obj.obj("nested")!!
            Assert.assertEquals(3, nested.arr("a")!!.items.size)
            val written = Json.stringify(obj)
            val reparsed = Json.parseObject(written)
            Assert.assertEquals("Go2D", reparsed.str("name"))
            Assert.assertEquals(3, reparsed.obj("nested")!!.arr("a")!!.items.size)
        }

        test("parser rejects malformed input") {
            Assert.assertThrows(Json.JsonException::class.java) { Json.parse("{\"a\": }") }
            Assert.assertThrows(Json.JsonException::class.java) { Json.parse("[1,2") }
        }

        test("unicode + control-character escape handling") {
            val obj = JsonValue.Obj().apply {
                put("s", "aAb\tc\n")
                put("emoji", "�")
            }
            val out = Json.stringify(obj)
            val back = Json.parseObject(out)
            Assert.assertEquals(obj.str("s"), back.str("s"))
            Assert.assertEquals("�", back.str("emoji"))
            Assert.assertFalse(out.contains("\u0000"), "control characters must be escaped")
        }

        test("pretty printer is valid JSON") {
            val obj = Json.parseObject("""{"a":{"b":[1,2]},"c":true}""")
            val pretty = Json.pretty(obj)
            Assert.assertTrue(pretty.contains("\n"))
            Assert.assertEquals(obj.get("c"), Json.parseObject(pretty).get("c"))
        }
    }

    TestRegistry.suite("core.ecs") {
        test("entity add/remove/get component via mapper") {
            val engine = Engine()
            val mapper = ComponentMapper.create<Position>()
            val e = engine.createEntity()
            val p = Position(3f, 4f)
            e.add(p)
            Assert.assertTrue(mapper.has(e))
            Assert.assertEquals(3f, mapper[e]!!.x, 1e-6f)
            Assert.assertEquals(1, e.componentCountValue)
            val removed = e.remove(mapper)
            Assert.assertNotNull(removed)
            Assert.assertFalse(mapper.has(e))
            Assert.assertEquals(0, e.componentCountValue)
        }

        test("component type ids are stable and unique") {
            val a = ComponentTypeRegistry.idFor("com.go2d.test.Position")
            val b = ComponentTypeRegistry.idFor("com.go2d.test.Velocity")
            Assert.assertTrue(a != b)
            Assert.assertEquals(a, ComponentTypeRegistry.idFor("com.go2d.test.Position"))
            Assert.assertEquals("com.go2d.test.Velocity", ComponentTypeRegistry.name(b))
        }

        test("family all() matching") {
            val engine = Engine()
            val family = Family.all(
                ComponentTypeRegistry.idFor("com.go2d.test.Position"),
                ComponentTypeRegistry.idFor("com.go2d.test.Velocity")
            ).get()
            val a = engine.createEntity().also { it.add(Position()); it.add(Velocity()) }
            engine.createEntity().also { it.add(Position()) }
            engine.createEntity().also { it.add(Velocity()) }
            engine.update(1f)
            val matched = engine.getEntitiesFor(family)
            Assert.assertEquals(1, matched.size)
            Assert.assertTrue(matched.contains(a))
        }

        test("family one()/exclude() matching") {
            val engine = Engine()
            val family = Family.one(
                ComponentTypeRegistry.idFor("com.go2d.test.Position"),
                ComponentTypeRegistry.idFor("com.go2d.test.Velocity")
            ).exclude(ComponentTypeRegistry.idFor("com.go2d.test.CounterComponent")).get()
            engine.createEntity().also { it.add(Position()) }
            engine.createEntity().also { it.add(Velocity()) }
            engine.createEntity().also { it.add(CounterComponent()) }
            engine.update(1f)
            Assert.assertEquals(2, engine.getEntitiesFor(family).size)
        }

        test("systems run in priority order") {
            val engine = Engine()
            val order = ArrayList<String>()
            engine.addSystem(object : EntitySystem(priority = 10) {
                override fun update(dt: Float) { order.add("late") }
            })
            engine.addSystem(object : EntitySystem(priority = -10) {
                override fun update(dt: Float) { order.add("early") }
            })
            engine.update(0.5f)
            Assert.assertListEquals(listOf("early", "late"), order)
        }

        test("IteratingSystem visits each matching entity once") {
            val engine = Engine()
            val family = Family.all(ComponentTypeRegistry.idFor("com.go2d.test.Position")).get()
            var visited = 0
            engine.addSystem(object : IteratingSystem(family) {
                override fun processEntity(entity: Entity, dt: Float) { visited++ }
            })
            repeat(5) { engine.createEntity().also { it.add(Position()) } }
            engine.update(1f)
            Assert.assertEquals(5, visited)
        }

        test("entity listeners receive add/remove") {
            val engine = Engine()
            val family = Family.all().get()
            var added = 0
            var removed = 0
            engine.addEntityListener(family, object : com.go2d.core.ecs.EntityListener {
                override fun entityAdded(entity: Entity) { added++ }
                override fun entityRemoved(entity: Entity) { removed++ }
            })
            val e = engine.createEntity()
            Assert.assertEquals(1, added)
            engine.removeEntity(e)
            Assert.assertEquals(1, removed)
        }
    }

    TestRegistry.suite("core.util") {
        test("FastList add/remove/swapRemove") {
            val list = FastList<Int>(4)
            for (i in 0 until 100) list.add(i)
            Assert.assertEquals(100, list.size)
            list.swapRemove(0)
            Assert.assertEquals(99, list.size)
            Assert.assertEquals(99, list[0])
            list.clear()
            Assert.assertEquals(0, list.size)
        }

        test("RingBuffer overwrites oldest") {
            val ring = RingBuffer<Int>(3)
            ring.add(1); ring.add(2); ring.add(3); ring.add(4)
            Assert.assertEquals(3, ring.size)
            Assert.assertEquals(2, ring.get(0))
            Assert.assertEquals(3, ring.get(1))
            Assert.assertEquals(4, ring.get(2))
        }

        test("ObjectPool reuse") {
            val created = intArrayOf(0)
            val pool = ObjectPool(factory = { created[0]++; Any() }, reset = { }, initialCapacity = 0)
            val a = pool.obtain()
            pool.free(a)
            val b = pool.obtain()
            Assert.assertTrue(a === b)
            Assert.assertEquals(1, created[0])
        }

        test("Stopwatch and Clock fixed-step accumulator") {
            val sw = Stopwatch.startNew()
            Thread.sleep(5)
            Assert.assertTrue(sw.elapsedMs() >= 2.0)
            val clock = com.go2d.core.util.Clock(fixedDelta = 1f / 60f)
            var steps = 0
            repeat(20) { steps += clock.advance(1f / 60f) }
            Assert.assertEquals(20, steps)
            Assert.assertEquals(20L, clock.frameCount)
            Assert.assertTrue(clock.fixedTime > 0.3f)
            // min/max helpers must not recurse infinitely
            Assert.assertEquals(3, com.go2d.core.util.min(3, 7))
            Assert.assertEquals(7, com.go2d.core.util.max(3, 7))
        }

        test("Scheduler delayed and interval jobs") {
            val s = Scheduler()
            var fired = 0
            var ticks = 0
            s.after(0.1f) { fired++ }
            s.every(0.05f) { ticks++ }
            for (i in 0 until 20) s.update(0.01f)
            Assert.assertEquals(1, fired)
            Assert.assertTrue(ticks >= 1, "interval job should fire")
            s.cancelAll()
        }

        test("FpsCounter statistics") {
            val fps = FPSCounter(8)
            for (i in 1..8) fps.sample(1f / 30f)
            Assert.assertEquals(30f, fps.current, 1e-3f)
            Assert.assertEquals(30f, fps.average, 1e-3f)
            fps.sample(1f / 60f)
            Assert.assertTrue(fps.average > 30f, "average should rise with a faster frame, was ${fps.average}")
            Assert.assertEquals(60f, fps.max, 1e-3f)
        }

        test("CommandStack undo/redo") {
            val stack = CommandStack()
            var value = 0
            stack.push({ value = 0 }, { value = 1 })
            stack.push({ value = 1 }, { value = 2 })
            value = 2
            Assert.assertTrue(stack.canUndo)
            stack.undo()
            Assert.assertEquals(1, value)
            stack.undo()
            Assert.assertEquals(0, value)
            Assert.assertFalse(stack.canUndo)
            stack.redo()
            Assert.assertEquals(1, value)
        }
    }
}
