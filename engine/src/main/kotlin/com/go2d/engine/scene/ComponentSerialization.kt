package com.go2d.engine.scene

import com.go2d.core.json.JsonValue
import com.go2d.core.json.add
import com.go2d.core.json.put
import com.go2d.core.json.putArray
import com.go2d.core.math.Color
import com.go2d.core.math.MathUtils
import com.go2d.core.math.Vector2
import com.go2d.engine.animation.AnimationClip
import com.go2d.engine.animation.SpriteSheet
import com.go2d.engine.animation.SpriteSheetAnimation
import com.go2d.engine.physics.BodyType
import com.go2d.engine.physics.FixtureDef
import com.go2d.engine.physics.Shape
import com.go2d.engine.render.BlendMode
import com.go2d.engine.render.Light2D
import com.go2d.engine.render.ParticleEmitterConfig

/**
 * Component <-> JSON serialization. Kept separate from the component classes so
 * the scene format can evolve without touching gameplay code.
 */
object ComponentSerialization {

    fun serialize(component: Component): JsonValue.Obj {
        val obj = component.serialize()
        when (component) {
            is SpriteComponent -> { /* already serialized by the component */ }
            is CameraComponent -> {
                obj.put("x", component.camera.position.x)
                obj.put("y", component.camera.position.y)
                obj.put("zoom", component.camera.zoom)
                obj.put("rotationDeg", MathUtils.radToDeg(component.camera.rotation))
                obj.put("viewportWidth", component.camera.viewportWidth)
                obj.put("viewportHeight", component.camera.viewportHeight)
                obj.put("priority", component.priority)
                obj.put("viewportMode", component.viewportMode.name)
                obj.put("clearColor", component.clearColor.toArgb())
                obj.put("useClearColor", component.useClearColor)
                obj.put("postPipelineId", component.postPipelineId)
                component.followTarget?.let { obj.put("followTarget", it.path) }
                component.camera.bounds?.let {
                    obj.putArray("bounds") { add(it.x.toDouble()); add(it.y.toDouble()); add(it.width.toDouble()); add(it.height.toDouble()) }
                }
            }
            is LightComponent -> {
                obj.put("light", component.light.serialize())
                obj.put("followNode", component.followNode)
                obj.put("offsetX", component.offset.x)
                obj.put("offsetY", component.offset.y)
            }
            is OccluderComponent -> {
                obj.put("enabled", component.enabled)
                obj.put("castShadows", component.castShadows)
                obj.put("twoSided", component.twoSided)
                obj.putArray("points") {
                    for (p in component.points) {
                        add(JsonValue.Obj().apply { put("x", p.x); put("y", p.y) })
                    }
                }
            }
            is ParticleComponent -> {
                obj.put("autoplay", component.autoplay)
                obj.put("followNode", component.followNode)
                obj.put("offsetX", component.offset.x)
                obj.put("offsetY", component.offset.y)
                obj.put("config", serializeParticleConfig(component.config))
            }
            is AnimationComponent -> {
                obj.put("defaultClip", component.defaultClip)
                obj.put("playOnStart", component.playOnStart)
                obj.put("speed", component.speed)
                obj.put("syncSpriteComponent", component.syncSpriteComponent)
                obj.putArray("clips") { for (clip in component.clips.values) add(clip.serialize()) }
                component.spriteSheet?.let { obj.put("spriteSheet", serializeSpriteSheet(it)) }
            }
            is PhysicsBodyComponent -> {
                obj.put("bodyType", component.bodyDef.type.name)
                obj.put("gravityScale", component.bodyDef.gravityScale)
                obj.put("fixedRotation", component.bodyDef.fixedRotation)
                obj.put("bullet", component.bodyDef.bullet)
                obj.put("linearDamping", component.bodyDef.linearDamping)
                obj.put("angularDamping", component.bodyDef.angularDamping)
                obj.put("syncMode", component.syncMode.name)
                obj.put("offsetX", component.positionOffset.x)
                obj.put("offsetY", component.positionOffset.y)
                obj.put("autoCreate", component.autoCreate)
                obj.putArray("fixtures") {
                    for (fd in component.fixtureDefs) add(serializeFixture(fd))
                }
            }
            is ScriptComponent -> {
                obj.put("graphId", component.graphId)
                obj.put("graphName", component.graphName)
                obj.put("autoStart", component.autoStart)
                obj.putArray("exposedVariables") {
                    for ((k, v) in component.exposedVariables) {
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
            }
            is TileMapComponent -> {
                obj.put("layer", component.layer)
                obj.put("visible", component.visible)
                obj.put("tileMap", component.tileMap.serialize())
            }
            is AudioSourceComponent -> {
                obj.put("soundId", component.soundId)
                obj.put("bus", component.bus)
                obj.put("autoplay", component.autoplay)
                obj.put("loop", component.loop)
                obj.put("volume", component.volume)
                obj.put("pitch", component.pitch)
                obj.put("pan", component.pan)
                obj.put("spatial", component.spatial)
                obj.put("minDistance", component.minDistance)
                obj.put("maxDistance", component.maxDistance)
            }
            is AudioListenerComponent -> {
                obj.put("active", component.active)
                obj.put("bus", component.bus)
            }
            is LabelComponent -> {
                obj.put("text", component.text)
                obj.put("fontId", component.fontId)
                obj.put("size", component.size)
                obj.put("color", component.color.toArgb())
                obj.put("align", component.align.name)
                obj.put("outlineColor", component.outlineColor.toArgb())
                obj.put("outlineWidth", component.outlineWidth)
                obj.put("shadowColor", component.shadowColor.toArgb())
                obj.put("shadowOffsetX", component.shadowOffset.x)
                obj.put("shadowOffsetY", component.shadowOffset.y)
                obj.put("lineSpacing", component.lineSpacing)
                obj.put("maxWidth", component.maxWidth)
            }
            is ShapeComponent -> {
                obj.put("kind", component.kind.name)
                obj.put("width", component.width)
                obj.put("height", component.height)
                obj.put("radius", component.radius)
                obj.put("color", component.color.toArgb())
                obj.put("filled", component.filled)
                obj.put("thickness", component.thickness)
                obj.put("rotationDeg", component.rotationDeg)
            }
        }
        return obj
    }

    fun serializeParticleConfig(config: ParticleEmitterConfig): JsonValue.Obj = JsonValue.Obj().apply {
        put("id", config.id); put("name", config.name)
        put("textureId", config.textureId); put("atlasRegion", config.atlasRegion)
        put("lifetime", config.lifetime); put("lifetimeVariance", config.lifetimeVariance)
        put("speed", config.speed); put("speedVariance", config.speedVariance)
        put("directionDeg", config.directionDeg); put("spreadDeg", config.spreadDeg)
        put("accelerationX", config.acceleration.x); put("accelerationY", config.acceleration.y)
        put("gravityX", config.gravity.x); put("gravityY", config.gravity.y)
        put("drag", config.drag)
        put("startSize", config.startSize); put("endSize", config.endSize); put("sizeVariance", config.sizeVariance)
        put("startRotationDeg", config.startRotationDeg); put("endRotationDeg", config.endRotationDeg)
        put("angularVelocityDeg", config.angularVelocityDeg)
        put("startColor", config.startColor.toArgb()); put("endColor", config.endColor.toArgb())
        put("emissionRate", config.emissionRate); put("maxParticles", config.maxParticles)
        put("emissionShape", config.emissionShape.name)
        put("emissionRadius", config.emissionRadius)
        put("emissionBoxX", config.emissionBox.x); put("emissionBoxY", config.emissionBox.y)
        put("blendMode", config.blendMode.name)
        put("layer", config.layer); put("order", config.order)
        put("localSpace", config.localSpace); put("stretchWithVelocity", config.stretchWithVelocity)
        put("oneShot", config.oneShot); put("loops", config.loops); put("duration", config.duration)
        put("collisionEnabled", config.collisionEnabled); put("collisionBounce", config.collisionBounce)
        put("collisionKill", config.collisionKill)
        put("seed", config.seed)
        put("gravityScale", config.gravityScale)
        putArray("alphaCurve") {
            for (i in config.alphaOverLife.times.indices) {
                add(JsonValue.Obj().apply {
                    put("time", config.alphaOverLife.times[i]); put("value", config.alphaOverLife.values[i])
                })
            }
        }
        config.sizeOverLife?.let { curve ->
            putArray("sizeCurve") {
                for (i in curve.times.indices) {
                    add(JsonValue.Obj().apply { put("time", curve.times[i]); put("value", curve.values[i]) })
                }
            }
        }
    }

    fun deserializeParticleConfig(obj: JsonValue.Obj): ParticleEmitterConfig {
        val c = ParticleEmitterConfig(obj.str("id") ?: "emitter", obj.str("name") ?: "Emitter")
        c.textureId = obj.str("textureId") ?: ""
        c.atlasRegion = obj.str("atlasRegion") ?: ""
        c.lifetime = obj.num("lifetime")?.toFloat() ?: 1f
        c.lifetimeVariance = obj.num("lifetimeVariance")?.toFloat() ?: 0.2f
        c.speed = obj.num("speed")?.toFloat() ?: 60f
        c.speedVariance = obj.num("speedVariance")?.toFloat() ?: 0.25f
        c.directionDeg = obj.num("directionDeg")?.toFloat() ?: -90f
        c.spreadDeg = obj.num("spreadDeg")?.toFloat() ?: 30f
        c.acceleration.set(obj.num("accelerationX")?.toFloat() ?: 0f, obj.num("accelerationY")?.toFloat() ?: 0f)
        c.gravity.set(obj.num("gravityX")?.toFloat() ?: 0f, obj.num("gravityY")?.toFloat() ?: 98f)
        c.drag = obj.num("drag")?.toFloat() ?: 0f
        c.startSize = obj.num("startSize")?.toFloat() ?: 12f
        c.endSize = obj.num("endSize")?.toFloat() ?: 4f
        c.sizeVariance = obj.num("sizeVariance")?.toFloat() ?: 0.2f
        c.startRotationDeg = obj.num("startRotationDeg")?.toFloat() ?: 0f
        c.endRotationDeg = obj.num("endRotationDeg")?.toFloat() ?: 0f
        c.angularVelocityDeg = obj.num("angularVelocityDeg")?.toFloat() ?: 0f
        obj.int("startColor")?.let { c.startColor = Color.fromArgb(it) }
        obj.int("endColor")?.let { c.endColor = Color.fromArgb(it) }
        c.emissionRate = obj.num("emissionRate")?.toFloat() ?: 40f
        c.maxParticles = obj.int("maxParticles") ?: 128
        c.emissionShape = com.go2d.engine.render.EmissionShape.valueOf(obj.str("emissionShape") ?: "POINT")
        c.emissionRadius = obj.num("emissionRadius")?.toFloat() ?: 8f
        c.emissionBox.set(obj.num("emissionBoxX")?.toFloat() ?: 16f, obj.num("emissionBoxY")?.toFloat() ?: 16f)
        c.blendMode = BlendMode.fromName(obj.str("blendMode") ?: "ADDITIVE")
        c.layer = obj.int("layer") ?: 0
        c.order = obj.int("order") ?: 0
        c.localSpace = obj.bool("localSpace") ?: false
        c.stretchWithVelocity = obj.bool("stretchWithVelocity") ?: false
        c.oneShot = obj.bool("oneShot") ?: false
        c.loops = obj.int("loops") ?: -1
        c.duration = obj.num("duration")?.toFloat() ?: 1f
        c.collisionEnabled = obj.bool("collisionEnabled") ?: false
        c.collisionBounce = obj.num("collisionBounce")?.toFloat() ?: 0.3f
        c.collisionKill = obj.bool("collisionKill") ?: false
        c.seed = obj.num("seed")?.toLong() ?: 0xC0FFEE
        c.gravityScale = obj.num("gravityScale")?.toFloat() ?: 1f
        obj.arr("alphaCurve")?.items?.forEach { item ->
            val o = item.asObject() ?: return@forEach
            c.alphaOverLife.add(o.num("time")?.toFloat() ?: 0f, o.num("value")?.toFloat() ?: 1f)
        }
        obj.arr("sizeCurve")?.let { arr ->
            val curve = com.go2d.engine.render.ParticleCurve()
            arr.items.forEach { item ->
                val o = item.asObject() ?: return@forEach
                curve.add(o.num("time")?.toFloat() ?: 0f, o.num("value")?.toFloat() ?: 1f)
            }
            c.sizeOverLife = curve
        }
        return c
    }

    fun serializeSpriteSheet(sheet: SpriteSheet): JsonValue.Obj = JsonValue.Obj().apply {
        put("textureId", sheet.textureId)
        put("columns", sheet.columns); put("rows", sheet.rows)
        put("frameWidth", sheet.frameWidth); put("frameHeight", sheet.frameHeight)
        put("name", sheet.name)
        putArray("animations") {
            for (a in sheet.animations.values) {
                add(JsonValue.Obj().apply {
                    put("name", a.name); put("startFrame", a.startFrame)
                    put("endFrame", a.endFrame); put("fps", a.fps); put("loop", a.loop)
                })
            }
        }
    }

    fun deserializeSpriteSheet(obj: JsonValue.Obj): SpriteSheet {
        val sheet = SpriteSheet(
            obj.str("textureId") ?: "",
            obj.int("columns") ?: 1,
            obj.int("rows") ?: 1,
            obj.int("frameWidth") ?: 32,
            obj.int("frameHeight") ?: 32,
            obj.str("name") ?: "SpriteSheet"
        )
        obj.arr("animations")?.items?.forEach { item ->
            val o = item.asObject() ?: return@forEach
            sheet.addAnimation(
                SpriteSheetAnimation(
                    o.str("name") ?: return@forEach,
                    o.int("startFrame") ?: 0,
                    o.int("endFrame") ?: 0,
                    o.num("fps")?.toFloat() ?: 12f,
                    o.bool("loop") ?: true
                )
            )
        }
        return sheet
    }

    fun serializeFixture(fd: FixtureDef): JsonValue.Obj = JsonValue.Obj().apply {
        put("density", fd.density); put("friction", fd.friction); put("restitution", fd.restitution)
        put("isSensor", fd.isSensor)
        put("categoryBits", fd.categoryBits); put("maskBits", fd.maskBits); put("groupIndex", fd.groupIndex)
        put("shape", serializeShape(fd.shape))
    }

    fun serializeShape(shape: Shape): JsonValue.Obj = JsonValue.Obj().apply {
        put("type", shape.type.name)
        put("radius", shape.radius)
        putArray("vertices") {
            for (v in shape.vertices) add(JsonValue.Obj().apply { put("x", v.x); put("y", v.y) })
        }
    }

    fun deserializeFixture(obj: JsonValue.Obj): FixtureDef {
        val fd = FixtureDef()
        fd.density = obj.num("density")?.toFloat() ?: 1f
        fd.friction = obj.num("friction")?.toFloat() ?: 0.4f
        fd.restitution = obj.num("restitution")?.toFloat() ?: 0.1f
        fd.isSensor = obj.bool("isSensor") ?: false
        fd.categoryBits = obj.int("categoryBits") ?: 1
        fd.maskBits = obj.int("maskBits") ?: 0xFFFF
        fd.groupIndex = obj.int("groupIndex") ?: 0
        val shapeObj = obj.obj("shape")
        if (shapeObj != null) {
            fd.shape = when (shapeObj.str("type") ?: "CIRCLE") {
                "POLYGON" -> {
                    val verts = ArrayList<Vector2>()
                    shapeObj.arr("vertices")?.items?.forEach { v ->
                        val vo = v.asObject() ?: return@forEach
                        verts.add(Vector2(vo.num("x")?.toFloat() ?: 0f, vo.num("y")?.toFloat() ?: 0f))
                    }
                    Shape.polygon(verts.toTypedArray())
                }
                else -> Shape.circle(shapeObj.num("radius")?.toFloat() ?: 0.5f)
            }
        }
        return fd
    }
}

/** Deserializes any component by its "type" discriminator. */
fun deserializeComponent(obj: JsonValue.Obj): Component? {
    val type = obj.str("type") ?: return null
    return when (type) {
        SpriteComponent.TYPE -> SpriteComponent.deserialize(obj)
        CameraComponent.TYPE -> CameraComponent().also { c ->
            c.camera.position.set(obj.num("x")?.toFloat() ?: 0f, obj.num("y")?.toFloat() ?: 0f)
            c.camera.zoom = obj.num("zoom")?.toFloat() ?: 1f
            c.camera.rotation = MathUtils.degToRad(obj.num("rotationDeg")?.toFloat() ?: 0f)
            c.camera.setViewport(obj.num("viewportWidth")?.toFloat() ?: 1280f, obj.num("viewportHeight")?.toFloat() ?: 720f)
            c.priority = obj.int("priority") ?: 0
            c.viewportMode = com.go2d.engine.render.ViewportMode.valueOf(obj.str("viewportMode") ?: "FIT")
            obj.int("clearColor")?.let { c.clearColor = Color.fromArgb(it) }
            c.useClearColor = obj.bool("useClearColor") ?: true
            c.postPipelineId = obj.str("postPipelineId") ?: "default"
            obj.arr("bounds")?.let { arr ->
                if (arr.items.size >= 4) {
                    c.camera.bounds = com.go2d.core.math.Rect(
                        arr.items[0].asFloat() ?: 0f, arr.items[1].asFloat() ?: 0f,
                        arr.items[2].asFloat() ?: 0f, arr.items[3].asFloat() ?: 0f
                    )
                }
            }
            obj.str("followTarget")?.let { c.followTarget = null /* resolved by SceneSerializer */ }
        }
        LightComponent.TYPE -> LightComponent().also { c ->
            c.light = Light2D.deserialize(obj.obj("light") ?: JsonValue.Obj())
            c.followNode = obj.bool("followNode") ?: true
            c.offset.set(obj.num("offsetX")?.toFloat() ?: 0f, obj.num("offsetY")?.toFloat() ?: 0f)
        }
        OccluderComponent.TYPE -> OccluderComponent().also { c ->
            c.enabled = obj.bool("enabled") ?: true
            c.castShadows = obj.bool("castShadows") ?: true
            c.twoSided = obj.bool("twoSided") ?: true
            obj.arr("points")?.items?.forEach { p ->
                val po = p.asObject() ?: return@forEach
                c.addPoint(po.num("x")?.toFloat() ?: 0f, po.num("y")?.toFloat() ?: 0f)
            }
        }
        ParticleComponent.TYPE -> ParticleComponent().also { c ->
            c.autoplay = obj.bool("autoplay") ?: true
            c.followNode = obj.bool("followNode") ?: true
            c.offset.set(obj.num("offsetX")?.toFloat() ?: 0f, obj.num("offsetY")?.toFloat() ?: 0f)
            obj.obj("config")?.let { c.config = ComponentSerialization.deserializeParticleConfig(it) }
        }
        AnimationComponent.TYPE -> AnimationComponent().also { c ->
            c.defaultClip = obj.str("defaultClip") ?: ""
            c.playOnStart = obj.bool("playOnStart") ?: true
            c.speed = obj.num("speed")?.toFloat() ?: 1f
            c.syncSpriteComponent = obj.bool("syncSpriteComponent") ?: true
            obj.arr("clips")?.items?.forEach { item ->
                val o = item.asObject() ?: return@forEach
                AnimationClip.deserialize(o)?.let { c.clips[it.name] = it }
            }
            obj.obj("spriteSheet")?.let { c.spriteSheet = ComponentSerialization.deserializeSpriteSheet(it) }
        }
        PhysicsBodyComponent.TYPE -> PhysicsBodyComponent().also { c ->
            c.bodyDef.type = BodyType.valueOf(obj.str("bodyType") ?: "DYNAMIC")
            c.bodyDef.gravityScale = obj.num("gravityScale")?.toFloat() ?: 1f
            c.bodyDef.fixedRotation = obj.bool("fixedRotation") ?: false
            c.bodyDef.bullet = obj.bool("bullet") ?: false
            c.bodyDef.linearDamping = obj.num("linearDamping")?.toFloat() ?: 0f
            c.bodyDef.angularDamping = obj.num("angularDamping")?.toFloat() ?: 0f
            c.syncMode = PhysicsBodyComponent.SyncMode.valueOf(obj.str("syncMode") ?: "DYNAMIC")
            c.positionOffset.set(obj.num("offsetX")?.toFloat() ?: 0f, obj.num("offsetY")?.toFloat() ?: 0f)
            c.autoCreate = obj.bool("autoCreate") ?: true
            obj.arr("fixtures")?.items?.forEach { item ->
                val o = item.asObject() ?: return@forEach
                c.fixtureDefs.add(ComponentSerialization.deserializeFixture(o))
            }
        }
        ScriptComponent.TYPE -> ScriptComponent().also { c ->
            c.graphId = obj.str("graphId") ?: ""
            c.graphName = obj.str("graphName") ?: ""
            c.autoStart = obj.bool("autoStart") ?: true
        }
        TileMapComponent.TYPE -> TileMapComponent().also { c ->
            c.layer = obj.int("layer") ?: 0
            c.visible = obj.bool("visible") ?: true
            obj.obj("tileMap")?.let { tm ->
                val name = tm.str("name") ?: "TileMap"
                val tw = tm.int("tileWidth") ?: 32
                val th = tm.int("tileHeight") ?: 32
                c.tileMap = com.go2d.engine.render.TileMap(name, tw, th)
                c.tileMap.collisionLayerId = tm.str("collisionLayerId") ?: ""
                tm.arr("layers")?.items?.forEach { item ->
                    val lo = item.asObject() ?: return@forEach
                    com.go2d.engine.render.TileMapLayer.deserialize(lo)?.let { c.tileMap.addLayer(it) }
                }
            }
        }
        AudioSourceComponent.TYPE -> AudioSourceComponent().also { c ->
            c.soundId = obj.str("soundId") ?: ""
            c.bus = obj.str("bus") ?: "sfx"
            c.autoplay = obj.bool("autoplay") ?: false
            c.loop = obj.bool("loop") ?: false
            c.volume = obj.num("volume")?.toFloat() ?: 1f
            c.pitch = obj.num("pitch")?.toFloat() ?: 1f
            c.pan = obj.num("pan")?.toFloat() ?: 0f
            c.spatial = obj.bool("spatial") ?: false
            c.minDistance = obj.num("minDistance")?.toFloat() ?: 100f
            c.maxDistance = obj.num("maxDistance")?.toFloat() ?: 1000f
        }
        AudioListenerComponent.TYPE -> AudioListenerComponent().also { c ->
            c.active = obj.bool("active") ?: true
            c.bus = obj.str("bus") ?: "master"
        }
        LabelComponent.TYPE -> LabelComponent().also { c ->
            c.text = obj.str("text") ?: "Label"
            c.fontId = obj.str("fontId") ?: ""
            c.size = obj.num("size")?.toFloat() ?: 24f
            obj.int("color")?.let { c.color = Color.fromArgb(it) }
            c.align = LabelComponent.TextAlign.valueOf(obj.str("align") ?: "LEFT")
            obj.int("outlineColor")?.let { c.outlineColor = Color.fromArgb(it) }
            c.outlineWidth = obj.num("outlineWidth")?.toFloat() ?: 0f
            obj.int("shadowColor")?.let { c.shadowColor = Color.fromArgb(it) }
            c.shadowOffset.set(obj.num("shadowOffsetX")?.toFloat() ?: 1f, obj.num("shadowOffsetY")?.toFloat() ?: 1f)
            c.lineSpacing = obj.num("lineSpacing")?.toFloat() ?: 1.2f
            c.maxWidth = obj.num("maxWidth")?.toFloat() ?: 0f
        }
        ShapeComponent.TYPE -> ShapeComponent().also { c ->
            c.kind = ShapeKind.valueOf(obj.str("kind") ?: "RECT")
            c.width = obj.num("width")?.toFloat() ?: 32f
            c.height = obj.num("height")?.toFloat() ?: 32f
            c.radius = obj.num("radius")?.toFloat() ?: 16f
            obj.int("color")?.let { c.color = Color.fromArgb(it) }
            c.filled = obj.bool("filled") ?: true
            c.thickness = obj.num("thickness")?.toFloat() ?: 2f
            c.rotationDeg = obj.num("rotationDeg")?.toFloat() ?: 0f
        }
        else -> null
    }
}
