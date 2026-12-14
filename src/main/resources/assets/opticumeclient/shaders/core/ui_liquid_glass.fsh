#version 330
#extension GL_ARB_separate_shader_objects : require

uniform sampler2D Sampler0;

layout(location = 0) in vec2 fragCoord;
layout(location = 1) in vec4 tintColor;
layout(location = 2) flat in vec3 rectParams;
layout(location = 3) in vec2 screenUv;
layout(location = 4) flat in vec3 glassParams;

layout(location = 0) out vec4 fragColor;

void main() {
    vec2 size = max(rectParams.xy, vec2(1.0));
    vec2 halfSize = size * 0.5;
    float packed = max(rectParams.z, 0.0);
    float overallAlpha = clamp(floor(packed / 2048.0) / 255.0, 0.0, 1.0);
    float radius = clamp(mod(packed, 2048.0), 0.0, min(halfSize.x, halfSize.y));

    vec2 localPos = (fragCoord - 0.5) * size;
    vec2 q = abs(localPos) - halfSize + vec2(radius);
    float dist = length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - radius;
    float px = max(length(vec2(dFdx(dist), dFdy(dist))), 0.001);
    float aa = px * 1.05;
    float mask = smoothstep(0.5 * aa, -0.5 * aa, dist);
    float outAlpha = mask * overallAlpha;
    if (outAlpha <= 0.003) {
        discard;
    }

    float distortStrength = clamp(glassParams.x, 0.0, 1.0) * 0.04;
    float fresnelPower = 1.0 + clamp(glassParams.y, 0.0, 1.0) * 15.0;
    float fresnelIntensity = clamp(glassParams.z, 0.0, 1.0);

    float rimSpan = clamp(min(halfSize.x, halfSize.y), 4.0, 32.0);
    float edgeGrad = clamp(1.0 + dist / rimSpan, 0.0, 1.0);
    float fresnel = edgeGrad > 0.0001 ? clamp(pow(edgeGrad, fresnelPower), 0.0, 1.0) : 0.0;
    vec2 dir = dot(localPos, localPos) > 1e-4 ? normalize(localPos) : vec2(0.0);

    vec3 blurred;
    if (distortStrength > 0.0005 && fresnel > 0.01) {
        vec2 texSize = max(vec2(textureSize(Sampler0, 0)), vec2(1.0));
        vec2 aspectScale = vec2(min(texSize.x, texSize.y)) / texSize;
        vec2 offset = dir * aspectScale * (fresnel * distortStrength);
        vec2 refrUv = clamp(screenUv + offset, vec2(0.001), vec2(0.999));
        if (fresnel > 0.03) {
            vec2 disp = offset * 0.16;
            float r = texture(Sampler0, clamp(refrUv + disp, vec2(0.001), vec2(0.999))).r;
            float g = texture(Sampler0, refrUv).g;
            float b = texture(Sampler0, clamp(refrUv - disp, vec2(0.001), vec2(0.999))).b;
            blurred = vec3(r, g, b);
        } else {
            blurred = texture(Sampler0, refrUv).rgb;
        }
    } else {
        blurred = texture(Sampler0, clamp(screenUv, vec2(0.001), vec2(0.999))).rgb;
    }

    float topBias = clamp(-localPos.y / max(halfSize.y, 1.0), 0.0, 1.0) * 0.35 + 0.65;
    vec3 mixed = mix(blurred, tintColor.rgb, clamp(tintColor.a, 0.0, 1.0));
    float bgLuma = dot(mixed, vec3(0.299, 0.587, 0.114));
    float rimAmt = fresnel * fresnelIntensity * topBias;
    if (bgLuma < 0.55) {
        mixed = clamp(mixed + vec3(rimAmt), 0.0, 1.0);
    } else {
        vec3 lightRim = mix(tintColor.rgb * 0.72, vec3(1.0), 0.28);
        mixed = clamp(mix(mixed, lightRim, clamp(rimAmt * 0.85, 0.0, 1.0)), 0.0, 1.0);
    }
    float dither = (fract(sin(dot(gl_FragCoord.xy, vec2(12.9898, 78.233))) * 43758.5453) - 0.5) / 255.0;
    fragColor = vec4(mixed + vec3(dither), outAlpha);
}
