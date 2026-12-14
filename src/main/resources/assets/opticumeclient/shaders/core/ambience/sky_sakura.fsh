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
#define u_Night     (uBottomRightColor.w)
#define u_ThemeMix  (uTopRightColor.z)
#define u_Color     (uTopLeftColor)
#define u_Color2    (uBottomLeftColor.rgb)

layout(location = 0) in vec2 texCoord;
layout(location = 0) out vec4 fragColor;

const mat3 OCT_ROT3 = mat3(0.00, 0.80, 0.60, -0.80, 0.36, -0.48, -0.60, -0.48, 0.64);

float hash31(vec3 p) {
    p = fract(p * 0.1031);
    p += dot(p, p.yzx + 33.33);
    return fract((p.x + p.y) * p.z);
}

float noise(vec3 p) {
    vec3 i = floor(p);
    vec3 f = fract(p);
    vec3 w3 = f * f * (3.0 - 2.0 * f);
    float n000 = hash31(i);
    float n100 = hash31(i + vec3(1.0, 0.0, 0.0));
    float n010 = hash31(i + vec3(0.0, 1.0, 0.0));
    float n110 = hash31(i + vec3(1.0, 1.0, 0.0));
    float n001 = hash31(i + vec3(0.0, 0.0, 1.0));
    float n101 = hash31(i + vec3(1.0, 0.0, 1.0));
    float n011 = hash31(i + vec3(0.0, 1.0, 1.0));
    float n111 = hash31(i + vec3(1.0, 1.0, 1.0));
    float x00 = mix(n000, n100, w3.x);
    float x10 = mix(n010, n110, w3.x);
    float x01 = mix(n001, n101, w3.x);
    float x11 = mix(n011, n111, w3.x);
    float y0 = mix(x00, x10, w3.y);
    float y1 = mix(x01, x11, w3.y);
    return mix(y0, y1, w3.z);
}

float fbm(vec3 p) {
    float s = 0.0;
    float a = 0.5;
    for (int i = 0; i < 4; i++) {
        s += a * noise(p);
        p = OCT_ROT3 * p * 2.03 + vec3(5.7, 2.9, 8.3);
        a *= 0.5;
    }
    return s;
}

vec3 skyRay() {
    vec4 world = uInvViewProj * vec4(texCoord * 2.0 - 1.0, 0.5, 1.0);
    float w = abs(world.w) < 1.0e-5 ? (world.w < 0.0 ? -1.0e-5 : 1.0e-5) : world.w;
    return normalize(world.xyz / w);
}

void main() {
    vec3 rd = skyRay();
    float t = u_Time * u_Speed;
    float n = clamp(u_Night, 0.0, 1.0);
    float sc = mix(1.2, 3.6, clamp((u_Scale - 1.0) / 19.0, 0.0, 1.0));
    float energy = 0.65 + clamp(u_Intensity, 0.05, 1.5) * 1.1;

    vec3 col = mix(vec3(0.025, 0.010, 0.028), vec3(0.055, 0.018, 0.052), smoothstep(-0.8, 0.9, rd.y));

    float gSpin = t * 0.045;
    vec3 galaxyAxis = normalize(vec3(sin(gSpin) * 0.24 - 0.28, 0.77, cos(gSpin) * 0.24 + 0.57));
    float axisDot = dot(rd, galaxyAxis);
    float band = exp(-axisDot * axisDot * 24.0);
    float bandWide = exp(-axisDot * axisDot * 7.2);
    float bandCore = exp(-axisDot * axisDot * 42.0);

    vec3 nebulaP = rd * sc + vec3(t * 0.03, -t * 0.018, t * 0.022);
    float neb1 = fbm(nebulaP);
    float neb2 = fbm(nebulaP * 1.8 + vec3(9.3, 2.1, -4.7));
    float dust = fbm(nebulaP * 2.6 + vec3(-2.7, 7.9, 5.4));
    float neb = smoothstep(0.32, 0.86, neb1 * 0.62 + neb2 * 0.38);
    float darkLanes = smoothstep(0.25, 0.72, dust);

    // Sakura cherry-blossom rose & soft violet palette
    vec3 themePrimary = mix(vec3(0.95, 0.46, 0.70), u_Color.rgb, 0.45 * u_ThemeMix);
    vec3 themeSecondary = mix(vec3(0.74, 0.32, 0.64), u_Color2, 0.45 * u_ThemeMix);
    vec3 themeLight = vec3(1.0, 0.78, 0.88);
    vec3 nebula = mix(mix(themePrimary, themeSecondary, neb2), themeLight, neb1 * 0.35);
    nebula *= bandWide * (0.45 + 0.55 * neb);
    nebula *= (1.0 - darkLanes * 0.52);

    float pulse = 0.88 + 0.12 * sin(t * 0.65 + neb2 * 4.0);
    col += nebula * (1.0 + 0.2 * pulse) * energy;

    vec3 core = vec3(1.0, 0.84, 0.90) * band * (0.46 + 0.54 * neb) * (1.0 - darkLanes * 0.36);
    col += core * 0.72 * energy;

    vec3 halo = vec3(0.96, 0.56, 0.78) * bandWide * 0.26;
    halo += vec3(1.0, 0.76, 0.88) * bandCore * 0.20;
    halo *= 0.9 + 0.1 * sin(t * 0.9 + dot(rd, vec3(2.3, 1.2, 1.7)) * 3.0);
    col += halo;

    vec3 sp = rd * 320.0;
    vec3 sid = floor(sp);
    vec3 sfr = fract(sp) - 0.5;
    float sh = hash31(sid);
    float tw = 0.65 + 0.35 * sin(t * 2.4 + sh * 60.0);
    float stars = smoothstep(0.9925, 0.9997, sh) * (1.0 - smoothstep(0.0, 0.34, length(sfr)));
    col += vec3(0.85, 0.92, 1.0) * stars * tw * (0.62 + 0.38 * bandWide);

    vec3 sp2 = rd * 540.0 + vec3(17.0, 29.0, 11.0);
    vec3 sid2 = floor(sp2);
    vec3 sfr2 = fract(sp2) - 0.5;
    float sh2 = hash31(sid2 + vec3(13.0, 7.0, 19.0));
    float stars2 = smoothstep(0.997, 0.9998, sh2) * (1.0 - smoothstep(0.0, 0.28, length(sfr2)));
    col += vec3(0.72, 0.82, 1.0) * stars2 * (0.6 + 0.4 * bandWide);

    col *= mix(1.0, 1.08, n);
    col = col / (col + vec3(0.95));
    col = pow(clamp(col, 0.0, 1.0), vec3(0.93));
    fragColor = vec4(col, u_Color.a);
}
