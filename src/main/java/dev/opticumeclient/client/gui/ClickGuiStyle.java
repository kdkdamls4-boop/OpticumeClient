package dev.opticumeclient.client.gui;

import java.util.Locale;

/**
 * Visual presentation style for ClickGUI:
 * <ul>
 *     <li>{@link #SYSTEM}: clean Shadcn/Zinc flat panels with crisp 1px borders and zero backdrop blur.</li>
 *     <li>{@link #OPTICUME}: flagship Liquid Glass style with Kawase backdrop blur, ThemeManager gradients and corner brackets.</li>
 * </ul>
 */
public enum ClickGuiStyle {
    SYSTEM("System"),
    OPTICUME("Opticume");

    private final String displayName;

    ClickGuiStyle(String displayName) {
        this.displayName = displayName;
    }

    public String getDisplayName() {
        return displayName;
    }

    public ClickGuiStyle next() {
        return this == OPTICUME ? SYSTEM : OPTICUME;
    }

    public static ClickGuiStyle fromName(String raw) {
        if (raw == null) {
            return OPTICUME;
        }
        String trimmed = raw.trim();
        if (trimmed.isEmpty()) {
            return OPTICUME;
        }
        String lower = trimmed.toLowerCase(Locale.ROOT);
        for (ClickGuiStyle style : values()) {
            if (style.name().toLowerCase(Locale.ROOT).equals(lower)
                    || style.displayName.toLowerCase(Locale.ROOT).equals(lower)) {
                return style;
            }
        }
        return OPTICUME;
    }
}
