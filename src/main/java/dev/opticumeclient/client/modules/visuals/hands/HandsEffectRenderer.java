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
import dev.opticumeclient.client.modules.optimization.AdaptiveVisualsController;
import dev.opticumeclient.client.modules.visuals.HandsModule;
import dev.opticumeclient.client.modules.visuals.targetesp.PipelineBuilder;
import net.minecraft.client.Minecraft;
import org.lwjgl.system.MemoryStack;

import java.nio.ByteBuffer;
import java.util.Optional;

/**
 * Multi-pass RenderPearl post-processing pipeline for {@link HandsModule}.
 * Ported from Desire HandsEffectRenderer and adapted for MC 26.3 Vulkan/RenderPearl.
 */
public final class HandsEffectRenderer {
    private static final HandsEffectRenderer INSTANCE = new HandsEffectRenderer();
    private static final int HANDS_UBO_SIZE = 240;

    private final HandsPipelines pipelines = new HandsPipelines();
    private final HandsBloomHelper bloomHelper = new HandsBloomHelper();
    private final HandsTrailRenderer trailRenderer = new HandsTrailRenderer();

    private RenderTarget maskTarget;
    private RenderTarget supportTarget;
    private GpuBuffer handsUbo;
    private boolean activeAutoItemColor;

    private HandsEffectRenderer() {
    }

    public static HandsEffectRenderer getInstance() {
        return INSTANCE;
    }

    public void render(RenderTarget captureTarget, RenderTarget mainTarget, HandsModule module) {
        if (captureTarget == null || mainTarget == null
                || captureTarget.getColorTextureView() == null
                || captureTarget.getDepthTextureView() == null
                || mainTarget.getColorTextureView() == null) {
            return;
        }

        CommandEncoder encoder = RenderSystem.getDevice().createCommandEncoder();
        boolean autoItemColor = module.isAutoItemColor();
        if (this.activeAutoItemColor != autoItemColor) {
            this.activeAutoItemColor = autoItemColor;
            this.bloomHelper.resetUniformCaches();
            this.trailRenderer.clearTrailTargets(encoder);
            this.bloomHelper.releaseBlurChain(this.activeAutoItemColor ? this.bloomHelper.maskBloomChain : this.bloomHelper.itemBloomChain);
        }

        AdaptiveVisualsController adaptive = AdaptiveVisualsController.getInstance();
        boolean mirrorActive = module.isMirror() && adaptive.allowHandsMirror();
        boolean trailActive = module.isTrailActive();
        boolean outerGlowActive = module.isGlowEnabled() && module.getGlowBrightness() > 0.001f;
        boolean bloomNeeded = module.isGlowEnabled() && (outerGlowActive || module.getInnerGlow() > 0.001f || trailActive);
        int outlineColor = module.getEffectiveOutlineColor();
        boolean outlineActive = module.isOutlineEnabled() && module.getOutlineWidth() > 0.001f && (outlineColor >>> 24) != 0;
        boolean combinedGlowOutline = outerGlowActive && outlineActive && (outlineColor >>> 24) == 255;

        RenderTarget blurredScene = captureTarget;
        if (mirrorActive && module.getMirrorMix() > 0.001f) {
            int mirrorLevels = Math.min(2, adaptive.getHandsBloomLevelsCap());
            blurredScene = this.bloomHelper.runBloomChain(this.pipelines, this.maskTarget, mainTarget,
                    this.bloomHelper.mirrorBlurChain, mirrorLevels,
                    (0.6f + module.getMirrorBlur() * 3.8f) * 0.25f, false, null, encoder);
        }

        ensureMaskTarget(captureTarget.width, captureTarget.height);
        drawMask(captureTarget, encoder);

        boolean nothingMode = module.isNothing();
        if (!nothingMode) {
            this.supportTarget = HandsBloomHelper.ensureRenderTarget(
                    this.supportTarget,
                    "hands-support",
                    Math.max(2, (captureTarget.width + 1) / 2),
                    Math.max(2, (captureTarget.height + 1) / 2),
                    GpuFormat.R8_UNORM
            );
            this.bloomHelper.drawBlurPass(this.maskTarget, this.supportTarget, this.pipelines.support, null, "handsSupport", encoder);
        }

        if (!trailActive) {
            this.trailRenderer.clearIfModeInactive(encoder);
        }

        RenderTarget bloomTarget = null;
        if (bloomNeeded) {
            float blur = Math.clamp(module.getGlowBlur(), 1.0f, 5.0f);
            if (module.isEnergyTrail()) {
                blur = Math.max(3.0f, blur);
            }
            int levels = Math.min(blur <= 1.0f ? 1 : 2, adaptive.getHandsBloomLevelsCap());
            float sigma = (1.5f + (blur - 1.0f) * 2.5f) / (1 << levels);
            bloomTarget = this.bloomHelper.runActiveBloomChain(this.pipelines, this.maskTarget, captureTarget, module,
                    levels, sigma, trailActive, encoder);

            if (trailActive) {
                this.trailRenderer.renderTrail(this.pipelines, bloomTarget, mainTarget, module, encoder);
            }
            if (outerGlowActive && !combinedGlowOutline) {
                this.bloomHelper.drawGlowOrOutlinePass(bloomTarget, this.maskTarget, captureTarget, mainTarget,
                        module, true, false, this.pipelines.outerGlow, encoder);
            }
        }

        if (outlineActive) {
            if (bloomTarget == null) {
                bloomTarget = this.bloomHelper.runActiveBloomChain(this.pipelines, this.maskTarget, captureTarget,
                        module, 1, 0.75f, false, encoder);
            }
            this.bloomHelper.drawGlowOrOutlinePass(
                    bloomTarget,
                    this.maskTarget,
                    captureTarget,
                    mainTarget,
                    module,
                    combinedGlowOutline,
                    true,
                    combinedGlowOutline ? this.pipelines.glowOutline : this.pipelines.outline,
                    encoder
            );
        }

        float fov = Minecraft.getInstance().options.fov().get();
        float tanHalfFov = (float) Math.tan(Math.toRadians(fov) * 0.5);
        float aspect = (float) mainTarget.width / Math.max(1, mainTarget.height);

        try (MemoryStack stack = MemoryStack.stackPush()) {
            Std140Builder builder = Std140Builder.onStack(stack, HANDS_UBO_SIZE)
                    .putVec4(module.getModeIndex(), module.getShaderStyleIndex(), module.getElapsedSeconds(), module.getShaderSpeed())
                    .putVec4(module.getShaderScale(), module.getShaderGlow(), module.getShaderOpacity(), module.getShaderShadowStrength())
                    .putVec4(module.isStars() ? 1.0f : 0.0f, module.isKeepShaderShadows() ? 1.0f : 0.0f,
                            module.isRainbowFill() ? 1.0f : 0.0f, module.isKeepFillShadows() ? 1.0f : 0.0f)
                    .putVec4(module.getFillOpacity(), module.getFillShadowStrength(), module.getRainbowSpeed(), module.getRainbowScale())
                    .putVec4(module.getMirrorMix(), module.getMirrorDistortion(), bloomNeeded ? 1.0f : 0.0f, module.getGlowBlur())
                    .putVec4(module.getGlowBrightness(), autoItemColor ? 1.0f : 0.0f, 0.0f, module.getInnerGlow())
                    .putVec4(aspect, tanHalfFov, module.getQualitySteps(), module.getMirrorBlur());
            HandsBloomHelper.putArgbVec4(builder, module.getShaderColor1());
            HandsBloomHelper.putArgbVec4(builder, module.getShaderColor2());
            HandsBloomHelper.putArgbVec4(builder, module.getFillColor());
            HandsBloomHelper.putArgbVec4(builder, module.getMirrorColor());
            HandsBloomHelper.putArgbVec4(builder, module.getGlowColor1());
            HandsBloomHelper.putArgbVec4(builder, module.getGlowColor2());
            ByteBuffer data = builder.putVec2(captureTarget.width, captureTarget.height).putVec2(0.0f, 0.0f).get();
            this.handsUbo = HandsBloomHelper.ensureUbo(this.handsUbo, HANDS_UBO_SIZE, "handsData");
            encoder.writeToBuffer(this.handsUbo.slice(), data);
        }

        RenderPipeline compositePipeline = this.pipelines.resolveCompositePipeline(nothingMode, module);
        RenderTarget effectiveBloom = bloomTarget != null ? bloomTarget : this.maskTarget;
        try (RenderPass pass = encoder.createRenderPass(() -> "handsComposite", mainTarget.getColorTextureView(), Optional.empty())) {
            pass.setPipeline(PipelineBuilder.compile(compositePipeline));
            pass.setUniform("HandSampler", captureTarget.getColorTextureView(), RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
            pass.setUniform("HandMaskSampler", this.maskTarget.getColorTextureView(), RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
            pass.setUniform("BloomSampler", effectiveBloom.getColorTextureView(), RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
            if (!nothingMode) {
                pass.setUniform("HandSupportSampler", this.supportTarget.getColorTextureView(), RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
                pass.setUniform("HandDepthSampler", captureTarget.getDepthTextureView(), RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
                pass.setUniform("BlurredSceneSampler", blurredScene.getColorTextureView(), RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
            }
            pass.setUniform("HandsData", this.handsUbo);
            pass.draw(3, 1, 0, 0);
        }
    }

    private void drawMask(RenderTarget captureTarget, CommandEncoder encoder) {
        try (RenderPass pass = encoder.createRenderPass(() -> "handsMask", this.maskTarget.getColorTextureView(), Optional.empty())) {
            pass.setPipeline(PipelineBuilder.compile(this.pipelines.mask));
            pass.setUniform("HandSampler", captureTarget.getColorTextureView(), RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
            pass.setUniform("HandDepthSampler", captureTarget.getDepthTextureView(), RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
            pass.draw(3, 1, 0, 0);
        }
    }

    private void ensureMaskTarget(int width, int height) {
        if (this.maskTarget == null) {
            this.maskTarget = new TextureTarget("hands-mask", width, height, GpuFormat.R8_UNORM, null);
        } else if (this.maskTarget.width != width || this.maskTarget.height != height) {
            this.maskTarget.resize(width, height);
            this.bloomHelper.resetUniformCaches();
        }
    }

    public void releaseGpuResources() {
        if (this.maskTarget != null) {
            this.maskTarget.destroyBuffers();
            this.maskTarget = null;
        }
        if (this.supportTarget != null) {
            this.supportTarget.destroyBuffers();
            this.supportTarget = null;
        }
        this.bloomHelper.releaseAll();
        this.trailRenderer.releaseGpuResources();
        HandsBloomHelper.closeBuffer(this.handsUbo);
        this.handsUbo = null;
    }
}
