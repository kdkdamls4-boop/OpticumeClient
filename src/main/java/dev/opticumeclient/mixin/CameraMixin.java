package dev.opticumeclient.mixin;

import dev.opticumeclient.client.modules.visuals.AspectRatioModule;
import dev.opticumeclient.client.modules.visuals.FreeCamModule;
import dev.opticumeclient.client.modules.visuals.FreeLookModule;
import dev.opticumeclient.client.modules.visuals.InterpolateF5Module;
import dev.opticumeclient.client.modules.visuals.NoFovModule;
import dev.opticumeclient.client.modules.visuals.ZoomModule;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Environment(EnvType.CLIENT)
@Mixin(Camera.class)
public abstract class CameraMixin {

    @Shadow @Final private Minecraft minecraft;
    @Shadow private Entity entity;
    @Shadow private boolean detached;
    @Shadow private float yRot;
    @Shadow private float xRot;
    @Shadow private Vec3 position;

    @Shadow protected abstract void move(float zoomOffset, float verticalOffset, float horizontalOffset);
    @Shadow protected abstract void setRotation(float yRot, float xRot);
    @Shadow protected abstract void setPosition(Vec3 pos);

    @Inject(method = "modifyFovBasedOnDeathOrFluid", at = @At("HEAD"), cancellable = true)
    private void opticume$ignoreFluidFov(float partialTick, float fov, CallbackInfoReturnable<Float> cir) {
        NoFovModule noFov = NoFovModule.getInstance();
        if (noFov != null && noFov.shouldIgnoreFluidFov()) {
            if (!(this.entity instanceof LivingEntity living && living.isDeadOrDying())) {
                cir.setReturnValue(fov);
            }
        }
    }

    @Inject(method = "calculateFov", at = @At("RETURN"), cancellable = true)
    private void opticume$applyZoomFov(float partialTick, CallbackInfoReturnable<Float> cir) {
        ZoomModule zoom = ZoomModule.getInstance();
        if (zoom != null) {
            float adjusted = zoom.applyZoomFov(cir.getReturnValue());
            if (adjusted != cir.getReturnValue()) {
                cir.setReturnValue(adjusted);
            }
        }
    }

    @ModifyVariable(method = "setupPerspective", at = @At("HEAD"), ordinal = 3, argsOnly = true)
    private float opticume$modifyAspectRatioWidth(float width) {
        AspectRatioModule aspect = AspectRatioModule.getInstance();
        if (aspect != null && aspect.isEnabled() && this.minecraft != null && this.minecraft.getWindow() != null) {
            return aspect.modifyProjectionWidth(width, (float) this.minecraft.getWindow().getHeight());
        }
        return width;
    }

    @Inject(
            method = "alignWithEntity",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/Camera;getMaxZoom(F)F"
            )
    )
    private void opticume$applyInterpolateF5Transform(float partialTick, CallbackInfo ci) {
        FreeLookModule freeLook = FreeLookModule.getInstance();
        if (freeLook != null && freeLook.isActive()) {
            this.setRotation(freeLook.getCameraYaw(), freeLook.getCameraPitch());
            return;
        }

        InterpolateF5Module f5 = InterpolateF5Module.getInstance();
        if (f5 != null && f5.isEnabled() && this.detached) {
            if (f5.isSpring3DMode()) {
                this.setPosition(f5.getInterpolatedSpringPos(this.position, partialTick));
            }
            boolean mirrored = this.minecraft != null && this.minecraft.options.getCameraType().isMirrored();
            // Undo vanilla's instant +180 / -pitch mirror snap so we can apply smooth circular orbit & stabilization
            float baseYaw = mirrored ? this.yRot - 180.0f : this.yRot;
            float basePitch = mirrored ? -this.xRot : this.xRot;

            if (f5.isCameraStabilizationEnabled()) {
                baseYaw = f5.getInterpolatedYaw(partialTick);
                basePitch = f5.getInterpolatedPitch(partialTick);
            }

            if (f5.isFrontOrbitEnabled()) {
                float orbitDeg = f5.getInterpolatedOrbitAngle(partialTick);
                float cosOrbit = (float) Math.cos(Math.toRadians(orbitDeg));
                this.setRotation(baseYaw + orbitDeg, basePitch * cosOrbit);
            } else if (f5.isCameraStabilizationEnabled()) {
                this.setRotation(mirrored ? baseYaw + 180.0f : baseYaw, mirrored ? -basePitch : basePitch);
            }

            float yOffset = f5.getInterpolatedHeightOffset(partialTick);
            if (Math.abs(yOffset) > 0.001f) {
                this.move(0.0f, yOffset, 0.0f);
            }
        }
    }

    @Inject(method = "alignWithEntity", at = @At("TAIL"))
    private void opticume$applyFreeCamAndFirstPersonFreeLook(float partialTick, CallbackInfo ci) {
        FreeCamModule fc = FreeCamModule.getInstance();
        if (fc != null && fc.isActive()) {
            this.detached = true;
            this.setRotation(fc.getCamYaw(), fc.getCamPitch());
            this.setPosition(fc.getInterpolatedPos(partialTick));
            return;
        }
        FreeLookModule fl = FreeLookModule.getInstance();
        if (fl != null && fl.isActive() && !this.detached) {
            this.setRotation(fl.getCameraYaw(), fl.getCameraPitch());
            return;
        }
        InterpolateF5Module f5 = InterpolateF5Module.getInstance();
        if (f5 != null && f5.isFirstPersonSmooth() && !this.detached) {
            this.setRotation(f5.getInterpolatedYaw(partialTick), f5.getInterpolatedPitch(partialTick));
        }
    }

    @ModifyVariable(method = "getMaxZoom", at = @At("HEAD"), ordinal = 0, argsOnly = true)
    private float opticume$modifyF5TargetDistance(float maxZoom) {
        InterpolateF5Module f5 = InterpolateF5Module.getInstance();
        if (f5 != null && f5.isEnabled() && this.minecraft != null) {
            float partialTick = this.minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(true);
            return f5.getInterpolatedDistance(partialTick);
        }
        return maxZoom;
    }

    @Inject(method = "getMaxZoom", at = @At("HEAD"), cancellable = true)
    private void opticume$onGetMaxZoomNoClip(float maxZoom, CallbackInfoReturnable<Float> cir) {
        InterpolateF5Module f5 = InterpolateF5Module.getInstance();
        if (f5 != null && f5.isNoClip()) {
            cir.setReturnValue(maxZoom);
        }
    }
}
