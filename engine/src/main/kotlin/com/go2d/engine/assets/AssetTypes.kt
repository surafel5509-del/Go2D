package com.go2d.engine.assets

import com.go2d.core.json.JsonValue
import com.go2d.core.json.add
import com.go2d.core.json.put
import com.go2d.core.json.putArray

enum class AssetType {
    SPRITE, SPRITE_SHEET, TILESET, TILEMAP, ATLAS, MATERIAL, SHADER, AUDIO, MUSIC,
    FONT, SCENE, PREFAB, SCRIPT, PARTICLE, ANIMATION, SKELETON, TEXT, JSON, ARCHIVE, OTHER;

    companion object {
        fun fromExtension(ext: String): AssetType = when (ext.lowercase()) {
            "png", "jpg", "jpeg", "webp", "bmp", "tga" -> SPRITE
            "svg" -> SPRITE
            "ktx", "astc", "etc1", "etc2", "pvr" -> SPRITE
            "wav", "mp3", "ogg", "flac", "m4a", "aac" -> AUDIO
            "ttf", "otf" -> FONT
            "go2d.scene" -> SCENE
            "go2d.prefab" -> PREFAB
            "go2d.script", "json" -> SCRIPT
            "go2d.material" -> MATERIAL
            "go2d.anim" -> ANIMATION
            "go2d.particle" -> PARTICLE
            "go2d.skel" -> SKELETON
            "go2d.atlas" -> ATLAS
            "go2d.tileset" -> TILESET
            "go2d.tilemap" -> TILEMAP
            "zip", "7z" -> ARCHIVE
            "txt", "md", "xml", "csv" -> TEXT
            else -> OTHER
        }

        fun fromName(name: String): AssetType = fromExtension(name.substringAfterLast('.', ""))
    }
}

/** License/attribution record for an asset. */
class AssetLicense(
    var name: String = "Unknown",
    var spdx: String = "",
    var url: String = "",
    var author: String = "",
    var attributionText: String = "",
    var commercialUse: Boolean = true,
    var modification: Boolean = true,
    var redistribution: Boolean = true,
    var requiresAttribution: Boolean = false,
    var source: String = ""
) {
    fun summary(): String = buildString {
        append(name)
        if (spdx.isNotEmpty()) append(" (").append(spdx).append(")")
        if (author.isNotEmpty()) append(" by ").append(author)
        if (url.isNotEmpty()) append(" - ").append(url)
    }

    fun serialize(): JsonValue.Obj = JsonValue.Obj().apply {
        put("name", name); put("spdx", spdx); put("url", url); put("author", author)
        put("attributionText", attributionText)
        put("commercialUse", commercialUse); put("modification", modification)
        put("redistribution", redistribution); put("requiresAttribution", requiresAttribution)
        put("source", source)
    }

    companion object {
        fun deserialize(obj: JsonValue.Obj?): AssetLicense {
            val l = AssetLicense()
            if (obj == null) return l
            l.name = obj.str("name") ?: l.name
            l.spdx = obj.str("spdx") ?: ""
            l.url = obj.str("url") ?: ""
            l.author = obj.str("author") ?: ""
            l.attributionText = obj.str("attributionText") ?: ""
            l.commercialUse = obj.bool("commercialUse") ?: true
            l.modification = obj.bool("modification") ?: true
            l.redistribution = obj.bool("redistribution") ?: true
            l.requiresAttribution = obj.bool("requiresAttribution") ?: false
            l.source = obj.str("source") ?: ""
            return l
        }

        val CC0 = AssetLicense("CC0 1.0 Universal", "CC0-1.0", "https://creativecommons.org/publicdomain/zero/1.0/",
            "Go2D contributors", "", commercialUse = true, modification = true, redistribution = true, requiresAttribution = false)
        val MIT = AssetLicense("MIT License", "MIT", "https://opensource.org/license/mit",
            "Go2D contributors", "", requiresAttribution = true)
        val CC_BY_4 = AssetLicense("CC BY 4.0", "CC-BY-4.0", "https://creativecommons.org/licenses/by/4.0/",
            "", "", requiresAttribution = true)
        val PROPRIETARY = AssetLicense("Proprietary", "", "", "Go2D", "", commercialUse = true,
            modification = false, redistribution = false, requiresAttribution = false)
    }
}

class AssetMetadata(
    var id: String,
    var name: String,
    var relativePath: String,
    var type: AssetType
) {
    var folder: String = ""
    var tags: MutableSet<String> = LinkedHashSet()
    var license: AssetLicense = AssetLicense.CC0
    var sizeBytes: Long = 0
    var hash: String = ""
    var thumbnailPath: String = ""
    var description: String = ""
    var author: String = ""
    var version: Int = 1
    var importedAt: Long = System.currentTimeMillis()
    var modifiedAt: Long = System.currentTimeMillis()
    var importerSettings: JsonValue.Obj = JsonValue.Obj()
    var dependencies: MutableList<String> = ArrayList()
    var width: Int = 0
    var height: Int = 0
    var durationMs: Long = 0
    var sampleRate: Int = 0
    var channels: Int = 0
    var isBuiltIn: Boolean = false
    var packId: String = ""
    var rating: Int = 0
    var favorite: Boolean = false
    var notes: String = ""

    val extension: String get() = relativePath.substringAfterLast('.', "")
    val fileName: String get() = relativePath.substringAfterLast('/')

    fun matchesQuery(query: String): Boolean {
        if (query.isBlank()) return true
        val q = query.trim().lowercase()
        return name.lowercase().contains(q) || description.lowercase().contains(q) ||
            author.lowercase().contains(q) || folder.lowercase().contains(q) ||
            tags.any { it.lowercase().contains(q) }
    }

    fun copy(): AssetMetadata = AssetMetadata(id, name, relativePath, type).also {
        it.folder = folder
        it.tags.addAll(tags)
        it.license = license
        it.sizeBytes = sizeBytes; it.hash = hash; it.thumbnailPath = thumbnailPath
        it.description = description; it.author = author; it.version = version
        it.importedAt = importedAt; it.modifiedAt = modifiedAt
        it.importerSettings = importerSettings
        it.dependencies.addAll(dependencies)
        it.width = width; it.height = height; it.durationMs = durationMs
        it.sampleRate = sampleRate; it.channels = channels
        it.isBuiltIn = isBuiltIn; it.packId = packId
        it.rating = rating; it.favorite = favorite; it.notes = notes
    }

    fun serialize(): JsonValue.Obj = JsonValue.Obj().apply {
        put("id", id); put("name", name); put("relativePath", relativePath)
        put("type", type.name); put("folder", folder)
        putArray("tags") { for (t in tags) add(t) }
        put("license", license.serialize())
        put("sizeBytes", sizeBytes); put("hash", hash); put("thumbnailPath", thumbnailPath)
        put("description", description); put("author", author); put("version", version)
        put("importedAt", importedAt); put("modifiedAt", modifiedAt)
        put("importerSettings", importerSettings)
        putArray("dependencies") { for (d in dependencies) add(d) }
        put("width", width); put("height", height); put("durationMs", durationMs)
        put("sampleRate", sampleRate); put("channels", channels)
        put("isBuiltIn", isBuiltIn); put("packId", packId)
        put("rating", rating); put("favorite", favorite); put("notes", notes)
    }

    companion object {
        fun deserialize(obj: JsonValue.Obj): AssetMetadata {
            val id = obj.str("id") ?: return AssetMetadata("invalid", "invalid", "", AssetType.OTHER)
            val m = AssetMetadata(id, obj.str("name") ?: id, obj.str("relativePath") ?: "",
                AssetType.valueOf(obj.str("type") ?: "OTHER"))
            m.folder = obj.str("folder") ?: ""
            obj.arr("tags")?.items?.forEach { it.asString()?.let { t -> m.tags.add(t) } }
            m.license = AssetLicense.deserialize(obj.obj("license"))
            m.sizeBytes = obj.num("sizeBytes")?.toLong() ?: 0L
            m.hash = obj.str("hash") ?: ""
            m.thumbnailPath = obj.str("thumbnailPath") ?: ""
            m.description = obj.str("description") ?: ""
            m.author = obj.str("author") ?: ""
            m.version = obj.int("version") ?: 1
            m.importedAt = obj.num("importedAt")?.toLong() ?: 0L
            m.modifiedAt = obj.num("modifiedAt")?.toLong() ?: 0L
            m.importerSettings = obj.obj("importerSettings") ?: JsonValue.Obj()
            obj.arr("dependencies")?.items?.forEach { it.asString()?.let { d -> m.dependencies.add(d) } }
            m.width = obj.int("width") ?: 0
            m.height = obj.int("height") ?: 0
            m.durationMs = obj.num("durationMs")?.toLong() ?: 0L
            m.sampleRate = obj.int("sampleRate") ?: 0
            m.channels = obj.int("channels") ?: 0
            m.isBuiltIn = obj.bool("isBuiltIn") ?: false
            m.packId = obj.str("packId") ?: ""
            m.rating = obj.int("rating") ?: 0
            m.favorite = obj.bool("favorite") ?: false
            m.notes = obj.str("notes") ?: ""
            return m
        }
    }
}

/** A reusable group of assets (asset pack). */
class AssetPack(
    var id: String,
    var name: String,
    var description: String = "",
    var author: String = "",
    var license: AssetLicense = AssetLicense.CC0,
    var version: String = "1.0",
    var tags: MutableSet<String> = LinkedHashSet()
) {
    val assets = ArrayList<AssetMetadata>()

    fun add(asset: AssetMetadata): AssetPack {
        asset.packId = id
        assets.add(asset)
        return this
    }

    fun totalSizeBytes(): Long = assets.sumOf { it.sizeBytes }
    fun assetCount(): Int = assets.size

    fun serialize(): JsonValue.Obj = JsonValue.Obj().apply {
        put("id", id); put("name", name); put("description", description)
        put("author", author); put("license", license.serialize()); put("version", version)
        putArray("tags") { for (t in tags) add(t) }
        putArray("assets") { for (a in assets) add(a.serialize()) }
    }

    companion object {
        fun deserialize(obj: JsonValue.Obj): AssetPack {
            val p = AssetPack(
                obj.str("id") ?: "pack",
                obj.str("name") ?: "Pack",
                obj.str("description") ?: "",
                obj.str("author") ?: "",
                AssetLicense.deserialize(obj.obj("license")),
                obj.str("version") ?: "1.0"
            )
            obj.arr("tags")?.items?.forEach { it.asString()?.let { t -> p.tags.add(t) } }
            obj.arr("assets")?.items?.forEach { item ->
                val a = item.asObject() ?: return@forEach
                AssetMetadata.deserialize(a)?.let { p.assets.add(it) }
            }
            return p
        }
    }
}
