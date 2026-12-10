package io.go2d.core.scripting

import io.go2d.core.events.Console

/**
 * Visual scripting: a data-driven node graph plus a sandboxed expression /
 * script interpreter.
 *
 * Security model (per project requirements, "never execute arbitrary imported
 * scripts without appropriate security controls"):
 *  - Scripts are interpreted, never compiled to JVM bytecode.
 *  - No reflection, no file/network/system access is exposed to scripts.
 *  - Every execution has an instruction budget; exceeding it aborts the script
 *    with a console error instead of hanging the engine.
 */

// ---------------------------------------------------------------------------
// Node graph model
// ---------------------------------------------------------------------------

enum class NodeCategory(val display: String) {
    EVENT("Events"),
    FLOW("Flow"),
    VARIABLE("Variables"),
    MATH("Math"),
    LOGIC("Logic"),
    COLLISION("Collision"),
    INPUT("Input"),
    GAMEPLAY("Gameplay"),
    SCENE("Scene"),
    FUNCTION("Functions"),
    SIGNAL("Signals"),
}

enum class PortType {
    EXEC,
    BOOL,
    INT,
    FLOAT,
    STRING,
    OBJECT,
    ANY,
}

data class NodePort(
    val name: String,
    val type: PortType,
    val isInput: Boolean,
)

/** A node definition: what a node type looks like (editor palette entry). */
data class NodeDefinition(
    val type: String,
    val title: String,
    val category: NodeCategory,
    val ports: List<NodePort>,
    val description: String = "",
)

/** A placed node instance in a graph. */
class GraphNode(
    val id: Int,
    val type: String,
    var x: Float = 0f,
    var y: Float = 0f,
    val properties: MutableMap<String, Any> = mutableMapOf(),
) {
    val inputs: MutableList<NodePort> = mutableListOf()
    val outputs: MutableList<NodePort> = mutableListOf()
}

data class GraphEdge(
    val fromNode: Int,
    val fromPort: String,
    val toNode: Int,
    val toPort: String,
)

/**
 * A visual script graph: nodes + edges + exposed variables.
 * Executed by [GraphInterpreter] starting from EVENT nodes.
 */
class ScriptGraph(val name: String = "script") {

    val nodes = LinkedHashMap<Int, GraphNode>()
    val edges = mutableListOf<GraphEdge>()
    val variables = LinkedHashMap<String, Any>()

    private var nextNodeId = 1

    fun addNode(type: String, x: Float = 0f, y: Float = 0f, id: Int = -1): GraphNode {
        val nodeId = if (id > 0) id else nextNodeId++
        nextNodeId = maxOf(nextNodeId, nodeId + 1)
        val node = GraphNode(nodeId, type, x, y)
        val def = NodeLibrary.definition(type)
        if (def != null) {
            node.inputs += def.ports.filter { it.isInput }
            node.outputs += def.ports.filter { !it.isInput }
        }
        nodes[nodeId] = node
        return node
    }

    fun removeNode(id: Int) {
        nodes.remove(id)
        edges.removeAll { it.fromNode == id || it.toNode == id }
    }

    fun connect(fromNode: Int, fromPort: String, toNode: Int, toPort: String): Boolean {
        if (fromNode == toNode) return false
        // One edge per input port.
        edges.removeAll { it.toNode == toNode && it.toPort == toPort }
        // Prevent cycles through exec ports.
        if (wouldCreateCycle(fromNode, toNode)) return false
        edges += GraphEdge(fromNode, fromPort, toNode, toPort)
        return true
    }

    fun disconnect(toNode: Int, toPort: String) {
        edges.removeAll { it.toNode == toNode && it.toPort == toPort }
    }

    fun incoming(nodeId: Int): List<GraphEdge> = edges.filter { it.toNode == nodeId }
    fun outgoing(nodeId: Int): List<GraphEdge> = edges.filter { it.fromNode == nodeId }

    private fun wouldCreateCycle(from: Int, to: Int): Boolean {
        // DFS from `to` to see if we can reach `from` again.
        val visited = HashSet<Int>()
        val stack = ArrayDeque<Int>()
        stack.addLast(to)
        while (stack.isNotEmpty()) {
            val n = stack.removeLast()
            if (n == from) return true
            if (!visited.add(n)) continue
            outgoing(n).forEach { stack.addLast(it.toNode) }
        }
        return false
    }

    fun eventNodes(): List<GraphNode> = nodes.values.filter { it.type.startsWith("event_") }
}

// ---------------------------------------------------------------------------
// Node library
// ---------------------------------------------------------------------------

object NodeLibrary {

    private val definitions = LinkedHashMap<String, NodeDefinition>()

    init {
        fun execIn() = NodePort("in", PortType.EXEC, isInput = true)
        fun execOut() = NodePort("out", PortType.EXEC, isInput = false)

        register(
            NodeDefinition(
                "event_start", "On Start", NodeCategory.EVENT,
                listOf(execOut()), "Fires once when the scene begins",
            )
        )
        register(
            NodeDefinition(
                "event_update", "Every Frame", NodeCategory.EVENT,
                listOf(execOut(), NodePort("delta", PortType.FLOAT, isInput = false)),
                "Fires every frame with delta time",
            )
        )
        register(
            NodeDefinition(
                "event_collision", "On Collision", NodeCategory.COLLISION,
                listOf(
                    execOut(),
                    NodePort("self", PortType.OBJECT, isInput = false),
                    NodePort("other", PortType.OBJECT, isInput = false),
                ),
                "Fires when this object collides with another",
            )
        )
        register(
            NodeDefinition(
                "event_trigger", "On Trigger Enter", NodeCategory.COLLISION,
                listOf(
                    execOut(),
                    NodePort("self", PortType.OBJECT, isInput = false),
                    NodePort("other", PortType.OBJECT, isInput = false),
                ),
            )
        )
        register(
            NodeDefinition(
                "event_input", "On Input", NodeCategory.INPUT,
                listOf(
                    execOut(),
                    NodePort("action", PortType.STRING, isInput = false),
                ),
                "Fires when a bound input action is pressed",
            )
        )

        register(
            NodeDefinition(
                "flow_branch", "Branch", NodeCategory.FLOW,
                listOf(execIn(), NodePort("condition", PortType.BOOL, isInput = true), execOut(), NodePort("else", PortType.EXEC, isInput = false)),
            )
        )
        register(
            NodeDefinition(
                "flow_sequence", "Sequence", NodeCategory.FLOW,
                listOf(execIn(), execOut(), NodePort("then", PortType.EXEC, isInput = false)),
            )
        )
        register(
            NodeDefinition(
                "flow_forloop", "For Loop", NodeCategory.FLOW,
                listOf(
                    execIn(),
                    NodePort("from", PortType.INT, isInput = true),
                    NodePort("to", PortType.INT, isInput = true),
                    execOut(),
                    NodePort("loop", PortType.EXEC, isInput = false),
                    NodePort("index", PortType.INT, isInput = false),
                    NodePort("done", PortType.EXEC, isInput = false),
                ),
            )
        )
        register(
            NodeDefinition(
                "flow_while", "While", NodeCategory.FLOW,
                listOf(
                    execIn(),
                    NodePort("condition", PortType.BOOL, isInput = true),
                    execOut(),
                    NodePort("body", PortType.EXEC, isInput = false),
                ),
            )
        )
        register(
            NodeDefinition(
                "flow_delay", "Delay", NodeCategory.FLOW,
                listOf(execIn(), NodePort("seconds", PortType.FLOAT, isInput = true), execOut(), NodePort("after", PortType.EXEC, isInput = false)),
            )
        )

        register(
            NodeDefinition(
                "var_get", "Get Variable", NodeCategory.VARIABLE,
                listOf(NodePort("name", PortType.STRING, isInput = true), NodePort("value", PortType.ANY, isInput = false)),
            )
        )
        register(
            NodeDefinition(
                "var_set", "Set Variable", NodeCategory.VARIABLE,
                listOf(execIn(), NodePort("name", PortType.STRING, isInput = true), NodePort("value", PortType.ANY, isInput = true), execOut()),
            )
        )
        register(
            NodeDefinition(
                "var_score_add", "Add Score", NodeCategory.GAMEPLAY,
                listOf(execIn(), NodePort("points", PortType.INT, isInput = true), execOut()),
            )
        )
        register(
            NodeDefinition(
                "var_health_damage", "Damage Health", NodeCategory.GAMEPLAY,
                listOf(execIn(), NodePort("amount", PortType.FLOAT, isInput = true), execOut()),
            )
        )

        register(
            NodeDefinition(
                "math_add", "Add", NodeCategory.MATH,
                listOf(NodePort("a", PortType.FLOAT, isInput = true), NodePort("b", PortType.FLOAT, isInput = true), NodePort("result", PortType.FLOAT, isInput = false)),
            )
        )
        register(
            NodeDefinition(
                "math_subtract", "Subtract", NodeCategory.MATH,
                listOf(NodePort("a", PortType.FLOAT, isInput = true), NodePort("b", PortType.FLOAT, isInput = true), NodePort("result", PortType.FLOAT, isInput = false)),
            )
        )
        register(
            NodeDefinition(
                "math_multiply", "Multiply", NodeCategory.MATH,
                listOf(NodePort("a", PortType.FLOAT, isInput = true), NodePort("b", PortType.FLOAT, isInput = true), NodePort("result", PortType.FLOAT, isInput = false)),
            )
        )
        register(
            NodeDefinition(
                "math_random", "Random Range", NodeCategory.MATH,
                listOf(NodePort("min", PortType.FLOAT, isInput = true), NodePort("max", PortType.FLOAT, isInput = true), NodePort("value", PortType.FLOAT, isInput = false)),
            )
        )

        register(
            NodeDefinition(
                "logic_compare", "Compare", NodeCategory.LOGIC,
                listOf(
                    NodePort("a", PortType.ANY, isInput = true),
                    NodePort("op", PortType.STRING, isInput = true),
                    NodePort("b", PortType.ANY, isInput = true),
                    NodePort("result", PortType.BOOL, isInput = false),
                ),
            )
        )
        register(
            NodeDefinition(
                "logic_and", "And", NodeCategory.LOGIC,
                listOf(NodePort("a", PortType.BOOL, isInput = true), NodePort("b", PortType.BOOL, isInput = true), NodePort("result", PortType.BOOL, isInput = false)),
            )
        )
        register(
            NodeDefinition(
                "logic_or", "Or", NodeCategory.LOGIC,
                listOf(NodePort("a", PortType.BOOL, isInput = true), NodePort("b", PortType.BOOL, isInput = true), NodePort("result", PortType.BOOL, isInput = false)),
            )
        )
        register(
            NodeDefinition(
                "logic_not", "Not", NodeCategory.LOGIC,
                listOf(NodePort("value", PortType.BOOL, isInput = true), NodePort("result", PortType.BOOL, isInput = false)),
            )
        )

        register(
            NodeDefinition(
                "signal_emit", "Emit Signal", NodeCategory.SIGNAL,
                listOf(execIn(), NodePort("name", PortType.STRING, isInput = true), execOut()),
            )
        )
        register(
            NodeDefinition(
                "signal_on", "On Signal", NodeCategory.SIGNAL,
                listOf(execOut(), NodePort("name", PortType.STRING, isInput = true)),
            )
        )

        register(
            NodeDefinition(
                "scene_change", "Change Scene", NodeCategory.SCENE,
                listOf(execIn(), NodePort("scene", PortType.STRING, isInput = true), execOut()),
            )
        )
        register(
            NodeDefinition(
                "object_destroy", "Destroy Object", NodeCategory.SCENE,
                listOf(execIn(), NodePort("target", PortType.OBJECT, isInput = true), execOut()),
            )
        )
        register(
            NodeDefinition(
                "object_spawn", "Spawn Prefab", NodeCategory.SCENE,
                listOf(
                    execIn(),
                    NodePort("prefab", PortType.STRING, isInput = true),
                    NodePort("x", PortType.FLOAT, isInput = true),
                    NodePort("y", PortType.FLOAT, isInput = true),
                    execOut(),
                    NodePort("spawned", PortType.OBJECT, isInput = false),
                ),
            )
        )
        register(
            NodeDefinition(
                "move_translate", "Move", NodeCategory.GAMEPLAY,
                listOf(
                    execIn(),
                    NodePort("x", PortType.FLOAT, isInput = true),
                    NodePort("y", PortType.FLOAT, isInput = true),
                    execOut(),
                ),
            )
        )
        register(
            NodeDefinition(
                "physics_impulse", "Apply Impulse", NodeCategory.GAMEPLAY,
                listOf(
                    execIn(),
                    NodePort("x", PortType.FLOAT, isInput = true),
                    NodePort("y", PortType.FLOAT, isInput = true),
                    execOut(),
                ),
            )
        )
        register(
            NodeDefinition(
                "audio_play", "Play Sound", NodeCategory.GAMEPLAY,
                listOf(execIn(), NodePort("clip", PortType.STRING, isInput = true), execOut()),
            )
        )
    }

    fun register(def: NodeDefinition) {
        definitions[def.type] = def
    }

    fun definition(type: String): NodeDefinition? = definitions[type]

    fun all(): List<NodeDefinition> = definitions.values.toList()

    fun byCategory(category: NodeCategory): List<NodeDefinition> =
        definitions.values.filter { it.category == category }
}

// ---------------------------------------------------------------------------
// Interpreter
// ---------------------------------------------------------------------------

/** Host services the interpreter may call (implemented by the runtime). */
interface GraphHost {
    fun setVariable(name: String, value: Any?)
    fun getVariable(name: String): Any?
    fun addScore(points: Int)
    fun damageHealth(amount: Float): Boolean
    fun changeScene(sceneName: String)
    fun destroyObject(targetId: Int)
    fun spawnPrefab(prefab: String, x: Float, y: Float): Int
    fun moveSelf(dx: Float, dy: Float)
    fun applyImpulse(x: Float, y: Float)
    fun playSound(clip: String)
    fun emitSignal(name: String)
    fun selfId(): Int
    fun deltaTime(): Float
    fun random(min: Float, max: Float): Float
}

/**
 * Interprets a [ScriptGraph]. Execution starts at event nodes and follows
 * exec edges. Data edges are resolved lazily (pull model) with cycle guards
 * and an instruction budget.
 */
class GraphInterpreter(
    private val host: GraphHost,
    private val instructionBudget: Int = 50_000,
) {

    private var instructions = 0

    fun fireStart(graph: ScriptGraph) {
        for (node in graph.eventNodes().filter { it.type == "event_start" }) {
            executeFrom(graph, node)
        }
    }

    fun fireUpdate(graph: ScriptGraph, dt: Float) {
        for (node in graph.eventNodes().filter { it.type == "event_update" }) {
            // Expose delta on the node's output port by storing in graph vars.
            graph.variables["__delta"] = dt
            executeFrom(graph, node)
        }
    }

    fun fireCollision(graph: ScriptGraph, selfId: Int, otherId: Int) {
        graph.variables["__self"] = selfId
        graph.variables["__other"] = otherId
        for (node in graph.eventNodes().filter { it.type == "event_collision" }) {
            executeFrom(graph, node)
        }
    }

    fun fireSignal(graph: ScriptGraph, signalName: String) {
        for (node in graph.eventNodes().filter {
            it.type == "signal_on" && readString(graph, it, "name") == signalName
        }) {
            executeFrom(graph, node)
        }
    }

    private fun executeFrom(graph: ScriptGraph, start: GraphNode) {
        instructions = 0
        val execQueue = ArrayDeque<GraphNode>()
        execQueue.addLast(start)
        val visitedExec = HashSet<Pair<Int, String>>()

        while (execQueue.isNotEmpty()) {
            if (++instructions > instructionBudget) {
                Console.error(
                    "Visual script '${graph.name}' aborted: instruction budget " +
                        "($instructionBudget) exceeded",
                    "script",
                )
                return
            }
            val node = execQueue.removeLast()
            val result = evaluateDataNode(graph, node, mutableSetOf())
            // Follow exec output edges (port 'out' by convention, plus branches).
            for (edge in graph.outgoing(node.id)) {
                if (edge.fromPort == "out" || edge.fromPort == "then" ||
                    edge.fromPort == "loop" || edge.fromPort == "else" ||
                    edge.fromPort == "after" || edge.fromPort == "done" ||
                    edge.fromPort == "body"
                ) {
                    val key = edge.toNode to edge.fromPort
                    if (visitedExec.add(key)) {
                        val target = graph.nodes[edge.toNode] ?: continue
                        // Branch: only follow matching exec port.
                        if (node.type == "flow_branch") {
                            val cond = result as? Boolean ?: false
                            val takeTrue = edge.fromPort == "out"
                            if (takeTrue != cond) continue
                        }
                        execQueue.addLast(target)
                    }
                }
            }
            // Data-only nodes are pulled on demand; nothing else to do here.
        }
    }

    /** Recursively evaluates a node's output port. */
    private fun evaluateDataNode(
        graph: ScriptGraph,
        node: GraphNode,
        visiting: MutableSet<Int>,
    ): Any? {
        if (!visiting.add(node.id)) return null // data cycle guard
        if (++instructions > instructionBudget) return null

        fun input(name: String): Any? {
            val edge = graph.incoming(node.id).firstOrNull { it.toPort == name } ?: return node.properties[name]
            val src = graph.nodes[edge.fromNode] ?: return null
            return evaluateDataNode(graph, src, visiting)
        }

        val value: Any? = when (node.type) {
            "math_add" -> num(input("a")) + num(input("b"))
            "math_subtract" -> num(input("a")) - num(input("b"))
            "math_multiply" -> num(input("a")) * num(input("b"))
            "math_random" -> host.random(num(input("min")), num(input("max")))
            "logic_and" -> bool(input("a")) && bool(input("b"))
            "logic_or" -> bool(input("a")) || bool(input("b"))
            "logic_not" -> !bool(input("a"))
            "logic_compare" -> compare(numOrString(input("a")), input("op")?.toString() ?: "==", numOrString(input("b")))
            "var_get" -> host.getVariable(readString(graph, node, "name")) ?: graph.variables[readString(graph, node, "name")]
            "event_update" -> graph.variables["__delta"]
            "event_collision" -> graph.variables["__self"]
            else -> node.properties["value"]
        }

        // Side-effecting exec nodes evaluate their inputs when visited.
        when (node.type) {
            "var_set" -> {
                val name = readString(graph, node, "name")
                val raw = input("value")
                val v = when (raw) {
                    "true" -> true
                    "false" -> false
                    else -> raw
                }
                host.setVariable(name, v)
                graph.variables[name] = v ?: return null
            }
            "var_score_add" -> host.addScore(num(input("points")).toInt())
            "var_health_damage" -> host.damageHealth(num(input("amount")))
            "move_translate" -> host.moveSelf(num(input("x")), num(input("y")))
            "physics_impulse" -> host.applyImpulse(num(input("x")), num(input("y")))
            "audio_play" -> host.playSound(readString(graph, node, "clip"))
            "signal_emit" -> host.emitSignal(readString(graph, node, "name"))
            "scene_change" -> host.changeScene(readString(graph, node, "scene"))
            "object_destroy" -> host.destroyObject(num(input("target")).toInt())
            "object_spawn" -> host.spawnPrefab(readString(graph, node, "prefab"), num(input("x")), num(input("y")))
        }

        visiting.remove(node.id)
        return value
    }

    private fun readString(graph: ScriptGraph, node: GraphNode, port: String): String {
        val edge = graph.incoming(node.id).firstOrNull { it.toPort == port }
        if (edge != null) {
            val src = graph.nodes[edge.fromNode] ?: return node.properties[port]?.toString() ?: ""
            val v = evaluateDataNode(graph, src, mutableSetOf())
            return v?.toString() ?: ""
        }
        return node.properties[port]?.toString() ?: ""
    }

    private fun num(v: Any?): Float = when (v) {
        is Number -> v.toFloat()
        is String -> v.toFloatOrNull() ?: 0f
        else -> 0f
    }

    private fun bool(v: Any?): Boolean = when (v) {
        is Boolean -> v
        is Number -> v.toFloat() != 0f
        is String -> v == "true"
        else -> false
    }

    private fun numOrString(v: Any?): Any = v ?: ""

    private fun compare(a: Any, op: String, b: Any): Boolean {
        val an = (a as? Number)?.toFloat()
        val bn = (b as? Number)?.toFloat()
        return if (an != null && bn != null) {
            when (op) {
                "==" -> kotlin.math.abs(an - bn) < 1e-4f
                "!=" -> kotlin.math.abs(an - bn) >= 1e-4f
                ">" -> an > bn
                "<" -> an < bn
                ">=" -> an >= bn
                "<=" -> an <= bn
                else -> false
            }
        } else {
            when (op) {
                "==" -> a == b
                "!=" -> a != b
                else -> false
            }
        }
    }
}
