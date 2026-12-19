package dev.opticumeclient.client.hud;

import dev.opticumeclient.client.gui.SystemTheme;
import dev.opticumeclient.client.modules.Category;
import dev.opticumeclient.client.modules.Module;
import dev.opticumeclient.client.modules.ModuleManager;
import dev.opticumeclient.client.modules.hud.InterfaceModule;
import dev.opticumeclient.client.modules.optimization.AdaptiveVisualsController;
import dev.opticumeclient.client.modules.visuals.CustomFontModule;
import dev.opticumeclient.client.render.ColorUtils;
import dev.opticumeclient.client.render.KawaseBlurRenderer;
import dev.opticumeclient.client.render.Render2DHelper;
import dev.opticumeclient.client.render.Theme;
import dev.opticumeclient.client.render.ThemeManager;
import dev.opticumeclient.client.render.ThemeShimmerScope;
import dev.opticumeclient.client.setting.BooleanSetting;
import dev.opticumeclient.client.setting.ModeSetting;
import dev.opticumeclient.client.setting.NumberSetting;
import net.minecraft.client.gui.GuiGraphicsExtractor;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Draggable ArrayList displaying active modules sorted by width with gradient accents.
 */
public class ArrayListHud extends Module {
    private static final float LIST_SCALE = 0.82f;

    private static final class RowHolder {
        float pillX, pillY, pillW, rowH, anim, nameW;
        int waveColor, textColor, alpha255;
        String name, spaceSuffix;
    }

    private static final class CachedModuleText {
        String lastName;
        String lastSuffix;
        String spaceSuffix;
        String lastFontStyle;
        float lastFontScale = Float.NaN;
        float nameW;
        float suffixW;
        float fullW;
    }

    private final NumberSetting posX = new NumberSetting("PosX", "X позиция", 830.0, 0.0, 1920.0, 1.0);
    private final NumberSetting posY = new NumberSetting("PosY", "Y позиция", 8.0, 0.0, 1080.0, 1.0);
    private final BooleanSetting hideHudModules = new BooleanSetting("Hide HUD", "Скрывать HUD-модули из списка", true);
    private final NumberSetting maxVisibleRows = new NumberSetting("Max Rows", "Максимум строк в списке", 16.0, 5.0, 40.0, 1.0);
    private final ModeSetting textColorMode = new ModeSetting("Text Color", "Цвет названий модулей в списке", "Accent", "Accent", "Theme Text");
    private final BooleanSetting accentBar = new BooleanSetting("Accent Bar", "Цветная акцентная полоса сбоку плашек", true);

    private final HudManager.DraggableWidget dragWidget;
    private final List<Module> visibleModules = new ArrayList<>();
    private final List<RowHolder> rowHolders = new ArrayList<>();
    private final Map<Module, CachedModuleText> textCache = new IdentityHashMap<>();
    private int rowCount = 0;
    private int lastHiddenCount = -1;
    private String cachedMoreText = "";
    private float cachedMoreW = 0.0f;
    private String lastMoreFontStyle;
    private float lastMoreFontScale = Float.NaN;
    private final Comparator<Module> widthComparator = (a, b) -> Float.compare(getCachedFullW(b), getCachedFullW(a));

    public ArrayListHud() {
        super("ArrayList", "Список активных модулей с волновым градиентом", Category.HUD);
        addSetting(posX);
        addSetting(posY);
        addSetting(hideHudModules);
        addSetting(maxVisibleRows);
        addSetting(textColorMode);
        addSetting(accentBar);
        setEnabled(true);

        this.dragWidget = HudManager.getInstance().registerWidget(new HudManager.DraggableWidget(
                "ArrayList",
                posX.getFloatValue(),
                posY.getFloatValue(),
                118.0f,
                150.0f,
                this::isEnabled,
                (newX, newY) -> {
                    posX.setValue((double) Math.round(newX));
                    posY.setValue((double) Math.round(newY));
                }
        ));
    }

    private RowHolder getHolder(int idx) {
        while (rowHolders.size() <= idx) {
            rowHolders.add(new RowHolder());
        }
        return rowHolders.get(idx);
    }

    private CachedModuleText getModuleText(Module m, String fontStyle, float fontScale) {
        String name = m.getName();
        String suffix = m.getDisplaySuffix();
        CachedModuleText cached = textCache.computeIfAbsent(m, k -> new CachedModuleText());
        if (!Objects.equals(name, cached.lastName)
                || !Objects.equals(suffix, cached.lastSuffix)
                || !Objects.equals(fontStyle, cached.lastFontStyle)
                || fontScale != cached.lastFontScale) {
            cached.lastName = name;
            cached.lastSuffix = suffix;
            cached.lastFontStyle = fontStyle;
            cached.lastFontScale = fontScale;
            boolean hasSuffix = suffix != null && !suffix.isEmpty();
            cached.spaceSuffix = hasSuffix ? (" " + suffix) : null;
            cached.nameW = Render2DHelper.getTextWidth(name, LIST_SCALE);
            cached.suffixW = hasSuffix ? Render2DHelper.getTextWidth(cached.spaceSuffix, LIST_SCALE) : 0.0f;
            cached.fullW = cached.nameW + cached.suffixW;
        }
        return cached;
    }

    private float getCachedFullW(Module m) {
        CustomFontModule customFont = CustomFontModule.getInstance();
        String fontStyle = (customFont != null && customFont.isEnabled()) ? customFont.getFontStyle() : "Vanilla";
        float fontScale = (customFont != null && customFont.isEnabled()) ? customFont.getFontScale() : 1.0f;
        return getModuleText(m, fontStyle, fontScale).fullW;
    }

    @Override
    public void onTick() {
        if (mc.player == null) return;
        visibleModules.clear();
        for (Module m : ModuleManager.getInstance().getModules()) {
            if (hideHudModules.isEnabled() && m.getCategory() == Category.HUD) continue;
            if (m.isEnabled() && m.getToggleAnimation().getValue() < 0.05f && m.getToggleAnimation().getTargetValue() == 0.0f) {
                m.getToggleAnimation().setImmediate(1.0f);
            }
            if (m.isEnabled() || m.getToggleAnimation().getValue() > 0.02f) {
                visibleModules.add(m);
            }
        }
        visibleModules.sort(widthComparator);
    }

    @Override
    public void onRender2D(GuiGraphicsExtractor context, float tickDelta) {
        if (!isEnabled() || mc.player == null) return;

        float screenW = mc.getWindow() != null ? mc.getWindow().getGuiScaledWidth() : 960.0f;
        float displayX = posX.getFloatValue();
        if (!dragWidget.isDragging() && displayX > screenW - 30.0f) {
            displayX = Math.max(8.0f, screenW - dragWidget.getWidth() - 8.0f);
        }
        dragWidget.syncExternalPosition(displayX, posY.getFloatValue());

        float scale = LIST_SCALE;
        float x = dragWidget.getX();
        float y = dragWidget.getY();
        float widgetW = dragWidget.getWidth();

        if (visibleModules.isEmpty()) {
            dragWidget.setBounds(90.0f, 20.0f);
            return;
        }

        CustomFontModule customFont = CustomFontModule.getInstance();
        String fontStyle = (customFont != null && customFont.isEnabled()) ? customFont.getFontStyle() : "Vanilla";
        float fontScale = (customFont != null && customFont.isEnabled()) ? customFont.getFontScale() : 1.0f;

        float curY = y;
        float maxW = 86.0f;
        float rowH = 14.5f;
        float screenH = mc.getWindow() != null ? mc.getWindow().getGuiScaledHeight() : 540.0f;
        int maxRows = Math.max(1, maxVisibleRows.getIntValue());
        int hiddenCount = 0;
        rowCount = 0;

        for (int i = 0; i < visibleModules.size(); i++) {
            Module m = visibleModules.get(i);
            float anim = Math.max(0.0f, Math.min(1.0f, m.getToggleAnimation().getValue()));
            if (anim <= 0.02f) continue;

            if (rowCount >= maxRows || curY + rowH * anim > screenH - 20.0f) {
                hiddenCount++;
                continue;
            }

            CachedModuleText textInfo = getModuleText(m, fontStyle, fontScale);
            float pillW = textInfo.fullW + 13.0f;
            if (pillW > maxW) maxW = pillW;

            float alignedRightX = x + widgetW;
            float slideOffset = (1.0f - anim) * (pillW + 10.0f);
            float pillX = alignedRightX - pillW + slideOffset;

            int waveColor = ThemeManager.getInstance().getAccentColor(ThemeShimmerScope.HUD_ARRAYLIST, i * 18);
            int textColor = ThemeManager.getInstance().getAccentColor(ThemeShimmerScope.HUD_TEXT, i * 18);
            int alpha255 = (int) (255 * anim);

            RowHolder row = getHolder(rowCount++);
            row.pillX = pillX;
            row.pillY = curY;
            row.pillW = pillW;
            row.rowH = rowH;
            row.waveColor = waveColor;
            row.textColor = textColor;
            row.alpha255 = alpha255;
            row.anim = anim;
            row.name = textInfo.lastName;
            row.spaceSuffix = textInfo.spaceSuffix;
            row.nameW = textInfo.nameW;

            curY += rowH * anim;
        }

        if (hiddenCount > 0 && curY + rowH <= screenH - 4.0f) {
            if (hiddenCount != lastHiddenCount || !Objects.equals(fontStyle, lastMoreFontStyle) || fontScale != lastMoreFontScale) {
                lastHiddenCount = hiddenCount;
                lastMoreFontStyle = fontStyle;
                lastMoreFontScale = fontScale;
                cachedMoreText = "+" + hiddenCount + " more";
                cachedMoreW = Render2DHelper.getTextWidth(cachedMoreText, scale);
            }
            float pillW = cachedMoreW + 13.0f;
            if (pillW > maxW) maxW = pillW;

            RowHolder moreRow = getHolder(rowCount++);
            moreRow.pillX = x + widgetW - pillW;
            moreRow.pillY = curY;
            moreRow.pillW = pillW;
            moreRow.rowH = rowH;
            moreRow.waveColor = ThemeManager.getInstance().getAccentColor(ThemeShimmerScope.HUD_ARRAYLIST, rowCount * 18);
            moreRow.textColor = ThemeManager.getInstance().getAccentColor(ThemeShimmerScope.HUD_TEXT, rowCount * 18);
            moreRow.alpha255 = 215;
            moreRow.anim = 1.0f;
            moreRow.name = cachedMoreText;
            moreRow.spaceSuffix = null;
            moreRow.nameW = cachedMoreW;

            curY += rowH;
        }

        if (rowCount == 0) {
            dragWidget.setBounds(90.0f, 20.0f);
            return;
        }

        float totalH = curY - y;
        dragWidget.setBounds(maxW, Math.max(20.0f, totalH));

        boolean dark = SystemTheme.isDark();
        boolean systemStyle = !SystemTheme.isOpticumeStyle();
        InterfaceModule iface = InterfaceModule.getInstance();
        boolean glass = !systemStyle
                && (iface == null || iface.isEffectiveLiquidGlass("ArrayList"))
                && AdaptiveVisualsController.getInstance().isLiquidGlassAllowed();
        float radius = iface != null ? Math.min(iface.getEffectiveRadius(3.0f), (rowH - 1.0f) * 0.45f) : 3.0f;

        Theme theme = ThemeManager.getInstance().getCurrentTheme();
        int surfaceBg = systemStyle
                ? SystemTheme.surface()
                : (dark ? ColorUtils.interpolateColor(0xFF0E0F15, theme.getCardColor(), 0.42f) : SystemTheme.surface());
        int glassOpacity = iface != null ? iface.getGlassOpacityAlpha() : 150;
        int blurFillTint = ColorUtils.withAlpha(dark ? theme.getCardColor() : SystemTheme.surface(), Math.round(glassOpacity * 0.35f));

        HudPanelRenderer.beginWidget("ArrayList");
        try {
            if (glass) {
                int passes = iface != null ? iface.getBlurPasses() : 3;
                float offset = iface != null ? iface.getBlurOffset() : 2.0f;
                KawaseBlurRenderer.requestWorldBlur(passes, offset);
            }

            float rightEdge = x + widgetW;
            if (accentBar.isEnabled() && !systemStyle) {
                int glowAccent = ThemeManager.getInstance().getAccentColor(ThemeShimmerScope.HUD_ARRAYLIST, 0);
                if (!dark) {
                    glowAccent = SystemTheme.ensureContrastOn(glowAccent, surfaceBg);
                }
                Render2DHelper.drawGlow(context, rightEdge - 5.0f, y, 5.0f, totalH, 6.0f,
                        ColorUtils.withAlpha(glowAccent, dark ? 45 : 24));
            }

            boolean showBar = accentBar.isEnabled();
            float textPadR = showBar ? 2.2f : 0.0f;
            for (int i = 0; i < rowCount; i++) {
                RowHolder row = rowHolders.get(i);
                float pillH = row.rowH - 1.0f;
                if (glass) {
                    Render2DHelper.drawBlurredRoundedRect(context, row.pillX, row.pillY, row.pillW, pillH,
                            radius, blurFillTint, row.anim);
                    int glassTint = ColorUtils.withAlpha(surfaceBg,
                            Math.round((dark ? glassOpacity : Math.max(182, glassOpacity)) * row.anim));
                    Render2DHelper.drawRoundedRectFloat(context, row.pillX, row.pillY, row.pillW, pillH, radius, glassTint);
                } else {
                    int fillCol = ColorUtils.withAlpha(surfaceBg, Math.round(236 * row.anim));
                    Render2DHelper.drawRoundedRectFloat(context, row.pillX, row.pillY, row.pillW, pillH, radius, fillCol);
                }

                int borderCol = (systemStyle || !dark)
                        ? SystemTheme.fade(SystemTheme.border(), row.anim * 0.9f)
                        : ColorUtils.rgba(255, 255, 255, Math.round(26 * row.anim));
                Render2DHelper.drawRoundedOutlineFloat(context, row.pillX, row.pillY, row.pillW, pillH, radius, 0.75f, borderCol);

                if (showBar) {
                    int barBase = systemStyle
                            ? SystemTheme.primary()
                            : (!dark ? SystemTheme.ensureContrastOn(row.waveColor, surfaceBg) : row.waveColor);
                    float barX = row.pillX + row.pillW - textPadR;
                    Render2DHelper.drawRoundedRectFloat(context, barX, row.pillY, 2.2f, pillH, 1.0f,
                            ColorUtils.withAlpha(barBase, row.alpha255));
                }
            }

            boolean useThemeText = textColorMode.is("Theme Text");
            boolean shadow = dark;
            for (int i = 0; i < rowCount; i++) {
                RowHolder row = rowHolders.get(i);
                int nameCol;
                if (useThemeText) {
                    nameCol = HudPanelRenderer.hudTextColor(row.anim);
                } else if (systemStyle) {
                    nameCol = SystemTheme.fade(SystemTheme.primary(), row.anim);
                } else {
                    int accentCol = !dark ? SystemTheme.ensureContrastOn(row.textColor, surfaceBg) : row.textColor;
                    nameCol = ColorUtils.withAlpha(accentCol, row.alpha255);
                }
                Render2DHelper.drawScaledText(context, row.name, row.pillX + 5.0f, row.pillY + 3.2f,
                        nameCol, scale, shadow);
                if (row.spaceSuffix != null) {
                    Render2DHelper.drawScaledText(context, row.spaceSuffix, row.pillX + 5.0f + row.nameW, row.pillY + 3.2f,
                            HudPanelRenderer.hudMutedColor(row.anim), scale, shadow);
                }
            }
        } finally {
            HudPanelRenderer.endWidget();
        }
    }
}
