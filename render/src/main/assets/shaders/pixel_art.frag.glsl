// Pixel-art shader: snaps UVs to a virtual pixel grid for crisp upscaling.
#ifdef GL_ES
precision mediump float;
#endif

uniform sampler2D u_texture;
uniform vec2 u_gridSize;      // virtual resolution, e.g. (256, 144)
uniform float u_outline;      // 1.0 = enable 1px dark outline
uniform vec4 u_outlineColor;

varying vec4 v_color;
varying vec2 v_texCoord;

void main() {
    vec2 pixel = 1.0 / u_gridSize;
    vec2 uv = floor(v_texCoord / pixel) * pixel + pixel * 0.5;
    vec4 color = texture2D(u_texture, uv) * v_color;

    if (u_outline > 0.5) {
        vec4 n = texture2D(u_texture, uv + vec2(0.0, pixel.y));
        vec4 s = texture2D(u_texture, uv - vec2(0.0, pixel.y));
        vec4 e = texture2D(u_texture, uv + vec2(pixel.x, 0.0));
        vec4 w = texture2D(u_texture, uv - vec2(pixel.x, 0.0));
        float neighborAlpha = max(max(n.a, s.a), max(e.a, w.a));
        if (color.a < 0.5 && neighborAlpha > 0.5) {
            color = u_outlineColor;
        }
    }

    if (color.a < 0.01) discard;
    gl_FragColor = color;
}
