// Separable gaussian blur (9-tap).
#ifdef GL_ES
precision mediump float;
#endif

uniform sampler2D u_texture;
uniform vec2 u_direction;   // (1,0) horizontal or (0,1) vertical, scaled by texel
uniform float u_radius;

varying vec2 v_texCoord;

void main() {
    vec2 texel = u_direction / 512.0 * u_radius;
    vec4 sum = texture2D(u_texture, v_texCoord) * 0.227027;
    sum += texture2D(u_texture, v_texCoord + texel * 1.3846153) * 0.3162162;
    sum += texture2D(u_texture, v_texCoord - texel * 1.3846153) * 0.3162162;
    sum += texture2D(u_texture, v_texCoord + texel * 3.2307692) * 0.0702702;
    sum += texture2D(u_texture, v_texCoord - texel * 3.2307692) * 0.0702702;
    gl_FragColor = sum;
}
