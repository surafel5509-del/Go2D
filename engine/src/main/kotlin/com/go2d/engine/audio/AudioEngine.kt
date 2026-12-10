package com.go2d.engine.audio

import com.go2d.core.math.MathUtils
import com.go2d.core.math.Vector2

/** Audio mixer bus with volume/mute and parent routing. */
class AudioBus(
    var name: String,
    var volume: Float = 1f,
    var muted: Boolean = false
) {
    var parent: AudioBus? = null
    val children = ArrayList<AudioBus>()

    fun effectiveVolume(): Float {
        if (muted) return 0f
        val p = parent
        return volume * (p?.effectiveVolume() ?: 1f)
    }

    fun attachTo(parent: AudioBus): AudioBus {
        this.parent?.children?.remove(this)
        this.parent = parent
        parent.children.add(this)
        return this
    }
}

class AudioClip(
    var id: String,
    var name: String,
    var pcm: PcmAudio,
    var loop: Boolean = false,
    var category: String = "sfx"
) {
    val durationMs: Long get() = pcm.durationMs
}

class AudioOptions(
    var volume: Float = 1f,
    var pitch: Float = 1f,
    var pan: Float = 0f,
    var loop: Boolean = false,
    var busName: String = "master",
    var startTime: Float = 0f,
    var loopStart: Float = 0f,
    var loopEnd: Float = 0f,
    var positional: Boolean = false,
    var position: Vector2 = Vector2(),
    var minDistance: Float = 100f,
    var maxDistance: Float = 1000f,
    var spatialBlend: Float = 1f
)

class SoundVoice(
    val id: Long,
    val clip: AudioClip,
    var volume: Float = 1f,
    var pitch: Float = 1f,
    var pan: Float = 0f,
    var loop: Boolean = false,
    var busName: String = "master",
    var position: Vector2 = Vector2(),
    var minDistance: Float = 100f,
    var maxDistance: Float = 1000f,
    var spatialBlend: Float = 1f
) {
    var positionSeconds: Float = 0f
    var playing: Boolean = true
    var paused: Boolean = false
    var playCount: Int = 0
    var fadeVolume: Float = 1f
    var fadeSpeed: Float = 0f
}

class SoundHandle internal constructor(val id: Long) {
    internal var voice: SoundVoice? = null
    val isValid: Boolean get() = voice?.playing == true

    fun stop() { voice?.playing = false }
    fun pause() { voice?.paused = true }
    fun resume() { voice?.paused = false }
    fun setVolume(volume: Float) { voice?.volume = volume }
    fun setPitch(pitch: Float) { voice?.pitch = pitch.coerceIn(0.01f, 16f) }
    fun setPan(pan: Float) { voice?.pan = MathUtils.clamp(pan, -1f, 1f) }
}

interface AudioEngine {
    val buses: LinkedHashMap<String, AudioBus>
    fun initialize()
    fun dispose()
    fun loadWav(id: String, bytes: ByteArray): AudioClip?
    fun registerClip(clip: AudioClip)
    fun getClip(id: String): AudioClip?
    fun play(clipId: String, options: AudioOptions = AudioOptions()): SoundHandle?
    fun stop(handle: SoundHandle)
    fun stopAll()
    fun pauseAll()
    fun resumeAll()
    fun setMasterVolume(volume: Float)
    fun setBusVolume(busName: String, volume: Float)
    fun muteBus(busName: String, muted: Boolean)
    fun update(dt: Float, listenerPosition: Vector2 = Vector2())
    fun activeVoiceCount(): Int
    fun createBus(name: String, parent: String? = null): AudioBus
}

/**
 * Pure-Kotlin software audio engine: mixes all active voices into a float
 * buffer each update. Used for headless testing and as a reference mixer; the
 * Android backend uses AudioTrack/SoundPool.
 */
class SoftwareAudioEngine(
    val sampleRate: Int = 44100,
    val maxVoices: Int = 32,
    val bufferFrames: Int = 1024
) : AudioEngine {
    override val buses = LinkedHashMap<String, AudioBus>()
    val clips = LinkedHashMap<String, AudioClip>()
    val voices = ArrayList<SoundVoice>(maxVoices)
    var masterVolume: Float = 1f
        private set
    private var nextVoiceId = 1L
    private val mixBuffer: FloatArray = FloatArray(bufferFrames)

    init {
        val master = AudioBus("master", 1f)
        buses["master"] = master
        createBus("sfx", "master")
        createBus("music", "master")
        createBus("ui", "master")
    }

    override fun initialize() {}
    override fun dispose() { voices.clear(); clips.clear() }

    override fun createBus(name: String, parent: String?): AudioBus {
        val existing = buses[name]
        if (existing != null) return existing
        val parentBus = parent?.let { buses[it] }
        val bus = AudioBus(name, 1f).attachTo(parentBus ?: buses["master"]!!)
        buses[name] = bus
        return bus
    }

    override fun loadWav(id: String, bytes: ByteArray): AudioClip? {
        val pcm = WavCodec.decode(bytes) ?: return null
        val clip = AudioClip(id, id, pcm)
        clips[id] = clip
        return clip
    }

    override fun registerClip(clip: AudioClip) { clips[clip.id] = clip }

    override fun getClip(id: String): AudioClip? = clips[id]

    override fun play(clipId: String, options: AudioOptions): SoundHandle? {
        val clip = clips[clipId] ?: return null
        if (voices.count { it.playing } >= maxVoices) {
            // Steal the oldest non-music voice.
            val victim = voices.firstOrNull { it.playing && it.clip.category != "music" }
            victim?.playing = false
        }
        val voice = SoundVoice(
            nextVoiceId++, clip, options.volume, options.pitch, options.pan, options.loop,
            options.busName, options.position.clone(), options.minDistance, options.maxDistance, options.spatialBlend
        )
        voice.positionSeconds = options.startTime
        voices.add(voice)
        val handle = SoundHandle(voice.id)
        handle.voice = voice
        return handle
    }

    override fun stop(handle: SoundHandle) {
        handle.voice?.playing = false
        handle.voice = null
    }

    override fun stopAll() { voices.forEach { it.playing = false }; voices.clear() }
    override fun pauseAll() { voices.forEach { it.paused = true } }
    override fun resumeAll() { voices.forEach { it.paused = false } }

    override fun setMasterVolume(volume: Float) { masterVolume = MathUtils.clamp01(volume) }

    override fun setBusVolume(busName: String, volume: Float) {
        buses[busName]?.volume = MathUtils.clamp01(volume)
    }

    override fun muteBus(busName: String, muted: Boolean) {
        buses[busName]?.muted = muted
    }

    override fun activeVoiceCount(): Int = voices.count { it.playing }

    override fun update(dt: Float, listenerPosition: Vector2) {
        val finished = ArrayList<SoundVoice>()
        for (voice in voices) {
            if (!voice.playing) { finished.add(voice); continue }
            if (voice.paused) continue
            val speed = voice.pitch
            voice.positionSeconds += dt * speed
            val duration = voice.clip.pcm.durationMs / 1000f
            if (voice.positionSeconds >= duration) {
                if (voice.loop) {
                    voice.positionSeconds %= duration
                    voice.playCount++
                } else {
                    voice.playing = false
                    finished.add(voice)
                }
            }
            // Spatial attenuation.
            if (voice.spatialBlend > 0f) {
                val dist = voice.position.distance(listenerPosition)
                val atten = MathUtils.clamp01(1f - (dist - voice.minDistance) / (voice.maxDistance - voice.minDistance))
                voice.fadeVolume = MathUtils.lerp(1f, atten, voice.spatialBlend)
            } else {
                voice.fadeVolume = 1f
            }
        }
        if (finished.isNotEmpty()) voices.removeAll(finished.toSet())
    }

    /** Renders all active voices into [target] (mono, interleaved if stereo=1). */
    fun render(target: FloatArray) {
        java.util.Arrays.fill(target, 0f)
        val frames = target.size
        for (voice in voices) {
            if (!voice.playing || voice.paused) continue
            val bus = buses[voice.busName] ?: buses["master"]!!
            val busVolume = bus.effectiveVolume()
            if (busVolume <= 0f) continue
            val pcm = voice.clip.pcm
            val channels = pcm.channels.coerceAtLeast(1)
            val gain = voice.volume * voice.fadeVolume * busVolume * masterVolume
            val panLeft = MathUtils.clamp01(1f - voice.pan)
            val panRight = MathUtils.clamp01(1f + voice.pan)
            var pos = (voice.positionSeconds * pcm.sampleRate).toInt() * channels
            for (i in 0 until frames) {
                if (pos >= pcm.samples.size) {
                    if (voice.loop) pos %= pcm.samples.size else break
                }
                if (channels == 1) {
                    target[i] += pcm.samples[pos] * gain
                } else {
                    target[i] += (pcm.samples[pos] * panLeft + pcm.samples[pos + 1] * panRight) * 0.5f * gain
                }
                pos += channels
            }
        }
        // Soft limiter.
        for (i in target.indices) target[i] = kotlin.math.tanh(target[i])
    }

    /** Renders a fixed number of frames into a new buffer (testing/tools). */
    fun renderFrames(frames: Int): FloatArray {
        val out = FloatArray(frames)
        render(out)
        return out
    }

    fun stats(): String = "AudioEngine(voices=${activeVoiceCount()}/${voices.size}, clips=${clips.size}, buses=${buses.size})"
}
