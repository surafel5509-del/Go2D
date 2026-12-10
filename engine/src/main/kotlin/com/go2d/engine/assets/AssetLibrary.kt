package com.go2d.engine.assets

import com.go2d.core.math.Color

/**
 * In-memory asset library with folders, tags, search, license attribution and
 * built-in sample packs. The built-in assets are generated procedurally by the
 * Go2D tools module, so they are original and license-free.
 */
class AssetLibrary {
    val database: AssetDatabase
    val packs = LinkedHashMap<String, AssetPack>()
    var showHidden: Boolean = false
    var sortBy: SortField = SortField.NAME
    var sortAscending: Boolean = true

    enum class SortField { NAME, TYPE, SIZE, DATE, RATING }

    constructor(rootDir: String) {
        database = AssetDatabase(rootDir)
        database.load()
    }

    fun addPack(pack: AssetPack): AssetLibrary {
        packs[pack.id] = pack
        for (a in pack.assets) if (database.get(a.id) == null) database.add(a)
        return this
    }

    fun removePack(id: String): AssetPack? = packs.remove(id)

    fun importFile(source: java.io.File, settings: ImportSettings): ImportResult =
        AssetImporter(database).import(source, settings)

    fun search(query: String, type: AssetType? = null, tag: String? = null, folder: String? = null): List<AssetMetadata> {
        val results = database.search(query, type, tag, folder).toMutableList()
        val comparator: Comparator<AssetMetadata> = when (sortBy) {
            SortField.NAME -> compareBy { it.name.lowercase() }
            SortField.TYPE -> compareBy { it.type.name }
            SortField.SIZE -> compareBy { it.sizeBytes }
            SortField.DATE -> compareBy { it.modifiedAt }
            SortField.RATING -> compareBy { it.rating }
        }
        results.sortedWith(if (sortAscending) comparator else comparator.reversed())
        return results
    }

    fun allTags(): List<String> = database.tags().sorted()
    fun allFolders(): List<String> = database.folders().sorted()
    fun allTypes(): List<AssetType> = database.types().toList()

    fun favorites(): List<AssetMetadata> = database.all().filter { it.favorite }
    fun recent(limit: Int = 20): List<AssetMetadata> =
        database.all().sortedByDescending { it.modifiedAt }.take(limit)

    fun toggleFavorite(id: String): Boolean {
        val a = database.get(id) ?: return false
        a.favorite = !a.favorite
        database.save()
        return a.favorite
    }

    fun setRating(id: String, rating: Int): Boolean {
        val a = database.get(id) ?: return false
        a.rating = rating.coerceIn(0, 5)
        database.save()
        return true
    }

    fun addTag(id: String, tag: String): Boolean {
        val a = database.get(id) ?: return false
        a.tags.add(tag)
        database.save()
        return true
    }

    fun removeTag(id: String, tag: String): Boolean {
        val a = database.get(id) ?: return false
        a.tags.remove(tag)
        database.save()
        return true
    }

    fun move(id: String, newFolder: String): Boolean {
        val a = database.get(id) ?: return false
        a.folder = newFolder
        database.save()
        return true
    }

    fun delete(id: String): Boolean {
        val a = database.remove(id) ?: return false
        database.save()
        return true
    }

    fun save(): Boolean = database.save()

    /** Creates the built-in sample pack with license metadata. */
    fun installBuiltInPack(): AssetPack {
        val pack = AssetPack(
            "go2d.samples", "Go2D Sample Pack",
            "Original procedurally generated sprites, tiles, sounds and materials.",
            "Go2D contributors", AssetLicense.CC0, "1.0"
        )
        pack.tags.addAll(listOf("sample", "starter", "cc0"))
        val samples = listOf(
            Triple("hero", AssetType.SPRITE, "Characters"),
            Triple("slime", AssetType.SPRITE, "Characters"),
            Triple("tileset_grass", AssetType.TILESET, "Environment"),
            Triple("tileset_dungeon", AssetType.TILESET, "Environment"),
            Triple("bg_sky", AssetType.SPRITE, "Backgrounds"),
            Triple("bg_mountains", AssetType.SPRITE, "Backgrounds"),
            Triple("ui_panel", AssetType.SPRITE, "UI"),
            Triple("ui_button", AssetType.SPRITE, "UI"),
            Triple("particles_fire", AssetType.PARTICLE, "Particles"),
            Triple("particles_sparks", AssetType.PARTICLE, "Particles"),
            Triple("sfx_jump", AssetType.AUDIO, "Audio"),
            Triple("sfx_coin", AssetType.AUDIO, "Audio"),
            Triple("sfx_hit", AssetType.AUDIO, "Audio"),
            Triple("sfx_explosion", AssetType.AUDIO, "Audio"),
            Triple("music_loop", AssetType.MUSIC, "Audio")
        )
        for ((name, type, folder) in samples) {
            val meta = AssetMetadata(
                "builtin.$name", name, "builtin/$name", type
            )
            meta.folder = folder
            meta.isBuiltIn = true
            meta.license = AssetLicense.CC0
            meta.description = "Original Go2D sample asset."
            meta.tags.addAll(listOf("sample", folder.lowercase()))
            when (type) {
                AssetType.SPRITE -> { meta.width = 64; meta.height = 64 }
                AssetType.TILESET -> { meta.width = 256; meta.height = 256 }
                AssetType.AUDIO, AssetType.MUSIC -> { meta.durationMs = 1200; meta.sampleRate = 44100; meta.channels = 1 }
                else -> {}
            }
            pack.add(meta)
            database.add(meta)
        }
        packs[pack.id] = pack
        database.save()
        return pack
    }

    /** Built-in material presets exposed as assets. */
    fun materialPresets(): List<Pair<String, String>> = listOf(
        "Sprite" to "sprite",
        "Pixel Art" to "pixel_art",
        "Additive Glow" to "additive",
        "Lit Sprite" to "lighting",
        "Water" to "water",
        "Fire" to "fire",
        "Dissolve" to "dissolve",
        "CRT" to "crt",
        "Gradient" to "gradient",
        "Distortion" to "distortion"
    )

    /** Built-in shader presets with descriptions. */
    fun shaderPresets(): List<Triple<String, String, String>> = listOf(
        Triple("sprite", "Default Sprite", "Textured sprite with tint, opacity and emission"),
        Triple("pixel_art", "Pixel Art", "Nearest-neighbour pixelation"),
        Triple("water", "Water", "Animated water ripple"),
        Triple("fire", "Fire", "Procedural flame"),
        Triple("dissolve", "Dissolve", "Noise dissolve with burn edge"),
        Triple("outline", "Outline", "Edge outline"),
        Triple("glow", "Glow", "Radial glow/bloom"),
        Triple("distortion", "Distortion", "Heat haze distortion"),
        Triple("crt", "Retro CRT", "CRT monitor effect"),
        Triple("gradient", "Gradient", "Two-color gradient"),
        Triple("lighting", "2D Lighting", "Normal-mapped lighting"),
        Triple("parallax_clouds", "Parallax Clouds", "Scrolling cloud layer")
    )

    companion object {
        /** Default folders created for a new project. */
        fun defaultFolders(): List<String> = listOf(
            "Characters", "Environment", "Backgrounds", "Tiles", "UI", "Particles",
            "Audio/Music", "Audio/SFX", "Materials", "Shaders", "Scenes", "Prefabs",
            "Scripts", "Animations", "Fonts"
        )

        /** Suggested tags. */
        fun defaultTags(): List<String> = listOf(
            "player", "enemy", "npc", "props", "tile", "parallax", "ui", "vfx",
            "sfx", "music", "loop", "animated", "pixel-art", "hand-drawn"
        )
    }
}
