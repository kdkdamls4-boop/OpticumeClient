package dev.opticumeclient.client.ui.menu;

import dev.opticumeclient.OpticumeClient;
import dev.opticumeclient.client.render.ColorUtils;
import dev.opticumeclient.client.render.Render2DHelper;
import dev.opticumeclient.client.render.TextureAssets;
import dev.opticumeclient.client.render.ThemeManager;
import dev.opticumeclient.client.render.font.OpticumeFonts;
import dev.opticumeclient.client.services.network.ProxyManager;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.core.UUIDUtil;
import org.joml.Matrix3x2f;
import org.joml.Matrix3x2fStack;

import java.util.Arrays;
import java.util.UUID;

/**
 * Desire Center / Side / Split Dock view renderer and hit-handler for {@link OpticumeMainMenuScreen}.
 */
final class DesireMenuView {
    interface Host {
        void playClick();
        void onButtonTriggered(int index);
        void openAltScreen();
        void openGalleryScreen();
        void openProxyScreen();
        void onOsuLazerSelected();
        String getPlayerName();
        String getWorldsHint();
        String getServersHint();
        boolean isGalleryOpen();
        boolean hasPendingAction();
        int getWallpaperShown();
    }

    private static final float WELCOME_START = 0.12f;
    private static final float WELCOME_STAGGER = 0.045f;
    private static final float WELCOME_DUR = 0.75f;
    private static final float NAME_START = 0.55f;
    private static final float NAME_DUR = 0.70f;
    private static final float BUTTON_START = 0.32f;
    private static final float BUTTON_STAGGER = 0.065f;
    private static final float BUTTON_DUR = 0.85f;
    private static final float GALLERY_BTN_START = BUTTON_START + MenuLayoutCalculator.BUTTON_COUNT * BUTTON_STAGGER;
    private static final float SHEEN_DUR = 0.65f;

    private static final int FILL_IDLE = 0x12FFFFFF;
    private static final int FILL_HOVER = 0x20FFFFFF;
    private static final int OUTLINE_IDLE = 0x0AFFFFFF;
    private static final int ICON_IDLE = 0x7BFFFFFF;
    private static final int LABEL_IDLE = 0xB8FFFFFF;

    private static final int MOTE_COUNT = 26;
    private static final String CLIENT_VER_LABEL = FabricLoader.getInstance()
            .getModContainer(OpticumeClient.MOD_ID)
            .map(c -> "Opticume " + c.getMetadata().getVersion().getFriendlyString())
            .orElse("Opticume · MC 26.3");

    private final Host host;
    private final MenuSpring[] hover = MenuSpring.array(MenuLayoutCalculator.BUTTON_COUNT);
    private final MenuSpring[] press = MenuSpring.array(MenuLayoutCalculator.BUTTON_COUNT);
    private final boolean[] wasHovered = new boolean[MenuLayoutCalculator.BUTTON_COUNT];
    private final float[] sheen = new float[MenuLayoutCalculator.BUTTON_COUNT];

    private final MenuSpring galleryBtnHover = new MenuSpring();
    private final MenuSpring orbHover = new MenuSpring();
    private final MenuSpring stackExpand = new MenuSpring();
    private boolean stackExpanded = true;
    private boolean stylePopoverOpen = false;
    private float stylePopoverAnim = 0.0f;

    private final float[] moteX = new float[MOTE_COUNT];
    private final float[] moteY = new float[MOTE_COUNT];
    private final float[] moteR = new float[MOTE_COUNT];
    private final float[] moteVy = new float[MOTE_COUNT];
    private final float[] moteAlpha = new float[MOTE_COUNT];

    DesireMenuView(Host host) {
        this.host = host;
        initMotes();
    }

    private void initMotes() {
        long seed = 0x5EEDCAFE1234L;
        for (int i = 0; i < MOTE_COUNT; i++) {
            seed = seed * 6364136223846793005L + 1442695040888963407L;
            moteX[i] = ((seed >>> 32) & 0xFFFF) / 65535.0f;
            seed = seed * 6364136223846793005L + 1442695040888963407L;
            moteY[i] = ((seed >>> 32) & 0xFFFF) / 65535.0f;
            moteR[i] = 1.2f + ((i * 7) % 11) * 0.24f;
            moteVy[i] = 0.015f + ((i * 5) % 9) * 0.004f;
            moteAlpha[i] = 0.09f + ((i * 3) % 7) * 0.025f;
        }
    }

    void reset() {
        Arrays.fill(this.sheen, 1.0f);
        for (int i = 0; i < MenuLayoutCalculator.BUTTON_COUNT; i++) {
            hover[i].reset(0.0f);
            press[i].reset(0.0f);
            wasHovered[i] = false;
        }
        this.galleryBtnHover.reset(0.0f);
        this.orbHover.reset(0.0f);
        this.stackExpanded = true;
        this.stackExpand.reset(1.0f);
        this.stylePopoverOpen = false;
        this.stylePopoverAnim = 0.0f;
    }

    void updateModeState(MenuLayoutPreferences.MenuLayoutMode activeMode, float dt) {
        boolean isOsuLazer = activeMode == MenuLayoutPreferences.MenuLayoutMode.OSU_LAZER;
        boolean orbAvailable = !isOsuLazer
                && activeMode != MenuLayoutPreferences.MenuLayoutMode.DESIRE_CENTER
                && MenuLayoutPreferences.isPulseLogoEnabled();
        if (!orbAvailable) {
            stackExpanded = true;
        }
        stackExpand.update((!orbAvailable || stackExpanded) ? 1.0f : 0.0f, dt, 220.0f, 0.78f);
        stylePopoverAnim += ((stylePopoverOpen ? 1.0f : 0.0f) - stylePopoverAnim) * (1.0f - (float) Math.exp(-16.0f * dt));
    }

    void drawFloatingMotes(GuiGraphicsExtractor context, MenuLayoutCalculator layout, float dt, float beat, float alpha) {
        float speedBoost = 1.0f + beat * 1.4f;
        for (int i = 0; i < MOTE_COUNT; i++) {
            moteY[i] -= moteVy[i] * dt * speedBoost;
            if (moteY[i] < -0.04f) {
                moteY[i] = 1.04f;
                moteX[i] = (moteX[i] + 0.37f) % 1.0f;
            }
            float px = moteX[i] * layout.fixedW;
            float py = moteY[i] * layout.fixedH;
            float r = moteR[i] * layout.uiScale * (1.0f + beat * 0.2f);
            int a = Math.round(255.0f * (moteAlpha[i] + beat * 0.06f) * alpha);
            if (a > 2) {
                Render2DHelper.drawRoundedRectFloat(context, px - r, py - r, r * 2.0f, r * 2.0f, r, ColorUtils.rgba(255, 255, 255, a));
            }
        }
    }

    void renderNonLazerView(GuiGraphicsExtractor context, MenuLayoutCalculator layout, MenuMusicWidget musicWidget,
                            MenuLayoutPreferences.MenuLayoutMode mode, float mx, float my, float dt, float time, float beat, float menuFade) {
        if (mode != MenuLayoutPreferences.MenuLayoutMode.DESIRE_CENTER) {
            drawFloatingMotes(context, layout, dt, beat, menuFade);
        }
        if (mode == MenuLayoutPreferences.MenuLayoutMode.DESIRE_CENTER) {
            drawWelcome(context, layout, time, menuFade);
        } else if (MenuLayoutPreferences.isPulseLogoEnabled()) {
            drawPulseOrb(context, layout, mx, my, dt, time, beat, menuFade);
        } else {
            drawSideScriptWordmark(context, layout, mode, time, menuFade);
        }
        if (mode == MenuLayoutPreferences.MenuLayoutMode.SPLIT) {
            drawSplitLeftDock(context, layout, mx, my, menuFade);
        }
        drawButtons(context, layout, mx, my, dt, time, menuFade, mode);
        if (mode != MenuLayoutPreferences.MenuLayoutMode.SPLIT) {
            drawGalleryButton(context, layout, mx, my, dt, time, menuFade, mode);
        }
        if (mode != MenuLayoutPreferences.MenuLayoutMode.DESIRE_CENTER) {
            if (MenuLayoutPreferences.isMusicWidgetEnabled()) {
                float mX = (mode == MenuLayoutPreferences.MenuLayoutMode.OSU_LEFT)
                        ? (layout.fixedW - 12.0f * layout.uiScale - 190.0f * layout.uiScale)
                        : (12.0f * layout.uiScale);
                musicWidget.updateAndRender(context, mX, 12.0f * layout.uiScale, layout.uiScale, mx, my, dt, menuFade);
            }
            if (mode != MenuLayoutPreferences.MenuLayoutMode.SPLIT) {
                drawProfileCornerPill(context, layout, mx, my, menuFade);
            }
        }
    }

    private void drawWelcome(GuiGraphicsExtractor context, MenuLayoutCalculator layout, float time, float menuFade) {
        float u = layout.uiScale;
        float centerX = layout.buttonX + layout.columnW * 0.5f;
        float nameY = layout.buttonY[0] - MenuLayoutCalculator.NAME_OFFSET * u;
        float wSize = MenuLayoutCalculator.WELCOME_SIZE * u;
        String title = "Welcome!";

        float titleW = OpticumeFonts.getDirectWidth(OpticumeFonts.KEY_ETERNAL_HEAVEN, title, wSize);
        boolean fallback = titleW <= 0.0f;
        if (fallback) {
            titleW = Render2DHelper.getTextWidth(title, 1.85f * u);
        }

        float titleX = centerX - titleW * 0.5f;
        float titleY = nameY - MenuLayoutCalculator.WELCOME_GAP * u
                + (float) Math.sin(time * 1.15f) * 1.4f * u * MenuSpring.smoothstep(MenuSpring.clamp01(time - 1.2f));
        Matrix3x2fStack pose = context.pose();

        for (int c = 0; c < title.length(); c++) {
            float p = MenuSpring.clamp01((time - WELCOME_START - c * WELCOME_STAGGER) / WELCOME_DUR);
            if (p <= 0.0f) continue;

            String ch = title.substring(c, c + 1);
            float chW = fallback
                    ? Render2DHelper.getTextWidth(ch, 1.85f * u)
                    : OpticumeFonts.getDirectWidth(OpticumeFonts.KEY_ETERNAL_HEAVEN, ch, wSize);
            float chX = titleX + (fallback
                    ? Render2DHelper.getTextWidth(title.substring(0, c + 1), 1.85f * u)
                    : OpticumeFonts.getDirectWidth(OpticumeFonts.KEY_ETERNAL_HEAVEN, title.substring(0, c + 1), wSize)) - chW;
            float rise = (1.0f - MenuSpring.easeOutBack(p, 2.2f)) * 18.0f * u;
            float sc = 0.6f + 0.4f * MenuSpring.easeOutBack(p, 1.6f);
            int a = Math.round(255.0f * MenuSpring.easeOutCubic(MenuSpring.clamp01(p * 1.8f)) * menuFade);
            int col = ColorUtils.rgba(247, 247, 252, a);

            float pivotX = chX + chW * 0.5f;
            float pivotY = titleY + wSize * 0.6f;
            pose.pushMatrix();
            pose.translate(pivotX, pivotY + rise);
            pose.scale(sc, sc);
            pose.translate(-pivotX, -pivotY);
            if (!OpticumeFonts.drawDirect(context, OpticumeFonts.KEY_ETERNAL_HEAVEN, ch, chX, titleY, wSize, col)) {
                Render2DHelper.drawScaledText(context, ch, chX, titleY + 12.0f * u, col, 1.85f * u, true);
            }
            pose.popMatrix();
        }

        float np = MenuSpring.clamp01((time - NAME_START) / NAME_DUR);
        if (np <= 0.0f) return;
        float ne = MenuSpring.easeOutExpo(np);
        int na = Math.round(255.0f * MenuSpring.easeOutCubic(np) * menuFade);
        if (na <= 2) return;

        String username = host.getPlayerName();
        float nSize = MenuLayoutCalculator.NAME_SIZE * u;
        float nOffsetY = (1.0f - ne) * 8.0f * u;
        int c1 = ColorUtils.withAlpha(ThemeManager.getInstance().getCurrentTheme().getPrimaryColor(), na);
        int c2 = ColorUtils.withAlpha(ThemeManager.getInstance().getCurrentTheme().getSecondaryColor(), na);

        float nameW = OpticumeFonts.getDirectWidth(OpticumeFonts.KEY_DREAMLINE_SF, username, nSize);
        if (nameW > 0.0f) {
            OpticumeFonts.drawDirectGradient(
                    context, OpticumeFonts.KEY_DREAMLINE_SF, username,
                    centerX - nameW * 0.5f, nameY + nOffsetY, nSize,
                    c1, c2, Math.max(1.1f, nameW * 0.25f), 3000L, false
            );
        } else {
            float fw = Render2DHelper.getTextWidth(username, 0.9f * u);
            Render2DHelper.drawScaledText(context, username, centerX - fw * 0.5f, nameY + nOffsetY, c1, 0.9f * u, true);
        }
    }

    private float getMainButtonEnter(int idx, float time) {
        return MenuSpring.clamp01((time - BUTTON_START - idx * BUTTON_STAGGER) / BUTTON_DUR);
    }

    private boolean isMainButtonInteractive(int idx, float time) {
        return !host.isGalleryOpen() && !host.hasPendingAction() && stackExpand.value > 0.45f && getMainButtonEnter(idx, time) > 0.4f;
    }

    private float getGalleryButtonEnter(float time) {
        return MenuSpring.clamp01((time - GALLERY_BTN_START) / BUTTON_DUR);
    }

    private boolean isGalleryButtonInteractive(float time) {
        return !host.isGalleryOpen() && !host.hasPendingAction() && stackExpand.value > 0.45f
                && MenuWallpapers.size() > 0 && getGalleryButtonEnter(time) > 0.4f;
    }

    private void drawPulseOrb(GuiGraphicsExtractor context, MenuLayoutCalculator layout, float mx, float my, float dt, float time, float beat, float alpha) {
        float u = layout.uiScale;
        boolean hov = !host.isGalleryOpen() && !host.hasPendingAction()
                && Math.hypot(mx - layout.orbCx, my - layout.orbCy) <= layout.orbRadius * 1.08f;
        orbHover.update(hov ? 1.0f : 0.0f, dt, 240.0f, 0.65f);
        float hv = MenuSpring.clamp01(orbHover.value);

        int accent1 = ThemeManager.getInstance().getCurrentTheme().getPrimaryColor();
        int accent2 = ThemeManager.getInstance().getCurrentTheme().getSecondaryColor();

        float pulseScale = 1.0f + beat * 0.055f + hv * 0.045f;
        float r = layout.orbRadius * pulseScale;
        float x = layout.orbCx - r;
        float y = layout.orbCy - r;
        float d = r * 2.0f;

        Render2DHelper.drawGlow(context, x, y, d, d, 18.0f * u,
                ColorUtils.withAlpha(accent1, Math.round((55.0f + beat * 45.0f + hv * 55.0f) * alpha)));

        float ringExtra = (beat * 7.5f + hv * 3.0f) * u;
        Render2DHelper.drawRoundedOutlineFloat(context, x - ringExtra, y - ringExtra, d + ringExtra * 2.0f, d + ringExtra * 2.0f,
                r + ringExtra, 0.7f, ColorUtils.withAlpha(accent2, Math.round((38.0f + beat * 85.0f + hv * 60.0f) * alpha)));

        Render2DHelper.drawBlurredRoundedRect(context, x, y, d, d, r, 0x140A0E18, alpha);
        Render2DHelper.drawRoundedRectFloat(context, x, y, d, d, r,
                ColorUtils.withAlpha(0xFFFFFFFF, Math.round((16.0f + hv * 12.0f) * alpha)));
        Render2DHelper.drawGradientRoundedRectFloat(context, x, y, d, d, r,
                ColorUtils.withAlpha(accent1, Math.round((26.0f + hv * 24.0f) * alpha)),
                ColorUtils.withAlpha(accent2, Math.round((18.0f + hv * 18.0f) * alpha)),
                ColorUtils.withAlpha(accent2, Math.round((12.0f + hv * 14.0f) * alpha)),
                ColorUtils.withAlpha(accent1, Math.round((20.0f + hv * 20.0f) * alpha)));

        int rimCol = ColorUtils.interpolateColor(
                ColorUtils.withAlpha(0xFFFFFFFF, Math.round(78.0f * alpha)),
                ColorUtils.withAlpha(accent1, Math.round(215.0f * alpha)),
                Math.max(hv, beat * 0.5f));
        Render2DHelper.drawRoundedOutlineFloat(context, x, y, d, d, r, 0.85f + 0.4f * hv, rimCol);

        float scriptSz = 24.5f * u * pulseScale;
        float tw = OpticumeButtonStyle.getScriptTextWidth("Opticume", scriptSz);
        OpticumeButtonStyle.drawScriptTitle(context, "Opticume", layout.orbCx - tw * 0.5f, layout.orbCy - scriptSz * 0.62f,
                scriptSz, alpha, time, true);

        String sub = stackExpanded ? "26.3 · Vulkan" : "Click to Open";
        OpticumeButtonStyle.drawUiCenteredText(context, sub, layout.orbCx, layout.orbCy + 11.0f * u * pulseScale, 5.6f * u,
                ColorUtils.rgba(235, 240, 250, Math.round((185.0f + hv * 60.0f) * alpha)), true);
    }

    private void drawSideScriptWordmark(GuiGraphicsExtractor context, MenuLayoutCalculator layout, MenuLayoutPreferences.MenuLayoutMode mode, float time, float alpha) {
        float wx = (mode == MenuLayoutPreferences.MenuLayoutMode.OSU_LEFT)
                ? (layout.fixedW * 0.72f)
                : (layout.fixedW * 0.27f);
        float wy = layout.fixedH * 0.44f;
        float sz = 36.0f * layout.uiScale;
        float tw = OpticumeButtonStyle.getScriptTextWidth("Opticume", sz);
        OpticumeButtonStyle.drawScriptTitle(context, "Opticume", wx - tw * 0.5f, wy, sz, alpha, time, true);
    }

    private void drawButtons(GuiGraphicsExtractor context, MenuLayoutCalculator layout, float mx, float my, float dt, float time, float menuFade, MenuLayoutPreferences.MenuLayoutMode mode) {
        float exp = MenuSpring.clamp01(stackExpand.value);
        if (exp <= 0.02f) return;

        float k = layout.layoutK;
        float u = layout.uiScale;
        int accent = ThemeManager.getInstance().getCurrentTheme().getPrimaryColor();
        Matrix3x2fStack pose = context.pose();
        boolean isSide = mode != MenuLayoutPreferences.MenuLayoutMode.DESIRE_CENTER;
        float slant = layout.getActiveSlant(mode);

        for (int i = 0; i < MenuLayoutCalculator.BUTTON_COUNT; i++) {
            float p = getMainButtonEnter(i, time);
            if (p <= 0.0f) continue;
            float alpha = MenuSpring.easeOutCubic(MenuSpring.clamp01(p * 1.7f)) * menuFade * exp;
            if (alpha <= 0.004f) continue;

            float enter = MenuSpring.easeOutBack(p, 1.5f);
            float[] rect = layout.computeButtonRect(i, mode, exp, enter, hover[i].value);
            float curX = rect[0];
            float y = rect[1];
            float curW = rect[2];
            float h = rect[3];

            boolean hovered = isMainButtonInteractive(i, time) && layout.isInsideSlanted(mx, my, curX, y, curW, h, slant);
            if (hovered && !wasHovered[i]) sheen[i] = 0.0f;
            wasHovered[i] = hovered;
            sheen[i] = Math.min(1.0f, sheen[i] + dt / SHEEN_DUR);

            hover[i].update(hovered ? 1.0f : 0.0f, dt, 260.0f, 0.62f);
            press[i].update(0.0f, dt, 420.0f, 0.5f);
            float hv = MenuSpring.clamp01(hover[i].value);

            float scale = (0.9f + 0.1f * enter) * (isSide ? 1.0f : (1.0f + 0.035f * hover[i].value)) * (1.0f - 0.05f * press[i].value);
            float cx = curX + curW * 0.5f;
            float cy = y + h * 0.5f + (isSide ? 0.0f : (1.0f - enter) * 26.0f * k);
            float radius = isSide ? (8.5f * u) : (MenuLayoutCalculator.BUTTON_RADIUS * k);

            if (hv > 0.01f) {
                Render2DHelper.drawGlow(context, curX, y + 1.5f * u * hv, curW, h, 10.0f * u,
                        ColorUtils.withAlpha(accent, Math.round(58.0f * hv * alpha)));
            }

            pose.pushMatrix();
            pose.translate(cx, cy);
            pose.scale(scale, scale);
            if (Math.abs(slant) > 0.001f) {
                pose.mul(new Matrix3x2f(1.0f, 0.0f, slant, 1.0f, 0.0f, 0.0f));
            }
            pose.translate(-(curX + curW * 0.5f), -(y + h * 0.5f));

            Render2DHelper.drawBlurredRoundedRect(context, curX, y, curW, h, radius, isSide ? 0x120A0E18 : 0x200A0D16, alpha);
            int fill = MenuSpring.fadeColor(MenuSpring.mixColor(FILL_IDLE, FILL_HOVER, hv), alpha);
            Render2DHelper.drawRoundedRectFloat(context, curX, y, curW, h, radius, fill);

            int borderCol = MenuSpring.fadeColor(MenuSpring.mixColor(OUTLINE_IDLE, ColorUtils.withAlpha(accent, 130), hv), alpha);
            Render2DHelper.drawRoundedOutlineFloat(context, curX, y, curW, h, radius, 0.5f + 0.35f * hv, borderCol);

            if (isSide && hv > 0.02f) {
                float barH = Math.max(4.0f, (h - 8.0f * u) * hv);
                float barX = (mode == MenuLayoutPreferences.MenuLayoutMode.OSU_LEFT) ? (curX + curW - 3.5f * u) : (curX + 2.0f * u);
                Render2DHelper.drawRoundedRectFloat(context, barX, y + (h - barH) * 0.5f, 1.8f * u, barH, 1.0f * u,
                        ColorUtils.withAlpha(accent, Math.round(235.0f * hv * alpha)));
            }

            if (sheen[i] < 1.0f) {
                OpticumeButtonStyle.drawSheen(context, curX, y, curW, h, sheen[i], alpha);
            }
            pose.popMatrix();

            pose.pushMatrix();
            pose.translate(cx, cy);
            pose.scale(scale, scale);
            pose.translate(-(curX + curW * 0.5f), -(y + h * 0.5f));

            float iconSize = MenuLayoutCalculator.ICON_SIZE * k;
            float iconX = curX + (isSide ? 11.0f * u : MenuLayoutCalculator.ICON_X * k) + 3.0f * u * hv;
            float iconY = y + (h - iconSize) * 0.5f;
            int iconCol = MenuSpring.fadeColor(MenuSpring.mixColor(ICON_IDLE, ColorUtils.withAlpha(accent, 255), hv), alpha);
            Render2DHelper.drawTextureFloat(context, MenuLayoutCalculator.BUTTON_ICONS[i], iconX, iconY, iconSize, iconSize, iconCol);

            float lblSize = MenuLayoutCalculator.LABEL_SIZE * k;
            int lblCol = MenuSpring.fadeColor(MenuSpring.mixColor(LABEL_IDLE, 0xFFFFFFFF, hv), alpha);
            if (isSide) {
                float lblX = iconX + iconSize + 8.0f * u;
                float lblY = y + (h - lblSize) * 0.5f;
                MenuSpring.drawMenuText(context, MenuLayoutCalculator.BUTTON_TITLES[i], lblX, lblY, lblSize, lblCol, true);

                String hint = i == 0 ? host.getWorldsHint() : (i == 1 ? host.getServersHint() : "");
                float rightPad = 10.0f * u;
                if (hv > 0.08f) {
                    OpticumeButtonStyle.drawUiText(context, ">", curX + curW - rightPad - 3.0f * u * (1.0f - hv),
                            y + (h - 7.0f * u) * 0.5f, 7.2f * u, ColorUtils.withAlpha(accent, Math.round(235.0f * hv * alpha)), false);
                    rightPad += 9.0f * u;
                }
                if (hint != null && !hint.isEmpty()) {
                    float hw = OpticumeButtonStyle.getUiTextWidth(hint, 5.6f * u);
                    OpticumeButtonStyle.drawUiText(context, hint, curX + curW - rightPad - hw,
                            y + (h - 5.6f * u) * 0.5f, 5.6f * u, ColorUtils.rgba(215, 224, 240, Math.round((130.0f + 90.0f * hv) * alpha)), false);
                }
            } else {
                float lblW = MenuSpring.optWidthMenu(MenuLayoutCalculator.BUTTON_TITLES[i], lblSize);
                float lblX = curX + (curW - lblW) * 0.5f;
                float lblY = y + (h - lblSize) * 0.5f;
                MenuSpring.drawMenuText(context, MenuLayoutCalculator.BUTTON_TITLES[i], lblX, lblY, lblSize, lblCol, true);
            }

            pose.popMatrix();
        }
    }

    private void drawGalleryButton(GuiGraphicsExtractor context, MenuLayoutCalculator layout, float mx, float my, float dt, float time, float menuFade, MenuLayoutPreferences.MenuLayoutMode mode) {
        if (MenuWallpapers.size() <= 0) return;
        float exp = MenuSpring.clamp01(stackExpand.value);
        if (exp <= 0.02f) return;

        float k = layout.layoutK;
        float u = layout.uiScale;
        float p = getGalleryButtonEnter(time);
        if (p <= 0.0f) return;
        float alpha = MenuSpring.easeOutCubic(MenuSpring.clamp01(p * 1.7f)) * menuFade * exp;
        if (alpha <= 0.004f) return;

        float enter = MenuSpring.easeOutBack(p, 1.4f);
        float w = layout.animGalW;
        float h = layout.animGalH;
        float slideDir = (mode == MenuLayoutPreferences.MenuLayoutMode.OSU_LEFT) ? 1.0f : -1.0f;
        float gx = layout.animGalX + (mode == MenuLayoutPreferences.MenuLayoutMode.DESIRE_CENTER ? 0.0f : (-slideDir * (1.0f - exp) * 55.0f * u));
        float gy = layout.animGalY;

        boolean hovered = isGalleryButtonInteractive(time) && MenuSpring.isInside(mx, my, gx, gy, w, h);
        galleryBtnHover.update(hovered ? 1.0f : 0.0f, dt, 260.0f, 0.62f);
        float hv = MenuSpring.clamp01(galleryBtnHover.value);

        float sc = (0.9f + 0.1f * enter) * (1.0f + 0.04f * galleryBtnHover.value);
        float cx = gx + w * 0.5f;
        float cy = gy + h * 0.5f + (1.0f - enter) * 20.0f * k;
        float sw = w * sc;
        float sh = h * sc;
        float x = cx - sw * 0.5f;
        float y = cy - sh * 0.5f;
        float rad = sh * 0.5f;
        int accent = ThemeManager.getInstance().getCurrentTheme().getPrimaryColor();

        if (hv > 0.01f) {
            Render2DHelper.drawGlow(context, x, y + 2.0f * k * hv, sw, sh, 10.0f * k,
                    ColorUtils.withAlpha(accent, Math.round(65.0f * hv * alpha)));
        }

        Render2DHelper.drawBlurredRoundedRect(context, x, y, sw, sh, rad, 0x160A0E18, alpha);
        Render2DHelper.drawRoundedRectFloat(context, x, y, sw, sh, rad, MenuSpring.fadeColor(MenuSpring.mixColor(FILL_IDLE, FILL_HOVER, hv), alpha));
        Render2DHelper.drawRoundedOutlineFloat(context, x, y, sw, sh, rad, 0.45f + 0.35f * hv,
                MenuSpring.fadeColor(MenuSpring.mixColor(OUTLINE_IDLE, ColorUtils.withAlpha(accent, 90), hv), alpha));

        float thumb = sh - 10.0f * k;
        float tx = x + (sh - thumb) * 0.5f;
        float ty = y + (sh - thumb) * 0.5f;
        MenuWallpapers.Wallpaper wp = MenuWallpapers.selected();
        if (wp != null) {
            if (wp.panorama()) {
                int tint = ColorUtils.withAlpha(accent, Math.round(230.0f * alpha));
                Render2DHelper.drawTextureFloat(context, TextureAssets.MENU_PANORAMA, tx, ty, thumb, thumb, tint);
            } else {
                Render2DHelper.drawRoundedTextureFloat(context, wp.preview(), tx, ty, thumb, thumb,
                        Math.min(4.0f * k, thumb * 0.25f),
                        ColorUtils.rgba(255, 255, 255, Math.round(255.0f * alpha)));
            }
        }

        float lblSize = 12.0f * k;
        String label = mode == MenuLayoutPreferences.MenuLayoutMode.DESIRE_CENTER ? "Gallery" : ("Gallery · " + MenuWallpapers.size());
        float lw = MenuSpring.optWidthMenu(label, lblSize);
        float lx = tx + thumb + (x + sw - tx - thumb - lw) * 0.5f - 1.0f * k;
        int lblCol = MenuSpring.fadeColor(MenuSpring.mixColor(LABEL_IDLE, 0xFFFFFFFF, hv), alpha);
        MenuSpring.drawMenuText(context, label, lx, y + (sh - lblSize) * 0.5f, lblSize, lblCol, true);
    }

    private void drawSplitLeftDock(GuiGraphicsExtractor context, MenuLayoutCalculator layout, float mx, float my, float alpha) {
        float u = layout.uiScale;
        int accent = ThemeManager.getInstance().getCurrentTheme().getPrimaryColor();
        String playerName = host.getPlayerName();
        UUID uuid = UUIDUtil.createOfflinePlayerUUID(playerName);

        boolean altHov = !host.isGalleryOpen() && MenuSpring.isInside(mx, my, layout.dockX, layout.dockAltY, layout.dockW, layout.dockAltH);
        drawDockCardShell(context, layout.dockX, layout.dockAltY, layout.dockW, layout.dockAltH, 9.0f * u, altHov, accent, alpha);
        int headSz = Math.max(12, Math.round(22.0f * u));
        Render2DHelper.drawPlayerHeadByUuid(context, uuid, Math.round(layout.dockX + 8.0f * u), Math.round(layout.dockAltY + (layout.dockAltH - headSz) * 0.5f), headSz, alpha);
        OpticumeButtonStyle.drawUiText(context, "ACTIVE ACCOUNT", layout.dockX + 12.0f * u + headSz, layout.dockAltY + 8.0f * u, 5.0f * u,
                ColorUtils.withAlpha(accent, Math.round(230.0f * alpha)), false);
        String trimmedName = OpticumeButtonStyle.trimUiText(playerName, Math.max(24.0f, layout.dockW - (18.0f * u + headSz)), 7.2f * u);
        OpticumeButtonStyle.drawUiText(context, trimmedName, layout.dockX + 12.0f * u + headSz, layout.dockAltY + 18.0f * u, 7.2f * u,
                ColorUtils.rgba(255, 255, 255, Math.round(248.0f * alpha)), true);

        boolean galHov = !host.isGalleryOpen() && MenuSpring.isInside(mx, my, layout.dockX, layout.dockGalY, layout.dockW, layout.dockGalH);
        drawDockCardShell(context, layout.dockX, layout.dockGalY, layout.dockW, layout.dockGalH, 9.0f * u, galHov, accent, alpha);
        MenuWallpapers.Wallpaper wp = MenuWallpapers.selected();
        float thumbSz = 22.0f * u;
        float tx = layout.dockX + 8.0f * u;
        float ty = layout.dockGalY + (layout.dockGalH - thumbSz) * 0.5f;
        if (wp != null && !wp.panorama()) {
            Render2DHelper.drawRoundedTextureFloat(context, wp.preview(), tx, ty, thumbSz, thumbSz, 5.0f * u,
                    ColorUtils.rgba(255, 255, 255, Math.round(255.0f * alpha)));
        } else {
            Render2DHelper.drawTextureFloat(context, TextureAssets.MENU_PANORAMA, tx, ty, thumbSz, thumbSz,
                    ColorUtils.withAlpha(accent, Math.round(235.0f * alpha)));
        }
        String wpName = wp != null ? wp.name() : "Panorama";
        OpticumeButtonStyle.drawUiText(context, "GALLERY · " + MenuWallpapers.size(), tx + thumbSz + 7.0f * u, layout.dockGalY + 8.0f * u, 5.0f * u,
                ColorUtils.rgba(215, 224, 240, Math.round(195.0f * alpha)), false);
        OpticumeButtonStyle.drawUiText(context, wpName, tx + thumbSz + 7.0f * u, layout.dockGalY + 18.0f * u, 7.2f * u,
                ColorUtils.rgba(255, 255, 255, Math.round(248.0f * alpha)), true);

        boolean pxHov = !host.isGalleryOpen() && MenuSpring.isInside(mx, my, layout.dockX, layout.dockProxyY, layout.dockW, layout.dockProxyH);
        drawDockCardShell(context, layout.dockX, layout.dockProxyY, layout.dockW, layout.dockProxyH, 8.5f * u, pxHov, accent, alpha);
        boolean proxyOn = ProxyManager.getInstance().isEnabled();
        OpticumeButtonStyle.drawUiText(context, proxyOn ? "Proxy: ON" : "Proxy: OFF", layout.dockX + 10.0f * u, layout.dockProxyY + 7.5f * u, 6.6f * u,
                ColorUtils.rgba(proxyOn ? 134 : 235, proxyOn ? 239 : 240, proxyOn ? 172 : 250, Math.round(240.0f * alpha)), true);
        OpticumeButtonStyle.drawUiText(context, CLIENT_VER_LABEL, layout.dockX + 10.0f * u, layout.dockProxyY + 17.5f * u, 5.3f * u,
                ColorUtils.rgba(205, 215, 232, Math.round(180.0f * alpha)), false);
    }

    private static void drawDockCardShell(GuiGraphicsExtractor context, float x, float y, float w, float h, float rad, boolean hov, int accent, float alpha) {
        Render2DHelper.drawBlurredRoundedRect(context, x, y, w, h, rad, 0x120A0E18, alpha);
        Render2DHelper.drawRoundedRectFloat(context, x, y, w, h, rad,
                ColorUtils.withAlpha(0xFFFFFFFF, Math.round((hov ? 28.0f : 15.0f) * alpha)));
        Render2DHelper.drawRoundedOutlineFloat(context, x, y, w, h, rad, hov ? 0.8f : 0.5f,
                hov ? ColorUtils.withAlpha(accent, Math.round(150.0f * alpha)) : ColorUtils.withAlpha(0xFFFFFFFF, Math.round(28.0f * alpha)));
    }

    private void drawProfileCornerPill(GuiGraphicsExtractor context, MenuLayoutCalculator layout, float mx, float my, float alpha) {
        float u = layout.uiScale;
        int accent = ThemeManager.getInstance().getCurrentTheme().getPrimaryColor();
        boolean hov = !host.isGalleryOpen() && MenuSpring.isInside(mx, my, layout.profilePillX, layout.profilePillY, layout.profilePillW, layout.profilePillH);
        float rad = layout.profilePillH * 0.5f;
        Render2DHelper.drawBlurredRoundedRect(context, layout.profilePillX, layout.profilePillY, layout.profilePillW, layout.profilePillH, rad, 0x120A0E18, alpha);
        Render2DHelper.drawRoundedRectFloat(context, layout.profilePillX, layout.profilePillY, layout.profilePillW, layout.profilePillH, rad,
                ColorUtils.withAlpha(0xFFFFFFFF, Math.round((hov ? 30.0f : 16.0f) * alpha)));
        Render2DHelper.drawRoundedOutlineFloat(context, layout.profilePillX, layout.profilePillY, layout.profilePillW, layout.profilePillH, rad, 0.55f,
                hov ? ColorUtils.withAlpha(accent, Math.round(160.0f * alpha)) : ColorUtils.withAlpha(0xFFFFFFFF, Math.round(32.0f * alpha)));

        String playerName = host.getPlayerName();
        UUID uuid = UUIDUtil.createOfflinePlayerUUID(playerName);
        int headSz = Math.max(10, Math.round(13.0f * u));
        Render2DHelper.drawPlayerHeadByUuid(context, uuid,
                Math.round(layout.profilePillX + 4.5f * u), Math.round(layout.profilePillY + (layout.profilePillH - headSz) * 0.5f), headSz, alpha);
        String trimmedName = OpticumeButtonStyle.trimUiText(playerName, Math.max(20.0f, layout.profilePillW - (14.0f * u + headSz)), 6.8f * u);
        OpticumeButtonStyle.drawUiText(context, trimmedName, layout.profilePillX + 8.5f * u + headSz,
                layout.profilePillY + (layout.profilePillH - 6.8f * u) * 0.5f, 6.8f * u, ColorUtils.rgba(255, 255, 255, Math.round(240.0f * alpha)), true);
    }

    void drawStyleCornerControl(GuiGraphicsExtractor context, MenuLayoutCalculator layout, float mx, float my, MenuLayoutPreferences.MenuLayoutMode mode, float alpha) {
        float u = layout.uiScale;
        int accent = ThemeManager.getInstance().getCurrentTheme().getPrimaryColor();
        boolean pillHov = !host.isGalleryOpen() && MenuSpring.isInside(mx, my, layout.stylePillX, layout.stylePillY, layout.stylePillW, layout.stylePillH);
        boolean gearHov = !host.isGalleryOpen() && MenuSpring.isInside(mx, my, layout.gearBtnX, layout.gearBtnY, layout.gearBtnSize, layout.gearBtnSize);

        float rad = layout.stylePillH * 0.5f;
        Render2DHelper.drawBlurredRoundedRect(context, layout.stylePillX, layout.stylePillY, layout.stylePillW, layout.stylePillH, rad, 0x120A0E18, alpha);
        Render2DHelper.drawRoundedRectFloat(context, layout.stylePillX, layout.stylePillY, layout.stylePillW, layout.stylePillH, rad,
                ColorUtils.withAlpha(0xFFFFFFFF, Math.round((pillHov ? 30.0f : 16.0f) * alpha)));
        Render2DHelper.drawRoundedOutlineFloat(context, layout.stylePillX, layout.stylePillY, layout.stylePillW, layout.stylePillH, rad, 0.55f,
                pillHov ? ColorUtils.withAlpha(accent, Math.round(160.0f * alpha)) : ColorUtils.withAlpha(0xFFFFFFFF, Math.round(32.0f * alpha)));
        OpticumeButtonStyle.drawUiCenteredText(context, "Style: " + mode.shortLabel, layout.stylePillX + layout.stylePillW * 0.5f,
                layout.stylePillY + (layout.stylePillH - 6.4f * u) * 0.5f, 6.4f * u, ColorUtils.rgba(245, 248, 255, Math.round(235.0f * alpha)), true);

        float gRad = layout.gearBtnSize * 0.5f;
        Render2DHelper.drawBlurredRoundedRect(context, layout.gearBtnX, layout.gearBtnY, layout.gearBtnSize, layout.gearBtnSize, gRad, 0x120A0E18, alpha);
        Render2DHelper.drawRoundedRectFloat(context, layout.gearBtnX, layout.gearBtnY, layout.gearBtnSize, layout.gearBtnSize, gRad,
                stylePopoverOpen ? ColorUtils.withAlpha(accent, Math.round(85.0f * alpha))
                        : ColorUtils.withAlpha(0xFFFFFFFF, Math.round((gearHov ? 30.0f : 16.0f) * alpha)));
        Render2DHelper.drawRoundedOutlineFloat(context, layout.gearBtnX, layout.gearBtnY, layout.gearBtnSize, layout.gearBtnSize, gRad, 0.55f,
                (stylePopoverOpen || gearHov) ? ColorUtils.withAlpha(accent, Math.round(170.0f * alpha)) : ColorUtils.withAlpha(0xFFFFFFFF, Math.round(32.0f * alpha)));

        int iconCol = ColorUtils.rgba(255, 255, 255, Math.round(240.0f * alpha));
        float barW = 7.4f * u;
        float barH = Math.max(0.8f, 1.0f * u);
        float bx = layout.gearBtnX + (layout.gearBtnSize - barW) * 0.5f;
        float midY = layout.gearBtnY + (layout.gearBtnSize - barH) * 0.5f;
        Render2DHelper.drawRoundedRectFloat(context, bx, midY - 2.6f * u, barW, barH, barH * 0.5f, iconCol);
        Render2DHelper.drawRoundedRectFloat(context, bx, midY, barW, barH, barH * 0.5f, iconCol);
        Render2DHelper.drawRoundedRectFloat(context, bx, midY + 2.6f * u, barW, barH, barH * 0.5f, iconCol);

        float popA = MenuSpring.clamp01(stylePopoverAnim) * alpha;
        if (popA <= 0.02f) return;

        float popW = 142.0f * u;
        float rowH = 16.5f * u;
        float popH = rowH * 5.0f + 12.0f * u;
        float popX = (layout.gearBtnX + layout.gearBtnSize) - popW;
        float popY = layout.gearBtnY - 6.0f * u - popH + (1.0f - stylePopoverAnim) * 6.0f * u;

        Render2DHelper.drawBlurredRoundedRect(context, popX, popY, popW, popH, 9.0f * u, 0x160A0E18, popA);
        Render2DHelper.drawRoundedRectFloat(context, popX, popY, popW, popH, 9.0f * u, ColorUtils.withAlpha(0xFFFFFFFF, Math.round(18.0f * popA)));
        Render2DHelper.drawRoundedOutlineFloat(context, popX, popY, popW, popH, 9.0f * u, 0.55f, ColorUtils.withAlpha(0xFFFFFFFF, Math.round(42.0f * popA)));

        String[] names = {"Slant Buttons", "Pulse Logo", "Music SMTC", "Per-Wallpaper", "osu! Start Open"};
        boolean[] vals = {
                MenuLayoutPreferences.isSlantEnabled(),
                MenuLayoutPreferences.isPulseLogoEnabled(),
                MenuLayoutPreferences.isMusicWidgetEnabled(),
                MenuLayoutPreferences.isPerWallpaperMode(),
                MenuLayoutPreferences.isOsuStartExpanded()
        };
        for (int r = 0; r < 5; r++) {
            float ry = popY + 6.0f * u + r * rowH;
            boolean rHov = MenuSpring.isInside(mx, my, popX + 4.0f * u, ry, popW - 8.0f * u, rowH);
            if (rHov) {
                Render2DHelper.drawRoundedRectFloat(context, popX + 4.0f * u, ry, popW - 8.0f * u, rowH - 1.5f * u, 5.0f * u,
                        ColorUtils.withAlpha(0xFFFFFFFF, Math.round(20.0f * popA)));
            }
            OpticumeButtonStyle.drawUiText(context, names[r], popX + 9.0f * u, ry + 4.2f * u, 6.2f * u,
                    ColorUtils.rgba(255, 255, 255, Math.round(235.0f * popA)), true);
            String state = vals[r] ? "ON" : "OFF";
            float sw = OpticumeButtonStyle.getUiTextWidth(state, 5.8f * u);
            OpticumeButtonStyle.drawUiText(context, state, popX + popW - 9.0f * u - sw, ry + 4.4f * u, 5.8f * u,
                    ColorUtils.withAlpha(vals[r] ? accent : 0xFFCBD5E1, Math.round(240.0f * popA)), false);
        }
    }

    boolean handleStyleCornerClick(MenuLayoutCalculator layout, float mx, float my) {
        float u = layout.uiScale;
        if (stylePopoverOpen) {
            float popW = 142.0f * u;
            float rowH = 16.5f * u;
            float popH = rowH * 5.0f + 12.0f * u;
            float popX = (layout.gearBtnX + layout.gearBtnSize) - popW;
            float popY = layout.gearBtnY - 6.0f * u - popH;
            if (MenuSpring.isInside(mx, my, popX, popY, popW, popH)) {
                int r = (int) ((my - (popY + 6.0f * u)) / rowH);
                if (r >= 0 && r < 5) {
                    host.playClick();
                    switch (r) {
                        case 0 -> MenuLayoutPreferences.setSlantEnabled(!MenuLayoutPreferences.isSlantEnabled());
                        case 1 -> MenuLayoutPreferences.setPulseLogoEnabled(!MenuLayoutPreferences.isPulseLogoEnabled());
                        case 2 -> MenuLayoutPreferences.setMusicWidgetEnabled(!MenuLayoutPreferences.isMusicWidgetEnabled());
                        case 3 -> MenuLayoutPreferences.setPerWallpaperMode(!MenuLayoutPreferences.isPerWallpaperMode());
                        case 4 -> MenuLayoutPreferences.setOsuStartExpanded(!MenuLayoutPreferences.isOsuStartExpanded());
                        default -> {
                        }
                    }
                }
                return true;
            }
            if (!MenuSpring.isInside(mx, my, layout.gearBtnX, layout.gearBtnY, layout.gearBtnSize, layout.gearBtnSize)) {
                stylePopoverOpen = false;
            }
        }

        if (MenuSpring.isInside(mx, my, layout.stylePillX, layout.stylePillY, layout.stylePillW, layout.stylePillH)) {
            host.playClick();
            MenuWallpapers.Wallpaper wp = MenuWallpapers.get(host.getWallpaperShown());
            MenuLayoutPreferences.MenuLayoutMode nextMode = MenuLayoutPreferences.cycleActiveMode(
                    wp != null ? wp.id() : MenuWallpapers.selectedId());
            if (nextMode == MenuLayoutPreferences.MenuLayoutMode.OSU_LAZER) {
                host.onOsuLazerSelected();
            }
            return true;
        }
        if (MenuSpring.isInside(mx, my, layout.gearBtnX, layout.gearBtnY, layout.gearBtnSize, layout.gearBtnSize)) {
            host.playClick();
            stylePopoverOpen = !stylePopoverOpen;
            return true;
        }
        return false;
    }

    boolean mouseClicked(MenuLayoutCalculator layout, MenuMusicWidget musicWidget,
                         MenuLayoutPreferences.MenuLayoutMode mode, float mx, float my, float time) {
        if (mode != MenuLayoutPreferences.MenuLayoutMode.DESIRE_CENTER) {
            if (MenuLayoutPreferences.isMusicWidgetEnabled() && musicWidget.mouseClicked(mx, my)) {
                return true;
            }
            if (MenuLayoutPreferences.isPulseLogoEnabled() && Math.hypot(mx - layout.orbCx, my - layout.orbCy) <= layout.orbRadius * 1.08f) {
                host.playClick();
                stackExpanded = !stackExpanded;
                return true;
            }
            if (mode == MenuLayoutPreferences.MenuLayoutMode.SPLIT) {
                if (MenuSpring.isInside(mx, my, layout.dockX, layout.dockAltY, layout.dockW, layout.dockAltH)) {
                    host.playClick();
                    host.openAltScreen();
                    return true;
                }
                if (MenuSpring.isInside(mx, my, layout.dockX, layout.dockGalY, layout.dockW, layout.dockGalH)) {
                    host.playClick();
                    host.openGalleryScreen();
                    return true;
                }
                if (MenuSpring.isInside(mx, my, layout.dockX, layout.dockProxyY, layout.dockW, layout.dockProxyH)) {
                    host.playClick();
                    host.openProxyScreen();
                    return true;
                }
            } else if (MenuSpring.isInside(mx, my, layout.profilePillX, layout.profilePillY, layout.profilePillW, layout.profilePillH)) {
                host.playClick();
                host.openAltScreen();
                return true;
            }
        }

        if (mode != MenuLayoutPreferences.MenuLayoutMode.SPLIT
                && isGalleryButtonInteractive(time)
                && MenuSpring.isInside(mx, my, layout.animGalX, layout.animGalY, layout.animGalW, layout.animGalH)) {
            host.playClick();
            host.openGalleryScreen();
            return true;
        }

        float slant = layout.getActiveSlant(mode);
        float exp = MenuSpring.clamp01(stackExpand.value);
        for (int i = 0; i < MenuLayoutCalculator.BUTTON_COUNT; i++) {
            float p = getMainButtonEnter(i, time);
            if (p <= 0.0f) continue;
            float enter = MenuSpring.easeOutBack(p, 1.5f);
            float[] rect = layout.computeButtonRect(i, mode, exp, enter, hover[i].value);
            if (isMainButtonInteractive(i, time) && layout.isInsideSlanted(mx, my, rect[0], rect[1], rect[2], rect[3], slant)) {
                host.playClick();
                press[i].reset(1.0f);
                host.onButtonTriggered(i);
                return true;
            }
        }
        return false;
    }
}
