package dev.opticumeclient.mixin;

import com.mojang.blaze3d.platform.Window;
import dev.opticumeclient.client.config.WindowLifecycleController;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Intercepts SDL3 window minimize/restore ({@code onIconified}) and focus transitions
 * ({@code onFocus}) in Minecraft 26.3 to trigger crash-recovery snapshots and confirmation prompts.
 */
@Mixin(Window.class)
public abstract class WindowMixin {
    @Shadow
    public abstract boolean isIconified();

    @Shadow
    public abstract boolean isFocused();

    @Inject(method = "onIconified", at = @At("HEAD"))
    private void opticume$onIconifiedHead(boolean nextIconified, CallbackInfo ci) {
        if (this.isIconified() != nextIconified) {
            WindowLifecycleController.getInstance().onWindowIconifiedChanged(nextIconified);
        }
    }

    @Inject(method = "onFocus", at = @At("HEAD"))
    private void opticume$onFocusHead(boolean nextFocused, CallbackInfo ci) {
        if (this.isFocused() != nextFocused) {
            WindowLifecycleController.getInstance().onWindowFocusChanged(nextFocused);
        }
    }
}
