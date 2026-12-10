package com.go2d.engine.audio

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Interleaved floating-point PCM audio. */
class PcmAudio(
    val sampleRate: Int,
    val channels: Int,
    val samples: FloatArray
) {
    val frameCount: Int get() = samples.size / channels.coerceAtLeast(1)
    val durationMs: Long get() = (frameCount * 1000L) / sampleRate.coerceAtLeast(1)

    fun copy(): PcmAudio = PcmAudio(sampleRate, channels, samples.copyOf())

    fun monoMix(): PcmAudio {
        if (channels == 1) return copy()
        val out = FloatArray(frameCount)
        for (i in 0 until frameCount) {
            var sum = 0f
            for (c in 0 until channels) sum += samples[i * channels + c]
            out[i] = sum / channels
        }
        return PcmAudio(sampleRate, 1, out)
    }
}

/** WAV (PCM) decoder/encoder used for SFX and the built-in asset generator. */
object WavCodec {
    const val MAX_WAV_SIZE = 128 * 1024 * 1024L

    fun encode(pcm: PcmAudio, bitsPerSample: Int = 16): ByteArray {
        val channels = pcm.channels.coerceIn(1, 2)
        val bytesPerSample = bitsPerSample / 8
        val dataSize = pcm.samples.size * bytesPerSample
        val out = ByteArrayOutputStream(44 + dataSize)
        fun writeString(s: String) = out.write(s.toByteArray(Charsets.US_ASCII))
        fun writeInt32(v: Int) {
            val b = ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(v)
            out.write(b.array())
        }
        fun writeInt16(v: Int) {
            val b = ByteBuffer.allocate(2).order(ByteOrder.LITTLE_ENDIAN).putShort(v.toShort())
            out.write(b.array())
        }
        writeString("RIFF")
        writeInt32(36 + dataSize)
        writeString("WAVE")
        writeString("fmt ")
        writeInt32(16)
        writeInt16(1) // PCM
        writeInt16(channels)
        writeInt32(pcm.sampleRate)
        writeInt32(pcm.sampleRate * channels * bytesPerSample)
        writeInt16(channels * bytesPerSample)
        writeInt16(bitsPerSample)
        writeString("data")
        writeInt32(dataSize)
        for (sample in pcm.samples) {
            val s = sample.coerceIn(-1f, 1f)
            when (bitsPerSample) {
                8 -> out.write((s * 127f + 128f).toInt().coerceIn(0, 255))
                16 -> writeInt16((s * 32767f).toInt())
                24 -> {
                    val v = (s * 8388607f).toInt().coerceIn(-8388608, 8388607)
                    val u = v and 0xFFFFFF
                    out.write(u and 0xFF); out.write((u ushr 8) and 0xFF); out.write((u ushr 16) and 0xFF)
                }
                32 -> {
                    val v = (s * 2147483647f).toInt().coerceIn(Int.MIN_VALUE, Int.MAX_VALUE)
                    val u = v.toInt()
                    out.write(u and 0xFF); out.write((u ushr 8) and 0xFF)
                    out.write((u ushr 16) and 0xFF); out.write((u ushr 24) and 0xFF)
                }
                else -> out.write((s * 127f + 128f).toInt().coerceIn(0, 255))
            }
        }
        return out.toByteArray()
    }

    fun decode(bytes: ByteArray): PcmAudio? {
        try {
            if (bytes.size < 44) return null
            if (String(bytes, 0, 4) != "RIFF" || String(bytes, 8, 4) != "WAVE") return null
            var i = 12
            var channels = 0
            var sampleRate = 0
            var bits = 0
            var dataOffset = -1
            var dataSize = 0
            while (i + 8 <= bytes.size) {
                val id = String(bytes, i, 4)
                val size = le32(bytes, i + 4).toInt()
                if (id == "fmt ") {
                    channels = le16(bytes, i + 10)
                    sampleRate = le32(bytes, i + 12).toInt()
                    bits = le16(bytes, i + 22)
                } else if (id == "data") {
                    dataOffset = i + 8
                    dataSize = size
                }
                i += 8 + size + (size and 1)
            }
            if (channels !in 1..2 || sampleRate <= 0 || bits !in intArrayOf(8, 16, 24, 32) || dataOffset < 0) return null
            val bytesPerSample = bits / 8
            val frameCount = (dataSize / (bytesPerSample * channels)).coerceAtLeast(0)
            val out = FloatArray(frameCount * channels)
            var j = 0
            for (f in 0 until frameCount) {
                for (c in 0 until channels) {
                    val o = dataOffset + j * bytesPerSample
                    if (o + bytesPerSample > bytes.size) break
                    out[f * channels + c] = when (bits) {
                        8 -> (bytes[o].toInt() and 0xFF) / 128f - 1f
                        16 -> le16(bytes, o) / 32768f
                        24 -> {
                            val v = (bytes[o].toInt() and 0xFF) or
                                ((bytes[o + 1].toInt() and 0xFF) shl 8) or
                                ((bytes[o + 2].toInt() and 0xFF) shl 16)
                            val signed = if (v and 0x800000 != 0) v or -0x1000000 else v
                            signed / 8388608f
                        }
                        32 -> le32(bytes, o).toInt() / 2147483648f
                        else -> 0f
                    }
                    j++
                }
            }
            return PcmAudio(sampleRate, channels, out)
        } catch (_: Throwable) {
            return null
        }
    }

    private fun le16(b: ByteArray, o: Int): Int {
        val v = (b[o].toInt() and 0xFF) or ((b[o + 1].toInt() and 0xFF) shl 8)
        return if (v and 0x8000 != 0) v - 0x10000 else v
    }

    private fun le32(b: ByteArray, o: Int): Long =
        (b[o].toInt() and 0xFF).toLong() or ((b[o + 1].toInt() and 0xFF).toLong() shl 8) or
            ((b[o + 2].toInt() and 0xFF).toLong() shl 16) or ((b[o + 3].toInt() and 0xFF).toLong() shl 24)
}
