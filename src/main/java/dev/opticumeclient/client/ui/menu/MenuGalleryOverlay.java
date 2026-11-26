package dev.opticumeclient.client.ui.menu;

import com.mojang.blaze3d.platform.InputConstants;
import dev.opticumeclient.client.render.ColorUtils;
import dev.opticumeclient.client.render.Render2DHelper;
import dev.opticumeclient.client.render.TextureAssets;
import dev.opticumeclient.client.render.ThemeManager;
import net.minecraft.client.gui.GuiGraphicsExtractor;

import java.util.Arrays;

/**
 * Draggable wallpaper carousel overlay for {@link OpticumeMainMenuScreen}.
 */
final class MenuGalleryOverlay {
    interface Host {
        void playClick();
        void showWallpaper(int index);
    }

    private static final int FILL_IDLE = 0x12FFFFFF;
    private static final int FILL_HOVER = 0x20FFFFFF;
    private static final int OUTLINE_IDLE = 0x0AFFFFFF;
    private static final int LABEL_IDLE = 0xB8FFFFFF;

    private final Host host;
    private final MenuSpring galleryAnim = new MenuSpring();
    private final MenuSpring galleryPos = new MenuSpring();
    private final MenuSpring backHover = new MenuSpring();
    private final MenuSpring applyHover = new MenuSpring();

    private float galleryTarget = 0.0f;
    private boolean galleryOpen = false;
    private boolean draggingGallery = false;
    private boolean didDrag = false;
    private float dragStartX = 0.0f;
    private float dragLastX = 0.0f;
    private float dragStartTarget = 0.0f;
    private float dragVelocity = 0.0f;

    MenuGalleryOverlay(Host host, int initialSelected) {
        this.host = host;
        this.galleryTarget = initialSelected;
        this.galleryPos.reset(initialSelected);
    }

    void reset(int selectedIdx) {
        this.galleryOpen = false;
        this.draggingGallery = false;
        this.didDrag = false;
        this.galleryAnim.reset(0.0f);
        this.backHover.reset(0.0f);
        this.applyHover.reset(0.0f);
        this.galleryTarget = selectedIdx;
        this.galleryPos.reset(selectedIdx);
    }

    boolean isOpen() {
        return galleryOpen;
    }

    boolean isDragging() {
        return draggingGallery;
    }

    float getAnimValue() {
        return galleryAnim.value;
    }

    void update(float dt) {
        galleryAnim.update(galleryOpen ? 1.0f : 0.0f, dt, 190.0f, 1.0f);
        if (draggingGallery) {
            galleryPos.update(galleryTarget, dt, 700.0f, 1.0f);
        } else {
            galleryPos.update(galleryTarget, dt, 170.0f, 0.78f);
        }
    }

    void drawOverlay(GuiGraphicsExtractor context, MenuLayoutCalculator layout, float mx, float my, float dt) {
        float open = MenuSpring.clamp01(galleryAnim.value);
        int count = MenuWallpapers.size();
        if (open <= 0.004f || count == 0) return;

        float k = layout.layoutK;
        float ease = MenuSpring.easeOutCubic(open);
        int accent = ThemeManager.getInstance().getCurrentTheme().getPrimaryColor();

        Render2DHelper.drawGradientRect(context, 0, layout.fixedH * 0.35f, layout.fixedW, layout.fixedH * 0.65f,
                0x00020409, ColorUtils.withAlpha(0xFF020409, Math.round(170.0f * open)));

        float pos = galleryPos.value;
        int centerIdx = MenuSpring.wrapIndex(Math.round(pos));
        MenuWallpapers.Wallpaper focused = MenuWallpapers.get(centerIdx);
        if (focused != null) {
            float titleSize = 15.0f * k;
            float tw = MenuSpring.optWidthMenu(focused.name(), titleSize);
            float titleY = layout.cardCenterY - MenuLayoutCalculator.CARD_H * k * 0.5f - 46.0f * k + (1.0f - ease) * 14.0f * k;
            int tCol = ColorUtils.rgba(255, 255, 255, Math.round(235.0f * open));
            MenuSpring.drawMenuText(context, focused.name(), layout.cardCenterX - tw * 0.5f, titleY, titleSize, tCol, true);
            if (centerIdx == MenuWallpapers.selectedIndex()) {
                float tagSize = 9.5f * k;
                float tagW = MenuSpring.optWidthMenu("Current", tagSize);
                int tagCol = ColorUtils.withAlpha(accent, Math.round(230.0f * open));
                MenuSpring.drawMenuText(context, "Current", layout.cardCenterX - tagW * 0.5f, titleY + titleSize + 5.0f * k, tagSize, tagCol, false);
            }
        }

        Integer[] order = new Integer[count];
        for (int i = 0; i < count; i++) order[i] = i;
        final float p = pos;
        Arrays.sort(order, (l, r) -> Float.compare(Math.abs(MenuSpring.wrapOffset(r, p)), Math.abs(MenuSpring.wrapOffset(l, p))));

        float spacing = MenuLayoutCalculator.CARD_SPACING * k;
        for (int idx : order) {
            float off = MenuSpring.wrapOffset(idx, p);
            float dist = Math.abs(off);
            if (dist > MenuLayoutCalculator.CARD_VISIBLE) continue;
            float focus = 1.0f - MenuSpring.clamp01(dist);

            float sc = (MenuLayoutCalculator.CARD_SIDE_SCALE + (1.0f - MenuLayoutCalculator.CARD_SIDE_SCALE) * focus) * (0.9f + 0.1f * ease);
            float cw = MenuLayoutCalculator.CARD_W * k * sc;
            float ch = MenuLayoutCalculator.CARD_H * k * sc;
            float offScaled = Math.signum(off) * (Math.min(dist, 1.0f) * spacing + Math.max(0.0f, dist - 1.0f) * spacing * 0.82f);
            float cx = layout.cardCenterX + offScaled * ease;
            float cy = layout.cardCenterY + (1.0f - ease) * 30.0f * k;
            float x = cx - cw * 0.5f;
            float y = cy - ch * 0.5f;
            float cAlpha = open * (0.45f + 0.55f * focus) * MenuSpring.clamp01((MenuLayoutCalculator.CARD_VISIBLE - dist) * 1.6f);
            if (cAlpha <= 0.01f || x > layout.fixedW || x + cw < 0.0f) continue;

            float radius = MenuLayoutCalculator.CARD_RADIUS * k * sc;
            Render2DHelper.drawGlow(context, x, y + 8.0f * k, cw, ch, 14.0f * k * (0.5f + 0.5f * focus),
                    ColorUtils.rgba(0, 0, 0, Math.round(140.0f * cAlpha)));

            MenuWallpapers.Wallpaper wp = MenuWallpapers.get(idx);
            if (wp != null && wp.panorama()) {
                Render2DHelper.drawGradientRoundedRectFloat(context, x, y, cw, ch, radius,
                        ColorUtils.rgba(26, 54, 93, Math.round(240.0f * cAlpha)),
                        ColorUtils.rgba(14, 23, 42, Math.round(245.0f * cAlpha)),
                        ColorUtils.rgba(14, 23, 42, Math.round(245.0f * cAlpha)),
                        ColorUtils.rgba(26, 54, 93, Math.round(240.0f * cAlpha)));
                float cubeSize = Math.min(cw, ch) * 0.42f;
                Render2DHelper.drawTextureFloat(context, TextureAssets.MENU_PANORAMA, cx - cubeSize * 0.5f, cy - cubeSize * 0.55f, cubeSize, cubeSize,
                        ColorUtils.rgba(255, 255, 255, Math.round(235.0f * cAlpha)));
                if (focus > 0.35f) {
                    float lblSz = 10.5f * k;
                    float lw = MenuSpring.optWidthMenu("3D Live Panorama", lblSz);
                    MenuSpring.drawMenuText(context, "3D Live Panorama", cx - lw * 0.5f, cy + cubeSize * 0.32f, lblSz,
                            ColorUtils.rgba(226, 232, 240, Math.round(220.0f * focus * cAlpha)), false);
                }
            } else if (wp != null) {
                float cardAspect = MenuLayoutCalculator.CARD_W / MenuLayoutCalculator.CARD_H;
                float u = 0.0f, v = 0.0f, uw = 1.0f, uh = 1.0f;
                if (cardAspect > wp.aspect()) {
                    uh = wp.aspect() / cardAspect;
                    v = (1.0f - uh) * 0.5f;
                } else {
                    uw = cardAspect / wp.aspect();
                    u = (1.0f - uw) * 0.5f;
                }
                Render2DHelper.drawRoundedCroppedTextureFloat(context, wp.image(), x, y, cw, ch, radius, u, v, uw, uh,
                        ColorUtils.rgba(255, 255, 255, Math.round(255.0f * cAlpha)));
            }

            float dim = 1.0f - focus;
            if (dim > 0.01f) {
                Render2DHelper.drawRoundedRectFloat(context, x, y, cw, ch, radius, ColorUtils.rgba(6, 9, 16, Math.round(120.0f * dim * cAlpha)));
            }
            boolean applied = idx == MenuWallpapers.selectedIndex();
            int edge = applied
                    ? ColorUtils.withAlpha(accent, Math.round(230.0f * cAlpha))
                    : ColorUtils.rgba(255, 255, 255, Math.round(50.0f * focus * cAlpha));
            Render2DHelper.drawRoundedOutlineFloat(context, x, y, cw, ch, radius, applied ? 1.2f : 0.6f, edge);
        }

        float w = MenuLayoutCalculator.ACTION_W * k;
        float h = MenuLayoutCalculator.ACTION_H * k;
        float y = layout.actionBtnY + (1.0f - ease) * 24.0f * k;
        float radius = MenuLayoutCalculator.ACTION_RADIUS * k;
        float lblSize = 12.5f * k;

        boolean backHov = galleryOpen && MenuSpring.isInside(mx, my, layout.backBtnX, layout.actionBtnY, w, h);
        boolean applyHov = galleryOpen && MenuSpring.isInside(mx, my, layout.applyBtnX, layout.actionBtnY, w, h);
        backHover.update(backHov ? 1.0f : 0.0f, dt, 300.0f, 0.6f);
        applyHover.update(applyHov ? 1.0f : 0.0f, dt, 300.0f, 0.6f);
        float bh = MenuSpring.clamp01(backHover.value);
        float ah = MenuSpring.clamp01(applyHover.value);

        Render2DHelper.drawBlurredRoundedRect(context, layout.backBtnX, y, w, h, radius, 0x380A0D16, open);
        Render2DHelper.drawRoundedRectFloat(context, layout.backBtnX, y, w, h, radius, MenuSpring.fadeColor(MenuSpring.mixColor(FILL_IDLE, FILL_HOVER, bh), open));
        Render2DHelper.drawRoundedOutlineFloat(context, layout.backBtnX, y, w, h, radius, 0.55f,
                MenuSpring.fadeColor(MenuSpring.mixColor(OUTLINE_IDLE, 0x44FFFFFF, bh), open));
        float bw = MenuSpring.optWidthMenu("Back", lblSize);
        MenuSpring.drawMenuText(context, "Back", layout.backBtnX + (w - bw) * 0.5f, y + (h - lblSize) * 0.5f, lblSize,
                MenuSpring.fadeColor(MenuSpring.mixColor(LABEL_IDLE, 0xFFFFFFFF, bh), open), false);

        boolean already = galleryIndex() == MenuWallpapers.selectedIndex();
        float enabled = already ? 0.45f : 1.0f;
        float ax = layout.applyBtnX - 2.0f * k * ah;
        float aw = w + 4.0f * k * ah;
        float ay = y - 1.0f * k * ah;
        float ah2 = h + 2.0f * k * ah;
        if (!already) {
            Render2DHelper.drawGlow(context, ax, ay + 3.0f * k, aw, ah2, (12.0f + 5.0f * ah) * k,
                    ColorUtils.withAlpha(accent, Math.round(110.0f * open)));
        }
        int applyFill = ColorUtils.withAlpha(MenuSpring.mixColor(accent, 0xFFFFFFFF, 0.12f * ah),
                Math.round((already ? 70.0f : 215.0f + 25.0f * ah) * open));
        Render2DHelper.drawRoundedRectFloat(context, ax, ay, aw, ah2, radius, applyFill);
        String applyText = already ? "Applied" : "Apply";
        float pw = MenuSpring.optWidthMenu(applyText, lblSize);
        MenuSpring.drawMenuText(context, applyText, layout.applyBtnX + (w - pw) * 0.5f, y + (h - lblSize) * 0.5f, lblSize,
                ColorUtils.rgba(255, 255, 255, Math.round(255.0f * enabled * open)), false);

        float dotGap = 14.0f * k;
        float dot = 5.0f * k;
        float x0 = layout.cardCenterX - ((count - 1) * dotGap + dot) * 0.5f;
        float dotsY = layout.actionBtnY + h + 26.0f * k;
        for (int i = 0; i < count; i++) {
            float near = 1.0f - MenuSpring.clamp01(Math.abs(MenuSpring.wrapOffset(i, pos)));
            float sz = dot * (1.0f + 0.4f * near);
            int a = Math.round((90.0f + 150.0f * near) * open);
            Render2DHelper.drawRoundedRectFloat(context,
                    x0 + i * dotGap - (sz - dot) * 0.5f, dotsY - (sz - dot) * 0.5f,
                    sz, sz, sz * 0.5f, ColorUtils.rgba(255, 255, 255, a));
        }
    }

    boolean mouseClicked(MenuLayoutCalculator layout, float mx, float my) {
        float k = layout.layoutK;
        float w = MenuLayoutCalculator.ACTION_W * k;
        float h = MenuLayoutCalculator.ACTION_H * k;
        if (MenuSpring.isInside(mx, my, layout.backBtnX, layout.actionBtnY, w, h)) {
            host.playClick();
            galleryOpen = false;
            return true;
        }
        if (MenuSpring.isInside(mx, my, layout.applyBtnX, layout.actionBtnY, w, h)) {
            int targetIdx = galleryIndex();
            if (targetIdx != MenuWallpapers.selectedIndex()) {
                host.playClick();
                host.showWallpaper(targetIdx);
                MenuWallpapers.select(targetIdx);
            }
            galleryOpen = false;
            return true;
        }
        float cardBand = MenuLayoutCalculator.CARD_H * k + 40.0f * k;
        if (my >= layout.cardCenterY - cardBand * 0.5f && my <= layout.cardCenterY + cardBand * 0.5f) {
            draggingGallery = true;
            didDrag = false;
            dragStartX = mx;
            dragLastX = mx;
            dragStartTarget = galleryTarget;
            dragVelocity = 0.0f;
            return true;
        }
        return true;
    }

    void mouseDragged(MenuLayoutCalculator layout, float mx) {
        float spacing = Math.max(40.0f, MenuLayoutCalculator.CARD_SPACING * layout.layoutK);
        if (!didDrag && Math.abs(mx - dragStartX) > MenuLayoutCalculator.DRAG_THRESHOLD) didDrag = true;
        if (didDrag) {
            dragVelocity = (dragLastX - mx) / spacing;
            dragLastX = mx;
            galleryTarget = dragStartTarget - (mx - dragStartX) / spacing;
            host.showWallpaper(galleryIndex());
        }
    }

    void mouseReleased(MenuLayoutCalculator layout, float mx, float my) {
        draggingGallery = false;
        if (didDrag) {
            galleryTarget = Math.round(galleryTarget + MenuSpring.clamp(dragVelocity * 6.0f, -1.5f, 1.5f));
            host.showWallpaper(galleryIndex());
        } else {
            int hit = findCardAt(layout, mx, my);
            if (hit >= 0) {
                host.playClick();
                galleryTarget = hit;
                host.showWallpaper(galleryIndex());
            }
        }
        didDrag = false;
    }

    void mouseScrolled(double horizontalAmount, double verticalAmount) {
        double amount = Math.abs(horizontalAmount) > Math.abs(verticalAmount) ? horizontalAmount : -verticalAmount;
        if (amount != 0.0) {
            galleryTarget = Math.round(galleryTarget) + (amount > 0.0 ? 1 : -1);
            host.showWallpaper(galleryIndex());
        }
    }

    void keyPressed(int key) {
        switch (key) {
            case InputConstants.KEY_ESCAPE -> galleryOpen = false;
            case InputConstants.KEY_RETURN -> {
                int idx = galleryIndex();
                if (idx != MenuWallpapers.selectedIndex()) {
                    host.showWallpaper(idx);
                    MenuWallpapers.select(idx);
                }
                galleryOpen = false;
            }
            case InputConstants.KEY_LEFT, InputConstants.KEY_A -> {
                galleryTarget = Math.round(galleryTarget) - 1;
                host.showWallpaper(galleryIndex());
            }
            case InputConstants.KEY_RIGHT, InputConstants.KEY_D -> {
                galleryTarget = Math.round(galleryTarget) + 1;
                host.showWallpaper(galleryIndex());
            }
            default -> {
            }
        }
    }

    private int findCardAt(MenuLayoutCalculator layout, float mx, float my) {
        int count = MenuWallpapers.size();
        float k = layout.layoutK;
        float pos = galleryPos.value;
        float spacing = MenuLayoutCalculator.CARD_SPACING * k;
        for (int i = 0; i < count; i++) {
            float off = MenuSpring.wrapOffset(i, pos);
            float dist = Math.abs(off);
            if (dist > MenuLayoutCalculator.CARD_VISIBLE) continue;
            float focus = 1.0f - MenuSpring.clamp01(dist);
            float sc = MenuLayoutCalculator.CARD_SIDE_SCALE + (1.0f - MenuLayoutCalculator.CARD_SIDE_SCALE) * focus;
            float offScaled = Math.signum(off) * (Math.min(dist, 1.0f) * spacing + Math.max(0.0f, dist - 1.0f) * spacing * 0.82f);
            float w = MenuLayoutCalculator.CARD_W * k * sc;
            float h = MenuLayoutCalculator.CARD_H * k * sc;
            if (MenuSpring.isInside(mx, my, layout.cardCenterX + offScaled - w * 0.5f, layout.cardCenterY - h * 0.5f, w, h)) {
                return Math.round(pos + off);
            }
        }
        return -1;
    }

    private int galleryIndex() {
        return MenuSpring.wrapIndex(Math.round(galleryTarget));
    }
}
