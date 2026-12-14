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

const float PI = 3.14159265359;
const float TAU = 6.28318530718;
const mat2 OCT_ROT = mat2(0.80, -0.60, 0.60, 0.80);
const mat3 OCT_ROT3 = mat3(0.00, 0.80, 0.60, -0.80, 0.36, -0.48, -0.60, -0.48, 0.64);

float hash12(vec2 value) {
    vec3 p = fract(vec3(value.xyx) * 0.1031);
    p += dot(p, p.yzx + 33.33);
    return fract((p.x + p.y) * p.z);
}

float noise(vec2 point) {
    vec2 cell = floor(point);
    vec2 local = fract(point);
    local = local * local * (3.0 - 2.0 * local);
    return mix(
        mix(hash12(cell), hash12(cell + vec2(1.0, 0.0)), local.x),
        mix(hash12(cell + vec2(0.0, 1.0)), hash12(cell + vec2(1.0)), local.x),
        local.y
    );
}

float fbm(vec2 point) {
    float result = 0.0;
    float weight = 0.5;
    for (int octave = 0; octave < 5; octave++) {
        result += noise(point) * weight;
        point = OCT_ROT * point * 2.03 + vec2(3.7, 1.9);
        weight *= 0.5;
    }
    return result;
}

vec2 seamlessNoisePoint(vec2 uv, float radius, float verticalScale, float seed) {
    float angle = uv.x * TAU;
    vec2 circle = vec2(cos(angle), sin(angle)) * radius;
    float vertical = uv.y * verticalScale;
    return circle + vec2(vertical + seed, vertical * 0.73 - seed * 0.61);
}

vec3 skyRay() {
    vec4 world = uInvViewProj * vec4(texCoord * 2.0 - 1.0, 0.5, 1.0);
    float w = abs(world.w) < 1.0e-5 ? (world.w < 0.0 ? -1.0e-5 : 1.0e-5) : world.w;
    return normalize(world.xyz / w);
}

float hash31(vec3 p) {
    p = fract(p * 0.1031);
    p += dot(p, p.yzx + 33.33);
    return fract((p.x + p.y) * p.z);
}

float valueNoise3(vec3 p) {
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
    float n111 = hash31(i + vec3(1.0));
    float x00 = mix(n000, n100, f.x);
    float x10 = mix(n010, n110, f.x);
    float x01 = mix(n001, n101, f.x);
    float x11 = mix(n011, n111, f.x);
    return mix(mix(x00, x10, f.y), mix(x01, x11, f.y), f.z);
}

float fbm3(vec3 p) {
    float r = 0.0;
    float w = 0.5;
    for (int i = 0; i < 4; i++) {
        r += valueNoise3(p) * w;
        p = OCT_ROT3 * p * 2.03 + vec3(5.3, 3.1, 7.7);
        w *= 0.5;
    }
    return r;
}

vec2 sphericalUv(vec3 direction) {
    return vec2(
        atan(direction.z, direction.x) / TAU,
        asin(clamp(direction.y, -1.0, 1.0)) / PI
    );
}

float starLayer(vec2 uv, float scale, float cutoff, vec2 offset, float time) {
    vec2 point = uv * vec2(scale, scale * 0.54) + offset;
    vec2 cell = floor(point);
    vec2 local = fract(point) - 0.5;
    float randomValue = hash12(cell + offset * 13.7);
    float exists = step(cutoff, randomValue);
    float radius = mix(0.022, 0.065, pow(randomValue, 12.0));
    float core = 1.0 - smoothstep(radius, radius + 0.042, length(local));
    float halo = 1.0 - smoothstep(radius * 1.5, radius * 3.0 + 0.02, length(local));
    float twinkle = 0.76 + 0.24 * sin(time * (0.8 + randomValue * 1.7) + randomValue * 31.0);
    return exists * (core + halo * 0.045) * twinkle * (1.0 - smoothstep(0.20, 0.42, abs(uv.y)));
}

float nebulaBand(vec2 uv, float center, float width, float seed, float time, float scale) {
    vec2 largePoint = seamlessNoisePoint(uv, 0.78 * scale, 5.0 * scale, seed);
    vec2 finePoint = seamlessNoisePoint(uv, 2.18 * scale, 13.5 * scale, seed * 1.71);
    float largeWarp = fbm(largePoint + vec2(0.0, time * 0.0025));
    float fineWarp = fbm(finePoint + vec2(0.0, -time * 0.004));
    float waveCycles = 2.0 + mod(floor(seed), 3.0);
    float waveCenter = center
            + sin(uv.x * TAU * waveCycles + seed * 2.0 + time * 0.006) * 0.025
            + (largeWarp - 0.5) * 0.13;
    float distanceToBand = abs(uv.y - waveCenter);
    float band = exp(-(distanceToBand * distanceToBand) / (width * width));

    vec2 patchPoint = seamlessNoisePoint(uv, 1.42 * scale, 8.0 * scale, seed * 4.2);
    float patchNoise = fbm(patchPoint + vec2(time * 0.001, time * 0.003));
    float patches = smoothstep(0.30, 0.64, patchNoise);
    float filaments = smoothstep(0.28, 0.82, fineWarp);
    return band * patches * mix(0.18, 1.0, filaments);
}

void main() {
    vec3 ray = skyRay();
    vec2 sphere = sphericalUv(ray);
    float time = uTime * uSpeed;
    float weather = clamp(uRain * 0.65 + uThunder, 0.0, 1.0);

    vec3 sky = vec3(0.0005, 0.0010, 0.0035);

    float starsNear = starLayer(sphere, 230.0, 0.965, vec2(7.0, 13.0), time);
    float starsFar = starLayer(sphere, 430.0, 0.982, vec2(31.0, 5.0), time * 0.73);
    float fastStarAtten = (uRadius.z > 0.01 && uRadius.z < 0.75) ? 0.52 : 1.0;
    float starVisibility = (1.0 - weather) * fastStarAtten;
    sky += vec3(0.63, 0.72, 0.94) * starsFar * 0.36 * starVisibility * fastStarAtten;
    sky += vec3(0.82, 0.88, 1.00) * starsNear * 0.62 * starVisibility;

    vec3 themePrimary = mix(vec3(0.24, 0.40, 1.0), uColor, uThemeMix);
    vec3 themeSecondary = mix(vec3(0.43, 0.60, 1.0), uColor2, uThemeMix);
    vec3 themeCloud = mix(themePrimary, themeSecondary, 0.46);
    vec3 brightTheme = mix(themeCloud, vec3(0.88, 0.94, 1.0), 0.42);
    float cloudScale = mix(0.58, 1.05, clamp((uScale - 1.0) / 19.0, 0.0, 1.0));
    float upperSky = 1.0 - smoothstep(0.28, 0.44, abs(sphere.y));
    float lowestCloud = nebulaBand(sphere, -0.34, 0.060, 11.7, time, cloudScale);
    float lowerCloud = nebulaBand(sphere, -0.18, 0.074, 1.4, time, cloudScale);
    float middleCloud = nebulaBand(sphere, 0.015, 0.088, 4.8, time, cloudScale);
    float upperCloud = nebulaBand(sphere, 0.20, 0.072, 8.2, time, cloudScale);
    float highestCloud = nebulaBand(sphere, 0.35, 0.055, 15.3, time, cloudScale);
    float bandCloud = clamp(lowestCloud * 0.58 + lowerCloud * 0.84 + middleCloud
            + upperCloud * 0.78 + highestCloud * 0.52, 0.0, 1.0) * upperSky;

    // Seamless 3D nebula across zenith & nadir poles so no polar pinch or empty hole forms
    float polarNeb = fbm3(ray * (2.6 * cloudScale) + vec3(time * 0.008, -time * 0.006, time * 0.005));
    float polarDetail = fbm3(ray * (5.2 * cloudScale) + vec3(11.3, 4.7, -8.1));
    float polarMask = smoothstep(0.32, 0.78, polarNeb * 0.7 + polarDetail * 0.3);
    float cloud = max(bandCloud, polarMask * mix(0.45, 0.92, smoothstep(0.20, 0.46, abs(sphere.y))));

    float colorVariation = fbm3(ray * 2.8 + vec3(time * 0.01, 2.0, -time * 0.008));
    vec3 cloudColor = mix(themePrimary, themeSecondary, colorVariation);
    float cloudStrength = 0.26 + uIntensity * 0.64;
    sky += cloudColor * cloud * cloudStrength;

    float coreNoise = fbm3(ray * 5.4 + vec3(-time * 0.012, 7.0, 3.0));
    float cloudCore = pow(smoothstep(0.62, 0.86, coreNoise) * cloud, 2.0);
    float softCore = pow(smoothstep(0.48, 0.78, coreNoise) * cloud, 1.8);
    sky += themeCloud * softCore * (0.14 + uIntensity * 0.22);
    sky += brightTheme * cloudCore * (0.58 + uIntensity * 0.55);

    // 3D polar stars so zenith/nadir never clip
    vec3 starCell = floor(ray * 260.0);
    float starRnd = hash31(starCell);
    float star3D = (1.0 - smoothstep(0.0, 0.40, length(fract(ray * 260.0) - 0.5))) * step(0.992, starRnd);
    sky += vec3(0.84, 0.90, 1.0) * star3D * 0.65 * starVisibility;

    sky *= 1.0 - weather * 0.36;
    sky = vec3(1.0) - exp(-max(sky, vec3(0.0)) * 1.12);
    fragColor = vec4(clamp(sky, 0.0, 1.0), uAlpha_Sky);
}
