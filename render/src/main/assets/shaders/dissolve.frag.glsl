// Dissolve shader: erodes the sprite along animated noise.
#ifdef GL_ES
precision mediump float;
#endif

uniform sampler2D u_texture;
uniform float u_time;
uniform float u_progress;     // 0 = intact, 1 = fully dissolved
uniform vec4 u_edgeColor;     // glowing burn edge
uniform float u_edgeWidth;

varying vec4 v_color;
varying vec2 v_texCoord;

float hash(vec2 p) {
    return fract(sin(dot(p, vec2(127.1, 311.7))) * 43758.5453);
}

float noise(vec2 p) {
    vec2 i = floor(p);
    vec2 f = fract(p);
    f = f * f * (3.0 - 2.0 * f);
    return mix(
        mix(hash(i), hash(i + vec2(1.0, 0.0)), f.x),
        mix(hash(i + vec2(0.0, 1.0)), hash(i + vec2(1.0, 1.0)), f.x),
        f.y
    );
}

void main() {
    vec4 tex = texture2D(u_texture, v_texCoord);
    float n = noise(v_texCoord * 8.0);

    float threshold = u_progress;
    if (n < threshold) discard;

    // Burn edge just above the dissolve threshold.
    float edge = smoothstep(threshold, threshold + u_edgeWidth, n);
    vec4 color = tex * v_color;
    color.rgb = mix(u_edgeColor.rgb, color.rgb, edge);
    color.a *= smoothstep(threshold, threshold + u_edgeWidth * 0.5, n);

    if (color.a < 0.01) discard;
    gl_FragColor = color;
}
