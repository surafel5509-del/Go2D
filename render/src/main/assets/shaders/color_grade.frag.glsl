// Color grading + vignette + optional CRT for the post chain.
#ifdef GL_ES
precision mediump float;
#endif

uniform sampler2D u_texture;
uniform vec4 u_tint;
uniform float u_saturation;
uniform float u_contrast;
uniform float u_vignette;
uniform float u_crt;
uniform vec2 u_resolution;

varying vec2 v_texCoord;

void main() {
    vec2 uv = v_texCoord;
    vec4 color = texture2D(u_texture, uv);

    // Tint.
    color *= u_tint;

    // Saturation.
    float luma = dot(color.rgb, vec3(0.2126, 0.7152, 0.0722));
    color.rgb = mix(vec3(luma), color.rgb, u_saturation);

    // Contrast around 0.5 pivot.
    color.rgb = (color.rgb - 0.5) * u_contrast + 0.5;

    // Vignette.
    if (u_vignette > 0.5) {
        vec2 c = uv - 0.5;
        float vig = 1.0 - dot(c, c) * 1.1;
        color.rgb *= clamp(vig, 0.0, 1.0);
    }

    // CRT scanlines.
    if (u_crt > 0.5) {
        float scan = sin(uv.y * u_resolution.y * 3.14159) * 0.5 + 0.5;
        color.rgb *= 1.0 - scan * 0.12;
    }

    gl_FragColor = clamp(color, 0.0, 1.0);
}
