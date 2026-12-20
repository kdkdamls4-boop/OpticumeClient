package dev.opticumeclient.mixin;

import dev.opticumeclient.client.modules.visuals.BetterInventoryModule;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.ContainerScreen;
import net.minecraft.client.gui.screens.inventory.CraftingScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.gui.screens.inventory.ShulkerBoxScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Environment(EnvType.CLIENT)
@Mixin({InventoryScreen.class, ContainerScreen.class, CraftingScreen.class, ShulkerBoxScreen.class})
public abstract class CustomContainerUiMixin extends AbstractContainerScreen<AbstractContainerMenu> {
    protected CustomContainerUiMixin(AbstractContainerMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
    }

    @Inject(method = "extractBackground", at = @At("HEAD"), cancellable = true)
    private void opticume$extractCustomContainerBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY,
                                                           float delta, CallbackInfo ci) {
        BetterInventoryModule inv = BetterInventoryModule.getInstance();
        AbstractContainerScreen<?> self = (AbstractContainerScreen<?>) (Object) this;
        if (inv != null && inv.isCustomUiActiveFor(self)) {
            this.extractTransparentBackground(graphics);
            inv.renderCustomContainerBackground(self, graphics, this.leftPos, this.topPos,
                    this.imageWidth, this.imageHeight, mouseX, mouseY);
            ci.cancel();
        }
    }
}
