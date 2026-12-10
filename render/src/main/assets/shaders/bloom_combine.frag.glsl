// Combine scene with bloom buffer.
#ifdef GL_ES
precision mediump float;
#endif

uniform sampler2D u_scene;
uniform sampler2D u_bloomTex;
uniform float u_intensity;

varying vec2 v_texCoord;

void main() {
    vec4 scene = texture2D(u_scene, v_texCoord);
    vec4 bloom = texture2D(u_bloomTex, v_texCoord);
    gl_FragColor = scene + bloom * u_intensity;
}
