package dev.opticumeclient.client.gui;

import dev.opticumeclient.client.render.Theme;
import dev.opticumeclient.client.render.ThemeManager;
import dev.opticumeclient.client.ui.menu.MenuConfigStore;

/**
 * ClickGUI palette, style ({@link ClickGuiStyle}) and Liquid Glass parameter manager
 * with frame-level palette caching and pure-Java {@link #computePalette} for unit testing.
 */
public final class SystemTheme {
    private static final String CONFIG_KEY_DARK = "clickGuiDark";
    private static final String CONFIG_KEY_STYLE = "clickGuiStyle";
    private static final String CONFIG_KEY_GLASS_INTENSITY = "glassIntensity";
    private static final String CONFIG_KEY_GLASS_REFRACTION = "glassRefraction";
    private static final String CONFIG_KEY_GLASS_FRESNEL = "glassFresnel";
    private static final String CONFIG_KEY_GLASS_BLUR = "glassBlur";

    public static final float DEFAULT_GLASS_INTENSITY = 1.0f;
    public static final float DEFAULT_GLASS_REFRACTION = 0.012f;
    private static final float DEFAULT_GLASS_FRESNEL = 0.28f;
    public static final float DEFAULT_GLASS_BLUR = 1.0f;

    // System Dark Palette (Shadcn / Zinc)
    private static final int D_BG = 0xFF0A0A0A;
    private static final int D_SURFACE = 0xFF171717;
    private static final int D_ELEVATED = 0xFF262626;
    private static final int D_BORDER = 0xFF404040;
    private static final int D_MUTED = 0xFFA1A1A1;
    private static final int D_PRIMARY = 0xFFFAFAFA;
    private static final int D_FG = 0xFFFAFAFA;

    // System Light Palette (Shadcn / Zinc)
    private static final int L_BG = 0xFFFFFFFF;
    private static final int L_SURFACE = 0xFFFAFAFA;
    private static final int L_ELEVATED = 0xFFF5F5F5;
    private static final int L_BORDER = 0xFFE5E5E5;
    private static final int L_MUTED = 0xFF737373;
    private static final int L_PRIMARY = 0xFF171717;
    private static final int L_FG = 0xFF0A0A0A;

    public static final int SUCCESS = 0xFF22C55E;
    public static final int WARNING = 0xFFF59E0B;
    public static final int DANGER = 0xFFEF4444;
    public static final int FAVORITE_GOLD = 0xFFFACC15;

    public record PaletteSnapshot(
            int bg,
            int surface,
            int elevated,
            int border,
            int mutedFg,
            int primary,
            int foreground,
            int onPrimary
    ) {
    }

    private static boolean initialized = false;
    private static boolean darkMode = true;
    private static float darkMix = 1.0f;
    private static ClickGuiStyle style = ClickGuiStyle.OPTICUME;

    private static float glassIntensity = DEFAULT_GLASS_INTENSITY;
    private static float glassRefraction = DEFAULT_GLASS_REFRACTION;
    private static float glassFresnel = DEFAULT_GLASS_FRESNEL;
    private static float glassBlur = DEFAULT_GLASS_BLUR;

    // Cached frame palette (zero-alloc getters)
    private static int cachedBg = D_BG;
    private static int cachedSurface = D_SURFACE;
    private static int cachedElevated = D_ELEVATED;
    private static int cachedBorder = D_BORDER;
    private static int cachedMuted = D_MUTED;
    private static int cachedPrimary = D_PRIMARY;
    private static int cachedFg = D_FG;
    private static int cachedOnPrimary = L_FG;

    // Cache fingerprint
    private static boolean cacheValid = false;
    private static int lastDarkMixBits = 0;
    private static ClickGuiStyle lastStyle = null;
    private static Theme lastThemeRef = null;
    private static int lastThemeRevision = -1;
    private static Theme.ThemeTone lastThemeTone = null;
    private static int lastThemePrim = 0;
    private static int lastThemeSec = 0;
    private static int lastThemeBg = 0;
    private static int lastThemeCard = 0;
    private static int lastThemeText = 0;
    private static int lastThemeMuted = 0;

    private SystemTheme() {
    }

    public static void ensureLoaded() {
        if (initialized) return;
        initialized = true;
        darkMode = MenuConfigStore.getBoolean(CONFIG_KEY_DARK, true);
        darkMix = darkMode ? 1.0f : 0.0f;
        style = ClickGuiStyle.fromName(MenuConfigStore.getString(CONFIG_KEY_STYLE, ClickGuiStyle.OPTICUME.name()));
        glassIntensity = clampGlassIntensity(MenuConfigStore.getFloat(CONFIG_KEY_GLASS_INTENSITY, DEFAULT_GLASS_INTENSITY));
        glassRefraction = clampGlassRefraction(MenuConfigStore.getFloat(CONFIG_KEY_GLASS_REFRACTION, DEFAULT_GLASS_REFRACTION));
        glassFresnel = clampGlassFresnel(MenuConfigStore.getFloat(CONFIG_KEY_GLASS_FRESNEL, DEFAULT_GLASS_FRESNEL));
        glassBlur = clampGlassBlur(MenuConfigStore.getFloat(CONFIG_KEY_GLASS_BLUR, DEFAULT_GLASS_BLUR));
        refreshPaletteCache();
    }

    public static void resetForTests() {
        initialized = false;
        darkMode = true;
        darkMix = 1.0f;
        style = ClickGuiStyle.OPTICUME;
        glassIntensity = DEFAULT_GLASS_INTENSITY;
        glassRefraction = DEFAULT_GLASS_REFRACTION;
        glassFresnel = DEFAULT_GLASS_FRESNEL;
        glassBlur = DEFAULT_GLASS_BLUR;
        cacheValid = false;
        lastStyle = null;
        lastThemeRef = null;
        lastThemeTone = null;
        lastThemeRevision = -1;
        cachedBg = D_BG;
        cachedSurface = D_SURFACE;
        cachedElevated = D_ELEVATED;
        cachedBorder = D_BORDER;
        cachedMuted = D_MUTED;
        cachedPrimary = D_PRIMARY;
        cachedFg = D_FG;
        cachedOnPrimary = L_FG;
    }

    public static boolean isDark() {
        ensureLoaded();
        return darkMode;
    }

    public static void toggleDark() {
        setDark(!isDark());
    }

    public static void setDark(boolean dark) {
        ensureLoaded();
        darkMode = dark;
        MenuConfigStore.save(obj -> obj.addProperty(CONFIG_KEY_DARK, darkMode));
        ThemeManager.getInstance().onDarkModeChanged(darkMode);
        refreshPaletteCache();
    }

    public static ClickGuiStyle style() {
        ensureLoaded();
        return style;
    }

    public static boolean isOpticumeStyle() {
        return style() == ClickGuiStyle.OPTICUME;
    }

    public static void setStyle(ClickGuiStyle newStyle) {
        ensureLoaded();
        ClickGuiStyle resolved = newStyle != null ? newStyle : ClickGuiStyle.OPTICUME;
        if (style != resolved) {
            style = resolved;
            MenuConfigStore.save(obj -> obj.addProperty(CONFIG_KEY_STYLE, style.name()));
            refreshPaletteCache();
        }
    }

    public static ClickGuiStyle toggleStyle() {
        ensureLoaded();
        ClickGuiStyle next = style.next();
        setStyle(next);
        return next;
    }

    public static float getGlassIntensity() {
        ensureLoaded();
        return glassIntensity;
    }

    public static void setGlassIntensity(float value) {
        setGlassIntensity(value, true);
    }

    public static void setGlassIntensity(float value, boolean persist) {
        ensureLoaded();
        glassIntensity = clampGlassIntensity(value);
        if (persist) {
            MenuConfigStore.save(obj -> obj.addProperty(CONFIG_KEY_GLASS_INTENSITY, glassIntensity));
        }
    }

    public static float getGlassRefraction() {
        ensureLoaded();
        return glassRefraction;
    }

    public static void setGlassRefraction(float value) {
        setGlassRefraction(value, true);
    }

    public static void setGlassRefraction(float value, boolean persist) {
        ensureLoaded();
        glassRefraction = clampGlassRefraction(value);
        if (persist) {
            MenuConfigStore.save(obj -> obj.addProperty(CONFIG_KEY_GLASS_REFRACTION, glassRefraction));
        }
    }

    public static float getGlassFresnel() {
        ensureLoaded();
        return glassFresnel;
    }

    public static void setGlassFresnel(float value) {
        setGlassFresnel(value, true);
    }

    public static void setGlassFresnel(float value, boolean persist) {
        ensureLoaded();
        glassFresnel = clampGlassFresnel(value);
        if (persist) {
            MenuConfigStore.save(obj -> obj.addProperty(CONFIG_KEY_GLASS_FRESNEL, glassFresnel));
        }
    }

    public static float getGlassBlur() {
        ensureLoaded();
        return glassBlur;
    }

    public static void setGlassBlur(float value) {
        setGlassBlur(value, true);
    }

    public static void setGlassBlur(float value, boolean persist) {
        ensureLoaded();
        glassBlur = clampGlassBlur(value);
        if (persist) {
            MenuConfigStore.save(obj -> obj.addProperty(CONFIG_KEY_GLASS_BLUR, glassBlur));
        }
    }

    public static void saveGlassSettings() {
        ensureLoaded();
        MenuConfigStore.save(obj -> {
            obj.addProperty(CONFIG_KEY_GLASS_INTENSITY, glassIntensity);
            obj.addProperty(CONFIG_KEY_GLASS_REFRACTION, glassRefraction);
            obj.addProperty(CONFIG_KEY_GLASS_FRESNEL, glassFresnel);
            obj.addProperty(CONFIG_KEY_GLASS_BLUR, glassBlur);
        });
    }

    public static void applyGlassPreset(float intensity, float refraction, float fresnel, float blur) {
        ensureLoaded();
        glassIntensity = clampGlassIntensity(intensity);
        glassRefraction = clampGlassRefraction(refraction);
        glassFresnel = clampGlassFresnel(fresnel);
        glassBlur = clampGlassBlur(blur);
        saveGlassSettings();
    }

    public static int getBlurPasses() {
        ensureLoaded();
        if (glassBlur <= 0.01f) return 0;
        return clampInt(Math.round(1.0f + glassBlur * 2.0f), 1, 4);
    }

    public static float getBlurOffset() {
        ensureLoaded();
        return 0.75f + glassBlur * 1.5f;
    }

    public static void update(float dt) {
        ensureLoaded();
        if (Float.isFinite(dt) && dt > 0.0f) {
            float clampedDt = Math.min(dt, 0.1f);
            float target = darkMode ? 1.0f : 0.0f;
            darkMix += (target - darkMix) * (1.0f - (float) Math.exp(-12.0f * clampedDt));
            if (Math.abs(target - darkMix) < 0.002f) {
                darkMix = target;
            }
        }
        refreshPaletteCache();
    }

    private static void ensurePaletteFresh() {
        ensureLoaded();
        if (style == ClickGuiStyle.SYSTEM) {
            if (cacheValid && style == lastStyle && Float.floatToIntBits(darkMix) == lastDarkMixBits) {
                return;
            }
            refreshPaletteCache();
            return;
        }
        Theme theme = ThemeManager.getInstance().getCurrentTheme();
        int rev = theme != null ? theme.getRevision() : 0;
        Theme.ThemeTone tone = theme != null ? theme.getTone() : Theme.ThemeTone.DARK;
        if (cacheValid && style == lastStyle && theme == lastThemeRef
                && tone == lastThemeTone
                && rev == lastThemeRevision && Float.floatToIntBits(darkMix) == lastDarkMixBits) {
            return;
        }
        refreshPaletteCache();
    }

    private static void refreshPaletteCache() {
        Theme theme = ThemeManager.getInstance().getCurrentTheme();
        int rev = theme != null ? theme.getRevision() : 0;
        Theme.ThemeTone tone = theme != null ? theme.getTone() : Theme.ThemeTone.DARK;
        boolean userModText = theme != null && theme.hasUserModifiedText();
        int tPrim = theme != null ? theme.getPrimaryColor() : 0xFF2DD4BF;
        int tSec = theme != null ? theme.getSecondaryColor() : 0xFF0EA5E9;
        int tBg = theme != null ? theme.getBackgroundColor() : 0xEC0B0C12;
        int tCard = theme != null ? theme.getCardColor() : 0xD8131520;
        int tText = theme != null ? theme.getTextColor() : 0xFFF4F6FF;
        int tMuted = theme != null ? theme.getMutedTextColor() : 0xFF8C92AC;

        int mixBits = Float.floatToIntBits(darkMix);
        if (cacheValid
                && mixBits == lastDarkMixBits
                && style == lastStyle
                && theme == lastThemeRef
                && tone == lastThemeTone
                && rev == lastThemeRevision
                && tPrim == lastThemePrim
                && tSec == lastThemeSec
                && tBg == lastThemeBg
                && tCard == lastThemeCard
                && tText == lastThemeText
                && tMuted == lastThemeMuted) {
            return;
        }

        PaletteSnapshot snap = computePalette(style, darkMix, tPrim, tSec, tBg, tCard, tText, tMuted, tone, userModText);
        cachedBg = snap.bg();
        cachedSurface = snap.surface();
        cachedElevated = snap.elevated();
        cachedBorder = snap.border();
        cachedMuted = snap.mutedFg();
        cachedPrimary = snap.primary();
        cachedFg = snap.foreground();
        cachedOnPrimary = snap.onPrimary();

        lastDarkMixBits = mixBits;
        lastStyle = style;
        lastThemeRef = theme;
        lastThemeTone = tone;
        lastThemeRevision = rev;
        lastThemePrim = tPrim;
        lastThemeSec = tSec;
        lastThemeBg = tBg;
        lastThemeCard = tCard;
        lastThemeText = tText;
        lastThemeMuted = tMuted;
        cacheValid = true;
    }

    /**
     * Pure-Java palette calculation without any Minecraft or OpenGL dependencies.
     */
    public static PaletteSnapshot computePalette(
            ClickGuiStyle clickGuiStyle,
            float mix,
            int themePrimary,
            int themeSecondary,
            int themeBg,
            int themeCard,
            int themeText,
            int themeMuted
    ) {
        return computePalette(clickGuiStyle, mix, themePrimary, themeSecondary, themeBg, themeCard, themeText, themeMuted,
                Theme.inferToneFromBackground(themeBg), false);
    }

    /**
     * Pure-Java palette calculation respecting native Light/Dark theme tone and user-edited text colors.
     */
    public static PaletteSnapshot computePalette(
            ClickGuiStyle clickGuiStyle,
            float mix,
            int themePrimary,
            int themeSecondary,
            int themeBg,
            int themeCard,
            int themeText,
            int themeMuted,
            Theme.ThemeTone tone,
            boolean userModifiedText
    ) {
        ClickGuiStyle resolvedStyle = clickGuiStyle != null ? clickGuiStyle : ClickGuiStyle.OPTICUME;
        float clampedMix = Float.isFinite(mix) ? clampFloat(mix, 0.0f, 1.0f) : 1.0f;
        Theme.ThemeTone resolvedTone = tone != null ? tone : Theme.inferToneFromBackground(themeBg);

        if (resolvedStyle == ClickGuiStyle.SYSTEM) {
            int bg = lerpArgb(L_BG, D_BG, clampedMix);
            int surface = lerpArgb(L_SURFACE, D_SURFACE, clampedMix);
            int elevated = lerpArgb(L_ELEVATED, D_ELEVATED, clampedMix);
            int border = lerpArgb(L_BORDER, D_BORDER, clampedMix);
            int muted = lerpArgb(L_MUTED, D_MUTED, clampedMix);
            int primary = lerpArgb(L_PRIMARY, D_PRIMARY, clampedMix);
            int fg = lerpArgb(L_FG, D_FG, clampedMix);
            int onPrimary = lerpArgb(D_FG, L_FG, clampedMix);
            return new PaletteSnapshot(bg, surface, elevated, border, muted, primary, fg, onPrimary);
        }

        int opPrim = forceOpaque(themePrimary);
        int opSec = forceOpaque(themeSecondary);
        int opBg = forceOpaque(themeBg);
        int opCard = forceOpaque(themeCard);
        int opText = forceOpaque(themeText);
        int opMuted = forceOpaque(themeMuted);

        // Opticume Dark Palette: deep obsidian-tinted glass driven by Theme colors.
        // Light theme viewed in Dark mode keeps obsidian surfaces and WCAG-safe text.
        int dOptBg;
        int dOptSurface;
        int dOptElevated;
        int dOptBorder;
        int dOptPrimary = opPrim;
        int dOptFg;
        int dOptMuted;
        if (resolvedTone == Theme.ThemeTone.DARK) {
            dOptBg = lerpArgb(0xFF0A0B10, opBg, 0.78f);
            dOptSurface = lerpArgb(0xFF10121A, opCard, 0.76f);
            dOptElevated = lightenArgb(dOptSurface, 0.09f);
            dOptBorder = lerpArgb(0xFF2D3140, opPrim, 0.24f);
            dOptFg = wcagContrast(opText, dOptBg) >= 4.5f ? opText : D_FG;
            dOptMuted = wcagContrast(opMuted, dOptSurface) >= 3.0f ? opMuted : D_MUTED;
        } else {
            dOptBg = lerpArgb(0xFF0A0B10, opPrim, 0.05f);
            dOptSurface = lerpArgb(0xFF10121A, opSec, 0.07f);
            dOptElevated = lightenArgb(dOptSurface, 0.09f);
            dOptBorder = lerpArgb(0xFF2D3140, opPrim, 0.24f);
            dOptFg = wcagContrast(opText, dOptBg) >= 4.5f ? opText : D_FG;
            dOptMuted = (userModifiedText && wcagContrast(opMuted, dOptSurface) >= 3.0f) ? opMuted : D_MUTED;
            if (wcagContrast(dOptPrimary, dOptSurface) < 3.0f) {
                dOptPrimary = ensureContrastOn(opPrim, dOptSurface, 4.5f);
            }
        }

        // Opticume Light Palette: native Light theme respects user/preset colors with WCAG >= 4.5 guard;
        // Dark theme viewed in Light mode preserves frosted daylight backdrop while respecting dark user text.
        int lOptBg;
        int lOptSurface;
        int lOptElevated;
        int lOptBorder;
        int lOptFg;
        int lOptMuted;
        if (resolvedTone == Theme.ThemeTone.LIGHT) {
            lOptBg = lerpArgb(0xFFF6F8FC, opBg, 0.86f);
            lOptSurface = lerpArgb(0xFFEDF1F8, opCard, 0.84f);
            lOptElevated = darkenArgb(lOptSurface, 0.05f);
            lOptBorder = lerpArgb(0xFFD0D7E5, opPrim, 0.24f);
            lOptFg = wcagContrast(opText, lOptBg) >= 4.5f ? opText : L_FG;
            lOptMuted = wcagContrast(opMuted, lOptSurface) >= 3.0f ? opMuted : 0xFF5E6576;
        } else {
            lOptBg = lerpArgb(0xFFF6F8FC, opPrim, 0.05f);
            lOptSurface = lerpArgb(0xFFEDF1F8, opSec, 0.07f);
            lOptElevated = lerpArgb(0xFFE3E8F2, opPrim, 0.10f);
            lOptBorder = lerpArgb(0xFFD0D7E5, opPrim, 0.22f);
            lOptFg = wcagContrast(opText, lOptBg) >= 4.5f ? opText : L_FG;
            lOptMuted = (userModifiedText && wcagContrast(opMuted, lOptSurface) >= 3.0f) ? opMuted : 0xFF5E6576;
        }
        int lOptPrimary = ensureContrastOn(opPrim, lOptSurface, 4.5f);

        int bg = lerpArgb(lOptBg, dOptBg, clampedMix);
        int surface = lerpArgb(lOptSurface, dOptSurface, clampedMix);
        int elevated = lerpArgb(lOptElevated, dOptElevated, clampedMix);
        int border = lerpArgb(lOptBorder, dOptBorder, clampedMix);
        int muted = lerpArgb(lOptMuted, dOptMuted, clampedMix);
        int primary = lerpArgb(lOptPrimary, dOptPrimary, clampedMix);
        int fg = lerpArgb(lOptFg, dOptFg, clampedMix);
        int onPrimary = relativeLuminance(primary) > 0.179f ? 0xFF0A0A0A : 0xFFFAFAFA;
        return new PaletteSnapshot(bg, surface, elevated, border, muted, primary, fg, onPrimary);
    }

    public static int bg() {
        ensurePaletteFresh();
        return cachedBg;
    }

    public static int surface() {
        ensurePaletteFresh();
        return cachedSurface;
    }

    public static int elevated() {
        ensurePaletteFresh();
        return cachedElevated;
    }

    public static int border() {
        ensurePaletteFresh();
        return cachedBorder;
    }

    public static int mutedFg() {
        ensurePaletteFresh();
        return cachedMuted;
    }

    public static int primary() {
        ensurePaletteFresh();
        return cachedPrimary;
    }

    public static int foreground() {
        ensurePaletteFresh();
        return cachedFg;
    }

    /** Text/knob color drawn on top of {@link #primary()} surface. */
    public static int onPrimary() {
        ensurePaletteFresh();
        return cachedOnPrimary;
    }

    /** Returns WCAG contrast ratio in [1.0, 21.0] between foreground and background colors. */
    public static float wcagContrast(int fgArgb, int bgArgb) {
        float l1 = relativeLuminance(fgArgb);
        float l2 = relativeLuminance(bgArgb);
        float hi = Math.max(l1, l2);
        float lo = Math.min(l1, l2);
        return (hi + 0.05f) / (lo + 0.05f);
    }

    /** Returns crisp dark or light foreground with guaranteed WCAG contrast against any fill color. */
    public static int contrastOn(int fillArgb) {
        return relativeLuminance(fillArgb) > 0.179f ? 0xFF0A0A0A : 0xFFFAFAFA;
    }

    /**
     * Adjusts {@code fgArgb} luminance (preserving alpha and hue as much as possible)
     * until its WCAG contrast ratio against {@code bgArgb} meets at least 4.5:1.
     */
    public static int ensureContrastOn(int fgArgb, int bgArgb) {
        return ensureContrastOn(fgArgb, bgArgb, 4.5f);
    }

    /**
     * Adjusts {@code fgArgb} luminance (preserving alpha) until its WCAG contrast ratio
     * against {@code bgArgb} meets {@code minRatio}.
     */
    public static int ensureContrastOn(int fgArgb, int bgArgb, float minRatio) {
        int alpha = fgArgb & 0xFF000000;
        int cur = forceOpaque(fgArgb);
        int bg = forceOpaque(bgArgb);
        if (wcagContrast(cur, bg) >= minRatio) {
            return fgArgb;
        }
        boolean lightBg = relativeLuminance(bg) > 0.40f;
        int target = lightBg ? 0xFF0A0A0A : 0xFFFAFAFA;
        for (int i = 0; i < 12 && wcagContrast(cur, bg) < minRatio; i++) {
            cur = lerpArgb(cur, target, 0.25f);
        }
        if (wcagContrast(cur, bg) < minRatio) {
            cur = target;
        }
        return alpha | (cur & 0x00FFFFFF);
    }

    /** Theme-aware subtle track color (light tint in Dark mode, dark tint in Light mode). */
    public static int subtleTrack(float alpha) {
        int base = isDark() ? 0xFFFFFFFF : 0xFF0A0A0A;
        return fade(base, alpha);
    }

    /** Theme-aware subtle container fill for nested controls (e.g. MultiBox, progress tracks). */
    public static int subtleContainer() {
        return subtleTrack(isDark() ? 0.06f : 0.08f);
    }

    /** Crisp 1px border around white slider knobs so they stay legible on Light surfaces. */
    public static int sliderKnobBorder() {
        return isDark() ? 0x6E0A0A0A : border();
    }

    public static int fade(int argb, float alpha) {
        int baseA = (argb >>> 24) & 0xFF;
        if (baseA == 0) baseA = 255;
        float safeAlpha = Float.isFinite(alpha) ? clampFloat(alpha, 0.0f, 1.0f) : 0.0f;
        int outA = clampInt(Math.round(baseA * safeAlpha), 0, 255);
        return (argb & 0x00FFFFFF) | (outA << 24);
    }

    private static float clampGlassIntensity(float v) {
        return Float.isFinite(v) ? clampFloat(v, 0.0f, 1.5f) : DEFAULT_GLASS_INTENSITY;
    }

    private static float clampGlassRefraction(float v) {
        return Float.isFinite(v) ? clampFloat(v, 0.0f, 0.04f) : DEFAULT_GLASS_REFRACTION;
    }

    private static float clampGlassFresnel(float v) {
        return Float.isFinite(v) ? clampFloat(v, 0.0f, 1.0f) : DEFAULT_GLASS_FRESNEL;
    }

    private static float clampGlassBlur(float v) {
        return Float.isFinite(v) ? clampFloat(v, 0.0f, 1.5f) : DEFAULT_GLASS_BLUR;
    }

    private static float clampFloat(float val, float min, float max) {
        return Math.max(min, Math.min(max, val));
    }

    private static int clampInt(int val, int min, int max) {
        return Math.max(min, Math.min(max, val));
    }

    private static int forceOpaque(int argb) {
        return (argb & 0x00FFFFFF) | 0xFF000000;
    }

    private static int lerpArgb(int c1, int c2, float factor) {
        float f = clampFloat(factor, 0.0f, 1.0f);
        int a1 = (c1 >>> 24) & 0xFF;
        int r1 = (c1 >>> 16) & 0xFF;
        int g1 = (c1 >>> 8) & 0xFF;
        int b1 = c1 & 0xFF;

        int a2 = (c2 >>> 24) & 0xFF;
        int r2 = (c2 >>> 16) & 0xFF;
        int g2 = (c2 >>> 8) & 0xFF;
        int b2 = c2 & 0xFF;

        int a = Math.round(a1 + (a2 - a1) * f);
        int r = Math.round(r1 + (r2 - r1) * f);
        int g = Math.round(g1 + (g2 - g1) * f);
        int b = Math.round(b1 + (b2 - b1) * f);
        return ((a & 0xFF) << 24) | ((r & 0xFF) << 16) | ((g & 0xFF) << 8) | (b & 0xFF);
    }

    private static int lightenArgb(int argb, float factor) {
        int a = (argb >>> 24) & 0xFF;
        int r = (argb >>> 16) & 0xFF;
        int g = (argb >>> 8) & 0xFF;
        int b = argb & 0xFF;
        int nr = clampInt(Math.round(r + (255 - r) * factor), 0, 255);
        int ng = clampInt(Math.round(g + (255 - g) * factor), 0, 255);
        int nb = clampInt(Math.round(b + (255 - b) * factor), 0, 255);
        return (a << 24) | (nr << 16) | (ng << 8) | nb;
    }

    private static int darkenArgb(int argb, float factor) {
        int a = (argb >>> 24) & 0xFF;
        int r = (argb >>> 16) & 0xFF;
        int g = (argb >>> 8) & 0xFF;
        int b = argb & 0xFF;
        float k = 1.0f - clampFloat(factor, 0.0f, 1.0f);
        int nr = clampInt(Math.round(r * k), 0, 255);
        int ng = clampInt(Math.round(g * k), 0, 255);
        int nb = clampInt(Math.round(b * k), 0, 255);
        return (a << 24) | (nr << 16) | (ng << 8) | nb;
    }

    private static int darkenForLightSurface(int argb, float maxLuma) {
        int cur = argb;
        for (int i = 0; i < 6 && relativeLuminance(cur) > maxLuma; i++) {
            cur = lerpArgb(cur, 0xFF141824, 0.28f);
        }
        return cur;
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
