package com.go2d.engine.scene

import com.go2d.core.json.JsonValue
import com.go2d.core.json.add
import com.go2d.core.json.put
import com.go2d.core.json.putArray
import com.go2d.core.math.Color
import com.go2d.core.math.Vector2

/** Serializes/deserializes scenes and prefabs to `.go2d.scene` / `.go2d.prefab` JSON. */
object SceneSerializer {

    /** Reads a color stored as a 4-float array, falling back to legacy ARGB. */
    private fun readColor(obj: JsonValue.Obj, key: String): Color? {
        val arr = obj.arr(key) ?: return null
        if (arr.items.size < 4) return null
        val r = (arr.items[0] as? JsonValue.Num)?.value?.toFloat() ?: return null
        val g = (arr.items[1] as? JsonValue.Num)?.value?.toFloat() ?: return null
        val b = (arr.items[2] as? JsonValue.Num)?.value?.toFloat() ?: return null
        val a = (arr.items[3] as? JsonValue.Num)?.value?.toFloat() ?: return null
        return Color(r, g, b, a)
    }

    const val SCENE_FORMAT = "go2d.scene"
    const val PREFAB_FORMAT = "go2d.prefab"
    const val CURRENT_VERSION = 2

    fun serializeScene(scene: Scene): JsonValue.Obj = JsonValue.Obj().apply {
        put("format", SCENE_FORMAT)
        put("version", CURRENT_VERSION)
        put("name", scene.name)
        put("author", scene.author)
        put("description", scene.description)
        putArray("backgroundColor") {
            add(JsonValue.Num(scene.backgroundColor.r.toDouble())); add(JsonValue.Num(scene.backgroundColor.g.toDouble()))
            add(JsonValue.Num(scene.backgroundColor.b.toDouble())); add(JsonValue.Num(scene.backgroundColor.a.toDouble()))
        }
        put("timeScale", scene.timeScale)
        put("gravityX", scene.gravity.x); put("gravityY", scene.gravity.y)
        put("qualityProfile", scene.qualityProfile.id)
        put("mainCameraId", scene.mainCameraId)
        putArray("tags") { scene.tags.forEach { t -> add(JsonValue.Str(t)) } }
        put("physics", serializePhysics(scene))
        put("root", serializeNode(scene.root))
        put("scripts", serializeScripts(scene))
    }

    fun deserializeScene(obj: JsonValue.Obj): Scene {
        val scene = Scene(obj.str("name") ?: "Scene")
        scene.author = obj.str("author") ?: ""
        scene.description = obj.str("description") ?: ""
        readColor(obj, "backgroundColor")?.let { scene.backgroundColor = it }
            ?: obj.int("backgroundColor")?.let { scene.backgroundColor = Color.fromArgb(it) }
        scene.timeScale = obj.num("timeScale")?.toFloat() ?: 1f
        scene.gravity.set(obj.num("gravityX")?.toFloat() ?: 0f, obj.num("gravityY")?.toFloat() ?: -9.81f)
        scene.qualityProfile = qualityFrom(obj.str("qualityProfile") ?: "medium")
        scene.mainCameraId = obj.num("mainCameraId")?.toLong() ?: -1L
        obj.arr("tags")?.items?.forEach { scene.tags.add(it.asString() ?: return@forEach) }
        scene.physicsWorld.def.gravity.set(scene.gravity)
        obj.obj("physics")?.let { deserializePhysics(scene, it) }
        val rootObj = obj.obj("root") ?: JsonValue.Obj()
        // Pre-pass: collect camera follow-target paths keyed by node id.
        val followPaths = HashMap<Long, String>()
        collectFollowPaths(rootObj, followPaths)
        deserializeNode(scene, rootObj, scene.root, true)
        obj.obj("scripts")?.let { deserializeScripts(scene, it) }
        if (scene.mainCameraId >= 0) scene.mainCameraNode = scene.root.findById(scene.mainCameraId)
        for (node in scene.root.descendants()) {
            val path = followPaths[node.id] ?: continue
            val cam = node.getComponent<CameraComponent>(CameraComponent.TYPE) ?: continue
            cam.followTarget = scene.find(path)
        }
        return scene
    }

    private fun collectFollowPaths(o: JsonValue.Obj, out: HashMap<Long, String>) {
        val id = o.num("id")?.toLong() ?: -1L
        if (id >= 0) {
            for (c in (o.arr("components")?.items ?: emptyList())) {
                val co = c.asObject() ?: continue
                if (co.str("type") == CameraComponent.TYPE) {
                    co.str("followTarget")?.let { out[id] = it }
                }
            }
        }
        for (child in (o.arr("children")?.items ?: emptyList())) {
            val co = child.asObject() ?: continue
            collectFollowPaths(co, out)
        }
    }

    fun serializeNode(node: Node): JsonValue.Obj = JsonValue.Obj().apply {
        put("id", node.id)
        put("name", node.name)
        put("active", node.active)
        put("layer", node.layer)
        put("prefabSource", node.prefabSource ?: "")
        put("prefabInstance", node.prefabInstance)
        put("editorOnly", node.editorOnly)
        put("tags", node.tags.joinToString(","))
        putArray("components") {
            for (component in node.components.values) add(ComponentSerialization.serialize(component))
        }
        put("transform", serializeTransform(node))
        putArray("children") { for (child in node.children) add(serializeNode(child)) }
    }

    fun deserializeNode(scene: Scene, obj: JsonValue.Obj, target: Node? = null, isRoot: Boolean = false): Node {
        val node = target ?: Node(obj.num("id")?.toLong() ?: 0L, obj.str("name") ?: "Node")
        node.name = obj.str("name") ?: "Node"
        node.active = obj.bool("active") ?: true
        node.layer = obj.int("layer") ?: 0
        node.prefabSource = obj.str("prefabSource")?.takeIf { it.isNotEmpty() }
        node.prefabInstance = obj.bool("prefabInstance") ?: false
        node.editorOnly = obj.bool("editorOnly") ?: false
        node.tags.clear()
        (obj.str("tags") ?: "").split(',').map { it.trim() }.filter { it.isNotEmpty() }.forEach { node.tags.add(it) }
        obj.obj("transform")?.let { deserializeTransform(it, node) }
        node.components.clear()
        obj.arr("components")?.items?.forEach { item ->
            val co = item.asObject() ?: return@forEach
            val component = deserializeComponent(co)
            if (component != null) node.components[component.type] = component
        }
        if (!isRoot && target == null) {
            // attach handled by caller
        }
        if (target == null) {
            obj.arr("children")?.items?.forEach { childObj ->
                val co = childObj.asObject() ?: return@forEach
                val child = deserializeNode(scene, co, null, false)
                node.addChild(child)
                child.updateWorldTransform(true)
            }
        } else {
            obj.arr("children")?.items?.forEach { childObj ->
                val co = childObj.asObject() ?: return@forEach
                val child = deserializeNode(scene, co, null, false)
                node.addChild(child)
            }
        }
        return node
    }

    fun serializeTransform(node: Node): JsonValue.Obj = JsonValue.Obj().apply {
        put("x", node.transform.position.x); put("y", node.transform.position.y)
        put("rotationDeg", com.go2d.core.math.MathUtils.radToDeg(node.transform.rotation))
        put("scaleX", node.transform.scale.x); put("scaleY", node.transform.scale.y)
        put("pivotX", node.transform.pivot.x); put("pivotY", node.transform.pivot.y)
    }

    fun deserializeTransform(obj: JsonValue.Obj, node: Node) {
        node.transform.position.set(obj.num("x")?.toFloat() ?: 0f, obj.num("y")?.toFloat() ?: 0f)
        node.transform.rotation = com.go2d.core.math.MathUtils.degToRad(obj.num("rotationDeg")?.toFloat() ?: 0f)
        node.transform.scale.set(obj.num("scaleX")?.toFloat() ?: 1f, obj.num("scaleY")?.toFloat() ?: 1f)
        node.transform.pivot.set(obj.num("pivotX")?.toFloat() ?: 0f, obj.num("pivotY")?.toFloat() ?: 0f)
        node.updateWorldTransform(false)
    }

    private fun serializePhysics(scene: Scene): JsonValue.Obj = JsonValue.Obj().apply {
        put("gravityX", scene.physicsWorld.def.gravity.x)
        put("gravityY", scene.physicsWorld.def.gravity.y)
        put("iterations", scene.physicsWorld.def.velocityIterations)
        put("positionIterations", scene.physicsWorld.def.positionIterations)
        put("timeStep", scene.physicsWorld.def.timeStep)
        put("subStepping", scene.physicsWorld.def.subStepping)
        put("sleeping", scene.physicsWorld.def.allowSleep)
    }

    private fun deserializePhysics(scene: Scene, obj: JsonValue.Obj) {
        val def = scene.physicsWorld.def
        def.gravity.set(obj.num("gravityX")?.toFloat() ?: 0f, obj.num("gravityY")?.toFloat() ?: -9.81f)
        def.velocityIterations = obj.int("iterations") ?: 8
        def.positionIterations = obj.int("positionIterations") ?: 3
        def.timeStep = obj.num("timeStep")?.toFloat() ?: (1f / 60f)
        def.subStepping = obj.bool("subStepping") ?: false
        def.allowSleep = obj.bool("sleeping") ?: true
    }

    private fun serializeScripts(scene: Scene): JsonValue.Obj = JsonValue.Obj().apply {
        // Scripts are stored as separate graph assets; scene stores graph ids + variables.
        putArray("instances") {
            for (node in scene.root.descendants()) {
                val c = node.getComponent<ScriptComponent>(ScriptComponent.TYPE) ?: continue
                add(JsonValue.Obj().apply {
                    put("nodeId", node.id)
                    put("graphId", c.graphId)
                    put("autoStart", c.autoStart)
                    putArray("exposed") {
                        for ((k, v) in c.exposedVariables) {
                            add(JsonValue.Obj().apply {
                                put("name", k)
                                when (v) {
                                    is Number -> put("value", v.toDouble())
                                    is Boolean -> put("value", v)
                                    is String -> put("value", v)
                                    else -> put("value", JsonValue.Null)
                                }
                            })
                        }
                    }
                })
            }
        }
    }

    private fun deserializeScripts(scene: Scene, obj: JsonValue.Obj) {
        obj.arr("instances")?.items?.forEach { item ->
            val o = item.asObject() ?: return@forEach
            val nodeId = o.num("nodeId")?.toLong() ?: return@forEach
            val node = scene.root.findById(nodeId) ?: return@forEach
            val c = node.getComponent<ScriptComponent>(ScriptComponent.TYPE)
            if (c == null) {
                val nc = ScriptComponent(
                    o.str("graphId") ?: "",
                    o.str("graphId") ?: "",
                    o.bool("autoStart") ?: true
                )
                node.addComponent(nc)
            }
        }
    }

    private fun qualityFrom(id: String): com.go2d.engine.render.QualityProfile {
        com.go2d.engine.render.QualityProfile.byId(id).let { return it }
    }

    // -------------------------------------------------------------------------
    // Prefabs
    // -------------------------------------------------------------------------

    fun serializePrefab(root: Node): JsonValue.Obj = JsonValue.Obj().apply {
        put("format", PREFAB_FORMAT)
        put("version", CURRENT_VERSION)
        put("root", serializeNode(root))
    }

    fun deserializePrefab(obj: JsonValue.Obj, scene: Scene? = null): Node {
        val rootObj = obj.obj("root") ?: JsonValue.Obj()
        val root = deserializeNode(scene ?: Scene("prefab"), rootObj, null, true)
        root.prefabInstance = true
        return root
    }
}
