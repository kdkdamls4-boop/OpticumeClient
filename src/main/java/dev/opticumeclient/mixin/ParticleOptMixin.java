package dev.opticumeclient.mixin;

import dev.opticumeclient.client.modules.optimization.OptimizationCoordinator;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Environment(EnvType.CLIENT)
@Mixin(Particle.class)
public abstract class ParticleOptMixin {
    @Shadow @Final protected ClientLevel level;
    @Shadow protected double x;
    @Shadow protected double y;
    @Shadow protected double z;
    @Shadow protected int age;

    @Shadow public abstract AABB getBoundingBox();
    @Shadow public abstract void setBoundingBox(AABB box);
    @Shadow protected abstract void setLocationFromBoundingbox();

    @Unique private final BlockPos.MutableBlockPos opticume$tmpPos = new BlockPos.MutableBlockPos();
    @Unique private int opticume$cachedLightAge = -1;
    @Unique private int opticume$cachedBlockHash = Integer.MIN_VALUE;
    @Unique private int opticume$cachedLightValue;

    @Unique
    private static int opticume$blockHash(double x, double y, double z) {
        return Mth.floor(x) * 73856093 ^ Mth.floor(y) * 19349663 ^ Mth.floor(z) * 83492791;
    }

    @Inject(method = "move", at = @At("HEAD"), cancellable = true)
    private void opticume$simpleParticlePhysics(double dx, double dy, double dz, CallbackInfo ci) {
        if (!OptimizationCoordinator.shouldSimplifyParticlePhysics(x, y, z)) {
            return;
        }
        // Only skip collision sweep when the destination cell is open air (prevents falling through walls/floors)
        if (this.level == null) {
            return;
        }
        opticume$tmpPos.set(Mth.floor(x + dx), Mth.floor(y + dy), Mth.floor(z + dz));
        if (!this.level.getBlockState(opticume$tmpPos).isAir()) {
            return;
        }
        setBoundingBox(getBoundingBox().move(dx, dy, dz));
        setLocationFromBoundingbox();
        ci.cancel();
    }

    @Inject(method = "getLightCoords", at = @At("HEAD"), cancellable = true)
    private void opticume$readCachedParticleLight(float partialTick, CallbackInfoReturnable<Integer> cir) {
        if (OptimizationCoordinator.isParticleLightCache()
                && opticume$cachedLightAge == age
                && opticume$cachedBlockHash == opticume$blockHash(x, y, z)) {
            cir.setReturnValue(opticume$cachedLightValue);
        }
    }

    @Inject(method = "getLightCoords", at = @At("RETURN"))
    private void opticume$storeCachedParticleLight(float partialTick, CallbackInfoReturnable<Integer> cir) {
        if (!OptimizationCoordinator.isParticleLightCache()) {
            return;
        }
        opticume$cachedLightAge = age;
        opticume$cachedBlockHash = opticume$blockHash(x, y, z);
        opticume$cachedLightValue = cir.getReturnValue();
    }
}
