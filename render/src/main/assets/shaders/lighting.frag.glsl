// Lighting shader: normal-mapped diffuse lighting per fragment.
#ifdef GL_ES
precision mediump float;
#endif

uniform sampler2D u_texture;
uniform sampler2D u_normalMap;
uniform vec2 u_lightPos;      // in texture UV space
uniform vec3 u_lightColor;
uniform float u_lightRadius;
uniform float u_ambient;
uniform float u_hasNormalMap;

varying vec4 v_color;
varying vec2 v_texCoord;
varying vec2 v_worldPos;

void main() {
    vec4 tex = texture2D(u_texture, v_texCoord);

    vec3 normal = vec3(0.0, 0.0, 1.0);
    if (u_hasNormalMap > 0.5) {
        vec3 sampled = texture2D(u_normalMap, v_texCoord).rgb * 2.0 - 1.0;
        normal = normalize(sampled);
    }

    vec2 toLight = u_lightPos - v_worldPos;
    float dist = length(toLight);
    vec3 lightDir = normalize(vec3(toLight, 0.5));

    float diffuse = max(dot(normal, lightDir), 0.0);
    float attenuation = clamp(1.0 - dist / u_lightRadius, 0.0, 1.0);
    attenuation *= attenuation;

    vec3 lighting = u_ambient + u_lightColor * diffuse * attenuation;
    vec4 color = tex * vec4(lighting, 1.0) * v_color;

    if (color.a < 0.01) discard;
    gl_FragColor = color;
}
