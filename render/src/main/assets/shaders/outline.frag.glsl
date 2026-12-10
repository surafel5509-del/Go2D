// Outline shader: samples neighbors and draws a silhouette border.
#ifdef GL_ES
precision mediump float;
#endif

uniform sampler2D u_texture;
uniform vec2 u_texel;         // 1 / texture size
uniform vec4 u_outlineColor;
uniform float u_outlineWidth; // pixels
uniform float u_filled;       // 1 = filled silhouette behind sprite

varying vec4 v_color;
varying vec2 v_texCoord;

void main() {
    vec4 center = texture2D(u_texture, v_texCoord) * v_color;

    float maxAlpha = 0.0;
    int radius = int(u_outlineWidth);
    for (int y = -4; y <= 4; y++) {
        for (int x = -4; x <= 4; x++) {
            if (abs(float(x)) > u_outlineWidth || abs(float(y)) > u_outlineWidth) continue;
            if (x == 0 && y == 0) continue;
            vec2 offset = vec2(float(x), float(y)) * u_texel;
            float a = texture2D(u_texture, v_texCoord + offset).a;
            maxAlpha = max(maxAlpha, a);
        }
    }

    vec4 color = center;
    if (maxAlpha > 0.1 && center.a < 0.5) {
        color = vec4(u_outlineColor.rgb, u_outlineColor.a * maxAlpha);
    } else if (u_filled > 0.5 && center.a < 0.01 && maxAlpha > 0.1) {
        color = vec4(u_outlineColor.rgb, u_outlineColor.a * 0.35);
    }

    if (color.a < 0.01) discard;
    gl_FragColor = color;
}
