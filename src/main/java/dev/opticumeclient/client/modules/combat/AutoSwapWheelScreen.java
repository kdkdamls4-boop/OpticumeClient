package dev.opticumeclient.client.modules.combat;

import dev.opticumeclient.client.gui.ClickGuiScreen;
import dev.opticumeclient.client.gui.SystemTheme;
import dev.opticumeclient.client.render.ColorUtils;
import dev.opticumeclient.client.render.Render2DHelper;
import dev.opticumeclient.client.render.ThemeManager;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * 3-slot radial wheel selector for AutoSwapModule (Shield / Gapple / Totem / Sphere / Pearl / Head Swap).
 */
public class AutoSwapWheelScreen extends Screen {
    private final AutoSwapModule module;
    private final String[] slots;
    private int hoveredSector = -1;

    public AutoSwapWheelScreen(AutoSwapModule module, String slot1, String slot2, String slot3) {
        super(Component.literal("AutoSwap Wheel"));
        this.module = module;
        this.slots = new String[]{slot1, slot2, slot3};
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
        int cx = this.width / 2;
        int cy = this.height / 2;
        int accent = ThemeManager.getInstance().getAccentColor(0);

        double dx = mouseX - cx;
        double dy = mouseY - cy;
        double dist = Math.hypot(dx, dy);

        hoveredSector = -1;
        if (dist >= 16.0) {
            // Sector 0: Top (-90°), Sector 1: Bottom-Right (+30°), Sector 2: Bottom-Left (+150°)
            double deg = Math.toDegrees(Math.atan2(dy, dx)); // -180..180
            if (deg >= -150.0 && deg < -30.0) {
                hoveredSector = 0;
            } else if (deg >= -30.0 && deg < 90.0) {
                hoveredSector = 1;
            } else {
                hoveredSector = 2;
            }
        }

        // Center hub
        Render2DHelper.drawRoundedRectFloat(graphics, cx - 34.0f, cy - 12.0f, 68.0f, 24.0f, 10.0f,
                SystemTheme.fade(SystemTheme.bg(), 0.90f));
        Render2DHelper.drawRoundedOutlineFloat(graphics, cx - 34.0f, cy - 12.0f, 68.0f, 24.0f, 10.0f, 1.0f,
                SystemTheme.isOpticumeStyle() ? ColorUtils.withAlpha(accent, 180) : SystemTheme.border());
        Render2DHelper.drawCenteredText(graphics, "AutoSwap", cx, cy - 4.0f, SystemTheme.foreground(), false);

        int[][] offsets = new int[][]{
                {0, -64},   // Top
                {78, 36},   // Bottom-Right
                {-78, 36}   // Bottom-Left
        };

        for (int i = 0; i < 3; i++) {
            int bx = cx + offsets[i][0] - 54;
            int by = cy + offsets[i][1] - 22;
            boolean hovered = (i == hoveredSector);

            int bg = hovered ? ColorUtils.withAlpha(accent, 210) : SystemTheme.fade(SystemTheme.surface(), 0.92f);
            int border = hovered ? SystemTheme.contrastOn(bg) : (SystemTheme.isOpticumeStyle() ? ColorUtils.withAlpha(accent, 130) : SystemTheme.border());
            int titleCol = hovered ? SystemTheme.contrastOn(bg) : SystemTheme.foreground();
            int subCol = hovered ? SystemTheme.fade(titleCol, 0.82f) : SystemTheme.mutedFg();

            Render2DHelper.drawRoundedRectFloat(graphics, bx, by, 108.0f, 44.0f, 9.0f, bg);
            Render2DHelper.drawRoundedOutlineFloat(graphics, bx, by, 108.0f, 44.0f, 9.0f, 1.0f, border);

            ItemStack icon = getPreviewStack(slots[i]);
            if (!icon.isEmpty()) {
                graphics.item(icon, bx + 8, by + 14);
            }

            Render2DHelper.drawScaledText(graphics, slots[i], bx + 28.0f, by + 10.0f, titleCol, 0.88f, false);
            String sub = "Slot " + (i + 1);
            Render2DHelper.drawScaledText(graphics, sub, bx + 28.0f, by + 24.0f, subCol, 0.72f, false);
        }
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubled) {
        int btn = ClickGuiScreen.normalizeMouseButton(event.button());
        if (btn == 0 && hoveredSector >= 0 && hoveredSector < slots.length) {
            module.executeWheelSelection(slots[hoveredSector]);
            this.onClose();
            return true;
        }
        if (btn == 1) {
            this.onClose();
            return true;
        }
        return super.mouseClicked(event, doubled);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        int key = event.key();
        if (key == 256) { // ESC
            this.onClose();
            return true;
        }
        if (key == 49) { // '1'
            module.executeWheelSelection(slots[0]);
            this.onClose();
            return true;
        }
        if (key == 50) { // '2'
            module.executeWheelSelection(slots[1]);
            this.onClose();
            return true;
        }
        if (key == 51) { // '3'
            module.executeWheelSelection(slots[2]);
            this.onClose();
            return true;
        }
        return super.keyPressed(event);
    }

    @Override
    public void onClose() {
        Minecraft mc = Minecraft.getInstance();
        if (mc != null) {
            mc.setScreenAndShow(null);
        }
    }

    private ItemStack getPreviewStack(String mode) {
        return switch (mode) {
            case "Shield" -> new ItemStack(Items.SHIELD);
            case "Golden Apple" -> new ItemStack(Items.GOLDEN_APPLE);
            case "Totem" -> new ItemStack(Items.TOTEM_OF_UNDYING);
            case "Sphere / Head" -> new ItemStack(Items.PLAYER_HEAD);
            case "Ender Pearl" -> new ItemStack(Items.ENDER_PEARL);
            case "Head Swap" -> new ItemStack(Items.NETHERITE_HELMET);
            default -> ItemStack.EMPTY;
        };
    }
}
