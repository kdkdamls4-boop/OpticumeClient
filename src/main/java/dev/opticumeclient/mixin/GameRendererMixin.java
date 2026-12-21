package dev.opticumeclient.mixin;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import dev.opticumeclient.client.modules.ModuleManager;
import dev.opticumeclient.client.modules.combat.FakeLagModule;
import dev.opticumeclient.client.modules.movement.BlinkModule;
import dev.opticumeclient.client.modules.movement.ScaffoldModule;
import dev.opticumeclient.client.modules.movement.TargetStrafeModule;
import dev.opticumeclient.client.modules.visuals.AspectRatioModule;
import dev.opticumeclient.client.modules.visuals.BlockESPModule;
import dev.opticumeclient.client.modules.visuals.BlockOverlayModule;
import dev.opticumeclient.client.modules.visuals.ChinaHatModule;
import dev.opticumeclient.client.modules.visuals.FireworkESPModule;
import dev.opticumeclient.client.modules.visuals.HandsModule;
import dev.opticumeclient.client.modules.visuals.JumpCirclesModule;
import dev.opticumeclient.client.modules.visuals.KillEffectModule;
import dev.opticumeclient.client.modules.visuals.NoBobModule;
import dev.opticumeclient.client.modules.visuals.NoRenderModule;
import dev.opticumeclient.client.modules.visuals.ObjectInfoModule;
import dev.opticumeclient.client.modules.visuals.ParticlesModule;
import dev.opticumeclient.client.modules.visuals.PopChamsModule;
import dev.opticumeclient.client.modules.visuals.PotsTimerModule;
import dev.opticumeclient.client.modules.visuals.PredictionsModule;
import dev.opticumeclient.client.modules.visuals.TargetEspModule;
import dev.opticumeclient.client.modules.visuals.TntTimerModule;
import dev.opticumeclient.client.modules.visuals.TrailsModule;
import dev.opticumeclient.client.modules.visuals.hands.HandsEffectRenderer;
import dev.opticumeclient.client.modules.visuals.targetesp.BufferPool;
import dev.opticumeclient.client.modules.visuals.targetesp.SurfaceLightingPass;
import dev.opticumeclient.client.modules.visuals.targetesp.TargetEspFrame;
import dev.opticumeclient.client.modules.visuals.targetesp.TargetEspLightning;
import dev.opticumeclient.client.modules.visuals.targetesp.TargetEspRenderer;
import dev.opticumeclient.client.modules.visuals.targetesp.WorldProjection;
import dev.opticumeclient.client.render.KawaseBlurRenderer;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.state.GameRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Environment(EnvType.CLIENT)
@Mixin(GameRenderer.class)
public abstract class GameRendererMixin {

    private static final PoseStack REUSABLE_MATRICES = new PoseStack();

    @Shadow @Final private Minecraft minecraft;
    @Shadow @Final private GameRenderState gameRenderState;
    @Shadow @Final private Camera mainCamera;
    @Shadow @Final private RenderTarget mainRenderTarget;

    @Unique
    private final Matrix4f opticume$worldProjection = new Matrix4f();
    @Unique
    private final PoseStack opticume$worldPoseStack = new PoseStack();
    @Unique
    private final Quaternionf opticume$worldCameraRot = new Quaternionf();
    @Unique
    private final Matrix4f opticume$worldViewMatrix = new Matrix4f();
    @Unique
    private final Matrix4f opticume$worldProjMatrix = new Matrix4f();
    @Unique
    private float opticume$savedBob = Float.NaN;
    @Unique
    private CameraRenderState opticume$savedBobState = null;

    @Inject(method = "shouldRenderBlockOutline", at = @At("HEAD"), cancellable = true)
    private void opticume$hideVanillaBlockOutline(CallbackInfoReturnable<Boolean> cir) {
        if (BlockOverlayModule.hidesVanillaOutline()) {
            cir.setReturnValue(false);
        }
    }

    @ModifyArg(
            method = "renderLevel",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/renderer/ProjectionMatrixBuffer;getBuffer(Lorg/joml/Matrix4f;)Lcom/mojang/renderpearl/api/buffers/GpuBufferSlice;"
            ),
            index = 0
    )
    private Matrix4f opticume$captureWorldProjection(Matrix4f projection) {
        this.opticume$worldProjection.set(projection);
        return projection;
    }

    @Inject(
            method = "renderLevel",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/renderer/GameRenderer;render3dHud(Lnet/minecraft/client/renderer/state/level/CameraRenderState;Lnet/minecraft/client/renderer/state/level/PlayerRenderState;Lnet/minecraft/client/renderer/state/OptionsRenderState;Z)V"
            )
    )
    private void opticume$renderTargetEspInWorld(CallbackInfo ci) {
        if (this.minecraft.player == null || this.minecraft.level == null) {
            return;
        }

        TargetEspModule targetEsp = TargetEspModule.getInstance();
        boolean targetEspEnabled = targetEsp != null && targetEsp.isEnabled();
        boolean targetEspFadeOut = !targetEspEnabled && TargetEspRenderer.hasActiveTarget();
        PredictionsModule predictions = PredictionsModule.getInstance();
        boolean predictionsEnabled = predictions != null && predictions.isEnabled();
        BlockOverlayModule blockOverlay = BlockOverlayModule.getInstance();
        boolean blockOverlayEnabled = blockOverlay != null && blockOverlay.isEnabled();
        ParticlesModule particles = ParticlesModule.getInstance();
        boolean particlesEnabled = particles != null && particles.isEnabled();
        ChinaHatModule chinaHat = ChinaHatModule.getInstance();
        boolean chinaHatEnabled = chinaHat != null && chinaHat.isEnabled();
        JumpCirclesModule jumpCircles = JumpCirclesModule.getInstance();
        boolean jumpCirclesEnabled = jumpCircles != null && jumpCircles.isEnabled();
        PopChamsModule popChams = PopChamsModule.getInstance();
        boolean popChamsEnabled = popChams != null && popChams.isEnabled();
        TrailsModule trails = TrailsModule.getInstance();
        boolean trailsEnabled = trails != null && trails.isEnabled();
        KillEffectModule killEffect = KillEffectModule.getInstance();
        boolean killEffectEnabled = killEffect != null && killEffect.isEnabled();
        ObjectInfoModule objInfo = ObjectInfoModule.getInstance();
        boolean objInfoEnabled = objInfo != null && objInfo.isEnabled();
        BlockESPModule blockEsp = BlockESPModule.getInstance();
        boolean blockEspEnabled = blockEsp != null && blockEsp.isEnabled();
        TntTimerModule tntTimer = TntTimerModule.getInstance();
        boolean tntTimerEnabled = tntTimer != null && tntTimer.isEnabled();
        PotsTimerModule potsTimer = PotsTimerModule.getInstance();
        boolean potsTimerEnabled = potsTimer != null && potsTimer.isEnabled();
        FireworkESPModule fireworkEsp = FireworkESPModule.getInstance();
        boolean fireworkEspEnabled = fireworkEsp != null && fireworkEsp.isEnabled();
        FakeLagModule fakeLag = FakeLagModule.getInstance();
        boolean fakeLagEnabled = fakeLag != null && fakeLag.isEnabled();
        BlinkModule blink = BlinkModule.getInstance();
        boolean blinkEnabled = blink != null && blink.isEnabled();
        TargetStrafeModule targetStrafe = TargetStrafeModule.getInstance();
        boolean targetStrafeEnabled = targetStrafe != null && targetStrafe.isEnabled();
        ScaffoldModule scaffold = ScaffoldModule.getInstance();
        boolean scaffoldEnabled = scaffold != null && scaffold.isEnabled();

        if (!targetEspEnabled && !targetEspFadeOut && !predictionsEnabled && !blockOverlayEnabled
                && !particlesEnabled && !chinaHatEnabled && !jumpCirclesEnabled && !popChamsEnabled
                && !trailsEnabled && !killEffectEnabled && !objInfoEnabled && !blockEspEnabled
                && !tntTimerEnabled && !potsTimerEnabled && !fireworkEspEnabled && !fakeLagEnabled
                && !blinkEnabled && !targetStrafeEnabled && !scaffoldEnabled) {
            return;
        }

        CameraRenderState cameraState = this.gameRenderState.levelRenderState.cameraRenderState;
        PoseStack poseStack = this.opticume$worldPoseStack;
        while (!poseStack.isEmpty()) {
            poseStack.popPose();
        }
        poseStack.setIdentity();
        if (cameraState != null && cameraState.orientation != null) {
            poseStack.rotate(this.opticume$worldCameraRot.set(cameraState.orientation).conjugate());
        } else if (this.mainCamera != null) {
            poseStack.rotate(this.opticume$worldCameraRot.set(this.mainCamera.rotation()).conjugate());
        }

        Matrix4f viewMatrix = this.opticume$worldViewMatrix.set(poseStack.last().pose());
        Matrix4f projMatrix = this.opticume$worldProjMatrix.set(this.opticume$worldProjection);
        WorldProjection.set(viewMatrix, projMatrix);

        DeltaTracker tracker = this.minecraft.getDeltaTracker();
        float partialTicks = tracker.getGameTimeDeltaPartialTick(true);
        TargetEspFrame frame = new TargetEspFrame(
                tracker,
                poseStack,
                this.mainCamera.position(),
                partialTicks,
                projMatrix,
                viewMatrix
        );

        TargetEspRenderer.beginWorldFrame();
        if (targetEspEnabled) {
            targetEsp.renderWorld(frame);
        } else if (targetEspFadeOut) {
            TargetEspRenderer.renderFadeOut(frame);
        }

        if (predictionsEnabled) {
            predictions.renderWorld(frame);
        }

        if (blockOverlayEnabled) {
            blockOverlay.renderWorld(frame);
        }

        if (particlesEnabled) {
            particles.renderWorld(frame);
        }

        if (chinaHatEnabled) {
            chinaHat.renderWorld(frame);
        }

        if (jumpCirclesEnabled) {
            jumpCircles.renderWorld(frame);
        }

        if (popChamsEnabled) {
            popChams.renderWorld(frame);
        }

        if (trailsEnabled) {
            trails.renderWorld(frame);
        }

        if (killEffectEnabled) {
            killEffect.renderWorld(frame);
        }

        if (objInfoEnabled) {
            objInfo.renderWorld(frame);
        }

        if (blockEspEnabled) {
            blockEsp.renderWorld(frame);
        }

        if (tntTimerEnabled) {
            tntTimer.renderWorld(frame);
        }

        if (potsTimerEnabled) {
            potsTimer.renderWorld(frame);
        }

        if (fireworkEspEnabled) {
            fireworkEsp.renderWorld(frame);
        }

        if (fakeLagEnabled) {
            fakeLag.renderWorld(frame);
        }

        if (blinkEnabled) {
            blink.renderWorld(frame);
        }

        if (targetStrafeEnabled) {
            targetStrafe.renderWorld(frame);
        }

        if (scaffoldEnabled) {
            scaffold.renderWorld(frame);
        }
    }

    @Inject(
            method = "render",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/renderer/LevelRenderer;blitEntityOutline()V",
                    shift = At.Shift.AFTER
            )
    )
    private void opticume$renderDeferredTargetEsp(CallbackInfo ci) {
        TargetEspRenderer.renderDeferred();
    }

    @Inject(
            method = "render",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/gui/render/GuiRenderer;render()V"
            )
    )
    private void opticume$captureWorldBlurBeforeGui(CallbackInfo ci) {
        if (this.minecraft.level != null && this.minecraft.player != null) {
            KawaseBlurRenderer.onBeforeGuiRender();
        }
    }

    @Inject(method = "processBlurEffect", at = @At("HEAD"), cancellable = true)
    private void opticume$captureMenuBlur(CallbackInfo ci) {
        if (KawaseBlurRenderer.consumeMenuBlurRequest()) {
            KawaseBlurRenderer.captureMenuNow();
            ci.cancel();
        }
    }

    @Inject(method = "render", at = @At("RETURN"))
    private void opticume$endTargetEspFrame(CallbackInfo ci) {
        SurfaceLightingPass.resetFrame();
        TargetEspLightning.endFrame();
        BufferPool.getInstance().clear();
        dev.opticumeclient.client.modules.optimization.AdaptiveVisualsController.getInstance().onFrameEnd();
    }

    @Inject(method = "resetData", at = @At("HEAD"))
    private void opticume$onResetData(CallbackInfo ci) {
        TargetEspRenderer.releaseGpuResources();
        KawaseBlurRenderer.releaseGpuResources();
        HandsModule.releaseActiveGpuResources();
        dev.opticumeclient.client.modules.visuals.ambience.WorldRenderBridge.releaseSharedGpuResources();
        dev.opticumeclient.client.modules.visuals.ambience.SkyPipelines.getInstance().releaseGpuResources();
        dev.opticumeclient.client.modules.visuals.ambience.AmbienceSaturationProgram.getInstance().releaseGpuResources();
        dev.opticumeclient.client.modules.visuals.ambience.FogBlurRenderer.getInstance().releaseGpuResources();
        dev.opticumeclient.client.modules.visuals.ambience.WetShaderRenderer.getInstance().releaseGpuResources();
        dev.opticumeclient.client.modules.visuals.atmosphere.AtmosphereRenderer.getInstance().releaseGpuResources();
        dev.opticumeclient.client.modules.visuals.ambience.MotionBlurRenderer.getInstance().releaseGpuResources();
        JumpCirclesModule jumpCircles = JumpCirclesModule.getInstance();
        if (jumpCircles != null) {
            jumpCircles.releaseGpuResources();
        }
    }

    @Redirect(
            method = "renderItemInHand",
            at = @At(
                    value = "INVOKE",
                    target = "Lcom/mojang/blaze3d/pipeline/RenderTarget;getColorTextureView()Lcom/mojang/renderpearl/api/textures/GpuTextureView;"
            )
    )
    private GpuTextureView opticume$redirectHandsColorTarget(RenderTarget instance) {
        if (HandsModule.isCapturingActive()) {
            TextureTarget capture = HandsModule.getActiveCaptureTarget();
            if (capture != null && capture.getColorTextureView() != null) {
                return capture.getColorTextureView();
            }
        }
        return instance.getColorTextureView();
    }

    @ModifyArg(
            method = "renderItemInHand",
            at = @At(
                    value = "INVOKE",
                    target = "Lcom/mojang/renderpearl/api/commands/CommandEncoder;createRenderPass(Ljava/util/function/Supplier;Lcom/mojang/renderpearl/api/textures/GpuTextureView;Ljava/util/Optional;Lcom/mojang/renderpearl/api/textures/GpuTextureView;Ljava/util/OptionalDouble;)Lcom/mojang/renderpearl/api/commands/RenderPass;"
            ),
            index = 3
    )
    private GpuTextureView opticume$redirectHandsDepthTarget(GpuTextureView vanillaDepth) {
        if (HandsModule.isCapturingActive()) {
            TextureTarget capture = HandsModule.getActiveCaptureTarget();
            if (capture != null && capture.getDepthTextureView() != null) {
                return capture.getDepthTextureView();
            }
        }
        return vanillaDepth;
    }

    @Inject(method = "renderItemInHand", at = @At("RETURN"))
    private void opticume$compositeCapturedHands(CallbackInfo ci) {
        if (HandsModule.isCapturingActive()) {
            HandsModule.onEndCapture(this.mainRenderTarget);
        }
    }

    @Inject(method = "renderLevel", at = @At("TAIL"))
    private void opticume$onRenderWorld(CallbackInfo ci) {
        while (!REUSABLE_MATRICES.isEmpty()) {
            REUSABLE_MATRICES.popPose();
        }
        REUSABLE_MATRICES.setIdentity();
        float partialTick = Minecraft.getInstance().getDeltaTracker().getGameTimeDeltaPartialTick(true);
        ModuleManager.getInstance().onRender3D(REUSABLE_MATRICES, partialTick);
    }

    @Inject(method = "bobHurt", at = @At("HEAD"), cancellable = true)
    private void opticume$onTiltViewWhenHurt(CameraRenderState state, PoseStack matrices, CallbackInfo ci) {
        NoRenderModule noRender = NoRenderModule.getInstance();
        if (noRender != null && noRender.isHurtCam()) {
            ci.cancel();
        }
    }

    @Inject(method = "bobView", at = @At("HEAD"), cancellable = true)
    private void opticume$onBobView(CameraRenderState state, PoseStack matrices, CallbackInfo ci) {
        opticume$savedBob = Float.NaN;
        opticume$savedBobState = null;
        NoBobModule noBob = NoBobModule.getInstance();
        if (noBob == null || !noBob.isEnabled()) return;
        if (noBob.shouldCancelBob()) {
            ci.cancel();
            return;
        }
        float scale = noBob.getBobScale();
        if (state != null && state.entityRenderState != null) {
            opticume$savedBob = state.entityRenderState.bob;
            opticume$savedBobState = state;
            state.entityRenderState.bob *= scale;
        }
    }

    @Inject(method = "bobView", at = @At("RETURN"))
    private void opticume$afterBobView(CameraRenderState state, PoseStack matrices, CallbackInfo ci) {
        if (opticume$savedBobState == state && state != null && state.entityRenderState != null && !Float.isNaN(opticume$savedBob)) {
            state.entityRenderState.bob = opticume$savedBob;
        }
        opticume$savedBob = Float.NaN;
        opticume$savedBobState = null;
    }

    @ModifyArg(
            method = "render3dHud",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/renderer/Projection;setupPerspective(FFFFF)V"
            ),
            index = 3
    )
    private float opticume$modifyHud3dAspectRatioWidth(float width) {
        AspectRatioModule aspect = AspectRatioModule.getInstance();
        if (aspect != null && aspect.isAffectHands() && this.minecraft != null && this.minecraft.getWindow() != null) {
            return aspect.modifyProjectionWidth(width, (float) this.minecraft.getWindow().getHeight());
        }
        return width;
    }
}
