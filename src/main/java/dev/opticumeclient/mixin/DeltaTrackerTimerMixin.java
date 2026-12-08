package dev.opticumeclient.mixin;

import dev.opticumeclient.client.modules.combat.TickBaseModule;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.DeltaTracker;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Environment(EnvType.CLIENT)
@Mixin(DeltaTracker.Timer.class)
public abstract class DeltaTrackerTimerMixin {

    @Shadow
    private float deltaTicks;

    @Inject(
            method = "advanceGameTime",
            at = @At(
                    value = "FIELD",
                    target = "Lnet/minecraft/client/DeltaTracker$Timer;deltaTicks:F",
                    opcode = Opcodes.PUTFIELD,
                    shift = At.Shift.AFTER
            )
    )
    private void opticume$scaleDeltaTicksForTickBase(long timeMs, CallbackInfoReturnable<Integer> cir) {
        TickBaseModule tickBase = TickBaseModule.getInstance();
        if (tickBase != null && tickBase.isEnabled()) {
            this.deltaTicks = tickBase.adjustDeltaTicks(this.deltaTicks);
        }
    }
}
