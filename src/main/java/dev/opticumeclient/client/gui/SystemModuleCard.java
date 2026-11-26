package dev.opticumeclient.client.gui;

import dev.opticumeclient.client.modules.Module;
import dev.opticumeclient.client.render.ColorUtils;
import dev.opticumeclient.client.render.Render2DHelper;
import dev.opticumeclient.client.render.TextureAssets;
import dev.opticumeclient.client.render.ThemeManager;
import dev.opticumeclient.client.setting.BooleanSetting;
import dev.opticumeclient.client.setting.ColorSetting;
import dev.opticumeclient.client.setting.ModeSetting;
import dev.opticumeclient.client.setting.NumberSetting;
import dev.opticumeclient.client.setting.RunSetting;
import dev.opticumeclient.client.setting.Setting;
import dev.opticumeclient.client.setting.TextSetting;
import net.minecraft.client.gui.GuiGraphicsExtractor;

import java.util.HashMap;
import java.util.Map;

/**
 * Interactive module card featuring Desire {@code LightSetting}-style segmented chip grids,
 * glowing active outlines, thin sliders with white dots, compact square checkboxes,
 * inline Text/Run/Color controls, breadcrumb path header, and Bind footer row.
 */
public final class SystemModuleCard {
    public static final float HEADER_HEIGHT = 32.0f;
    private static final float PAD_X = 9.0f;
    private static final float SETTING_GAP = 6.0f;

    public final Module module;
    public float x;
    public float y;
    public float width;

    private float toggleAnim;
    private float expandAnim;
    private float hoverAnim;
    private float flashAnim;

    private final Map<BooleanSetting, Float> boolAnims = new HashMap<>();
    private final Map<NumberSetting, Float> sliderVisual = new HashMap<>();
    private final Map<Setting<?>, float[]> segCellAnims = new HashMap<>();
    private final Map<RunSetting, float[]> runAnims = new HashMap<>();
    private ColorSetting expandedColorPicker;
    private ModeSetting expandedLargeMode;

    public SystemModuleCard(Module module) {
        this.module = module;
        this.toggleAnim = module.isEnabled() ? 1.0f : 0.0f;
        this.expandAnim = module.isExpanded() ? 1.0f : 0.0f;
    }

    public boolean hasVisibleSettings() {
        for (Setting<?> s : module.getSettings()) {
            if (s.isVisible()) return true;
        }
        return false;
    }

    public void triggerFlash() {
        this.flashAnim = 1.0f;
    }

    public void closePopups() {
        this.expandedLargeMode = null;
    }

    boolean isColorPickerExpanded(ColorSetting cs) {
        return cs == expandedColorPicker;
    }

    void toggleExpandedColorPicker(ColorSetting cs) {
        expandedColorPicker = (expandedColorPicker == cs) ? null : cs;
    }

    boolean isLargeModeExpanded(ModeSetting ms) {
        return ms == expandedLargeMode;
    }

    void toggleExpandedLargeMode(ModeSetting ms) {
        expandedLargeMode = (expandedLargeMode == ms) ? null : ms;
    }

    public float computeHeight() {
        if (!hasVisibleSettings() || expandAnim <= 0.002f) {
            return HEADER_HEIGHT;
        }
        float settingsH = computeExpandedBodyHeight();
        return HEADER_HEIGHT + (1.0f + settingsH) * expandAnim;
    }

    private float computeExpandedBodyHeight() {
        float h = 6.0f + 22.0f;
        float innerW = Math.max(80.0f, width - PAD_X * 2.0f);
        for (Setting<?> s : module.getSettings()) {
            if (!s.isVisible()) continue;
            h += CardSettingRenderer.getSettingHeight(this, s, innerW) + SETTING_GAP;
        }
        h += 17.0f + 7.0f;
        return h;
    }

    public void updateAnimations(float dt, float mouseX, float mouseY, boolean allowHover) {
        float tRate = 1.0f - (float) Math.exp(-15.0f * dt);
        float eRate = 1.0f - (float) Math.exp(-13.0f * dt);

        toggleAnim += ((module.isEnabled() ? 1.0f : 0.0f) - toggleAnim) * tRate;
        boolean wantExpand = module.isExpanded() && hasVisibleSettings();
        expandAnim += ((wantExpand ? 1.0f : 0.0f) - expandAnim) * eRate;
        if (Math.abs((wantExpand ? 1.0f : 0.0f) - expandAnim) < 0.002f) {
            expandAnim = wantExpand ? 1.0f : 0.0f;
        }

        boolean hovered = allowHover && isInside(mouseX, mouseY, x, y, width, HEADER_HEIGHT);
        hoverAnim += ((hovered ? 1.0f : 0.0f) - hoverAnim) * (1.0f - (float) Math.exp(-12.0f * dt));

        if (flashAnim > 0.0f) {
            flashAnim = Math.max(0.0f, flashAnim - dt * 1.1f);
        }
    }

    public void render(
            GuiGraphicsExtractor context,
            float dt,
            float mouseX,
            float mouseY,
            float alpha,
            boolean isFavorite,
            boolean isBinding,
            ClickGuiScreen host,
            ClickGuiScreen.HoverTarget outHover
    ) {
        float h = computeHeight();
        float radius = 9.0f;

        Render2DHelper.drawRoundedRectFloat(context, x, y, width, h, radius, SystemTheme.fade(SystemTheme.bg(), alpha));

        int baseBorder = SystemTheme.border();
        int accent = ThemeManager.getInstance().getAccentColor(0);
        int activeOutline = module.isEnabled()
                ? ColorUtils.interpolateColor(baseBorder, accent, 0.35f)
                : baseBorder;
        Render2DHelper.drawRoundedOutlineFloat(context, x, y, width, h, radius, 1.0f, SystemTheme.fade(activeOutline, alpha));

        if (flashAnim > 0.01f) {
            Render2DHelper.drawRoundedOutlineFloat(context, x, y, width, h, radius, 1.2f,
                    ColorUtils.withAlphaFactor(accent, alpha * flashAnim));
        }

        renderHeader(context, alpha, mouseX, mouseY, isFavorite, isBinding, accent, outHover);

        if (hasVisibleSettings() && expandAnim > 0.01f) {
            float divY = y + HEADER_HEIGHT;
            float bodyAlpha = alpha * expandAnim;
            Render2DHelper.drawRect(context, x + PAD_X, divY, width - PAD_X * 2.0f, 1.0f,
                    SystemTheme.fade(SystemTheme.border(), bodyAlpha));

            boolean clipDuringAnim = expandAnim < 0.995f;
            if (clipDuringAnim) {
                int sy1 = Math.round(divY + 1.0f);
                int sy2 = Math.max(sy1, Math.round(y + h - 3.0f));
                context.enableScissor(Math.round(x + 1), sy1, Math.round(x + width - 1), sy2);
            }

            float innerW = width - PAD_X * 2.0f;
            float sy = divY + 6.0f;
            sy = renderBreadcrumbHeader(context, x + PAD_X, sy, innerW, accent, bodyAlpha);

            for (Setting<?> s : module.getSettings()) {
                if (!s.isVisible()) continue;
                float sh = CardSettingRenderer.getSettingHeight(this, s, innerW);
                CardSettingRenderer.renderSetting(this, context, dt, s, x + PAD_X, sy, innerW,
                        mouseX, mouseY, bodyAlpha, accent, host, outHover,
                        boolAnims, sliderVisual, segCellAnims, runAnims);
                sy += sh + SETTING_GAP;
            }

            renderBindFooter(context, x + PAD_X, sy, innerW, mouseX, mouseY, isBinding, accent, bodyAlpha);

            if (clipDuringAnim) {
                context.disableScissor();
            }
        }
    }

    private float renderBreadcrumbHeader(GuiGraphicsExtractor context, float sx, float sy, float sw,
                                         int accent, float alpha) {
        float cell = 2.8f;
        float gap = 1.2f;
        int acc = ColorUtils.withAlphaFactor(accent, alpha);
        for (int i = 0; i < 4; i++) {
            float bx = sx + (i % 2) * (cell + gap);
            float by = sy + 1.0f + (i / 2) * (cell + gap);
            Render2DHelper.drawRoundedRectFloat(context, bx, by, cell, cell, 0.7f, acc);
        }

        float tx = sx + cell * 2.0f + gap + 5.0f;
        String catPrefix = module.getCategory().getDisplayName() + " / ";
        float catW = Render2DHelper.getTextWidth(catPrefix, 0.72f);
        Render2DHelper.drawScaledText(context, catPrefix, tx, sy + 0.5f,
                SystemTheme.fade(SystemTheme.foreground(), alpha), 0.72f, false);
        Render2DHelper.drawScaledText(context, Render2DHelper.trimToWidth(module.getName(), 0.72f, Math.max(20.0f, sx + sw - (tx + catW))),
                tx + catW, sy + 0.5f, acc, 0.72f, false);

        float iy = sy + 10.5f;
        Render2DHelper.drawTextureFloat(context, TextureAssets.DESIRE_GUI_INFO, sx, iy, 6.5f, 6.5f,
                SystemTheme.fade(SystemTheme.mutedFg(), alpha * 0.65f));
        String desc = (module.getDescription() != null && !module.getDescription().isBlank())
                ? module.getDescription() : module.getSettings().size() + " settings";
        Render2DHelper.drawScaledText(context, Render2DHelper.trimToWidth(desc, 0.63f, sw - 10.0f),
                sx + 9.5f, iy, SystemTheme.fade(SystemTheme.mutedFg(), alpha * 0.65f), 0.63f, false);

        return sy + 22.0f;
    }

    private void renderBindFooter(GuiGraphicsExtractor context, float sx, float sy, float sw,
                                  float mouseX, float mouseY, boolean isBinding, int accent, float alpha) {
        Render2DHelper.drawScaledText(context, "Bind", sx, sy + 4.0f,
                SystemTheme.fade(SystemTheme.foreground(), alpha), 0.76f, false);

        String label = isBinding ? "Press key" : (module.getKeyBind() > 0 ? getKeyName(module.getKeyBind()) : "None");
        float txtW = Render2DHelper.getTextWidth(label, 0.74f);
        boolean active = isBinding || module.getKeyBind() > 0;
        boolean hov = isInside(mouseX, mouseY, sx, sy, sw, 16.0f);

        float pulse = isBinding ? (0.55f + 0.45f * (float) Math.sin(System.currentTimeMillis() / 160.0)) : 1.0f;
        int col = active ? ColorUtils.withAlphaFactor(accent, alpha * pulse)
                : SystemTheme.fade(hov ? SystemTheme.foreground() : SystemTheme.mutedFg(), alpha * 0.8f);

        Render2DHelper.drawScaledText(context, label, sx + sw - txtW, sy + 4.0f, col, 0.74f, false);
        Render2DHelper.drawTextureFloat(context, TextureAssets.DESIRE_GUI_KEYBOARD_BIG,
                sx + sw - txtW - 12.0f, sy + 3.0f, 9.0f, 9.0f, col);
    }

    private void renderHeader(
            GuiGraphicsExtractor context,
            float alpha,
            float mouseX,
            float mouseY,
            boolean isFavorite,
            boolean isBinding,
            int accent,
            ClickGuiScreen.HoverTarget outHover
    ) {
        float switchW = 22.0f;
        float switchH = 12.0f;
        float switchX = x + width - PAD_X - switchW;
        float switchY = y + (HEADER_HEIGHT - switchH) * 0.5f;

        float starSize = 10.5f;
        float starX = switchX - 5.0f - starSize;
        float starY = y + (HEADER_HEIGHT - starSize) * 0.5f;
        float starAlpha = isFavorite ? 1.0f : (0.18f + 0.55f * hoverAnim);
        int starColor = isFavorite
                ? SystemTheme.fade(SystemTheme.FAVORITE_GOLD, alpha * starAlpha)
                : SystemTheme.fade(SystemTheme.mutedFg(), alpha * starAlpha);
        Render2DHelper.drawTextureFloat(context,
                isFavorite ? TextureAssets.ICON_STAR_FILLED : TextureAssets.ICON_FAVORITES,
                starX, starY, starSize, starSize, starColor);

        float rightCursor = starX - 4.0f;
        boolean showBind = isBinding || module.getKeyBind() > 0 || hoverAnim > 0.15f;
        if (showBind) {
            String bindText = isBinding ? "..." : (module.getKeyBind() > 0 ? getKeyName(module.getKeyBind()) : "+");
            float bindScale = 0.66f;
            float bw = Math.max(14.0f, Render2DHelper.getTextWidth(bindText, bindScale) + 6.0f);
            float bh = 11.5f;
            float bx = rightCursor - bw;
            float by = y + (HEADER_HEIGHT - bh) * 0.5f;
            float bAlpha = alpha * (isBinding || module.getKeyBind() > 0 ? 1.0f : hoverAnim);
            int bFill = isBinding ? accent : ColorUtils.withAlpha(accent, 42);
            int bText = isBinding ? 0xFFFFFFFF : accent;
            Render2DHelper.drawRoundedRectFloat(context, bx, by, bw, bh, 3.0f, ColorUtils.withAlphaFactor(bFill, bAlpha));
            Render2DHelper.drawScaledText(context, bindText,
                    bx + (bw - Render2DHelper.getTextWidth(bindText, bindScale)) * 0.5f, by + 2.8f,
                    ColorUtils.withAlphaFactor(bText, bAlpha), bindScale, false);
            rightCursor = bx - 4.0f;
        }

        int trackColor = ColorUtils.interpolateColor(SystemTheme.elevated(), accent, toggleAnim);
        int trackOutline = ColorUtils.interpolateColor(SystemTheme.border(), accent, toggleAnim);
        Render2DHelper.drawRoundedRectFloat(context, switchX, switchY, switchW, switchH, 6.0f,
                ColorUtils.withAlphaFactor(trackColor, alpha));
        Render2DHelper.drawRoundedOutlineFloat(context, switchX, switchY, switchW, switchH, 6.0f, 1.0f,
                ColorUtils.withAlphaFactor(trackOutline, alpha));

        float knobSize = 8.0f;
        float knobX = switchX + 2.0f + toggleAnim * (switchW - knobSize - 4.0f);
        float knobY = switchY + (switchH - knobSize) * 0.5f;
        int knobCol = ColorUtils.interpolateColor(SystemTheme.mutedFg(), 0xFFFFFFFF, toggleAnim);
        Render2DHelper.drawCircle(context, knobX + knobSize * 0.5f, knobY + knobSize * 0.5f, knobSize * 0.5f,
                ColorUtils.withAlphaFactor(knobCol, alpha));

        float nameScale = 0.86f;
        float maxTextW = Math.max(24.0f, rightCursor - (x + PAD_X) - 2.0f);
        String name = Render2DHelper.trimToWidth(module.getName(), nameScale, maxTextW);
        int titleCol = ColorUtils.interpolateColor(
                ColorUtils.interpolateColor(SystemTheme.mutedFg(), SystemTheme.foreground(), 0.55f),
                accent,
                toggleAnim * 0.72f
        );
        Render2DHelper.drawScaledText(context, name, x + PAD_X, y + 10.0f,
                ColorUtils.withAlphaFactor(titleCol, alpha), nameScale, false);

        if (hasVisibleSettings() && expandAnim < 0.05f) {
            Render2DHelper.drawCircle(context, x + PAD_X + Render2DHelper.getTextWidth(name, nameScale) + 5.0f,
                    y + HEADER_HEIGHT * 0.5f, 1.4f, SystemTheme.fade(SystemTheme.mutedFg(), alpha * 0.7f));
        }

        if (isInside(mouseX, mouseY, x, y, width, HEADER_HEIGHT) && module.getDescription() != null && !module.getDescription().isBlank()) {
            outHover.title = module.getName();
            outHover.description = module.getDescription();
        }
    }

    public boolean handleClick(double mx, double my, int button, ClickGuiScreen host, float contentTop, float contentBottom) {
        float cardBottom = y + computeHeight();
        float visTop = Math.max(contentTop, y);
        float visBot = Math.min(contentBottom, cardBottom);
        if (my < visTop || my > visBot) {
            return false;
        }

        if (isInside(mx, my, x, y, width, HEADER_HEIGHT)) {
            host.setFocusedTextSetting(null, null);
            float switchW = 22.0f;
            float switchX = x + width - PAD_X - switchW;
            float starX = switchX - 5.0f - 10.5f;

            if (button == 0 && mx >= switchX - 2.0f) {
                module.setEnabled(!module.isEnabled());
                return true;
            }
            if (button == 0 && mx >= starX - 2.0f && mx < switchX - 2.0f) {
                host.toggleFavorite(module);
                return true;
            }

            boolean showBind = host.isBinding(module) || module.getKeyBind() > 0 || hoverAnim > 0.15f;
            if (showBind) {
                String bindText = host.isBinding(module) ? "..." : (module.getKeyBind() > 0 ? getKeyName(module.getKeyBind()) : "+");
                float bw = Math.max(14.0f, Render2DHelper.getTextWidth(bindText, 0.66f) + 6.0f);
                float bx = starX - 4.0f - bw;
                if (mx >= bx - 2.0f && mx < starX - 2.0f) {
                    if (button == 1) {
                        module.setKeyBind(0);
                        host.setBindingModule(null);
                    } else if (button == 0) {
                        host.setBindingModule(host.isBinding(module) ? null : module);
                    }
                    return true;
                }
            }

            if (button == 1 || button == 0) {
                if (hasVisibleSettings()) {
                    module.toggleExpanded();
                } else {
                    module.setEnabled(!module.isEnabled());
                }
                return true;
            }
        }

        float bodyTop = Math.max(visTop, y + HEADER_HEIGHT + 1.0f);
        float bodyBot = Math.min(contentBottom, Math.max(bodyTop, cardBottom - (expandAnim < 0.995f ? 3.0f : 0.0f)));
        if (hasVisibleSettings() && expandAnim > 0.05f && my >= bodyTop && my <= bodyBot) {
            float innerW = width - PAD_X * 2.0f;
            float sx = x + PAD_X;
            float sy = y + HEADER_HEIGHT + 6.0f + 22.0f;
            for (Setting<?> s : module.getSettings()) {
                if (!s.isVisible()) continue;
                float sh = CardSettingRenderer.getSettingHeight(this, s, innerW);
                float hitTop = Math.max(sy, bodyTop);
                float hitBot = Math.min(sy + sh, bodyBot);
                if (hitBot > hitTop && isInside(mx, my, sx, hitTop, innerW, hitBot - hitTop)) {
                    if (!(s instanceof TextSetting)) {
                        host.setFocusedTextSetting(null, null);
                    }
                    return CardSettingRenderer.handleSettingClick(this, s, mx, my, sx, sy, innerW, button, host, runAnims);
                }
                sy += sh + SETTING_GAP;
            }
            host.setFocusedTextSetting(null, null);
            float bindTop = Math.max(sy, bodyTop);
            float bindBot = Math.min(sy + 17.0f, bodyBot);
            if (bindBot > bindTop && isInside(mx, my, sx, bindTop, innerW, bindBot - bindTop)) {
                if (button == 1) {
                    module.setKeyBind(0);
                    host.setBindingModule(null);
                } else if (button == 0) {
                    host.setBindingModule(host.isBinding(module) ? null : module);
                }
                return true;
            }
        }
        return false;
    }

    public static void updateSliderValue(NumberSetting ns, double mx, float sx, float sw) {
        CardSettingRenderer.updateSliderValue(ns, mx, sx, sw);
    }

    public static void updateColorDrag(ColorSetting cs, int mode, double mx, double my, float px, float py, float pw, float svH) {
        CardColorPickerWidget.updateColorDrag(cs, mode, mx, my, px, py, pw, svH);
    }

    static boolean isInside(double mx, double my, float x, float y, float w, float h) {
        return mx >= x && mx <= x + w && my >= y && my <= y + h;
    }

    public static String getKeyName(int key) {
        return KeyNameUtil.getKeyName(key);
    }
}
