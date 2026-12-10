package com.go2d.engine.script

import com.go2d.core.json.JsonValue
import com.go2d.core.json.add
import com.go2d.core.json.put
import com.go2d.core.json.putArray

enum class PortType { EXECUTION, FLOAT, INT, BOOL, STRING, VECTOR2, COLOR, OBJECT, ANY }

class ScriptPort(
    var name: String,
    var type: PortType,
    var isOutput: Boolean = false,
    var defaultValue: Any? = null,
    var label: String = ""
)

enum class ParamType { FLOAT, INT, BOOL, STRING, VECTOR2, COLOR, OPTION, NODE_REF, ASSET_REF }

class ParamDef(
    var name: String,
    var type: ParamType,
    var default: Any? = null,
    var min: Float = Float.NEGATIVE_INFINITY,
    var max: Float = Float.POSITIVE_INFINITY,
    var options: List<String> = emptyList(),
    var label: String = ""
)

/** Static node definition (palette entry). */
class NodeDef(
    val id: String,
    val title: String,
    val category: String,
    val description: String = "",
    val inputs: List<ScriptPort> = emptyList(),
    val outputs: List<ScriptPort> = emptyList(),
    val params: List<ParamDef> = emptyList(),
    val eventName: String = "",
    val hasExecutionInput: Boolean = true,
    val hasExecutionOutput: Boolean = true,
    val builtIn: Boolean = true
) {
    fun input(name: String): ScriptPort? = inputs.firstOrNull { it.name == name }
    fun output(name: String): ScriptPort? = outputs.firstOrNull { it.name == name }
    fun param(name: String): ParamDef? = params.firstOrNull { it.name == name }

    fun serialize(): JsonValue.Obj = JsonValue.Obj().apply {
        put("id", id); put("title", title); put("category", category); put("description", description)
        put("eventName", eventName)
        put("hasExecutionInput", hasExecutionInput); put("hasExecutionOutput", hasExecutionOutput)
        put("builtIn", builtIn)
        putArray("inputs") { for (p in inputs) add(serializePort(p)) }
        putArray("outputs") { for (p in outputs) add(serializePort(p)) }
        putArray("params") {
            for (p in params) {
                add(JsonValue.Obj().apply {
                    put("name", p.name); put("type", p.type.name)
                    put("label", p.label)
                    val defVal = p.default
                    when (defVal) {
                        is Number -> put("default", defVal.toDouble())
                        is Boolean -> put("default", defVal)
                        is String -> put("default", defVal)
                        null -> put("default", JsonValue.Null)
                        else -> put("default", defVal.toString())
                    }
                    put("min", p.min); put("max", p.max)
                    putArray("options") { for (o in p.options) add(o) }
                })
            }
        }
    }

    private fun serializePort(p: ScriptPort): JsonValue.Obj = JsonValue.Obj().apply {
        put("name", p.name); put("type", p.type.name); put("isOutput", p.isOutput); put("label", p.label)
        val dv = p.defaultValue
        when (dv) {
            is Number -> put("defaultValue", dv.toDouble())
            is Boolean -> put("defaultValue", dv)
            is String -> put("defaultValue", dv)
            null -> put("defaultValue", JsonValue.Null)
            else -> put("defaultValue", dv.toString())
        }
    }
}

class NodeInstance(
    var id: String,
    var defId: String,
    var x: Float = 0f,
    var y: Float = 0f
) {
    var params: LinkedHashMap<String, Any?> = LinkedHashMap()
    var inputValues: LinkedHashMap<String, Any?> = LinkedHashMap()
    var enabled: Boolean = true
    var comment: String = ""

    fun setParam(name: String, value: Any?) { params[name] = value }
    fun param(name: String): Any? = params[name]
    fun setInput(name: String, value: Any?) { inputValues[name] = value }
    fun input(name: String): Any? = inputValues[name]

    fun serialize(): JsonValue.Obj = JsonValue.Obj().apply {
        put("id", id); put("defId", defId); put("x", x); put("y", y)
        put("enabled", enabled); put("comment", comment)
        putArray("params") {
            for ((k, v) in params) {
                add(JsonValue.Obj().apply {
                    put("name", k)
                    when (v) {
                        is Number -> put("value", v.toDouble())
                        is Boolean -> put("value", v)
                        is String -> put("value", v)
                        else -> put("value", v?.toString() ?: "")
                    }
                })
            }
        }
        putArray("inputValues") {
            for ((k, v) in inputValues) {
                add(JsonValue.Obj().apply {
                    put("name", k)
                    when (v) {
                        is Number -> put("value", v.toDouble())
                        is Boolean -> put("value", v)
                        is String -> put("value", v)
                        else -> put("value", v?.toString() ?: "")
                    }
                })
            }
        }
    }
}

class Wire(
    var id: String,
    var fromNode: String,
    var fromPort: String,
    var toNode: String,
    var toPort: String
) {
    var isExecution: Boolean = false

    fun serialize(): JsonValue.Obj = JsonValue.Obj().apply {
        put("id", id); put("fromNode", fromNode); put("fromPort", fromPort)
        put("toNode", toNode); put("toPort", toPort); put("isExecution", isExecution)
    }
}

class VariableDef(
    var name: String,
    var type: PortType = PortType.FLOAT,
    var defaultValue: Any? = null,
    var scope: VariableScope = VariableScope.GRAPH
) {
    enum class VariableScope { GRAPH, LOCAL, GLOBAL }
}

/** A visual scripting graph (asset `.go2d.script`). */
class NodeGraph(
    var id: String,
    var name: String = "Script"
) {
    val nodes = ArrayList<NodeInstance>()
    val wires = ArrayList<Wire>()
    val variables = ArrayList<VariableDef>()
    var description: String = ""
    var version: Int = 1
    var author: String = ""
    var category: String = "Custom"
    var thumbnailColor: Int = 0xFF4FC3F7.toInt()
    var sandboxed: Boolean = true

    fun addNode(node: NodeInstance): NodeGraph { nodes.add(node); return this }
    fun removeNode(nodeId: String) {
        nodes.removeAll { it.id == nodeId }
        wires.removeAll { it.fromNode == nodeId || it.toNode == nodeId }
    }
    fun addWire(wire: Wire): NodeGraph { wires.add(wire); return this }
    fun removeWire(wireId: String) { wires.removeAll { it.id == wireId } }
    fun node(id: String): NodeInstance? = nodes.firstOrNull { it.id == id }
    fun wire(id: String): Wire? = wires.firstOrNull { it.id == id }

    fun wiresFrom(nodeId: String, port: String? = null): List<Wire> =
        wires.filter { it.fromNode == nodeId && (port == null || it.fromPort == port) }

    fun wiresTo(nodeId: String, port: String? = null): List<Wire> =
        wires.filter { it.toNode == nodeId && (port == null || it.toPort == port) }

    fun executionTargets(nodeId: String): List<Pair<Wire, NodeInstance>> =
        wiresFrom(nodeId).filter { it.isExecution }.mapNotNull { w -> node(w.toNode)?.let { w to it } }

    fun valueSources(portName: String, nodeId: String): List<Pair<Wire, NodeInstance>> =
        wiresTo(nodeId, portName).mapNotNull { w -> node(w.fromNode)?.let { w to it } }

    fun copy(): NodeGraph = NodeGraph(id, name).also {
        it.description = description; it.version = version; it.author = author
        it.category = category; it.thumbnailColor = thumbnailColor; it.sandboxed = sandboxed
        nodes.forEach { n ->
            val copy = NodeInstance(n.id, n.defId, n.x, n.y)
            copy.params.putAll(n.params)
            copy.inputValues.putAll(n.inputValues)
            copy.enabled = n.enabled; copy.comment = n.comment
            it.addNode(copy)
        }
        wires.forEach { w -> it.addWire(Wire(w.id, w.fromNode, w.fromPort, w.toNode, w.toPort).also { it.isExecution = w.isExecution }) }
        variables.forEach { v -> it.variables.add(VariableDef(v.name, v.type, v.defaultValue, v.scope)) }
    }

    fun serialize(): JsonValue.Obj = JsonValue.Obj().apply {
        put("id", id); put("name", name); put("description", description)
        put("version", version); put("author", author); put("category", category)
        put("thumbnailColor", thumbnailColor); put("sandboxed", sandboxed)
        putArray("nodes") { for (n in nodes) add(n.serialize()) }
        putArray("wires") { for (w in wires) add(w.serialize()) }
        putArray("variables") {
            for (v in variables) {
                add(JsonValue.Obj().apply {
                    put("name", v.name); put("type", v.type.name)
                    put("scope", v.scope.name)
                    val dv = v.defaultValue
                    when (dv) {
                        is Number -> put("defaultValue", dv.toDouble())
                        is Boolean -> put("defaultValue", dv)
                        is String -> put("defaultValue", dv)
                        else -> put("defaultValue", JsonValue.Null)
                    }
                })
            }
        }
    }

    companion object {
        fun deserialize(obj: JsonValue.Obj): NodeGraph {
            val g = NodeGraph(obj.str("id") ?: "script", obj.str("name") ?: "Script")
            g.description = obj.str("description") ?: ""
            g.version = obj.int("version") ?: 1
            g.author = obj.str("author") ?: ""
            g.category = obj.str("category") ?: "Custom"
            g.thumbnailColor = obj.int("thumbnailColor") ?: 0xFF4FC3F7.toInt()
            g.sandboxed = obj.bool("sandboxed") ?: true
            obj.arr("nodes")?.items?.forEach { item ->
                val o = item.asObject() ?: return@forEach
                val n = NodeInstance(o.str("id") ?: return@forEach, o.str("defId") ?: return@forEach,
                    o.num("x")?.toFloat() ?: 0f, o.num("y")?.toFloat() ?: 0f)
                n.enabled = o.bool("enabled") ?: true
                n.comment = o.str("comment") ?: ""
                o.arr("params")?.items?.forEach { p ->
                    val po = p.asObject() ?: return@forEach
                    n.params[po.str("name") ?: return@forEach] = parseValue(po.get("value"))
                }
                o.arr("inputValues")?.items?.forEach { p ->
                    val po = p.asObject() ?: return@forEach
                    n.inputValues[po.str("name") ?: return@forEach] = parseValue(po.get("value"))
                }
                g.addNode(n)
            }
            obj.arr("wires")?.items?.forEach { item ->
                val o = item.asObject() ?: return@forEach
                val w = Wire(
                    o.str("id") ?: return@forEach,
                    o.str("fromNode") ?: return@forEach,
                    o.str("fromPort") ?: return@forEach,
                    o.str("toNode") ?: return@forEach,
                    o.str("toPort") ?: return@forEach
                )
                w.isExecution = o.bool("isExecution") ?: false
                g.addWire(w)
            }
            obj.arr("variables")?.items?.forEach { item ->
                val o = item.asObject() ?: return@forEach
                g.variables.add(
                    VariableDef(
                        o.str("name") ?: return@forEach,
                        PortType.valueOf(o.str("type") ?: "FLOAT"),
                        parseValue(o.get("defaultValue")),
                        VariableDef.VariableScope.valueOf(o.str("scope") ?: "GRAPH")
                    )
                )
            }
            return g
        }

        private fun parseValue(v: JsonValue?): Any? = when (v) {
            null -> null
            is JsonValue.Num -> v.value
            is JsonValue.Bool -> v.value
            is JsonValue.Str -> v.value
            else -> null
        }
    }
}

class ValidationResult {
    val errors = ArrayList<String>()
    val warnings = ArrayList<String>()
    val isValid: Boolean get() = errors.isEmpty()

    fun error(message: String) { errors.add(message) }
    fun warn(message: String) { warnings.add(message) }

    override fun toString(): String =
        "Validation(${if (isValid) "OK" else "FAILED"}: ${errors.size} errors, ${warnings.size} warnings)"
}

/**
 * Validates a graph against the built-in node library. Imported scripts are
 * only executed after passing this check; arbitrary code is never evaluated.
 */
object ScriptValidator {
    const val MAX_NODES = 4096
    const val MAX_WIRES = 8192
    const val MAX_EXECUTION_DEPTH = 256
    const val MAX_LOOP_ITERATIONS = 10000
    const val MAX_SCRIPT_BYTES = 4 * 1024 * 1024

    fun validate(graph: NodeGraph, library: Map<String, NodeDef>): ValidationResult {
        val result = ValidationResult()
        if (graph.nodes.size > MAX_NODES) result.error("Too many nodes (${graph.nodes.size} > $MAX_NODES)")
        if (graph.wires.size > MAX_WIRES) result.error("Too many wires (${graph.wires.size} > $MAX_WIRES)")

        val nodeIds = HashSet<String>()
        for (node in graph.nodes) {
            if (!nodeIds.add(node.id)) result.error("Duplicate node id '${node.id}'")
            val def = library[node.defId]
            if (def == null) {
                result.error("Unknown node type '${node.defId}' on node '${node.id}'")
                continue
            }
            for ((name, value) in node.params) {
                if (def.param(name) == null) result.error("Node '${node.id}' has unknown param '$name'")
            }
            for (wire in graph.wiresTo(node.id)) {
                val targetPort = def.input(wire.toPort)
                if (targetPort == null) result.error("Node '${node.id}' has no input port '${wire.toPort}'")
            }
            for (wire in graph.wiresFrom(node.id)) {
                val sourcePort = def.output(wire.fromPort)
                if (sourcePort == null) result.error("Node '${node.id}' has no output port '${wire.fromPort}'")
            }
        }
        for (wire in graph.wires) {
            if (graph.node(wire.fromNode) == null) result.error("Wire '${wire.id}' references missing node '${wire.fromNode}'")
            if (graph.node(wire.toNode) == null) result.error("Wire '${wire.id}' references missing node '${wire.toNode}'")
            if (wire.fromNode == wire.toNode) result.warn("Self-referencing wire '${wire.id}'")
        }
        for (v in graph.variables) {
            if (v.name.isBlank()) result.error("Variable with blank name")
            if (!v.name.matches(Regex("[A-Za-z_][A-Za-z0-9_]*"))) result.error("Invalid variable name '${v.name}'")
        }
        val execCycle = findExecutionCycle(graph, library)
        if (execCycle != null) result.error("Execution cycle detected: ${execCycle.joinToString(" -> ")}")
        if (graph.nodes.isEmpty()) result.warn("Graph has no nodes")
        return result
    }

    /** Detects cycles in the execution wire graph (data cycles are allowed). */
    fun findExecutionCycle(graph: NodeGraph, library: Map<String, NodeDef>): List<String>? {
        val adjacency = HashMap<String, MutableList<String>>()
        for (wire in graph.wires) {
            if (!wire.isExecution) continue
            adjacency.getOrPut(wire.fromNode) { ArrayList() }.add(wire.toNode)
        }
        val state = HashMap<String, Int>() // 0=unvisited, 1=visiting, 2=done
        val stack = ArrayList<String>()
        fun dfs(node: String): List<String>? {
            state[node] = 1
            stack.add(node)
            for (next in adjacency[node] ?: emptyList()) {
                when (state[next] ?: 0) {
                    0 -> {
                        val cycle = dfs(next)
                        if (cycle != null) return cycle
                    }
                    1 -> {
                        val idx = stack.indexOf(next)
                        return stack.subList(idx, stack.size) + next
                    }
                }
            }
            stack.removeAt(stack.size - 1)
            state[node] = 2
            return null
        }
        for (node in graph.nodes) {
            if ((state[node.id] ?: 0) == 0) {
                val cycle = dfs(node.id)
                if (cycle != null) return cycle
            }
        }
        return null
    }

    /** Verifies an imported script payload size and hashes. */
    fun validateImport(bytes: ByteArray, expectedHash: String?): ValidationResult {
        val result = ValidationResult()
        if (bytes.size > MAX_SCRIPT_BYTES) result.error("Script payload too large (${bytes.size} > $MAX_SCRIPT_BYTES)")
        if (expectedHash != null) {
            val actual = java.security.MessageDigest.getInstance("SHA-256")
                .digest(bytes).joinToString("") { "%02x".format(it) }
            if (!actual.equals(expectedHash, ignoreCase = true)) result.error("Script hash mismatch")
        }
        return result
    }
}
