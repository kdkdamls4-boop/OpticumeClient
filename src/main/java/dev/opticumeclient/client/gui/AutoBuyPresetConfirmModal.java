package dev.opticumeclient.client.gui;

import com.mojang.blaze3d.platform.InputConstants;
import dev.opticumeclient.client.autobuy.AutoBuyPresets;
import dev.opticumeclient.client.render.ColorUtils;
import dev.opticumeclient.client.render.Render2DHelper;
import dev.opticumeclient.client.render.ThemeManager;
import dev.opticumeclient.client.util.ChatUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.util.Mth;
import org.joml.Matrix3x2fStack;

/**
 * Confirmation modal shown when applying an AutoBuy preset or clearing item prices,
 * preventing silent injection of outdated wipe prices and offering live {@code /ah} market analysis.
 */
public final class AutoBuyPresetConfirmModal {
    private static final float MODAL_W = 336.0f;
    private static final float MODAL_H = 166.0f;

    private boolean open = false;
    private float openAnim = 0.0f;
    private AutoBuyPresets.Preset pendingPreset = null;
    private int matchingCount = 0;
    private Runnable onApplied = null;

    public boolean isOpen() {
        return open;
    }

    public boolean isVisible() {
        return open || openAnim > 0.01f;
    }

    public void open(AutoBuyPresets.Preset preset, Runnable onApplied) {
        this.pendingPreset = preset;
        this.matchingCount = AutoBuyPresets.countMatching(preset);
        this.onApplied = onApplied;
        this.open = true;
    }

    public void close() {
        this.open = false;
    }

    public void update(float dt) {
        float target = open ? 1.0f : 0.0f;
        float safeDt = Math.min(0.05f, Math.max(0.0001f, dt));
        openAnim += (target - openAnim) * (1.0f - (float) Math.exp(-18.0f * safeDt));
        if (Math.abs(target - openAnim) < 0.002f) {
            openAnim = target;
        }
    }

    private float currentScale() {
        return Mth.lerp(Mth.clamp(openAnim, 0.0f, 1.0f), 0.92f, 1.0f);
    }

    private float currentSlideY() {
        return (1.0f - Mth.clamp(openAnim, 0.0f, 1.0f)) * 8.0f;
    }

    private static float modalWidth(int screenW) {
        return Math.max(248.0f, Math.min(MODAL_W, screenW - 20.0f));
    }

    private static float modalHeight(int screenH) {
        return Math.max(142.0f, Math.min(MODAL_H, screenH - 20.0f));
    }

    private double toModalX(double screenX, int screenW) {
        float sc = Math.max(0.05f, currentScale());
        float cx = screenW * 0.5f;
        return cx + (screenX - cx) / sc;
    }

    private double toModalY(double screenY, int screenH) {
        float sc = Math.max(0.05f, currentScale());
        float cy = screenH * 0.5f;
        return cy + (screenY - cy - currentSlideY()) / sc;
    }

    public void render(GuiGraphicsExtractor context, float winX, float winY, float winW, float winH,
                       int screenW, int screenH, int mouseX, int mouseY) {
        if (openAnim <= 0.01f || pendingPreset == null) return;

        float a = Mth.clamp(openAnim, 0.0f, 1.0f);
        Render2DHelper.drawRoundedRectFloat(context, winX, winY, winW, winH, 10.0f,
                SystemTheme.fade(0xFF000000, a * 0.58f));

        float mW = modalWidth(screenW);
        float mH = modalHeight(screenH);
        float mx = (screenW - mW) * 0.5f;
        float my = (screenH - mH) * 0.5f;
        float cx = screenW * 0.5f;
        float cy = screenH * 0.5f;
        double localMx = toModalX(mouseX, screenW);
        double localMy = toModalY(mouseY, screenH);
        int accent = ThemeManager.getInstance().getAccentColor(dev.opticumeclient.client.render.ThemeShimmerScope.GUI_ACCENTS, 0);

        Matrix3x2fStack pose = context.pose();
        pose.pushMatrix();
        pose.translate(cx, cy + currentSlideY());
        pose.scale(currentScale(), currentScale());
        pose.translate(-cx, -cy);
        try {
            drawPanelChrome(context, mx, my, mW, mH, accent, a);

            boolean isClear = pendingPreset == AutoBuyPresets.Preset.CLEAR;
            String title = isClear ? "Сброс настроек AutoBuy" : "Пресет «" + pendingPreset.label + "»";
            Render2DHelper.drawScaledText(context, title, mx + 14.0f, my + 12.0f,
                    SystemTheme.fade(SystemTheme.foreground(), a), 0.92f, false);

            Render2DHelper.drawRect(context, mx + 12.0f, my + 30.0f, mW - 24.0f, 1.0f,
                    SystemTheme.fade(SystemTheme.border(), a * 0.75f));

            float textY = my + 38.0f;
            float textMaxW = mW - 28.0f;
            boolean canAnalyze = dev.opticumeclient.client.autobuy.PriceAutoParser.canRunMarketAnalysis(Minecraft.getInstance());

            if (isClear) {
                Render2DHelper.drawScaledText(context,
                        Render2DHelper.trimToWidth("Все предметы будут отключены, а их цены сброшены в 0.", 0.74f, textMaxW),
                        mx + 14.0f, textY, SystemTheme.fade(SystemTheme.foreground(), a), 0.74f, false);
                Render2DHelper.drawScaledText(context,
                        Render2DHelper.trimToWidth("Перед сбросом сохранится Undo-бэкап для быстрого отката.", 0.70f, textMaxW),
                        mx + 14.0f, textY + 14.0f, SystemTheme.fade(SystemTheme.mutedFg(), a), 0.70f, false);
                Render2DHelper.drawScaledText(context,
                        Render2DHelper.trimToWidth("Восстановление: кнопка [Undo] или «Профили AutoBuy».", 0.68f, textMaxW),
                        mx + 14.0f, textY + 28.0f, SystemTheme.fade(SystemTheme.mutedFg(), a * 0.9f), 0.68f, false);
            } else {
                Render2DHelper.drawScaledText(context,
                        Render2DHelper.trimToWidth("Цены прошлых вайпов не подставляются автоматически.", 0.74f, textMaxW),
                        mx + 14.0f, textY, SystemTheme.fade(SystemTheme.WARNING, a), 0.74f, false);
                Render2DHelper.drawScaledText(context,
                        Render2DHelper.trimToWidth("Включит " + matchingCount + " предм. Перед изменением создастся Undo-бэкап.", 0.70f, textMaxW),
                        mx + 14.0f, textY + 15.0f, SystemTheme.fade(SystemTheme.foreground(), a), 0.70f, false);
                if (canAnalyze) {
                    Render2DHelper.drawScaledText(context,
                            Render2DHelper.trimToWidth("Запустить анализ текущих цен на /ah для предметов пресета?", 0.70f, textMaxW),
                            mx + 14.0f, textY + 30.0f, SystemTheme.fade(SystemTheme.mutedFg(), a), 0.70f, false);
                    Render2DHelper.drawScaledText(context,
                            Render2DHelper.trimToWidth("Ненайденные лоты останутся с ценой 0$ (без ложных 40M$).", 0.66f, textMaxW),
                            mx + 14.0f, textY + 44.0f, SystemTheme.fade(SystemTheme.mutedFg(), a * 0.85f), 0.66f, false);
                } else {
                    Render2DHelper.drawScaledText(context,
                            Render2DHelper.trimToWidth("Вы не на сервере: анализ /ah сейчас недоступен (только «Без анализа»).", 0.68f, textMaxW),
                            mx + 14.0f, textY + 30.0f, SystemTheme.fade(SystemTheme.DANGER, a), 0.68f, false);
                    Render2DHelper.drawScaledText(context,
                            Render2DHelper.trimToWidth("Режим «Без анализа» сохранит ваши цены, а новым задаст 0$.", 0.66f, textMaxW),
                            mx + 14.0f, textY + 44.0f, SystemTheme.fade(SystemTheme.mutedFg(), a * 0.85f), 0.66f, false);
                }
            }

            // Bottom action buttons
            float btnH = 22.0f;
            float btnY = my + mH - btnH - 12.0f;
            float gap = 6.0f;
            if (isClear) {
                float cancelW = 72.0f;
                float confirmW = mW - 28.0f - cancelW - gap;
                drawButton(context, mx + 14.0f, btnY, confirmW, btnH, "Сбросить (с бэкапом)",
                        SystemTheme.DANGER, true, isInside(localMx, localMy, mx + 14.0f, btnY, confirmW, btnH), a);
                drawButton(context, mx + 14.0f + confirmW + gap, btnY, cancelW, btnH, "Отмена",
                        SystemTheme.mutedFg(), false, isInside(localMx, localMy, mx + 14.0f + confirmW + gap, btnY, cancelW, btnH), a);
            } else {
                float cancelW = 62.0f;
                float noParseW = Math.round((mW - 28.0f - cancelW - gap * 2.0f) * 0.42f);
                float parseW = mW - 28.0f - cancelW - noParseW - gap * 2.0f;
                float x1 = mx + 14.0f;
                float x2 = x1 + parseW + gap;
                float x3 = x2 + noParseW + gap;
                drawButton(context, x1, btnY, parseW, btnH, "Да — анализ рынка",
                        canAnalyze ? accent : SystemTheme.mutedFg(), canAnalyze,
                        isInside(localMx, localMy, x1, btnY, parseW, btnH), a);
                drawButton(context, x2, btnY, noParseW, btnH, "Без анализа",
                        accent, false, isInside(localMx, localMy, x2, btnY, noParseW, btnH), a);
                drawButton(context, x3, btnY, cancelW, btnH, "Отмена",
                        SystemTheme.DANGER, false, isInside(localMx, localMy, x3, btnY, cancelW, btnH), a);
            }
        } finally {
            pose.popMatrix();
        }
    }

    public boolean mouseClicked(double screenMx, double screenMy, int button, int screenW, int screenH, ClickGuiScreen host) {
        if (!open) return false;
        if (button != 0) return true;
        double mx = toModalX(screenMx, screenW);
        double my = toModalY(screenMy, screenH);
        float mW = modalWidth(screenW);
        float mH = modalHeight(screenH);
        float modX = (screenW - mW) * 0.5f;
        float modY = (screenH - mH) * 0.5f;
        if (!isInside(mx, my, modX, modY, mW, mH)) {
            close();
            return true;
        }

        float btnH = 22.0f;
        float btnY = modY + mH - btnH - 12.0f;
        float gap = 6.0f;
        boolean isClear = pendingPreset == AutoBuyPresets.Preset.CLEAR;

        if (isClear) {
            float cancelW = 72.0f;
            float confirmW = mW - 28.0f - cancelW - gap;
            if (isInside(mx, my, modX + 14.0f, btnY, confirmW, btnH)) {
                executePreset(AutoBuyPresets.ApplyMode.WITHOUT_ANALYSIS, host);
                return true;
            }
            if (isInside(mx, my, modX + 14.0f + confirmW + gap, btnY, cancelW, btnH)) {
                close();
                return true;
            }
        } else {
            float cancelW = 62.0f;
            float noParseW = Math.round((mW - 28.0f - cancelW - gap * 2.0f) * 0.42f);
            float parseW = mW - 28.0f - cancelW - noParseW - gap * 2.0f;
            float x1 = modX + 14.0f;
            float x2 = x1 + parseW + gap;
            float x3 = x2 + noParseW + gap;
            if (isInside(mx, my, x1, btnY, parseW, btnH)) {
                if (!dev.opticumeclient.client.autobuy.PriceAutoParser.canRunMarketAnalysis(Minecraft.getInstance())) {
                    notifyUser(host, "Анализ /ah доступен только на сервере");
                    return true;
                }
                executePreset(AutoBuyPresets.ApplyMode.WITH_MARKET_ANALYSIS, host);
                return true;
            }
            if (isInside(mx, my, x2, btnY, noParseW, btnH)) {
                executePreset(AutoBuyPresets.ApplyMode.WITHOUT_ANALYSIS, host);
                return true;
            }
            if (isInside(mx, my, x3, btnY, cancelW, btnH)) {
                close();
                return true;
            }
        }
        return true;
    }

    public boolean keyPressed(int key, ClickGuiScreen host) {
        if (!open) return false;
        if (key == InputConstants.KEY_ESCAPE) {
            close();
            return true;
        }
        if (key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER) {
            if (pendingPreset == AutoBuyPresets.Preset.CLEAR) {
                executePreset(AutoBuyPresets.ApplyMode.WITHOUT_ANALYSIS, host);
            } else if (dev.opticumeclient.client.autobuy.PriceAutoParser.canRunMarketAnalysis(Minecraft.getInstance())) {
                executePreset(AutoBuyPresets.ApplyMode.WITH_MARKET_ANALYSIS, host);
            } else {
                executePreset(AutoBuyPresets.ApplyMode.WITHOUT_ANALYSIS, host);
            }
            return true;
        }
        return true;
    }

    private void executePreset(AutoBuyPresets.ApplyMode mode, ClickGuiScreen host) {
        AutoBuyPresets.Preset preset = this.pendingPreset;
        close();
        if (preset == null) return;
        AutoBuyPresets.apply(preset, mode);
        if (onApplied != null) {
            onApplied.run();
        }
        if (preset == AutoBuyPresets.Preset.CLEAR) {
            notifyUser(host, "AutoBuy сброшен (сохранён Undo-бэкап)");
        } else if (mode == AutoBuyPresets.ApplyMode.WITH_MARKET_ANALYSIS) {
            notifyUser(host, "Пресет «" + preset.label + "»: запуск анализа /ah...");
        } else {
            notifyUser(host, "Пресет «" + preset.label + "» применён без анализа");
        }
    }

    private static void notifyUser(ClickGuiScreen host, String msg) {
        if (host != null) {
            host.showToast(msg);
        } else {
            ChatUtils.sendClientMessage("§6[AutoBuy] §f" + msg);
        }
    }

    private static void drawPanelChrome(GuiGraphicsExtractor context, float mx, float my, float mW, float mH,
                                        int accent, float a) {
        if (SystemTheme.isOpticumeStyle()) {
            Render2DHelper.drawGlow(context, mx, my + 2.0f, mW, mH, 10.0f, SystemTheme.fade(0xFF000000, a * 0.65f));
            Render2DHelper.drawGlow(context, mx, my, mW, mH, 7.0f, ColorUtils.withAlpha(accent, Math.round(28.0f * a)));
            Render2DHelper.drawRoundedRectFloat(context, mx, my, mW, mH, 9.0f,
                    SystemTheme.fade(SystemTheme.bg(), a * 0.96f));
            Render2DHelper.drawRoundedOutlineFloat(context, mx, my, mW, mH, 9.0f, 1.0f,
                    SystemTheme.fade(ColorUtils.interpolateColor(SystemTheme.border(), accent, 0.45f), a));
        } else {
            Render2DHelper.drawGlow(context, mx, my + 2.0f, mW, mH, 8.0f, SystemTheme.fade(0xFF000000, a * 0.45f));
            Render2DHelper.drawRoundedRectFloat(context, mx, my, mW, mH, 9.0f,
                    SystemTheme.fade(SystemTheme.bg(), a * 0.98f));
            Render2DHelper.drawRoundedOutlineFloat(context, mx, my, mW, mH, 9.0f, 1.0f,
                    SystemTheme.fade(SystemTheme.border(), a));
        }
    }

    private static void drawButton(GuiGraphicsExtractor context, float x, float y, float w, float h,
                                   String label, int color, boolean primary, boolean hov, float alpha) {
        int bg = primary ? ColorUtils.withAlpha(color, hov ? 96 : 64)
                : (hov ? SystemTheme.elevated() : SystemTheme.surface());
        Render2DHelper.drawRoundedRectFloat(context, x, y, w, h, 5.0f, SystemTheme.fade(bg, alpha));
        Render2DHelper.drawRoundedOutlineFloat(context, x, y, w, h, 5.0f, 0.85f,
                (primary || hov) ? ColorUtils.withAlphaFactor(color, alpha * 0.9f)
                        : SystemTheme.fade(SystemTheme.border(), alpha * 0.8f));
        String shown = Render2DHelper.trimToWidth(label, 0.66f, Math.max(12.0f, w - 8.0f));
        float tw = Render2DHelper.getTextWidth(shown, 0.66f);
        int txtCol = primary ? SystemTheme.foreground() : (hov ? color : SystemTheme.foreground());
        Render2DHelper.drawScaledText(context, shown, x + (w - tw) * 0.5f, y + (h - 6.0f) * 0.5f,
                ColorUtils.withAlphaFactor(txtCol, alpha), 0.66f, false);
    }

    private static boolean isInside(double mx, double my, float x, float y, float w, float h) {
        return mx >= x && mx <= x + w && my >= y && my <= y + h;
    }
}
