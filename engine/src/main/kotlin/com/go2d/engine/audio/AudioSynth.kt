package com.go2d.engine.audio

import com.go2d.core.math.Random
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.sin

/**
 * Procedural sound-effect synthesizer. Produces original, license-free PCM
 * samples for the built-in asset pack (jump, coin, hit, explosion, laser,
 * power-up, UI, footsteps...).
 */
object AudioSynth {

    enum class Waveform { SINE, SQUARE, SAW, TRIANGLE, NOISE }

    data class Voice(
        var phase: Float = 0f,
        var freqStart: Float = 440f,
        var freqEnd: Float = 440f,
        var duration: Float = 0.2f,
        var waveform: Waveform = Waveform.SINE,
        var volume: Float = 0.8f,
        var attack: Float = 0.005f,
        var release: Float = 0.05f,
        var delay: Float = 0f,
        var noiseSeed: Long = 0x1234
    )

    fun generate(name: String, sampleRate: Int = 44100): FloatArray {
        val voices = when (name.lowercase()) {
            "jump" -> listOf(
                Voice(0f, 280f, 900f, 0.22f, Waveform.SQUARE, 0.55f, 0.005f, 0.06f)
            )
            "coin" -> listOf(
                Voice(0f, 988f, 988f, 0.07f, Waveform.SINE, 0.7f, 0.002f, 0.02f),
                Voice(0f, 1319f, 1319f, 0.3f, Waveform.SINE, 0.7f, 0.002f, 0.15f, delay = 0.06f)
            )
            "hit" -> listOf(
                Voice(0f, 220f, 90f, 0.18f, Waveform.SAW, 0.75f, 0.002f, 0.08f),
                Voice(0f, 0f, 0f, 0.12f, Waveform.NOISE, 0.5f, 0.001f, 0.05f)
            )
            "explosion" -> listOf(
                Voice(0f, 120f, 35f, 0.7f, Waveform.NOISE, 0.9f, 0.004f, 0.4f),
                Voice(0f, 90f, 30f, 0.6f, Waveform.SINE, 0.7f, 0.004f, 0.35f)
            )
            "laser" -> listOf(
                Voice(0f, 1400f, 120f, 0.25f, Waveform.SAW, 0.5f, 0.002f, 0.06f)
            )
            "powerup" -> listOf(
                Voice(0f, 440f, 440f, 0.09f, Waveform.SQUARE, 0.5f, 0.004f, 0.03f),
                Voice(0f, 660f, 660f, 0.09f, Waveform.SQUARE, 0.5f, 0.004f, 0.03f, delay = 0.08f),
                Voice(0f, 880f, 880f, 0.16f, Waveform.SQUARE, 0.5f, 0.004f, 0.06f, delay = 0.16f)
            )
            "ui_click" -> listOf(
                Voice(0f, 1200f, 900f, 0.05f, Waveform.SINE, 0.4f, 0.001f, 0.02f)
            )
            "ui_hover" -> listOf(
                Voice(0f, 700f, 700f, 0.03f, Waveform.SINE, 0.25f, 0.001f, 0.01f)
            )
            "footstep" -> listOf(
                Voice(0f, 180f, 90f, 0.08f, Waveform.NOISE, 0.4f, 0.001f, 0.04f)
            )
            "splash" -> listOf(
                Voice(0f, 500f, 150f, 0.35f, Waveform.NOISE, 0.6f, 0.01f, 0.2f)
            )
            "magic" -> listOf(
                Voice(0f, 800f, 1600f, 0.4f, Waveform.TRIANGLE, 0.5f, 0.01f, 0.2f),
                Voice(0f, 1200f, 2400f, 0.35f, Waveform.SINE, 0.35f, 0.01f, 0.18f, delay = 0.05f)
            )
            "alarm" -> listOf(
                Voice(0f, 660f, 660f, 0.18f, Waveform.SQUARE, 0.5f, 0.005f, 0.05f),
                Voice(0f, 520f, 520f, 0.18f, Waveform.SQUARE, 0.5f, 0.005f, 0.05f, delay = 0.2f)
            )
            else -> listOf(Voice(0f, 440f, 440f, 0.2f, Waveform.SINE, 0.5f))
        }
        return render(voices, sampleRate)
    }

    /** Renders mixed voices to a mono float buffer. */
    fun render(voices: List<Voice>, sampleRate: Int): FloatArray {
        val totalFrames = voices.maxOf { (it.delay * sampleRate).toInt() + (it.duration * sampleRate).toInt() } + 1
        val out = FloatArray(totalFrames)
        val rng = Random(0xBEEF)
        for (voice in voices) {
            val start = (voice.delay * sampleRate).toInt()
            val frames = (voice.duration * sampleRate).toInt()
            val freqRange = voice.freqEnd - voice.freqStart
            for (i in 0 until frames) {
                val idx = start + i
                if (idx >= totalFrames) break
                val t = i.toFloat() / frames
                val freq = voice.freqStart + freqRange * t
                voice.phase += freq / sampleRate
                if (voice.phase > 1f) voice.phase -= 1f
                val sample = when (voice.waveform) {
                    Waveform.SINE -> sin(2.0 * PI * voice.phase).toFloat()
                    Waveform.SQUARE -> if (voice.phase < 0.5f) 1f else -1f
                    Waveform.SAW -> 2f * voice.phase - 1f
                    Waveform.TRIANGLE -> 4f * abs(voice.phase - 0.5f) - 1f
                    Waveform.NOISE -> rng.nextFloat() * 2f - 1f
                }
                val envelope = envelope(i, frames, voice.attack, voice.release, sampleRate)
                out[idx] += sample * voice.volume * envelope
            }
        }
        // Soft clip.
        for (i in out.indices) {
            out[i] = kotlin.math.tanh(out[i] * 0.9f)
        }
        return out
    }

    private fun envelope(index: Int, frames: Int, attack: Float, release: Float, sampleRate: Int): Float {
        val t = index.toFloat() / sampleRate
        val dur = frames.toFloat() / sampleRate
        val attackSamples = (attack * sampleRate).toInt().coerceAtLeast(1)
        val releaseSamples = (release * sampleRate).toInt().coerceAtLeast(1)
        return when {
            index < attackSamples -> index.toFloat() / attackSamples
            index > frames - releaseSamples -> (frames - index).toFloat() / releaseSamples
            else -> 1f
        }
    }

    /** Creates a PcmAudio clip. */
    fun clip(name: String, sampleRate: Int = 44100): PcmAudio = PcmAudio(sampleRate, 1, generate(name, sampleRate))

    /** Built-in sound bank. */
    fun soundBank(): Map<String, PcmAudio> {
        val names = listOf(
            "jump", "coin", "hit", "explosion", "laser", "powerup",
            "ui_click", "ui_hover", "footstep", "splash", "magic", "alarm"
        )
        val map = LinkedHashMap<String, PcmAudio>()
        for (n in names) map[n] = clip(n)
        return map
    }

    /** A simple looping ambient music bed (original procedural composition). */
    fun musicLoop(name: String = "ambient", sampleRate: Int = 44100, bars: Int = 4): PcmAudio {
        val frames = (sampleRate * 8L * bars).toInt()
        val out = FloatArray(frames)
        val rng = Random(0x5EED1234L)
        val root = 220f
        val scale = floatArrayOf(1f, 9f / 8f, 5f / 4f, 4f / 3f, 3f / 2f, 5f / 3f, 15f / 8f, 2f)
        val beat = 0.5f
        for (b in 0 until bars * 8) {
            val start = (b * beat * sampleRate).toInt()
            val noteFrames = (beat * sampleRate * 0.8f).toInt()
            val f = root * scale[rng.nextInt(scale.size)]
            for (i in 0 until noteFrames) {
                val idx = start + i
                if (idx >= frames) break
                val t = i.toFloat() / sampleRate
                val env = exp(-3f * t)
                out[idx] += (sin(2.0 * PI * f * t).toFloat() * 0.25f +
                    sin(2.0 * PI * f * 2 * t).toFloat() * 0.08f) * env
            }
        }
        // Gentle pad.
        for (i in out.indices) {
            val t = i.toFloat() / sampleRate
            out[i] += sin(2.0 * PI * (root / 2) * t).toFloat() * 0.06f
        }
        for (i in out.indices) out[i] = kotlin.math.tanh(out[i] * 0.8f)
        return PcmAudio(sampleRate, 1, out)
    }
}
