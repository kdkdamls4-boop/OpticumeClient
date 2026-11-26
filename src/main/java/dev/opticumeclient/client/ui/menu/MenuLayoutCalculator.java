package dev.opticumeclient.client.ui.menu;

import dev.opticumeclient.client.render.TextureAssets;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;

/**
 * Responsive layout metrics, coordinate conversion, and smooth mode-morphing interpolation
 * for {@link OpticumeMainMenuScreen}.
 */
final class MenuLayoutCalculator {
    static final float FIXED_GUI_SCALE = 2.0f;
    static final float LAYOUT_W = 1920.0f;
    static final float LAYOUT_H = 1080.0f;

    static final String[] BUTTON_TITLES = {
            "Singleplayer", "Multiplayer", "AltManager", "Settings", "Quit"
    };
    static final Identifier[] BUTTON_ICONS = {
            TextureAssets.DESIRE_MENU_SINGLEPLAYER,
            TextureAssets.DESIRE_MENU_MULTIPLAYER,
            TextureAssets.DESIRE_MENU_ALTMANAGER,
            TextureAssets.DESIRE_MENU_SETTINGS,
            TextureAssets.DESIRE_MENU_QUIT
    };
    static final int BUTTON_COUNT = BUTTON_TITLES.length;

    static final float BUTTON_HEIGHT = 48.4f;
    static final float BUTTON_STEP = 58.9f;
    static final float BUTTON_RADIUS = 13.125f;
    static final float BUTTON_EXTRA_W = 95.15f;
    static final float BUTTON_WIDTH_SCALE = 1.5f;
    static final float ICON_X = 21.0f;
    static final float ICON_SIZE = 15.5f;
    static final float LABEL_SIZE = 13.125f;

    static final float WELCOME_SIZE = 52.0f;
    static final float NAME_SIZE = 10.0f;
    static final float NAME_OFFSET = 22.0f;
    static final float WELCOME_GAP = 80.0f;
    static final float WELCOME_OFFSET = NAME_OFFSET + WELCOME_GAP;

    static final float GALLERY_BTN_W = 116.0f;
    static final float GALLERY_BTN_H = 34.0f;
    static final float GALLERY_BTN_GAP = 16.0f;

    static final float CARD_VISIBLE = 2.6f;
    static final float CARD_W = 330.0f;
    static final float CARD_H = 185.6f;
    static final float CARD_SPACING = 372.0f;
    static final float CARD_RADIUS = 14.0f;
    static final float CARD_SIDE_SCALE = 0.78f;
    static final float ACTION_W = 150.0f;
    static final float ACTION_H = 38.0f;
    static final float ACTION_GAP = 14.0f;
    static final float ACTION_RADIUS = 38.0f / 6.0f;
    static final float DRAG_THRESHOLD = 4.0f;

    float layoutK = 0.5f;
    float uiScale = 1.0f;
    float fixedW = 960.0f;
    float fixedH = 540.0f;
    float buttonX;
    float columnW;
    float buttonH;
    final float[] buttonY = new float[BUTTON_COUNT];
    final float[] buttonW = new float[BUTTON_COUNT];

    float galleryBtnX;
    float galleryBtnY;
    float cardCenterX;
    float cardCenterY;
    float backBtnX;
    float applyBtnX;
    float actionBtnY;

    final float[] targetBtnX = new float[BUTTON_COUNT];
    final float[] targetBtnY = new float[BUTTON_COUNT];
    final float[] targetBtnW = new float[BUTTON_COUNT];
    float targetBtnH = 24.0f;
    final float[] animBtnX = new float[BUTTON_COUNT];
    final float[] animBtnY = new float[BUTTON_COUNT];
    final float[] animBtnW = new float[BUTTON_COUNT];
    float animBtnH = 24.0f;
    float targetGalX, targetGalY, targetGalW, targetGalH;
    float animGalX, animGalY, animGalW, animGalH;
    private boolean layoutAnimInit = false;

    float orbCx, orbCy, orbRadius;
    float stylePillX, stylePillY, stylePillW, stylePillH;
    float gearBtnX, gearBtnY, gearBtnSize;
    float profilePillX, profilePillY, profilePillW, profilePillH;
    float dockX, dockW, dockAltY, dockAltH, dockGalY, dockGalH, dockProxyY, dockProxyH;

    void resetAnim() {
        this.layoutAnimInit = false;
    }

    float getWindowGuiScale(Minecraft mc) {
        if (mc == null || mc.getWindow() == null) return 2.0f;
        return Math.max(1.0f, (float) mc.getWindow().getGuiScale());
    }

    float toFixed(Minecraft mc, double guiCoord) {
        return (float) (guiCoord * getWindowGuiScale(mc) / FIXED_GUI_SCALE);
    }

    MenuLayoutPreferences.MenuLayoutMode getCurrentMode(int wallpaperShown) {
        MenuWallpapers.Wallpaper wp = MenuWallpapers.get(wallpaperShown);
        return MenuLayoutPreferences.getActiveMode(wp != null ? wp.id() : MenuWallpapers.selectedId());
    }

    void recomputeLayout(float dt, int wallpaperShown) {
        Minecraft mc = Minecraft.getInstance();
        float winW = (mc != null && mc.getWindow() != null) ? Math.max(640.0f, mc.getWindow().getWidth()) : 1920.0f;
        float winH = (mc != null && mc.getWindow() != null) ? Math.max(360.0f, mc.getWindow().getHeight()) : 1080.0f;

        this.fixedW = winW / FIXED_GUI_SCALE;
        this.fixedH = winH / FIXED_GUI_SCALE;

        float scale = Math.min(winW / LAYOUT_W, winH / LAYOUT_H);
        this.layoutK = scale / FIXED_GUI_SCALE;
        this.uiScale = scale;

        float k = this.layoutK;
        float u = this.uiScale;
        MenuLayoutPreferences.MenuLayoutMode mode = getCurrentMode(wallpaperShown);

        this.buttonH = BUTTON_HEIGHT * k;
        float maxColW = 0.0f;
        for (int i = 0; i < BUTTON_COUNT; i++) {
            float labelW = MenuSpring.optWidthMenu(BUTTON_TITLES[i], LABEL_SIZE * k);
            maxColW = Math.max(maxColW, BUTTON_EXTRA_W * k + labelW);
        }
        this.columnW = maxColW * BUTTON_WIDTH_SCALE;
        this.buttonX = (this.fixedW - this.columnW) * 0.5f;

        float headH = WELCOME_OFFSET * u;
        float buttonsH = (BUTTON_COUNT - 1) * BUTTON_STEP * k + this.buttonH + (GALLERY_BTN_GAP + GALLERY_BTN_H) * k;
        float firstY = (this.fixedH - (headH + buttonsH)) * 0.5f + headH;

        for (int i = 0; i < BUTTON_COUNT; i++) {
            this.buttonY[i] = firstY + i * BUTTON_STEP * k;
            this.buttonW[i] = this.columnW;
        }
        this.galleryBtnX = this.buttonX + (this.columnW - GALLERY_BTN_W * k) * 0.5f;
        this.galleryBtnY = this.buttonY[BUTTON_COUNT - 1] + this.buttonH + GALLERY_BTN_GAP * k;

        if (mode == MenuLayoutPreferences.MenuLayoutMode.DESIRE_CENTER) {
            for (int i = 0; i < BUTTON_COUNT; i++) {
                targetBtnX[i] = this.buttonX;
                targetBtnY[i] = this.buttonY[i];
                targetBtnW[i] = this.columnW;
            }
            targetBtnH = this.buttonH;
            targetGalW = GALLERY_BTN_W * k;
            targetGalH = GALLERY_BTN_H * k;
            targetGalX = this.galleryBtnX;
            targetGalY = this.galleryBtnY;
        } else {
            float stackW = Math.max(144.0f * u, this.columnW * 1.12f);
            float stackH = 24.5f * u;
            float stackStep = 29.8f * u;
            float edgePad = 24.0f * u;
            targetGalW = 112.0f * u;
            targetGalH = 18.0f * u;
            float totalStackH = (BUTTON_COUNT - 1) * stackStep + stackH + 10.0f * u + targetGalH;
            float stackTopY = (this.fixedH - totalStackH) * 0.5f;
            float stackX = (mode == MenuLayoutPreferences.MenuLayoutMode.OSU_LEFT)
                    ? edgePad
                    : (this.fixedW - edgePad - stackW);
            for (int i = 0; i < BUTTON_COUNT; i++) {
                targetBtnX[i] = stackX;
                targetBtnY[i] = stackTopY + i * stackStep;
                targetBtnW[i] = stackW;
            }
            targetBtnH = stackH;
            targetGalX = (mode == MenuLayoutPreferences.MenuLayoutMode.OSU_LEFT)
                    ? stackX
                    : (stackX + stackW - targetGalW);
            targetGalY = stackTopY + BUTTON_COUNT * stackStep + 2.0f * u;
        }

        this.orbRadius = 47.0f * u;
        if (mode == MenuLayoutPreferences.MenuLayoutMode.OSU_RIGHT) {
            this.orbCx = this.fixedW * 0.27f;
            this.orbCy = this.fixedH * 0.50f;
        } else if (mode == MenuLayoutPreferences.MenuLayoutMode.OSU_LEFT) {
            this.orbCx = this.fixedW * 0.73f;
            this.orbCy = this.fixedH * 0.50f;
        } else {
            this.orbCx = this.fixedW * 0.50f;
            this.orbCy = this.fixedH * 0.48f;
        }

        this.dockW = 152.0f * u;
        this.dockX = 22.0f * u;
        this.dockAltH = 38.0f * u;
        this.dockGalH = 38.0f * u;
        this.dockProxyH = 30.0f * u;
        float dockTotalH = dockAltH + dockGalH + dockProxyH + 14.0f * u;
        this.dockAltY = (this.fixedH - dockTotalH) * 0.5f;
        this.dockGalY = this.dockAltY + dockAltH + 7.0f * u;
        this.dockProxyY = this.dockGalY + dockGalH + 7.0f * u;

        this.gearBtnSize = 18.0f * u;
        this.stylePillH = 18.0f * u;
        this.stylePillW = 92.0f * u;
        float margin = 12.0f * u;
        this.gearBtnX = this.fixedW - margin - this.gearBtnSize;
        this.gearBtnY = this.fixedH - margin - this.gearBtnSize;
        this.stylePillX = this.gearBtnX - 5.0f * u - this.stylePillW;
        this.stylePillY = this.gearBtnY;

        String playerName = (mc != null && mc.getUser() != null) ? mc.getUser().getName() : "Player";
        this.profilePillH = 20.0f * u;
        this.profilePillW = Math.min(160.0f * u, Math.max(76.0f * u, MenuSpring.optWidthMenu(playerName, 6.8f * u) + 34.0f * u));
        this.profilePillX = margin;
        this.profilePillY = this.fixedH - margin - this.profilePillH;

        if (!layoutAnimInit) {
            layoutAnimInit = true;
            for (int i = 0; i < BUTTON_COUNT; i++) {
                animBtnX[i] = targetBtnX[i];
                animBtnY[i] = targetBtnY[i];
                animBtnW[i] = targetBtnW[i];
            }
            animBtnH = targetBtnH;
            animGalX = targetGalX;
            animGalY = targetGalY;
            animGalW = targetGalW;
            animGalH = targetGalH;
        } else {
            float lerpF = 1.0f - (float) Math.exp(-13.0f * dt);
            for (int i = 0; i < BUTTON_COUNT; i++) {
                animBtnX[i] += (targetBtnX[i] - animBtnX[i]) * lerpF;
                animBtnY[i] += (targetBtnY[i] - animBtnY[i]) * lerpF;
                animBtnW[i] += (targetBtnW[i] - animBtnW[i]) * lerpF;
            }
            animBtnH += (targetBtnH - animBtnH) * lerpF;
            animGalX += (targetGalX - animGalX) * lerpF;
            animGalY += (targetGalY - animGalY) * lerpF;
            animGalW += (targetGalW - animGalW) * lerpF;
            animGalH += (targetGalH - animGalH) * lerpF;
        }

        this.cardCenterX = this.fixedW * 0.5f;
        this.cardCenterY = this.fixedH * 0.5f;
        this.actionBtnY = this.cardCenterY + CARD_H * k * 0.5f + 64.0f * k;
        float pair = (ACTION_W * 2.0f + ACTION_GAP) * k;
        this.backBtnX = (this.fixedW - pair) * 0.5f;
        this.applyBtnX = this.backBtnX + (ACTION_W + ACTION_GAP) * k;
    }

    float[] computeButtonRect(int i, MenuLayoutPreferences.MenuLayoutMode mode, float exp, float enter, float hoverVal) {
        float u = this.uiScale;
        boolean isSide = mode != MenuLayoutPreferences.MenuLayoutMode.DESIRE_CENTER;
        float slideDir = (mode == MenuLayoutPreferences.MenuLayoutMode.OSU_LEFT) ? 1.0f : -1.0f;
        float baseX = animBtnX[i];
        float y = animBtnY[i];
        float baseW = animBtnW[i];
        float h = animBtnH;

        float collapseShift = isSide ? (-slideDir * (1.0f - exp) * 55.0f * u) : ((1.0f - exp) * 20.0f * u);
        float enterShift = isSide ? (-slideDir * (1.0f - enter) * 28.0f * u) : 0.0f;
        float hvPrev = MenuSpring.clamp01(hoverVal);
        float curSlide = isSide ? (slideDir * 13.0f * u * hvPrev) : 0.0f;
        float curW = baseW + (isSide ? (7.0f * u * hvPrev) : 0.0f);
        float curX = baseX + collapseShift + enterShift
                + (mode == MenuLayoutPreferences.MenuLayoutMode.OSU_LEFT ? 0.0f : (baseW - curW))
                + curSlide;
        return new float[]{curX, y, curW, h};
    }

    float getActiveSlant(MenuLayoutPreferences.MenuLayoutMode mode) {
        if (mode == MenuLayoutPreferences.MenuLayoutMode.DESIRE_CENTER || !MenuLayoutPreferences.isSlantEnabled()) {
            return 0.0f;
        }
        return mode == MenuLayoutPreferences.MenuLayoutMode.OSU_LEFT ? 0.16f : -0.16f;
    }

    boolean isInsideSlanted(float mx, float my, float x, float y, float w, float h, float slant) {
        float cy = y + h * 0.5f;
        float adjX = mx - slant * (my - cy);
        return adjX >= x && adjX <= x + w && my >= y && my <= y + h;
    }
}
