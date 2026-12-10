package com.go2d.core

/** Engine-wide constants and version metadata. */
object Go2D {
    const val ENGINE_NAME = "Go2D"
    const val VERSION = "0.1.0"
    const val VERSION_CODE = 1
    const val COPYRIGHT = "Copyright (c) 2026 Go2D contributors"

    const val DEFAULT_FIXED_TIMESTEP = 1f / 60f
    const val MAX_PARTICLES = 4096
    const val MAX_LIGHTS = 64
    const val MAX_JOINTS = 256
    const val MAX_BODIES = 1024
    const val MAX_RENDER_LAYERS = 32
    const val MAX_VERTICES_PER_BATCH = 65535
    const val MAX_CONTACTS = 2048

    /** File format markers. */
    const val SCENE_EXTENSION = "go2d.scene"
    const val PREFAB_EXTENSION = "go2d.prefab"
    const val PROJECT_EXTENSION = "go2d.project"
    const val ASSET_DB_FILE = "assets.json"
    const val PROJECT_FILE = "project.json"
    const val SCRIPT_EXTENSION = "go2d.script"
    const val MATERIAL_EXTENSION = "go2d.material"
    const val ANIMATION_EXTENSION = "go2d.anim"
    const val PARTICLE_EXTENSION = "go2d.particle"
    const val SKELETON_EXTENSION = "go2d.skel"

    /** Physics default tuning. */
    const val DEFAULT_GRAVITY = -9.81f
    const val VELOCITY_ITERATIONS = 8
    const val POSITION_ITERATIONS = 3

    /** Supported import extensions. */
    val SUPPORTED_IMAGE_EXTENSIONS = listOf("png", "jpg", "jpeg", "webp", "svg", "bmp", "tga", "ktx", "astc", "etc1", "etc2")
    val SUPPORTED_AUDIO_EXTENSIONS = listOf("wav", "mp3", "ogg", "flac", "m4a", "aac")
    val SUPPORTED_FONT_EXTENSIONS = listOf("ttf", "otf")
    val SUPPORTED_VECTOR_EXTENSIONS = listOf("svg")
    val SUPPORTED_SCRIPT_EXTENSIONS = listOf("go2d.script", "json")

    fun banner(): String = buildString {
        appendLine("  ____  ___  ____  ")
        appendLine(" / ___|/ _ \\|  _ \\ ")
        appendLine("| |  _| | | | | | |")
        appendLine("| |_| | |_| | |_| |")
        appendLine(" \\____|\\___/|____/ ")
        appendLine("Go2D $VERSION - Android 2D Game Engine")
    }
}
