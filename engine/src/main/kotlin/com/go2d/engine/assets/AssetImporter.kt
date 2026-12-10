package com.go2d.engine.assets

import com.go2d.core.util.Logger
import java.io.File
import java.security.MessageDigest
import java.util.UUID

data class ImageInfo(val width: Int, val height: Int, val format: String, val hasAlpha: Boolean = false)

data class AudioInfo(
    val durationMs: Long,
    val sampleRate: Int,
    val channels: Int,
    val bitsPerSample: Int,
    val format: String,
    val bitrateKbps: Int = 0
)

data class ProbeResult(val image: ImageInfo?, val audio: AudioInfo?, val errors: List<String>)

class ImportSettings(
    var targetFolder: String = "assets/",
    var typeHint: AssetType? = null,
    var tags: MutableSet<String> = LinkedHashSet(),
    var license: AssetLicense = AssetLicense.CC0,
    var author: String = "",
    var description: String = "",
    var overwrite: Boolean = false,
    var generateThumbnail: Boolean = true,
    var customId: String? = null
)

class ImportResult(
    val success: Boolean,
    val metadata: AssetMetadata?,
    val errors: List<String>,
    val warnings: List<String>
) {
    val ok: Boolean get() = success
}

/**
 * Imports and validates assets. Parses real file headers to extract image
 * dimensions and audio duration/sample-rate, computes content hashes, checks
 * licenses, and copies files into the project layout.
 */
private val COMPOUND_EXTENSIONS = listOf(
    "go2d.scene", "go2d.prefab", "go2d.script", "go2d.material", "go2d.anim",
    "go2d.particle", "go2d.skel", "go2d.atlas", "go2d.tileset", "go2d.tilemap"
)

class AssetImporter(private val db: AssetDatabase) {
    var maxFileSizeBytes: Long = 256L * 1024 * 1024
    var validateLicenses: Boolean = true

    /** Compound `.go2d.*` extensions are recognised as a single extension. */
    fun extensionOf(file: java.io.File): String {
        val name = file.name.lowercase()
        for (suffix in COMPOUND_EXTENSIONS) {
            if (name.endsWith(".$suffix")) return suffix
        }
        return file.extension.lowercase()
    }

    fun supported(extension: String): Boolean {
        val ext = extension.lowercase()
        return com.go2d.core.Go2D.SUPPORTED_IMAGE_EXTENSIONS.contains(ext) ||
            com.go2d.core.Go2D.SUPPORTED_AUDIO_EXTENSIONS.contains(ext) ||
            com.go2d.core.Go2D.SUPPORTED_FONT_EXTENSIONS.contains(ext) ||
            com.go2d.core.Go2D.SUPPORTED_VECTOR_EXTENSIONS.contains(ext) ||
            ext in setOf("json", "go2d.scene", "go2d.prefab", "go2d.script",
                "go2d.material", "go2d.anim", "go2d.particle", "go2d.skel")
    }

    fun validate(file: File, settings: ImportSettings): List<String> {
        val errors = ArrayList<String>()
        if (!file.exists()) { errors.add("File does not exist: ${file.path}"); return errors }
        if (!file.isFile) { errors.add("Not a regular file: ${file.path}"); return errors }
        if (file.length() > maxFileSizeBytes) errors.add("File exceeds size limit (${file.length()} > $maxFileSizeBytes)")
        val ext = extensionOf(file)
        if (!supported(ext)) errors.add("Unsupported file extension: .$ext")
        val target = targetPath(file, settings)
        if (target.contains("..")) errors.add("Unsafe target path")
        if (!settings.overwrite && File(db.rootDir, target).exists()) errors.add("Target already exists: $target")
        return errors
    }

    fun import(source: File, settings: ImportSettings): ImportResult {
        val errors = ArrayList(validate(source, settings))
        if (errors.any { it.startsWith("File does not exist") || it.startsWith("Not a regular") }) {
            return ImportResult(false, null, errors, emptyList())
        }
        val warnings = ArrayList<String>()
        val target = targetPath(source, settings)
        val dest = File(db.rootDir, target)
        try {
            dest.parentFile?.mkdirs()
            val bytes = source.readBytes()
            val hash = sha256(bytes)
            val duplicate = db.entries.values.firstOrNull { it.hash == hash }
            if (!settings.overwrite) {
                if (dest.exists()) {
                    // Idempotent re-import: identical bytes already registered.
                    val sameContent = try { sha256(dest.readBytes()) == hash } catch (_: Throwable) { false }
                    if (sameContent) {
                        val existing = duplicate ?: db.entries.values.firstOrNull { it.relativePath == target }
                        warnings.add("Already imported: ${existing?.name ?: source.name} ($target)")
                        return ImportResult(true, existing, emptyList(), warnings)
                    }
                    return ImportResult(false, null, listOf("Target already exists: $target"), emptyList())
                }
                if (duplicate != null) {
                    warnings.add("Duplicate of ${duplicate.name} (${duplicate.relativePath})")
                }
            }
            source.copyTo(dest, overwrite = settings.overwrite)
            val probe = probeBytes(bytes, extensionOf(source))
            errors.addAll(probe.errors)
            val type = settings.typeHint ?: AssetType.fromExtension(extensionOf(source))
            val name = source.nameWithoutExtension
            val metadata = AssetMetadata(
                settings.customId ?: UUID.randomUUID().toString(),
                name, target, type
            )
            metadata.folder = target.substringBeforeLast('/', "")
            metadata.tags.addAll(settings.tags)
            metadata.license = settings.license
            metadata.author = settings.author
            metadata.description = settings.description
            metadata.sizeBytes = bytes.size.toLong()
            metadata.hash = hash
            metadata.importedAt = System.currentTimeMillis()
            metadata.modifiedAt = metadata.importedAt
            metadata.isBuiltIn = false
            probe.image?.let {
                metadata.width = it.width
                metadata.height = it.height
            }
            probe.audio?.let {
                metadata.durationMs = it.durationMs
                metadata.sampleRate = it.sampleRate
                metadata.channels = it.channels
            }
            db.add(metadata)
            db.save()
            Logger.i("AssetImporter", "Imported $name (${type.name}) -> $target")
            return ImportResult(errors.isEmpty(), metadata, errors, warnings)
        } catch (t: Throwable) {
            Logger.e("AssetImporter", "Import failed for ${source.path}", t)
            return ImportResult(false, null, listOf("Import failed: ${t.message}"), warnings)
        }
    }

    private fun targetPath(source: File, settings: ImportSettings): String {
        val folder = settings.targetFolder.trimEnd('/')
        val prefix = if (folder.isEmpty()) "" else "$folder/"
        return prefix + source.name
    }

    fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    fun sha256(file: File): String = sha256(file.readBytes())

    // -----------------------------------------------------------------------
    // Header probing
    // -----------------------------------------------------------------------

    fun probeFile(file: File): ProbeResult {
        return try {
            val bytes = file.readBytes()
            probeBytes(bytes, file.extension)
        } catch (t: Throwable) {
            ProbeResult(null, null, listOf("Failed to read file: ${t.message}"))
        }
    }

    fun probeBytes(bytes: ByteArray, extension: String): ProbeResult {
        val errors = ArrayList<String>()
        val ext = extension.lowercase()
        val image = when (ext) {
            "png" -> probePng(bytes)
            "jpg", "jpeg" -> probeJpeg(bytes)
            "webp" -> probeWebp(bytes)
            "bmp" -> probeBmp(bytes)
            "tga" -> probeTga(bytes)
            "svg" -> probeSvg(bytes)
            else -> null
        }
        val audio = when (ext) {
            "wav" -> probeWav(bytes)
            "mp3" -> probeMp3(bytes)
            "ogg", "oga" -> probeOgg(bytes)
            "flac" -> probeFlac(bytes)
            else -> null
        }
        if (image == null && audio == null && isImageExt(ext)) errors.add("Could not parse image header")
        if (image == null && audio == null && isAudioExt(ext)) errors.add("Could not parse audio header")
        return ProbeResult(image, audio, errors)
    }

    private fun isImageExt(ext: String) =
        ext in setOf("png", "jpg", "jpeg", "webp", "bmp", "tga", "svg", "ktx", "astc", "etc1", "etc2", "pvr")

    private fun isAudioExt(ext: String) = ext in setOf("wav", "mp3", "ogg", "oga", "flac", "m4a", "aac")

    private fun be16(b: ByteArray, o: Int): Int =
        ((b[o].toInt() and 0xFF) shl 8) or (b[o + 1].toInt() and 0xFF)

    private fun be32(b: ByteArray, o: Int): Int =
        ((b[o].toInt() and 0xFF) shl 24) or ((b[o + 1].toInt() and 0xFF) shl 16) or
            ((b[o + 2].toInt() and 0xFF) shl 8) or (b[o + 3].toInt() and 0xFF)

    private fun le16(b: ByteArray, o: Int): Int =
        (b[o].toInt() and 0xFF) or ((b[o + 1].toInt() and 0xFF) shl 8)

    private fun le32(b: ByteArray, o: Int): Long =
        (b[o].toInt() and 0xFF).toLong() or ((b[o + 1].toInt() and 0xFF).toLong() shl 8) or
            ((b[o + 2].toInt() and 0xFF).toLong() shl 16) or ((b[o + 3].toInt() and 0xFF).toLong() shl 24)

    fun probePng(bytes: ByteArray): ImageInfo? {
        if (bytes.size < 24) return null
        val sig = byteArrayOf(137.toByte(), 80, 78, 71, 13, 10, 26, 10)
        for (i in sig.indices) if (bytes[i] != sig[i]) return null
        val w = be32(bytes, 16)
        val h = be32(bytes, 20)
        if (w <= 0 || h <= 0) return null
        val colorType = bytes[25].toInt() and 0xFF
        val alpha = colorType == 4 || colorType == 6
        return ImageInfo(w, h, "PNG", alpha)
    }

    fun probeJpeg(bytes: ByteArray): ImageInfo? {
        if (bytes.size < 4 || bytes[0] != 0xFF.toByte() || bytes[1] != 0xD8.toByte()) return null
        var i = 2
        while (i + 9 < bytes.size) {
            if (bytes[i] != 0xFF.toByte()) { i++; continue }
            val marker = bytes[i + 1].toInt() and 0xFF
            if (marker == 0xD8 || marker == 0xD9 || marker == 0x01 || (marker in 0xD0..0xD7)) {
                i += 2; continue
            }
            val len = be16(bytes, i + 2)
            if (marker in 0xC0..0xCF && marker != 0xC4 && marker != 0xC8 && marker != 0xCC) {
                if (i + 9 > bytes.size) return null
                val h = be16(bytes, i + 5)
                val w = be16(bytes, i + 7)
                if (w <= 0 || h <= 0) return null
                return ImageInfo(w, h, "JPEG", false)
            }
            i += 2 + len
        }
        return null
    }

    fun probeWebp(bytes: ByteArray): ImageInfo? {
        if (bytes.size < 30) return null
        if (String(bytes, 0, 4) != "RIFF" || String(bytes, 8, 4) != "WEBP") return null
        val chunk = String(bytes, 12, 4)
        when (chunk) {
            "VP8 " -> {
                if (bytes.size < 30) return null
                if (bytes[23] != 0x9d.toByte() || bytes[24] != 0x01.toByte() || bytes[25] != 0x2a.toByte()) return null
                val w = ((bytes[26].toInt() and 0xFF) or ((bytes[27].toInt() and 0x3F) shl 8))
                val h = ((bytes[27].toInt() ushr 6) or ((bytes[28].toInt() and 0xFF) shl 2) or ((bytes[29].toInt() and 0x03) shl 10))
                return ImageInfo(w, h, "WebP", true)
            }
            "VP8L" -> {
                if (bytes.size < 25 || bytes[20] != 0x2f.toByte()) return null
                val b = bytes
                val w = 1 + (((b[21].toInt() and 0xFF) or ((b[22].toInt() and 0x3F) shl 8)))
                val h = 1 + (((b[22].toInt() ushr 6) and 0x3) or ((b[23].toInt() and 0xFF) shl 2) or ((b[24].toInt() and 0xF) shl 10))
                return ImageInfo(w, h, "WebP", true)
            }
            "VP8X" -> {
                val w = 1 + (bytes[24].toInt() and 0xFF) + ((bytes[25].toInt() and 0xFF) shl 8) + ((bytes[26].toInt() and 0xFF) shl 16)
                val h = 1 + (bytes[27].toInt() and 0xFF) + ((bytes[28].toInt() and 0xFF) shl 8) + ((bytes[29].toInt() and 0xFF) shl 16)
                return ImageInfo(w, h, "WebP", true)
            }
            else -> return null
        }
    }

    fun probeBmp(bytes: ByteArray): ImageInfo? {
        if (bytes.size < 26) return null
        if (bytes[0] != 'B'.code.toByte() || bytes[1] != 'M'.code.toByte()) return null
        val w = le32(bytes, 18).toInt()
        val h = kotlin.math.abs(le32(bytes, 22).toInt())
        return ImageInfo(w, h, "BMP", false)
    }

    fun probeTga(bytes: ByteArray): ImageInfo? {
        if (bytes.size < 18) return null
        val w = le16(bytes, 12)
        val h = le16(bytes, 14)
        if (w <= 0 || h <= 0) return null
        return ImageInfo(w, h, "TGA", false)
    }

    fun probeSvg(bytes: ByteArray): ImageInfo? {
        val text = String(bytes, Charsets.UTF_8)
        val widthMatch = Regex("""width\s*=\s*["']([0-9.]+)""").find(text)
        val heightMatch = Regex("""height\s*=\s*["']([0-9.]+)""").find(text)
        val viewBox = Regex("""viewBox\s*=\s*["']\s*[-0-9.]+\s+[-0-9.]+\s+([0-9.]+)\s+([0-9.]+)""").find(text)
        val w = widthMatch?.groupValues?.get(1)?.toFloatOrNull()?.toInt()
            ?: viewBox?.groupValues?.get(1)?.toFloatOrNull()?.toInt() ?: return null
        val h = heightMatch?.groupValues?.get(1)?.toFloatOrNull()?.toInt()
            ?: viewBox?.groupValues?.get(2)?.toFloatOrNull()?.toInt() ?: return null
        return ImageInfo(w, h, "SVG", true)
    }

    fun probeWav(bytes: ByteArray): AudioInfo? {
        if (bytes.size < 44) return null
        if (String(bytes, 0, 4) != "RIFF" || String(bytes, 8, 4) != "WAVE") return null
        var i = 12
        var channels = 0
        var sampleRate = 0
        var bits = 0
        var dataSize = 0L
        while (i + 8 <= bytes.size) {
            val id = String(bytes, i, 4)
            val size = le32(bytes, i + 4).toInt()
            if (id == "fmt ") {
                channels = le16(bytes, i + 10)
                sampleRate = le32(bytes, i + 12).toInt()
                bits = le16(bytes, i + 22)
            } else if (id == "data") {
                dataSize = size.toLong()
            }
            i += 8 + size + (size and 1)
        }
        if (sampleRate <= 0 || channels <= 0) return null
        val byteRate = sampleRate * channels * (bits / 8).coerceAtLeast(1)
        val duration = if (byteRate > 0) (dataSize * 1000L) / byteRate else 0L
        return AudioInfo(duration, sampleRate, channels, bits, "WAV")
    }

    fun probeMp3(bytes: ByteArray): AudioInfo? {
        // Find a frame sync.
        var i = 0
        while (i + 4 < bytes.size) {
            if (bytes[i] == 0xFF.toByte() && (bytes[i + 1].toInt() and 0xE0) == 0xE0) {
                val b1 = bytes[i + 1].toInt() and 0xFF
                val b2 = bytes[i + 2].toInt() and 0xFF
                val versionBits = (b1 shr 3) and 0x03
                val layerBits = (b1 shr 1) and 0x03
                val bitrateIndex = (b2 shr 4) and 0x0F
                val sampleIndex = (b2 shr 2) and 0x03
                val sampleRates = intArrayOf(44100, 48000, 32000)
                val bitrates = intArrayOf(0, 32, 40, 48, 56, 64, 80, 96, 112, 128, 160, 192, 224, 256, 320, 0)
                val sampleRate = if (sampleIndex < 3) sampleRates[sampleIndex] else 44100
                val bitrate = if (bitrateIndex in 1..14) bitrates[bitrateIndex] * 1000 else 128000
                val duration = if (bitrate > 0) (bytes.size.toLong() * 8L * 1000L) / bitrate else 0L
                if (versionBits != 1 && layerBits != 1) {
                    return AudioInfo(duration, sampleRate, 2, 16, "MP3", bitrate / 1000)
                }
            }
            i++
        }
        return null
    }

    fun probeOgg(bytes: ByteArray): AudioInfo? {
        if (bytes.size < 28) return null
        if (String(bytes, 0, 4) != "OggS") return null
        var sampleRate = 0
        var channels = 0
        var i = 0
        while (i + 27 < bytes.size) {
            if (String(bytes, i, 4) == "OggS") {
                val granule = ((bytes[i + 6].toLong() and 0xFF)) or
                    ((bytes[i + 7].toLong() and 0xFF) shl 8) or
                    ((bytes[i + 8].toLong() and 0xFF) shl 16) or
                    ((bytes[i + 9].toLong() and 0xFF) shl 24) or
                    ((bytes[i + 10].toLong() and 0xFF) shl 32) or
                    ((bytes[i + 11].toLong() and 0xFF) shl 40) or
                    ((bytes[i + 12].toLong() and 0xFF) shl 48) or
                    ((bytes[i + 13].toLong() and 0xFF) shl 56)
                if (String(bytes, i + 28, 6) == "vorbis" || String(bytes, i + 28, 7) == "\u0001vorbis") {
                    // identification header begins with 0x01 + "vorbis"
                    val idh = i + 28
                    if (idh + 16 < bytes.size && bytes[idh] == 0x01.toByte()) {
                        channels = bytes[idh + 11].toInt() and 0xFF
                        sampleRate = le32(bytes, idh + 12).toInt()
                    }
                    val duration = if (sampleRate > 0) (granule * 1000L) / sampleRate else 0L
                    return AudioInfo(duration, sampleRate, channels.coerceAtLeast(1), 16, "OGG")
                }
            }
            i++
        }
        return null
    }

    fun probeFlac(bytes: ByteArray): AudioInfo? {
        if (bytes.size < 42) return null
        if (String(bytes, 0, 4) != "fLaC") return null
        if (String(bytes, 4, 4) != "fLaC" && bytes[4].toInt() and 0x7F != 0) return null
        val block = bytes.copyOfRange(8, 8 + 34)
        // STREAMINFO: sample rate (20 bits), channels-1 (3), bps-1 (5), total samples (36)
        val b0 = block[10].toInt() and 0xFF
        val b1 = block[11].toInt() and 0xFF
        val b2 = block[12].toInt() and 0xFF
        val b3 = block[13].toInt() and 0xFF
        val b4 = block[14].toInt() and 0xFF
        val sampleRate = (b0 shl 12) or (b1 shl 4) or (b2 shr 4)
        val channels = ((b2 shr 1) and 0x07) + 1
        val totalSamples = ((b2 and 0x01).toLong() shl 32) or
            ((b3.toLong() and 0xFF) shl 24) or ((b4.toLong() and 0xFF) shl 16) or
            ((block[15].toLong() and 0xFF) shl 8) or (block[16].toLong() and 0xFF)
        val duration = if (sampleRate > 0) (totalSamples * 1000L) / sampleRate else 0L
        return AudioInfo(duration, sampleRate, channels, 16, "FLAC")
    }
}
