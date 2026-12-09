#version 330
#extension GL_ARB_separate_shader_objects : require

layout(std140) uniform AmbienceSkyUniforms {
    mat4 uInvViewProj;
    vec4 uRadius;
    vec4 uShape;
    vec4 uTopLeftColor;
    vec4 uBottomLeftColor;
    vec4 uBottomRightColor;
    vec4 uTopRightColor;
    vec4 uText;
    vec4 uOutlineColor;
};

#define u_Time      (uShape.x)
#define u_Scale     (uShape.w)
#define u_Intensity (uBottomRightColor.y)
#define u_Speed     (uBottomRightColor.z)
#define u_Color     (uTopLeftColor)
#define u_Color2    (uBottomLeftColor.rgb)

layout(location = 0) in vec2 texCoord;
layout(location = 0) out vec4 fragColor;

const mat3 OCT_ROT3 = mat3(0.00, 0.80, 0.60, -0.80, 0.36, -0.48, -0.60, -0.48, 0.64);

vec3 skyRay() {
    vec4 world = uInvViewProj * vec4(texCoord * 2.0 - 1.0, 0.5, 1.0);
    float w = abs(world.w) < 1.0e-5 ? (world.w < 0.0 ? -1.0e-5 : 1.0e-5) : world.w;
    return normalize(world.xyz / w);
}

void main() {
    vec3 ray = skyRay();
    float sc = mix(1.2, 3.4, clamp((u_Scale - 1.0) / 19.0, 0.0, 1.0));
    float tt = u_Time * u_Speed * 0.35;

    // Seamless 3D domain-warped plasma on the unit sphere (no poles, no mirrored hemispheres)
    vec3 q = ray * sc;
    for (int i = 0; i < 4; i++) {
        float fi = float(i);
        q += 0.45 * vec3(
            sin(q.y * 1.7 + tt + fi),
            sin(q.z * 1.9 - tt * 0.8 + fi * 1.3),
            sin(q.x * 1.5 + tt * 0.6 + fi * 2.1)
        );
        q = OCT_ROT3 * q * 1.12;
    }

    float v1 = 0.5 + 0.5 * sin(q.x * 1.3 + q.y * 0.9 + q.z * 1.1 + tt);
    float v2 = 0.5 + 0.5 * sin(length(q) * 0.9 - tt * 1.2);
    float field = mix(v1, v2, 0.45);
    float ridge = pow(1.0 - abs(2.0 * field - 1.0), 3.0);

    vec3 base = mix(u_Color.rgb * 0.18, u_Color2 * 0.35, field);
    vec3 glow = mix(u_Color.rgb, u_Color2, field) * ridge * (0.9 + clamp(u_Intensity, 0.05, 1.5) * 1.6);
    vec3 col = base + glow;

    col = vec3(1.0) - exp(-max(col, vec3(0.0)) * 1.2);
    fragColor = vec4(clamp(col, 0.0, 1.0), u_Color.a);
}
