package com.go2d.engine.script

import com.go2d.core.math.Vector2
import com.go2d.core.util.Logger
import com.go2d.core.util.Scheduler

/** Game-facing callbacks implemented by the scene/engine. */
interface ScriptHost {
    fun log(level: String, message: String) {}
    fun loadScene(name: String) {}
    fun reloadScene() {}
    fun quit() {}
    fun getSceneName(): String = ""
    fun spawn(prefabId: String, position: Vector2): String? = null
    fun destroyNode(nodeId: String) {}
    fun moveNode(nodeId: String, x: Float, y: Float) {}
    fun getNodePosition(nodeId: String): Vector2 = Vector2()
    fun applyForce(nodeId: String, force: Vector2) {}
    fun setVelocity(nodeId: String, velocity: Vector2) {}
    fun setNodeProperty(nodeId: String, property: String, value: Any?) {}
    fun onScoreChanged(score: Int) {}
    fun onHealthChanged(health: Float) {}
    fun onDeath() {}
}

class Pending(
    val nodeId: String,
    val execPorts: List<String>,
    val payload: Any?,
    var timer: Float = -1f,
    var signal: String? = null
)

/**
 * A running instance of a [NodeGraph]. Executes event-driven node chains with
 * synchronous data flow, bounded loops, timed suspensions and signal waits.
 * No imported code is ever evaluated - only validated built-in nodes run.
 */
class ScriptInstance(
    val graph: NodeGraph,
    val host: ScriptHost = object : ScriptHost {}
) : NodeContext {
    override val node: NodeInstance
        get() = currentContextNode

    private var currentContextNode: NodeInstance = NodeInstance("none", "none")
    private val outputCache = LinkedHashMap<String, Map<String, Any?>>()
    private val recordedOutputs = LinkedHashMap<String, MutableMap<String, Any?>>()
    private val evaluating = HashSet<String>()
    private val pending = ArrayList<Pending>(8)
    private val functions = LinkedHashMap<String, NodeInstance>()
    private val signalListeners = LinkedHashMap<String, MutableList<NodeInstance>>()

    val variables = LinkedHashMap<String, Any?>()
    var score: Int = 0
    var health: Float = 100f
    var maxHealth: Float = 100f
    var elapsedTime: Float = 0f
    var deltaTime: Float = 0f
    var running: Boolean = true
    var stepsThisFrame: Int = 0
        private set

    init {
        for (v in graph.variables) variables[v.name] = v.defaultValue
        buildFunctions()
        buildSignalListeners()
    }

    private fun buildFunctions() {
        for (n in graph.nodes) {
            if (n.defId == "flow.FunctionDefine") {
                val name = n.params["name"]?.toString() ?: continue
                functions[name] = n
            }
        }
    }

    private fun buildSignalListeners() {
        for (n in graph.nodes) {
            if (n.defId == "signal.Listen" || n.defId == "event.OnSignal") {
                val name = n.params["signal"]?.toString() ?: n.inputValues["signal"]?.toString() ?: ""
                if (name.isNotEmpty()) signalListeners.getOrPut(name) { ArrayList() }.add(n)
            }
        }
    }

    override fun input(name: String): Any? = getInputValue(currentContextNode, name)
    override fun param(name: String): Any? {
        val def = BuiltinNodes.get(currentContextNode.defId)
        val p = def?.param(name)
        return currentContextNode.params[name] ?: p?.default
    }

    override fun output(name: String, value: Any?) {
        recordedOutputs.getOrPut(currentContextNode.id) { LinkedHashMap() }[name] = value
    }

    override fun getVariable(name: String): Any? = variables[name]
    override fun setVariable(name: String, value: Any?) { variables[name] = value }

    override fun log(level: String, message: String) {
        when (level.lowercase()) {
            "error" -> Logger.e("Script", message)
            "warning", "warn" -> Logger.w("Script", message)
            else -> Logger.i("Script", message)
        }
        host.log(level, message)
    }

    override fun time(): Float = elapsedTime
    override fun deltaTime(): Float = deltaTime

    override fun loadScene(name: String) = host.loadScene(name)
    override fun reloadScene() = host.reloadScene()
    override fun quit() = host.quit()
    override fun getSceneName(): String = host.getSceneName()
    override fun spawn(prefabId: String, position: Vector2): String? = host.spawn(prefabId, position)
    override fun destroyNode(nodeId: String) = host.destroyNode(nodeId)
    override fun moveNode(nodeId: String, x: Float, y: Float) = host.moveNode(nodeId, x, y)
    override fun getNodePosition(nodeId: String): Vector2 = host.getNodePosition(nodeId)
    override fun applyForce(nodeId: String, force: Vector2) = host.applyForce(nodeId, force)
    override fun setVelocity(nodeId: String, velocity: Vector2) = host.setVelocity(nodeId, velocity)
    override fun setNodeProperty(nodeId: String, property: String, value: Any?) = host.setNodeProperty(nodeId, property, value)

    override fun scoreAdd(value: Int) { score += value }
    override fun scoreGet(): Int = score
    override fun scoreSet(value: Int) { score = value }
    override fun healthDamage(value: Float) { health = (health - value).coerceAtLeast(0f) }
    override fun healthHeal(value: Float) { health = (health + value).coerceAtMost(maxHealth) }
    override fun healthGet(): Float = health
    override fun healthSet(value: Float) { health = value.coerceAtLeast(0f) }
    override fun onScoreChanged(value: Int) = host.onScoreChanged(value)
    override fun onHealthChanged(value: Float) = host.onHealthChanged(value)
    override fun onDeath() = host.onDeath()

    override fun executionTarget(port: String): String? {
        val wires = graph.wiresFrom(currentContextNode.id, port).filter { it.isExecution }
        return wires.firstOrNull()?.toNode
    }

    override fun executeChain(startNodeId: String, payload: Any?): Int {
        var steps = 0
        val stack = ArrayDeque<Pair<String, Any?>>()
        stack.addLast(startNodeId to payload)
        val maxSteps = 10000
        while (stack.isNotEmpty()) {
            if (steps++ > maxSteps) {
                log("error", "Execution step limit exceeded")
                break
            }
            val (nodeId, data) = stack.removeLast()
            val result = executeNodeFor(nodeId, data)
            if (result.error != null) {
                log("error", result.error!!)
                continue
            }
            if (result.suspendSeconds >= 0f) {
                pending.add(Pending(nodeId, result.execNext, data, timer = result.suspendSeconds))
                continue
            }
            if (result.suspendSignal != null) {
                pending.add(Pending(nodeId, result.execNext, data, signal = result.suspendSignal))
                continue
            }
            for (port in result.execNext) {
                val targets = graph.wiresFrom(nodeId, port).filter { it.isExecution }
                for (w in targets) stack.addLast(w.toNode to data)
            }
        }
        return steps
    }

    override fun evaluateOutputs(nodeId: String): Map<String, Any?> {
        val cached = outputCache[nodeId]
        if (cached != null) return cached
        if (!evaluating.add(nodeId)) return emptyMap()
        try {
            val node = graph.node(nodeId) ?: return emptyMap()
            val saved = currentContextNode
            currentContextNode = node
            val outputs = LinkedHashMap<String, Any?>()
            val result = runNode(node)
            outputs.putAll(result.outputs)
            recordedOutputs[nodeId]?.let { outputs.putAll(it) }
            currentContextNode = saved
            outputCache[nodeId] = outputs
            return outputs
        } finally {
            evaluating.remove(nodeId)
        }
    }

    private fun runNode(node: NodeInstance): NodeResult {
        val def = BuiltinNodes.get(node.defId)
        if (def == null) return NodeResult.fail("Unknown node '${node.defId}'")
        if (!node.enabled) return NodeResult.complete()
        val saved = currentContextNode
        currentContextNode = node
        return try {
            BuiltinNodes.execute(node.defId, this)
        } finally {
            currentContextNode = saved
        }
    }

    private fun executeNodeFor(nodeId: String, payload: Any?): NodeResult {
        val node = graph.node(nodeId) ?: return NodeResult.fail("Missing node '$nodeId'")
        if (!node.enabled) return NodeResult.complete()
        val def = BuiltinNodes.get(node.defId) ?: return NodeResult.fail("Unknown node '${node.defId}'")
        val saved = currentContextNode
        currentContextNode = node
        return try {
            // Execution input value is exposed through the "execIn" pseudo-input.
            if (payload != null) node.inputValues["execIn"] = payload
            BuiltinNodes.execute(node.defId, this)
        } finally {
            currentContextNode = saved
        }
    }

    fun getInputValue(node: NodeInstance, portName: String): Any? {
        if (portName == "execIn") return node.inputValues["execIn"]
        val sources = graph.wiresTo(node.id, portName)
        if (sources.isEmpty()) {
            // Fall back to literal input value on the node.
            return node.inputValues[portName]
        }
        val wire = sources.first()
        val sourceNode = graph.node(wire.fromNode) ?: return null
        val outputs = evaluateOutputs(sourceNode.id)
        return outputs[wire.fromPort] ?: sourceNode.inputValues[wire.fromPort]
    }

    fun start() {
        running = true
        triggerEvent("Start", null)
    }

    fun update(dt: Float) {
        if (!running) return
        deltaTime = dt
        elapsedTime += dt
        outputCache.clear()
        recordedOutputs.clear()
        processPending(dt)
        triggerEvent("Update", dt)
        triggerEvent("FixedUpdate", dt)
        stepsThisFrame = 0
    }

    private fun processPending(dt: Float) {
        if (pending.isEmpty()) return
        val iterator = pending.iterator()
        while (iterator.hasNext()) {
            val p = iterator.next()
            if (p.timer >= 0f) {
                p.timer -= dt
                if (p.timer <= 0f) {
                    iterator.remove()
                    resumePending(p)
                }
            }
        }
    }

    private fun resumePending(p: Pending) {
        val stack = ArrayDeque<Pair<String, Any?>>()
        for (port in p.execPorts) {
            val targets = graph.wiresFrom(p.nodeId, port).filter { it.isExecution }
            for (w in targets) stack.addLast(w.toNode to p.payload)
        }
        var steps = 0
        while (stack.isNotEmpty() && steps++ < 10000) {
            val (nodeId, data) = stack.removeLast()
            val result = executeNodeFor(nodeId, data)
            if (result.error != null) { log("error", result.error!!); continue }
            if (result.suspendSeconds >= 0f) { pending.add(Pending(nodeId, result.execNext, data, timer = result.suspendSeconds)); continue }
            if (result.suspendSignal != null) { pending.add(Pending(nodeId, result.execNext, data, signal = result.suspendSignal)); continue }
            for (port in result.execNext) {
                val targets = graph.wiresFrom(nodeId, port).filter { it.isExecution }
                for (w in targets) stack.addLast(w.toNode to data)
            }
        }
    }

    fun triggerEvent(name: String, payload: Any?) {
        if (!running) return
        for (n in graph.nodes) {
            val def = BuiltinNodes.get(n.defId) ?: continue
            if (def.eventName == name) {
                executeChain(n.id, payload)
            }
        }
        // Dynamic signal listeners.
        val listeners = signalListeners[name]
        if (listeners != null) {
            for (n in listeners) executeChain(n.id, payload)
        }
    }

    fun onCollision(other: Any?, normal: Vector2, impulse: Float) {
        triggerEvent("Collision", mapOf("other" to other, "normal" to normal, "impulse" to impulse))
    }

    fun onTrigger(other: Any?) {
        triggerEvent("Trigger", other)
    }

    fun destroy() {
        triggerEvent("Destroy", null)
        running = false
        pending.clear()
    }

    override fun callFunction(name: String, args: Map<String, Any?>): Any? {
        val node = functions[name] ?: return null
        variables["__returnValue"] = null
        for ((k, v) in args) variables["arg.$k"] = v
        executeChain(node.id, null)
        return variables["__returnValue"]
    }

    override fun setReturnValue(value: Any?) { variables["__returnValue"] = value }

    override fun wait(seconds: Float): Float = seconds
    override fun waitForSignal(name: String): String? = name

    override fun emitSignal(name: String, payload: Any?) {
        triggerEvent(name, payload)
    }

    fun pendingCount(): Int = pending.size
    fun variableNames(): Set<String> = variables.keys
    fun getVariablePublic(name: String): Any? = variables[name]
    fun setVariablePublic(name: String, value: Any?) { variables[name] = value }
}

/** Manages all script instances in a scene. */
class ScriptRuntime {
    val instances = ArrayList<ScriptInstance>()
    var globalSignals = LinkedHashMap<String, ArrayList<(Any?) -> Unit>>()
    var executionTimeMs: Float = 0f

    fun create(graph: NodeGraph, host: ScriptHost = object : ScriptHost {}): ScriptInstance {
        val validation = ScriptValidator.validate(graph, BuiltinNodes.all().associateBy { it.id })
        if (!validation.isValid) {
            throw IllegalArgumentException("Invalid script graph: ${validation.errors.joinToString("; ")}")
        }
        val instance = ScriptInstance(graph, host)
        instances.add(instance)
        return instance
    }

    fun destroy(instance: ScriptInstance) {
        instance.destroy()
        instances.remove(instance)
    }

    fun update(dt: Float) {
        val start = System.nanoTime()
        for (instance in instances.toList()) {
            instance.update(dt)
        }
        executionTimeMs = (System.nanoTime() - start) / 1_000_000f
    }

    fun startAll() { for (i in instances.toList()) i.start() }
    fun clear() { instances.forEach { it.destroy() }; instances.clear() }

    fun globalSignal(name: String, payload: Any?) {
        globalSignals[name]?.forEach { it(payload) }
        for (i in instances.toList()) i.emitSignal(name, payload)
    }

    fun stats(): String = "ScriptRuntime(instances=${instances.size}, execution=${executionTimeMs}ms)"
}
