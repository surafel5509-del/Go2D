// Glow shader: additive halo around the sprite silhouette.
#ifdef GL_ES
precision mediump float;
#endif

uniform sampler2D u_texture;
uniform vec2 u_texel;
uniform vec4 u_glowColor;
uniform float u_glowRadius;   // pixels
uniform float u_glowIntensity;

varying vec4 v_color;
varying vec2 v_texCoord;

void main() {
    vec4 center = texture2D(u_texture, v_texCoord) * v_color;

    // Accumulate neighbor alpha for halo.
    float halo = 0.0;
    const int STEPS = 8;
    for (int i = 0; i < STEPS; i++) {
        float t = float(i) / float(STEPS);
        float angle = t * 6.2831853;
        vec2 dir = vec2(cos(angle), sin(angle)) * u_texel * u_glowRadius;
        halo += texture2D(u_texture, v_texCoord + dir).a;
        halo += texture2D(u_texture, v_texCoord + dir * 0.5).a;
    }
    halo /= float(STEPS) * 2.0;

    vec4 glow = u_glowColor * halo * u_glowIntensity;
    vec4 color = center + glow * (1.0 - center.a);

    if (color.a < 0.01) discard;
    gl_FragColor = color;
}
