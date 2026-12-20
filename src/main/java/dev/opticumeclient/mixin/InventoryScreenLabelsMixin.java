package dev.opticumeclient.mixin;

import dev.opticumeclient.client.modules.visuals.BetterInventoryModule;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.InventoryMenu;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Environment(EnvType.CLIENT)
@Mixin(InventoryScreen.class)
public abstract class InventoryScreenLabelsMixin extends AbstractContainerScreen<InventoryMenu> {
    protected InventoryScreenLabelsMixin(InventoryMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
    }

    @Inject(method = "extractLabels", at = @At("HEAD"), cancellable = true)
    private void opticume$extractCustomInventoryLabels(GuiGraphicsExtractor graphics, int mouseX, int mouseY,
                                                       CallbackInfo ci) {
        BetterInventoryModule inv = BetterInventoryModule.getInstance();
        AbstractContainerScreen<?> self = (AbstractContainerScreen<?>) (Object) this;
        if (inv != null && inv.isCustomUiActiveFor(self)) {
            inv.renderCustomLabels(self, graphics, this.title, this.titleLabelX, this.titleLabelY,
                    this.playerInventoryTitle, this.inventoryLabelX, this.inventoryLabelY, false);
            ci.cancel();
        }
    }
}
