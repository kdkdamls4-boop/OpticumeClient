package dev.opticumeclient.client.ui.menu;

import dev.opticumeclient.client.render.ColorUtils;
import dev.opticumeclient.client.render.Render2DHelper;
import dev.opticumeclient.client.render.font.OpticumeFonts;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/**
 * Spring physics and easing/color/text helpers for {@link OpticumeMainMenuScreen}.
 */
final class MenuSpring {
    private static final float STEP = 1.0f / 240.0f;

    float value;
    float velocity;

    static MenuSpring[] array(int n) {
        MenuSpring[] springs = new MenuSpring[n];
        for (int i = 0; i < n; i++) {
            springs[i] = new MenuSpring();
        }
        return springs;
    }

    void reset(float v) {
        value = v;
        velocity = 0.0f;
    }

    void update(float target, float dt, float stiffness, float damping) {
        float c = 2.0f * (float) Math.sqrt(stiffness) * damping;
        while (dt > 0.0f) {
            float h = Math.min(STEP, dt);
            velocity += ((target - value) * stiffness - velocity * c) * h;
            value += velocity * h;
            dt -= h;
        }
    }

    static float optWidthMenu(String text, float pxSize) {
        float w = OpticumeFonts.getDirectWidth(OpticumeFonts.KEY_MENU_INTER, text, pxSize);
        if (w > 0.0f) return w;
        return Render2DHelper.getTextWidth(text, pxSize / OpticumeFonts.BASE_EM_PX);
    }

    static void drawMenuText(GuiGraphicsExtractor context, String text, float x, float y, float pxSize, int color, boolean shadowFallback) {
        if (!OpticumeFonts.drawDirect(context, OpticumeFonts.KEY_MENU_INTER, text, x, y, pxSize, color)) {
            Render2DHelper.drawScaledText(context, text, x, y, color, pxSize / OpticumeFonts.BASE_EM_PX, shadowFallback);
        }
    }

    static int wrapIndex(int i) {
        int count = MenuWallpapers.size();
        return count == 0 ? 0 : Math.floorMod(i, count);
    }

    static float wrapOffset(int index, float pos) {
        int count = MenuWallpapers.size();
        if (count == 0) return 0.0f;
        float off = index - pos;
        return off - count * Math.round(off / count);
    }

    static int mixColor(int c1, int c2, float t) {
        return ColorUtils.interpolateColor(c1, c2, t);
    }

    static int fadeColor(int argb, float alpha) {
        int a = (argb >>> 24) & 0xFF;
        return ColorUtils.withAlpha(argb, Math.round(a * clamp01(alpha)));
    }

    static boolean isInside(float mx, float my, float x, float y, float w, float h) {
        return mx >= x && mx <= x + w && my >= y && my <= y + h;
    }

    static float clamp(float v, float min, float max) {
        return Math.max(min, Math.min(max, v));
    }

    static float clamp01(float v) {
        return clamp(v, 0.0f, 1.0f);
    }

    static float easeOutCubic(float t) {
        float u = 1.0f - t;
        return 1.0f - u * u * u;
    }

    static float easeOutExpo(float t) {
        return t >= 1.0f ? 1.0f : 1.0f - (float) Math.pow(2.0, -10.0 * t);
    }

    static float easeOutBack(float t, float overshoot) {
        float u = t - 1.0f;
        return 1.0f + (overshoot + 1.0f) * u * u * u + overshoot * u * u;
    }

    static float smoothstep(float t) {
        return t * t * (3.0f - 2.0f * t);
    }
}
