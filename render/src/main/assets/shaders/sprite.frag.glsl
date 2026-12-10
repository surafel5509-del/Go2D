// Go2D default sprite fragment shader
#ifdef GL_ES
precision mediump float;
#endif

uniform sampler2D u_texture;
uniform vec4 u_tint;

varying vec4 v_color;
varying vec2 v_texCoord;

void main() {
    vec4 tex = texture2D(u_texture, v_texCoord);
    vec4 color = tex * v_color * u_tint;
    if (color.a < 0.01) discard;
    gl_FragColor = color;
}
