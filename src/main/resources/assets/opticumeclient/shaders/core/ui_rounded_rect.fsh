#version 330
#extension GL_ARB_separate_shader_objects : require

layout(location = 0) in vec2 fragCoord;
layout(location = 1) in vec4 vertColor;
layout(location = 2) flat in vec3 rectParams;

layout(location = 0) out vec4 fragColor;

void main() {
    vec2 size = max(rectParams.xy, vec2(0.5));
    vec2 halfSize = size * 0.5;
    float raw = rectParams.z;
    // If raw < 0: outline mode where abs(raw) = thickness * 2048.0 + radius
    bool isOutline = raw < 0.0;
    float p = abs(raw);
    float thickness = isOutline ? max(0.35, floor(p / 2048.0) / 16.0) : 0.0;
    float radius = clamp(mod(p, 2048.0), 0.0, min(halfSize.x, halfSize.y));

    vec2 localPos = (fragCoord - 0.5) * size;
    vec2 q = abs(localPos) - halfSize + vec2(radius);
    float dist = length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - radius;
    float px = max(length(vec2(dFdx(dist), dFdy(dist))), 0.001);
    float aa = px * 1.05;

    float mask;
    if (isOutline) {
        float effThick = max(thickness, px);
        float alphaBoost = clamp(thickness / effThick, 0.0, 1.0);
        float outer = smoothstep(0.5 * aa, -0.5 * aa, dist);
        float inner = smoothstep(0.5 * aa, -0.5 * aa, dist + effThick);
        mask = clamp(outer - inner, 0.0, 1.0) * alphaBoost;
    } else {
        mask = smoothstep(0.5 * aa, -0.5 * aa, dist);
    }

    float outA = vertColor.a * mask;
    if (outA <= 0.003) {
        discard;
    }
    fragColor = vec4(vertColor.rgb, outA);
}
