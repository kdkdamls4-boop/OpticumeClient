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

#define ParamsTime      (uShape.x)
#define ParamsScale     (uShape.w)
#define ParamsIntensity (uBottomRightColor.y)
#define ParamsSpeed     (uBottomRightColor.z)
#define FogColor        uTopLeftColor
#define uThemeMix       clamp(uTopRightColor.z, 0.0, 1.0)
#define ThunderInterval (uText.x)
#define ThunderChance   (uText.y)
#define ThunderGlow     (uText.z)

layout(location = 0) in vec2 texCoord;
layout(location = 0) out vec4 fragColor;

const mat3 OCT_ROT3 = mat3(0.00, 0.80, 0.60, -0.80, 0.36, -0.48, -0.60, -0.48, 0.64);

vec3 fogDirection() {
    vec4 world = uInvViewProj * vec4(texCoord * 2.0 - 1.0, 0.5, 1.0);
    float w = abs(world.w) < 1.0e-5 ? (world.w < 0.0 ? -1.0e-5 : 1.0e-5) : world.w;
    return normalize(world.xyz / w);
}

float hash(float n) {
    n = fract(n * 0.1031);
    n *= n + 33.33;
    n *= n + n;
    return fract(n);
}

float hash31(vec3 p) {
    p = fract(p * 0.1031);
    p += dot(p, p.yzx + 33.33);
    return fract((p.x + p.y) * p.z);
}

float noise(vec3 p) {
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

float fbm(vec3 p) {
    float v = 0.0;
    float a = 0.5;
    for (int i = 0; i < 5; ++i) {
        v += a * noise(p);
        p = OCT_ROT3 * p * 2.02 + vec3(11.7, 4.3, 8.9);
        a *= 0.5;
    }
    return v;
}

float boltBranch(vec3 rayW, vec3 start, vec3 end, vec3 perpRef, float seed, float freqA, float freqB, float jagAmp) {
    vec3 seg = end - start;
    float segLen = max(length(seg), 1.0e-4);
    vec3 dir = seg / segLen;
    vec3 perp = normalize(cross(dir, perpRef));
    float h = clamp(dot(rayW - start, dir), 0.0, segLen);
    float jag = sin(h * freqA + seed) * jagAmp + cos(h * freqB - seed) * jagAmp * 0.45;
    vec3 proj = start + dir * h + perp * jag;
    float dist = length(rayW - normalize(proj));
    return exp(-dist * 260.0) * 2.2 + exp(-dist * 28.0) * 0.55;
}

void main() {
    vec3 rayW = fogDirection();

    float cloudDensity = 0.0;
    float skyMask = smoothstep(-0.25, 0.25, rayW.y);
    {
        vec3 p = rayW * (ParamsScale * 0.8);
        p.x += ParamsTime * ParamsSpeed * 0.08;
        p.z += ParamsTime * ParamsSpeed * 0.04;
        cloudDensity = fbm(p) * skyMask;
    }

    float interval = max(1.0, ThunderInterval);
    float timeIndex = floor(ParamsTime / interval);
    float timeOffset = fract(ParamsTime / interval);

    float strikeHash = hash(timeIndex * 1.37 + 0.5);
    bool hasStrike = strikeHash < ThunderChance;

    float flash = 0.0;
    float boltGlow = 0.0;

    if (hasStrike) {
        float strikeAngle = hash(timeIndex * 4.567 + 1.1) * 6.28318;
        float spread = (hash(timeIndex * 0.83 + 2.2) - 0.5) * 0.2;

        vec3 boltStart = normalize(vec3(cos(strikeAngle), 1.0, sin(strikeAngle)));
        vec3 boltEnd = normalize(vec3(cos(strikeAngle + spread), -0.2, sin(strikeAngle + spread)));

        float t = timeOffset;
        if (t < 0.55) {
            float flicker = 0.8 + 0.2 * sin(ParamsTime * 95.0) * cos(ParamsTime * 135.0);
            flash = (exp(-t * 22.0) * 1.5 + exp(-abs(t - 0.15) * 25.0) + exp(-abs(t - 0.35) * 15.0) * 0.4) * flicker;

            float boltIntensity = max(exp(-t * 18.0), exp(-abs(t - 0.15) * 22.0));
            if (boltIntensity > 0.02) {
                float noiseSeed = timeIndex * 7.319;
                vec3 mainDir = normalize(boltEnd - boltStart);
                vec3 perpRef = abs(mainDir.y) < 0.9 ? vec3(0.0, 1.0, 0.0) : vec3(1.0, 0.0, 0.0);

                float glow = boltBranch(rayW, boltStart, boltEnd, perpRef, noiseSeed, 30.0, 70.0, 0.035);

                float segLen = length(boltEnd - boltStart);
                float hMain = clamp(dot(rayW - boltStart, mainDir), 0.0, segLen);
                vec3 projMain = boltStart + mainDir * hMain;

                if (hash(timeIndex * 2.95 + 3.3) > 0.3 && hMain > segLen * 0.2) {
                    vec3 bEnd = normalize(boltEnd + vec3(sin(strikeAngle + 0.8), -0.15, cos(strikeAngle + 0.8)) * 0.4);
                    glow += 0.55 * boltBranch(rayW, projMain, bEnd, perpRef, noiseSeed + 1.7, 45.0, 110.0, 0.015);
                }
                if (hash(timeIndex * 8.32 + 4.4) > 0.5 && hMain > segLen * 0.4) {
                    vec3 bEnd = normalize(boltEnd + vec3(sin(strikeAngle - 0.8), -0.2, cos(strikeAngle - 0.8)) * 0.45);
                    glow += 0.55 * boltBranch(rayW, projMain, bEnd, perpRef, noiseSeed - 2.3, 50.0, 120.0, 0.015);
                }
                boltGlow = glow * boltIntensity * flicker;
            }
        }
    }

    vec3 themeC1 = uTopLeftColor.rgb;
    vec3 themeC2 = uBottomLeftColor.rgb;
    float tMix = uThemeMix;

    vec3 stormTop = mix(vec3(0.006, 0.007, 0.020), mix(FogColor.rgb * 0.05, themeC1 * 0.22, tMix), 0.65);
    vec3 stormHorizon = mix(vec3(0.020, 0.022, 0.040), mix(FogColor.rgb * 0.08, themeC2 * 0.28, tMix), 0.65);
    vec3 stormBase = mix(stormHorizon, stormTop, smoothstep(-0.15, 0.7, rayW.y));
    vec3 flashTint = mix(vec3(0.75, 0.82, 1.0), mix(themeC1, themeC2, 0.5) * 1.15, tMix * 0.45);
    vec3 flashColor = flashTint * flash * ThunderGlow;
    vec3 finalSky = stormBase + flashColor * 0.25;

    vec3 cloudBaseColor = mix(vec3(0.012, 0.012, 0.024), mix(vec3(0.06, 0.07, 0.12), themeC1 * 0.24, tMix * 0.4), cloudDensity);
    vec3 cloudLitColor = mix(vec3(0.02, 0.025, 0.05), mix(vec3(0.8, 0.85, 1.0), themeC2 * 1.1, tMix * 0.4), cloudDensity * flash * ThunderGlow * 0.7);
    vec3 finalCloud = mix(cloudBaseColor, cloudLitColor, min(flash * ThunderGlow, 1.0));

    float cloudMix = smoothstep(0.18, 0.48, cloudDensity);
    vec3 color = mix(finalSky, finalCloud, cloudMix);

    vec3 boltTint = mix(vec3(0.85, 0.92, 1.0), mix(themeC1, themeC2, 0.35), tMix * 0.35);
    color += boltTint * boltGlow * ThunderGlow * skyMask;
    color *= mix(0.65, 1.55, clamp(ParamsIntensity, 0.05, 1.5));

    color = vec3(1.0) - exp(-max(color, vec3(0.0)) * 1.25);
    fragColor = vec4(clamp(color, 0.0, 1.0), FogColor.a);
}
