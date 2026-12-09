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

#define uTime       (uShape.x)
#define uScale      (uShape.w)
#define uIntensity  (uBottomRightColor.y)
#define uSpeed      (uBottomRightColor.z)
#define uColor      (uTopLeftColor.rgb)
#define uColor2     (uBottomLeftColor.rgb)
#define uAlpha_Sky  (uTopLeftColor.a)

layout(location = 0) in vec2 texCoord;
layout(location = 0) out vec4 fragColor;

const mat3 OCT_ROT3 = mat3(0.00, 0.80, 0.60, -0.80, 0.36, -0.48, -0.60, -0.48, 0.64);

float hash31(vec3 p) {
    p = fract(p * 0.1031);
    p += dot(p, p.yzx + 33.33);
    return fract((p.x + p.y) * p.z);
}

float noise3(vec3 p) {
    vec3 i = floor(p);
    vec3 f = fract(p);
    f = f * f * (3.0 - 2.0 * f);
    float n000 = hash31(i);
    float n100 = hash31(i + vec3(1.0, 0.0, 0.0));
    float n010 = hash31(i + vec3(0.0, 1.0, 0.0));
    float n110 = hash31(i + vec3(1.0, 1.0, 0.0));
    float n001 = hash31(i + vec3(0.0, 0.0, 1.0));
    float n101 = hash31(i + vec3(1.0, 0.0, 1.0));
    float n011 = hash31(i + vec3(0.0, 1.0, 1.0));
    float n111 = hash31(i + vec3(1.0, 1.0, 1.0));
    return mix(mix(mix(n000, n100, f.x), mix(n010, n110, f.x), f.y),
               mix(mix(n001, n101, f.x), mix(n011, n111, f.x), f.y), f.z);
}

float fbm3(vec3 p, int octaves) {
    float value = 0.0;
    float amplitude = 0.5;
    for (int i = 0; i < 5; i++) {
        if (i >= octaves) break;
        value += noise3(p) * amplitude;
        p = OCT_ROT3 * p * 2.03 + vec3(13.1, 7.7, 3.9);
        amplitude *= 0.5;
    }
    return value;
}

float ridged3(vec3 p, int octaves) {
    float value = 0.0;
    float amplitude = 0.55;
    for (int i = 0; i < 4; i++) {
        if (i >= octaves) break;
        float ridge = 1.0 - abs(noise3(p) * 2.0 - 1.0);
        value += ridge * amplitude;
        p = OCT_ROT3 * p * 2.15 + vec3(4.7, 9.2, 2.3);
        amplitude *= 0.5;
    }
    return value;
}

vec3 skyRay() {
    vec4 world = uInvViewProj * vec4(texCoord * 2.0 - 1.0, 0.5, 1.0);
    float w = abs(world.w) < 1.0e-5 ? (world.w < 0.0 ? -1.0e-5 : 1.0e-5) : world.w;
    return normalize(world.xyz / w);
}

void main() {
    vec3 worldRay = skyRay();

    float sc = mix(0.9, 3.0, clamp((uScale - 1.0) / 19.0, 0.0, 1.0));
    float animation = uTime * uSpeed;
    vec3 drift = vec3(animation * 0.18, -animation * 0.12, animation * 0.09);

    // Seamless 3D caustic network on the unit sphere (no flat projection, no mirrored hemispheres)
    vec3 p = worldRay * sc;
    vec3 warp = vec3(
        fbm3(p * 0.85 + drift * 0.55, 3),
        fbm3(p * 0.80 - drift * 0.42 + vec3(3.7, 1.8, 6.1), 3),
        fbm3(p * 0.90 + drift * 0.30 + vec3(8.3, 5.2, 2.4), 3)
    );
    vec3 warped = p + (warp - 0.5) * 1.7;

    float mist = fbm3(warped * 0.70 - drift * 0.18 + vec3(4.2, 8.1, 1.3), 4);
    float diagonal1 = dot(warped, vec3(1.02, 0.38, 0.55)) + animation * 0.21;
    float diagonal2 = dot(warped, vec3(-0.58, 1.10, -0.35)) - animation * 0.13;

    float band1 = pow(clamp(1.0 - abs(sin(diagonal1 * 1.85 + mist * 4.8)), 0.0, 1.0), 4.6);
    float band2 = pow(clamp(1.0 - abs(sin(diagonal2 * 1.45 - mist * 3.2)), 0.0, 1.0), 5.1);

    float veins = pow(clamp(ridged3(warped * 1.9 + vec3(mist * 2.7) - drift * 0.55, 4), 0.0, 1.0), 2.6);
    float micro = pow(clamp(ridged3(warped * 3.6 - vec3(7.1, 2.6, 1.9) + drift * 0.35, 3), 0.0, 1.0), 5.8);

    float energy = clamp(mist * 0.24 + band1 * 0.70 + band2 * 0.40 + veins * 0.84 + micro * 0.28, 0.0, 1.0);
    float contrast = mix(0.75, 1.4, clamp(uIntensity, 0.0, 1.0));
    float core = smoothstep(0.16, 0.98, energy * contrast);
    float glow = pow(clamp(max(veins, band1), 0.0, 1.0), 1.35) * 0.55 + micro * 0.22;
    float pulse = 0.97 + sin(animation * 1.35) * 0.03;

    vec3 tint = mix(uColor, uColor2, clamp(mist * 1.2 - 0.1, 0.0, 1.0) * 0.6);
    vec3 color = tint * (0.30 + mist * 0.18 + core * 0.82 + glow * 0.45) * pulse;

    color = vec3(1.0) - exp(-max(color, vec3(0.0)) * 1.3);
    fragColor = vec4(clamp(color, 0.0, 1.0), uAlpha_Sky);
}
