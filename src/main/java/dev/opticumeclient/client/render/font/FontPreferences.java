package dev.opticumeclient.client.render.font;

import dev.opticumeclient.client.ui.menu.MenuConfigStore;

/**
 * Global font preferences stored in {@link MenuConfigStore} ({@code menu.json}),
 * matching the storage model of {@code SystemTheme} so all HUD widgets, ClickGUI,
 * main menus, and optionally vanilla MC buttons/sliders share one consistent font gate.
 */
public final class FontPreferences {
    public static final String KEY_FAMILY = "fontFamily";
    public static final String KEY_SCALE = "fontScale";
    public static final String KEY_SHADOW = "fontShadow";
    public static final String KEY_VANILLA_UI = "fontVanillaUi";

    public static final float DEFAULT_SCALE = 1.0f;
    public static final float MIN_SCALE = 0.80f;
    public static final float MAX_SCALE = 1.20f;

    public enum FontFamily {
        SF_PRO("SF Pro", "Modern"),
        PRODUCT_SANS("Product Sans", "Smooth"),
        INTER("Inter", "Inter"),
        DREAMLINE("Dreamline SF", "Dreamline"),
        VANILLA("Vanilla", "Vanilla");

        private final String displayName;
        private final String styleName;

        FontFamily(String displayName, String styleName) {
            this.displayName = displayName;
            this.styleName = styleName;
        }

        public String getDisplayName() {
            return displayName;
        }

        public String getStyleName() {
            return styleName;
        }

        public static FontFamily fromRaw(String raw, FontFamily fallback) {
            if (raw != null && !raw.isBlank()) {
                String clean = raw.trim();
                for (FontFamily f : values()) {
                    if (f.name().equalsIgnoreCase(clean)
                            || f.displayName.equalsIgnoreCase(clean)
                            || f.styleName.equalsIgnoreCase(clean)) {
                        return f;
                    }
                }
            }
            return fallback != null ? fallback : SF_PRO;
        }
    }

    private static volatile boolean loaded = false;
    private static volatile FontFamily family = FontFamily.SF_PRO;
    private static volatile float scale = DEFAULT_SCALE;
    private static volatile boolean shadow = true;
    private static volatile boolean applyToVanillaUi = true;

    private FontPreferences() {
    }

    private static void ensureLoaded() {
        if (loaded) return;
        synchronized (FontPreferences.class) {
            if (loaded) return;
            String rawFamily = MenuConfigStore.getString(KEY_FAMILY, null);
            family = rawFamily != null ? FontFamily.fromRaw(rawFamily, FontFamily.SF_PRO) : FontFamily.SF_PRO;
            float s = MenuConfigStore.getFloat(KEY_SCALE, DEFAULT_SCALE);
            scale = clampScale(s);
            shadow = MenuConfigStore.getBoolean(KEY_SHADOW, true);
            applyToVanillaUi = MenuConfigStore.getBoolean(KEY_VANILLA_UI, true);
            loaded = true;
        }
    }

    public static float clampScale(float value) {
        if (!Float.isFinite(value)) return DEFAULT_SCALE;
        float clamped = Math.max(MIN_SCALE, Math.min(MAX_SCALE, value));
        return Math.round(clamped * 20.0f) / 20.0f;
    }

    public static boolean hasPersistedChoice() {
        return MenuConfigStore.getString(KEY_FAMILY, null) != null;
    }

    public static FontFamily getFamily() {
        ensureLoaded();
        return family;
    }

    public static void setFamily(FontFamily next) {
        setFamily(next, true);
    }

    public static void setFamily(FontFamily next, boolean persist) {
        ensureLoaded();
        FontFamily resolved = next != null ? next : FontFamily.SF_PRO;
        family = resolved;
        if (persist) {
            MenuConfigStore.save(obj -> obj.addProperty(KEY_FAMILY, resolved.name()));
        }
    }

    public static boolean isVanilla() {
        return getFamily() == FontFamily.VANILLA;
    }

    public static String getStyleName() {
        return getFamily().getStyleName();
    }

    public static float getScale() {
        ensureLoaded();
        return isVanilla() ? 1.0f : scale;
    }

    public static float getRawScale() {
        ensureLoaded();
        return scale;
    }

    public static void setScale(float next) {
        setScale(next, true);
    }

    public static void setScale(float next, boolean persist) {
        ensureLoaded();
        float clamped = clampScale(next);
        scale = clamped;
        if (persist) {
            MenuConfigStore.save(obj -> obj.addProperty(KEY_SCALE, clamped));
        }
    }

    public static boolean isShadowEnabled() {
        ensureLoaded();
        return shadow;
    }

    public static void setShadowEnabled(boolean next) {
        setShadowEnabled(next, true);
    }

    public static void setShadowEnabled(boolean next, boolean persist) {
        ensureLoaded();
        shadow = next;
        if (persist) {
            MenuConfigStore.save(obj -> obj.addProperty(KEY_SHADOW, next));
        }
    }

    public static boolean isApplyToVanillaUi() {
        ensureLoaded();
        return applyToVanillaUi;
    }

    public static void setApplyToVanillaUi(boolean next) {
        setApplyToVanillaUi(next, true);
    }

    public static void setApplyToVanillaUi(boolean next, boolean persist) {
        ensureLoaded();
        applyToVanillaUi = next;
        if (persist) {
            MenuConfigStore.save(obj -> obj.addProperty(KEY_VANILLA_UI, next));
        }
    }

    public static void resetDefaults() {
        ensureLoaded();
        family = FontFamily.SF_PRO;
        scale = DEFAULT_SCALE;
        shadow = true;
        applyToVanillaUi = true;
        MenuConfigStore.save(obj -> {
            obj.addProperty(KEY_FAMILY, FontFamily.SF_PRO.name());
            obj.addProperty(KEY_SCALE, DEFAULT_SCALE);
            obj.addProperty(KEY_SHADOW, true);
            obj.addProperty(KEY_VANILLA_UI, true);
        });
    }

    /**
     * One-time migration from legacy {@code modules.CustomFont} inside older config files.
     * Only executes when {@code menu.json} has no persisted {@code fontFamily} yet.
     */
    public static void migrateFromLegacyCustomFont(boolean enabled, String style, Float legacyScale, Boolean legacyShadow) {
        if (hasPersistedChoice()) {
            return;
        }
        FontFamily mapped = !enabled ? FontFamily.VANILLA : FontFamily.fromRaw(style, FontFamily.SF_PRO);
        float mappedScale = legacyScale != null ? clampScale(legacyScale) : DEFAULT_SCALE;
        boolean mappedShadow = legacyShadow != null ? legacyShadow : true;
        family = mapped;
        scale = mappedScale;
        shadow = mappedShadow;
        loaded = true;
        MenuConfigStore.save(obj -> {
            obj.addProperty(KEY_FAMILY, mapped.name());
            obj.addProperty(KEY_SCALE, mappedScale);
            obj.addProperty(KEY_SHADOW, mappedShadow);
            obj.addProperty(KEY_VANILLA_UI, applyToVanillaUi);
        });
    }

    public static void resetForTests() {
        loaded = false;
        family = FontFamily.SF_PRO;
        scale = DEFAULT_SCALE;
        shadow = true;
        applyToVanillaUi = true;
    }
}
