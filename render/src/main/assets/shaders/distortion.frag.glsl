// Distortion shader: UV refraction from a noise/flow map (heat haze, portals).
#ifdef GL_ES
precision mediump float;
#endif

uniform sampler2D u_texture;
uniform sampler2D u_noise;    // optional flow map (defaults to white)
uniform float u_time;
uniform float u_amount;
uniform float u_speed;
uniform vec2 u_direction;

varying vec4 v_color;
varying vec2 v_texCoord;

void main() {
    vec2 flow = vec2(
        sin(v_texCoord.y * 10.0 + u_time * u_speed),
        cos(v_texCoord.x * 10.0 + u_time * u_speed * 0.8)
    );
    flow += u_direction;
    vec2 uv = v_texCoord + flow * u_amount;

    vec4 color = texture2D(u_texture, uv) * v_color;
    if (color.a < 0.01) discard;
    gl_FragColor = color;
}
