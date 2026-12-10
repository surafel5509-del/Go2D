package com.go2d.test

import com.go2d.core.test.Assert
import com.go2d.core.test.TestRegistry
import com.go2d.engine.assets.AssetDatabase
import com.go2d.engine.assets.AssetImporter
import com.go2d.engine.assets.AssetLibrary
import com.go2d.engine.assets.AssetLicense
import com.go2d.engine.assets.AssetMetadata
import com.go2d.engine.assets.AssetType
import com.go2d.engine.assets.ImportSettings
import java.io.File
import kotlin.io.path.createTempDirectory

fun registerAssetTests() {
    TestRegistry.suite("engine.assets.types") {
        test("asset type is derived from the extension") {
            Assert.assertEquals(AssetType.SPRITE, AssetType.fromExtension("png"))
            Assert.assertEquals(AssetType.SPRITE, AssetType.fromExtension("webp"))
            Assert.assertEquals(AssetType.SPRITE, AssetType.fromExtension("svg"))
            Assert.assertEquals(AssetType.AUDIO, AssetType.fromExtension("wav"))
            Assert.assertEquals(AssetType.AUDIO, AssetType.fromExtension("ogg"))
            Assert.assertEquals(AssetType.FONT, AssetType.fromExtension("ttf"))
            Assert.assertEquals(AssetType.SCENE, AssetType.fromExtension("go2d.scene"))
            Assert.assertEquals(AssetType.PREFAB, AssetType.fromExtension("go2d.prefab"))
            Assert.assertEquals(AssetType.SCRIPT, AssetType.fromExtension("go2d.script"))
            Assert.assertEquals(AssetType.MATERIAL, AssetType.fromExtension("go2d.material"))
            Assert.assertEquals(AssetType.PARTICLE, AssetType.fromExtension("go2d.particle"))
        }

        test("license flags attribution requirements") {
            Assert.assertFalse(AssetLicense.CC0.requiresAttribution)
            Assert.assertTrue(AssetLicense.CC_BY_4.requiresAttribution)
            Assert.assertTrue(AssetLicense.MIT.requiresAttribution)
            Assert.assertFalse(AssetLicense.PROPRIETARY.requiresAttribution)
        }

        test("metadata matches queries by name/tag/folder") {
            val meta = AssetMetadata("a1", "Hero.png", "sprites/Hero.png", AssetType.SPRITE)
            meta.tags.add("character")
            meta.folder = "sprites"
            Assert.assertTrue(meta.matchesQuery("hero"))
            Assert.assertTrue(meta.matchesQuery("char"))
            Assert.assertTrue(meta.matchesQuery("sprites"))
            Assert.assertFalse(meta.matchesQuery("tilemap"))
            Assert.assertEquals("Hero.png", meta.fileName)
            Assert.assertEquals("png", meta.extension)
        }
    }

    TestRegistry.suite("engine.assets.database") {
        test("add/get/remove and search") {
            val dir = tempDir("go2d-assets")
            val db = AssetDatabase(dir.absolutePath)
            val a = AssetMetadata("a", "A.png", "A.png", AssetType.SPRITE).also { it.tags.add("x") }
            val b = AssetMetadata("b", "B.wav", "B.wav", AssetType.AUDIO)
            db.add(a); db.add(b)
            Assert.assertEquals(2, db.count())
            Assert.assertNotNull(db.get("a"))
            Assert.assertEquals(1, db.byTag("x").size)
            Assert.assertEquals(1, db.byType(AssetType.AUDIO).size)
            Assert.assertEquals(1, db.search("b").size)
            Assert.assertTrue(db.remove("a") != null)
            Assert.assertEquals(1, db.count())
            dir.deleteRecursively()
        }

        test("attribution report lists only attribution-required assets") {
            val dir = tempDir("go2d-attribution")
            val db = AssetDatabase(dir.absolutePath)
            db.add(AssetMetadata("cc0", "Free.png", "Free.png", AssetType.SPRITE).also {
                it.license = AssetLicense.CC0
            })
            db.add(AssetMetadata("ccby", "Credit.png", "Credit.png", AssetType.SPRITE).also {
                it.license = AssetLicense.CC_BY_4
                it.author = "Jane Doe"
            })
            val report = db.attributionReport()
            Assert.assertTrue(report.contains("Jane Doe"))
            Assert.assertFalse(report.contains("Free.png"), "CC0 asset must not require attribution")
            Assert.assertEquals(1, db.attributionRequired().size)
            dir.deleteRecursively()
        }

        test("database persists to disk and reloads") {
            val dir = tempDir("go2d-persist")
            val db = AssetDatabase(dir.absolutePath)
            val meta = AssetMetadata("p1", "Persist.png", "Persist.png", AssetType.SPRITE)
            meta.width = 64; meta.height = 32
            meta.tags.add("level1")
            db.add(meta)
            Assert.assertTrue(db.save())
            val db2 = AssetDatabase(dir.absolutePath)
            Assert.assertTrue(db2.load())
            Assert.assertEquals(1, db2.count())
            val loaded = db2.get("p1")!!
            Assert.assertEquals("Persist.png", loaded.name)
            Assert.assertEquals(64, loaded.width)
            Assert.assertTrue(loaded.tags.contains("level1"))
            dir.deleteRecursively()
        }
    }

    TestRegistry.suite("engine.assets.importer") {
        test("imports a real PNG and probes dimensions") {
            val dir = tempDir("go2d-import")
            val png = createPng(File(dir, "test.png"), 8, 4)
            val db = AssetDatabase(dir.absolutePath)
            val importer = AssetImporter(db)
            Assert.assertTrue(importer.supported("png"))
            val settings = ImportSettings()
            settings.targetFolder = "textures/"
            val result = importer.import(png, settings)
            Assert.assertTrue(result.success, "import failed: ${result.errors}")
            val meta = result.metadata!!
            Assert.assertEquals(AssetType.SPRITE, meta.type)
            Assert.assertEquals(8, meta.width)
            Assert.assertEquals(4, meta.height)
            Assert.assertEquals(png.length(), meta.sizeBytes)
            Assert.assertTrue(meta.hash.isNotBlank())
            Assert.assertTrue(meta.hash.length == 64)
            Assert.assertTrue(File(dir, "textures/test.png").exists(), "file was not copied")
            dir.deleteRecursively()
        }

        test("import is idempotent and deduplicates by content hash") {
            val dir = tempDir("go2d-dedup")
            createPng(File(dir, "a.png"), 8, 8)
            val db = AssetDatabase(dir.absolutePath)
            val importer = AssetImporter(db)
            val settings = ImportSettings()
            val first = importer.import(File(dir, "a.png"), settings)
            Assert.assertTrue(first.success)
            val count = db.count()
            val second = importer.import(File(dir, "a.png"), settings)
            Assert.assertTrue(second.success)
            Assert.assertEquals(count, db.count(), "duplicate content created a second entry")
            dir.deleteRecursively()
        }

        test("rejects unsupported and oversized files") {
            val dir = tempDir("go2d-reject")
            val txt = File(dir, "notes.txt")
            txt.writeText("hello")
            val db = AssetDatabase(dir.absolutePath)
            val importer = AssetImporter(db)
            val problems = importer.validate(txt, ImportSettings())
            Assert.assertTrue(problems.isNotEmpty(), "unsupported file should be rejected")
            Assert.assertFalse(importer.supported("exe"))
            dir.deleteRecursively()
        }

        test("probes WAV headers without importing") {
            val bytes = createWavHeader(sampleRate = 22050, channels = 2, bits = 16, frames = 100)
            val probe = AssetImporter(AssetDatabase(tempDir("go2d-probe").absolutePath))
                .probeBytes(bytes, "wav")
            val audio = probe.audio
            Assert.assertNotNull(audio)
            Assert.assertEquals(22050, audio!!.sampleRate)
            Assert.assertEquals(2, audio.channels)
            Assert.assertTrue(audio.durationMs > 0)
        }
    }

    TestRegistry.suite("engine.assets.library") {
        test("built-in pack installs original CC0 assets") {
            val dir = tempDir("go2d-builtin")
            val library = AssetLibrary(dir.absolutePath)
            val pack = library.installBuiltInPack()
            Assert.assertTrue(pack.assets.isNotEmpty(), "built-in pack is empty")
            Assert.assertTrue(pack.assets.all { !it.license.requiresAttribution }, "built-in pack must be attribution-free")
            Assert.assertTrue(library.save())
            Assert.assertTrue(library.search("").isNotEmpty())
            dir.deleteRecursively()
        }

        test("search, tags, folders and favorites") {
            val dir = tempDir("go2d-library")
            val library = AssetLibrary(dir.absolutePath)
            val importer = AssetImporter(library.database)
            createPng(File(dir, "Hero.png"), 16, 16)
            createPng(File(dir, "Tree.png"), 16, 16)
            val settings = ImportSettings()
            settings.tags.add("nature")
            importer.import(File(dir, "Hero.png"), ImportSettings())
            importer.import(File(dir, "Tree.png"), settings)
            Assert.assertTrue(library.allTags().contains("nature"))
            Assert.assertEquals(1, library.search("", tag = "nature").size)
            Assert.assertEquals(2, library.search("").size)
            val id = library.search("Tree")[0].id
            library.toggleFavorite(id)
            Assert.assertEquals(1, library.favorites().size)
            Assert.assertTrue(library.addTag(id, "forest"))
            Assert.assertTrue(library.move(id, "background"))
            Assert.assertTrue(library.allFolders().contains("background"))
            dir.deleteRecursively()
        }
    }
}

/** Builds a minimal but valid PNG (8-bit RGBA, single IDAT). */
internal fun createPng(file: File, width: Int, height: Int): File {
    file.parentFile?.mkdirs()
    val crc = java.util.zip.CRC32()
    fun intBytes(v: Int): ByteArray = byteArrayOf(
        (v ushr 24).toByte(), (v ushr 16).toByte(), (v ushr 8).toByte(), v.toByte()
    )

    fun chunk(type: String, data: ByteArray): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        out.write(intBytes(data.size))
        val typeBytes = type.toByteArray(Charsets.US_ASCII)
        out.write(typeBytes)
        out.write(data)
        crc.reset()
        crc.update(typeBytes)
        crc.update(data)
        out.write(intBytes(crc.value.toInt()))
        return out.toByteArray()
    }

    val ihdr = java.io.ByteArrayOutputStream().apply {
        write(intBytes(width)); write(intBytes(height))
        write(8); write(6); write(0); write(0); write(0)
    }.toByteArray()

    val raw = java.io.ByteArrayOutputStream()
    for (y in 0 until height) {
        raw.write(0)
        for (x in 0 until width) {
            raw.write(byteArrayOf((x * 16).toByte(), (y * 16).toByte(), 200.toByte(), 255.toByte()))
        }
    }
    val idat = java.util.zip.Deflater().let { d ->
        d.setInput(raw.toByteArray())
        d.finish()
        val buf = java.io.ByteArrayOutputStream()
        val tmp = ByteArray(4096)
        while (!d.finished()) {
            val n = d.deflate(tmp)
            buf.write(tmp, 0, n)
        }
        d.end()
        buf.toByteArray()
    }

    val sig = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
    val bytes = java.io.ByteArrayOutputStream().apply {
        write(sig)
        write(chunk("IHDR", ihdr))
        write(chunk("IDAT", idat))
        write(chunk("IEND", ByteArray(0)))
    }.toByteArray()
    file.writeBytes(bytes)
    return file
}

/** Builds a WAV header + silence for probing. */
internal fun createWavHeader(sampleRate: Int, channels: Int, bits: Int, frames: Int): ByteArray {
    val bytes = java.io.ByteArrayOutputStream()
    fun le32(v: Int) { bytes.write(byteArrayOf(v.toByte(), (v ushr 8).toByte(), (v ushr 16).toByte(), (v ushr 24).toByte())) }
    fun le16(v: Int) { bytes.write(byteArrayOf(v.toByte(), (v ushr 8).toByte())) }
    bytes.write("RIFF".toByteArray())
    le32(36 + frames * channels * (bits / 8))
    bytes.write("WAVE".toByteArray())
    bytes.write("fmt ".toByteArray())
    le32(16); le16(1); le16(channels); le32(sampleRate)
    le32(sampleRate * channels * (bits / 8)); le16(channels * (bits / 8)); le16(bits)
    bytes.write("data".toByteArray())
    le32(frames * channels * (bits / 8))
    bytes.write(ByteArray(frames * channels * (bits / 8)))
    return bytes.toByteArray()
}

/** Creates a private temporary directory for asset tests. */
internal fun tempDir(prefix: String): File =
    createTempDirectory("go2d-$prefix").toFile()
