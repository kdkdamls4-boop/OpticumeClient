package dev.opticumeclient.mixin;

import dev.opticumeclient.client.modules.optimization.FrameSyncModule;
import dev.opticumeclient.client.modules.optimization.OptimizationCoordinator;
import dev.opticumeclient.client.modules.visuals.KillEffectModule;
import dev.opticumeclient.client.modules.visuals.NoRenderModule;
import dev.opticumeclient.client.modules.visuals.PotionFXModule;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleEngine;
import net.minecraft.client.particle.ParticleGroup;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Map;

@Environment(EnvType.CLIENT)
@Mixin(ParticleEngine.class)
public abstract class ParticleEngineMixin {

    @Shadow @Final private Map<ParticleRenderType, ParticleGroup<?>> particles;
    @Unique private int opticume$cachedParticleCount = 0;

    @Inject(method = "tick", at = @At("TAIL"))
    private void opticume$refreshParticleCount(CallbackInfo ci) {
        opticume$cachedParticleCount = opticume$computeTotalParticleCount();
    }

    @Inject(method = "clearParticles", at = @At("TAIL"))
    private void opticume$resetParticleCountOnClear(CallbackInfo ci) {
        opticume$cachedParticleCount = 0;
    }

    @Inject(method = "setLevel", at = @At("TAIL"))
    private void opticume$resetParticleCountOnLevel(ClientLevel level, CallbackInfo ci) {
        opticume$cachedParticleCount = 0;
    }

    @Inject(method = "createParticle", at = @At("HEAD"), cancellable = true)
    private void opticume$onCreateParticle(ParticleOptions type, double x, double y, double z, double xSpeed, double ySpeed, double zSpeed, CallbackInfoReturnable<Particle> cir) {
        NoRenderModule noRender = NoRenderModule.getInstance();
        if (noRender != null && noRender.isExplosions() && !KillEffectModule.isSpawningClientExplosion()) {
            if (type != null && (type.getType() == ParticleTypes.EXPLOSION || type.getType() == ParticleTypes.EXPLOSION_EMITTER)) {
                OptimizationCoordinator.recordCulledParticle();
                cir.setReturnValue(null);
                return;
            }
        }

        if (type != null && (type.getType() == ParticleTypes.ENTITY_EFFECT)) {
            PotionFXModule potionFx = PotionFXModule.getInstance();
            if (potionFx != null && potionFx.shouldCullOwnParticle(x, y, z)) {
                OptimizationCoordinator.recordCulledParticle();
                cir.setReturnValue(null);
                return;
            }
        }

        if (type != null && (type.getType() == ParticleTypes.FIREWORK || type.getType() == ParticleTypes.FLASH)) {
            return;
        }

        if (OptimizationCoordinator.shouldCullParticle(x, y, z) || OptimizationCoordinator.shouldThinParticle(x, y, z)) {
            OptimizationCoordinator.recordCulledParticle();
            cir.setReturnValue(null);
            return;
        }

        FrameSyncModule frameSync = FrameSyncModule.getInstance();
        if (frameSync != null && frameSync.isEnabled()) {
            if (frameSync.isParticleCapReached(opticume$cachedParticleCount)) {
                OptimizationCoordinator.recordCulledParticle();
                cir.setReturnValue(null);
            }
        }
    }

    @Inject(method = "createParticle", at = @At("RETURN"))
    private void opticume$onParticleCreated(ParticleOptions type, double x, double y, double z, double xSpeed, double ySpeed, double zSpeed, CallbackInfoReturnable<Particle> cir) {
        if (cir.getReturnValue() != null) {
            opticume$cachedParticleCount++;
        }
    }

    @Unique
    private int opticume$computeTotalParticleCount() {
        int total = 0;
        if (this.particles != null) {
            for (ParticleGroup<?> group : this.particles.values()) {
                if (group != null) {
                    total += group.size();
                }
            }
        }
        return total;
    }
}
