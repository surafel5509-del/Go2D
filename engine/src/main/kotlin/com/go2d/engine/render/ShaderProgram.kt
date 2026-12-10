package com.go2d.engine.render

import com.go2d.core.json.put
import com.go2d.core.json.putArray
import com.go2d.core.json.toStringArray
import com.go2d.core.json.add

import com.go2d.core.json.JsonValue

/**
 * A shader program descriptor: source + uniform metadata. The platform renderer
 * compiles and uploads this; the core engine only needs the source and uniform
 * names for validation and material binding.
 */
class ShaderProgram(
    val id: String,
    val name: String,
    val vertexSource: String,
    val fragmentSource: String,
    val uniforms: List<String> = emptyList(),
    val version: ShaderVersion = ShaderVersion.GLES3
) {
    enum class ShaderVersion(val glslHeader: String) {
        /** Written as GLSL ES 1.00 so it compiles on both GLES2 and GLES3. */
        GLES2(""),
        GLES3(""),
        AUTO("")
    }

    fun uniformNames(): Set<String> = uniforms.toSet()

    fun serialize(): JsonValue.Obj = JsonValue.Obj().apply {
        put("id", id)
        put("name", name)
        put("version", version.name)
        put("vertexSource", vertexSource)
        put("fragmentSource", fragmentSource)
        putArray("uniforms") { uniforms.forEach { add(it) } }
    }

    companion object {
        fun deserialize(obj: JsonValue.Obj): ShaderProgram {
            return ShaderProgram(
                obj.str("id") ?: "custom",
                obj.str("name") ?: "Custom",
                obj.str("vertexSource") ?: "",
                obj.str("fragmentSource") ?: "",
                obj.arr("uniforms")?.toStringArray() ?: emptyList(),
                ShaderVersion.valueOf(obj.str("version") ?: "AUTO")
            )
        }
    }
}

/** A reusable shader preset from the built-in library. */
class ShaderPreset(
    val id: String,
    val name: String,
    val category: String,
    val description: String,
    val vertexSource: String,
    val fragmentSource: String,
    val uniforms: List<String>,
    val tags: List<String> = emptyList(),
    val builtIn: Boolean = true
) {
    fun toProgram(): ShaderProgram = ShaderProgram(id, name, vertexSource, fragmentSource, uniforms)

    fun serialize(): JsonValue.Obj = JsonValue.Obj().apply {
        put("id", id); put("name", name); put("category", category)
        put("description", description)
        put("vertexSource", vertexSource); put("fragmentSource", fragmentSource)
        putArray("uniforms") { uniforms.forEach { add(it) } }
        putArray("tags") { tags.forEach { add(it) } }
        put("builtIn", builtIn)
    }
}
