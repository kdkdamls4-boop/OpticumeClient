package dev.opticumeclient.client.gui;

import com.mojang.blaze3d.platform.InputConstants;
import dev.opticumeclient.client.render.ColorUtils;
import dev.opticumeclient.client.render.Render2DHelper;
import dev.opticumeclient.client.render.ThemeManager;
import dev.opticumeclient.client.render.ThemeShimmerScope;
import dev.opticumeclient.client.script.ScriptManager;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.util.Mth;

import java.util.List;

/**
 * ClickGUI Scripts (.oc 2.0) management page: create templates, toggle persistence,
 * run on demand, inspect parse/runtime diagnostics, and open the scripts directory.
 */
public final class ScriptsPage {
    private String nameInput = "";
    private boolean inputFocused = false;
    private float scroll = 0.0f;
    private float targetScroll = 0.0f;
    private float maxScroll = 0.0f;

    public void unfocus() {
        inputFocused = false;
    }

    public boolean isTyping() {
        return inputFocused;
    }

    public void resetScroll() {
        scroll = 0.0f;
        targetScroll = 0.0f;
    }

    public void render(GuiGraphicsExtractor context, float dt, float x, float y, float w, float h,
                       int mouseX, int mouseY, float alpha, ClickGuiScreen.HoverTarget hoverTarget) {
        float pad = 12.0f;
        float ix = x + pad;
        float iy = y + pad;
        float iw = w - pad * 2.0f;
        float ih = h - pad * 2.0f;

        // Top Bar: [New script name..] [Create] [Reload] [Folder]
        float barH = 24.0f;
        float createW = 48.0f;
        float reloadW = 48.0f;
        float folderW = 48.0f;
        float gap = 5.0f;
        float boxW = Math.max(70.0f, iw - createW - reloadW - folderW - gap * 3.0f);

        int accent = ThemeManager.getInstance().getAccentColor(ThemeShimmerScope.GUI_ACCENTS, 0);
        Render2DHelper.drawRoundedRectFloat(context, ix, iy, boxW, barH, 6.5f, SystemTheme.fade(SystemTheme.bg(), alpha));
        Render2DHelper.drawRoundedOutlineFloat(context, ix, iy, boxW, barH, 6.5f, 1.0f,
                SystemTheme.fade(inputFocused ? accent : SystemTheme.border(), alpha));

        String caret = inputFocused && (System.currentTimeMillis() / 500L) % 2L == 0L ? "|" : "";
        String boxTxt = nameInput.isEmpty() && !inputFocused ? "New script name..." : nameInput + caret;
        int txtCol = nameInput.isEmpty() && !inputFocused ? SystemTheme.mutedFg() : SystemTheme.foreground();
        Render2DHelper.drawScaledText(context, Render2DHelper.trimToWidth(boxTxt, 0.80f, boxW - 14.0f),
                ix + 8.0f, iy + 8.5f, SystemTheme.fade(txtCol, alpha), 0.80f, false);

        float createX = ix + boxW + gap;
        drawHeaderBtn(context, createX, iy, createW, barH, "Create", mouseX, mouseY, accent, alpha);

        float reloadX = createX + createW + gap;
        drawHeaderBtn(context, reloadX, iy, reloadW, barH, "Reload", mouseX, mouseY, accent, alpha);

        float folderX = reloadX + reloadW + gap;
        drawHeaderBtn(context, folderX, iy, folderW, barH, "Folder", mouseX, mouseY, accent, alpha);

        // Scripts list
        List<ScriptManager.LoadedScript> scripts = ScriptManager.getInstance().getScripts();
        float listY = iy + barH + 8.0f;
        float listH = Math.max(24.0f, ih - barH - 8.0f);

        if (scripts.isEmpty()) {
            maxScroll = 0.0f;
            scroll = 0.0f;
            targetScroll = 0.0f;
            Render2DHelper.drawRoundedRectFloat(context, ix, listY, iw, listH, 8.0f,
                    SystemTheme.fade(SystemTheme.bg(), alpha * 0.85f));
            Render2DHelper.drawRoundedOutlineFloat(context, ix, listY, iw, listH, 8.0f, 1.0f,
                    SystemTheme.fade(SystemTheme.border(), alpha));
            float cy = listY + listH * 0.5f - 14.0f;
            Render2DHelper.drawCenteredText(context, "No .oc scripts loaded", ix + iw * 0.5f, cy,
                    SystemTheme.fade(SystemTheme.foreground(), alpha), false);
            String hint = "Type a name above and click Create for a .oc 2.0 template";
            Render2DHelper.drawScaledText(context, Render2DHelper.trimToWidth(hint, 0.72f, iw - 20.0f),
                    ix + (iw - Math.min(iw - 20.0f, Render2DHelper.getTextWidth(hint, 0.72f))) * 0.5f,
                    cy + 14.0f, SystemTheme.fade(SystemTheme.mutedFg(), alpha), 0.72f, false);
            return;
        }

        float rowH = 42.0f;
        float rowGap = 6.0f;
        float sbReserve = 5.0f;
        float cardW = iw - sbReserve;
        float totalH = Math.max(0.0f, scripts.size() * (rowH + rowGap) - rowGap);
        maxScroll = Math.max(0.0f, totalH - listH);
        targetScroll = Mth.clamp(targetScroll, 0.0f, maxScroll);
        scroll += (targetScroll - scroll) * (1.0f - (float) Math.exp(-16.0f * dt));

        context.enableScissor(Math.round(ix - 1), Math.round(listY - 1), Math.round(ix + cardW + 1), Math.round(listY + listH + 1));
        try {
            boolean allowHover = isInside(mouseX, mouseY, ix, listY, cardW, listH);

            for (int i = 0; i < scripts.size(); i++) {
                ScriptManager.LoadedScript s = scripts.get(i);
                float ry = listY + i * (rowH + rowGap) - scroll;
                if (ry + rowH < listY || ry > listY + listH) continue;

                boolean hasErrors = !s.parseErrors.isEmpty() || !s.lastRuntimeError.isEmpty();
                int outlineCol = hasErrors ? SystemTheme.DANGER : (s.enabled ? accent : SystemTheme.border());
                Render2DHelper.drawRoundedRectFloat(context, ix, ry, cardW, rowH, 7.5f, SystemTheme.fade(SystemTheme.bg(), alpha));
                Render2DHelper.drawRoundedOutlineFloat(context, ix, ry, cardW, rowH, 7.5f, 1.0f,
                        SystemTheme.fade(outlineCol, alpha * (s.enabled || hasErrors ? 0.9f : 1.0f)));

                // Right action buttons: [ON/OFF] [Run] [Del]
                float curX = ix + cardW - 8.0f;
                float ah = 18.0f;
                float ay = ry + (rowH - ah) * 0.5f;

                curX -= 30.0f;
                drawSmallBtn(context, curX, ay, 30.0f, ah, "Del", mouseX, mouseY, SystemTheme.DANGER, false, alpha, allowHover);
                curX -= 5.0f;

                curX -= 32.0f;
                drawSmallBtn(context, curX, ay, 32.0f, ah, "Run", mouseX, mouseY, accent, false, alpha, allowHover);
                curX -= 5.0f;

                curX -= 36.0f;
                drawSmallBtn(context, curX, ay, 36.0f, ah, s.enabled ? "ON" : "OFF", mouseX, mouseY,
                        SystemTheme.SUCCESS, s.enabled, alpha, allowHover);

                float textMaxW = Math.max(40.0f, curX - (ix + 10.0f) - 8.0f);
                String title = Render2DHelper.trimToWidth(s.name + ".oc", 0.88f, textMaxW - 54.0f);
                Render2DHelper.drawScaledText(context, title, ix + 10.0f, ry + 8.0f,
                        SystemTheme.fade(SystemTheme.foreground(), alpha), 0.88f, false);

                float badgeX = ix + 10.0f + Render2DHelper.getTextWidth(title, 0.88f) + 6.0f;
                String ruleTag = s.rules.size() + (s.rules.size() == 1 ? " rule" : " rules");
                float tagW = Render2DHelper.getTextWidth(ruleTag, 0.64f) + 8.0f;
                if (badgeX + tagW <= curX - 6.0f) {
                    Render2DHelper.drawRoundedRectFloat(context, badgeX, ry + 7.5f, tagW, 12.0f, 3.5f,
                            SystemTheme.fade(SystemTheme.elevated(), alpha));
                    Render2DHelper.drawScaledText(context, ruleTag, badgeX + 4.0f, ry + 10.0f,
                            SystemTheme.fade(SystemTheme.mutedFg(), alpha), 0.64f, false);
                    badgeX += tagW + 4.0f;
                }

                if (!s.parseErrors.isEmpty()) {
                    String errBadge = "! " + s.parseErrors.size() + " err";
                    float errW = Render2DHelper.getTextWidth(errBadge, 0.64f) + 8.0f;
                    if (badgeX + errW <= curX - 6.0f) {
                        Render2DHelper.drawRoundedRectFloat(context, badgeX, ry + 7.5f, errW, 12.0f, 3.5f,
                                ColorUtils.withAlpha(SystemTheme.DANGER, Math.round(45 * alpha)));
                        Render2DHelper.drawScaledText(context, errBadge, badgeX + 4.0f, ry + 10.0f,
                                SystemTheme.fade(SystemTheme.DANGER, alpha), 0.64f, false);
                        if (allowHover && hoverTarget != null && isInside(mouseX, mouseY, badgeX, ry + 6.0f, errW, 15.0f)) {
                            hoverTarget.title = s.name + ".oc — Parse Errors";
                            hoverTarget.description = String.join(" | ", s.parseErrors);
                        }
                    }
                }

                String meta = formatMetrics(s);
                int metaCol = hasErrors ? SystemTheme.DANGER : SystemTheme.mutedFg();
                if (!s.parseErrors.isEmpty()) {
                    meta = s.parseErrors.get(0);
                } else if (!s.lastRuntimeError.isEmpty()) {
                    meta = "Runtime: " + s.lastRuntimeError;
                }
                Render2DHelper.drawScaledText(context, Render2DHelper.trimToWidth(meta, 0.70f, textMaxW),
                        ix + 10.0f, ry + 24.0f, SystemTheme.fade(metaCol, alpha), 0.70f, false);

                if (allowHover && hoverTarget != null && hoverTarget.title == null
                        && isInside(mouseX, mouseY, ix, ry, curX - ix - 4.0f, rowH)) {
                    hoverTarget.title = s.name + ".oc (" + (s.enabled ? "Enabled" : "Disabled") + ")";
                    hoverTarget.description = hasErrors
                            ? String.join(" | ", s.parseErrors) + (s.lastRuntimeError.isEmpty() ? "" : " | " + s.lastRuntimeError)
                            : formatMetrics(s) + " · " + s.rules.size() + " rules loaded";
                }
            }
        } finally {
            context.disableScissor();
        }

        if (maxScroll > 1.0f) {
            float thumbH = Math.max(18.0f, listH * (listH / totalH));
            float thumbY = listY + (listH - thumbH) * (scroll / maxScroll);
            Render2DHelper.drawRoundedRectFloat(context, ix + iw - 2.5f, thumbY, 2.0f, thumbH, 1.0f,
                    SystemTheme.fade(SystemTheme.border(), alpha));
        }
    }

    public boolean mouseClicked(double mx, double my, int button, float x, float y, float w, float h, ClickGuiScreen host) {
        if (button != 0) return false;
        float pad = 12.0f;
        float ix = x + pad;
        float iy = y + pad;
        float iw = w - pad * 2.0f;
        float ih = h - pad * 2.0f;

        float barH = 24.0f;
        float createW = 48.0f;
        float reloadW = 48.0f;
        float folderW = 48.0f;
        float gap = 5.0f;
        float boxW = Math.max(70.0f, iw - createW - reloadW - folderW - gap * 3.0f);

        if (isInside(mx, my, ix, iy, boxW, barH)) {
            inputFocused = true;
            return true;
        }
        float createX = ix + boxW + gap;
        if (isInside(mx, my, createX, iy, createW, barH)) {
            createScript(host);
            return true;
        }
        float reloadX = createX + createW + gap;
        if (isInside(mx, my, reloadX, iy, reloadW, barH)) {
            inputFocused = false;
            int cnt = ScriptManager.getInstance().reload();
            host.showToast(cnt >= 0 ? ("Reloaded " + cnt + " scripts") : "Failed to reload scripts");
            return true;
        }
        float folderX = reloadX + reloadW + gap;
        if (isInside(mx, my, folderX, iy, folderW, barH)) {
            inputFocused = false;
            ScriptManager.getInstance().openScriptsFolder();
            host.showToast("Opened scripts folder");
            return true;
        }
        inputFocused = false;

        List<ScriptManager.LoadedScript> scripts = ScriptManager.getInstance().getScripts();
        float listY = iy + barH + 8.0f;
        float listH = Math.max(24.0f, ih - barH - 8.0f);
        if (!isInside(mx, my, ix, listY, iw, listH)) {
            return false;
        }

        float rowH = 42.0f;
        float rowGap = 6.0f;
        float cardW = iw - 5.0f;
        for (int i = 0; i < scripts.size(); i++) {
            ScriptManager.LoadedScript s = scripts.get(i);
            float ry = listY + i * (rowH + rowGap) - scroll;
            if (my < ry || my > ry + rowH) continue;

            float curX = ix + cardW - 8.0f;
            float ah = 18.0f;
            float ay = ry + (rowH - ah) * 0.5f;

            curX -= 30.0f;
            if (isInside(mx, my, curX, ay, 30.0f, ah)) {
                if (ScriptManager.getInstance().deleteScript(s.name)) {
                    host.showToast("Deleted '" + s.name + ".oc'");
                } else {
                    host.showToast("Failed to delete '" + s.name + "'");
                }
                return true;
            }
            curX -= 5.0f;

            curX -= 32.0f;
            if (isInside(mx, my, curX, ay, 32.0f, ah)) {
                if (ScriptManager.getInstance().runOnce(s.name)) {
                    host.showToast("Executed '" + s.name + "'");
                } else {
                    host.showToast("Cannot run '" + s.name + "'");
                }
                return true;
            }
            curX -= 5.0f;

            curX -= 36.0f;
            if (isInside(mx, my, curX, ay, 36.0f, ah)) {
                boolean next = !s.enabled;
                ScriptManager.getInstance().setScriptEnabled(s.name, next);
                host.showToast(s.name + ": " + (next ? "ON" : "OFF"));
                return true;
            }
        }
        return false;
    }

    public boolean mouseScrolled(double verticalAmount) {
        targetScroll = Mth.clamp(targetScroll - (float) (verticalAmount * 24.0f), 0.0f, maxScroll);
        return true;
    }

    public boolean keyPressed(KeyEvent input, ClickGuiScreen host) {
        if (!inputFocused) return false;
        int key = input.key();
        boolean ctrlDown = input.hasControlDownWithQuirk();
        if (key == InputConstants.KEY_BACKSPACE && !nameInput.isEmpty()) {
            nameInput = ctrlDown ? "" : nameInput.substring(0, nameInput.length() - 1);
            return true;
        }
        if ((input.isPaste() || (ctrlDown && key == InputConstants.KEY_V))) {
            Minecraft mc = Minecraft.getInstance();
            if (mc != null && mc.keyboardHandler != null) {
                String clip = mc.keyboardHandler.getClipboard();
                if (clip != null) {
                    String cleaned = clip.replaceAll("[^a-zA-Z0-9._ -]", "").trim();
                    String combined = nameInput + cleaned;
                    nameInput = combined.substring(0, Math.min(28, combined.length()));
                }
            }
            return true;
        }
        if (key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER) {
            createScript(host);
            return true;
        }
        if (key == InputConstants.KEY_ESCAPE) {
            inputFocused = false;
            return true;
        }
        return true;
    }

    public boolean charTyped(String ch) {
        if (!inputFocused || ch == null || ch.isEmpty()) return false;
        char c = ch.charAt(0);
        if (nameInput.length() < 28 && (Character.isLetterOrDigit(c) || c == '_' || c == '-' || c == '.' || c == ' ')) {
            nameInput += c;
        }
        return true;
    }

    private void createScript(ClickGuiScreen host) {
        inputFocused = false;
        String created = ScriptManager.getInstance().createTemplateScript(nameInput);
        if (created != null) {
            nameInput = "";
            targetScroll = Float.MAX_VALUE;
            host.showToast("Created '" + created + ".oc'");
        } else {
            host.showToast("Failed to create script");
        }
    }

    private static String formatMetrics(ScriptManager.LoadedScript s) {
        if (s.lastTriggeredAtMs <= 0L) {
            return "Never triggered · " + s.triggerCount + " runs";
        }
        long agoSec = Math.max(0L, (System.currentTimeMillis() - s.lastTriggeredAtMs) / 1000L);
        return "Last: " + agoSec + "s ago · " + s.triggerCount + " runs";
    }

    private static void drawHeaderBtn(GuiGraphicsExtractor context, float x, float y, float w, float h,
                                      String label, int mouseX, int mouseY, int accent, float alpha) {
        boolean hov = isInside(mouseX, mouseY, x, y, w, h);
        Render2DHelper.drawRoundedRectFloat(context, x, y, w, h, 6.5f,
                SystemTheme.fade(hov ? accent : SystemTheme.elevated(), alpha));
        Render2DHelper.drawRoundedOutlineFloat(context, x, y, w, h, 6.5f, 1.0f,
                SystemTheme.fade(hov ? accent : SystemTheme.border(), alpha));
        Render2DHelper.drawScaledText(context, label,
                x + (w - Render2DHelper.getTextWidth(label, 0.76f)) * 0.5f,
                y + 8.5f,
                SystemTheme.fade(hov ? SystemTheme.contrastOn(accent) : SystemTheme.foreground(), alpha), 0.76f, false);
    }

    private static void drawSmallBtn(GuiGraphicsExtractor context, float x, float y, float w, float h,
                                     String label, int mouseX, int mouseY, int accent, boolean active,
                                     float alpha, boolean allowHover) {
        boolean hov = allowHover && isInside(mouseX, mouseY, x, y, w, h);
        int fill = active ? accent : (hov ? SystemTheme.elevated() : SystemTheme.surface());
        int outline = active || hov ? accent : SystemTheme.border();
        Render2DHelper.drawRoundedRectFloat(context, x, y, w, h, 4.0f, SystemTheme.fade(fill, alpha));
        Render2DHelper.drawRoundedOutlineFloat(context, x, y, w, h, 4.0f, 1.0f, SystemTheme.fade(outline, alpha));
        int tc = active ? SystemTheme.contrastOn(accent)
                : (hov ? (SystemTheme.isDark() ? accent : SystemTheme.ensureContrastOn(accent, SystemTheme.elevated())) : SystemTheme.foreground());
        Render2DHelper.drawScaledText(context, label,
                x + (w - Render2DHelper.getTextWidth(label, 0.72f)) * 0.5f,
                y + 5.0f, SystemTheme.fade(tc, alpha), 0.72f, false);
    }

    private static boolean isInside(double mx, double my, float x, float y, float w, float h) {
        return mx >= x && mx <= x + w && my >= y && my <= y + h;
    }
}
