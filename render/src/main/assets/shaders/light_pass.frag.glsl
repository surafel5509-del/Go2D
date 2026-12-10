// Deferred-style 2D light pass: accumulates up to 16 point lights.
#ifdef GL_ES
precision mediump float;
#endif

#define MAX_LIGHTS 16

uniform vec2 u_resolution;
uniform vec2 u_camera;
uniform int u_lightCount;
uniform vec3 u_ambient;
uniform float u_lights[MAX_LIGHTS * 8]; // xy=pos, z=radius, w=enabled, rgbw=color*intensity

varying vec2 v_texCoord;

void main() {
    // World position of this fragment (screen UV -> world via camera).
    vec2 world = u_camera + (v_texCoord - 0.5) * u_resolution;

    vec3 accum = u_ambient;
    for (int i = 0; i < MAX_LIGHTS; i++) {
        if (i >= u_lightCount) break;
        int base = i * 8;
        if (u_lights[base + 3] < 0.5) continue;

        vec2 pos = vec2(u_lights[base], u_lights[base + 1]);
        float radius = u_lights[base + 2];
        vec3 lightColor = vec3(u_lights[base + 4], u_lights[base + 5], u_lights[base + 6]);

        float dist = length(world - pos);
        float att = clamp(1.0 - dist / radius, 0.0, 1.0);
        att *= att;
        accum += lightColor * att;
    }

    gl_FragColor = vec4(min(accum, vec3(1.5)), 1.0);
}
