package dev.opticumeclient.client.modules.visuals.hands;

import com.mojang.blaze3d.buffers.Std140Builder;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.commands.CommandEncoder;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.textures.FilterMode;
import dev.opticumeclient.client.modules.visuals.HandsModule;
import dev.opticumeclient.client.modules.visuals.targetesp.PipelineBuilder;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.world.item.ItemUseAnimation;
import org.joml.Vector4f;
import org.lwjgl.system.MemoryStack;

import java.nio.ByteBuffer;
import java.util.Optional;

/**
 * Ping-pong displacement trail renderer (Flame, Energy, Ribbon) for {@link HandsEffectRenderer}.
 */
final class HandsTrailRenderer {
    private static final int TRAIL_DISPLACE_UBO_SIZE = 48;
    private static final int TRAIL_FLAME_UBO_SIZE = 48;
    private static final int TRAIL_ENERGY_UBO_SIZE = 64;
    private static final int TRAIL_RIBBON_UBO_SIZE = 64;

    private TextureTarget trailHistoryA;
    private TextureTarget trailHistoryB;
    private GpuBuffer trailDisplaceUbo;
    private GpuBuffer trailFlameUbo;
    private GpuBuffer trailEnergyUbo;
    private GpuBuffer trailRibbonUbo;

    private long lastTrailTimeNs;
    private double ribbonWaveTime;
    private int ribbonFrameSeed;
    private float smoothedRibbonLength;
    private float smoothedRibbonStrength;
    private boolean ribbonStateInitialized;
    private float hitImpulse;
    private boolean wasSwinging;
    private float prevCameraYaw;
    private float prevCameraPitch;
    private boolean hasPrevCamera;
    int activeTrailMode = -1;

    void clearIfModeInactive(CommandEncoder encoder) {
        if (this.activeTrailMode != -1) {
            clearTrailTargets(encoder);
            this.activeTrailMode = -1;
            resetTrailMotionState();
        }
    }

    void renderTrail(HandsPipelines pipelines, RenderTarget bloomTarget, RenderTarget mainTarget,
                     HandsModule module, CommandEncoder encoder) {
        ensureTrailTargets(bloomTarget.width, bloomTarget.height, encoder);
        boolean energy = module.isEnergyTrail();
        boolean ribbon = module.isRibbonTrail();
        int trailModeId = module.getTrailModeIndex();
        if (this.activeTrailMode != trailModeId) {
            clearTrailTargets(encoder);
            this.activeTrailMode = trailModeId;
            resetTrailMotionState();
        }

        long nowNs = System.nanoTime();
        float delta = this.lastTrailTimeNs > 0L
                ? Math.min(0.1f, (float) (nowNs - this.lastTrailTimeNs) / 1.0E9f)
                : (1.0f / 60.0f);
        this.lastTrailTimeNs = nowNs;

        float timeSec = (float) (nowNs % 100000000000L) / 1.0E9f;
        Minecraft mc = Minecraft.getInstance();
        if (ribbon) {
            updateRibbonState(module, mc, delta);
            timeSec = (float) this.ribbonWaveTime;
        }

        float speedFactor = module.getEnergySpeed();
        float liftSpeed = ribbon
                ? module.getRibbonLift()
                : (energy ? 0.035f * speedFactor : module.getTrailLift());
        float sway = ribbon ? 0.0f : (energy ? 0.018f * speedFactor : module.getTrailSway());
        float camLag = ribbon
                ? module.getRibbonCameraLag()
                : (energy ? module.getEnergyCameraLag() : module.getTrailCameraLag());
        float tau5 = (float) (Math.PI * 8.0 / 5.0);
        float offsetY = liftSpeed * delta;
        float offsetX = ((float) Math.sin(timeSec * tau5) - (float) Math.sin((timeSec - delta) * tau5)) * sway;

        float camDx = 0.0f;
        float camDy = 0.0f;
        Camera camera = mc.gameRenderer != null ? mc.gameRenderer.mainCamera() : null;
        if (camera != null) {
            float yaw = camera.yRot();
            float pitch = camera.xRot();
            if (this.hasPrevCamera) {
                float dyaw = yaw - this.prevCameraYaw;
                while (dyaw > 180.0f) dyaw -= 360.0f;
                while (dyaw < -180.0f) dyaw += 360.0f;
                float dpitch = pitch - this.prevCameraPitch;
                float fov = Math.max(1.0f, mc.options.fov().get());
                camDx = Math.clamp(-(dyaw / fov) * camLag, -0.25f, 0.25f);
                camDy = Math.clamp((dpitch / fov) * camLag, -0.25f, 0.25f);
            }
            this.prevCameraYaw = yaw;
            this.prevCameraPitch = pitch;
            this.hasPrevCamera = true;
        }

        boolean swinging = mc.player != null && mc.player.isSwinging();
        boolean hitImpulseTriggered = module.isNormalTrail() && module.isTrailHitBlow() && swinging && !this.wasSwinging;
        this.wasSwinging = swinging;
        if (hitImpulseTriggered) {
            this.hitImpulse = 1.0f;
        }

        float fadeRate = (ribbon
                ? 0.045f / Math.max(0.15f, this.smoothedRibbonLength)
                : (energy ? 0.048f / Math.max(0.4f, module.getEnergyLength()) : module.getTrailFadeSpeed()))
                + this.hitImpulse * module.getTrailHitBlowStrength() * 0.012f;
        this.hitImpulse = Math.max(0.0f, this.hitImpulse - delta / 0.45f);
        float turbulence = ribbon
                ? module.getRibbonBend()
                : (energy ? 0.32f * speedFactor : module.getTrailTurbulence());
        float flicker = (!ribbon && !energy) ? module.getTrailFlicker() : 0.0f;

        try (MemoryStack stack = MemoryStack.stackPush()) {
            ByteBuffer data = Std140Builder.onStack(stack, TRAIL_DISPLACE_UBO_SIZE)
                    .putVec2(offsetX + camDx, offsetY + camDy)
                    .putVec2(this.trailHistoryA.width, this.trailHistoryA.height)
                    .putVec4(fadeRate, timeSec, delta, turbulence)
                    .putVec4(ribbon ? module.getRibbonWaveSpeed() : flicker, ribbon ? this.ribbonFrameSeed : 0.0f, 0.0f, 0.0f)
                    .get();
            this.trailDisplaceUbo = HandsBloomHelper.ensureUbo(this.trailDisplaceUbo, TRAIL_DISPLACE_UBO_SIZE, "handsTrailDisplaceData");
            encoder.writeToBuffer(this.trailDisplaceUbo.slice(), data);
        }

        try (RenderPass pass = encoder.createRenderPass(
                () -> "handsTrailDisplace",
                this.trailHistoryB.getColorTextureView(),
                Optional.of(new Vector4f(0.0f))
        )) {
            pass.setPipeline(PipelineBuilder.compile(
                    ribbon ? pipelines.trailRibbonDisplace : (energy ? pipelines.trailEnergyDisplace : pipelines.trailDisplace)
            ));
            pass.setUniform("TrailSampler", this.trailHistoryA.getColorTextureView(), RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
            pass.setUniform("TrailDisplace", this.trailDisplaceUbo);
            pass.draw(3, 1, 0, 0);
        }

        if (ribbon) {
            drawRibbonStampPass(pipelines, encoder, bloomTarget, module, delta, timeSec);
        } else if (energy) {
            drawEnergyStampPass(pipelines, encoder, bloomTarget, module, delta, timeSec);
        } else {
            drawFlameStampPass(pipelines, encoder, bloomTarget, module, delta);
        }

        try (RenderPass pass = encoder.createRenderPass(() -> "handsTrailBlit", mainTarget.getColorTextureView(), Optional.empty())) {
            pass.setPipeline(PipelineBuilder.compile(pipelines.trailBlit));
            pass.setUniform("TrailSampler", this.trailHistoryB.getColorTextureView(), RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
            pass.draw(3, 1, 0, 0);
        }

        TextureTarget swap = this.trailHistoryA;
        this.trailHistoryA = this.trailHistoryB;
        this.trailHistoryB = swap;
    }

    private void drawFlameStampPass(HandsPipelines pipelines, CommandEncoder encoder, RenderTarget bloomTarget,
                                    HandsModule module, float delta) {
        try (MemoryStack stack = MemoryStack.stackPush()) {
            Std140Builder builder = Std140Builder.onStack(stack, TRAIL_FLAME_UBO_SIZE)
                    .putVec4(module.getGlowBrightness(), module.isAutoItemColor() ? 1.0f : 0.0f, 0.0f, delta);
            HandsBloomHelper.putArgbVec4(builder, module.getGlowColor1());
            HandsBloomHelper.putArgbVec4(builder, module.getGlowColor2());
            this.trailFlameUbo = HandsBloomHelper.ensureUbo(this.trailFlameUbo, TRAIL_FLAME_UBO_SIZE, "handsTrailFlameData");
            encoder.writeToBuffer(this.trailFlameUbo.slice(), builder.get());
        }

        try (RenderPass pass = encoder.createRenderPass(() -> "handsTrailFlame", this.trailHistoryB.getColorTextureView(), Optional.empty())) {
            pass.setPipeline(PipelineBuilder.compile(pipelines.trailFlame));
            pass.setUniform("BloomSampler", bloomTarget.getColorTextureView(), RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
            pass.setUniform("TrailFlame", this.trailFlameUbo);
            pass.draw(3, 1, 0, 0);
        }
    }

    private void drawEnergyStampPass(HandsPipelines pipelines, CommandEncoder encoder, RenderTarget bloomTarget,
                                     HandsModule module, float delta, float timeSec) {
        try (MemoryStack stack = MemoryStack.stackPush()) {
            Std140Builder builder = Std140Builder.onStack(stack, TRAIL_ENERGY_UBO_SIZE)
                    .putVec4(module.getGlowBrightness(), module.isAutoItemColor() ? 1.0f : 0.0f, 0.0f, delta)
                    .putVec4(timeSec, module.getEnergyBrightness(), module.getEnergyPulse(), 0.0f);
            HandsBloomHelper.putArgbVec4(builder, module.getGlowColor1());
            HandsBloomHelper.putArgbVec4(builder, module.getGlowColor2());
            this.trailEnergyUbo = HandsBloomHelper.ensureUbo(this.trailEnergyUbo, TRAIL_ENERGY_UBO_SIZE, "handsTrailEnergyData");
            encoder.writeToBuffer(this.trailEnergyUbo.slice(), builder.get());
        }

        try (RenderPass pass = encoder.createRenderPass(() -> "handsTrailEnergy", this.trailHistoryB.getColorTextureView(), Optional.empty())) {
            pass.setPipeline(PipelineBuilder.compile(pipelines.trailEnergy));
            pass.setUniform("BloomSampler", bloomTarget.getColorTextureView(), RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
            pass.setUniform("TrailEnergy", this.trailEnergyUbo);
            pass.draw(3, 1, 0, 0);
        }
    }

    private void drawRibbonStampPass(HandsPipelines pipelines, CommandEncoder encoder, RenderTarget bloomTarget,
                                     HandsModule module, float delta, float timeSec) {
        float effectiveExposure = module.getGlowBrightness() * module.getRibbonBrightness() * this.smoothedRibbonStrength;
        if (effectiveExposure <= 0.001f) {
            return;
        }
        try (MemoryStack stack = MemoryStack.stackPush()) {
            Std140Builder builder = Std140Builder.onStack(stack, TRAIL_RIBBON_UBO_SIZE)
                    .putVec4(effectiveExposure, timeSec, delta, module.getRibbonWidth())
                    .putVec4(module.getRibbonBend(), (float) bloomTarget.width / Math.max(1, bloomTarget.height),
                            module.isAutoItemColor() ? 1.0f : 0.0f, 0.0f);
            HandsBloomHelper.putArgbVec4(builder, module.getGlowColor1());
            HandsBloomHelper.putArgbVec4(builder, module.getGlowColor2());
            this.trailRibbonUbo = HandsBloomHelper.ensureUbo(this.trailRibbonUbo, TRAIL_RIBBON_UBO_SIZE, "handsTrailRibbonData");
            encoder.writeToBuffer(this.trailRibbonUbo.slice(), builder.get());
        }

        try (RenderPass pass = encoder.createRenderPass(() -> "handsTrailRibbon", this.trailHistoryB.getColorTextureView(), Optional.empty())) {
            pass.setPipeline(PipelineBuilder.compile(pipelines.trailRibbon));
            pass.setUniform("BloomSampler", bloomTarget.getColorTextureView(), RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
            pass.setUniform("TrailRibbon", this.trailRibbonUbo);
            pass.draw(3, 1, 0, 0);
        }
    }

    private void updateRibbonState(HandsModule module, Minecraft mc, float delta) {
        float targetLength = module.getRibbonLength();
        float targetStrength = 1.0f;
        boolean consuming = false;
        if (mc.player != null && mc.player.isUsingItem()) {
            ItemUseAnimation anim = mc.player.getUseItem().getUseAnimation();
            consuming = anim == ItemUseAnimation.EAT || anim == ItemUseAnimation.DRINK;
        }
        if (consuming) {
            targetLength = module.isRibbonOnEat() ? module.getRibbonEatLength() : 0.15f;
            targetStrength = module.isRibbonOnEat() ? module.getRibbonEatStrength() : 0.0f;
        } else if (mc.player != null && mc.player.isSwinging()) {
            targetLength = module.isRibbonOnHit() ? module.getRibbonHitLength() : 0.15f;
            targetStrength = module.isRibbonOnHit() ? module.getRibbonHitStrength() : 0.0f;
        }
        float alpha = this.ribbonStateInitialized ? (float) (-Math.expm1(-delta * 16.0f)) : 1.0f;
        this.smoothedRibbonLength += (targetLength - this.smoothedRibbonLength) * alpha;
        this.smoothedRibbonStrength += (targetStrength - this.smoothedRibbonStrength) * alpha;
        this.ribbonStateInitialized = true;
        this.ribbonWaveTime += delta * module.getRibbonWaveSpeed();
        this.ribbonFrameSeed = (this.ribbonFrameSeed + 1) & 4095;
    }

    private void ensureTrailTargets(int width, int height, CommandEncoder encoder) {
        if (this.trailHistoryA == null) {
            this.trailHistoryA = new TextureTarget("hands-trail-a", width, height, GpuFormat.RGBA8_UNORM, null);
            this.trailHistoryB = new TextureTarget("hands-trail-b", width, height, GpuFormat.RGBA8_UNORM, null);
            clearTrailTargets(encoder);
        } else if (this.trailHistoryA.width != width || this.trailHistoryA.height != height) {
            this.trailHistoryA.resize(width, height);
            this.trailHistoryB.resize(width, height);
            clearTrailTargets(encoder);
        }
    }

    void clearTrailTargets(CommandEncoder encoder) {
        if (this.trailHistoryA != null && this.trailHistoryB != null) {
            encoder.clearColorTexture(this.trailHistoryA.getColorTexture(), new Vector4f(0.0f));
            encoder.clearColorTexture(this.trailHistoryB.getColorTexture(), new Vector4f(0.0f));
        }
    }

    void resetTrailMotionState() {
        this.lastTrailTimeNs = 0L;
        this.hitImpulse = 0.0f;
        this.wasSwinging = false;
        this.hasPrevCamera = false;
        this.ribbonWaveTime = 0.0;
        this.ribbonFrameSeed = 0;
        this.ribbonStateInitialized = false;
    }

    void releaseGpuResources() {
        if (this.trailHistoryA != null) {
            this.trailHistoryA.destroyBuffers();
            this.trailHistoryA = null;
        }
        if (this.trailHistoryB != null) {
            this.trailHistoryB.destroyBuffers();
            this.trailHistoryB = null;
        }
        resetTrailMotionState();
        this.activeTrailMode = -1;
        HandsBloomHelper.closeBuffer(this.trailDisplaceUbo);
        HandsBloomHelper.closeBuffer(this.trailFlameUbo);
        HandsBloomHelper.closeBuffer(this.trailEnergyUbo);
        HandsBloomHelper.closeBuffer(this.trailRibbonUbo);
        this.trailDisplaceUbo = null;
        this.trailFlameUbo = null;
        this.trailEnergyUbo = null;
        this.trailRibbonUbo = null;
    }
}
