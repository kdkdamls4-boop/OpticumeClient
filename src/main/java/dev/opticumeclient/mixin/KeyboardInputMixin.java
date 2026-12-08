package dev.opticumeclient.mixin;

import dev.opticumeclient.client.modules.movement.ScaffoldModule;
import dev.opticumeclient.client.modules.movement.SnapTapModule;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.player.ClientInput;
import net.minecraft.client.player.KeyboardInput;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.phys.Vec2;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Environment(EnvType.CLIENT)
@Mixin(KeyboardInput.class)
public abstract class KeyboardInputMixin extends ClientInput {

    @Shadow
    private static float calculateImpulse(boolean positive, boolean negative) {
        return 0.0f;
    }

    @Inject(method = "tick", at = @At("TAIL"))
    private void opticume$onKeyboardInputTick(CallbackInfo ci) {
        Input updated = this.keyPresses;
        SnapTapModule snapTap = SnapTapModule.getInstance();
        if (snapTap != null && snapTap.isEnabled()) {
            updated = snapTap.resolveInput(updated);
        }

        ScaffoldModule scaffold = ScaffoldModule.getInstance();
        if (scaffold != null && scaffold.shouldForceEdgeSneak() && !updated.shift()) {
            updated = new Input(updated.forward(), updated.backward(), updated.left(), updated.right(),
                    updated.jump(), true, updated.sprint());
        }

        if (updated != this.keyPresses) {
            this.keyPresses = updated;
            float forward = calculateImpulse(updated.forward(), updated.backward());
            float strafe = calculateImpulse(updated.left(), updated.right());
            this.moveVector = new Vec2(strafe, forward);
        }
    }
}
