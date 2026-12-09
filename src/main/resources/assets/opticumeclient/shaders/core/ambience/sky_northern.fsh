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
#define uRain       (uTopRightColor.x)
#define uThunder    (uTopRightColor.y)
#define uThemeMix   (uTopRightColor.z)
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
    float v = 0.0;
    float a = 0.5;
    for (int i = 0; i < 5; i++) {
        if (i >= octaves) break;
        v += a * noise3(p);
        p = OCT_ROT3 * p * 2.02 + vec3(3.1, 1.7, 5.3);
        a *= 0.5;
    }
    return v;
}

vec3 skyRay() {
    vec4 world = uInvViewProj * vec4(texCoord * 2.0 - 1.0, 0.5, 1.0);
    float w = abs(world.w) < 1.0e-5 ? (world.w < 0.0 ? -1.0e-5 : 1.0e-5) : world.w;
    return normalize(world.xyz / w);
}

void main() {
    vec3 ray = skyRay();
    float t = uTime * uSpeed;
    float h = ray.y;
    float k = mix(0.6, 2.0, clamp((uScale - 1.0) / 19.0, 0.0, 1.0));
    float strength = 0.75 + clamp(uIntensity, 0.05, 1.5) * 1.15;

    vec3 themeA = mix(vec3(0.10, 1.00, 0.45), uColor, 0.55 * uThemeMix);
    vec3 themeB = mix(vec3(0.70, 0.20, 1.00), uColor2, 0.55 * uThemeMix);

    float up = smoothstep(-0.30, 1.0, h);
    vec3 sky = mix(vec3(0.012, 0.016, 0.040), vec3(0.004, 0.008, 0.026), up);

    vec3 aurora = vec3(0.0);
    for (int i = 0; i < 3; i++) {
        float fi = float(i);
        float seed = fi * 7.3;
        vec3 warpP = ray * (1.3 * k) + vec3(t * 0.040, seed, -t * 0.030);
        float warp = fbm3(warpP, 3);
        float center = 0.20 + fi * 0.15 + (warp - 0.5) * 0.34;
        float d = (h - center) / (0.17 + fi * 0.03);
        float band = exp(-d * d);

        vec3 rp = vec3(ray.x, ray.y * 0.16, ray.z) * (6.5 * k) + vec3(t * 0.090, seed, t * 0.060);
        float rays = pow(clamp(fbm3(rp, 4), 0.0, 1.0), 1.55);
        float fold = 0.55 + 0.45 * sin(dot(ray.xz, vec2(4.6, 3.1)) * k * 2.0 + t * 0.45 + warp * 6.0 + fi * 2.0);

        float g = clamp(h * 1.4 + 0.25, 0.0, 1.0);
        vec3 col = mix(themeA, themeB, smoothstep(0.30, 0.95, g + fi * 0.08));
        aurora += col * band * rays * fold * (1.0 - fi * 0.18);
    }
    float horizonFade = smoothstep(-0.35, 0.12, h);
    sky += aurora * strength * horizonFade;

    vec3 sp = ray * 230.0;
    float sh = hash31(floor(sp));
    float stars = smoothstep(0.993, 0.9996, sh) * (1.0 - smoothstep(0.0, 0.42, length(fract(sp) - 0.5)));
    float weather = clamp(uRain + uThunder, 0.0, 1.0);
    sky += vec3(0.84, 0.91, 1.0) * stars * 0.75 * (1.0 - weather) * smoothstep(-0.2, 0.25, h);

    sky = mix(sky, sky * vec3(0.55, 0.60, 0.70), weather * 0.4);
    sky = vec3(1.0) - exp(-max(sky, vec3(0.0)) * 1.15);
    fragColor = vec4(clamp(sky, 0.0, 1.0), uAlpha_Sky);
}
