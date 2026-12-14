#version 330
#extension GL_ARB_separate_shader_objects : require

uniform sampler2D Sampler0;

layout(location = 0) in vec2 texUv;
layout(location = 1) in vec4 vertColor;
layout(location = 2) in vec3 rectParams;
layout(location = 3) in vec2 fragCoord;

layout(location = 0) out vec4 fragColor;

vec4 sampleRow(vec2 baseUv, vec2 dx, vec2 rowOff) {
    vec2 r = baseUv + rowOff;
    vec4 s0 = texture(Sampler0, clamp(r - dx * 0.675, vec2(0.0002), vec2(0.9998)));
    vec4 s1 = texture(Sampler0, clamp(r - dx * 0.225, vec2(0.0002), vec2(0.9998)));
    vec4 s2 = texture(Sampler0, clamp(r + dx * 0.225, vec2(0.0002), vec2(0.9998)));
    vec4 s3 = texture(Sampler0, clamp(r + dx * 0.675, vec2(0.0002), vec2(0.9998)));
    return (s0 + s3) * 0.15 + (s1 + s2) * 0.35;
}

void main() {
    vec2 size = max(rectParams.xy, vec2(0.5));
    vec2 halfSize = size * 0.5;
    float radius = clamp(rectParams.z, 0.0, min(halfSize.x, halfSize.y));

    // 4x4 screen-footprint Gaussian supersampling eliminates subpixel shimmer during parallax/scroll,
    // while 1:1 unscaled icons take a single fast sample.
    vec2 dx = dFdx(texUv);
    vec2 dy = dFdy(texUv);
    vec2 texSize = max(vec2(textureSize(Sampler0, 0)), vec2(1.0));
    float footprint = max(length(dx * texSize), length(dy * texSize));
    vec4 texSample;
    if (footprint <= 1.05) {
        texSample = texture(Sampler0, clamp(texUv, vec2(0.0002), vec2(0.9998))) * vertColor;
    } else {
        vec4 r0 = sampleRow(texUv, dx, -dy * 0.675);
        vec4 r1 = sampleRow(texUv, dx, -dy * 0.225);
        vec4 r2 = sampleRow(texUv, dx,  dy * 0.225);
        vec4 r3 = sampleRow(texUv, dx,  dy * 0.675);
        texSample = ((r0 + r3) * 0.15 + (r1 + r2) * 0.35) * vertColor;
    }

    float mask = 1.0;
    vec2 paddedSize = size + vec2(2.0);
    vec2 localPos = (fragCoord - 0.5) * paddedSize;
    vec2 q = abs(localPos) - halfSize + vec2(radius);
    float dist = length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - radius;
    if (radius > 0.001) {
        float px = max(length(vec2(dFdx(dist), dFdy(dist))), 0.001);
        float aa = px * 1.05;
        mask = smoothstep(0.5 * aa, -0.5 * aa, dist);
    } else if (abs(localPos.x) > halfSize.x || abs(localPos.y) > halfSize.y) {
        discard;
    }

    float outA = texSample.a * mask;
    if (outA <= 0.003) {
        discard;
    }
    fragColor = vec4(texSample.rgb, outA);
}
