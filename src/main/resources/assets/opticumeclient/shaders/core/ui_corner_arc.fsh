#version 330
#extension GL_ARB_separate_shader_objects : require

layout(location = 0) in vec2 localPos;
layout(location = 1) in vec4 vertColor;
layout(location = 2) flat in vec3 arcParams;

layout(location = 0) out vec4 fragColor;

float sdArc(in vec2 p, in vec2 sc, in float ra, in float rb) {
    p.x = abs(p.x);
    return ((sc.y * p.x > sc.x * p.y) ? length(p - sc * ra) : abs(length(p) - ra)) - rb;
}

void main() {
    float arcR = max(2.0, arcParams.x);
    float halfT = max(0.15, arcParams.y);
    float aperture = clamp(arcParams.z, 0.05, 1.5707963);
    vec2 sc = vec2(sin(aperture), cos(aperture));

    float dCenter = sdArc(localPos, sc, arcR, 0.0);
    float px = max(length(vec2(dFdx(dCenter), dFdy(dCenter))), 0.001);
    float aa = px * 1.05;
    float effHalfT = max(halfT, 0.5 * px);
    float alphaBoost = clamp(halfT / effHalfT, 0.0, 1.0);
    float d = dCenter - effHalfT;
    float mask = smoothstep(0.5 * aa, -0.5 * aa, d) * alphaBoost;

    float outA = vertColor.a * mask;
    if (outA <= 0.003) {
        discard;
    }
    fragColor = vec4(vertColor.rgb, outA);
}
