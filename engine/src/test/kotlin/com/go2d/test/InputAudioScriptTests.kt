package com.go2d.test

import com.go2d.core.math.Vector2
import com.go2d.core.test.Assert
import com.go2d.core.test.TestRegistry
import com.go2d.engine.audio.AudioClip
import com.go2d.engine.audio.AudioOptions
import com.go2d.engine.audio.PcmAudio
import com.go2d.engine.audio.SoftwareAudioEngine
import com.go2d.engine.audio.SoundHandle
import com.go2d.engine.audio.WavCodec
import com.go2d.engine.input.GestureDetector
import com.go2d.engine.input.BindingType
import com.go2d.engine.input.InputAction
import com.go2d.engine.input.InputBinding
import com.go2d.engine.input.InputEvent
import com.go2d.engine.input.InputEventType
import com.go2d.engine.input.InputMap
import com.go2d.engine.input.InputState
import com.go2d.engine.input.PointerButton
import com.go2d.engine.input.VirtualButton
import com.go2d.engine.input.VirtualJoystick
import com.go2d.engine.script.BuiltinNodes
import com.go2d.engine.script.NodeGraph
import com.go2d.engine.script.NodeInstance
import com.go2d.engine.script.NodeResult
import com.go2d.engine.script.ScriptRuntime
import com.go2d.engine.script.ScriptValidator
import com.go2d.engine.script.Wire

fun registerInputTests() {
    TestRegistry.suite("engine.input.state") {
        test("pointer down/move/up tracking") {
            val state = InputState()
            state.onEvent(InputEvent(InputEventType.POINTER_DOWN, pointerId = 3, x = 10f, y = 20f, time = 0.1f))
            Assert.assertTrue(state.isDown(3))
            Assert.assertEquals(3, state.primaryPointerId)
            val p = state.pointer(3)!!
            Assert.assertEquals(10f, p.x, 1e-6f)
            state.onEvent(InputEvent(InputEventType.POINTER_MOVE, pointerId = 3, x = 30f, y = 25f, time = 0.2f))
            Assert.assertEquals(20f, p.deltaX, 1e-6f)
            Assert.assertEquals(5f, p.deltaY, 1e-6f)
            state.onEvent(InputEvent(InputEventType.POINTER_UP, pointerId = 3, x = 30f, y = 25f, time = 0.3f))
            Assert.assertFalse(state.isDown(3))
            state.endFrame()
            Assert.assertEquals(0, state.events.size)
        }

        test("keyboard edges are consumed once") {
            val state = InputState()
            state.onEvent(InputEvent(InputEventType.KEY_DOWN, keyCode = 42, time = 0.1f))
            Assert.assertTrue(state.isKeyDown(42))
            Assert.assertTrue(state.isKeyPressed(42))
            state.endFrame()
            Assert.assertFalse(state.isKeyPressed(42))
            state.onEvent(InputEvent(InputEventType.KEY_UP, keyCode = 42, time = 0.2f))
            Assert.assertTrue(state.isKeyReleased(42))
            state.endFrame()
            Assert.assertFalse(state.isKeyReleased(42))
        }

        test("scroll deltas accumulate and consume") {
            val state = InputState()
            state.onEvent(InputEvent(InputEventType.SCROLL, scrollX = 1f, scrollY = -2f, time = 0.1f))
            state.onEvent(InputEvent(InputEventType.SCROLL, scrollX = 2f, scrollY = 1f, time = 0.2f))
            val (sx, sy) = state.consumeScroll()
            Assert.assertEquals(3f, sx, 1e-6f)
            Assert.assertEquals(-1f, sy, 1e-6f)
            val (sx2, sy2) = state.consumeScroll()
            Assert.assertEquals(0f, sx2, 1e-6f)
            Assert.assertEquals(0f, sy2, 1e-6f)
        }

        test("axis helper combines two keys") {
            val state = InputState()
            state.onEvent(InputEvent(InputEventType.KEY_DOWN, keyCode = 1, time = 0.1f))
            Assert.assertEquals(-1f, state.axis(1, 2), 1e-6f)
            state.onEvent(InputEvent(InputEventType.KEY_DOWN, keyCode = 2, time = 0.2f))
            Assert.assertEquals(0f, state.axis(1, 2), 1e-6f)
            state.onEvent(InputEvent(InputEventType.KEY_UP, keyCode = 1, time = 0.3f))
            Assert.assertEquals(1f, state.axis(1, 2), 1e-6f)
        }
    }

    TestRegistry.suite("engine.input.gestures") {
        test("tap is detected after a short press") {
            val detector = GestureDetector()
            var taps = 0
            detector.onTap = { _, _, _ -> taps++ }
            val state = InputState()
            state.onEvent(InputEvent(InputEventType.POINTER_DOWN, pointerId = 0, x = 50f, y = 50f, time = 0f))
            detector.update(state, 1f / 60f)
            state.onEvent(InputEvent(InputEventType.POINTER_UP, pointerId = 0, x = 50f, y = 50f, time = 0.05f))
            detector.update(state, 1f / 60f)
            Assert.assertEquals(1, taps)
        }

        test("long press fires after the timeout") {
            val detector = GestureDetector()
            var longPresses = 0
            detector.onLongPress = { _, _, _ -> longPresses++ }
            val state = InputState()
            state.onEvent(InputEvent(InputEventType.POINTER_DOWN, pointerId = 0, x = 50f, y = 50f, time = 0f))
            for (i in 0 until 60) detector.update(state, 1f / 60f)
            Assert.assertEquals(1, longPresses)
        }

        test("drag reports movement and end velocity") {
            val detector = GestureDetector()
            var moves = 0
            var endVelocity = 0f
            detector.onDragMove = { _, _, _, _, _ -> moves++ }
            detector.onDragEnd = { _, _, vx, _, _ -> endVelocity = vx }
            val state = InputState()
            state.onEvent(InputEvent(InputEventType.POINTER_DOWN, pointerId = 0, x = 0f, y = 0f, time = 0f))
            detector.update(state, 1f / 60f)
            for (i in 1..10) {
                state.onEvent(InputEvent(InputEventType.POINTER_MOVE, pointerId = 0, x = i * 10f, y = 0f, time = i / 60f))
                detector.update(state, 1f / 60f)
            }
            state.onEvent(InputEvent(InputEventType.POINTER_UP, pointerId = 0, x = 100f, y = 0f, time = 0.2f))
            detector.update(state, 1f / 60f)
            Assert.assertTrue(moves > 0, "no drag move callbacks")
            Assert.assertTrue(endVelocity != 0f, "expected a fling/drag velocity")
        }

        test("double tap is distinguished from two taps") {
            val detector = GestureDetector()
            var taps = 0
            var doubleTaps = 0
            detector.onTap = { _, _, _ -> taps++ }
            detector.onDoubleTap = { _, _, _ -> doubleTaps++ }
            val state = InputState()
            state.onEvent(InputEvent(InputEventType.POINTER_DOWN, pointerId = 0, x = 0f, y = 0f, time = 0f))
            state.onEvent(InputEvent(InputEventType.POINTER_UP, pointerId = 0, x = 0f, y = 0f, time = 0.02f))
            detector.update(state, 1f / 60f)
            state.onEvent(InputEvent(InputEventType.POINTER_DOWN, pointerId = 0, x = 1f, y = 0f, time = 0.1f))
            state.onEvent(InputEvent(InputEventType.POINTER_UP, pointerId = 0, x = 1f, y = 0f, time = 0.12f))
            detector.update(state, 1f / 60f)
            Assert.assertEquals(1, doubleTaps)
        }

        test("pinch gesture reports scale") {
            val detector = GestureDetector()
            var scale = 1f
            var started = false
            detector.onPinchStart = { _, _, s -> scale = s; started = true }
            detector.onPinchChange = { _, _, s -> scale = s }
            val state = InputState()
            state.onEvent(InputEvent(InputEventType.POINTER_DOWN, pointerId = 0, x = 0f, y = 0f, time = 0f))
            state.onEvent(InputEvent(InputEventType.POINTER_DOWN, pointerId = 1, x = 100f, y = 0f, time = 0f))
            detector.update(state, 1f / 60f)
            Assert.assertTrue(started)
            state.onEvent(InputEvent(InputEventType.POINTER_MOVE, pointerId = 0, x = -50f, y = 0f, time = 0.1f))
            detector.update(state, 1f / 60f)
            Assert.assertTrue(scale > 1f, "pinch out should increase scale, got $scale")
        }
    }

    TestRegistry.suite("engine.input.map") {
        test("action isDown / isPressed / axis") {
            val map = InputMap()
            map.addAction(InputAction("moveRight").also { a ->
                val binding = InputBinding(BindingType.KEY); binding.code = 22; a.addBinding(binding)
            })
            map.addAction(InputAction("moveLeft").also { a ->
                val binding = InputBinding(BindingType.KEY); binding.code = 21; binding.scale = -1f; a.addBinding(binding)
            })
            val state = InputState()
            state.onEvent(InputEvent(InputEventType.KEY_DOWN, keyCode = 22, time = 0.1f))
            Assert.assertTrue(map.isDown(state, "moveRight"))
            Assert.assertFalse(map.isDown(state, "moveLeft"))
            Assert.assertTrue(map.isPressed(state, "moveRight"))
            Assert.assertEquals(1f, map.axis(state, "moveRight"), 1e-6f)
            Assert.assertEquals(0f, map.axis(state, "moveLeft"), 1e-6f)
            state.onEvent(InputEvent(InputEventType.KEY_DOWN, keyCode = 21, time = 0.2f))
            Assert.assertEquals(-1f, map.axis(state, "moveLeft"), 1e-6f)
            state.endFrame()
            Assert.assertFalse(map.isPressed(state, "moveRight"))
        }

        test("default input map covers the standard actions") {
            val map = InputMap.defaultMap()
            Assert.assertTrue(map.actions.isNotEmpty())
            Assert.assertTrue(map.actions.size >= 4, "only ${map.actions.size} default actions")
            val obj = map.serialize()
            Assert.assertTrue(obj.arr("actions")!!.items.size == map.actions.size)
            for (name in map.actions.keys) {
                Assert.assertNotNull(map.action(name))
            }
        }
    }

    TestRegistry.suite("engine.input.virtual") {
        test("joystick reports a clamped direction") {
            val joy = VirtualJoystick("stick", 100f, 100f, 60f)
            Assert.assertTrue(joy.handleDown(0, 100f, 100f))
            joy.handleMove(160f, 100f)
            Assert.assertEquals(1f, joy.value.x, 1e-3f)
            Assert.assertEquals(0f, joy.value.y, 1e-3f)
            Assert.assertEquals(60f, joy.magnitude * 60f, 1f)
            Assert.assertEquals(90f, joy.angleDeg, 1e-3f)
            Assert.assertTrue(joy.handleUp(0))
            Assert.assertFalse(joy.handleUp(0))
        }

        test("button toggles pressed state") {
            val button = VirtualButton("jump", 200f, 200f, 40f)
            Assert.assertTrue(button.handleDown(1, 200f, 200f))
            Assert.assertTrue(button.pressed)
            Assert.assertTrue(button.handleUp(1))
            Assert.assertFalse(button.pressed)
        }

        test("dead zone suppresses small joystick deflection") {
            val joy = VirtualJoystick("stick", 100f, 100f, 60f)
            joy.deadZone = 0.5f
            joy.handleDown(0, 100f, 100f)
            joy.handleMove(110f, 100f)
            Assert.assertEquals(0f, joy.value.x, 1e-6f)
            Assert.assertEquals(0f, joy.magnitude, 1e-6f)
        }
    }
}

fun registerAudioTests() {
    TestRegistry.suite("engine.audio.wav") {
        test("16-bit WAV encode/decode round trip") {
            val pcm = PcmAudio(8000, 1, FloatArray(8000) { kotlin.math.sin(it * 0.05f) * 0.5f })
            val bytes = WavCodec.encode(pcm, 16)
            val back = WavCodec.decode(bytes)
            Assert.assertNotNull(back)
            Assert.assertEquals(8000, back!!.sampleRate)
            Assert.assertEquals(1, back.channels)
            Assert.assertEquals(8000, back.samples.size)
            for (i in 0 until 100) {
                Assert.assertEquals(pcm.samples[i], back.samples[i], 2e-3f)
            }
        }

        test("24-bit and 32-bit WAV decode") {
            for (bits in intArrayOf(8, 24, 32)) {
                val pcm = PcmAudio(44100, 2, FloatArray(1000) { it / 1000f * 0.25f })
                val bytes = WavCodec.encode(pcm, bits)
                val back = WavCodec.decode(bytes)
                Assert.assertNotNull(back, "failed for $bits-bit")
                Assert.assertEquals(44100, back!!.sampleRate)
                Assert.assertEquals(2, back.channels)
                Assert.assertEquals(1000, back.samples.size)
            }
        }

        test("decode rejects garbage") {
            Assert.assertNull(WavCodec.decode(ByteArray(64)))
            Assert.assertNull(WavCodec.decode("not a wav file at all".toByteArray()))
        }
    }

    TestRegistry.suite("engine.audio.synth") {
        test("every built-in sound effect renders non-silent audio") {
            val bank = com.go2d.engine.audio.AudioSynth.soundBank()
            Assert.assertTrue(bank.isNotEmpty())
            for ((name, pcm) in bank) {
                Assert.assertTrue(pcm.samples.isNotEmpty(), "$name rendered no samples")
                var peak = 0f
                for (s in pcm.samples) peak = maxOf(peak, kotlin.math.abs(s))
                Assert.assertTrue(peak > 0.01f, "$name is silent (peak=$peak)")
            }
        }

        test("music loop generates the requested length") {
            val pcm = com.go2d.engine.audio.AudioSynth.musicLoop("ambient", 22050, bars = 2)
            Assert.assertTrue(pcm.samples.isNotEmpty())
            val seconds = pcm.samples.size.toFloat() / pcm.sampleRate
            Assert.assertTrue(seconds > 1f, "loop too short: ${seconds}s")
        }

        test("synth output is deterministic for a given name") {
            val a = com.go2d.engine.audio.AudioSynth.generate("coin", 8000)
            val b = com.go2d.engine.audio.AudioSynth.generate("coin", 8000)
            Assert.assertArrayEquals(a, b, 1e-7f)
        }
    }

    TestRegistry.suite("engine.audio.engine") {
        test("loads a WAV clip and plays a voice") {
            val engine = SoftwareAudioEngine(sampleRate = 8000, maxVoices = 4, bufferFrames = 256)
            val pcm = PcmAudio(8000, 1, FloatArray(8000) { kotlin.math.sin(it * 0.1f) * 0.4f })
            val clip = AudioClip("tone", "Tone", pcm)
            engine.registerClip(clip)
            Assert.assertNotNull(engine.getClip("tone"))
            val handle: SoundHandle = engine.play("tone", AudioOptions(volume = 0.5f, pitch = 1.5f))!!
            Assert.assertNotNull(handle)
            Assert.assertTrue(handle.isValid)
            Assert.assertTrue(engine.activeVoiceCount() >= 1)
            engine.update(1f / 60f)
            engine.stop(handle)
            Assert.assertFalse(handle.isValid)
            engine.dispose()
        }

        test("unknown clip ids are rejected") {
            val engine = SoftwareAudioEngine()
            Assert.assertNull(engine.play("missing"))
            Assert.assertNull(engine.loadWav("bad", ByteArray(8)))
        }

        test("voice stealing caps the active voice count") {
            val engine = SoftwareAudioEngine(sampleRate = 8000, maxVoices = 2, bufferFrames = 128)
            val clip = AudioClip("tone", "Tone", PcmAudio(8000, 1, FloatArray(8000)))
            engine.registerClip(clip)
            engine.play("tone", AudioOptions(loop = true))
            engine.play("tone", AudioOptions(loop = true))
            engine.play("tone", AudioOptions(loop = true))
            Assert.assertTrue(engine.activeVoiceCount() <= 2, "voices: ${engine.activeVoiceCount()}")
        }

        test("bus hierarchy applies volume and mute") {
            val engine = SoftwareAudioEngine()
            engine.createBus("sfx", "master")
            engine.createBus("combat", "sfx")
            engine.setBusVolume("master", 0.5f)
            engine.setBusVolume("sfx", 0.5f)
            engine.muteBus("combat", true)
            val master = engine.buses["master"]!!
            val sfx = engine.buses["sfx"]!!
            val combat = engine.buses["combat"]!!
            Assert.assertEquals(0.5f, master.effectiveVolume(), 1e-6f)
            Assert.assertEquals(0.25f, sfx.effectiveVolume(), 1e-6f)
            Assert.assertEquals(0f, combat.effectiveVolume(), 1e-6f)
            Assert.assertEquals("sfx", combat.parent!!.name)
        }

        test("mixer produces a finite buffer") {
            val engine = SoftwareAudioEngine(sampleRate = 8000, maxVoices = 4, bufferFrames = 128)
            val clip = AudioClip("tone", "Tone", PcmAudio(8000, 1, FloatArray(8000) { 0.3f }))
            engine.registerClip(clip)
            engine.play("tone", AudioOptions(loop = true))
            engine.update(1f / 60f)
            val buffer = FloatArray(128)
            engine.render(buffer)
            Assert.assertEquals(128, buffer.size)
            for (s in buffer) {
                Assert.assertTrue(s.isFinite())
                Assert.assertTrue(kotlin.math.abs(s) <= 1.5f, "mixer output out of range: $s")
            }
        }
    }
}

fun registerScriptTests() {
    TestRegistry.suite("engine.script.nodes") {
        test("built-in palette is organised by category") {
            val all = BuiltinNodes.all()
            Assert.assertTrue(all.size >= 40, "only ${all.size} nodes registered")
            val categories = BuiltinNodes.categories()
            Assert.assertTrue(categories.contains("Events"))
            Assert.assertTrue(categories.contains("Math"))
            Assert.assertTrue(categories.contains("Flow"))
            Assert.assertTrue(categories.contains("Game"))
            val palette = BuiltinNodes.palette()
            for ((category, nodes) in palette) {
                Assert.assertTrue(nodes.isNotEmpty(), "empty category $category")
            }
            for (node in all) {
                Assert.assertTrue(node.title.isNotBlank(), "${node.id} has no title")
            }
        }

        test("math and conversion nodes compute") {
            val add = BuiltinNodes.execute("math.Add", fakeContext(mapOf("a" to 3f, "b" to 4f)))
            Assert.assertEquals(7f, add.outputs["result"] as Float, 1e-6f)
            val clamp = BuiltinNodes.execute("math.Clamp", fakeContext(mapOf("value" to 9f, "min" to 0f, "max" to 5f)))
            Assert.assertEquals(5f, clamp.outputs["result"] as Float, 1e-6f)
            val abs = BuiltinNodes.execute("math.Abs", fakeContext(mapOf("value" to -2.5f)))
            Assert.assertEquals(2.5f, abs.outputs["result"] as Float, 1e-6f)
            val toString = BuiltinNodes.execute("convert.ToString", fakeContext(mapOf("value" to 42)))
            Assert.assertEquals("42", toString.outputs["result"])
        }

        test("vector nodes compose and split") {
            val make = BuiltinNodes.execute("vector.Make", fakeContext(mapOf("x" to 3f, "y" to 4f)))
            val v = make.outputs["result"] as Vector2
            Assert.assertEquals(5f, v.length(), 1e-5f)
            val length = BuiltinNodes.execute("vector.Length", fakeContext(mapOf("vector" to v)))
            Assert.assertEquals(5f, length.outputs["length"] as Float, 1e-5f)
            val normalized = BuiltinNodes.execute("vector.Normalize", fakeContext(mapOf("vector" to v)))
            Assert.assertEquals(1f, (normalized.outputs["result"] as Vector2).length(), 1e-4f)
        }

        test("string nodes concatenate and measure") {
            val concat = BuiltinNodes.execute("string.Concat", fakeContext(mapOf("a" to "foo", "b" to "bar")))
            Assert.assertEquals("foobar", concat.outputs["result"])
            val len = BuiltinNodes.execute("string.Length", fakeContext(mapOf("value" to "hello")))
            Assert.assertEquals(5, len.outputs["length"])
        }

        test("node errors are surfaced, not thrown") {
            val result = BuiltinNodes.execute("math.Divide", fakeContext(mapOf("a" to 1f, "b" to 0f)))
            Assert.assertEquals(0f, result.outputs["result"] as Float, 1e-6f)
        }
    }

    TestRegistry.suite("engine.script.graph") {
        test("serialize/deserialize round trip") {
            val graph = NodeGraph("g1", "Player logic")
            graph.description = "test"
            graph.variables.add(com.go2d.engine.script.VariableDef("score", com.go2d.engine.script.PortType.FLOAT, 0f))
            graph.addNode(NodeInstance("n1", "event.Start", 10f, 20f))
            graph.addNode(NodeInstance("n2", "var.Add", 200f, 20f).also {
                it.setInput("name", "score"); it.setInput("value", 5f)
            })
            graph.addWire(Wire("w1", "n1", "execOut", "n2", "execIn").also { it.isExecution = true })
            val back = NodeGraph.deserialize(graph.serialize())
            Assert.assertEquals("g1", back.id)
            Assert.assertEquals(2, back.nodes.size)
            Assert.assertEquals(1, back.wires.size)
            Assert.assertTrue(back.wires[0].isExecution)
            Assert.assertEquals(1, back.variables.size)
            Assert.assertEquals("score", back.node("n2")!!.input("name") as String?)
        }

        test("copy() is deep") {
            val graph = NodeGraph("g1", "A")
            graph.addNode(NodeInstance("n1", "event.Start"))
            graph.addNode(NodeInstance("n2", "debug.Log"))
            graph.addWire(Wire("w1", "n1", "execOut", "n2", "execIn").also { it.isExecution = true })
            val copy = graph.copy()
            copy.node("n2")!!.setInput("message", "changed")
            Assert.assertNull(graph.node("n2")!!.input("message"))
            Assert.assertEquals(2, copy.nodes.size)
        }

        test("validator rejects unknown nodes, ports and cycles") {
            val library = BuiltinNodes.all().associateBy { it.id }
            val badNode = NodeGraph("bad")
            badNode.addNode(NodeInstance("n1", "does.NotExist"))
            val r1 = ScriptValidator.validate(badNode, library)
            Assert.assertFalse(r1.isValid)
            Assert.assertTrue(r1.errors.any { it.contains("Unknown node type") })

            val badPort = NodeGraph("bad2")
            badPort.addNode(NodeInstance("n1", "event.Start"))
            badPort.addNode(NodeInstance("n2", "debug.Log"))
            badPort.addWire(Wire("w1", "n1", "nope", "n2", "execIn").also { it.isExecution = true })
            val r2 = ScriptValidator.validate(badPort, library)
            Assert.assertFalse(r2.isValid)

            val cycle = NodeGraph("cycle")
            cycle.addNode(NodeInstance("a", "event.Update"))
            cycle.addNode(NodeInstance("b", "debug.Log"))
            cycle.addWire(Wire("w1", "a", "execOut", "b", "execIn").also { it.isExecution = true })
            cycle.addWire(Wire("w2", "b", "execOut", "a", "execIn").also { it.isExecution = true })
            val r3 = ScriptValidator.validate(cycle, library)
            Assert.assertFalse(r3.isValid)
            Assert.assertTrue(r3.errors.any { it.contains("cycle", ignoreCase = true) }, "errors: ${r3.errors}")
        }

        test("import validation enforces size and hash") {
            val ok = ScriptValidator.validateImport(ByteArray(1024), null)
            Assert.assertTrue(ok.isValid)
            val tooBig = ScriptValidator.validateImport(ByteArray(ScriptValidator.MAX_SCRIPT_BYTES + 1), null)
            Assert.assertFalse(tooBig.isValid)
            val payload = "hello".toByteArray()
            val hash = java.security.MessageDigest.getInstance("SHA-256")
                .digest(payload).joinToString("") { "%02x".format(it) }
            Assert.assertTrue(ScriptValidator.validateImport(payload, hash).isValid)
            Assert.assertFalse(ScriptValidator.validateImport(payload, "deadbeef").isValid)
        }
    }

    TestRegistry.suite("engine.script.runtime") {
        test("start chain executes and updates variables") {
            val graph = NodeGraph("g", "counter")
            graph.addNode(NodeInstance("start", "event.Start"))
            graph.addNode(NodeInstance("add1", "var.Add").also {
                it.setInput("name", "score"); it.setInput("value", 5f)
            })
            graph.addNode(NodeInstance("add2", "var.Add").also {
                it.setInput("name", "score"); it.setInput("value", 7f)
            })
            graph.addWire(Wire("w1", "start", "execOut", "add1", "execIn").also { it.isExecution = true })
            graph.addWire(Wire("w2", "add1", "execOut", "add2", "execIn").also { it.isExecution = true })
            val runtime = ScriptRuntime()
            val instance = runtime.create(graph)
            instance.start()
            val score = instance.getVariablePublic("score")
            Assert.assertEquals(12f, (score as Number).toFloat(), 1e-6f)
            runtime.destroy(instance)
        }

        test("update event chain runs each frame") {
            val graph = NodeGraph("g", "ticker")
            graph.addNode(NodeInstance("update", "event.Update"))
            graph.addNode(NodeInstance("inc", "var.Increment").also { it.setInput("name", "ticks") })
            graph.addWire(Wire("w1", "update", "execOut", "inc", "execIn").also { it.isExecution = true })
            val runtime = ScriptRuntime()
            val instance = runtime.create(graph)
            for (i in 0 until 5) runtime.update(1f / 60f)
            Assert.assertEquals(5f, (instance.getVariablePublic("ticks") as Number).toFloat(), 1e-6f)
            Assert.assertEquals(5f / 60f, instance.elapsedTime, 1e-3f)
        }

        test("invalid graphs are refused at creation") {
            val graph = NodeGraph("bad")
            graph.addNode(NodeInstance("x", "not.ARealNode"))
            Assert.assertThrows(IllegalArgumentException::class.java) {
                ScriptRuntime().create(graph)
            }
        }

        test("wait suspends and resumes the chain") {
            val graph = NodeGraph("g", "waiter")
            graph.addNode(NodeInstance("start", "event.Start"))
            graph.addNode(NodeInstance("wait", "flow.Wait").also { it.setInput("seconds", 0.2f) })
            graph.addNode(NodeInstance("log", "debug.Log"))
            graph.addWire(Wire("w1", "start", "execOut", "wait", "execIn").also { it.isExecution = true })
            graph.addWire(Wire("w2", "wait", "execOut", "log", "execIn").also { it.isExecution = true })
            val runtime = ScriptRuntime()
            val instance = runtime.create(graph)
            instance.start()
            Assert.assertEquals(1, instance.pendingCount(), "chain should be suspended")
            runtime.update(0.1f)
            Assert.assertEquals(1, instance.pendingCount())
            runtime.update(0.2f)
            Assert.assertEquals(0, instance.pendingCount(), "chain should have resumed")
        }

        test("score and health game nodes mutate instance state") {
            val graph = NodeGraph("g", "game")
            graph.addNode(NodeInstance("start", "event.Start"))
            graph.addNode(NodeInstance("score", "game.ScoreAdd").also { it.setInput("value", 25) })
            graph.addNode(NodeInstance("damage", "game.HealthDamage").also { it.setInput("amount", 30f) })
            graph.addWire(Wire("w1", "start", "execOut", "score", "execIn").also { it.isExecution = true })
            graph.addWire(Wire("w2", "score", "execOut", "damage", "execIn").also { it.isExecution = true })
            val runtime = ScriptRuntime()
            val instance = runtime.create(graph)
            instance.start()
            Assert.assertEquals(25, instance.score)
            Assert.assertEquals(70f, instance.health, 1e-6f)
        }

        test("signals dispatch to listeners") {
            val graph = NodeGraph("g", "signals")
            graph.addNode(NodeInstance("start", "event.Start"))
            graph.addNode(NodeInstance("emit", "signal.Emit").also {
                it.setInput("signal", "ping"); it.setInput("payload", 1f)
            })
            graph.addNode(NodeInstance("listen", "signal.Listen").also {
                it.setInput("signal", "ping")
            })
            graph.addNode(NodeInstance("after", "debug.Log"))
            graph.addWire(Wire("w1", "start", "execOut", "emit", "execIn").also { it.isExecution = true })
            graph.addWire(Wire("w2", "listen", "execOut", "after", "execIn").also { it.isExecution = true })
            var logged = 0
            val host = object : com.go2d.engine.script.ScriptHost {
                override fun log(level: String, message: String) { logged++ }
            }
            val runtime = ScriptRuntime()
            val instance = runtime.create(graph, host)
            instance.start()
            runtime.update(1f / 60f)
            Assert.assertTrue(logged >= 1, "signal listener never ran")
        }

        test("loops are bounded by the iteration limit") {
            val graph = NodeGraph("g", "looper")
            graph.addNode(NodeInstance("start", "event.Start"))
            graph.addNode(NodeInstance("loop", "flow.For").also {
                it.setInput("start", 0); it.setInput("end", 100000)
            })
            graph.addNode(NodeInstance("inc", "var.Increment").also { it.setInput("name", "i") })
            graph.addWire(Wire("w1", "start", "execOut", "loop", "execIn").also { it.isExecution = true })
            graph.addWire(Wire("w2", "loop", "body", "inc", "execIn").also { it.isExecution = true })
            val runtime = ScriptRuntime()
            val instance = runtime.create(graph)
            instance.start()
            val iterations = (instance.getVariablePublic("i") as Number).toFloat()
            Assert.assertTrue(iterations <= ScriptValidator.MAX_LOOP_ITERATIONS.toFloat(),
                "loop ran $iterations iterations")
        }
    }
}

/** Minimal NodeContext used to exercise individual built-in nodes. */
private fun fakeContext(inputs: Map<String, Any?>): com.go2d.engine.script.NodeContext {
    val node = NodeInstance("test", "test")
    return object : com.go2d.engine.script.NodeContext {
        override val node: NodeInstance get() = node
        override fun input(name: String): Any? = inputs[name]
        override fun param(name: String): Any? = null
        override fun output(name: String, value: Any?) {}
        override fun getVariable(name: String): Any? = null
        override fun setVariable(name: String, value: Any?) {}
        override fun log(level: String, message: String) {}
        override fun time(): Float = 0f
        override fun deltaTime(): Float = 0f
        override fun loadScene(name: String) {}
        override fun reloadScene() {}
        override fun quit() {}
        override fun getSceneName(): String = ""
        override fun emitSignal(name: String, payload: Any?) {}
        override fun spawn(prefabId: String, position: Vector2): String? = null
        override fun destroyNode(nodeId: String) {}
        override fun moveNode(nodeId: String, x: Float, y: Float) {}
        override fun getNodePosition(nodeId: String): Vector2 = Vector2()
        override fun applyForce(nodeId: String, force: Vector2) {}
        override fun setVelocity(nodeId: String, velocity: Vector2) {}
        override fun setNodeProperty(nodeId: String, property: String, value: Any?) {}
        override fun scoreAdd(value: Int) {}
        override fun scoreGet(): Int = 0
        override fun scoreSet(value: Int) {}
        override fun healthDamage(value: Float) {}
        override fun healthHeal(value: Float) {}
        override fun healthGet(): Float = 100f
        override fun healthSet(value: Float) {}
        override fun onScoreChanged(value: Int) {}
        override fun onHealthChanged(value: Float) {}
        override fun onDeath() {}
        override fun executeChain(startNodeId: String, payload: Any?): Int = 0
        override fun evaluateOutputs(nodeId: String): Map<String, Any?> = emptyMap()
        override fun executionTarget(port: String): String? = null
        override fun callFunction(name: String, args: Map<String, Any?>): Any? = null
        override fun setReturnValue(value: Any?) {}
        override fun wait(seconds: Float): Float = seconds
        override fun waitForSignal(name: String): String? = name
    }
}
