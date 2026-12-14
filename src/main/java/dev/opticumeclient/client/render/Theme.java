package dev.opticumeclient.client.render;

import java.util.Collections;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/**
 * OpticumeClient Theme holding preset/custom status, tone (Light/Dark), single-color mode,
 * configurable shimmer scopes/speed, non-destructive preset defaults, and editable element colors.
 */
public class Theme {
    public enum ThemeTone {
        DARK,
        LIGHT;

        public static ThemeTone fromName(String raw, ThemeTone fallback) {
            if (raw != null && !raw.isBlank()) {
                for (ThemeTone t : values()) {
                    if (t.name().equalsIgnoreCase(raw.trim())) {
                        return t;
                    }
                }
            }
            return fallback != null ? fallback : DARK;
        }
    }

    public static final String KEY_PRIMARY = "Primary";
    public static final String KEY_SECONDARY = "Secondary";
    public static final String KEY_BACKGROUND = "Background";
    public static final String KEY_CARD = "Card";
    public static final String KEY_KNOB = "Knob";
    public static final String KEY_TEXT = "Text";
    public static final String KEY_MUTED = "Inactive text";

    public static final float DEFAULT_SHIMMER_SPEED = 3.0f;
    public static final float MIN_SHIMMER_SPEED = 0.2f;
    public static final float MAX_SHIMMER_SPEED = 6.0f;

    private final String name;
    private final boolean preset;
    private String storageFileName;
    private int revision = 0;

    private final Map<String, Integer> elements = new LinkedHashMap<>();
    private ThemeTone tone;
    private boolean singleColor;
    private final EnumSet<ThemeShimmerScope> shimmerScopes;
    private float shimmerSpeed;
    private boolean autoMuted;

    private final Map<String, Integer> defaultElements;
    private final ThemeTone defaultTone;
    private final boolean defaultSingleColor;
    private final EnumSet<ThemeShimmerScope> defaultShimmerScopes;
    private final float defaultShimmerSpeed;

    public Theme(String name, int primaryColor, int secondaryColor, int backgroundColor, int cardColor, int textColor, int mutedTextColor) {
        this(name, true, inferToneFromBackground(backgroundColor), false,
                primaryColor, secondaryColor, backgroundColor, cardColor, lighten(primaryColor, 0.25f), textColor, mutedTextColor);
    }

    public Theme(String name, ThemeTone tone, boolean singleColor,
                 int primaryColor, int secondaryColor, int backgroundColor, int cardColor, int textColor, int mutedTextColor) {
        this(name, true, tone, singleColor,
                primaryColor, secondaryColor, backgroundColor, cardColor, lighten(primaryColor, 0.25f), textColor, mutedTextColor);
    }

    public Theme(String name, boolean preset, int primaryColor, int secondaryColor, int backgroundColor, int cardColor,
                 int knobColor, int textColor, int mutedTextColor) {
        this(name, preset, inferToneFromBackground(backgroundColor), false,
                primaryColor, secondaryColor, backgroundColor, cardColor, knobColor, textColor, mutedTextColor);
    }

    public Theme(String name, boolean preset, ThemeTone tone, boolean singleColor,
                 int primaryColor, int secondaryColor, int backgroundColor, int cardColor,
                 int knobColor, int textColor, int mutedTextColor) {
        this.name = name;
        this.preset = preset;
        this.tone = tone != null ? tone : inferToneFromBackground(backgroundColor);
        this.singleColor = singleColor;
        this.shimmerScopes = EnumSet.allOf(ThemeShimmerScope.class);
        this.shimmerSpeed = DEFAULT_SHIMMER_SPEED;
        this.autoMuted = true;

        elements.put(KEY_PRIMARY, primaryColor);
        elements.put(KEY_SECONDARY, secondaryColor);
        elements.put(KEY_BACKGROUND, backgroundColor);
        elements.put(KEY_CARD, cardColor);
        elements.put(KEY_KNOB, knobColor);
        elements.put(KEY_TEXT, textColor);
        elements.put(KEY_MUTED, mutedTextColor);

        if (preset) {
            this.defaultElements = new LinkedHashMap<>(elements);
            this.defaultTone = this.tone;
            this.defaultSingleColor = this.singleColor;
            this.defaultShimmerScopes = EnumSet.copyOf(this.shimmerScopes);
            this.defaultShimmerSpeed = this.shimmerSpeed;
        } else {
            this.defaultElements = null;
            this.defaultTone = this.tone;
            this.defaultSingleColor = this.singleColor;
            this.defaultShimmerScopes = null;
            this.defaultShimmerSpeed = DEFAULT_SHIMMER_SPEED;
        }
    }

    public static ThemeTone inferToneFromBackground(int bgArgb) {
        return relativeLuminance(bgArgb) > 0.40f ? ThemeTone.LIGHT : ThemeTone.DARK;
    }

    public String getName() {
        return name;
    }

    public boolean isPreset() {
        return preset;
    }

    public ThemeTone getTone() {
        return tone;
    }

    public void setTone(ThemeTone tone) {
        ThemeTone resolved = tone != null ? tone : ThemeTone.DARK;
        if (this.tone != resolved) {
            this.tone = resolved;
            revision++;
        }
    }

    public boolean isSingleColor() {
        return singleColor;
    }

    public void setSingleColor(boolean singleColor) {
        if (this.singleColor != singleColor) {
            this.singleColor = singleColor;
            revision++;
        }
    }

    public boolean isAutoMuted() {
        return autoMuted;
    }

    public void setAutoMuted(boolean autoMuted) {
        if (this.autoMuted != autoMuted) {
            this.autoMuted = autoMuted;
            if (autoMuted) {
                recomputeAutoMuted();
            }
            revision++;
        }
    }

    public void recomputeAutoMuted() {
        int computed = ColorUtils.interpolateColor(getTextColor(), getCardColor(), 0.42f);
        Integer prev = elements.put(KEY_MUTED, computed);
        if (prev == null || prev.intValue() != computed) {
            revision++;
        }
    }

    public EnumSet<ThemeShimmerScope> getShimmerScopes() {
        return EnumSet.copyOf(shimmerScopes);
    }

    public void setShimmerScopes(EnumSet<ThemeShimmerScope> scopes) {
        EnumSet<ThemeShimmerScope> next = scopes == null || scopes.isEmpty()
                ? EnumSet.noneOf(ThemeShimmerScope.class)
                : EnumSet.copyOf(scopes);
        if (!this.shimmerScopes.equals(next)) {
            this.shimmerScopes.clear();
            this.shimmerScopes.addAll(next);
            revision++;
        }
    }

    public boolean isShimmerEnabled(ThemeShimmerScope scope) {
        return !singleColor && scope != null && shimmerScopes.contains(scope);
    }

    public void setShimmerEnabled(ThemeShimmerScope scope, boolean enabled) {
        if (scope == null) return;
        boolean changed = enabled ? shimmerScopes.add(scope) : shimmerScopes.remove(scope);
        if (changed) {
            revision++;
        }
    }

    public float getShimmerSpeed() {
        return shimmerSpeed;
    }

    public void setShimmerSpeed(float speed) {
        float clamped = Float.isFinite(speed)
                ? Math.max(MIN_SHIMMER_SPEED, Math.min(MAX_SHIMMER_SPEED, speed))
                : DEFAULT_SHIMMER_SPEED;
        if (Float.compare(this.shimmerSpeed, clamped) != 0) {
            this.shimmerSpeed = clamped;
            revision++;
        }
    }

    public String getStorageFileName() {
        return storageFileName;
    }

    void setStorageFileName(String storageFileName) {
        this.storageFileName = storageFileName;
    }

    public Map<String, Integer> getElements() {
        return Collections.unmodifiableMap(elements);
    }

    public int getElementColor(String key, int fallback) {
        Integer v = elements.get(key);
        return v != null ? v : fallback;
    }

    public int getRevision() {
        return revision;
    }

    public boolean hasUserModifiedText() {
        if (!preset || defaultElements == null) {
            return true;
        }
        return !Objects.equals(elements.get(KEY_TEXT), defaultElements.get(KEY_TEXT))
                || !Objects.equals(elements.get(KEY_MUTED), defaultElements.get(KEY_MUTED));
    }

    public void setElementColor(String key, int argb) {
        if (key == null) return;
        if (elements.containsKey(key)) {
            Integer prev = elements.put(key, argb);
            boolean changed = prev == null || prev.intValue() != argb;
            if (KEY_MUTED.equals(key)) {
                autoMuted = false;
            } else if ((KEY_TEXT.equals(key) || KEY_CARD.equals(key)) && autoMuted) {
                recomputeAutoMuted();
            }
            if (changed) {
                revision++;
            }
        }
    }

    public boolean isModifiedPreset() {
        if (!preset || defaultElements == null) {
            return false;
        }
        return !elements.equals(defaultElements)
                || tone != defaultTone
                || singleColor != defaultSingleColor
                || !shimmerScopes.equals(defaultShimmerScopes)
                || Math.abs(shimmerSpeed - defaultShimmerSpeed) > 0.001f;
    }

    public void resetToDefault() {
        if (!preset || defaultElements == null) {
            return;
        }
        elements.clear();
        elements.putAll(defaultElements);
        this.tone = defaultTone;
        this.singleColor = defaultSingleColor;
        this.shimmerScopes.clear();
        if (defaultShimmerScopes != null) {
            this.shimmerScopes.addAll(defaultShimmerScopes);
        }
        this.shimmerSpeed = defaultShimmerSpeed;
        this.autoMuted = true;
        revision++;
    }

    public Theme copyAsCustom(String customName) {
        Theme copy = new Theme(
                customName,
                false,
                tone,
                singleColor,
                getPrimaryColor(),
                getRawSecondaryColor(),
                getBackgroundColor(),
                getCardColor(),
                getKnobColor(),
                getTextColor(),
                getMutedTextColor()
        );
        copy.setShimmerScopes(shimmerScopes);
        copy.setShimmerSpeed(shimmerSpeed);
        copy.autoMuted = this.autoMuted;
        return copy;
    }

    public int getPrimaryColor() {
        return getElementColor(KEY_PRIMARY, 0xFF2DD4BF);
    }

    public int getRawSecondaryColor() {
        return getElementColor(KEY_SECONDARY, 0xFF0EA5E9);
    }

    public int getSecondaryColor() {
        return singleColor ? getPrimaryColor() : getRawSecondaryColor();
    }

    public int getBackgroundColor() {
        return getElementColor(KEY_BACKGROUND, 0xEC0B0C12);
    }

    public int getCardColor() {
        return getElementColor(KEY_CARD, 0xD8131520);
    }

    public int getKnobColor() {
        return getElementColor(KEY_KNOB, getPrimaryColor());
    }

    public int getTextColor() {
        return getElementColor(KEY_TEXT, 0xFFF4F6FF);
    }

    public int getMutedTextColor() {
        return getElementColor(KEY_MUTED, 0xFF8C92AC);
    }

    private static int lighten(int argb, float factor) {
        int a = (argb >>> 24) & 0xFF;
        int r = (argb >> 16) & 0xFF;
        int g = (argb >> 8) & 0xFF;
        int b = argb & 0xFF;
        int nr = Math.min(255, Math.round(r + (255 - r) * factor));
        int ng = Math.min(255, Math.round(g + (255 - g) * factor));
        int nb = Math.min(255, Math.round(b + (255 - b) * factor));
        return ((a == 0 ? 255 : a) << 24) | (nr << 16) | (ng << 8) | nb;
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
