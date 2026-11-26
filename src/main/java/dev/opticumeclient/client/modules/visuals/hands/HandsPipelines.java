package dev.opticumeclient.client.modules.visuals.hands;

import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.pipeline.BlendFunction;
import com.mojang.renderpearl.api.pipeline.CompareOp;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.pipeline.UniformType;
import dev.opticumeclient.client.modules.visuals.HandsModule;
import dev.opticumeclient.client.modules.visuals.targetesp.PipelineBuilder;
import net.minecraft.resources.Identifier;

/**
 * Holds and lazily initializes all RenderPearl {@link RenderPipeline} instances for {@link HandsEffectRenderer}.
 */
final class HandsPipelines {
    private static final String SHADER_VERTEX = "hands_screen_quad";
    private static final String SHADER_COMPOSITE = "hands_composite";
    private static final String SHADER_NOTHING_COMPOSITE = "hands_nothing_composite";

    final RenderPipeline baseComposite = createCompositePipeline(-1);
    final RenderPipeline[] styledComposites = new RenderPipeline[6];
    final RenderPipeline nothingComposite;
    final RenderPipeline mask;
    final RenderPipeline downsampleColor;
    final RenderPipeline downsampleMask;
    final RenderPipeline upsampleMask;
    final RenderPipeline gaussianColor;
    final RenderPipeline gaussianMask;
    final RenderPipeline support;
    final RenderPipeline itemDownsample;
    final RenderPipeline itemUpsample;
    final RenderPipeline itemGaussian;
    final RenderPipeline itemColor;
    final RenderPipeline outerGlow;
    final RenderPipeline outline;
    final RenderPipeline glowOutline;
    final RenderPipeline trailDisplace;
    final RenderPipeline trailEnergyDisplace;
    final RenderPipeline trailFlame;
    final RenderPipeline trailEnergy;
    final RenderPipeline trailRibbonDisplace;
    final RenderPipeline trailRibbon;
    final RenderPipeline trailBlit;

    HandsPipelines() {
        this.nothingComposite = PipelineBuilder.create()
                .location("opticumeclient/hands_nothing_composite")
                .vertexShader(shaderId(SHADER_COMPOSITE))
                .fragmentShader(shaderId(SHADER_NOTHING_COMPOSITE))
                .depthTest(CompareOp.ALWAYS_PASS)
                .writeDepth(false)
                .cull(false)
                .writeMask(true, true)
                .blend(BlendFunction.TRANSLUCENT)
                .vertexFormat(PipelineBuilder.EMPTY_VERTEX_FORMAT, PrimitiveTopology.TRIANGLES)
                .uniform("HandsData", UniformType.UNIFORM_BUFFER)
                .sampler("HandSampler")
                .sampler("HandMaskSampler")
                .sampler("BloomSampler")
                .build();

        this.mask = PipelineBuilder.create()
                .location("opticumeclient/hands_mask")
                .format(GpuFormat.R8_UNORM)
                .vertexShader(shaderId(SHADER_VERTEX))
                .fragmentShader(shaderId("hands_mask"))
                .depthTest(CompareOp.ALWAYS_PASS)
                .writeDepth(false)
                .cull(false)
                .noBlend()
                .vertexFormat(PipelineBuilder.EMPTY_VERTEX_FORMAT, PrimitiveTopology.TRIANGLES)
                .sampler("HandSampler")
                .sampler("HandDepthSampler")
                .build();

        this.downsampleColor = createBlurPassPipeline("hands_downsample", GpuFormat.RGBA8_UNORM, false);
        this.downsampleMask = createBlurPassPipeline("hands_downsample", GpuFormat.R8_UNORM, false);
        this.upsampleMask = createBlurPassPipeline("hands_upsample", GpuFormat.R8_UNORM, false);
        this.gaussianColor = createBlurPassPipeline("hands_gaussian", GpuFormat.RGBA8_UNORM, true);
        this.gaussianMask = createBlurPassPipeline("hands_gaussian", GpuFormat.R8_UNORM, true);
        this.support = createBlurPassPipeline("hands_support", GpuFormat.R8_UNORM, false);

        this.itemDownsample = createBlurPassPipeline("hands_downsample", GpuFormat.RGBA16_FLOAT, false);
        this.itemUpsample = createBlurPassPipeline("hands_upsample", GpuFormat.RGBA16_FLOAT, false);
        this.itemGaussian = createBlurPassPipeline("hands_gaussian", GpuFormat.RGBA16_FLOAT, true);

        this.itemColor = PipelineBuilder.create()
                .location("opticumeclient/hands_item_color")
                .format(GpuFormat.RGBA16_FLOAT)
                .vertexShader(shaderId(SHADER_VERTEX))
                .fragmentShader(shaderId("hands_item_color"))
                .depthTest(CompareOp.ALWAYS_PASS)
                .writeDepth(false)
                .cull(false)
                .noBlend()
                .vertexFormat(PipelineBuilder.EMPTY_VERTEX_FORMAT, PrimitiveTopology.TRIANGLES)
                .sampler("HandSampler")
                .sampler("HandMaskSampler")
                .build();

        this.outerGlow = PipelineBuilder.create()
                .location("opticumeclient/hands_outer_glow")
                .vertexShader(shaderId(SHADER_VERTEX))
                .fragmentShader(shaderId("hands_outer_glow"))
                .depthTest(CompareOp.ALWAYS_PASS)
                .writeDepth(false)
                .cull(false)
                .blend(BlendFunction.LIGHTNING)
                .vertexFormat(PipelineBuilder.EMPTY_VERTEX_FORMAT, PrimitiveTopology.TRIANGLES)
                .uniform("HandsGlow", UniformType.UNIFORM_BUFFER)
                .sampler("BloomSampler")
                .sampler("HandMaskSampler")
                .build();

        this.outline = PipelineBuilder.create()
                .location("opticumeclient/hands_outline")
                .vertexShader(shaderId(SHADER_VERTEX))
                .fragmentShader(shaderId("hands_outline"))
                .depthTest(CompareOp.ALWAYS_PASS)
                .writeDepth(false)
                .cull(false)
                .blend(BlendFunction.TRANSLUCENT)
                .vertexFormat(PipelineBuilder.EMPTY_VERTEX_FORMAT, PrimitiveTopology.TRIANGLES)
                .uniform("HandsGlow", UniformType.UNIFORM_BUFFER)
                .sampler("HandSampler")
                .sampler("BloomSampler")
                .sampler("HandMaskSampler")
                .build();

        this.glowOutline = PipelineBuilder.create()
                .location("opticumeclient/hands_glow_outline")
                .vertexShader(shaderId(SHADER_VERTEX))
                .fragmentShader(shaderId("hands_glow_outline"))
                .depthTest(CompareOp.ALWAYS_PASS)
                .writeDepth(false)
                .cull(false)
                .blend(BlendFunction.TRANSLUCENT_PREMULTIPLIED_ALPHA)
                .vertexFormat(PipelineBuilder.EMPTY_VERTEX_FORMAT, PrimitiveTopology.TRIANGLES)
                .uniform("HandsGlow", UniformType.UNIFORM_BUFFER)
                .sampler("HandSampler")
                .sampler("BloomSampler")
                .sampler("HandMaskSampler")
                .build();

        this.trailDisplace = PipelineBuilder.create()
                .location("opticumeclient/hands_trail_displace")
                .vertexShader(shaderId(SHADER_VERTEX))
                .fragmentShader(shaderId("hands_trail_displace"))
                .depthTest(CompareOp.ALWAYS_PASS)
                .writeDepth(false)
                .cull(false)
                .noBlend()
                .vertexFormat(PipelineBuilder.EMPTY_VERTEX_FORMAT, PrimitiveTopology.TRIANGLES)
                .uniform("TrailDisplace", UniformType.UNIFORM_BUFFER)
                .sampler("TrailSampler")
                .build();

        this.trailEnergyDisplace = PipelineBuilder.create()
                .location("opticumeclient/hands_trail_energy_displace")
                .vertexShader(shaderId(SHADER_VERTEX))
                .fragmentShader(shaderId("hands_trail_energy_displace"))
                .depthTest(CompareOp.ALWAYS_PASS)
                .writeDepth(false)
                .cull(false)
                .noBlend()
                .vertexFormat(PipelineBuilder.EMPTY_VERTEX_FORMAT, PrimitiveTopology.TRIANGLES)
                .uniform("TrailDisplace", UniformType.UNIFORM_BUFFER)
                .sampler("TrailSampler")
                .build();

        this.trailFlame = PipelineBuilder.create()
                .location("opticumeclient/hands_trail_flame")
                .vertexShader(shaderId(SHADER_VERTEX))
                .fragmentShader(shaderId("hands_trail_flame"))
                .depthTest(CompareOp.ALWAYS_PASS)
                .writeDepth(false)
                .cull(false)
                .blend(BlendFunction.TRANSLUCENT_PREMULTIPLIED_ALPHA)
                .vertexFormat(PipelineBuilder.EMPTY_VERTEX_FORMAT, PrimitiveTopology.TRIANGLES)
                .uniform("TrailFlame", UniformType.UNIFORM_BUFFER)
                .sampler("BloomSampler")
                .build();

        this.trailEnergy = PipelineBuilder.create()
                .location("opticumeclient/hands_trail_energy")
                .vertexShader(shaderId(SHADER_VERTEX))
                .fragmentShader(shaderId("hands_trail_energy"))
                .depthTest(CompareOp.ALWAYS_PASS)
                .writeDepth(false)
                .cull(false)
                .blend(BlendFunction.TRANSLUCENT_PREMULTIPLIED_ALPHA)
                .vertexFormat(PipelineBuilder.EMPTY_VERTEX_FORMAT, PrimitiveTopology.TRIANGLES)
                .uniform("TrailEnergy", UniformType.UNIFORM_BUFFER)
                .sampler("BloomSampler")
                .build();

        this.trailRibbonDisplace = PipelineBuilder.create()
                .location("opticumeclient/hands_trail_ribbon_displace")
                .vertexShader(shaderId(SHADER_VERTEX))
                .fragmentShader(shaderId("hands_trail_ribbon_displace"))
                .depthTest(CompareOp.ALWAYS_PASS)
                .writeDepth(false)
                .cull(false)
                .noBlend()
                .vertexFormat(PipelineBuilder.EMPTY_VERTEX_FORMAT, PrimitiveTopology.TRIANGLES)
                .uniform("TrailDisplace", UniformType.UNIFORM_BUFFER)
                .sampler("TrailSampler")
                .build();

        this.trailRibbon = PipelineBuilder.create()
                .location("opticumeclient/hands_trail_ribbon")
                .vertexShader(shaderId(SHADER_VERTEX))
                .fragmentShader(shaderId("hands_trail_ribbon"))
                .depthTest(CompareOp.ALWAYS_PASS)
                .writeDepth(false)
                .cull(false)
                .blend(BlendFunction.TRANSLUCENT_PREMULTIPLIED_ALPHA)
                .vertexFormat(PipelineBuilder.EMPTY_VERTEX_FORMAT, PrimitiveTopology.TRIANGLES)
                .uniform("TrailRibbon", UniformType.UNIFORM_BUFFER)
                .sampler("BloomSampler")
                .build();

        this.trailBlit = PipelineBuilder.create()
                .location("opticumeclient/hands_trail_blit")
                .vertexShader(shaderId(SHADER_VERTEX))
                .fragmentShader(shaderId("hands_trail_blit"))
                .depthTest(CompareOp.ALWAYS_PASS)
                .writeDepth(false)
                .cull(false)
                .blend(BlendFunction.ADDITIVE)
                .vertexFormat(PipelineBuilder.EMPTY_VERTEX_FORMAT, PrimitiveTopology.TRIANGLES)
                .sampler("TrailSampler")
                .build();
    }

    RenderPipeline resolveCompositePipeline(boolean nothingMode, HandsModule module) {
        if (nothingMode) {
            return nothingComposite;
        }
        if (module.isShader() && module.getShaderOpacity() > 0.001f) {
            int styleIdx = Math.clamp(module.getShaderStyleIndex(), 0, styledComposites.length - 1);
            if (styledComposites[styleIdx] == null) {
                styledComposites[styleIdx] = createCompositePipeline(styleIdx);
            }
            return styledComposites[styleIdx];
        }
        return baseComposite;
    }

    static Identifier shaderId(String name) {
        return Identifier.fromNamespaceAndPath("opticumeclient", "core/hands/" + name);
    }

    private static RenderPipeline createBlurPassPipeline(String fragmentName, GpuFormat format, boolean hasBlurUniform) {
        boolean isMask = format == GpuFormat.R8_UNORM;
        String suffix = isMask ? "_mask" : (format == GpuFormat.RGBA16_FLOAT ? "_item" : "_scene");
        PipelineBuilder builder = PipelineBuilder.create()
                .location("opticumeclient/" + fragmentName + suffix)
                .format(format)
                .vertexShader(shaderId(SHADER_VERTEX))
                .fragmentShader(shaderId(fragmentName))
                .depthTest(CompareOp.ALWAYS_PASS)
                .writeDepth(false)
                .cull(false)
                .noBlend()
                .vertexFormat(PipelineBuilder.EMPTY_VERTEX_FORMAT, PrimitiveTopology.TRIANGLES)
                .sampler("Sampler0");
        if (isMask) {
            builder.define("HANDS_MASK");
        }
        if (hasBlurUniform) {
            builder.uniform("HandsBlur", UniformType.UNIFORM_BUFFER);
        }
        return builder.build();
    }

    private static RenderPipeline createCompositePipeline(int styleIndex) {
        String tag = styleIndex < 0 ? "base" : String.valueOf(styleIndex);
        PipelineBuilder builder = PipelineBuilder.create()
                .location("opticumeclient/hands_composite_" + tag)
                .vertexShader(shaderId(SHADER_COMPOSITE))
                .fragmentShader(shaderId(SHADER_COMPOSITE))
                .depthTest(CompareOp.ALWAYS_PASS)
                .writeDepth(false)
                .cull(false)
                .writeMask(true, true)
                .blend(BlendFunction.TRANSLUCENT)
                .vertexFormat(PipelineBuilder.EMPTY_VERTEX_FORMAT, PrimitiveTopology.TRIANGLES)
                .uniform("HandsData", UniformType.UNIFORM_BUFFER)
                .sampler("HandSampler")
                .sampler("HandDepthSampler")
                .sampler("HandMaskSampler")
                .sampler("HandSupportSampler")
                .sampler("BlurredSceneSampler")
                .sampler("BloomSampler");
        builder.define("HANDS_STYLE", styleIndex);
        return builder.build();
    }
}
