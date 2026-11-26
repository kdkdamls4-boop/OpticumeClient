package dev.opticumeclient.client.ui.bots;

import dev.opticumeclient.client.render.Render2DHelper;
import dev.opticumeclient.client.render.ThemeManager;
import dev.opticumeclient.client.gui.SystemTheme;
import net.minecraft.client.gui.GuiGraphicsExtractor;

import java.util.function.IntPredicate;

/**
 * Reusable text input field for {@link ScreenBots} and its subpanels.
 */
final class BotTextField {
    final StringBuilder text = new StringBuilder();
    private final int maxLength;
    private final IntPredicate filter;
    String placeholder;
    boolean masked;

    BotTextField(String placeholder, int maxLength, IntPredicate filter, boolean masked) {
        this.placeholder = placeholder;
        this.maxLength = maxLength;
        this.filter = filter;
        this.masked = masked;
    }

    void type(String input) {
        if (input == null) return;
        input.codePoints().forEach(c -> {
            if (text.length() < maxLength && filter.test(c)) {
                text.appendCodePoint(c);
            }
        });
    }

    void backspace() {
        if (!text.isEmpty()) text.deleteCharAt(text.length() - 1);
    }

    void set(String value) {
        text.setLength(0);
        type(value);
    }

    String display() {
        return masked ? "*".repeat(text.length()) : text.toString();
    }

    void render(GuiGraphicsExtractor context, float x, float y, float w, float h,
                boolean focus, boolean hovered, Runnable onFocus) {
        int accent = ThemeManager.getInstance().getAccentColor(0);
        Render2DHelper.drawRoundedRectFloat(context, x, y, w, h, 4f,
                SystemTheme.fade(focus ? SystemTheme.elevated() : (hovered ? SystemTheme.surface() : SystemTheme.bg()), 0.9f));
        Render2DHelper.drawRoundedOutlineFloat(context, x, y, w, h, 4f, 0.85f,
                focus ? accent : SystemTheme.fade(SystemTheme.border(), 0.7f));

        float scale = h >= 18f ? 0.74f : 0.68f;
        boolean empty = text.isEmpty();
        String shown = empty ? (focus ? "" : placeholder) : display();
        while (!shown.isEmpty() && Render2DHelper.getTextWidth(shown, scale) > w - 12f) {
            shown = shown.substring(1);
        }
        Render2DHelper.drawScaledText(context, shown, x + 6f, y + (h - 7f) * 0.5f,
                empty ? SystemTheme.mutedFg() : SystemTheme.foreground(), scale, false);
        if (focus && (System.currentTimeMillis() / 450L) % 2 == 0) {
            float textW = empty ? 0f : Render2DHelper.getTextWidth(shown, scale);
            Render2DHelper.drawRect(context, x + 6f + textW + 1f, y + 3f, 1f, h - 6f, SystemTheme.foreground());
        }
        onFocus.run();
    }
}
