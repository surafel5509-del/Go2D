// Water shader vertex: wave displacement along Y.
attribute vec4 a_position;
attribute vec4 a_color;
attribute vec2 a_texCoord0;

uniform mat4 u_projTrans;
uniform float u_time;
uniform float u_amplitude;
uniform float u_frequency;

varying vec4 v_color;
varying vec2 v_texCoord;
varying float v_wave;

void main() {
    v_color = a_color;
    v_texCoord = a_texCoord0;
    vec4 pos = a_position;
    float wave = sin(pos.x * u_frequency + u_time * 2.0) * u_amplitude;
    pos.y += wave;
    v_wave = wave;
    gl_Position = u_projTrans * pos;
}
