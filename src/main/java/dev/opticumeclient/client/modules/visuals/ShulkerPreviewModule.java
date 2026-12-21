package dev.opticumeclient.client.modules.visuals;

import dev.opticumeclient.client.gui.SystemTheme;
import dev.opticumeclient.client.hud.HudPanelRenderer;
import dev.opticumeclient.client.modules.Category;
import dev.opticumeclient.client.modules.Module;
import dev.opticumeclient.client.render.ColorUtils;
import dev.opticumeclient.client.render.Render2DHelper;
import dev.opticumeclient.client.setting.BooleanSetting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.core.NonNullList;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.BundleContents;
import net.minecraft.world.item.component.ItemContainerContents;

import java.util.List;

/**
 * Renders an inline 9x3 inventory preview overlay when hovering over Shulker Boxes,
 * Chests with stored DataComponents.CONTAINER, or Bundles with DataComponents.BUNDLE_CONTENTS.
 */
public class ShulkerPreviewModule extends Module {
    private static ShulkerPreviewModule instance;

    private final BooleanSetting showBundles = new BooleanSetting("Preview Bundles", "Предпросмотр содержимого мешков (Bundle)", true);
    private final BooleanSetting compactEmpty = new BooleanSetting("Hide Empty Only", "Не показывать превью для пустых контейнеров", true);

    private int lastPreviewHash = 0;
    private float previewAnim = 0.0f;
    private long lastPreviewNs = 0L;
    private final NonNullList<ItemStack> previewSlots = NonNullList.withSize(27, ItemStack.EMPTY);
    private ItemContainerContents lastContainerRef = null;
    private boolean lastContainerHasAny = false;
    private BundleContents lastBundleRef = null;
    private int lastBundleCount = 0;

    public ShulkerPreviewModule() {
        super("ShulkerPreview", "Предпросмотр содержимого шалкеров, сундуков и мешков при наведении", Category.VISUALS);
        instance = this;
        addSetting(showBundles);
        addSetting(compactEmpty);
    }

    public static ShulkerPreviewModule getInstance() {
        return instance;
    }

    @Override
    public void onDisable() {
        lastPreviewHash = 0;
        previewAnim = 0.0f;
        lastPreviewNs = 0L;
        lastContainerRef = null;
        lastContainerHasAny = false;
        lastBundleRef = null;
        lastBundleCount = 0;
        clearPreviewSlots();
    }

    private void clearPreviewSlots() {
        for (int i = 0; i < previewSlots.size(); i++) {
            previewSlots.set(i, ItemStack.EMPTY);
        }
    }

    public void renderHoveredTooltip(GuiGraphicsExtractor graphics, ItemStack stack, int mouseX, int mouseY) {
        if (!isEnabled() || graphics == null || stack == null || stack.isEmpty() || mc == null || mc.font == null) {
            return;
        }

        ItemContainerContents container = stack.get(DataComponents.CONTAINER);
        if (container != null) {
            if (container != lastContainerRef) {
                clearPreviewSlots();
                container.copyInto(previewSlots);
                boolean hasAny = false;
                for (int i = 0; i < previewSlots.size(); i++) {
                    if (!previewSlots.get(i).isEmpty()) {
                        hasAny = true;
                        break;
                    }
                }
                lastContainerRef = container;
                lastContainerHasAny = hasAny;
                lastBundleRef = null;
                lastBundleCount = 0;
            }
            if (!lastContainerHasAny && compactEmpty.isEnabled()) {
                return;
            }
            drawGridOverlay(graphics, stack.getHoverName().getString(), previewSlots, 27, 9, 3, mouseX, mouseY);
            return;
        }

        if (showBundles.isEnabled()) {
            BundleContents bundle = stack.get(DataComponents.BUNDLE_CONTENTS);
            if (bundle != null && !bundle.isEmpty()) {
                if (bundle != lastBundleRef) {
                    clearPreviewSlots();
                    int count = 0;
                    java.util.Iterator<ItemStack> it = bundle.itemCopies().iterator();
                    while (it.hasNext() && count < 27) {
                        previewSlots.set(count++, it.next());
                    }
                    lastBundleRef = bundle;
                    lastBundleCount = count;
                    lastContainerRef = null;
                    lastContainerHasAny = false;
                }
                int count = lastBundleCount;
                if (count == 0) return;
                int cols = Math.min(9, Math.max(4, count));
                int rows = (int) Math.ceil(count / (double) cols);
                drawGridOverlay(graphics, stack.getHoverName().getString(), previewSlots, cols * rows, cols, rows, mouseX, mouseY);
            }
        }
    }

    private void drawGridOverlay(GuiGraphicsExtractor graphics,
                                 String title,
                                 List<ItemStack> slots,
                                 int slotCount,
                                 int cols,
                                 int rows,
                                 int mouseX,
                                 int mouseY) {
        int slotSize = 18;
        int pad = 6;
        int headerH = 14;
        int boxW = pad * 2 + cols * slotSize;
        int boxH = pad * 2 + headerH + rows * slotSize;

        int sw = mc.getWindow().getGuiScaledWidth();
        int sh = mc.getWindow().getGuiScaledHeight();
        int x = mouseX + 12;
        int y = mouseY - boxH - 10;
        if (x + boxW > sw - 6) x = Math.max(6, mouseX - boxW - 12);
        if (y < 6) y = Math.max(6, Math.min(sh - boxH - 6, mouseY + 18));

        long nowNs = System.nanoTime();
        int slotHash = 0;
        int limit = Math.min(slotCount, slots.size());
        for (int i = 0; i < limit; i++) {
            ItemStack s = slots.get(i);
            if (!s.isEmpty()) {
                slotHash = slotHash * 31 + (i * 37 + s.getItem().hashCode() * 17 + s.getCount());
            }
        }
        int previewHash = (title != null ? title.hashCode() * 31 : 0) + cols * 7 + rows + slotHash;
        if (previewHash != lastPreviewHash || nowNs - lastPreviewNs > 250_000_000L) {
            lastPreviewHash = previewHash;
            previewAnim = 0.0f;
            lastPreviewNs = nowNs;
        } else if (previewAnim < 1.0f) {
            float dt = Math.max(0.0001f, Math.min(0.05f, (nowNs - lastPreviewNs) * 1.0e-9f));
            lastPreviewNs = nowNs;
            previewAnim += (1.0f - previewAnim) * (1.0f - (float) Math.exp(-16.0f * dt));
            if (previewAnim > 0.996f) previewAnim = 1.0f;
        } else {
            lastPreviewNs = nowNs;
        }

        float inv = 1.0f - previewAnim;
        float ease = 1.0f - inv * inv * inv;
        float zoom = 0.90f + 0.10f * ease;
        boolean pushed = false;
        if (previewAnim < 0.996f) {
            float cx = x + boxW * 0.5f;
            float cy = y + boxH * 0.5f;
            graphics.pose().pushMatrix();
            graphics.pose().translate(cx, cy);
            graphics.pose().scale(zoom, zoom);
            graphics.pose().translate(-cx, -cy);
            pushed = true;
        }

        try {
            HudPanelRenderer.beginWidget("ShulkerPreview");
            try {
                HudPanelRenderer.drawSurface(graphics, "ShulkerPreview", x, y, boxW, boxH, 5.0f, Math.round(236 * Math.max(0.2f, ease)), 36);
            } finally {
                HudPanelRenderer.endWidget();
            }
            String shortTitle = Render2DHelper.trimToWidth(title, 0.72f, boxW - pad * 2.0f);
            Render2DHelper.drawScaledText(graphics, shortTitle, x + pad, y + 6.5f, HudPanelRenderer.hudTextColor(Math.max(0.2f, ease)), 0.72f, false);

            int gridX = x + pad;
            int gridY = y + pad + headerH;
            for (int r = 0; r < rows; r++) {
                for (int c = 0; c < cols; c++) {
                    int idx = r * cols + c;
                    int sx = gridX + c * slotSize;
                    int sy = gridY + r * slotSize;
                    int slotCol = SystemTheme.isDark()
                            ? ColorUtils.rgba(24, 28, 40, Math.round(85.0f * Math.max(0.2f, ease)))
                            : SystemTheme.fade(SystemTheme.elevated(), 0.85f * Math.max(0.2f, ease));
                    Render2DHelper.drawRoundedRectFloat(graphics, sx + 1.0f, sy + 1.0f, slotSize - 2.0f, slotSize - 2.0f, 2.5f, slotCol);
                    if (idx < limit) {
                        ItemStack item = slots.get(idx);
                        if (!item.isEmpty()) {
                            graphics.item(item, sx + 1, sy + 1);
                            graphics.itemDecorations(mc.font, item, sx + 1, sy + 1);
                        }
                    }
                }
            }
        } finally {
            if (pushed) {
                try {
                    graphics.pose().popMatrix();
                } catch (IllegalStateException ignored) {
                }
            }
        }
    }
}
