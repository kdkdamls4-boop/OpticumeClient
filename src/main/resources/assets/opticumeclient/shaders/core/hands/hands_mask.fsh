#version 330
#extension GL_ARB_separate_shader_objects : require

uniform sampler2D HandSampler;
uniform sampler2D HandDepthSampler;

layout(location = 0) in vec2 TexCoord;
layout(location = 0) out vec4 fragColor;

void main() {
    float alpha = texture(HandSampler, TexCoord).a;
    float depth = texture(HandDepthSampler, TexCoord).r;
#ifdef RENDERPEARL_DEPTH_IS_ZERO_TO_ONE
    float depthCoverage = step(0.000001, depth);
#else
    float depthCoverage = 1.0 - step(0.999999, depth);
#endif
    float coverage = max(smoothstep(0.001, 0.08, alpha), depthCoverage);
    fragColor = vec4(coverage);
}
