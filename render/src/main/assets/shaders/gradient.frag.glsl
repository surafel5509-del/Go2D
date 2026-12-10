// Gradient shader: two-stop gradient fill tinted by the sprite mask.
#ifdef GL_ES
precision mediump float;
#endif

uniform sampler2D u_texture;
uniform vec4 u_colorA;
uniform vec4 u_colorB;
uniform float u_angle;      // radians
uniform float u_offset;     // -1..1 shift

varying vec4 v_color;
varying vec2 v_texCoord;

void main() {
    vec2 dir = vec2(cos(u_angle), sin(u_angle));
    float t = dot(v_texCoord - 0.5, dir) + 0.5 + u_offset;
    t = clamp(t, 0.0, 1.0);
    vec4 grad = mix(u_colorA, u_colorB, t);

    vec4 mask = texture2D(u_texture, v_texCoord);
    vec4 color = mask * grad * v_color;
    if (color.a < 0.01) discard;
    gl_FragColor = color;
}
