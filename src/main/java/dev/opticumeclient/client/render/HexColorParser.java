package dev.opticumeclient.client.render;

import java.util.Locale;
import java.util.OptionalInt;

/**
 * Pure-Java parser and formatter for HEX ARGB/RGB color strings ({@code #RGB}, {@code #RRGGBB},
 * {@code #AARRGGBB}, and {@code 0x...}).
 */
public final class HexColorParser {
    private HexColorParser() {
    }

    public static OptionalInt parseHex(String raw, int fallbackAlpha) {
        if (raw == null) return OptionalInt.empty();
        String s = raw.trim();
        if (s.isEmpty()) return OptionalInt.empty();
        if (s.startsWith("#")) {
            s = s.substring(1);
        } else if (s.startsWith("0x") || s.startsWith("0X")) {
            s = s.substring(2);
        }
        if (s.isEmpty()) return OptionalInt.empty();
        for (int i = 0; i < s.length(); i++) {
            if (Character.digit(s.charAt(i), 16) < 0) {
                return OptionalInt.empty();
            }
        }
        int alpha = fallbackAlpha & 0xFF;
        if (s.length() == 3) {
            int r = Character.digit(s.charAt(0), 16) * 17;
            int g = Character.digit(s.charAt(1), 16) * 17;
            int b = Character.digit(s.charAt(2), 16) * 17;
            return OptionalInt.of((alpha << 24) | (r << 16) | (g << 8) | b);
        }
        if (s.length() == 6) {
            int rgb = Integer.parseInt(s, 16) & 0x00FFFFFF;
            return OptionalInt.of((alpha << 24) | rgb);
        }
        if (s.length() == 8) {
            long val = Long.parseLong(s, 16);
            return OptionalInt.of((int) val);
        }
        return OptionalInt.empty();
    }

    public static String formatHex(int argb, boolean includeAlphaIfTranslucent) {
        int a = (argb >>> 24) & 0xFF;
        if (includeAlphaIfTranslucent && a < 255) {
            return String.format(Locale.ROOT, "#%08X", argb);
        }
        return String.format(Locale.ROOT, "#%06X", argb & 0x00FFFFFF);
    }
}
