package com.go2d.engine.render

import com.go2d.core.json.put
import com.go2d.core.json.putArray

import com.go2d.core.json.JsonValue

/**
 * GPU blend modes. [srcFactor]/[dstFactor] use OpenGL symbolic names so the
 * platform layer can map them directly to `glBlendFuncSeparate`.
 */
enum class BlendMode(
    val srcFactor: String,
    val dstFactor: String,
    val blendEquation: String = "FUNC_ADD",
    val premultiplied: Boolean = false
) {
    NORMAL("SRC_ALPHA", "ONE_MINUS_SRC_ALPHA"),
    ADDITIVE("SRC_ALPHA", "ONE"),
    PREMULTIPLIED("ONE", "ONE_MINUS_SRC_ALPHA", premultiplied = true),
    MULTIPLY("DST_COLOR", "ONE_MINUS_SRC_ALPHA"),
    SCREEN("ONE", "ONE_MINUS_SRC_COLOR"),
    OVERLAY("SRC_ALPHA", "ONE_MINUS_SRC_COLOR"),
    ERASE("ZERO", "ONE_MINUS_SRC_ALPHA"),
    MASK("ZERO", "SRC_ALPHA"),
    CUSTOM("SRC_ALPHA", "ONE_MINUS_SRC_ALPHA");

    fun serialize(): String = name

    companion object {
        fun fromName(name: String): BlendMode =
            entries.firstOrNull { it.name.equals(name, true) } ?: NORMAL
    }
}

/** Render layer descriptor (sorting + optional post-processing isolation). */
class RenderLayer(
    val id: Int,
    val name: String,
    var visible: Boolean = true,
    var opacity: Float = 1f,
    var blendMode: BlendMode = BlendMode.NORMAL
) {
    var order: Int = id

    fun copy(): RenderLayer = RenderLayer(id, name, visible, opacity, blendMode).also { it.order = order }
}

/** A texture region inside an atlas or a standalone texture. */
class TextureRegion(
    var textureId: String,
    var u: Float = 0f,
    var v: Float = 0f,
    var u2: Float = 1f,
    var v2: Float = 1f,
    var regionWidth: Int = 0,
    var regionHeight: Int = 0,
    var rotated: Boolean = false
) {
    val width: Int get() = regionWidth
    val height: Int get() = regionHeight

    fun set(region: TextureRegion): TextureRegion {
        textureId = region.textureId
        u = region.u; v = region.v; u2 = region.u2; v2 = region.v2
        regionWidth = region.regionWidth; regionHeight = region.regionHeight
        rotated = region.rotated
        return this
    }

    fun clone(): TextureRegion = TextureRegion(textureId, u, v, u2, v2, regionWidth, regionHeight, rotated)

    /** Splits a region into a grid of equal cells. */
    fun split(cols: Int, rows: Int): List<List<TextureRegion>> {
        val cw = (u2 - u) / cols
        val ch = (v2 - v) / rows
        val out = ArrayList<List<TextureRegion>>(rows)
        for (r in 0 until rows) {
            val row = ArrayList<TextureRegion>(cols)
            for (c in 0 until cols) {
                row.add(
                    TextureRegion(
                        textureId,
                        u + c * cw, v + r * ch,
                        u + (c + 1) * cw, v + (r + 1) * ch,
                        regionWidth / cols, regionHeight / rows
                    )
                )
            }
            out.add(row)
        }
        return out
    }

    fun rotate90(): TextureRegion {
        val nu = u
        u = u2
        u2 = nu
        rotated = !rotated
        return this
    }

    fun serialize(): JsonValue.Obj = JsonValue.Obj().apply {
        put("textureId", textureId)
        put("u", u); put("v", v); put("u2", u2); put("v2", v2)
        put("regionWidth", regionWidth); put("regionHeight", regionHeight)
        put("rotated", rotated)
    }

    companion object {
        fun deserialize(obj: JsonValue.Obj?): TextureRegion? {
            if (obj == null) return null
            return TextureRegion(
                obj.str("textureId") ?: return null,
                obj.num("u")?.toFloat() ?: 0f,
                obj.num("v")?.toFloat() ?: 0f,
                obj.num("u2")?.toFloat() ?: 1f,
                obj.num("v2")?.toFloat() ?: 1f,
                obj.int("regionWidth") ?: 0,
                obj.int("regionHeight") ?: 0,
                obj.bool("rotated") ?: false
            )
        }

        fun full(textureId: String, width: Int = 1, height: Int = 1) =
            TextureRegion(textureId, 0f, 0f, 1f, 1f, width, height)
    }
}
