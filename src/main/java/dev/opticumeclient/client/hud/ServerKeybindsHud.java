package dev.opticumeclient.client.hud;

import dev.opticumeclient.client.modules.Category;
import dev.opticumeclient.client.modules.Module;
import dev.opticumeclient.client.modules.other.AssistModule;
import dev.opticumeclient.client.modules.visuals.CustomFontModule;
import dev.opticumeclient.client.render.ColorUtils;
import dev.opticumeclient.client.render.Render2DHelper;
import dev.opticumeclient.client.render.TextureAssets;
import dev.opticumeclient.client.render.Theme;
import dev.opticumeclient.client.render.ThemeManager;
import dev.opticumeclient.client.setting.BooleanSetting;
import dev.opticumeclient.client.setting.NumberSetting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.ChatScreen;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import dev.opticumeclient.client.render.ThemeShimmerScope;

/**
 * Displays active server-item keybinds from AssistModule with live item counts,
 * cooldown progress indicators, and customizable HUD position/scale.
 */
public class ServerKeybindsHud extends Module {
    private static final class CachedBindTag {
        String keyLabel;
        int count = -1;
        String fontStyle;
        float fontScale = Float.NaN;
        String rightTag;
        float width;
    }

    private static ServerKeybindsHud instance;

    private final BooleanSetting showEmpty = new BooleanSetting("Show Missing", "Показывать бинды с 0 предметов в инвентаре", true);
    private final NumberSetting posX = new NumberSetting("PosX", "X позиция", 12.0, 0.0, 1920.0, 1.0);
    private final NumberSetting posY = new NumberSetting("PosY", "Y позиция", 160.0, 0.0, 1080.0, 1.0);
    private final HudManager.DraggableWidget dragWidget;
    private final List<AssistModule.BoundSummary> visibleBuffer = new ArrayList<>();
    private final Map<String, CachedBindTag> tagCache = new HashMap<>();

    public ServerKeybindsHud() {
        super("ServerKeybinds", "HUD биндов донат-предметов (Трапка, Пласт, Дезор, Стан)", Category.HUD);
        instance = this;
        addSetting(showEmpty);
        addSetting(posX);
        addSetting(posY);
        setEnabled(false);

        this.dragWidget = HudManager.getInstance().registerWidget(new HudManager.DraggableWidget(
                "ServerKeybinds",
                posX.getFloatValue(),
                posY.getFloatValue(),
                138.0f,
                52.0f,
                this::isEnabled,
                (nx, ny) -> {
                    posX.setValue((double) Math.round(nx));
                    posY.setValue((double) Math.round(ny));
                }
        ));
    }

    public static ServerKeybindsHud getInstance() {
        return instance;
    }

    @Override
    public void onRender2D(GuiGraphicsExtractor context, float tickDelta) {
        if (!isEnabled() || mc.player == null) return;
        TextureAssets.ensureInitialized();

        AssistModule assist = AssistModule.getInstance();
        List<AssistModule.BoundSummary> all = assist != null ? assist.getBoundSummaries() : List.of();
        visibleBuffer.clear();
        boolean showMissing = showEmpty.isEnabled();
        for (int i = 0; i < all.size(); i++) {
            AssistModule.BoundSummary b = all.get(i);
            if (showMissing || b.count() > 0) {
                visibleBuffer.add(b);
            }
        }

        boolean preview = HudManager.getInstance().isEditMode();
        if (visibleBuffer.isEmpty() && !preview) {
            return;
        }

        int accent = ThemeManager.getInstance().getAccentColor(ThemeShimmerScope.HUD_WIDGETS, 0);
        float w = 144.0f;
        float headerH = 19.0f;
        float rowH = 15.0f;
        int rows = Math.max(1, visibleBuffer.size());
        float h = headerH + rows * rowH + 5.0f;

        dragWidget.syncExternalPosition(posX.getFloatValue(), posY.getFloatValue());
        dragWidget.setBounds(w, h);
        float x = dragWidget.getX();
        float y = dragWidget.getY();

        CustomFontModule customFont = CustomFontModule.getInstance();
        String fontStyle = (customFont != null && customFont.isEnabled()) ? customFont.getFontStyle() : "Vanilla";
        float fontScale = (customFont != null && customFont.isEnabled()) ? customFont.getFontScale() : 1.0f;

        HudPanelRenderer.beginWidget("ServerKeybinds");
        try {
            HudPanelRenderer.drawHeaderPanel(context, "ServerKeybinds", x, y, w, h, headerH, 6.0f,
                    TextureAssets.DESIRE_GUI_KEYBOARD_BIG, "Server Binds", 1.0f);

            float curY = y + headerH + 3.0f;
            if (visibleBuffer.isEmpty()) {
                Render2DHelper.drawScaledText(context, "Bind items in Assist", x + 8.0f, curY + 2.5f,
                        HudPanelRenderer.hudMutedColor(1.0f), 0.72f, false);
                return;
            }

            for (int i = 0; i < visibleBuffer.size(); i++) {
                AssistModule.BoundSummary b = visibleBuffer.get(i);
                if (!b.icon().isEmpty()) {
                    var pose = context.pose();
                    pose.pushMatrix();
                    pose.translate(x + 7.0f, curY + 1.0f);
                    pose.scale(0.68f, 0.68f);
                    context.item(b.icon(), 0, 0);
                    pose.popMatrix();
                } else {
                    Render2DHelper.drawCircle(context, x + 12.0f, curY + 6.5f, 2.5f, ColorUtils.withAlpha(accent, 190));
                }

                String name = Render2DHelper.trimToWidth(b.name(), 0.72f, w - 74.0f);
                int textCol = b.count() > 0 ? HudPanelRenderer.hudTextColor(1.0f) : HudPanelRenderer.hudMutedColor(0.90f);
                Render2DHelper.drawScaledText(context, name, x + 21.0f, curY + 3.0f, textCol, 0.72f, false);

                CachedBindTag tag = tagCache.computeIfAbsent(b.name(), k -> new CachedBindTag());
                if (tag.count != b.count()
                        || !Objects.equals(tag.keyLabel, b.keyLabel())
                        || !Objects.equals(tag.fontStyle, fontStyle)
                        || tag.fontScale != fontScale) {
                    tag.keyLabel = b.keyLabel();
                    tag.count = b.count();
                    tag.fontStyle = fontStyle;
                    tag.fontScale = fontScale;
                    tag.rightTag = "[" + b.keyLabel().toUpperCase(Locale.ROOT) + "] x" + b.count();
                    tag.width = Render2DHelper.getTextWidth(tag.rightTag, 0.66f);
                }
                int tagCol = b.cooldownSec() > 0.01f ? 0xFFF87171 : (b.count() > 0 ? accent : 0xFF64748B);
                Render2DHelper.drawScaledText(context, tag.rightTag, x + w - tag.width - 6.0f, curY + 3.2f, tagCol, 0.66f, true);
                curY += rowH;
            }
        } finally {
            HudPanelRenderer.endWidget();
        }
    }
}
