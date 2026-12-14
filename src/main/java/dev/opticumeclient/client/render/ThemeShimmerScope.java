package dev.opticumeclient.client.render;

/**
 * Granular UI and world scopes that can opt in or out of primary-to-secondary theme shimmer.
 */
public enum ThemeShimmerScope {
    HUD_ARRAYLIST("ArrayList", "Active modules list wave"),
    HUD_WIDGETS("HUD Widgets", "Watermark, TargetHUD, Hotkeys, Hotbar"),
    HUD_TEXT("HUD Text", "Accent titles in HUD panels"),
    GUI_ACCENTS("GUI Accents", "Toggles, sliders, buttons, badges"),
    GUI_BORDERS("GUI Borders", "Window, cards, corner arcs, sidebar"),
    GUI_TEXT("GUI Text", "Active titles & slider values"),
    VANILLA_UI("Vanilla UI", "Minecraft buttons, sliders, main menu"),
    WORLD_VISUALS("World 3D", "TargetESP, Trails, JumpCircles, Chams");

    private final String label;
    private final String description;

    ThemeShimmerScope(String label, String description) {
        this.label = label;
        this.description = description;
    }

    public String getLabel() {
        return label;
    }

    public String getDescription() {
        return description;
    }

    public static ThemeShimmerScope fromName(String raw) {
        if (raw == null || raw.isBlank()) return null;
        String clean = raw.trim();
        for (ThemeShimmerScope scope : values()) {
            if (scope.name().equalsIgnoreCase(clean)) {
                return scope;
            }
        }
        return null;
    }
}
