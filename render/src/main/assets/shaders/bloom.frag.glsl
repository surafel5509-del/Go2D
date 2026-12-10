// Bloom threshold: extract bright areas.
#ifdef GL_ES
precision mediump float;
#endif

uniform sampler2D u_texture;
uniform float u_threshold;

varying vec2 v_texCoord;

void main() {
    vec4 color = texture2D(u_texture, v_texCoord);
    float brightness = dot(color.rgb, vec3(0.2126, 0.7152, 0.0722));
    float factor = smoothstep(u_threshold, u_threshold + 0.2, brightness);
    gl_FragColor = vec4(color.rgb * factor, color.a);
}
