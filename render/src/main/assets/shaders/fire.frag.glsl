// Fire shader: scrolling noise + heat gradient.
#ifdef GL_ES
precision mediump float;
#endif

uniform sampler2D u_texture;
uniform float u_time;
uniform vec4 u_hotColor;
uniform vec4 u_midColor;
uniform vec4 u_coldColor;

varying vec4 v_color;
varying vec2 v_texCoord;

// Cheap value noise.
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
    vec2 uv = v_texCoord;
    // Fire rises: scroll noise downward over time.
    float n = noise(vec2(uv.x * 6.0, uv.y * 4.0 - u_time * 2.5));
    n += noise(vec2(uv.x * 12.0 + 5.0, uv.y * 8.0 - u_time * 4.0)) * 0.5;
    n /= 1.5;

    float heat = clamp((1.0 - uv.y) * n * 1.6, 0.0, 1.0);
    vec4 fire = mix(u_coldColor, u_midColor, smoothstep(0.0, 0.5, heat));
    fire = mix(fire, u_hotColor, smoothstep(0.5, 1.0, heat));

    vec4 tex = texture2D(u_texture, uv);
    vec4 color = tex * fire * v_color;
    color.a *= smoothstep(0.0, 0.15, heat);
    if (color.a < 0.01) discard;
    gl_FragColor = color;
}
