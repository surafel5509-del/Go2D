package io.go2d.core

import io.go2d.core.animation.Animator
import io.go2d.core.animation.AnimationClip
import io.go2d.core.animation.AnimationStateMachine
import io.go2d.core.animation.AnimationTrack
import io.go2d.core.animation.InterpolationType
import io.go2d.core.animation.Keyframe
import io.go2d.core.events.EngineEvent
import io.go2d.core.events.EventBus
import io.go2d.core.events.Console
import io.go2d.core.particles.EmitterConfig
import io.go2d.core.particles.ParticlePresets
import io.go2d.core.particles.ParticleSystem
import io.go2d.core.project.ProjectJson
import io.go2d.core.project.ProjectManifest
import io.go2d.core.project.SceneDocument
import io.go2d.core.project.ObjectDocument
import io.go2d.core.project.SceneDocumentOps
import io.go2d.core.scripting.GraphInterpreter
import io.go2d.core.scripting.GraphHost
import io.go2d.core.scripting.Lexer
import io.go2d.core.scripting.NodeLibrary
import io.go2d.core.scripting.Parser
import io.go2d.core.scripting.ScriptGraph
import io.go2d.core.scripting.ScriptRuntime
import io.go2d.core.scripting.ScriptSyntaxException
import io.go2d.testkit.Assert
import io.go2d.testkit.Go2DTest

class AnimationScriptTest {

    // ---- animation ----

    @Go2DTest
    fun trackLinearInterpolation() {
        val track = AnimationTrack("x")
        track.addKeyframe(Keyframe(0f, 0f))
        track.addKeyframe(Keyframe(1f, 10f))
        Assert.assertNear(0f, track.evaluate(0f))
        Assert.assertNear(5f, track.evaluate(0.5f))
        Assert.assertNear(10f, track.evaluate(1f))
        Assert.assertNear(10f, track.evaluate(5f), "clamped past end")
        Assert.assertNear(0f, track.evaluate(-1f), "clamped before start")
    }

    @Go2DTest
    fun trackStepInterpolation() {
        val track = AnimationTrack("x")
        track.addKeyframe(Keyframe(0f, 0f, interpolation = InterpolationType.STEP))
        track.addKeyframe(Keyframe(1f, 10f))
        Assert.assertNear(0f, track.evaluate(0.9f), "step holds previous value")
    }

    @Go2DTest
    fun trackEasingApplied() {
        val track = AnimationTrack("x")
        track.addKeyframe(Keyframe(0f, 0f, easing = "easeInQuad"))
        track.addKeyframe(Keyframe(1f, 1f))
        val mid = track.evaluate(0.5f)
        Assert.assertNear(0.25f, mid, 1e-3f, "easeInQuad(0.5)=0.25")
    }

    @Go2DTest
    fun clipSampleWithLoop() {
        val clip = AnimationClip("run", loop = true)
        val track = clip.ensureTrack("frame")
        track.addKeyframe(Keyframe(0f, 0f))
        track.addKeyframe(Keyframe(1f, 4f))
        clip.recomputeDuration()

        val out = HashMap<String, Float>()
        clip.sample(1.5f, out) // wraps to 0.5
        Assert.assertNear(2f, out["frame"]!!, 1e-3f, "loop wraps time")
    }

    @Go2DTest
    fun clipSampleNoLoopClamps() {
        val clip = AnimationClip("attack", loop = false)
        val track = clip.ensureTrack("x")
        track.addKeyframe(Keyframe(0f, 0f))
        track.addKeyframe(Keyframe(1f, 100f))
        clip.recomputeDuration()

        val out = HashMap<String, Float>()
        clip.sample(5f, out)
        Assert.assertNear(100f, out["x"]!!, 1e-3f, "clamped at end when not looping")
    }

    @Go2DTest
    fun animatorPlayAndFinish() {
        val clip = AnimationClip("attack", loop = false)
        clip.ensureTrack("x").apply {
            addKeyframe(Keyframe(0f, 0f))
            addKeyframe(Keyframe(1f, 1f))
        }
        clip.recomputeDuration()

        val animator = Animator()
        var finished: String? = null
        animator.onFinished = { finished = it }
        animator.play(clip)
        Assert.assertEquals("attack", animator.currentClipName)

        animator.update(0.5f)
        Assert.isFalse(animator.isPlaying && finished != null, "not finished yet")
        animator.update(1f)
        Assert.assertEquals("attack", finished, "finish callback fired")
    }

    @Go2DTest
    fun animatorCrossFadeSamplesBoth() {
        val a = AnimationClip("a", loop = true).apply {
            ensureTrack("v").apply {
                addKeyframe(Keyframe(0f, 0f))
                addKeyframe(Keyframe(1f, 0f))
            }
            recomputeDuration()
        }
        val b = AnimationClip("b", loop = true).apply {
            ensureTrack("v").apply {
                addKeyframe(Keyframe(0f, 10f))
                addKeyframe(Keyframe(1f, 10f))
            }
            recomputeDuration()
        }

        val animator = Animator()
        animator.play(a)
        animator.play(b, fadeDuration = 1f)
        animator.update(0.5f) // halfway through fade

        val out = HashMap<String, Float>()
        animator.sample(out)
        val v = out["v"]!!
        Assert.isTrue(v in 0f..10f, "blended value in range, was $v")
        Assert.isTrue(kotlin.math.abs(v - 5f) < 2.5f, "roughly midway, was $v")
    }

    @Go2DTest
    fun stateMachineTransitions() {
        val sm = AnimationStateMachine()
        sm.addState("idle", "idle_anim")
        sm.addState("run", "run_anim")
        sm.addState("jump", "jump_anim")
        sm.addTransition("idle", "run", "speed > 0.5")
        sm.addTransition("run", "idle", "speed <= 0.5")
        sm.addTransition("run", "jump", "grounded == false")

        sm.enter("idle")
        Assert.assertEquals("idle", sm.currentState)

        sm.setParameter("speed", 1f)
        val t = sm.update()
        Assert.assertNotNull(t, "transition happened")
        Assert.assertEquals("run", sm.currentState)

        sm.setParameter("grounded", false)
        sm.update()
        Assert.assertEquals("jump", sm.currentState)
    }

    @Go2DTest
    fun stateMachineBoolConditions() {
        val sm = AnimationStateMachine()
        sm.addState("a", "a")
        sm.addState("b", "b")
        sm.addTransition("a", "b", "die")
        sm.enter("a")
        sm.setParameter("die", false)
        sm.update()
        Assert.assertEquals("a", sm.currentState, "stays when condition false")
        sm.setParameter("die", true)
        sm.update()
        Assert.assertEquals("b", sm.currentState, "transitions when true")
    }

    // ---- scripting: GoScript ----

    @Go2DTest
    fun scriptArithmeticAndVariables() {
        val rt = ScriptRuntime()
        rt.execute("fun calc() { return 2 + 3 * 4; }")
        val result = rt.execute("return calc();")
        Assert.assertEquals(14.0, result, "operator precedence")
    }

    @Go2DTest
    fun scriptFunctionsAndRecursion() {
        val rt = ScriptRuntime()
        rt.execute(
            """
            fun fib(n) {
                if (n < 2) { return n; }
                return fib(n - 1) + fib(n - 2);
            }
            """.trimIndent(),
        )
        val result = rt.execute("return fib(10);")
        Assert.assertEquals(55.0, result, "fib(10)")
    }

    @Go2DTest
    fun scriptIfElseBranches() {
        val rt = ScriptRuntime()
        val r = rt.execute(
            """
            fun classify(n) {
                if (n < 0) { return "negative"; }
                else if (n == 0) { return "zero"; }
                else { return "positive"; }
            }
            return classify(-3) + "|" + classify(0) + "|" + classify(7);
            """.trimIndent(),
        )
        Assert.assertEquals("negative|zero|positive", r, "if / else-if / else chain")
    }

    @Go2DTest
    fun scriptForLoopSum() {
        val rt = ScriptRuntime()
        val r = rt.execute(
            """
            var sum = 0;
            for (i = 1, 100) { sum += i; }
            return sum;
            """.trimIndent(),
        )
        Assert.assertEquals(5050.0, r, "sum 1..100")
    }

    @Go2DTest
    fun scriptWhileLoop() {
        val rt = ScriptRuntime()
        val r = rt.execute(
            """
            var n = 0;
            var acc = 0;
            while (n < 10) {
                acc += n;
                n += 1;
            }
            return acc;
            """.trimIndent(),
        )
        Assert.assertEquals(45.0, r, "sum 0..9")
    }

    @Go2DTest
    fun scriptBreakContinue() {
        val rt = ScriptRuntime()
        val r = rt.execute(
            """
            var sum = 0;
            for (i = 0, 100) {
                if (i > 10) { break; }
                if (i % 2 == 0) { continue; }
                sum += i;
            }
            return sum;
            """.trimIndent(),
        )
        Assert.assertEquals(25.0, r, "odd numbers 1..9 (evens skipped via continue)")
    }

    @Go2DTest
    fun scriptStringsAndConcat() {
        val rt = ScriptRuntime()
        val r = rt.execute("return \"hello \" + \"world\" + 42;")
        Assert.assertEquals("hello world42", r)
    }

    @Go2DTest
    fun scriptComparisonAndLogic() {
        val rt = ScriptRuntime()
        Assert.assertEquals(true, rt.execute("return 5 > 3 and 2 <= 2;"))
        Assert.assertEquals(false, rt.execute("return 5 > 3 and 2 > 2;"))
        Assert.assertEquals(true, rt.execute("return not (1 == 2);"))
        Assert.assertEquals(true, rt.execute("return 1 == 1 or 1 == 2;"))
    }

    @Go2DTest
    fun scriptBuiltins() {
        val rt = ScriptRuntime()
        Assert.assertEquals(5.0, rt.execute("return abs(-5);"))
        Assert.assertEquals(3.0, rt.execute("return max(1, 3);"))
        Assert.assertEquals(4.0, rt.execute("return clamp(10, 0, 4);"))
        Assert.assertEquals(2.0, rt.execute("return sqrt(4);"))
        Assert.assertEquals(8.0, rt.execute("return pow(2, 3);"))
    }

    @Go2DTest
    fun scriptHostBindings() {
        val rt = ScriptRuntime()
        val captured = mutableListOf<Any?>()
        rt.exposedFunctions["emit"] = io.go2d.core.scripting.ScriptFunction { args ->
            captured += args[0]
            null
        }
        rt.execute("emit(\"score_changed\");")
        Assert.assertEquals(listOf<Any?>("score_changed"), captured)
    }

    @Go2DTest
    fun scriptSyntaxErrorReported() {
        val rt = ScriptRuntime()
        Assert.assertThrows<ScriptSyntaxException> {
            rt.execute("var = ;")
        }
    }

    @Go2DTest
    fun scriptInstructionBudgetProtectsAgainstInfiniteLoop() {
        val rt = ScriptRuntime(budget = 5_000)
        Assert.assertThrows<IllegalStateException> {
            rt.execute("while (true) { }")
        }
    }

    @Go2DTest
    fun scriptValidateWithoutExecute() {
        val rt = ScriptRuntime()
        Assert.assertEquals(emptyList<String>(), rt.validate("var x = 1;"))
        Assert.isTrue(rt.validate("fun ( {").isNotEmpty(), "reports syntax errors")
    }

    @Go2DTest
    fun scriptDivisionByZeroIsGuarded() {
        val rt = ScriptRuntime()
        val r = rt.execute("return 10 / 0;")
        Assert.assertEquals(0.0, r, "guarded division returns 0")
    }

    // ---- visual scripting ----

    @Go2DTest
    fun nodeLibraryCoversRequiredCategories() {
        val types = NodeLibrary.all().map { it.type }
        Assert.assertContains(types, "event_start")
        Assert.assertContains(types, "event_collision")
        Assert.assertContains(types, "var_set")
        Assert.assertContains(types, "flow_branch")
        Assert.assertContains(types, "flow_forloop")
        Assert.assertContains(types, "logic_compare")
        Assert.assertContains(types, "scene_change")
        Assert.assertContains(types, "var_score_add")
        Assert.assertContains(types, "var_health_damage")
    }

    @Go2DTest
    fun graphConnectAndCyclePrevention() {
        val g = ScriptGraph("t")
        val a = g.addNode("event_start")
        val b = g.addNode("flow_branch")
        val c = g.addNode("var_set")

        Assert.isTrue(g.connect(a.id, "out", b.id, "in"), "a->b ok")
        Assert.isTrue(g.connect(b.id, "out", c.id, "in"), "b->c ok")
        Assert.isFalse(g.connect(c.id, "out", a.id, "in"), "cycle rejected")
        Assert.isFalse(g.connect(a.id, "out", a.id, "in"), "self loop rejected")
    }

    @Go2DTest
    fun graphConnectReplacesExistingInputEdge() {
        val g = ScriptGraph("t")
        val a = g.addNode("event_start")
        val b = g.addNode("flow_branch")
        val c = g.addNode("var_set")
        g.connect(a.id, "out", c.id, "in")
        g.connect(b.id, "out", c.id, "in")
        Assert.assertEquals(1, g.incoming(c.id).size, "input port holds single edge")
    }

    @Go2DTest
    fun graphInterpreterRunsStartChain() {
        val g = ScriptGraph("gameplay")
        val start = g.addNode("event_start")
        val setVar = g.addNode("var_set")
        setVar.properties["name"] = "started"
        setVar.properties["value"] = "true"
        val scoreNode = g.addNode("var_score_add")
        scoreNode.properties["points"] = "10"
        g.connect(start.id, "out", setVar.id, "in")
        g.connect(setVar.id, "out", scoreNode.id, "in")

        val host = object : GraphHost {
            var score = 0
            var started: Any? = null
            override fun setVariable(name: String, value: Any?) { if (name == "started") started = value }
            override fun getVariable(name: String): Any? = if (name == "started") started else null
            override fun addScore(points: Int) { score += points }
            override fun damageHealth(amount: Float) = false
            override fun changeScene(sceneName: String) {}
            override fun destroyObject(targetId: Int) {}
            override fun spawnPrefab(prefab: String, x: Float, y: Float) = 0
            override fun moveSelf(dx: Float, dy: Float) {}
            override fun applyImpulse(x: Float, y: Float) {}
            override fun playSound(clip: String) {}
            override fun emitSignal(name: String) {}
            override fun selfId() = 1
            override fun deltaTime() = 1f / 60f
            override fun random(min: Float, max: Float) = min
        }

        val interp = GraphInterpreter(host)
        interp.fireStart(g)

        Assert.assertEquals(10, host.score, "score node executed")
        Assert.assertEquals(true, host.started, "var_set executed")
    }

    @Go2DTest
    fun graphInterpreterBranchTakesCorrectPath() {
        val g = ScriptGraph("branch")
        val start = g.addNode("event_start")
        val branch = g.addNode("flow_branch")
        val trueScoreNode = g.addNode("var_score_add")
        trueScoreNode.properties["points"] = "5"
        g.connect(start.id, "out", branch.id, "in")
        g.connect(branch.id, "out", trueScoreNode.id, "in")

        val host = object : GraphHost {
            var score = 0
            override fun setVariable(name: String, value: Any?) {}
            override fun getVariable(name: String): Any? = false // condition false
            override fun addScore(points: Int) { score += points }
            override fun damageHealth(amount: Float) = false
            override fun changeScene(sceneName: String) {}
            override fun destroyObject(targetId: Int) {}
            override fun spawnPrefab(prefab: String, x: Float, y: Float) = 0
            override fun moveSelf(dx: Float, dy: Float) {}
            override fun applyImpulse(x: Float, y: Float) {}
            override fun playSound(clip: String) {}
            override fun emitSignal(name: String) {}
            override fun selfId() = 1
            override fun deltaTime() = 1f / 60f
            override fun random(min: Float, max: Float) = min
        }

        val interp = GraphInterpreter(host)
        interp.fireStart(g)
        Assert.assertEquals(0, host.score, "false condition skips true-branch")
    }

    // ---- particles ----

    @Go2DTest
    fun particlePresetsExist() {
        for (name in listOf("fire", "smoke", "rain", "snow", "sparks", "magic", "explosion", "dust", "energy")) {
            val cfg = ParticlePresets.create(name)
            Assert.isTrue(cfg.maxParticles > 0, "$name has pool")
            Assert.isTrue(cfg.lifetimeMax > 0f, "$name has lifetime")
        }
    }

    @Go2DTest
    fun particleSystemEmitsAndDies() {
        val cfg = EmitterConfig().apply {
            maxParticles = 64
            emissionRate = 100f
            lifetimeMin = 0.1f
            lifetimeMax = 0.2f
        }
        val ps = ParticleSystem(cfg, seed = 42)
        Assert.assertEquals(0, ps.activeCount)

        ps.update(0.1f)
        Assert.isTrue(ps.activeCount > 0, "emitted particles")

        ps.update(1f) // all lifetimes expire
        Assert.assertEquals(0, ps.activeCount, "particles die out")
    }

    @Go2DTest
    fun particleSystemDeterministicWithSeed() {
        fun run(): List<Float> {
            val cfg = EmitterConfig().apply {
                maxParticles = 32
                emissionRate = 50f
                shape = EmitterConfig.Shape.BOX
                shapeWidth = 4f
            }
            val ps = ParticleSystem(cfg, seed = 1234)
            ps.update(0.5f)
            return ps.particles.filter { it.alive }.map { it.x }
        }
        val a = run()
        val b = run()
        Assert.assertEquals(a, b, "same seed => same simulation")
    }

    @Go2DTest
    fun particleBurstSpawnsImmediately() {
        val cfg = EmitterConfig().apply {
            maxParticles = 200
            emissionRate = 0f
            burstCount = 50
        }
        val ps = ParticleSystem(cfg, seed = 7)
        ps.burst()
        ps.update(1f / 60f)
        Assert.assertEquals(50, ps.activeCount, "burst spawns exactly burstCount")
    }

    @Go2DTest
    fun particleConfigCopyIsIndependent() {
        val a = ParticlePresets.fire()
        val b = a.copy()
        b.emissionRate = 1f
        b.colorStops[0] = io.go2d.core.particles.ColorStop(0f, io.go2d.core.math.ColorF(0f, 0f, 0f, 0f))
        Assert.isTrue(a.emissionRate != b.emissionRate, "scalar independent")
        Assert.assertNear(1f, a.colorStops[0].color.r, "original untouched")
    }

    // ---- serialization ----

    @Go2DTest
    fun manifestJsonRoundTrip() {
        val m = ProjectManifest(
            name = "My Game",
            packageName = "com.example.game",
            entryScene = "scenes/level1.scene.json",
            resolutionWidth = 1920,
            resolutionHeight = 1080,
            pixelArt = true,
        )
        val json = ProjectJson.writeManifest(m)
        val back = ProjectJson.readManifest(json)
        Assert.assertEquals(m, back, "round trip equality")
    }

    @Go2DTest
    fun sceneDocumentJsonRoundTrip() {
        val doc = SceneDocument(name = "level1")
        doc.objects += ObjectDocument(id = "obj_1", name = "hero")
        doc.objects += ObjectDocument(
            id = "obj_2",
            name = "slime",
            parentId = "obj_1",
            transform = io.go2d.core.project.TransformData(x = 3f, y = 4f),
            health = io.go2d.core.project.HealthData(current = 30f, max = 60f),
        )
        val json = ProjectJson.writeScene(doc)
        val back = ProjectJson.readScene(json)
        Assert.assertEquals(2, back.objects.size)
        Assert.assertEquals("slime", back.objectById("obj_2")?.name)
        Assert.assertEquals(30f, back.objectById("obj_2")?.health?.current)
        Assert.assertEquals("obj_1", back.objectById("obj_2")?.parentId)
    }

    @Go2DTest
    fun sceneDocumentDeleteSubtree() {
        val doc = SceneDocument()
        doc.objects += ObjectDocument(id = "root")
        doc.objects += ObjectDocument(id = "child1", parentId = "root")
        doc.objects += ObjectDocument(id = "child2", parentId = "root")
        doc.objects += ObjectDocument(id = "grand", parentId = "child1")
        doc.objects += ObjectDocument(id = "solo")

        val deleted = SceneDocumentOps.deleteSubtree(doc, "root")
        Assert.assertSameElements(listOf("root", "child1", "child2", "grand"), deleted)
        Assert.assertEquals(1, doc.objects.size, "only solo remains")
    }

    @Go2DTest
    fun sceneDocumentDuplicateSubtree() {
        val doc = SceneDocument()
        doc.objects += ObjectDocument(id = "root", name = "Tower")
        doc.objects += ObjectDocument(id = "barrel", parentId = "root", name = "Barrel")

        val newId = SceneDocumentOps.duplicate(doc, "root")
        Assert.assertNotNull(newId)
        Assert.assertEquals(4, doc.objects.size, "original + copy subtree")
        val copy = doc.objectById(newId!!)!!
        Assert.assertTrue(copy.name.contains("Copy"))
    }

    @Go2DTest
    fun assetIndexSearchAndTags() {
        val idx = io.go2d.core.project.AssetIndex()
        idx.upsert(io.go2d.core.project.AssetRecord("assets/hero.png", "texture", "Hero", listOf("character", "player"), "/characters"))
        idx.upsert(io.go2d.core.project.AssetRecord("assets/slime.png", "texture", "Slime", listOf("character", "enemy"), "/characters"))
        idx.upsert(io.go2d.core.project.AssetRecord("assets/jump.wav", "sound", "Jump", listOf("sfx"), "/audio"))

        Assert.assertEquals(3, idx.search("").size)
        Assert.assertEquals(1, idx.search("jump").size, "case-insensitive search")
        Assert.assertEquals(2, idx.search("character").size, "tag search")
        Assert.assertEquals(2, idx.byFolder("/characters").size)
        Assert.assertEquals(1, idx.byType("sound").size)

        idx.remove("assets/slime.png")
        Assert.assertEquals(2, idx.assets.size)
    }

    @Go2DTest
    fun particleDocumentRoundTrip() {
        val cfg = ParticlePresets.explosion()
        val doc = io.go2d.core.project.ParticleDocument.fromConfig("explosion", cfg)
        val json = ProjectJson.writeParticle(doc)
        val back = ProjectJson.readParticle(json)
        val cfg2 = back.toConfig()
        Assert.assertEquals(cfg.maxParticles, cfg2.maxParticles)
        Assert.assertEquals(cfg.burstCount, cfg2.burstCount)
        Assert.assertEquals(cfg.colorStops.size, cfg2.colorStops.size)
        Assert.assertEquals(cfg.additive, cfg2.additive)
    }

    @Go2DTest
    fun animationDocumentRoundTrip() {
        val clip = AnimationClip("walk", loop = true)
        clip.ensureTrack("transform.x").apply {
            addKeyframe(Keyframe(0f, 0f))
            addKeyframe(Keyframe(1f, 10f, easing = "easeInOutQuad"))
        }
        clip.recomputeDuration()
        val doc = io.go2d.core.project.AnimationDocument.fromClip(clip)
        val json = ProjectJson.writeAnimation(doc)
        val back = ProjectJson.readAnimation(json)
        val clip2 = back.toClip()
        Assert.assertEquals("walk", clip2.name)
        Assert.assertEquals(1, clip2.tracks.size)
        Assert.assertNear(10f, clip2.tracks[0].evaluate(1f), 1e-4f)
        Assert.assertEquals("easeInOutQuad", clip2.tracks[0].keyframes[1].easing)
    }

    @Go2DTest
    fun visualScriptDocumentRoundTrip() {
        val g = ScriptGraph("onHit")
        val e = g.addNode("event_collision")
        val s = g.addNode("var_health_damage")
        s.properties["amount"] = "10"
        g.connect(e.id, "out", s.id, "in")
        g.variables["threshold"] = "5"

        val doc = io.go2d.core.project.VisualScriptDocument.fromGraph(g)
        val json = ProjectJson.writeVisualScript(doc)
        val back = ProjectJson.readVisualScript(json)
        val g2 = back.toGraph()
        Assert.assertEquals(2, g2.nodes.size)
        Assert.assertEquals(1, g2.edges.size)
        Assert.assertEquals("5", g2.variables["threshold"])
    }

    // ---- events / console ----

    @Go2DTest
    fun eventBusPublishSubscribe() {
        EventBus.clear()
        var received: String? = null
        val wrapper = EventBus.subscribe<EngineEvent.SceneLoaded> { received = it.sceneName }
        EventBus.publish(EngineEvent.SceneLoaded("level2"))
        Assert.assertEquals("level2", received)
        EventBus.unsubscribe(wrapper)
        received = null
        EventBus.publish(EngineEvent.SceneLoaded("level3"))
        Assert.assertNull(received, "unsubscribed")
        EventBus.clear()
    }

    @Go2DTest
    fun consoleRingBufferAndFilter() {
        Console.clear()
        Console.info("hello world")
        Console.error("boom happened")
        Console.warn("careful")

        Assert.assertEquals(3, Console.size)
        Assert.assertEquals(1, Console.entries(minLevel = io.go2d.core.events.EngineEvent.ConsoleMessage.Level.ERROR).size)
        Assert.assertEquals(2, Console.entries(filter = "o").size, "filter matches hello + boom? -> hello, boom, careful contains 'o'... ")
        Console.clear()
        Assert.assertEquals(0, Console.size)
    }
}
