// Retro CRT shader: scanlines, barrel-ish vignette, chromatic aberration.
#ifdef GL_ES
precision mediump float;
#endif

uniform sampler2D u_texture;
uniform vec2 u_resolution;
uniform float u_time;
uniform float u_scanlineIntensity;
uniform float u_aberration;
uniform float u_flicker;

varying vec4 v_color;
varying vec2 v_texCoord;

void main() {
    vec2 uv = v_texCoord;

    // Slight barrel distortion toward corners.
    vec2 center = uv - 0.5;
    float r2 = dot(center, center);
    uv = center * (1.0 + r2 * 0.12) + 0.5;

    if (uv.x < 0.0 || uv.x > 1.0 || uv.y < 0.0 || uv.y > 1.0) {
        gl_FragColor = vec4(0.0, 0.0, 0.0, 1.0);
        return;
    }

    // Chromatic aberration: shift R/B channels horizontally.
    float shift = u_aberration / u_resolution.x;
    float r = texture2D(u_texture, uv + vec2(shift, 0.0)).r;
    float g = texture2D(u_texture, uv).g;
    float b = texture2D(u_texture, uv - vec2(shift, 0.0)).b;
    float a = texture2D(u_texture, uv).a;

    vec4 color = vec4(r, g, b, a) * v_color;

    // Scanlines.
    float scan = sin(uv.y * u_resolution.y * 3.14159) * 0.5 + 0.5;
    color.rgb *= 1.0 - scan * u_scanlineIntensity;

    // Subtle flicker.
    color.rgb *= 1.0 - u_flicker * 0.04 * sin(u_time * 60.0);

    // Corner darkening.
    color.rgb *= 1.0 - r2 * 0.6;

    if (color.a < 0.01) discard;
    gl_FragColor = color;
}
