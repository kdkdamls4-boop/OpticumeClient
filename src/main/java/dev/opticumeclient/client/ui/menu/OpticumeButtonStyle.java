package dev.opticumeclient.client.ui.menu;

import dev.opticumeclient.client.gui.ClickGuiStyle;
import dev.opticumeclient.client.gui.SystemTheme;
import dev.opticumeclient.client.modules.hud.InterfaceModule;
import dev.opticumeclient.client.render.ColorUtils;
import dev.opticumeclient.client.render.Render2DHelper;
import dev.opticumeclient.client.render.TextureAssets;
import dev.opticumeclient.client.render.Theme;
import dev.opticumeclient.client.render.ThemeManager;
import dev.opticumeclient.client.render.ThemeShimmerScope;
import dev.opticumeclient.client.render.UiSpring;
import dev.opticumeclient.client.render.font.OpticumeFonts;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.util.Util;
import org.joml.Matrix3x2fStack;

import java.util.WeakHashMap;

/**
 * Shared Global UI button, slider, EditBox, and glass surface renderer supporting
 * System/Opticume styles, Dark/Light palettes, WCAG-safe text contrast, and 4 UiSpring hover FX.
 */
public final class OpticumeButtonStyle {
    public enum HoverFx {
        FILL_SWEEP("Fill Sweep"),
        CENTER_FILL("Center Fill"),
        LIQUID_SHEEN("Liquid Sheen"),
        GLOW_LIFT("Glow Lift");

        private final String label;

        HoverFx(String label) {
            this.label = label;
        }

        public String getLabel() {
            return label;
        }

        public static HoverFx fromName(String raw) {
            if (raw == null || raw.isBlank()) return FILL_SWEEP;
            String s = raw.trim();
            for (HoverFx fx : values()) {
                if (fx.label.equalsIgnoreCase(s) || fx.name().equalsIgnoreCase(s)) {
                    return fx;
                }
            }
            return FILL_SWEEP;
        }
    }

    public record ButtonPalette(
            int bgIdle,
            int bgHover,
            int borderIdle,
            int borderHover,
            int textIdle,
            int textHover,
            int textMuted,
            int fillLeft,
            int fillRight,
            int fillMid,
            int bevelColor,
            int glowColor,
            int trackBg,
            int trackBorder,
            int handleFill,
            int handleBorder,
            boolean textShadow
    ) {
    }

    private static final WeakHashMap<Object, AnimState> WIDGET_STATES = new WeakHashMap<>();

    private static final class PaletteCacheSlot {
        boolean valid;
        ClickGuiStyle style;
        boolean dark;
        int accent1;
        int accent2;
        int themeCard;
        int themeText;
        Theme.ThemeTone tone;
        ButtonPalette palette;

        boolean matches(ClickGuiStyle s, boolean d, int a1, int a2, int card, int txt, Theme.ThemeTone t) {
            return valid && style == s && dark == d && accent1 == a1 && accent2 == a2
                    && themeCard == card && themeText == txt && tone == t;
        }

        void store(ClickGuiStyle s, boolean d, int a1, int a2, int card, int txt, Theme.ThemeTone t, ButtonPalette p) {
            style = s;
            dark = d;
            accent1 = a1;
            accent2 = a2;
            themeCard = card;
            themeText = txt;
            tone = t;
            palette = p;
            valid = true;
        }
    }

    private static final class ThreadScratch {
        final int[] gradPair = new int[2];
        final int[] contrastPair = new int[2];
        final PaletteCacheSlot inactiveSlot = new PaletteCacheSlot();
        final PaletteCacheSlot activeSlot = new PaletteCacheSlot();
    }

    private static final ThreadLocal<ThreadScratch> SCRATCH = ThreadLocal.withInitial(ThreadScratch::new);

    private static final class AnimState {
        final UiSpring hoverSpring = new UiSpring(0.0f, 340.0f, 0.86f);
        final UiSpring fillSpring = new UiSpring(0.0f, 240.0f, 0.88f);
        final UiSpring pressSpring = new UiSpring(0.0f, 480.0f, 0.78f);
        float sheen;
        boolean wasHovered;
        long lastNanos = System.nanoTime();
        float lastFillT;
    }

    private OpticumeButtonStyle() {
    }

    public static boolean isGlobalMcThemeEnabled() {
        InterfaceModule iface = InterfaceModule.getInstance();
        return iface != null ? iface.isGlobalMcThemeEnabled() : MenuConfigStore.isGlobalMcTheme();
    }

    public static boolean resolveEffectiveDarkMode() {
        InterfaceModule iface = InterfaceModule.getInstance();
        String mode = iface != null ? iface.getButtonMode() : MenuConfigStore.getButtonMode();
        if ("Dark".equalsIgnoreCase(mode)) return true;
        if ("Light".equalsIgnoreCase(mode)) return false;
        return SystemTheme.isDark();
    }

    public static HoverFx getActiveHoverFx() {
        InterfaceModule iface = InterfaceModule.getInstance();
        String raw = iface != null ? iface.getButtonHoverFx() : MenuConfigStore.getButtonHoverFx();
        return HoverFx.fromName(raw);
    }

    public static boolean shouldDrawTextShadow() {
        return resolveEffectiveDarkMode();
    }

    public static Identifier resolveCustomSpriteIcon(Identifier vanillaSprite) {
        if (vanillaSprite == null) return null;
        return switch (vanillaSprite.getPath()) {
            case "pause_menu/bug" -> TextureAssets.UI_BUG_ICON;
            case "pause_menu/social_interactions" -> TextureAssets.UI_FEEDBACK_ICON;
            case "friends/friends" -> TextureAssets.ICON_FRIENDS;
            case "pause_menu/player_reporting" -> TextureAssets.UI_REPORT_ICON;
            case "icon/language" -> TextureAssets.DESIRE_HUD_GLOBE;
            default -> null;
        };
    }

    public static int resolveIconTint(boolean active, boolean hovered, float alpha) {
        return resolveIconTint(null, active, hovered, alpha);
    }

    public static int resolveIconTint(Object key, boolean active, boolean hovered, float alpha) {
        return resolveIconTint(key, active, hovered, alpha, 0);
    }

    public static int resolveIconTint(Object key, boolean active, boolean hovered, float alpha, int idleOverride) {
        ButtonPalette p = computeButtonPalette(
                SystemTheme.style(),
                resolveEffectiveDarkMode(),
                ThemeManager.getInstance().getCurrentTheme(),
                active
        );
        if (!active) {
            return ColorUtils.withAlphaFactor(p.textMuted(), alpha);
        }
        int idleColor = idleOverride != 0 ? idleOverride : p.textIdle();
        HoverFx fx = getActiveHoverFx();
        boolean fillsBackground = fx == HoverFx.FILL_SWEEP || fx == HoverFx.CENTER_FILL;
        if (!fillsBackground) {
            return ColorUtils.withAlphaFactor(idleColor, alpha);
        }
        float fillT;
        AnimState st = key != null ? WIDGET_STATES.get(key) : null;
        if (st != null) {
            fillT = Mth.clamp(st.lastFillT, 0.0f, 1.0f);
        } else {
            fillT = hovered ? 1.0f : 0.0f;
        }
        int base = ColorUtils.interpolateColor(idleColor, p.textHover(), fillT);
        return ColorUtils.withAlphaFactor(base, alpha);
    }

    /**
     * Pure-Java button/slider palette computation (unit-testable without Minecraft).
     */
    public static ButtonPalette computeButtonPalette(ClickGuiStyle style, boolean dark, Theme theme, boolean active) {
        int prim = theme != null ? theme.getPrimaryColor() : 0xFF2DD4BF;
        int sec = theme != null ? theme.getSecondaryColor() : 0xFF0EA5E9;
        int card = theme != null ? theme.getCardColor() : (dark ? 0xFF131520 : 0xFFEDF1F8);
        int text = theme != null ? theme.getTextColor() : (dark ? 0xFFF8FAFC : 0xFF0F172A);
        Theme.ThemeTone tone = theme != null ? theme.getTone() : (dark ? Theme.ThemeTone.DARK : Theme.ThemeTone.LIGHT);
        return computeButtonPalette(style, dark, prim, sec, card, text, tone, active);
    }

    public static ButtonPalette computeButtonPalette(
            ClickGuiStyle style,
            boolean dark,
            int accent1,
            int accent2,
            int themeCard,
            int themeText,
            Theme.ThemeTone tone,
            boolean active
    ) {
        ClickGuiStyle resolvedStyle = style != null ? style : ClickGuiStyle.OPTICUME;
        boolean systemStyle = resolvedStyle == ClickGuiStyle.SYSTEM;
        int p1 = forceOpaque(accent1);
        int p2 = forceOpaque(accent2);

        ThreadScratch scratch = SCRATCH.get();
        PaletteCacheSlot slot = active ? scratch.activeSlot : scratch.inactiveSlot;
        if (slot.matches(resolvedStyle, dark, p1, p2, themeCard, themeText, tone)) {
            return slot.palette;
        }

        ButtonPalette computed;
        if (!active) {
            if (dark) {
                int bg = systemStyle ? 0xD7141416 : 0xA80A0D16;
                int border = systemStyle ? 0x80323236 : 0x26FFFFFF;
                int txt = 0xFFA1A1AA;
                computed = new ButtonPalette(
                        bg, bg, border, border, txt, txt, 0xFF71717A,
                        bg, bg, forceOpaque(bg), 0x00FFFFFF, 0x00000000,
                        bg, border, 0x908892A4, 0x400A0A0A, true
                );
            } else {
                int bg = systemStyle ? 0xEBE5E7EB : 0xCCE6EBF4;
                int border = systemStyle ? 0xFFD4D4D8 : 0x450F172A;
                int txt = systemStyle ? 0xFF52525B : 0xFF475569;
                computed = new ButtonPalette(
                        bg, bg, border, border, txt, txt, 0xFF64748B,
                        bg, bg, forceOpaque(bg), 0x00FFFFFF, 0x00000000,
                        bg, border, 0xFFA1A1AA, 0x8071717A, false
                );
            }
        } else if (systemStyle) {
            if (dark) {
                int bgIdle = 0xEB171717;
                int bgHover = 0xF5262626;
                int borderIdle = 0xEB404040;
                int borderHover = 0xF5737373;
                int fillL = 0xFFFAFAFA;
                int fillR = 0xFFE5E5E5;
                int fillMid = lerpOpaque(fillL, fillR, 0.5f);
                computed = new ButtonPalette(
                        bgIdle, bgHover, borderIdle, borderHover,
                        0xFFFAFAFA, bestContrastText(fillMid), 0xFFA1A1AA,
                        fillL, fillR, fillMid, 0x18FFFFFF, 0x22FFFFFF,
                        0xEB171717, 0xEB404040, 0xFFFAFAFA, 0x6E0A0A0A, true
                );
            } else {
                int bgIdle = 0xF2FAFAFA;
                int bgHover = 0xFAFFFFFF;
                int borderIdle = 0xFFD4D4D8;
                int borderHover = 0xFF71717A;
                int fillL = 0xFF171717;
                int fillR = 0xFF262626;
                int fillMid = lerpOpaque(fillL, fillR, 0.5f);
                computed = new ButtonPalette(
                        bgIdle, bgHover, borderIdle, borderHover,
                        0xFF0A0A0A, bestContrastText(fillMid), 0xFF52525B,
                        fillL, fillR, fillMid, 0x60FFFFFF, 0x200F172A,
                        0xEBE5E7EB, 0xFFD4D4D8, 0xFFFFFFFF, 0xFF71717A, false
                );
            }
        } else if (dark) {
            boolean cardIsDark = relativeLuminance(themeCard) < 0.25f;
            int baseCard = cardIsDark ? lerpOpaque(0xFF0A0E18, forceOpaque(themeCard), 0.35f) : 0xFF0B101C;
            int bgIdle = ColorUtils.withAlpha(baseCard, 178);
            int bgHover = ColorUtils.withAlpha(lerpOpaque(baseCard, 0xFF1E293B, 0.28f), 205);
            int borderIdle = 0x30FFFFFF;
            int borderHover = ColorUtils.withAlpha(lerpOpaque(0xFFFFFFFF, p1, 0.62f), 175);

            ensureFillContrastPair(p1, p2, true, scratch.contrastPair);
            int fillL = ColorUtils.withAlpha(scratch.contrastPair[0], 235);
            int fillR = ColorUtils.withAlpha(scratch.contrastPair[1], 235);
            int fillMid = lerpOpaque(scratch.contrastPair[0], scratch.contrastPair[1], 0.5f);
            int textIdle = (tone == Theme.ThemeTone.DARK && SystemTheme.wcagContrast(forceOpaque(themeText), baseCard) >= 4.5f)
                    ? forceOpaque(themeText)
                    : 0xFFF8FAFC;
            int textHover = bestContrastText(fillMid);
            int trackBg = ColorUtils.withAlpha(baseCard, 185);
            computed = new ButtonPalette(
                    bgIdle, bgHover, borderIdle, borderHover,
                    textIdle, textHover, 0xFFCBD5E1,
                    fillL, fillR, fillMid, 0x26FFFFFF, ColorUtils.withAlpha(p1, 56),
                    trackBg, 0x36FFFFFF, 0xFFF1F5F9, 0x6E0A0A0A, true
            );
        } else {
            boolean cardIsLight = relativeLuminance(themeCard) > 0.45f;
            int baseCard = cardIsLight ? lerpOpaque(0xFFF4F7FC, forceOpaque(themeCard), 0.55f)
                    : lerpOpaque(0xFFF3F6FC, p1, 0.06f);
            int bgIdle = ColorUtils.withAlpha(baseCard, 218);
            int bgHover = ColorUtils.withAlpha(lerpOpaque(baseCard, 0xFFFFFFFF, 0.45f), 236);
            int contrastAccent = SystemTheme.ensureContrastOn(p1, baseCard);
            int borderIdle = 0x480F172A;
            int borderHover = ColorUtils.withAlpha(contrastAccent, 185);

            ensureFillContrastPair(p1, p2, false, scratch.contrastPair);
            int fillL = ColorUtils.withAlpha(scratch.contrastPair[0], 236);
            int fillR = ColorUtils.withAlpha(scratch.contrastPair[1], 236);
            int fillMid = lerpOpaque(scratch.contrastPair[0], scratch.contrastPair[1], 0.5f);
            int textIdle = (tone == Theme.ThemeTone.LIGHT && SystemTheme.wcagContrast(forceOpaque(themeText), baseCard) >= 4.5f)
                    ? forceOpaque(themeText)
                    : 0xFF0F172A;
            int textHover = bestContrastText(fillMid);
            int trackBg = ColorUtils.withAlpha(lerpOpaque(0xFFE7ECF5, baseCard, 0.45f), 228);
            computed = new ButtonPalette(
                    bgIdle, bgHover, borderIdle, borderHover,
                    textIdle, textHover, 0xFF475569,
                    fillL, fillR, fillMid, 0x80FFFFFF, ColorUtils.withAlpha(contrastAccent, 36),
                    trackBg, 0x550F172A, 0xFFFFFFFF, 0xFF64748B, false
            );
        }
        slot.store(resolvedStyle, dark, p1, p2, themeCard, themeText, tone, computed);
        return computed;
    }

    /**
     * Resolves button text color across {@code fillT in [0, 1]} for any Hover FX style.
     */
    public static int resolveTextColor(ButtonPalette pal, HoverFx fx, float fillT, float alpha) {
        if (pal == null) return ColorUtils.withAlpha(0xFFFFFFFF, Math.round(255.0f * alpha));
        float mix = (fx == HoverFx.FILL_SWEEP || fx == HoverFx.CENTER_FILL)
                ? Mth.clamp(fillT, 0.0f, 1.0f)
                : 0.0f;
        int col = ColorUtils.interpolateColor(pal.textIdle(), pal.textHover(), mix);
        return ColorUtils.withAlphaFactor(col, Mth.clamp(alpha, 0.0f, 1.0f));
    }

    public static ButtonPalette getCurrentButtonPalette(boolean active, int overrideAccent) {
        ClickGuiStyle style = SystemTheme.style();
        boolean dark = resolveEffectiveDarkMode();
        Theme theme = ThemeManager.getInstance().getCurrentTheme();
        int[] pair = SCRATCH.get().gradPair;
        if (overrideAccent != 0) {
            pair[0] = overrideAccent;
            pair[1] = ColorUtils.interpolateColor(overrideAccent, theme != null ? theme.getSecondaryColor() : overrideAccent, 0.35f);
        } else {
            ThemeManager.getInstance().getGradientPair(ThemeShimmerScope.VANILLA_UI, 0, 30, pair);
        }
        int card = theme != null ? theme.getCardColor() : (dark ? 0xFF131520 : 0xFFEDF1F8);
        int txt = theme != null ? theme.getTextColor() : (dark ? 0xFFF8FAFC : 0xFF0F172A);
        Theme.ThemeTone tone = theme != null ? theme.getTone() : (dark ? Theme.ThemeTone.DARK : Theme.ThemeTone.LIGHT);
        return computeButtonPalette(style, dark, pair[0], pair[1], card, txt, tone, active);
    }

    private static float computeDt(AnimState st) {
        long now = System.nanoTime();
        float dt = Math.min(0.05f, Math.max(0.0001f, (now - st.lastNanos) / 1.0e9f));
        st.lastNanos = now;
        return dt;
    }

    public static void notifyButtonPressed(Object key) {
        if (key == null) return;
        AnimState st = WIDGET_STATES.get(key);
        if (st != null) {
            st.pressSpring.reset(1.0f);
        }
    }

    /**
     * Renders themed button background with {@link UiSpring} + selected {@link HoverFx} animation
     * for any vanilla {@code AbstractButton} via {@link dev.opticumeclient.mixin.AbstractButtonMixin}.
     */
    public static void renderVanillaButton(
            GuiGraphicsExtractor context,
            Object key,
            int x, int y, int width, int height,
            boolean active, boolean hoveredOrFocused, float alpha
    ) {
        if (width <= 0 || height <= 0 || alpha <= 0.01f) return;

        AnimState st = WIDGET_STATES.computeIfAbsent(key, k -> new AnimState());
        float dt = computeDt(st);
        boolean hovered = active && hoveredOrFocused;
        if (hovered && !st.wasHovered) {
            st.sheen = 0.001f;
        }
        st.wasHovered = hovered;

        float hv = Mth.clamp(st.hoverSpring.update(hovered ? 1.0f : 0.0f, dt), 0.0f, 1.0f);
        float fillT = Mth.clamp(st.fillSpring.update(hovered ? 1.0f : 0.0f, dt), 0.0f, 1.0f);
        st.pressSpring.update(0.0f, dt);
        st.lastFillT = fillT;

        if (st.sheen > 0.0f) {
            st.sheen += dt / 0.55f;
            if (st.sheen >= 1.0f) {
                st.sheen = 0.0f;
            }
        }

        boolean systemStyle = !SystemTheme.isOpticumeStyle();
        float radius = systemStyle ? Math.min(6.0f, Math.min(width, height) * 0.30f)
                : Math.min(8.0f, Math.min(width, height) * 0.36f);
        ButtonPalette pal = getCurrentButtonPalette(active, 0);
        HoverFx fx = getActiveHoverFx();

        if (!active) {
            Render2DHelper.drawRoundedRectFloat(context, x, y, width, height, radius,
                    ColorUtils.withAlphaFactor(pal.bgIdle(), alpha));
            Render2DHelper.drawRoundedOutlineFloat(context, x, y, width, height, radius, 0.85f,
                    ColorUtils.withAlphaFactor(pal.borderIdle(), alpha));
            return;
        }

        renderButtonSurfaceWithFx(context, x, y, width, height, radius, pal, fx, hv, fillT, st.sheen, false, alpha);
    }

    private static void renderButtonSurfaceWithFx(
            GuiGraphicsExtractor context,
            float x, float y, float width, float height, float radius,
            ButtonPalette pal, HoverFx fx, float hv, float fillT, float sheen,
            boolean highlighted, float alpha
    ) {
        boolean systemStyle = !SystemTheme.isOpticumeStyle();
        float glowStrength = highlighted ? Math.max(0.45f, hv) : hv;
        if ((fx == HoverFx.GLOW_LIFT || !systemStyle) && glowStrength > 0.02f) {
            float glowMul = (fx == HoverFx.GLOW_LIFT) ? 1.45f : 0.85f;
            Render2DHelper.drawGlow(context, x, y + 1.0f, width, height, fx == HoverFx.GLOW_LIFT ? 7.5f : 4.5f,
                    ColorUtils.withAlphaFactor(pal.glowColor(), glowStrength * glowMul * alpha));
        }

        int baseBg = ColorUtils.interpolateColor(pal.bgIdle(), pal.bgHover(), hv);
        if (highlighted) {
            baseBg = ColorUtils.interpolateColor(baseBg, pal.fillLeft(), 0.22f);
        }
        Render2DHelper.drawRoundedRectFloat(context, x, y, width, height, radius,
                ColorUtils.withAlphaFactor(baseBg, alpha));

        int fl = ColorUtils.withAlphaFactor(pal.fillLeft(), alpha);
        int fr = ColorUtils.withAlphaFactor(pal.fillRight(), alpha);

        if (fx == HoverFx.FILL_SWEEP && fillT > 0.005f) {
            if (fillT >= 0.995f) {
                Render2DHelper.drawGradientRoundedRectFloat(context, x, y, width, height, radius, fl, fl, fr, fr);
            } else {
                int sx1 = Mth.floor(x) - 1;
                int sy1 = Mth.floor(y) - 1;
                int sx2 = Math.round(x + width * fillT);
                int sy2 = Mth.ceil(y + height) + 1;
                if (sx2 > sx1 && sy2 > sy1) {
                    context.enableScissor(sx1, sy1, sx2, sy2);
                    try {
                        Render2DHelper.drawGradientRoundedRectFloat(context, x, y, width, height, radius, fl, fl, fr, fr);
                        if (width > 8.0f) {
                            float edgeX = x + width * fillT - 1.5f;
                            int edgeA = Math.round(85.0f * (float) Math.sin(fillT * Math.PI) * alpha);
                            if (edgeA > 2) {
                                Render2DHelper.drawRect(context, edgeX, y + 1.0f, 1.5f, Math.max(1.0f, height - 2.0f),
                                        ColorUtils.withAlpha(0xFFFFFFFF, edgeA));
                            }
                        }
                    } finally {
                        context.disableScissor();
                    }
                }
            }
        } else if (fx == HoverFx.CENTER_FILL && fillT > 0.005f) {
            if (fillT >= 0.995f) {
                Render2DHelper.drawGradientRoundedRectFloat(context, x, y, width, height, radius, fl, fl, fr, fr);
            } else {
                float cx = x + width * 0.5f;
                float half = width * 0.5f * fillT;
                int sx1 = Math.round(cx - half);
                int sy1 = Mth.floor(y) - 1;
                int sx2 = Math.round(cx + half);
                int sy2 = Mth.ceil(y + height) + 1;
                if (sx2 > sx1 && sy2 > sy1) {
                    context.enableScissor(sx1, sy1, sx2, sy2);
                    try {
                        Render2DHelper.drawGradientRoundedRectFloat(context, x, y, width, height, radius, fl, fl, fr, fr);
                    } finally {
                        context.disableScissor();
                    }
                }
            }
        } else if (fx == HoverFx.LIQUID_SHEEN && sheen > 0.002f && width > 14.0f) {
            drawSheen(context, x, y, width, height, sheen, alpha * (0.45f + 0.55f * hv));
        }

        if (!systemStyle && width > radius * 2.0f + 4.0f) {
            int bevel = ColorUtils.withAlphaFactor(pal.bevelColor(), Mth.lerp(hv, 0.55f, 1.0f) * alpha);
            Render2DHelper.drawRect(context, x + radius + 1.0f, y + 0.9f, width - radius * 2.0f - 2.0f, 0.8f, bevel);
        }

        int borderIdle = highlighted ? ColorUtils.interpolateColor(pal.borderIdle(), pal.borderHover(), 0.72f) : pal.borderIdle();
        int border = ColorUtils.withAlphaFactor(ColorUtils.interpolateColor(borderIdle, pal.borderHover(), hv), alpha);
        float stroke = systemStyle ? 0.9f : (0.60f + 0.25f * hv);
        Render2DHelper.drawRoundedOutlineFloat(context, x, y, width, height, radius, stroke, border);
    }

    public static int resolveVanillaButtonTextColor(Object key, boolean active, boolean hoveredOrFocused, float alpha) {
        AnimState st = WIDGET_STATES.get(key);
        float fillT = (active && st != null) ? Mth.clamp(st.lastFillT, 0.0f, 1.0f) : 0.0f;
        ButtonPalette pal = getCurrentButtonPalette(active, 0);
        return resolveTextColor(pal, getActiveHoverFx(), fillT, alpha);
    }

    public static int resolveGlassButtonTextColor(Object key, boolean interactive, boolean highlighted, int tintAccent, float alpha) {
        AnimState st = WIDGET_STATES.get(key);
        float fillT = (interactive && st != null) ? Mth.clamp(st.lastFillT, 0.0f, 1.0f) : 0.0f;
        ButtonPalette pal = getCurrentButtonPalette(interactive, tintAccent);
        return resolveTextColor(pal, getActiveHoverFx(), fillT, alpha);
    }

    /**
     * Draws centered/scrolling label for vanilla {@code AbstractButton} widgets with dynamic WCAG contrast.
     */
    public static void drawVanillaButtonLabel(
            GuiGraphicsExtractor context,
            Object key,
            Component message,
            int x, int y, int width, int height,
            int margin,
            boolean active, boolean hoveredOrFocused, float alpha
    ) {
        if (context == null || message == null || width <= margin * 2 || height <= 0 || alpha <= 0.01f) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.font == null) return;
        Font font = mc.font;

        int color = resolveVanillaButtonTextColor(key, active, hoveredOrFocused, alpha);
        if (((color >>> 24) & 0xFF) <= 2) return;
        boolean shadow = shouldDrawTextShadow() && relativeLuminance(color) >= 0.35f;

        int minX = x + margin;
        int maxX = x + width - margin;
        int availW = maxX - minX;
        if (tryDrawVanillaLabelCustom(context, message, minX, maxX, y, height, availW, color, shadow)) {
            return;
        }
        int textW = font.width(message);
        int textY = y + (height - 9) / 2 + 1;

        if (textW > availW) {
            int over = textW - availW;
            double sec = Util.getMillis() / 1000.0;
            double period = Math.max(over * 0.5, 3.0);
            double wave = Math.sin((Math.PI / 2.0) * Math.cos((Math.PI * 2.0) * sec / period)) / 2.0 + 0.5;
            int offsetX = (int) Math.round(Mth.lerp(wave, 0.0, over));
            context.enableScissor(minX, y, maxX, y + height);
            try {
                context.text(font, message, minX - offsetX, textY, color, shadow);
            } finally {
                context.disableScissor();
            }
        } else {
            int textX = (minX + maxX - textW) / 2;
            context.text(font, message, textX, textY, color, shadow);
        }
    }

    private static boolean tryDrawVanillaLabelCustom(
            GuiGraphicsExtractor context,
            Component message,
            int minX, int maxX, int y, int height, int availW,
            int color, boolean shadow
    ) {
        if (!dev.opticumeclient.client.render.font.FontPreferences.isApplyToVanillaUi()
                || dev.opticumeclient.client.render.font.FontPreferences.isVanilla()
                || !message.getSiblings().isEmpty()) {
            return false;
        }
        String rawMsg = message.getString();
        if (rawMsg == null || rawMsg.isEmpty()) return false;
        float customW = OpticumeFonts.getDirectWidth(OpticumeFonts.KEY_MENU_INTER, rawMsg, 8.0f);
        if (customW <= 0.0f) return false;
        float textYCustom = y + (height - 8.0f) * 0.5f;
        if (customW > availW) {
            float over = customW - availW;
            double sec = Util.getMillis() / 1000.0;
            double period = Math.max(over * 0.5, 3.0);
            double wave = Math.sin((Math.PI / 2.0) * Math.cos((Math.PI * 2.0) * sec / period)) / 2.0 + 0.5;
            float offsetX = (float) Mth.lerp(wave, 0.0, over);
            context.enableScissor(minX, y, maxX, y + height);
            try {
                drawUiText(context, rawMsg, minX - offsetX, textYCustom, 8.0f, color, shadow);
            } finally {
                context.disableScissor();
            }
        } else {
            drawUiText(context, rawMsg, (minX + maxX - customW) * 0.5f, textYCustom, 8.0f, color, shadow);
        }
        return true;
    }

    /**
     * Renders themed slider track, progress fill, and handle for vanilla {@code AbstractSliderButton}.
     */
    public static void renderVanillaSlider(
            GuiGraphicsExtractor context,
            Object key,
            int x, int y, int width, int height,
            double value, boolean active, boolean hoveredOrFocused, float alpha
    ) {
        if (width <= 0 || height <= 0 || alpha <= 0.01f) return;

        AnimState st = WIDGET_STATES.computeIfAbsent(key, k -> new AnimState());
        float dt = computeDt(st);
        boolean hovered = active && hoveredOrFocused;
        float hv = Mth.clamp(st.hoverSpring.update(hovered ? 1.0f : 0.0f, dt), 0.0f, 1.0f);

        boolean systemStyle = !SystemTheme.isOpticumeStyle();
        boolean dark = resolveEffectiveDarkMode();
        float radius = systemStyle ? Math.min(6.0f, Math.min(width, height) * 0.30f)
                : Math.min(8.0f, Math.min(width, height) * 0.36f);

        ButtonPalette pal = getCurrentButtonPalette(active, 0);
        int[] pair = SCRATCH.get().gradPair;
        ThemeManager.getInstance().getGradientPair(ThemeShimmerScope.VANILLA_UI, 0, 30, pair);
        int accent1 = systemStyle ? (dark ? 0xFFFAFAFA : 0xFF171717) : pair[0];
        int accent2 = systemStyle ? (dark ? 0xFFD4D4D8 : 0xFF52525B) : pair[1];

        Render2DHelper.drawRoundedRectFloat(context, x, y, width, height, radius,
                ColorUtils.withAlphaFactor(pal.trackBg(), alpha));

        float clampedVal = (float) Math.max(0.0, Math.min(1.0, value));
        if (clampedVal > 0.005f) {
            float fillW = Math.max(radius * 1.2f, width * clampedVal);
            int fillAlpha = active ? (dark ? 88 : 72) : 34;
            int fillLeft = ColorUtils.withAlpha(accent1, Math.round(fillAlpha * alpha));
            int fillRight = ColorUtils.withAlpha(accent2, Math.round((fillAlpha + 16) * alpha));
            Render2DHelper.drawGradientRoundedRectFloat(context, x, y, Math.min(width, fillW), height, radius,
                    fillLeft, fillLeft, fillRight, fillRight);
        }

        float handleW = 6.0f + hv * 1.2f;
        float handleX = x + clampedVal * Math.max(1.0f, width - handleW);
        float handleH = Math.max(4.0f, height - 4.0f);
        int handleColor = ColorUtils.withAlphaFactor(pal.handleFill(), (0.85f + 0.15f * hv) * alpha);
        Render2DHelper.drawRoundedRectFloat(context, handleX, y + 2.0f, handleW, handleH, 3.0f, handleColor);
        Render2DHelper.drawRoundedOutlineFloat(context, handleX, y + 2.0f, handleW, handleH, 3.0f, 0.75f,
                ColorUtils.withAlphaFactor(pal.handleBorder(), alpha));

        int outline = ColorUtils.withAlphaFactor(ColorUtils.interpolateColor(pal.trackBorder(), pal.borderHover(), hv), alpha);
        Render2DHelper.drawRoundedOutlineFloat(context, x, y, width, height, radius, 0.85f, outline);
    }

    public static void drawVanillaSliderLabel(
            GuiGraphicsExtractor context,
            Component message,
            int x, int y, int width, int height,
            int margin,
            boolean active, float alpha
    ) {
        if (context == null || message == null || width <= margin * 2 || height <= 0 || alpha <= 0.01f) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.font == null) return;
        Font font = mc.font;

        ButtonPalette pal = getCurrentButtonPalette(active, 0);
        int color = ColorUtils.withAlphaFactor(pal.textIdle(), alpha);
        if (((color >>> 24) & 0xFF) <= 2) return;
        boolean shadow = pal.textShadow();

        int minX = x + margin;
        int maxX = x + width - margin;
        int availW = maxX - minX;
        if (tryDrawVanillaLabelCustom(context, message, minX, maxX, y, height, availW, color, shadow)) {
            return;
        }
        int textW = font.width(message);
        int textY = y + (height - 9) / 2 + 1;

        if (textW > availW) {
            int over = textW - availW;
            double sec = Util.getMillis() / 1000.0;
            double period = Math.max(over * 0.5, 3.0);
            double wave = Math.sin((Math.PI / 2.0) * Math.cos((Math.PI * 2.0) * sec / period)) / 2.0 + 0.5;
            int offsetX = (int) Math.round(Mth.lerp(wave, 0.0, over));
            context.enableScissor(minX, y, maxX, y + height);
            try {
                context.text(font, message, minX - offsetX, textY, color, shadow);
            } finally {
                context.disableScissor();
            }
        } else {
            int textX = (minX + maxX - textW) / 2;
            context.text(font, message, textX, textY, color, shadow);
        }
    }

    /**
     * Renders themed Dark/Light surface and focus outline for vanilla {@code EditBox}.
     */
    public static void renderVanillaEditBox(
            GuiGraphicsExtractor context,
            Object key,
            int x, int y, int width, int height,
            boolean active, boolean focused, boolean hovered, float alpha
    ) {
        if (width <= 0 || height <= 0 || alpha <= 0.01f) return;
        AnimState st = WIDGET_STATES.computeIfAbsent(key, k -> new AnimState());
        float dt = computeDt(st);
        float focusT = Mth.clamp(st.fillSpring.update(focused ? 1.0f : 0.0f, dt), 0.0f, 1.0f);
        float hoverT = Mth.clamp(st.hoverSpring.update((hovered && active) ? 1.0f : 0.0f, dt), 0.0f, 1.0f);

        boolean systemStyle = !SystemTheme.isOpticumeStyle();
        boolean dark = resolveEffectiveDarkMode();
        float radius = systemStyle ? Math.min(5.0f, Math.min(width, height) * 0.25f)
                : Math.min(7.0f, Math.min(width, height) * 0.30f);

        ButtonPalette pal = getCurrentButtonPalette(active, 0);
        int bg = dark
                ? (systemStyle ? 0xEB121214 : 0xCC0C101B)
                : (systemStyle ? 0xFAFFFFFF : 0xEBF5F8FD);
        if (focused) {
            bg = dark
                    ? ColorUtils.interpolateColor(bg, 0xFF161C2C, 0.45f)
                    : ColorUtils.interpolateColor(bg, 0xFFFFFFFF, 0.5f);
        }
        Render2DHelper.drawRoundedRectFloat(context, x, y, width, height, radius,
                ColorUtils.withAlphaFactor(bg, alpha));

        int borderCol = ColorUtils.interpolateColor(pal.borderIdle(), pal.borderHover(), Math.max(focusT, hoverT * 0.6f));
        Render2DHelper.drawRoundedOutlineFloat(context, x, y, width, height, radius, 0.75f + 0.35f * focusT,
                ColorUtils.withAlphaFactor(borderCol, alpha));
    }

    /**
     * Renders the signature Liquid Glass button matching {@link OpticumeMainMenuScreen}
     * with Global UI Dark/Light palette and {@link HoverFx} fill animation.
     */
    public static void renderGlassButton(
            GuiGraphicsExtractor context,
            Object key,
            float x, float y, float width, float height,
            boolean interactive, boolean highlighted, boolean hoveredOrFocused,
            int tintAccent, float alpha
    ) {
        if (width <= 0.0f || height <= 0.0f || alpha <= 0.01f) return;

        AnimState st = WIDGET_STATES.computeIfAbsent(key, k -> new AnimState());
        float dt = computeDt(st);
        boolean hovered = interactive && hoveredOrFocused;
        if (hovered && !st.wasHovered) {
            st.sheen = 0.001f;
        }
        st.wasHovered = hovered;
        float hv = Mth.clamp(st.hoverSpring.update(hovered ? 1.0f : 0.0f, dt), 0.0f, 1.0f);
        float fillT = Mth.clamp(st.fillSpring.update(hovered ? 1.0f : 0.0f, dt), 0.0f, 1.0f);
        st.pressSpring.update(0.0f, dt);
        st.lastFillT = fillT;

        if (st.sheen > 0.0f) {
            st.sheen += dt / 0.55f;
            if (st.sheen >= 1.0f) st.sheen = 0.0f;
        }

        float radius = Math.min(8.0f, Math.min(width, height) * 0.36f);
        ButtonPalette pal = getCurrentButtonPalette(interactive, tintAccent);
        HoverFx fx = getActiveHoverFx();
        boolean dark = resolveEffectiveDarkMode();

        Render2DHelper.drawBlurredRoundedRect(context, x, y, width, height, radius,
                dark ? 0x100B0F1A : 0x88F4F7FC, alpha);
        renderButtonSurfaceWithFx(context, x, y, width, height, radius, pal, fx, hv, fillT, st.sheen, highlighted, alpha);
    }

    public static float getUiTextWidth(String text, float pxSize) {
        if (text == null || text.isEmpty()) return 0.0f;
        float w = OpticumeFonts.getDirectWidth(OpticumeFonts.KEY_MENU_INTER, text, pxSize);
        if (w > 0.0f) return w;
        return Render2DHelper.getTextWidth(text, pxSize / OpticumeFonts.BASE_EM_PX);
    }

    public static void drawUiText(GuiGraphicsExtractor context, String text, float x, float y, float pxSize, int color, boolean shadow) {
        if (text == null || text.isEmpty()) return;
        if (shadow) {
            int a = (color >>> 24) & 0xFF;
            int sh = ColorUtils.withAlpha(0xFF000000, Math.round(a * 0.42f));
            if (!OpticumeFonts.drawDirect(context, OpticumeFonts.KEY_MENU_INTER, text, x + 0.7f, y + 0.7f, pxSize, sh)) {
                Render2DHelper.drawScaledText(context, text, x, y, color, pxSize / OpticumeFonts.BASE_EM_PX, true);
                return;
            }
        }
        if (!OpticumeFonts.drawDirect(context, OpticumeFonts.KEY_MENU_INTER, text, x, y, pxSize, color)) {
            Render2DHelper.drawScaledText(context, text, x, y, color, pxSize / OpticumeFonts.BASE_EM_PX, shadow);
        }
    }

    public static void drawUiCenteredText(GuiGraphicsExtractor context, String text, float centerX, float y, float pxSize, int color, boolean shadow) {
        float w = getUiTextWidth(text, pxSize);
        drawUiText(context, text, centerX - w * 0.5f, y, pxSize, color, shadow);
    }

    public static float getScriptTextWidth(String text, float pxSize) {
        if (text == null || text.isEmpty()) return 0.0f;
        float w = OpticumeFonts.getDirectWidth(OpticumeFonts.KEY_ETERNAL_HEAVEN, text, pxSize);
        if (w > 0.0f) return w;
        return getUiTextWidth(text, pxSize * 0.55f);
    }

    public static void drawScriptTitle(
            GuiGraphicsExtractor context,
            String text,
            float x,
            float y,
            float pxSize,
            float alpha,
            float elapsedSec,
            boolean shadow
    ) {
        drawScriptTitle(context, text, x, y, pxSize, 0xFFF7F7FC, alpha, elapsedSec, shadow);
    }

    /**
     * Renders handwritten EternalHeaven script text with an explicit base RGB color
     * so Light/Dark panels remain high-contrast.
     */
    public static void drawScriptTitle(
            GuiGraphicsExtractor context,
            String text,
            float x,
            float y,
            float pxSize,
            int baseColor,
            float alpha,
            float elapsedSec,
            boolean shadow
    ) {
        if (context == null || text == null || text.isEmpty() || alpha <= 0.01f) return;

        var scriptFace = OpticumeFonts.resolveDirectFace(OpticumeFonts.KEY_ETERNAL_HEAVEN);
        boolean canScript = scriptFace != null;
        if (!canScript) {
            drawUiText(context, text, x, y + pxSize * 0.25f, pxSize * 0.55f,
                    ColorUtils.withAlpha(baseColor, Math.round(255.0f * alpha)), shadow);
            return;
        }

        float floatY = (elapsedSec > 0.35f)
                ? (float) Math.sin(elapsedSec * 1.15f) * 0.65f * Math.min(1.0f, (elapsedSec - 0.35f) / 0.6f)
                : 0.0f;
        float baseY = y + floatY;
        Matrix3x2fStack pose = context.pose();
        float fallbackAdvanceOffset = 0.0f;

        for (int c = 0; c < text.length(); c++) {
            float p = Mth.clamp((elapsedSec - c * 0.032f) / 0.45f, 0.0f, 1.0f);
            String ch = text.substring(c, c + 1);
            boolean chSupported = scriptFace.supportsText(ch);
            float chW = chSupported
                    ? OpticumeFonts.getDirectWidth(OpticumeFonts.KEY_ETERNAL_HEAVEN, ch, pxSize)
                    : getUiTextWidth(ch, pxSize * 0.55f);
            float prefixW = OpticumeFonts.getDirectWidth(OpticumeFonts.KEY_ETERNAL_HEAVEN, text.substring(0, c + 1), pxSize);
            float chX = x + (chSupported ? Math.max(0.0f, prefixW - chW) + fallbackAdvanceOffset : prefixW + fallbackAdvanceOffset);
            if (!chSupported) {
                fallbackAdvanceOffset += chW;
            }
            if (p <= 0.0f) continue;

            float inv = 1.0f - p;
            float easeCubic = 1.0f - inv * inv * inv;
            float back = 1.0f + 2.4f * (float) Math.pow(p - 1.0f, 3.0) + 1.4f * (float) Math.pow(p - 1.0f, 2.0);
            float rise = (1.0f - back) * 7.5f;
            float sc = 0.72f + 0.28f * back;
            int a = Math.round(255.0f * Mth.clamp(easeCubic * 1.4f, 0.0f, 1.0f) * alpha);
            if (a <= 2) continue;

            float pivotX = chX + chW * 0.5f;
            float pivotY = baseY + pxSize * 0.55f;

            pose.pushMatrix();
            try {
                pose.translate(pivotX, pivotY + rise);
                pose.scale(sc, sc);
                pose.translate(-pivotX, -pivotY);
                if (chSupported) {
                    if (shadow) {
                        int softHalo = ColorUtils.withAlpha(0xFF060810, Math.round(a * 0.36f));
                        int dropSh = ColorUtils.withAlpha(0xFF060810, Math.round(a * 0.58f));
                        OpticumeFonts.drawDirect(context, OpticumeFonts.KEY_ETERNAL_HEAVEN, ch, chX - 0.55f, baseY + 0.9f, pxSize, softHalo);
                        OpticumeFonts.drawDirect(context, OpticumeFonts.KEY_ETERNAL_HEAVEN, ch, chX + 1.25f, baseY + 1.45f, pxSize, dropSh);
                    }
                    OpticumeFonts.drawDirect(context, OpticumeFonts.KEY_ETERNAL_HEAVEN, ch, chX, baseY, pxSize, ColorUtils.withAlpha(baseColor, a));
                } else {
                    drawUiText(context, ch, chX, baseY + pxSize * 0.25f, pxSize * 0.55f, ColorUtils.withAlpha(baseColor, a), shadow);
                }
            } finally {
                pose.popMatrix();
            }
        }
    }

    /**
     * Sweeps a soft vertical specular highlight band horizontally across a button surface.
     */
    public static void drawSheen(GuiGraphicsExtractor context, float x, float y, float width, float height, float sheenProgress, float alpha) {
        if (sheenProgress <= 0.002f || sheenProgress >= 1.0f || alpha <= 0.01f) return;
        float t = Mth.clamp(sheenProgress, 0.0f, 1.0f);
        float bandW = Math.min(width * 0.45f, Math.max(24.0f, width * 0.34f));
        float center = (x - bandW * 0.45f) + (width + bandW * 0.9f) * t;
        float env = (float) Math.sin(t * Math.PI);
        int peakAlpha = Math.round(38.0f * env * alpha);
        if (peakAlpha <= 1) return;

        int ix1 = Math.round(x + 2.0f);
        int ix2 = Math.round(x + width - 2.0f);
        int iy1 = Math.round(y + 1.0f);
        int iy2 = Math.round(y + height - 1.0f);
        if (ix2 <= ix1 || iy2 <= iy1) return;

        context.enableScissor(ix1, iy1, ix2, iy2);
        try {
            int stripes = 5;
            float half = bandW * 0.5f;
            for (int i = -stripes; i <= stripes; i++) {
                float sx1 = center + (i / (float) (stripes + 1)) * half;
                float sx2 = center + ((i + 1) / (float) (stripes + 1)) * half;
                float factor = 1.0f - Math.abs(i + 0.5f) / (stripes + 1.0f);
                int a = Math.round(peakAlpha * factor * factor);
                if (a > 1) {
                    Render2DHelper.drawRect(context, sx1, iy1, Math.max(1.0f, sx2 - sx1), iy2 - iy1, ColorUtils.withAlpha(0xFFFFFFFF, a));
                }
            }
        } finally {
            context.disableScissor();
        }
    }

    public static String trimUiText(String text, float maxWidth, float pxSize) {
        if (text == null || text.isEmpty() || maxWidth <= 0.0f) return "";
        if (getUiTextWidth(text, pxSize) <= maxWidth) return text;
        String dots = "..";
        float dotsW = getUiTextWidth(dots, pxSize);
        if (dotsW >= maxWidth) return "";
        int end = text.length();
        while (end > 0 && getUiTextWidth(text.substring(0, end), pxSize) + dotsW > maxWidth) {
            end--;
        }
        return text.substring(0, end) + dots;
    }

    public static String tailScrollUiText(String text, float maxWidth, float pxSize) {
        if (text == null || text.isEmpty() || maxWidth <= 0.0f) return "";
        if (getUiTextWidth(text, pxSize) <= maxWidth) return text;
        int start = 0;
        while (start < text.length() && getUiTextWidth(text.substring(start), pxSize) > maxWidth) {
            start++;
        }
        return text.substring(start);
    }

    public static void drawGlassScrollThumb(GuiGraphicsExtractor context, float x, float y, float trackH,
                                            float scroll, float maxScroll, float alpha) {
        if (maxScroll <= 1.0f || trackH <= 12.0f || alpha <= 0.01f) return;
        float ratio = trackH / (trackH + maxScroll);
        float thumbH = Math.max(16.0f, (trackH - 4.0f) * ratio);
        float thumbY = y + 2.0f + Mth.clamp(scroll / maxScroll, 0.0f, 1.0f) * (trackH - 4.0f - thumbH);
        boolean dark = resolveEffectiveDarkMode();
        int thumbCol = dark ? 0xFFFFFFFF : 0xFF0F172A;
        Render2DHelper.drawRoundedRectFloat(context, x, thumbY, 2.5f, thumbH, 1.25f,
                ColorUtils.withAlpha(thumbCol, Math.round((dark ? 85.0f : 72.0f) * alpha)));
    }

    private static void ensureFillContrastPair(int p1, int p2, boolean dark, int[] out2) {
        int c1 = p1;
        int c2 = p2;
        for (int i = 0; i < 6; i++) {
            int mid = lerpOpaque(c1, c2, 0.5f);
            int txt = bestContrastText(mid);
            if (SystemTheme.wcagContrast(txt, mid) >= 4.5f) {
                break;
            }
            float luma = relativeLuminance(mid);
            if (luma <= 0.18f || (dark && luma < 0.22f)) {
                c1 = lerpOpaque(c1, 0xFF0A0D16, 0.24f);
                c2 = lerpOpaque(c2, 0xFF0A0D16, 0.24f);
            } else {
                c1 = lerpOpaque(c1, 0xFFFFFFFF, 0.24f);
                c2 = lerpOpaque(c2, 0xFFFFFFFF, 0.24f);
            }
        }
        out2[0] = c1;
        out2[1] = c2;
    }

    private static int bestContrastText(int bgOpaque) {
        float cLight = SystemTheme.wcagContrast(0xFFFAFAFA, bgOpaque);
        float cDark = SystemTheme.wcagContrast(0xFF0A0A0A, bgOpaque);
        if (cLight >= cDark) {
            return cLight >= 4.5f ? 0xFFFAFAFA : 0xFFFFFFFF;
        }
        return cDark >= 4.5f ? 0xFF0A0A0A : 0xFF000000;
    }

    private static int forceOpaque(int argb) {
        return (argb & 0x00FFFFFF) | 0xFF000000;
    }

    private static int lerpOpaque(int c1, int c2, float t) {
        return forceOpaque(ColorUtils.interpolateColor(forceOpaque(c1), forceOpaque(c2), t));
    }

    private static float srgbToLinear(int channel) {
        double c = channel / 255.0;
        return (float) (c <= 0.03928 ? c / 12.92 : Math.pow((c + 0.055) / 1.055, 2.4));
    }

    private static float relativeLuminance(int argb) {
        float r = srgbToLinear((argb >>> 16) & 0xFF);
        float g = srgbToLinear((argb >>> 8) & 0xFF);
        float b = srgbToLinear(argb & 0xFF);
        return 0.2126f * r + 0.7152f * g + 0.0722f * b;
    }
}
