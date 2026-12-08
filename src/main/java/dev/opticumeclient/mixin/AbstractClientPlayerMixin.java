package dev.opticumeclient.mixin;

import dev.opticumeclient.client.modules.visuals.NoFovModule;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Environment(EnvType.CLIENT)
@Mixin(AbstractClientPlayer.class)
public abstract class AbstractClientPlayerMixin {

    @Inject(method = "getFieldOfViewModifier", at = @At("RETURN"), cancellable = true)
    private void opticume$modifyFovModifier(boolean firstPerson, float fovEffectScale, CallbackInfoReturnable<Float> cir) {
        NoFovModule noFov = NoFovModule.getInstance();
        if (noFov != null && noFov.isEnabled()) {
            float adjusted = noFov.computeFovModifier((Player) (Object) this, firstPerson, fovEffectScale, cir.getReturnValueF());
            cir.setReturnValue(adjusted);
        }
    }
}
