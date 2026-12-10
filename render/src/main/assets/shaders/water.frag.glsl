// Water shader fragment: refraction wobble + specular shimmer.
#ifdef GL_ES
precision mediump float;
#endif

uniform sampler2D u_texture;
uniform float u_time;
uniform vec4 u_deepColor;
uniform vec4 u_shallowColor;
uniform float u_shimmer;

varying vec4 v_color;
varying vec2 v_texCoord;
varying float v_wave;

void main() {
    vec2 uv = v_texCoord;
    // Refraction: two sine waves offset the sample UV.
    uv.x += sin(uv.y * 12.0 + u_time * 1.7) * 0.01;
    uv.y += cos(uv.x * 10.0 + u_time * 1.3) * 0.008;

    vec4 tex = texture2D(u_texture, uv);
    float depthMix = clamp(uv.y + v_wave * 4.0, 0.0, 1.0);
    vec4 water = mix(u_deepColor, u_shallowColor, depthMix);

    // Specular shimmer.
    float spec = pow(max(sin(uv.x * 40.0 + u_time * 3.0) * cos(uv.y * 40.0 - u_time * 2.0), 0.0), 8.0);
    water.rgb += spec * u_shimmer;

    vec4 color = tex * water * v_color;
    if (color.a < 0.01) discard;
    gl_FragColor = color;
}
