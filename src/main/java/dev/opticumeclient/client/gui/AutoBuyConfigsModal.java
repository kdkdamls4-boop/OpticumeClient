package dev.opticumeclient.client.gui;

import com.mojang.blaze3d.platform.InputConstants;
import dev.opticumeclient.client.autobuy.AutoBuyConfigManager;
import dev.opticumeclient.client.render.ColorUtils;
import dev.opticumeclient.client.render.Render2DHelper;
import dev.opticumeclient.client.render.ThemeManager;
import dev.opticumeclient.client.util.ChatUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.util.Mth;
import org.joml.Matrix3x2fStack;

import java.text.SimpleDateFormat;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Modal window for managing independent AutoBuy profiles ({@code autobuy/configs/<name>.json}),
 * {@code OC_AB1:} clipboard sharing, persistent Undo snapshots, and user Default backups.
 */
public final class AutoBuyConfigsModal {
    private static final float MODAL_W = 396.0f;
    private static final float MODAL_H = 266.0f;
    private static final float ROW_H = 32.0f;
    private static final float ROW_GAP = 4.0f;

    private boolean open = false;
    private float openAnim = 0.0f;
    private String nameInput = "";
    private boolean inputFocused = false;
    private float scroll = 0.0f;
    private float targetScroll = 0.0f;
    private float maxScroll = 0.0f;
    private List<AutoBuyConfigManager.ProfileSummary> profiles = Collections.emptyList();
    private Runnable onChanged = null;

    public boolean isOpen() {
        return open;
    }

    public boolean isVisible() {
        return open || openAnim > 0.01f;
    }

    public boolean isTyping() {
        return open && inputFocused;
    }

    public void open(Runnable onChanged) {
        this.onChanged = onChanged;
        this.open = true;
        this.inputFocused = false;
        this.scroll = 0.0f;
        this.targetScroll = 0.0f;
        refreshProfiles();
    }

    public void close() {
        this.open = false;
        this.inputFocused = false;
    }

    public void refreshProfiles() {
        this.profiles = AutoBuyConfigManager.getInstance().listProfiles();
    }

    public void update(float dt) {
        float target = open ? 1.0f : 0.0f;
        float safeDt = Math.min(0.05f, Math.max(0.0001f, dt));
        openAnim += (target - openAnim) * (1.0f - (float) Math.exp(-18.0f * safeDt));
        if (Math.abs(target - openAnim) < 0.002f) {
            openAnim = target;
        }
        targetScroll = SmoothScrollUtil.clampTarget(targetScroll, maxScroll);
        scroll = SmoothScrollUtil.step(scroll, targetScroll, maxScroll, safeDt);
    }

    private float currentScale() {
        return Mth.lerp(Mth.clamp(openAnim, 0.0f, 1.0f), 0.92f, 1.0f);
    }

    private float currentSlideY() {
        return (1.0f - Mth.clamp(openAnim, 0.0f, 1.0f)) * 8.0f;
    }

    private static float modalWidth(int screenW) {
        return Math.max(272.0f, Math.min(MODAL_W, screenW - 18.0f));
    }

    private static float modalHeight(int screenH) {
        return Math.max(200.0f, Math.min(MODAL_H, screenH - 18.0f));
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
        if (openAnim <= 0.01f) return;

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
            drawChrome(context, mx, my, mW, mH, accent, a);

            // Header
            AutoBuyConfigManager mgr = AutoBuyConfigManager.getInstance();
            String header = "Профили AutoBuy  •  " + mgr.getActiveProfileName();
            Render2DHelper.drawScaledText(context, Render2DHelper.trimToWidth(header, 0.86f, mW - 44.0f),
                    mx + 12.0f, my + 10.0f, SystemTheme.fade(SystemTheme.foreground(), a), 0.86f, false);
            float closeX = mx + mW - 26.0f;
            float closeY = my + 7.0f;
            drawBtn(context, closeX, closeY, 18.0f, 16.0f, "×", SystemTheme.DANGER, false,
                    isInside(localMx, localMy, closeX, closeY, 18.0f, 16.0f), a);

            // Row 1: [Name input...] [Создать] [Copy] [Paste]
            float pad = 10.0f;
            float row1Y = my + 28.0f;
            float row1H = 20.0f;
            float gap = 4.0f;
            float pasteW = 42.0f;
            float copyW = 40.0f;
            float createW = 54.0f;
            float inputW = Math.max(60.0f, mW - pad * 2.0f - pasteW - copyW - createW - gap * 3.0f);

            Render2DHelper.drawRoundedRectFloat(context, mx + pad, row1Y, inputW, row1H, 4.5f,
                    SystemTheme.fade(inputFocused ? SystemTheme.elevated() : SystemTheme.surface(), a));
            Render2DHelper.drawRoundedOutlineFloat(context, mx + pad, row1Y, inputW, row1H, 4.5f, 0.85f,
                    inputFocused ? ColorUtils.withAlphaFactor(accent, a) : SystemTheme.fade(SystemTheme.border(), a));
            String caret = inputFocused && (System.currentTimeMillis() / 450L) % 2 == 0 ? "|" : "";
            String shownName = nameInput.isEmpty() && !inputFocused ? "Имя нового профиля..." : nameInput + caret;
            int nameCol = nameInput.isEmpty() && !inputFocused ? SystemTheme.mutedFg() : SystemTheme.foreground();
            Render2DHelper.drawScaledText(context, Render2DHelper.trimToWidth(shownName, 0.66f, inputW - 10.0f),
                    mx + pad + 6.0f, row1Y + 6.5f, SystemTheme.fade(nameCol, a), 0.66f, false);

            float createX = mx + pad + inputW + gap;
            float copyX = createX + createW + gap;
            float pasteX = copyX + copyW + gap;
            drawBtn(context, createX, row1Y, createW, row1H, "Создать", accent, true,
                    isInside(localMx, localMy, createX, row1Y, createW, row1H), a);
            drawBtn(context, copyX, row1Y, copyW, row1H, "Copy", accent, false,
                    isInside(localMx, localMy, copyX, row1Y, copyW, row1H), a);
            drawBtn(context, pasteX, row1Y, pasteW, row1H, "Paste", accent, false,
                    isInside(localMx, localMy, pasteX, row1Y, pasteW, row1H), a);

            // Row 2: Backups [↩ Вернуть] [↺ Мой Default] [Сохр. Default] [Пустой сброс]
            float row2Y = row1Y + row1H + 5.0f;
            float row2H = 18.0f;
            float bw = (mW - pad * 2.0f - gap * 3.0f) / 4.0f;
            boolean hasUndo = mgr.hasUndoSnapshot();
            String undoTxt = hasUndo ? "↩ Вернуть" : "↩ Нет Undo";
            drawBtn(context, mx + pad, row2Y, bw, row2H, undoTxt,
                    hasUndo ? SystemTheme.WARNING : SystemTheme.mutedFg(), hasUndo,
                    hasUndo && isInside(localMx, localMy, mx + pad, row2Y, bw, row2H), a);

            float b2x = mx + pad + (bw + gap);
            boolean hasDef = mgr.hasUserDefault();
            drawBtn(context, b2x, row2Y, bw, row2H, "↺ Мой Default",
                    hasDef ? accent : SystemTheme.mutedFg(), false,
                    hasDef && isInside(localMx, localMy, b2x, row2Y, bw, row2H), a);

            float b3x = mx + pad + (bw + gap) * 2.0f;
            drawBtn(context, b3x, row2Y, bw, row2H, "Сохр. Default", accent, false,
                    isInside(localMx, localMy, b3x, row2Y, bw, row2H), a);

            float b4x = mx + pad + (bw + gap) * 3.0f;
            drawBtn(context, b4x, row2Y, bw, row2H, "Пустой сброс", SystemTheme.DANGER, false,
                    isInside(localMx, localMy, b4x, row2Y, bw, row2H), a);

            // List
            float listX = mx + pad;
            float listY = row2Y + row2H + 7.0f;
            float listW = mW - pad * 2.0f;
            float listH = Math.max(50.0f, my + mH - 12.0f - listY);
            float totalH = Math.max(0.0f, profiles.size() * (ROW_H + ROW_GAP) - ROW_GAP);
            maxScroll = Math.max(0.0f, totalH - listH);
            targetScroll = SmoothScrollUtil.clampTarget(targetScroll, maxScroll);
            scroll = SmoothScrollUtil.clampTarget(scroll, maxScroll);

            float rowW = maxScroll > 1.0f ? listW - 5.0f : listW;
            context.enableScissor(Math.round(listX), Math.round(listY), Math.round(listX + listW), Math.round(listY + listH));
            try {
                boolean allowHov = isInside(localMx, localMy, listX, listY, listW, listH);
                for (int i = 0; i < profiles.size(); i++) {
                    AutoBuyConfigManager.ProfileSummary p = profiles.get(i);
                    float ry = listY + i * (ROW_H + ROW_GAP) - scroll;
                    if (ry + ROW_H < listY || ry > listY + listH) continue;

                    boolean rowHov = allowHov && isInside(localMx, localMy, listX, ry, rowW, ROW_H);
                    int bg = p.active() ? ColorUtils.withAlpha(accent, 34)
                            : (rowHov ? SystemTheme.elevated() : SystemTheme.surface());
                    Render2DHelper.drawRoundedRectFloat(context, listX, ry, rowW, ROW_H, 5.5f, SystemTheme.fade(bg, a));
                    Render2DHelper.drawRoundedOutlineFloat(context, listX, ry, rowW, ROW_H, 5.5f, 0.8f,
                            p.active() ? ColorUtils.withAlphaFactor(accent, a * 0.85f)
                                    : SystemTheme.fade(SystemTheme.border(), a * 0.7f));

                    // Right action buttons: [Load] [Save] [Auto] [Ren] [Del]
                    boolean isDef = AutoBuyConfigManager.DEFAULT_PROFILE.equalsIgnoreCase(p.name());
                    float btnY = ry + (ROW_H - 16.0f) * 0.5f;
                    float curX = listX + rowW - 5.0f;
                    if (!isDef) {
                        curX -= 24.0f;
                        drawBtn(context, curX, btnY, 24.0f, 16.0f, "Del", SystemTheme.DANGER, false,
                                allowHov && isInside(localMx, localMy, curX, btnY, 24.0f, 16.0f), a);
                        curX -= 3.0f;
                        curX -= 26.0f;
                        drawBtn(context, curX, btnY, 26.0f, 16.0f, "Ren", accent, false,
                                allowHov && isInside(localMx, localMy, curX, btnY, 26.0f, 16.0f), a);
                        curX -= 3.0f;
                    }
                    curX -= 28.0f;
                    drawBtn(context, curX, btnY, 28.0f, 16.0f, "Auto", SystemTheme.SUCCESS, p.autoLoad(),
                            allowHov && isInside(localMx, localMy, curX, btnY, 28.0f, 16.0f), a);
                    curX -= 3.0f;
                    curX -= 28.0f;
                    drawBtn(context, curX, btnY, 28.0f, 16.0f, "Save", accent, false,
                            allowHov && isInside(localMx, localMy, curX, btnY, 28.0f, 16.0f), a);
                    curX -= 3.0f;
                    curX -= 30.0f;
                    drawBtn(context, curX, btnY, 30.0f, 16.0f, "Load", accent, p.active(),
                            allowHov && isInside(localMx, localMy, curX, btnY, 30.0f, 16.0f), a);

                    float textMaxW = Math.max(36.0f, curX - listX - 10.0f);
                    String title = p.name() + (p.active() ? " ★" : "") + (p.autoLoad() ? " [Старт]" : "");
                    Render2DHelper.drawScaledText(context, Render2DHelper.trimToWidth(title, 0.72f, textMaxW),
                            listX + 7.0f, ry + 5.5f,
                            SystemTheme.fade(p.active() ? accent : SystemTheme.foreground(), a), 0.72f, false);

                    String meta = "Вкл: " + p.enabledCount() + "/" + p.totalCount()
                            + (p.customCount() > 0 ? " · Мои: " + p.customCount() : "")
                            + (p.lastMarketParseAt() > 0L ? " · /ah " + formatShortTime(p.lastMarketParseAt()) : "");
                    Render2DHelper.drawScaledText(context, Render2DHelper.trimToWidth(meta, 0.56f, textMaxW),
                            listX + 7.0f, ry + 18.0f, SystemTheme.fade(SystemTheme.mutedFg(), a), 0.56f, false);
                }
            } finally {
                context.disableScissor();
            }

            if (maxScroll > 1.0f) {
                float thumbH = Math.max(16.0f, listH * (listH / (listH + maxScroll)));
                float thumbY = listY + (scroll / maxScroll) * (listH - thumbH);
                Render2DHelper.drawRoundedRectFloat(context, listX + listW - 2.5f, thumbY, 2.2f, thumbH, 1.1f,
                        SystemTheme.fade(SystemTheme.border(), a));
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
        if (isInside(mx, my, modX + mW - 26.0f, modY + 7.0f, 18.0f, 16.0f)) {
            close();
            return true;
        }

        float pad = 10.0f;
        float row1Y = modY + 28.0f;
        float row1H = 20.0f;
        float gap = 4.0f;
        float pasteW = 42.0f;
        float copyW = 40.0f;
        float createW = 54.0f;
        float inputW = Math.max(60.0f, mW - pad * 2.0f - pasteW - copyW - createW - gap * 3.0f);
        float createX = modX + pad + inputW + gap;
        float copyX = createX + createW + gap;
        float pasteX = copyX + copyW + gap;

        if (isInside(mx, my, modX + pad, row1Y, inputW, row1H)) {
            inputFocused = true;
            return true;
        }
        if (isInside(mx, my, createX, row1Y, createW, row1H)) {
            createFromInput(host);
            return true;
        }
        if (isInside(mx, my, copyX, row1Y, copyW, row1H)) {
            copyActiveCode(host);
            return true;
        }
        if (isInside(mx, my, pasteX, row1Y, pasteW, row1H)) {
            pasteImportCode(host);
            return true;
        }

        inputFocused = false;
        AutoBuyConfigManager mgr = AutoBuyConfigManager.getInstance();

        float row2Y = row1Y + row1H + 5.0f;
        float row2H = 18.0f;
        float bw = (mW - pad * 2.0f - gap * 3.0f) / 4.0f;
        if (mgr.hasUndoSnapshot() && isInside(mx, my, modX + pad, row2Y, bw, row2H)) {
            if (mgr.restoreUndoSnapshot()) {
                refreshProfiles();
                fireChanged();
                notifyUser(host, "Откат выполнен");
            }
            return true;
        }
        float b2x = modX + pad + (bw + gap);
        if (mgr.hasUserDefault() && isInside(mx, my, b2x, row2Y, bw, row2H)) {
            if (mgr.restoreUserDefault()) {
                refreshProfiles();
                fireChanged();
                notifyUser(host, "Восстановлен «Мой Default»");
            }
            return true;
        }
        float b3x = modX + pad + (bw + gap) * 2.0f;
        if (isInside(mx, my, b3x, row2Y, bw, row2H)) {
            mgr.saveUserDefault();
            notifyUser(host, "Эталон «Мой Default» сохранён");
            return true;
        }
        float b4x = modX + pad + (bw + gap) * 3.0f;
        if (isInside(mx, my, b4x, row2Y, bw, row2H)) {
            mgr.resetToEmptyDefault();
            refreshProfiles();
            fireChanged();
            notifyUser(host, "Сброс выполнен (Undo сохранён)");
            return true;
        }

        float listX = modX + pad;
        float listY = row2Y + row2H + 7.0f;
        float listW = mW - pad * 2.0f;
        float listH = Math.max(50.0f, modY + mH - 12.0f - listY);
        float rowW = maxScroll > 1.0f ? listW - 5.0f : listW;

        if (isInside(mx, my, listX, listY, listW, listH)) {
            for (int i = 0; i < profiles.size(); i++) {
                AutoBuyConfigManager.ProfileSummary p = profiles.get(i);
                float ry = listY + i * (ROW_H + ROW_GAP) - scroll;
                if (!isInside(mx, my, listX, ry, rowW, ROW_H)) continue;

                boolean isDef = AutoBuyConfigManager.DEFAULT_PROFILE.equalsIgnoreCase(p.name());
                float btnY = ry + (ROW_H - 16.0f) * 0.5f;
                float curX = listX + rowW - 5.0f;
                if (!isDef) {
                    curX -= 24.0f;
                    if (isInside(mx, my, curX, btnY, 24.0f, 16.0f)) {
                        if (mgr.deleteProfile(p.name())) {
                            refreshProfiles();
                            fireChanged();
                            notifyUser(host, "Удалён профиль: " + p.name());
                        }
                        return true;
                    }
                    curX -= 3.0f;
                    curX -= 26.0f;
                    if (isInside(mx, my, curX, btnY, 26.0f, 16.0f)) {
                        if (nameInput.trim().isEmpty()) {
                            nameInput = p.name();
                            inputFocused = true;
                            notifyUser(host, "Введите новое имя и нажмите Ren");
                        } else if (mgr.renameProfile(p.name(), nameInput.trim())) {
                            nameInput = "";
                            refreshProfiles();
                            fireChanged();
                            notifyUser(host, "Профиль переименован");
                        } else {
                            notifyUser(host, "Не удалось переименовать");
                        }
                        return true;
                    }
                    curX -= 3.0f;
                }
                curX -= 28.0f;
                if (isInside(mx, my, curX, btnY, 28.0f, 16.0f)) {
                    if (mgr.setAutoLoadProfile(p.name())) {
                        refreshProfiles();
                        notifyUser(host, "Автозагрузка: " + p.name());
                    }
                    return true;
                }
                curX -= 3.0f;
                curX -= 28.0f;
                if (isInside(mx, my, curX, btnY, 28.0f, 16.0f)) {
                    if (mgr.saveProfile(p.name())) {
                        refreshProfiles();
                        fireChanged();
                        notifyUser(host, "Сохранено в: " + p.name());
                    }
                    return true;
                }
                curX -= 3.0f;
                curX -= 30.0f;
                if (isInside(mx, my, curX, btnY, 30.0f, 16.0f)) {
                    if (mgr.loadProfile(p.name())) {
                        refreshProfiles();
                        fireChanged();
                        notifyUser(host, "Загружен профиль: " + p.name());
                    }
                    return true;
                }
                return true;
            }
        }
        return true;
    }

    public boolean mouseScrolled(double verticalAmount) {
        if (!open) return false;
        targetScroll = SmoothScrollUtil.clampTarget(targetScroll - (float) (verticalAmount * 22.0), maxScroll);
        return true;
    }

    public boolean keyPressed(KeyEvent input, ClickGuiScreen host) {
        if (!open) return false;
        int key = input.key();
        if (key == InputConstants.KEY_ESCAPE) {
            if (inputFocused) {
                inputFocused = false;
            } else {
                close();
            }
            return true;
        }
        boolean ctrl = input.hasControlDownWithQuirk();
        if (ctrl && key == InputConstants.KEY_V) {
            Minecraft mc = Minecraft.getInstance();
            String clip = (mc != null && mc.keyboardHandler != null) ? mc.keyboardHandler.getClipboard() : "";
            if (clip != null && clip.trim().startsWith("OC_AB1:")) {
                pasteImportCode(host);
                return true;
            }
            if (inputFocused && clip != null) {
                String cleaned = clip.replaceAll("[\\r\\n]+", " ").trim();
                String next = nameInput + cleaned;
                nameInput = next.substring(0, Math.min(32, next.length()));
                return true;
            }
        }
        if (ctrl && key == InputConstants.KEY_C && !inputFocused) {
            copyActiveCode(host);
            return true;
        }
        if (inputFocused) {
            if (key == InputConstants.KEY_BACKSPACE && !nameInput.isEmpty()) {
                nameInput = ctrl ? "" : nameInput.substring(0, nameInput.length() - 1);
                return true;
            }
            if (key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER) {
                createFromInput(host);
                return true;
            }
        }
        return true;
    }

    public boolean charTyped(String ch) {
        if (!open || !inputFocused || ch == null || ch.isEmpty()) return open;
        char c = ch.charAt(0);
        if (nameInput.length() < 32 && c >= ' ' && c != 127 && c != '/' && c != '\\') {
            nameInput += c;
        }
        return true;
    }

    private void createFromInput(ClickGuiScreen host) {
        String raw = nameInput.trim();
        if (raw.isEmpty()) {
            notifyUser(host, "Введите имя профиля");
            return;
        }
        if (AutoBuyConfigManager.getInstance().createProfile(raw, true)) {
            nameInput = "";
            inputFocused = false;
            refreshProfiles();
            fireChanged();
            notifyUser(host, "Создан профиль: " + AutoBuyConfigManager.getInstance().getActiveProfileName());
        } else {
            notifyUser(host, "Профиль уже существует или имя недопустимо");
        }
    }

    private void copyActiveCode(ClickGuiScreen host) {
        try {
            String code = AutoBuyConfigManager.getInstance().exportActiveProfileCode();
            Minecraft mc = Minecraft.getInstance();
            if (mc != null && mc.keyboardHandler != null) {
                mc.keyboardHandler.setClipboard(code);
            }
            notifyUser(host, "Скопирован код OC_AB1: (" + code.length() + " симв.)");
        } catch (Exception e) {
            notifyUser(host, "Ошибка экспорта: " + e.getMessage());
        }
    }

    private void pasteImportCode(ClickGuiScreen host) {
        Minecraft mc = Minecraft.getInstance();
        String clip = (mc != null && mc.keyboardHandler != null) ? mc.keyboardHandler.getClipboard() : "";
        try {
            String preferred = nameInput.trim().isEmpty() ? null : nameInput.trim();
            String imported = AutoBuyConfigManager.getInstance().importProfileCode(clip, preferred);
            nameInput = "";
            inputFocused = false;
            refreshProfiles();
            fireChanged();
            notifyUser(host, "Импортирован профиль: " + imported);
        } catch (Exception e) {
            notifyUser(host, "Ошибка импорта: " + e.getMessage());
        }
    }

    private void fireChanged() {
        if (onChanged != null) {
            onChanged.run();
        }
    }

    private static String formatShortTime(long ms) {
        return new SimpleDateFormat("HH:mm", Locale.ROOT).format(new Date(ms));
    }

    private static void notifyUser(ClickGuiScreen host, String msg) {
        if (host != null) {
            host.showToast(msg);
        } else {
            ChatUtils.sendClientMessage("§6[AutoBuy] §f" + msg);
        }
    }

    private static void drawChrome(GuiGraphicsExtractor context, float mx, float my, float mW, float mH,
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

    private static void drawBtn(GuiGraphicsExtractor context, float x, float y, float w, float h,
                                String label, int color, boolean active, boolean hov, float alpha) {
        int bg = active ? ColorUtils.withAlpha(color, hov ? 92 : 62)
                : (hov ? SystemTheme.elevated() : SystemTheme.bg());
        Render2DHelper.drawRoundedRectFloat(context, x, y, w, h, 4.0f, SystemTheme.fade(bg, alpha));
        Render2DHelper.drawRoundedOutlineFloat(context, x, y, w, h, 4.0f, 0.75f,
                (active || hov) ? ColorUtils.withAlphaFactor(color, alpha * 0.85f)
                        : SystemTheme.fade(SystemTheme.border(), alpha * 0.75f));
        String shown = Render2DHelper.trimToWidth(label, 0.58f, Math.max(8.0f, w - 6.0f));
        float tw = Render2DHelper.getTextWidth(shown, 0.58f);
        int txtCol = active ? SystemTheme.foreground() : (hov ? color : SystemTheme.foreground());
        Render2DHelper.drawScaledText(context, shown, x + (w - tw) * 0.5f, y + (h - 6.0f) * 0.5f,
                ColorUtils.withAlphaFactor(txtCol, alpha), 0.58f, false);
    }

    private static boolean isInside(double mx, double my, float x, float y, float w, float h) {
        return mx >= x && mx <= x + w && my >= y && my <= y + h;
    }
}
