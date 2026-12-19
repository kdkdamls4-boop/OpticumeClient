package dev.opticumeclient.client.hud;

import dev.opticumeclient.client.gui.ClickGuiScreen;
import dev.opticumeclient.client.modules.Category;
import dev.opticumeclient.client.modules.Module;
import dev.opticumeclient.client.render.ColorUtils;
import dev.opticumeclient.client.render.Render2DHelper;
import dev.opticumeclient.client.render.TextureAssets;
import dev.opticumeclient.client.render.Theme;
import dev.opticumeclient.client.render.ThemeManager;
import dev.opticumeclient.client.setting.BooleanSetting;
import dev.opticumeclient.client.setting.NumberSetting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.world.item.ItemStack;
import dev.opticumeclient.client.gui.SystemTheme;
import dev.opticumeclient.client.render.ThemeShimmerScope;

/**
 * Draggable inventory grid widget: 9x3 main inventory plus an optional hotbar row,
 * native 16x16 item rendering with stack counts / durability bars and a used-slot counter.
 */
public class InventoryHud extends Module {
    private static final float CELL = 18.0f;
    private static final float GAP = 2.0f;
    private static final float PAD = 5.0f;
    private static final float HEADER_H = 18.0f;
    private static final float HOTBAR_SEP_GAP = 5.0f;

    private final NumberSetting posX = new NumberSetting("PosX", "X позиция", 760.0, 0.0, 1920.0, 1.0);
    private final NumberSetting posY = new NumberSetting("PosY", "Y позиция", 415.0, 0.0, 1080.0, 1.0);
    private final BooleanSetting showHotbar = new BooleanSetting("Show Hotbar", "Показывать нижний ряд хотбара (слоты 1–9)", true);
    private final BooleanSetting hideEmpty = new BooleanSetting("Hide Empty", "Скрывать виджет при полностью пустом инвентаре", false);
    private final BooleanSetting showSlotCount = new BooleanSetting("Slot Counter", "Показывать счётчик занятых слотов в заголовке", true);

    private final HudManager.DraggableWidget dragWidget;

    public InventoryHud() {
        super("InventoryHUD", "Отображение сетки инвентаря 9x3 и хотбара прямо на экране", Category.HUD);
        addSetting(showHotbar);
        addSetting(hideEmpty);
        addSetting(showSlotCount);
        addSetting(posX);
        addSetting(posY);
        setEnabled(false);

        float[] dims = computePanelDimensions(true);
        this.dragWidget = HudManager.getInstance().registerWidget(new HudManager.DraggableWidget(
                "InventoryHUD",
                posX.getFloatValue(),
                posY.getFloatValue(),
                dims[0],
                dims[1],
                this::isEnabled,
                (newX, newY) -> {
                    posX.setValue((double) Math.round(newX));
                    posY.setValue((double) Math.round(newY));
                }
        ));
    }

    /**
     * Panel size {width, height} in GUI units for 3 inventory rows with or without the extra hotbar row.
     */
    public static float[] computePanelDimensions(boolean includeHotbar) {
        float w = PAD * 2.0f + 9 * CELL + 8 * GAP;
        float h = HEADER_H + PAD + 3 * CELL + 2 * GAP + PAD;
        if (includeHotbar) {
            h += HOTBAR_SEP_GAP + CELL;
        }
        return new float[]{w, h};
    }

    @Override
    public void onRender2D(GuiGraphicsExtractor context, float tickDelta) {
        if (!isEnabled() || mc.player == null) return;

        boolean hotbar = showHotbar.isEnabled();
        int firstSlot = hotbar ? 0 : 9;
        int totalSlots = hotbar ? 36 : 27;
        int used = 0;
        for (int i = firstSlot; i < 36; i++) {
            if (!mc.player.getInventory().getItem(i).isEmpty()) used++;
        }
        boolean editing = mc.gui.screen() instanceof ChatScreen || mc.gui.screen() instanceof ClickGuiScreen;
        if (hideEmpty.isEnabled() && used == 0 && !editing) return;

        float[] dims = computePanelDimensions(hotbar);
        float w = dims[0];
        float h = dims[1];

        dragWidget.setBounds(w, h);
        float scaledW = dragWidget.getScaledWidth();
        float scaledH = dragWidget.getScaledHeight();

        float screenW = mc.getWindow() != null ? mc.getWindow().getGuiScaledWidth() : 960.0f;
        float screenH = mc.getWindow() != null ? mc.getWindow().getGuiScaledHeight() : 540.0f;
        float clampedX = Math.max(4.0f, Math.min(Math.max(4.0f, screenW - scaledW - 4.0f), posX.getFloatValue()));
        float clampedY = Math.max(4.0f, Math.min(Math.max(4.0f, screenH - scaledH - 4.0f), posY.getFloatValue()));

        if (!dragWidget.isDragging()) {
            dragWidget.syncExternalPosition(clampedX, clampedY);
        }

        float x = dragWidget.getX();
        float y = dragWidget.getY();

        int c1 = ThemeManager.getInstance().getAccentColor(ThemeShimmerScope.HUD_WIDGETS, 0);

        HudPanelRenderer.beginWidget("InventoryHUD");
        try {
            HudPanelRenderer.drawHeaderPanel(context, "InventoryHUD", x, y, w, h, HEADER_H, 6.0f,
                    TextureAssets.DESIRE_HUD_LAYERS, "Inventory", 1.0f);

            if (showSlotCount.isEnabled()) {
                float fill = used / (float) totalSlots;
                int badgeCol = fill > 0.95f ? 0xFFFF5252
                        : (fill > 0.85f ? 0xFFFBBF24 : HudPanelRenderer.hudMutedColor(1.0f));
                String badge = used + "/" + totalSlots;
                float bw = Render2DHelper.getTextWidth(badge, 0.70f);
                Render2DHelper.drawScaledText(context, badge, x + w - bw - 7.0f, y + 5.5f, badgeCol, 0.70f, false);
            }

            float startY = y + HEADER_H + PAD * 0.5f;
            for (int row = 0; row < 3; row++) {
                for (int col = 0; col < 9; col++) {
                    drawSlot(context, 9 + row * 9 + col,
                            x + PAD + col * (CELL + GAP), startY + row * (CELL + GAP), c1, false);
                }
            }

            if (hotbar) {
                float sepY = startY + 3 * CELL + 2 * GAP + HOTBAR_SEP_GAP * 0.5f - 0.4f;
                Render2DHelper.drawRect(context, x + PAD, sepY, w - PAD * 2.0f, 0.8f, SystemTheme.fade(SystemTheme.border(), 0.7f));
                float hotbarY = startY + 3 * CELL + 2 * GAP + HOTBAR_SEP_GAP;
                int selected = mc.player.getInventory().getSelectedSlot();
                for (int col = 0; col < 9; col++) {
                    drawSlot(context, col, x + PAD + col * (CELL + GAP), hotbarY, c1, col == selected);
                }
            }
        } finally {
            HudPanelRenderer.endWidget();
        }
    }

    private void drawSlot(GuiGraphicsExtractor context, int slotIdx, float cx, float cy, int accent, boolean selected) {
        ItemStack stack = mc.player.getInventory().getItem(slotIdx);
        boolean empty = stack.isEmpty();

        int bg = selected ? ColorUtils.withAlpha(accent, 70) : SystemTheme.subtleContainer();
        Render2DHelper.drawRoundedRectFloat(context, cx, cy, CELL, CELL, 3.5f, bg);
        int outline = selected ? ColorUtils.withAlpha(accent, 230) : SystemTheme.fade(SystemTheme.border(), empty ? 0.45f : 0.78f);
        Render2DHelper.drawRoundedOutlineFloat(context, cx, cy, CELL, CELL, 3.5f, selected ? 1.2f : 0.8f, outline);

        if (!empty) {
            int ix = Math.round(cx + 1.0f);
            int iy = Math.round(cy + 1.0f);
            try {
                context.item(stack, ix, iy);
                context.itemDecorations(mc.font, stack, ix, iy);
            } catch (Throwable ignored) {
            }
        }
    }
}
