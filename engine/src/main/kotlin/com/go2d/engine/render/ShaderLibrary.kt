package com.go2d.engine.render

/**
 * Built-in shader library. All shaders are written in GLSL ES 1.00, which
 * compiles on both OpenGL ES 2.0 and 3.0, giving the required GLES3 pipeline
 * with a GLES2 fallback.
 *
 * Shared vertex stage:
 *   attributes a_pos(vec2), a_uv(vec2), a_color(vec4)
 *   uniform   u_viewProj(mat3)
 */
object ShaderLibrary {

    const val SPRITE_VERTEX = """
precision mediump float;
attribute vec2 a_pos;
attribute vec2 a_uv;
attribute vec4 a_color;
uniform mat3 u_viewProj;
varying vec2 v_uv;
varying vec4 v_color;
void main() {
    vec3 p = u_viewProj * vec3(a_pos, 1.0);
    gl_Position = vec4(p.xy, 0.0, 1.0);
    v_uv = a_uv;
    v_color = a_color;
}
"""

    const val SPRITE_FRAGMENT = """
precision mediump float;
varying vec2 v_uv;
varying vec4 v_color;
uniform sampler2D u_texture;
uniform vec4 u_tint;
uniform float u_opacity;
uniform vec3 u_emission;
void main() {
    vec4 tex = texture2D(u_texture, v_uv);
    vec4 c = tex * v_color * u_tint;
    c.a *= u_opacity;
    c.rgb += u_emission * tex.rgb;
    gl_FragColor = c;
}
"""

    private const val NOISE_GLSL = """
float g2d_hash(vec2 p) {
    p = fract(p * vec2(123.34, 456.21));
    p += dot(p, p + 45.32);
    return fract(p.x * p.y);
}
float g2d_noise(vec2 p) {
    vec2 i = floor(p);
    vec2 f = fract(p);
    vec2 u = f * f * (3.0 - 2.0 * f);
    float a = g2d_hash(i);
    float b = g2d_hash(i + vec2(1.0, 0.0));
    float c = g2d_hash(i + vec2(0.0, 1.0));
    float d = g2d_hash(i + vec2(1.0, 1.0));
    return mix(mix(a, b, u.x), mix(c, d, u.x), u.y);
}
float g2d_fbm(vec2 p) {
    float v = 0.0;
    float a = 0.5;
    for (int i = 0; i < 4; i++) {
        v += a * g2d_noise(p);
        p *= 2.02;
        a *= 0.5;
    }
    return v;
}
"""

    val presets: List<ShaderPreset> by lazy { buildPresets() }

    private val byId = LinkedHashMap<String, ShaderPreset>()
    private val byCategory = LinkedHashMap<String, MutableList<ShaderPreset>>()

    fun get(id: String): ShaderPreset? {
        if (byId.isEmpty()) rebuildIndex()
        return byId[id]
    }

    fun byCategory(category: String): List<ShaderPreset> {
        if (byCategory.isEmpty()) rebuildIndex()
        return byCategory[category]?.toList() ?: emptyList()
    }

    fun categories(): List<String> {
        if (byCategory.isEmpty()) rebuildIndex()
        return byCategory.keys.toList()
    }

    fun all(): List<ShaderPreset> {
        if (byId.isEmpty()) rebuildIndex()
        return byId.values.toList()
    }

    private fun rebuildIndex() {
        byId.clear()
        byCategory.clear()
        for (p in presets) {
            byId[p.id] = p
            byCategory.getOrPut(p.category) { ArrayList() }.add(p)
        }
    }

    private fun preset(
        id: String, name: String, category: String, description: String,
        fragment: String, uniforms: List<String> = listOf("u_texture", "u_tint", "u_opacity", "u_emission"),
        tags: List<String> = emptyList()
    ) = ShaderPreset(id, name, category, description, SPRITE_VERTEX, fragment, uniforms, tags)

    private fun buildPresets(): List<ShaderPreset> = listOf(
        preset(
            "sprite", "Default Sprite", "Core",
            "Textured sprite with tint, opacity and additive emission.",
            SPRITE_FRAGMENT
        ),
        preset(
            "pixel_art", "Pixel Art", "Stylized",
            "Nearest-neighbour sampling plus screen-space pixelation for crisp retro sprites.",
            """
precision mediump float;
varying vec2 v_uv;
varying vec4 v_color;
uniform sampler2D u_texture;
uniform vec4 u_tint;
uniform float u_opacity;
uniform vec3 u_emission;
uniform vec2 u_screenSize;
uniform float u_pixelSize;
void main() {
    vec2 pixel = u_pixelSize / max(u_screenSize, vec2(1.0, 1.0));
    vec2 uv = (floor(v_uv / pixel) + 0.5) * pixel;
    vec4 tex = texture2D(u_texture, uv);
    vec4 c = tex * v_color * u_tint;
    c.a *= u_opacity;
    c.rgb += u_emission * tex.rgb;
    gl_FragColor = c;
}
""",
            listOf("u_texture", "u_tint", "u_opacity", "u_emission", "u_screenSize", "u_pixelSize"),
            listOf("retro", "pixel")
        ),
        preset(
            "water", "Water", "Nature",
            "Animated sine ripple distortion with depth-tinted refraction.",
            """
precision mediump float;
varying vec2 v_uv;
varying vec4 v_color;
uniform sampler2D u_texture;
uniform vec4 u_tint;
uniform float u_opacity;
uniform float u_time;
void main() {
    vec2 uv = v_uv;
    uv.x += sin(uv.y * 18.0 + u_time * 2.2) * 0.022;
    uv.y += cos(uv.x * 14.0 + u_time * 1.7) * 0.018;
    vec4 tex = texture2D(u_texture, uv);
    float depth = smoothstep(0.0, 1.0, v_uv.y);
    vec3 shallow = vec3(0.25, 0.72, 0.85);
    vec3 deep = vec3(0.02, 0.18, 0.42);
    vec3 water = mix(shallow, deep, depth);
    float sparkle = sin((uv.x + uv.y) * 60.0 + u_time * 3.0) * 0.5 + 0.5;
    vec4 c = tex * v_color * u_tint;
    c.rgb = mix(c.rgb, water, 0.55) + sparkle * 0.05;
    c.a *= u_opacity;
    gl_FragColor = c;
}
""",
            listOf("u_texture", "u_tint", "u_opacity", "u_time"),
            listOf("animated", "nature")
        ),
        preset(
            "fire", "Fire", "Stylized",
            "Procedural fbm flame with animated noise and heat color ramp.",
            """
precision mediump float;
varying vec2 v_uv;
varying vec4 v_color;
uniform sampler2D u_texture;
uniform vec4 u_tint;
uniform float u_opacity;
uniform float u_time;
$NOISE_GLSL
void main() {
    vec2 uv = v_uv;
    uv.y -= u_time * 0.9;
    float n = g2d_fbm(uv * vec2(4.0, 3.0) + vec2(0.0, -u_time * 0.7));
    float flame = smoothstep(0.15, 0.9, n) * (1.0 - v_uv.y * 0.7);
    vec3 ramp = mix(vec3(0.9, 0.15, 0.02), vec3(1.0, 0.75, 0.1), flame);
    ramp = mix(ramp, vec3(1.0, 0.98, 0.6), smoothstep(0.75, 1.0, flame));
    vec4 tex = texture2D(u_texture, v_uv);
    vec4 c = tex * v_color * u_tint;
    c.rgb = mix(c.rgb, ramp, 0.85);
    c.a *= u_opacity * smoothstep(0.0, 0.25, flame);
    gl_FragColor = c;
}
""",
            listOf("u_texture", "u_tint", "u_opacity", "u_time"),
            listOf("animated", "fx")
        ),
        preset(
            "dissolve", "Dissolve", "Stylized",
            "Noise-threshold dissolve with glowing burn edges.",
            """
precision mediump float;
varying vec2 v_uv;
varying vec4 v_color;
uniform sampler2D u_texture;
uniform vec4 u_tint;
uniform float u_opacity;
uniform float u_progress;
$NOISE_GLSL
void main() {
    vec4 tex = texture2D(u_texture, v_uv);
    float n = g2d_noise(v_uv * 6.0);
    float cut = smoothstep(u_progress - 0.08, u_progress + 0.02, n);
    vec4 c = tex * v_color * u_tint;
    float edge = smoothstep(u_progress - 0.16, u_progress, n) * (1.0 - cut);
    c.rgb += vec3(1.0, 0.45, 0.1) * edge * 1.4;
    c.a *= u_opacity * cut;
    gl_FragColor = c;
}
""",
            listOf("u_texture", "u_tint", "u_opacity", "u_progress"),
            listOf("fx", "transition")
        ),
        preset(
            "outline", "Outline", "Stylized",
            "Sobel-style edge detection that adds a colored outline.",
            """
precision mediump float;
varying vec2 v_uv;
varying vec4 v_color;
uniform sampler2D u_texture;
uniform vec4 u_tint;
uniform float u_opacity;
uniform vec2 u_texelSize;
uniform vec4 u_outlineColor;
uniform float u_outlineWidth;
void main() {
    vec4 c = texture2D(u_texture, v_uv) * v_color * u_tint;
    float w = max(u_outlineWidth, 0.0);
    float a = c.a;
    a = max(a, texture2D(u_texture, v_uv + vec2(u_texelSize.x * w, 0.0)).a);
    a = max(a, texture2D(u_texture, v_uv - vec2(u_texelSize.x * w, 0.0)).a);
    a = max(a, texture2D(u_texture, v_uv + vec2(0.0, u_texelSize.y * w)).a);
    a = max(a, texture2D(u_texture, v_uv - vec2(0.0, u_texelSize.y * w)).a);
    vec3 rgb = mix(u_outlineColor.rgb, c.rgb, step(0.01, c.a));
    gl_FragColor = vec4(rgb, a * u_opacity);
}
""",
            listOf("u_texture", "u_tint", "u_opacity", "u_texelSize", "u_outlineColor", "u_outlineWidth"),
            listOf("outline", "ui")
        ),
        preset(
            "glow", "Glow", "Post FX",
            "9-tap radial glow bloom. Used as a post-process or additive sprite shader.",
            """
precision mediump float;
varying vec2 v_uv;
varying vec4 v_color;
uniform sampler2D u_texture;
uniform vec4 u_tint;
uniform float u_opacity;
uniform vec2 u_texelSize;
uniform float u_radius;
uniform vec3 u_glowColor;
void main() {
    vec3 acc = vec3(0.0);
    float total = 0.0;
    for (int x = -2; x <= 2; x++) {
        for (int y = -2; y <= 2; y++) {
            vec2 off = vec2(float(x), float(y)) * u_texelSize * u_radius;
            float w = 1.0 / (1.0 + float(x * x + y * y));
            acc += texture2D(u_texture, v_uv + off).rgb * w;
            total += w;
        }
    }
    vec3 blurred = acc / total;
    vec4 c = texture2D(u_texture, v_uv) * v_color * u_tint;
    c.rgb = mix(c.rgb, blurred * u_glowColor * 1.6, 0.65);
    c.a *= u_opacity;
    gl_FragColor = c;
}
""",
            listOf("u_texture", "u_tint", "u_opacity", "u_texelSize", "u_radius", "u_glowColor"),
            listOf("glow", "bloom")
        ),
        preset(
            "distortion", "Distortion", "Post FX",
            "Heat-haze style UV distortion driven by scrolling noise.",
            """
precision mediump float;
varying vec2 v_uv;
varying vec4 v_color;
uniform sampler2D u_texture;
uniform vec4 u_tint;
uniform float u_opacity;
uniform float u_time;
uniform vec2 u_distortion;
$NOISE_GLSL
void main() {
    vec2 uv = v_uv;
    float n1 = g2d_noise(uv * 8.0 + vec2(u_time * 0.6, -u_time * 0.4));
    float n2 = g2d_noise(uv * 8.0 + vec2(-u_time * 0.5, u_time * 0.7) + 3.1);
    uv += (vec2(n1, n2) - 0.5) * u_distortion;
    vec4 c = texture2D(u_texture, uv) * v_color * u_tint;
    c.a *= u_opacity;
    gl_FragColor = c;
}
""",
            listOf("u_texture", "u_tint", "u_opacity", "u_time", "u_distortion"),
            listOf("heat", "fx")
        ),
        preset(
            "crt", "Retro CRT", "Post FX",
            "Curvature, scanlines, chromatic aberration and vignette.",
            """
precision mediump float;
varying vec2 v_uv;
varying vec4 v_color;
uniform sampler2D u_texture;
uniform vec4 u_tint;
uniform float u_opacity;
uniform float u_time;
uniform vec2 u_screenSize;
uniform float u_curvature;
uniform float u_scanline;
void main() {
    vec2 uv = v_uv;
    vec2 cc = uv - 0.5;
    float r2 = dot(cc, cc);
    uv = uv + cc * r2 * u_curvature;
    if (uv.x < 0.0 || uv.x > 1.0 || uv.y < 0.0 || uv.y > 1.0) {
        gl_FragColor = vec4(0.0, 0.0, 0.0, 1.0);
        return;
    }
    vec2 off = vec2(0.0015, 0.0);
    float rr = texture2D(u_texture, uv + off).r;
    float gg = texture2D(u_texture, uv).g;
    float bb = texture2D(u_texture, uv - off).b;
    vec3 col = vec3(rr, gg, bb);
    float scan = sin(uv.y * u_screenSize.y * 3.14159) * 0.5 + 0.5;
    col *= mix(1.0, scan, u_scanline);
    float vig = smoothstep(0.85, 0.35, length(cc));
    col *= mix(0.55, 1.0, vig);
    col *= 0.96 + 0.04 * sin(u_time * 60.0);
    gl_FragColor = vec4(col * v_color.rgb * u_tint.rgb, v_color.a * u_tint.a * u_opacity);
}
""",
            listOf("u_texture", "u_tint", "u_opacity", "u_time", "u_screenSize", "u_curvature", "u_scanline"),
            listOf("retro", "post")
        ),
        preset(
            "gradient", "Gradient", "Core",
            "Two-color vertical gradient with optional time animation.",
            """
precision mediump float;
varying vec2 v_uv;
varying vec4 v_color;
uniform vec4 u_colorA;
uniform vec4 u_colorB;
uniform float u_opacity;
uniform float u_time;
void main() {
    float t = clamp(v_uv.y + sin(u_time * 0.8) * 0.08, 0.0, 1.0);
    vec4 c = mix(u_colorA, u_colorB, t);
    gl_FragColor = vec4(c.rgb, c.a * v_color.a * u_opacity);
}
""",
            listOf("u_colorA", "u_colorB", "u_opacity", "u_time"),
            listOf("ui", "background")
        ),
        preset(
            "lighting", "2D Lighting", "Lighting",
            "Normal-mapped 2D lighting with up to 8 point/spot lights and shadows.",
            """
precision mediump float;
varying vec2 v_uv;
varying vec4 v_color;
uniform sampler2D u_texture;
uniform sampler2D u_normalMap;
uniform vec4 u_tint;
uniform float u_opacity;
uniform vec3 u_ambient;
uniform int u_lightCount;
uniform vec3 u_lightPos[8];
uniform vec3 u_lightColor[8];
uniform float u_lightRange[8];
uniform float u_lightIntensity[8];
uniform vec2 u_lightDir[8];
uniform float u_lightCone[8];
void main() {
    vec4 tex = texture2D(u_texture, v_uv);
    vec3 normal = texture2D(u_normalMap, v_uv).xyz * 2.0 - 1.0;
    vec3 lighting = u_ambient;
    for (int i = 0; i < 8; i++) {
        if (i >= u_lightCount) break;
        vec2 toLight = u_lightPos[i].xy - v_uv;
        float dist = length(toLight);
        vec2 dir = toLight / max(dist, 0.0001);
        float atten = clamp(1.0 - dist / max(u_lightRange[i], 0.0001), 0.0, 1.0);
        atten *= atten;
        float cone = 1.0;
        if (u_lightCone[i] < 1.0) {
            float facing = dot(-dir, normalize(u_lightDir[i]));
            cone = smoothstep(1.0 - u_lightCone[i], 1.0 - u_lightCone[i] + 0.15, facing);
        }
        float ndl = max(dot(normal, normalize(u_lightPos[i].z * vec3(0.0, 0.0, 1.0) + vec3(0.0, 0.0, 1.0))), 0.0);
        lighting += u_lightColor[i] * u_lightIntensity[i] * atten * cone * ndl;
    }
    vec3 rgb = tex.rgb * v_color.rgb * u_tint.rgb * lighting;
    gl_FragColor = vec4(rgb, tex.a * v_color.a * u_tint.a * u_opacity);
}
""",
            listOf("u_texture", "u_normalMap", "u_tint", "u_opacity", "u_ambient", "u_lightCount",
                "u_lightPos[0]", "u_lightColor[0]", "u_lightRange[0]", "u_lightIntensity[0]",
                "u_lightDir[0]", "u_lightCone[0]"),
            listOf("lighting", "normal")
        ),
        preset(
            "parallax_clouds", "Parallax Clouds", "Nature",
            "Soft scrolling cloud/noise layer used by parallax backgrounds.",
            """
precision mediump float;
varying vec2 v_uv;
varying vec4 v_color;
uniform sampler2D u_texture;
uniform vec4 u_tint;
uniform float u_opacity;
uniform float u_time;
uniform float u_scroll;
$NOISE_GLSL
void main() {
    vec2 uv = v_uv + vec2(u_scroll, 0.0);
    float n = g2d_fbm(uv * 3.0 + vec2(u_time * 0.02, 0.0));
    float clouds = smoothstep(0.45, 0.85, n);
    vec4 tex = texture2D(u_texture, v_uv);
    vec3 col = mix(u_tint.rgb * 0.4, vec3(1.0), clouds);
    float a = clouds * u_opacity * tex.a;
    gl_FragColor = vec4(col * v_color.rgb, a * v_color.a);
}
""",
            listOf("u_texture", "u_tint", "u_opacity", "u_time", "u_scroll"),
            listOf("background", "nature")
        ),
        preset(
            "unlit", "Unlit", "Core",
            "Plain texture pass-through with no lighting or tint math.",
            """
precision mediump float;
varying vec2 v_uv;
varying vec4 v_color;
uniform sampler2D u_texture;
uniform vec4 u_tint;
uniform float u_opacity;
void main() {
    vec4 tex = texture2D(u_texture, v_uv);
    gl_FragColor = vec4(tex.rgb * u_tint.rgb, tex.a * u_tint.a * u_opacity) * v_color;
}
"""
        ),
        preset(
            "additive", "Additive", "Core",
            "Additive blend sprite for glows, beams and energy effects.",
            """
precision mediump float;
varying vec2 v_uv;
varying vec4 v_color;
uniform sampler2D u_texture;
uniform vec4 u_tint;
uniform float u_opacity;
uniform float u_emission;
void main() {
    vec4 tex = texture2D(u_texture, v_uv);
    vec3 rgb = tex.rgb * u_tint.rgb * (1.0 + u_emission);
    gl_FragColor = vec4(rgb * v_color.rgb, tex.a * u_tint.a * u_opacity) * v_color;
}
"""
        ),
        preset(
            "blur", "Gaussian Blur", "Post",
            "Separable Gaussian blur used by post-processing effects.",
            """
precision mediump float;
varying vec2 v_uv;
varying vec4 v_color;
uniform sampler2D u_texture;
uniform float u_radius;
uniform float u_texelSize;
void main() {
    vec2 step = vec2(u_texelSize * u_radius, 0.0);
    vec4 sum = texture2D(u_texture, v_uv) * 0.227027;
    sum += texture2D(u_texture, v_uv + step * 1.3846153) * 0.3162162;
    sum += texture2D(u_texture, v_uv - step * 1.3846153) * 0.3162162;
    sum += texture2D(u_texture, v_uv + step * 3.2307692) * 0.0702703;
    sum += texture2D(u_texture, v_uv - step * 3.2307692) * 0.0702703;
    gl_FragColor = sum * v_color;
}
""",
            listOf("u_texture", "u_tint", "u_opacity", "u_radius", "u_texelSize"),
            listOf("post", "blur")
        ),
        preset(
            "bloom", "Bloom", "Post",
            "Bright-pass bloom with threshold and intensity control.",
            """
precision mediump float;
varying vec2 v_uv;
varying vec4 v_color;
uniform sampler2D u_texture;
uniform float u_threshold;
uniform float u_intensity;
uniform float u_radius;
void main() {
    vec3 c = texture2D(u_texture, v_uv).rgb;
    float br = max(max(c.r, c.g), c.b);
    float knee = max(br - u_threshold, 0.0);
    vec3 glow = c * (knee * u_intensity) / max(br, 0.0001);
    gl_FragColor = vec4(glow * u_radius, 1.0) * v_color;
}
""",
            listOf("u_texture", "u_tint", "u_opacity", "u_threshold", "u_intensity", "u_radius"),
            listOf("post", "bloom")
        ),
        preset(
            "post", "Post Base", "Post",
            "Copies the current frame buffer through a full-screen quad.",
            """
precision mediump float;
varying vec2 v_uv;
varying vec4 v_color;
uniform sampler2D u_texture;
uniform vec4 u_tint;
uniform float u_opacity;
void main() {
    vec4 tex = texture2D(u_texture, v_uv);
    gl_FragColor = vec4(tex.rgb * u_tint.rgb, tex.a * u_opacity) * v_color;
}
""",
            listOf("u_texture", "u_tint", "u_opacity"),
            listOf("post", "utility")
        ),
        preset(
            "fxaa", "FXAA", "Post",
            "Fast approximate anti-aliasing for the final image.",
            """
precision mediump float;
varying vec2 v_uv;
varying vec4 v_color;
uniform sampler2D u_texture;
uniform float u_texelSize;
void main() {
    vec2 px = vec2(u_texelSize);
    vec3 rgbnw = texture2D(u_texture, v_uv + vec2(-1.0, -1.0) * px).rgb;
    vec3 rgbne = texture2D(u_texture, v_uv + vec2(1.0, -1.0) * px).rgb;
    vec3 rgbsw = texture2D(u_texture, v_uv + vec2(-1.0, 1.0) * px).rgb;
    vec3 rgbse = texture2D(u_texture, v_uv + vec2(1.0, 1.0) * px).rgb;
    vec3 rgbm = texture2D(u_texture, v_uv).rgb;
    vec3 luma = vec3(0.299, 0.587, 0.114);
    float lnw = dot(rgbnw, luma); float lne = dot(rgbne, luma);
    float lsw = dot(rgbsw, luma); float lse = dot(rgbse, luma);
    float lm = dot(rgbm, luma);
    float lmin = min(lm, min(min(lnw, lne), min(lsw, lse)));
    float lmax = max(lm, max(max(lnw, lne), max(lsw, lse)));
    vec2 dir = vec2(-((lnw + lne) - (lsw + lse)), ((lnw + lsw) - (lne + lse)));
    float dirReduce = max((lnw + lne + lsw + lse) * 0.03125, 0.0078125);
    float rcp = 1.0 / (min(abs(dir.x), abs(dir.y)) + dirReduce);
    vec2 uv = clamp(dir * rcp, -8.0, 8.0);
    vec3 a = 0.5 * (texture2D(u_texture, v_uv + uv * vec2(-1.0, -1.0) * px).rgb +
        texture2D(u_texture, v_uv + uv * vec2(1.0, 1.0) * px).rgb);
    vec3 b = a * 0.5 + 0.25 * (texture2D(u_texture, v_uv + uv * vec2(-1.0, 1.0) * px).rgb +
        texture2D(u_texture, v_uv + uv * vec2(1.0, -1.0) * px).rgb);
    float lb = dot(b, luma);
    gl_FragColor = vec4((lb < lmin || lb > lmax) ? a : b, 1.0) * v_color;
}
""",
            listOf("u_texture", "u_tint", "u_opacity", "u_texelSize"),
            listOf("post", "aa")
        ),
        preset(
            "noise", "Noise", "Stylized",
            "Procedural value noise / fbm sampler for shaders.",
            """
precision mediump float;
varying vec2 v_uv;
varying vec4 v_color;
uniform sampler2D u_texture;
uniform vec4 u_tint;
uniform float u_opacity;
uniform float u_scale;
uniform float u_seed;
$NOISE_GLSL
void main() {
    float n = g2d_fbm(v_uv * u_scale + u_seed);
    vec3 col = u_tint.rgb * n;
    float a = u_opacity * (0.35 + 0.65 * n) * texture2D(u_texture, v_uv).a;
    gl_FragColor = vec4(col * v_color.rgb, a * v_color.a);
}
""",
            listOf("u_texture", "u_tint", "u_opacity", "u_scale", "u_seed"),
            listOf("noise", "procedural")
        )
    )

    /** Returns the default sprite shader program. */
    fun spriteProgram(): ShaderProgram = get("sprite")!!.toProgram()
}
