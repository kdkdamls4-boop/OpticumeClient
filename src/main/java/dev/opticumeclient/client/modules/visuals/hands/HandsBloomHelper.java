package dev.opticumeclient.client.modules.visuals.hands;

import com.mojang.blaze3d.buffers.Std140Builder;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.commands.CommandEncoder;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.textures.FilterMode;
import dev.opticumeclient.client.modules.visuals.HandsModule;
import dev.opticumeclient.client.modules.visuals.targetesp.PipelineBuilder;
import org.lwjgl.system.MemoryStack;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Downsample/Gaussian/upsample bloom chains, glow/outline UBO caches, and GPU resource helpers for {@link HandsEffectRenderer}.
 */
final class HandsBloomHelper {
    private static final int BLUR_UBO_SIZE = 48;
    private static final int GLOW_UBO_SIZE = 80;

    final BlurChain maskBloomChain = new BlurChain("hands-bloom", GpuFormat.R8_UNORM);
    final BlurChain itemBloomChain = new BlurChain("hands-item-bloom", GpuFormat.RGBA16_FLOAT);
    final BlurChain mirrorBlurChain = new BlurChain("hands-mirror", GpuFormat.RGBA8_UNORM);

    private GpuBuffer glowUbo;
    private GpuBuffer outlineUbo;
    private final GlowUniformCache glowUniformCache = new GlowUniformCache();
    private final GlowUniformCache outlineUniformCache = new GlowUniformCache();

    void resetUniformCaches() {
        this.glowUniformCache.reset();
        this.outlineUniformCache.reset();
    }

    RenderTarget runActiveBloomChain(
            HandsPipelines pipelines,
            RenderTarget maskTarget,
            RenderTarget captureTarget,
            HandsModule module,
            int levels,
            float sigma,
            boolean upsampleTop,
            CommandEncoder encoder
    ) {
        if (module.isAutoItemColor()) {
            return runBloomChain(pipelines, maskTarget, maskTarget, this.itemBloomChain, levels, sigma, upsampleTop, captureTarget, encoder);
        }
        return runBloomChain(pipelines, maskTarget, maskTarget, this.maskBloomChain, levels, sigma, upsampleTop, null, encoder);
    }

    RenderTarget runBloomChain(
            HandsPipelines pipelines,
            RenderTarget maskTarget,
            RenderTarget source,
            BlurChain chain,
            int levels,
            float sigma,
            boolean upsampleToFirst,
            RenderTarget itemColorSource,
            CommandEncoder encoder
    ) {
        RenderTarget current = source;
        for (int i = 0; i < levels; i++) {
            int downW = Math.max(2, (current.width + 1) / 2);
            int downH = Math.max(2, (current.height + 1) / 2);
            while (chain.downLevels.size() <= i) {
                chain.downLevels.add(null);
            }
            RenderTarget levelTarget = ensureRenderTarget(chain.downLevels.get(i), chain.prefix + "-down-" + i, downW, downH, chain.format);
            chain.downLevels.set(i, levelTarget);
            if (itemColorSource != null && i == 0) {
                drawItemColorPass(pipelines, maskTarget, itemColorSource, levelTarget, encoder);
            } else {
                RenderPipeline downPipeline = chain.isMask
                        ? pipelines.downsampleMask
                        : (chain == this.itemBloomChain ? pipelines.itemDownsample : pipelines.downsampleColor);
                drawBlurPass(current, levelTarget, downPipeline, null, "handsDownsample", encoder);
            }
            current = levelTarget;
        }

        if (chain != this.mirrorBlurChain && levels == 1 && sigma <= 0.75f) {
            return current;
        }

        chain.scratch = ensureRenderTarget(chain.scratch, chain.prefix + "-scratch", current.width, current.height, chain.format);
        updateBlurUniforms(chain, current.width, current.height, sigma, encoder);
        RenderPipeline gaussianPipeline = chain.isMask
                ? pipelines.gaussianMask
                : (chain == this.itemBloomChain ? pipelines.itemGaussian : pipelines.gaussianColor);
        drawBlurPass(current, chain.scratch, gaussianPipeline, chain.horizontalUbo, "handsBlurH", encoder);
        drawBlurPass(chain.scratch, current, gaussianPipeline, chain.verticalUbo, "handsBlurV", encoder);

        if (upsampleToFirst && levels > 1) {
            RenderTarget top = chain.downLevels.getFirst();
            RenderPipeline upPipeline = chain == this.itemBloomChain ? pipelines.itemUpsample : pipelines.upsampleMask;
            drawBlurPass(current, top, upPipeline, null, "handsUpsample", encoder);
            return top;
        }
        return current;
    }

    private void drawItemColorPass(HandsPipelines pipelines, RenderTarget maskTarget, RenderTarget captureTarget,
                                   RenderTarget dst, CommandEncoder encoder) {
        try (RenderPass pass = encoder.createRenderPass(() -> "handsItemColor", dst.getColorTextureView(), Optional.empty())) {
            pass.setPipeline(PipelineBuilder.compile(pipelines.itemColor));
            pass.setUniform("HandSampler", captureTarget.getColorTextureView(), RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
            pass.setUniform("HandMaskSampler", maskTarget.getColorTextureView(), RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
            pass.draw(3, 1, 0, 0);
        }
    }

    void drawBlurPass(RenderTarget src, RenderTarget dst, RenderPipeline pipeline, GpuBuffer ubo, String label, CommandEncoder encoder) {
        try (RenderPass pass = encoder.createRenderPass(() -> label, dst.getColorTextureView(), Optional.empty())) {
            pass.setPipeline(PipelineBuilder.compile(pipeline));
            pass.setUniform("Sampler0", src.getColorTextureView(), RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
            if (ubo != null) {
                pass.setUniform("HandsBlur", ubo);
            }
            pass.draw(3, 1, 0, 0);
        }
    }

    void drawGlowOrOutlinePass(
            RenderTarget bloomTarget,
            RenderTarget maskTarget,
            RenderTarget captureTarget,
            RenderTarget dstTarget,
            HandsModule module,
            boolean includeGlow,
            boolean includeOutline,
            RenderPipeline pipeline,
            CommandEncoder encoder
    ) {
        float brightness = includeGlow ? module.getGlowBrightness() : 0.0f;
        int c1 = module.getGlowColor1();
        int c2 = module.getGlowColor2();
        int outCol = module.getEffectiveOutlineColor();
        float outWidth = includeOutline ? module.getOutlineWidth() : 0.0f;
        GpuBuffer existing = includeOutline ? this.outlineUbo : this.glowUbo;
        GpuBuffer buffer = ensureUbo(existing, GLOW_UBO_SIZE, includeOutline ? "handsOutlineData" : "handsGlowData");
        GlowUniformCache cache = includeOutline ? this.outlineUniformCache : this.glowUniformCache;
        if (buffer != existing || !cache.matches(brightness, c1, c2, outCol, maskTarget.width, maskTarget.height, outWidth, includeOutline)) {
            try (MemoryStack stack = MemoryStack.stackPush()) {
                Std140Builder builder = Std140Builder.onStack(stack, GLOW_UBO_SIZE)
                        .putVec4(brightness, module.isAutoItemColor() ? 1.0f : 0.0f, 0.0f, 0.0f);
                putArgbVec4(builder, c1);
                putArgbVec4(builder, c2);
                putArgbVec4(builder, outCol);
                ByteBuffer data = builder.putVec4(maskTarget.width, maskTarget.height, outWidth, includeOutline ? 1.0f : 0.0f).get();
                encoder.writeToBuffer(buffer.slice(), data);
            }
            cache.update(brightness, c1, c2, outCol, maskTarget.width, maskTarget.height, outWidth, includeOutline);
        }
        if (includeOutline) {
            this.outlineUbo = buffer;
        } else {
            this.glowUbo = buffer;
        }

        String label = (includeGlow && includeOutline) ? "handsGlowOutline" : (includeOutline ? "handsOutline" : "handsOuterGlow");
        try (RenderPass pass = encoder.createRenderPass(() -> label, dstTarget.getColorTextureView(), Optional.empty())) {
            pass.setPipeline(PipelineBuilder.compile(pipeline));
            pass.setUniform("BloomSampler", bloomTarget.getColorTextureView(), RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
            pass.setUniform("HandMaskSampler", maskTarget.getColorTextureView(), RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
            if (includeOutline) {
                pass.setUniform("HandSampler", captureTarget.getColorTextureView(), RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
            }
            pass.setUniform("HandsGlow", buffer);
            pass.draw(3, 1, 0, 0);
        }
    }

    private void updateBlurUniforms(BlurChain chain, int width, int height, float sigma, CommandEncoder encoder) {
        boolean ready = chain.horizontalUbo != null && !chain.horizontalUbo.isClosed()
                && chain.verticalUbo != null && !chain.verticalUbo.isClosed();
        if (ready && chain.lastWidth == width && chain.lastHeight == height && Float.compare(chain.lastSigma, sigma) == 0) {
            return;
        }
        chain.horizontalUbo = ensureUbo(chain.horizontalUbo, BLUR_UBO_SIZE, chain.prefix + "-blur-h");
        chain.verticalUbo = ensureUbo(chain.verticalUbo, BLUR_UBO_SIZE, chain.prefix + "-blur-v");

        float[] rawWeights = new float[7];
        rawWeights[0] = 1.0f;
        float totalWeight = 1.0f;
        for (int i = 1; i < rawWeights.length; i++) {
            rawWeights[i] = (float) Math.exp(-(i * i) / (2.0f * sigma * sigma));
            totalWeight += rawWeights[i] * 2.0f;
        }
        float[] offsets = new float[3];
        float[] weights = new float[3];
        for (int i = 0; i < weights.length; i++) {
            int idx = i * 2 + 1;
            float pairSum = rawWeights[idx] + rawWeights[idx + 1];
            offsets[i] = idx + (pairSum > 0.0f ? rawWeights[idx + 1] / pairSum : 0.0f);
            weights[i] = pairSum / totalWeight;
        }

        try (MemoryStack stack = MemoryStack.stackPush()) {
            for (int axis = 0; axis < 2; axis++) {
                ByteBuffer data = Std140Builder.onStack(stack, BLUR_UBO_SIZE)
                        .putVec4(axis == 0 ? 1.0f / width : 0.0f, axis == 1 ? 1.0f / height : 0.0f, 0.0f, 0.0f)
                        .putVec4(1.0f / totalWeight, weights[0], weights[1], weights[2])
                        .putVec4(offsets[0], offsets[1], offsets[2], 0.0f)
                        .get();
                encoder.writeToBuffer((axis == 0 ? chain.horizontalUbo : chain.verticalUbo).slice(), data);
            }
        }
        chain.lastWidth = width;
        chain.lastHeight = height;
        chain.lastSigma = sigma;
    }

    void releaseAll() {
        releaseBlurChain(this.maskBloomChain);
        releaseBlurChain(this.itemBloomChain);
        releaseBlurChain(this.mirrorBlurChain);
        this.glowUniformCache.reset();
        this.outlineUniformCache.reset();
        closeBuffer(this.glowUbo);
        closeBuffer(this.outlineUbo);
        this.glowUbo = null;
        this.outlineUbo = null;
    }

    void releaseBlurChain(BlurChain chain) {
        for (RenderTarget target : chain.downLevels) {
            if (target != null) {
                target.destroyBuffers();
            }
        }
        chain.downLevels.clear();
        if (chain.scratch != null) {
            chain.scratch.destroyBuffers();
            chain.scratch = null;
        }
        closeBuffer(chain.horizontalUbo);
        closeBuffer(chain.verticalUbo);
        chain.horizontalUbo = null;
        chain.verticalUbo = null;
        chain.lastSigma = Float.NaN;
    }

    static RenderTarget ensureRenderTarget(RenderTarget existing, String name, int width, int height, GpuFormat format) {
        if (existing == null) {
            return new TextureTarget(name, width, height, format, null);
        }
        if (existing.width != width || existing.height != height) {
            existing.resize(width, height);
        }
        return existing;
    }

    static GpuBuffer ensureUbo(GpuBuffer existing, int size, String label) {
        if (existing != null && !existing.isClosed()) {
            return existing;
        }
        return RenderSystem.getDevice().createBuffer(() -> label, GpuBuffer.USAGE_UNIFORM | GpuBuffer.USAGE_COPY_DST, size);
    }

    static void putArgbVec4(Std140Builder builder, int argb) {
        builder.putVec4(
                ((argb >>> 16) & 0xFF) / 255.0f,
                ((argb >>> 8) & 0xFF) / 255.0f,
                (argb & 0xFF) / 255.0f,
                ((argb >>> 24) & 0xFF) / 255.0f
        );
    }

    static void closeBuffer(GpuBuffer buffer) {
        if (buffer != null && !buffer.isClosed()) {
            buffer.close();
        }
    }

    static final class BlurChain {
        final String prefix;
        final GpuFormat format;
        final boolean isMask;
        final List<RenderTarget> downLevels = new ArrayList<>(2);
        RenderTarget scratch;
        GpuBuffer horizontalUbo;
        GpuBuffer verticalUbo;
        int lastWidth;
        int lastHeight;
        float lastSigma = Float.NaN;

        BlurChain(String prefix, GpuFormat format) {
            this.prefix = prefix;
            this.format = format;
            this.isMask = format == GpuFormat.R8_UNORM;
        }
    }

    static final class GlowUniformCache {
        float intensity = Float.NaN;
        int glowColor1;
        int glowColor2;
        int outlineColor;
        int width = -1;
        int height = -1;
        float outlineWidth = Float.NaN;
        boolean includeOutline;

        boolean matches(float intensity, int glowColor1, int glowColor2, int outlineColor,
                        int width, int height, float outlineWidth, boolean includeOutline) {
            return Float.compare(this.intensity, intensity) == 0
                    && this.glowColor1 == glowColor1
                    && this.glowColor2 == glowColor2
                    && this.outlineColor == outlineColor
                    && this.width == width
                    && this.height == height
                    && Float.compare(this.outlineWidth, outlineWidth) == 0
                    && this.includeOutline == includeOutline;
        }

        void update(float intensity, int glowColor1, int glowColor2, int outlineColor,
                    int width, int height, float outlineWidth, boolean includeOutline) {
            this.intensity = intensity;
            this.glowColor1 = glowColor1;
            this.glowColor2 = glowColor2;
            this.outlineColor = outlineColor;
            this.width = width;
            this.height = height;
            this.outlineWidth = outlineWidth;
            this.includeOutline = includeOutline;
        }

        void reset() {
            this.intensity = Float.NaN;
            this.width = -1;
            this.height = -1;
            this.outlineWidth = Float.NaN;
        }
    }
}
