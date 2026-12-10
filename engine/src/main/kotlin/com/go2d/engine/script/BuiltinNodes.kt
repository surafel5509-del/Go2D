package com.go2d.engine.script

import com.go2d.core.math.Color
import com.go2d.core.math.MathUtils
import com.go2d.core.math.Vector2
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.round
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tanh

/** Everything a node needs from the running script instance. */
interface NodeContext {
    val node: NodeInstance
    fun input(name: String): Any?
    fun param(name: String): Any?
    fun output(name: String, value: Any?)

    fun getVariable(name: String): Any?
    fun setVariable(name: String, value: Any?)

    fun log(level: String, message: String)
    fun time(): Float
    fun deltaTime(): Float

    fun loadScene(name: String)
    fun reloadScene()
    fun quit()
    fun getSceneName(): String

    fun emitSignal(name: String, payload: Any?)
    fun spawn(prefabId: String, position: Vector2): String?
    fun destroyNode(nodeId: String)
    fun moveNode(nodeId: String, x: Float, y: Float)
    fun getNodePosition(nodeId: String): Vector2
    fun applyForce(nodeId: String, force: Vector2)
    fun setVelocity(nodeId: String, velocity: Vector2)
    fun setNodeProperty(nodeId: String, property: String, value: Any?)

    fun scoreAdd(value: Int)
    fun scoreGet(): Int
    fun scoreSet(value: Int)
    fun healthDamage(value: Float)
    fun healthHeal(value: Float)
    fun healthGet(): Float
    fun healthSet(value: Float)

    fun onScoreChanged(value: Int)
    fun onHealthChanged(value: Float)
    fun onDeath()

    fun executeChain(startNodeId: String, payload: Any?): Int
    fun evaluateOutputs(nodeId: String): Map<String, Any?>
    fun executionTarget(port: String): String?
    fun callFunction(name: String, args: Map<String, Any?>): Any?
    fun setReturnValue(value: Any?)

    /** Returns the requested delay; the executor suspends this chain. */
    fun wait(seconds: Float): Float
    /** Returns the signal name to wait for; the executor suspends this chain. */
    fun waitForSignal(name: String): String?
}

class NodeResult(
    var outputs: MutableMap<String, Any?> = LinkedHashMap(),
    var execNext: MutableList<String> = ArrayList(),
    var suspendSeconds: Float = -1f,
    var suspendSignal: String? = null,
    var error: String? = null
) {
    companion object {
        fun complete(outputs: Map<String, Any?> = emptyMap(), vararg execNext: String): NodeResult =
            NodeResult(LinkedHashMap(outputs), ArrayList(execNext.toList()))

        fun exec(vararg ports: String): NodeResult = complete(emptyMap(), *ports)

        fun value(name: String, value: Any?): NodeResult = complete(mapOf(name to value))

        fun suspendAfter(seconds: Float, vararg ports: String): NodeResult =
            NodeResult(execNext = ArrayList(ports.toList()), suspendSeconds = seconds)

        fun suspendOnSignal(signal: String, vararg ports: String): NodeResult =
            NodeResult(execNext = ArrayList(ports.toList()), suspendSignal = signal)

        fun fail(message: String): NodeResult = NodeResult().also { it.error = message }
    }
}

/** Built-in node library and executor. */
object BuiltinNodes {
    private val defs = LinkedHashMap<String, NodeDef>()

    private fun execIn() = ScriptPort("execIn", PortType.EXECUTION, false)
    private fun execOut() = ScriptPort("execOut", PortType.EXECUTION, true)
    private fun inp(name: String, type: PortType, default: Any? = null) = ScriptPort(name, type, false, default)
    private fun out(name: String, type: PortType, default: Any? = null) = ScriptPort(name, type, true, default)

    private fun register(def: NodeDef) { defs[def.id] = def }

    init {
        registerEvents()
        registerVariables()
        registerMath()
        registerVector()
        registerLogic()
        registerFlow()
        registerSignals()
        registerGame()
        registerTime()
        registerString()
        registerConversion()
        registerDebug()
    }

    fun all(): List<NodeDef> = defs.values.toList()
    fun get(id: String): NodeDef? = defs[id]
    fun categories(): List<String> = defs.values.map { it.category }.distinct().sorted()
    fun byCategory(category: String): List<NodeDef> = defs.values.filter { it.category == category }
    fun byEvent(event: String): List<NodeDef> = defs.values.filter { it.eventName == event }
    fun size(): Int = defs.size

    fun palette(): Map<String, List<NodeDef>> = defs.values.groupBy { it.category }

    private fun registerEvents() {
        register(NodeDef("event.Start", "On Start", "Events", "Runs once when the scene/script starts.",
            outputs = listOf(execOut()), eventName = "Start", hasExecutionInput = false))
        register(NodeDef("event.Update", "On Update", "Events", "Runs every frame.",
            inputs = listOf(inp("deltaTime", PortType.FLOAT, 0f)), outputs = listOf(execOut()),
            eventName = "Update", hasExecutionInput = false))
        register(NodeDef("event.FixedUpdate", "On Fixed Update", "Events", "Runs on the fixed physics step.",
            inputs = listOf(inp("deltaTime", PortType.FLOAT, 0f)), outputs = listOf(execOut()),
            eventName = "FixedUpdate", hasExecutionInput = false))
        register(NodeDef("event.LateUpdate", "On Late Update", "Events", "Runs after all updates.",
            outputs = listOf(execOut()), eventName = "LateUpdate", hasExecutionInput = false))
        register(NodeDef("event.OnCollision", "On Collision", "Events", "Fires when a collision begins.",
            inputs = listOf(inp("other", PortType.OBJECT), inp("normal", PortType.VECTOR2), inp("impulse", PortType.FLOAT)),
            outputs = listOf(execOut()), eventName = "Collision", hasExecutionInput = false))
        register(NodeDef("event.OnTrigger", "On Trigger", "Events", "Fires when a trigger begins.",
            inputs = listOf(inp("other", PortType.OBJECT)), outputs = listOf(execOut()),
            eventName = "Trigger", hasExecutionInput = false))
        register(NodeDef("event.OnDestroy", "On Destroy", "Events", "Runs when the node is destroyed.",
            outputs = listOf(execOut()), eventName = "Destroy", hasExecutionInput = false))
        register(NodeDef("event.OnSpawn", "On Spawn", "Events", "Runs when an object is spawned.",
            outputs = listOf(execOut()), eventName = "Spawn", hasExecutionInput = false))
        register(NodeDef("event.OnSignal", "On Signal", "Events", "Fires when a matching signal is emitted.",
            inputs = listOf(inp("signalName", PortType.STRING, ""), inp("payload", PortType.ANY)),
            outputs = listOf(execOut()), eventName = "Signal", hasExecutionInput = false))
    }

    private fun registerVariables() {
        register(NodeDef("var.Get", "Get Variable", "Variables", "Reads a graph variable.",
            inputs = listOf(inp("name", PortType.STRING, "score")),
            outputs = listOf(out("value", PortType.ANY))))
        register(NodeDef("var.Set", "Set Variable", "Variables", "Writes a graph variable.",
            inputs = listOf(execIn(), inp("name", PortType.STRING, "score"), inp("value", PortType.ANY)),
            outputs = listOf(execOut())))
        register(NodeDef("var.Add", "Add To Variable", "Variables", "Adds to a numeric variable.",
            inputs = listOf(execIn(), inp("name", PortType.STRING, "score"), inp("value", PortType.FLOAT, 1f)),
            outputs = listOf(execOut())))
        register(NodeDef("var.Increment", "Increment Variable", "Variables", "Adds 1 to a numeric variable.",
            inputs = listOf(execIn(), inp("name", PortType.STRING, "score")),
            outputs = listOf(execOut())))
    }

    private fun registerMath() {
        fun binaryMath(id: String, title: String, op: (Float, Float) -> Float) {
            register(NodeDef(id, title, "Math",
                inputs = listOf(inp("a", PortType.FLOAT, 0f), inp("b", PortType.FLOAT, 0f)),
                outputs = listOf(out("result", PortType.FLOAT))))
        }
        binaryMath("math.Add", "Add") { a, b -> a + b }
        binaryMath("math.Subtract", "Subtract") { a, b -> a - b }
        binaryMath("math.Multiply", "Multiply") { a, b -> a * b }
        binaryMath("math.Divide", "Divide") { a, b -> if (abs(b) < 1e-9f) 0f else a / b }
        binaryMath("math.Power", "Power") { a, b -> a.pow(b) }
        binaryMath("math.Modulo", "Modulo") { a, b -> if (abs(b) < 1e-9f) 0f else a % b }
        binaryMath("math.Min", "Min") { a, b -> min(a, b) }
        binaryMath("math.Max", "Max") { a, b -> max(a, b) }
        register(NodeDef("math.Abs", "Absolute", "Math",
            inputs = listOf(inp("value", PortType.FLOAT, 0f)), outputs = listOf(out("result", PortType.FLOAT))))
        register(NodeDef("math.Clamp", "Clamp", "Math",
            inputs = listOf(inp("value", PortType.FLOAT, 0f), inp("min", PortType.FLOAT, 0f), inp("max", PortType.FLOAT, 1f)),
            outputs = listOf(out("result", PortType.FLOAT))))
        register(NodeDef("math.Lerp", "Lerp", "Math",
            inputs = listOf(inp("a", PortType.FLOAT, 0f), inp("b", PortType.FLOAT, 1f), inp("t", PortType.FLOAT, 0.5f)),
            outputs = listOf(out("result", PortType.FLOAT))))
        register(NodeDef("math.Random", "Random Range", "Math",
            inputs = listOf(inp("min", PortType.FLOAT, 0f), inp("max", PortType.FLOAT, 1f)),
            outputs = listOf(out("result", PortType.FLOAT))))
        register(NodeDef("math.Round", "Round", "Math",
            inputs = listOf(inp("value", PortType.FLOAT, 0f)), outputs = listOf(out("result", PortType.INT))))
        register(NodeDef("math.Floor", "Floor", "Math",
            inputs = listOf(inp("value", PortType.FLOAT, 0f)), outputs = listOf(out("result", PortType.INT))))
        register(NodeDef("math.Ceil", "Ceil", "Math",
            inputs = listOf(inp("value", PortType.FLOAT, 0f)), outputs = listOf(out("result", PortType.INT))))
        register(NodeDef("math.Sin", "Sine", "Math",
            inputs = listOf(inp("radians", PortType.FLOAT, 0f)), outputs = listOf(out("result", PortType.FLOAT))))
        register(NodeDef("math.Cos", "Cosine", "Math",
            inputs = listOf(inp("radians", PortType.FLOAT, 0f)), outputs = listOf(out("result", PortType.FLOAT))))
        register(NodeDef("math.Sqrt", "Square Root", "Math",
            inputs = listOf(inp("value", PortType.FLOAT, 0f)), outputs = listOf(out("result", PortType.FLOAT))))
        register(NodeDef("math.Map", "Map Range", "Math",
            inputs = listOf(inp("value", PortType.FLOAT, 0f), inp("inMin", PortType.FLOAT, 0f),
                inp("inMax", PortType.FLOAT, 1f), inp("outMin", PortType.FLOAT, 0f), inp("outMax", PortType.FLOAT, 1f)),
            outputs = listOf(out("result", PortType.FLOAT))))
    }

    private fun registerVector() {
        register(NodeDef("vector.Make", "Make Vector2", "Vector",
            inputs = listOf(inp("x", PortType.FLOAT, 0f), inp("y", PortType.FLOAT, 0f)),
            outputs = listOf(out("result", PortType.VECTOR2))))
        register(NodeDef("vector.Split", "Split Vector2", "Vector",
            inputs = listOf(inp("vector", PortType.VECTOR2, Vector2())),
            outputs = listOf(out("x", PortType.FLOAT), out("y", PortType.FLOAT))))
        register(NodeDef("vector.Length", "Vector Length", "Vector",
            inputs = listOf(inp("vector", PortType.VECTOR2, Vector2())),
            outputs = listOf(out("length", PortType.FLOAT))))
        register(NodeDef("vector.Normalize", "Normalize", "Vector",
            inputs = listOf(inp("vector", PortType.VECTOR2, Vector2())),
            outputs = listOf(out("result", PortType.VECTOR2))))
        register(NodeDef("vector.Lerp", "Vector Lerp", "Vector",
            inputs = listOf(inp("a", PortType.VECTOR2, Vector2()), inp("b", PortType.VECTOR2, Vector2()), inp("t", PortType.FLOAT, 0.5f)),
            outputs = listOf(out("result", PortType.VECTOR2))))
        register(NodeDef("vector.Distance", "Vector Distance", "Vector",
            inputs = listOf(inp("a", PortType.VECTOR2, Vector2()), inp("b", PortType.VECTOR2, Vector2())),
            outputs = listOf(out("distance", PortType.FLOAT))))
        register(NodeDef("vector.Dot", "Vector Dot", "Vector",
            inputs = listOf(inp("a", PortType.VECTOR2, Vector2()), inp("b", PortType.VECTOR2, Vector2())),
            outputs = listOf(out("dot", PortType.FLOAT))))
    }

    private fun registerLogic() {
        fun compare(id: String, title: String, op: (Float, Float) -> Boolean) {
            register(NodeDef(id, title, "Logic",
                inputs = listOf(inp("a", PortType.FLOAT, 0f), inp("b", PortType.FLOAT, 0f)),
                outputs = listOf(out("result", PortType.BOOL))))
        }
        compare("compare.Equal", "Equal") { a, b -> abs(a - b) < 1e-6f }
        compare("compare.NotEqual", "Not Equal") { a, b -> abs(a - b) >= 1e-6f }
        compare("compare.Greater", "Greater") { a, b -> a > b }
        compare("compare.Less", "Less") { a, b -> a < b }
        compare("compare.GreaterEqual", "Greater Or Equal") { a, b -> a >= b }
        compare("compare.LessEqual", "Less Or Equal") { a, b -> a <= b }
        register(NodeDef("logic.And", "And", "Logic",
            inputs = listOf(inp("a", PortType.BOOL, false), inp("b", PortType.BOOL, false)),
            outputs = listOf(out("result", PortType.BOOL))))
        register(NodeDef("logic.Or", "Or", "Logic",
            inputs = listOf(inp("a", PortType.BOOL, false), inp("b", PortType.BOOL, false)),
            outputs = listOf(out("result", PortType.BOOL))))
        register(NodeDef("logic.Not", "Not", "Logic",
            inputs = listOf(inp("value", PortType.BOOL, false)), outputs = listOf(out("result", PortType.BOOL))))
        register(NodeDef("logic.Branch", "Branch", "Logic",
            inputs = listOf(execIn(), inp("condition", PortType.BOOL, false)),
            outputs = listOf(ScriptPort("trueOut", PortType.EXECUTION, true), ScriptPort("falseOut", PortType.EXECUTION, true))))
    }

    private fun registerFlow() {
        register(NodeDef("flow.For", "For Loop", "Flow",
            inputs = listOf(execIn(), inp("start", PortType.INT, 0), inp("end", PortType.INT, 10), inp("step", PortType.INT, 1)),
            outputs = listOf(ScriptPort("body", PortType.EXECUTION, true), out("index", PortType.INT),
                ScriptPort("completed", PortType.EXECUTION, true)),
            params = listOf(ParamDef("maxIterations", ParamType.INT, com.go2d.engine.script.ScriptValidator.MAX_LOOP_ITERATIONS))))
        register(NodeDef("flow.While", "While Loop", "Flow",
            inputs = listOf(execIn(), inp("condition", PortType.BOOL, false)),
            outputs = listOf(ScriptPort("body", PortType.EXECUTION, true),
                ScriptPort("completed", PortType.EXECUTION, true)),
            params = listOf(ParamDef("maxIterations", ParamType.INT, 1000))))
        register(NodeDef("flow.Repeat", "Repeat", "Flow",
            inputs = listOf(execIn(), inp("count", PortType.INT, 3)),
            outputs = listOf(ScriptPort("body", PortType.EXECUTION, true),
                ScriptPort("completed", PortType.EXECUTION, true))))
        register(NodeDef("flow.Sequence", "Sequence", "Flow",
            inputs = listOf(execIn()),
            outputs = listOf(ScriptPort("1", PortType.EXECUTION, true), ScriptPort("2", PortType.EXECUTION, true),
                ScriptPort("3", PortType.EXECUTION, true))))
        register(NodeDef("flow.Wait", "Wait", "Flow",
            inputs = listOf(execIn(), inp("seconds", PortType.FLOAT, 1f)),
            outputs = listOf(execOut())))
        register(NodeDef("flow.WaitSignal", "Wait For Signal", "Flow",
            inputs = listOf(execIn(), inp("signal", PortType.STRING, "")),
            outputs = listOf(execOut())))
        register(NodeDef("flow.FunctionDefine", "Function", "Flow",
            inputs = listOf(execIn()),
            outputs = listOf(execOut()),
            params = listOf(ParamDef("name", ParamType.STRING, "myFunction")))
        )
        register(NodeDef("flow.FunctionCall", "Call Function", "Flow",
            inputs = listOf(execIn()),
            outputs = listOf(execOut()),
            params = listOf(ParamDef("name", ParamType.STRING, "myFunction")))
        )
        register(NodeDef("flow.FunctionReturn", "Function Return", "Flow",
            inputs = listOf(execIn(), inp("value", PortType.ANY)),
            outputs = listOf()))
    }

    private fun registerSignals() {
        register(NodeDef("signal.Emit", "Emit Signal", "Signals",
            inputs = listOf(execIn(), inp("signal", PortType.STRING, ""), inp("payload", PortType.ANY)),
            outputs = listOf(execOut())))
        register(NodeDef("signal.Listen", "Listen For Signal", "Signals",
            inputs = listOf(inp("signal", PortType.STRING, ""), inp("payload", PortType.ANY)),
            outputs = listOf(execOut()), eventName = "Signal", hasExecutionInput = false))
    }

    private fun registerGame() {
        register(NodeDef("game.ScoreAdd", "Add Score", "Game",
            inputs = listOf(execIn(), inp("value", PortType.INT, 1)), outputs = listOf(execOut())))
        register(NodeDef("game.ScoreSet", "Set Score", "Game",
            inputs = listOf(execIn(), inp("value", PortType.INT, 0)), outputs = listOf(execOut())))
        register(NodeDef("game.ScoreGet", "Get Score", "Game",
            outputs = listOf(out("score", PortType.INT))))
        register(NodeDef("game.HealthDamage", "Damage", "Game",
            inputs = listOf(execIn(), inp("amount", PortType.FLOAT, 10f)), outputs = listOf(execOut())))
        register(NodeDef("game.HealthHeal", "Heal", "Game",
            inputs = listOf(execIn(), inp("amount", PortType.FLOAT, 10f)), outputs = listOf(execOut())))
        register(NodeDef("game.HealthSet", "Set Health", "Game",
            inputs = listOf(execIn(), inp("value", PortType.FLOAT, 100f)), outputs = listOf(execOut())))
        register(NodeDef("game.HealthGet", "Get Health", "Game",
            outputs = listOf(out("health", PortType.FLOAT))))
        register(NodeDef("game.IsDead", "Is Dead", "Game",
            outputs = listOf(out("dead", PortType.BOOL))))
        register(NodeDef("game.LoadScene", "Load Scene", "Game",
            inputs = listOf(execIn(), inp("scene", PortType.STRING, "")), outputs = listOf(execOut())))
        register(NodeDef("game.ReloadScene", "Reload Scene", "Game",
            inputs = listOf(execIn()), outputs = listOf(execOut())))
        register(NodeDef("game.Quit", "Quit Game", "Game",
            inputs = listOf(execIn()), outputs = listOf(execOut())))
        register(NodeDef("game.GetSceneName", "Get Scene Name", "Game",
            outputs = listOf(out("name", PortType.STRING))))
        register(NodeDef("player.Move", "Move Node", "Player",
            inputs = listOf(execIn(), inp("node", PortType.OBJECT), inp("velocity", PortType.VECTOR2, Vector2())),
            outputs = listOf(execOut())))
        register(NodeDef("player.Jump", "Jump", "Player",
            inputs = listOf(execIn(), inp("node", PortType.OBJECT), inp("force", PortType.FLOAT, 500f)),
            outputs = listOf(execOut())))
        register(NodeDef("player.Flip", "Flip Node", "Player",
            inputs = listOf(execIn(), inp("node", PortType.OBJECT), inp("facingRight", PortType.BOOL, true)),
            outputs = listOf(execOut())))
        register(NodeDef("player.AddForce", "Add Force", "Player",
            inputs = listOf(execIn(), inp("node", PortType.OBJECT), inp("force", PortType.VECTOR2, Vector2())),
            outputs = listOf(execOut())))
        register(NodeDef("player.SetVelocity", "Set Velocity", "Player",
            inputs = listOf(execIn(), inp("node", PortType.OBJECT), inp("velocity", PortType.VECTOR2, Vector2())),
            outputs = listOf(execOut())))
        register(NodeDef("game.Spawn", "Spawn Prefab", "Game",
            inputs = listOf(execIn(), inp("prefab", PortType.STRING, ""), inp("position", PortType.VECTOR2, Vector2())),
            outputs = listOf(execOut(), out("node", PortType.OBJECT))))
        register(NodeDef("game.Destroy", "Destroy Node", "Game",
            inputs = listOf(execIn(), inp("node", PortType.OBJECT)), outputs = listOf(execOut())))
        register(NodeDef("game.SetProperty", "Set Node Property", "Game",
            inputs = listOf(execIn(), inp("node", PortType.OBJECT), inp("property", PortType.STRING, ""),
                inp("value", PortType.ANY)),
            outputs = listOf(execOut())))
    }

    private fun registerTime() {
        register(NodeDef("time.Delta", "Delta Time", "Time",
            outputs = listOf(out("delta", PortType.FLOAT))))
        register(NodeDef("time.Elapsed", "Elapsed Time", "Time",
            outputs = listOf(out("time", PortType.FLOAT))))
        register(NodeDef("time.Timer", "Timer", "Time",
            inputs = listOf(execIn(), inp("seconds", PortType.FLOAT, 1f)),
            outputs = listOf(execOut(), out("remaining", PortType.FLOAT))))
    }

    private fun registerString() {
        register(NodeDef("string.Concat", "Concatenate", "String",
            inputs = listOf(inp("a", PortType.STRING, ""), inp("b", PortType.STRING, "")),
            outputs = listOf(out("result", PortType.STRING))))
        register(NodeDef("string.Format", "Format", "String",
            inputs = listOf(inp("format", PortType.STRING, "{}"), inp("value", PortType.FLOAT, 0f)),
            outputs = listOf(out("result", PortType.STRING))))
        register(NodeDef("string.Length", "Length", "String",
            inputs = listOf(inp("value", PortType.STRING, "")), outputs = listOf(out("length", PortType.INT))))
    }

    private fun registerConversion() {
        register(NodeDef("convert.ToFloat", "To Float", "Conversion",
            inputs = listOf(inp("value", PortType.ANY)), outputs = listOf(out("result", PortType.FLOAT))))
        register(NodeDef("convert.ToInt", "To Int", "Conversion",
            inputs = listOf(inp("value", PortType.ANY)), outputs = listOf(out("result", PortType.INT))))
        register(NodeDef("convert.ToString", "To String", "Conversion",
            inputs = listOf(inp("value", PortType.ANY)), outputs = listOf(out("result", PortType.STRING))))
        register(NodeDef("convert.ToBool", "To Bool", "Conversion",
            inputs = listOf(inp("value", PortType.ANY)), outputs = listOf(out("result", PortType.BOOL))))
    }

    private fun registerDebug() {
        register(NodeDef("debug.Log", "Log Message", "Debug",
            inputs = listOf(execIn(), inp("message", PortType.STRING, ""), inp("level", PortType.STRING, "info")),
            outputs = listOf(execOut())))
    }

    // -----------------------------------------------------------------------
    // Execution
    // -----------------------------------------------------------------------

    fun execute(defId: String, ctx: NodeContext): NodeResult {
        return try {
            when (defId) {
                "event.Start", "event.Update", "event.FixedUpdate", "event.LateUpdate",
                "event.OnCollision", "event.OnTrigger", "event.OnDestroy", "event.OnSpawn",
                "event.OnSignal", "signal.Listen" -> NodeResult.exec("execOut")

                "var.Get" -> NodeResult.value("value", ctx.getVariable(ctx.input("name")?.toString() ?: ""))
                "var.Set" -> {
                    ctx.setVariable(ctx.input("name")?.toString() ?: "", ctx.input("value"))
                    NodeResult.exec("execOut")
                }
                "var.Add" -> {
                    val name = ctx.input("name")?.toString() ?: ""
                    val current = toFloat(ctx.getVariable(name))
                    ctx.setVariable(name, current + toFloat(ctx.input("value")))
                    NodeResult.exec("execOut")
                }
                "var.Increment" -> {
                    val name = ctx.input("name")?.toString() ?: ""
                    ctx.setVariable(name, toFloat(ctx.getVariable(name)) + 1f)
                    NodeResult.exec("execOut")
                }

                "math.Add" -> NodeResult.value("result", toFloat(ctx.input("a")) + toFloat(ctx.input("b")))
                "math.Subtract" -> NodeResult.value("result", toFloat(ctx.input("a")) - toFloat(ctx.input("b")))
                "math.Multiply" -> NodeResult.value("result", toFloat(ctx.input("a")) * toFloat(ctx.input("b")))
                "math.Divide" -> {
                    val b = toFloat(ctx.input("b"))
                    NodeResult.value("result", if (abs(b) < 1e-9f) 0f else toFloat(ctx.input("a")) / b)
                }
                "math.Power" -> NodeResult.value("result", toFloat(ctx.input("a")).pow(toFloat(ctx.input("b"))))
                "math.Modulo" -> {
                    val b = toFloat(ctx.input("b"))
                    NodeResult.value("result", if (abs(b) < 1e-9f) 0f else toFloat(ctx.input("a")) % b)
                }
                "math.Min" -> NodeResult.value("result", min(toFloat(ctx.input("a")), toFloat(ctx.input("b"))))
                "math.Max" -> NodeResult.value("result", max(toFloat(ctx.input("a")), toFloat(ctx.input("b"))))
                "math.Abs" -> NodeResult.value("result", abs(toFloat(ctx.input("value"))))
                "math.Clamp" -> NodeResult.value("result", MathUtils.clamp(
                    toFloat(ctx.input("value")), toFloat(ctx.input("min")), toFloat(ctx.input("max"))))
                "math.Lerp" -> NodeResult.value("result", MathUtils.lerp(
                    toFloat(ctx.input("a")), toFloat(ctx.input("b")), MathUtils.clamp01(toFloat(ctx.input("t")))))
                "math.Random" -> NodeResult.value("result", com.go2d.core.math.EngineRandom.range(
                    toFloat(ctx.input("min")), toFloat(ctx.input("max"))))
                "math.Round" -> NodeResult.value("result", round(toFloat(ctx.input("value"))).toInt())
                "math.Floor" -> NodeResult.value("result", floor(toFloat(ctx.input("value"))).toInt())
                "math.Ceil" -> NodeResult.value("result", kotlin.math.ceil(toFloat(ctx.input("value"))).toInt())
                "math.Sin" -> NodeResult.value("result", sin(toFloat(ctx.input("radians"))))
                "math.Cos" -> NodeResult.value("result", cos(toFloat(ctx.input("radians"))))
                "math.Sqrt" -> NodeResult.value("result", sqrt(kotlin.math.abs(toFloat(ctx.input("value")))))
                "math.Map" -> NodeResult.value("result", MathUtils.remap(
                    toFloat(ctx.input("value")), toFloat(ctx.input("inMin")), toFloat(ctx.input("inMax")),
                    toFloat(ctx.input("outMin")), toFloat(ctx.input("outMax"))))

                "vector.Make" -> NodeResult.value("result", Vector2(toFloat(ctx.input("x")), toFloat(ctx.input("y"))))
                "vector.Split" -> {
                    val v = toVector(ctx.input("vector"))
                    ctx.output("x", v.x); ctx.output("y", v.y)
                    NodeResult.complete()
                }
                "vector.Length" -> NodeResult.value("length", toVector(ctx.input("vector")).length())
                "vector.Normalize" -> NodeResult.value("result", toVector(ctx.input("vector")).normalized())
                "vector.Lerp" -> NodeResult.value("result", Vector2.lerp(
                    toVector(ctx.input("a")), toVector(ctx.input("b")), MathUtils.clamp01(toFloat(ctx.input("t")))))
                "vector.Distance" -> NodeResult.value("distance", toVector(ctx.input("a")).distance(toVector(ctx.input("b"))))
                "vector.Dot" -> NodeResult.value("dot", toVector(ctx.input("a")).dot(toVector(ctx.input("b"))))

                "compare.Equal" -> NodeResult.value("result", abs(toFloat(ctx.input("a")) - toFloat(ctx.input("b"))) < 1e-6f)
                "compare.NotEqual" -> NodeResult.value("result", abs(toFloat(ctx.input("a")) - toFloat(ctx.input("b"))) >= 1e-6f)
                "compare.Greater" -> NodeResult.value("result", toFloat(ctx.input("a")) > toFloat(ctx.input("b")))
                "compare.Less" -> NodeResult.value("result", toFloat(ctx.input("a")) < toFloat(ctx.input("b")))
                "compare.GreaterEqual" -> NodeResult.value("result", toFloat(ctx.input("a")) >= toFloat(ctx.input("b")))
                "compare.LessEqual" -> NodeResult.value("result", toFloat(ctx.input("a")) <= toFloat(ctx.input("b")))
                "logic.And" -> NodeResult.value("result", toBool(ctx.input("a")) && toBool(ctx.input("b")))
                "logic.Or" -> NodeResult.value("result", toBool(ctx.input("a")) || toBool(ctx.input("b")))
                "logic.Not" -> NodeResult.value("result", !toBool(ctx.input("value")))
                "logic.Branch" -> {
                    val ports = if (toBool(ctx.input("condition"))) listOf("trueOut") else listOf("falseOut")
                    NodeResult.exec(*ports.toTypedArray())
                }

                "flow.For" -> {
                    val start = toInt(ctx.input("start"))
                    val end = toInt(ctx.input("end"))
                    val step = toInt(ctx.input("step")).coerceAtLeast(1)
                    val body = ctx.executionTarget("body")
                    if (body == null) { return NodeResult.exec("completed") }
                    val maxIter = toInt(ctx.param("maxIterations"))
                        .coerceIn(1, com.go2d.engine.script.ScriptValidator.MAX_LOOP_ITERATIONS)
                    var i = start
                    var iter = 0
                    while (i < end && iter < maxIter) {
                        ctx.executeChain(body, i)
                        i += step
                        iter++
                    }
                    NodeResult.exec("completed")
                }
                "flow.While" -> {
                    val maxIter = toInt(ctx.param("maxIterations")).coerceAtMost(10000)
                    val body = ctx.executionTarget("body")
                    if (body == null) { return NodeResult.exec("completed") }
                    var iter = 0
                    while (iter < maxIter && toBool(ctx.input("condition"))) {
                        ctx.executeChain(body, iter)
                        iter++
                    }
                    NodeResult.exec("completed")
                }
                "flow.Repeat" -> {
                    val count = toInt(ctx.input("count")).coerceIn(0, 10000)
                    val body = ctx.executionTarget("body")
                    if (body == null) { return NodeResult.exec("completed") }
                    for (i in 0 until count) ctx.executeChain(body, i)
                    NodeResult.exec("completed")
                }
                "flow.Sequence" -> NodeResult.exec("1", "2", "3")
                "flow.Wait" -> NodeResult.suspendAfter(toFloat(ctx.input("seconds")).coerceAtLeast(0f), "execOut")
                "flow.WaitSignal" -> {
                    val name = ctx.input("signal")?.toString() ?: ""
                    NodeResult.suspendOnSignal(name, "execOut")
                }
                "flow.FunctionDefine" -> NodeResult.exec("execOut")
                "flow.FunctionCall" -> {
                    val name = ctx.param("name")?.toString() ?: ""
                    ctx.callFunction(name, emptyMap())
                    NodeResult.exec("execOut")
                }
                "flow.FunctionReturn" -> {
                    ctx.setReturnValue(ctx.input("value"))
                    NodeResult.complete()
                }

                "signal.Emit" -> {
                    ctx.emitSignal(ctx.input("signal")?.toString() ?: "", ctx.input("payload"))
                    NodeResult.exec("execOut")
                }

                "game.ScoreAdd" -> {
                    val v = toInt(ctx.input("value"))
                    ctx.scoreAdd(v)
                    ctx.onScoreChanged(ctx.scoreGet())
                    NodeResult.exec("execOut")
                }
                "game.ScoreSet" -> {
                    val v = toInt(ctx.input("value"))
                    ctx.scoreSet(v)
                    ctx.onScoreChanged(v)
                    NodeResult.exec("execOut")
                }
                "game.ScoreGet" -> NodeResult.value("score", ctx.scoreGet())
                "game.HealthDamage" -> {
                    val v = toFloat(ctx.input("amount"))
                    ctx.healthDamage(v)
                    val h = ctx.healthGet()
                    ctx.onHealthChanged(h)
                    if (h <= 0f) ctx.onDeath()
                    NodeResult.exec("execOut")
                }
                "game.HealthHeal" -> {
                    ctx.healthHeal(toFloat(ctx.input("amount")))
                    ctx.onHealthChanged(ctx.healthGet())
                    NodeResult.exec("execOut")
                }
                "game.HealthSet" -> {
                    ctx.healthSet(toFloat(ctx.input("value")))
                    ctx.onHealthChanged(ctx.healthGet())
                    NodeResult.exec("execOut")
                }
                "game.HealthGet" -> NodeResult.value("health", ctx.healthGet())
                "game.IsDead" -> NodeResult.value("dead", ctx.healthGet() <= 0f)
                "game.LoadScene" -> { ctx.loadScene(ctx.input("scene")?.toString() ?: ""); NodeResult.exec("execOut") }
                "game.ReloadScene" -> { ctx.reloadScene(); NodeResult.exec("execOut") }
                "game.Quit" -> { ctx.quit(); NodeResult.exec("execOut") }
                "game.GetSceneName" -> NodeResult.value("name", ctx.getSceneName())
                "game.Spawn" -> {
                    val prefab = ctx.input("prefab")?.toString() ?: ""
                    val pos = toVector(ctx.input("position"))
                    val spawned = ctx.spawn(prefab, pos)
                    ctx.output("node", spawned)
                    NodeResult.exec("execOut")
                }
                "game.Destroy" -> { ctx.destroyNode(ctx.input("node")?.toString() ?: ""); NodeResult.exec("execOut") }
                "game.SetProperty" -> {
                    ctx.setNodeProperty(ctx.input("node")?.toString() ?: "",
                        ctx.input("property")?.toString() ?: "", ctx.input("value"))
                    NodeResult.exec("execOut")
                }

                "player.Move" -> {
                    ctx.moveNode(ctx.input("node")?.toString() ?: "", 0f, 0f)
                    ctx.setVelocity(ctx.input("node")?.toString() ?: "", toVector(ctx.input("velocity")))
                    NodeResult.exec("execOut")
                }
                "player.Jump" -> {
                    val f = toFloat(ctx.input("force"))
                    ctx.applyForce(ctx.input("node")?.toString() ?: "", Vector2(0f, f))
                    NodeResult.exec("execOut")
                }
                "player.Flip" -> {
                    ctx.setNodeProperty(ctx.input("node")?.toString() ?: "", "flipX", !toBool(ctx.input("facingRight")))
                    NodeResult.exec("execOut")
                }
                "player.AddForce" -> {
                    ctx.applyForce(ctx.input("node")?.toString() ?: "", toVector(ctx.input("force")))
                    NodeResult.exec("execOut")
                }
                "player.SetVelocity" -> {
                    ctx.setVelocity(ctx.input("node")?.toString() ?: "", toVector(ctx.input("velocity")))
                    NodeResult.exec("execOut")
                }

                "time.Delta" -> NodeResult.value("delta", ctx.deltaTime())
                "time.Elapsed" -> NodeResult.value("time", ctx.time())
                "time.Timer" -> NodeResult.suspendAfter(toFloat(ctx.input("seconds")).coerceAtLeast(0f), "execOut")

                "string.Concat" -> NodeResult.value("result",
                    (ctx.input("a")?.toString() ?: "") + (ctx.input("b")?.toString() ?: ""))
                "string.Format" -> NodeResult.value("result",
                    (ctx.input("format")?.toString() ?: "{}").replace("{}", toFloat(ctx.input("value")).toString()))
                "string.Length" -> NodeResult.value("length", (ctx.input("value")?.toString() ?: "").length)

                "convert.ToFloat" -> NodeResult.value("result", toFloat(ctx.input("value")))
                "convert.ToInt" -> NodeResult.value("result", toInt(ctx.input("value")))
                "convert.ToString" -> NodeResult.value("result", ctx.input("value")?.toString() ?: "")
                "convert.ToBool" -> NodeResult.value("result", toBool(ctx.input("value")))

                "debug.Log" -> {
                    ctx.log(ctx.input("level")?.toString() ?: "info", ctx.input("message")?.toString() ?: "")
                    NodeResult.exec("execOut")
                }

                else -> NodeResult.fail("Unknown node type '$defId'")
            }
        } catch (t: Throwable) {
            NodeResult.fail("Node '$defId' failed: ${t.message}")
        }
    }

    private fun toFloat(value: Any?): Float = when (value) {
        is Number -> value.toFloat()
        is Boolean -> if (value) 1f else 0f
        is String -> value.toFloatOrNull() ?: 0f
        is Vector2 -> value.x
        else -> 0f
    }

    private fun toInt(value: Any?): Int = when (value) {
        is Number -> value.toInt()
        is Boolean -> if (value) 1 else 0
        is String -> value.toIntOrNull() ?: 0
        else -> 0
    }

    private fun toBool(value: Any?): Boolean = when (value) {
        is Boolean -> value
        is Number -> value.toFloat() != 0f
        is String -> value.equals("true", true) || value == "1"
        else -> false
    }

    private fun toVector(value: Any?): Vector2 = when (value) {
        is Vector2 -> value
        is List<*> -> Vector2(
            (value.getOrNull(0) as? Number)?.toFloat() ?: 0f,
            (value.getOrNull(1) as? Number)?.toFloat() ?: 0f
        )
        else -> Vector2()
    }
}
