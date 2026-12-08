package dev.opticumeclient.client.gui;

import com.mojang.blaze3d.platform.InputConstants;
import dev.opticumeclient.client.command.CommandFix;
import dev.opticumeclient.client.config.ConfigManager;
import dev.opticumeclient.client.config.ServerAutoConfigManager;
import dev.opticumeclient.client.friend.FriendManager;
import dev.opticumeclient.client.render.Render2DHelper;
import dev.opticumeclient.client.util.ServerDetection;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.core.UUIDUtil;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

/**
 * Configs and Friends management pages rendered directly inside System ClickGUI's ContentArea.
 */
public final class SystemPages {
    private String configInput = "";
    private boolean configInputFocused = false;
    private float configScroll = 0.0f;
    private float configTargetScroll = 0.0f;
    private float configMaxScroll = 0.0f;
    private boolean autoRulesExpanded = false;
    private float autoRulesScroll = 0.0f;
    private float autoRulesTargetScroll = 0.0f;
    private float autoRulesMaxScroll = 0.0f;
    private float lastAcRulesX = 0.0f;
    private float lastAcRulesW = 0.0f;
    private float lastAcRulesY = 0.0f;
    private float lastAcRulesH = 0.0f;

    private String friendInput = "";
    private boolean friendInputFocused = false;
    private float friendScroll = 0.0f;
    private float friendTargetScroll = 0.0f;
    private float friendMaxScroll = 0.0f;
    private float onlineScroll = 0.0f;
    private float onlineTargetScroll = 0.0f;
    private float onlineMaxScroll = 0.0f;

    public void unfocusAll() {
        configInputFocused = false;
        friendInputFocused = false;
    }

    public boolean hasFocusedInput() {
        return configInputFocused || friendInputFocused;
    }

    public void resetScroll() {
        configScroll = 0.0f;
        configTargetScroll = 0.0f;
        autoRulesScroll = 0.0f;
        autoRulesTargetScroll = 0.0f;
        friendScroll = 0.0f;
        friendTargetScroll = 0.0f;
        onlineScroll = 0.0f;
        onlineTargetScroll = 0.0f;
    }

    public void renderConfigs(GuiGraphicsExtractor context, float x, float y, float w, float h, int mouseX, int mouseY, float alpha) {
        renderConfigs(context, 0.016f, x, y, w, h, mouseX, mouseY, alpha);
    }

    public void renderConfigs(GuiGraphicsExtractor context, float dt, float x, float y, float w, float h,
                              int mouseX, int mouseY, float alpha) {
        float pad = 12.0f;
        float ix = x + pad;
        float iy = y + pad;
        float iw = w - pad * 2.0f;

        // Top Save / Copy / Paste Bar (fits Mini 545x335 where iw = 384px)
        float barH = 24.0f;
        float saveW = 48.0f;
        float copyW = 50.0f;
        float pasteW = 52.0f;
        float gap = 5.0f;
        float boxW = Math.max(80.0f, iw - saveW - copyW - pasteW - gap * 3.0f);
        Render2DHelper.drawRoundedRectFloat(context, ix, iy, boxW, barH, 6.5f, SystemTheme.fade(SystemTheme.bg(), alpha));
        Render2DHelper.drawRoundedOutlineFloat(context, ix, iy, boxW, barH, 6.5f, 1.0f,
                SystemTheme.fade(configInputFocused ? SystemTheme.primary() : SystemTheme.border(), alpha));

        String caret = configInputFocused && (System.currentTimeMillis() / 500L) % 2L == 0 ? "|" : "";
        String boxTxt = configInput.isEmpty() && !configInputFocused ? "New config name..." : configInput + caret;
        int txtCol = configInput.isEmpty() && !configInputFocused ? SystemTheme.mutedFg() : SystemTheme.foreground();
        Render2DHelper.drawScaledText(context, Render2DHelper.trimToWidth(boxTxt, 0.80f, boxW - 14.0f),
                ix + 8.0f, iy + 8.5f, SystemTheme.fade(txtCol, alpha), 0.80f, false);

        float saveX = ix + boxW + gap;
        boolean saveHov = isInside(mouseX, mouseY, saveX, iy, saveW, barH);
        drawTopActionBtn(context, saveX, iy, saveW, barH, "Save", saveHov, false, alpha);

        float copyX = saveX + saveW + gap;
        boolean copyHov = isInside(mouseX, mouseY, copyX, iy, copyW, barH);
        drawTopActionBtn(context, copyX, iy, copyW, barH, "Copy", copyHov, false, alpha);

        float pasteX = copyX + copyW + gap;
        boolean pasteHov = isInside(mouseX, mouseY, pasteX, iy, pasteW, barH);
        drawTopActionBtn(context, pasteX, iy, pasteW, barH, "Paste", pasteHov, false, alpha);

        // Compact Server Auto-Config Panel
        ServerAutoConfigManager sac = ServerAutoConfigManager.getInstance();
        List<ServerAutoConfigManager.ServerMapping> rules = sac.getMappings();
        float acY = iy + barH + 7.0f;
        float rulesBoxH = autoRulesExpanded ? Math.min(82.0f, Math.max(24.0f, rules.size() * 20.0f + 4.0f)) : 0.0f;
        float acH = autoRulesExpanded ? (42.0f + rulesBoxH + 5.0f) : 42.0f;

        Render2DHelper.drawRoundedRectFloat(context, ix, acY, iw, acH, 7.0f, SystemTheme.fade(SystemTheme.bg(), alpha));
        Render2DHelper.drawRoundedOutlineFloat(context, ix, acY, iw, acH, 7.0f, 1.0f,
                SystemTheme.fade(sac.isEnabled() ? SystemTheme.primary() : SystemTheme.border(), alpha * 0.75f));

        float acPad = 6.0f;
        float acX = ix + acPad;
        float acW = iw - acPad * 2.0f;
        float btnGap = 5.0f;
        float acBtnY = acY + 5.0f;
        float acBtnH = 16.0f;
        float toggleW = Math.round((acW - btnGap * 3.0f) * 0.28f);
        float restoreW = Math.round((acW - btnGap * 3.0f) * 0.23f);
        float bindW = Math.round((acW - btnGap * 3.0f) * 0.27f);
        float rulesW = acW - toggleW - restoreW - bindW - btnGap * 3.0f;

        boolean acOn = sac.isEnabled();
        drawSmallBtn(context, acX, acBtnY, toggleW, acBtnH, "Auto-Switch: " + (acOn ? "ON" : "OFF"),
                mouseX, mouseY, SystemTheme.primary(), acOn, alpha);
        float restoreX = acX + toggleW + btnGap;
        boolean restOn = sac.isRestoreOnDisconnect();
        drawSmallBtn(context, restoreX, acBtnY, restoreW, acBtnH, "Restore: " + (restOn ? "ON" : "OFF"),
                mouseX, mouseY, SystemTheme.SUCCESS, restOn, alpha);
        float bindX = restoreX + restoreW + btnGap;
        drawSmallBtn(context, bindX, acBtnY, bindW, acBtnH, "+ Bind Server",
                mouseX, mouseY, SystemTheme.primary(), false, alpha);
        float rulesX = bindX + bindW + btnGap;
        drawSmallBtn(context, rulesX, acBtnY, rulesW, acBtnH, "Rules (" + rules.size() + ")",
                mouseX, mouseY, SystemTheme.primary(), autoRulesExpanded, alpha);

        String host = ServerAutoConfigManager.normalizeHost(ServerDetection.serverAddress());
        String statusTxt;
        int statusCol;
        if (host.isEmpty()) {
            statusTxt = "Auto-Config: connect to a server to bind or auto-switch";
            statusCol = SystemTheme.mutedFg();
        } else if (sac.isAutoSwitchedActive()) {
            statusTxt = "Server: " + host + " -> " + sac.getLastMatchedConfig() + " (auto)";
            statusCol = SystemTheme.SUCCESS;
        } else {
            ServerAutoConfigManager.ServerMapping match = sac.findMatchingRule(host);
            statusTxt = "Server: " + host + " -> " + (match != null ? match.configName() : "no rule");
            statusCol = match != null ? SystemTheme.primary() : SystemTheme.mutedFg();
        }
        Render2DHelper.drawScaledText(context, Render2DHelper.trimToWidth(statusTxt, 0.72f, acW),
                acX + 2.0f, acY + 26.0f, SystemTheme.fade(statusCol, alpha), 0.72f, false);

        if (autoRulesExpanded) {
            float rY = acY + 41.0f;
            lastAcRulesX = acX;
            lastAcRulesW = acW;
            lastAcRulesY = rY;
            lastAcRulesH = rulesBoxH;
            float ruleRowH = 18.0f;
            float ruleGap = 2.0f;
            float totalRulesH = Math.max(0.0f, rules.size() * (ruleRowH + ruleGap) - ruleGap);
            autoRulesMaxScroll = Math.max(0.0f, totalRulesH - rulesBoxH);
            autoRulesTargetScroll = SmoothScrollUtil.clampTarget(autoRulesTargetScroll, autoRulesMaxScroll);
            autoRulesScroll = SmoothScrollUtil.step(autoRulesScroll, autoRulesTargetScroll, autoRulesMaxScroll, dt);

            float ruleContentW = autoRulesMaxScroll > 1.0f ? acW - 5.0f : acW;
            context.enableScissor(Math.round(acX), Math.round(rY), Math.round(acX + acW), Math.round(rY + rulesBoxH));
            try {
                for (int i = 0; i < rules.size(); i++) {
                    ServerAutoConfigManager.ServerMapping m = rules.get(i);
                    float ry = rY + i * (ruleRowH + ruleGap) - autoRulesScroll;
                    if (ry + ruleRowH < rY || ry > rY + rulesBoxH) continue;
                    Render2DHelper.drawRoundedRectFloat(context, acX, ry, ruleContentW, ruleRowH, 4.5f,
                            SystemTheme.fade(SystemTheme.surface(), alpha));
                    String line = m.pattern() + "  ->  " + m.configName() + (m.builtin() ? " (built-in)" : "");
                    Render2DHelper.drawScaledText(context, Render2DHelper.trimToWidth(line, 0.70f, ruleContentW - 40.0f),
                            acX + 6.0f, ry + 5.5f, SystemTheme.fade(SystemTheme.foreground(), alpha), 0.70f, false);
                    drawSmallBtn(context, acX + ruleContentW - 32.0f, ry + 2.0f, 28.0f, 14.0f, "Del",
                            mouseX, mouseY, SystemTheme.DANGER, false, alpha);
                }
            } finally {
                context.disableScissor();
            }
            if (autoRulesMaxScroll > 1.0f) {
                float viewFrac = rulesBoxH / (rulesBoxH + autoRulesMaxScroll);
                float thumbH = Math.max(12.0f, rulesBoxH * viewFrac);
                float thumbY = rY + (autoRulesScroll / autoRulesMaxScroll) * (rulesBoxH - thumbH);
                Render2DHelper.drawRoundedRectFloat(context, acX + acW - 2.5f, thumbY, 2.0f, thumbH, 1.0f,
                        SystemTheme.fade(SystemTheme.border(), alpha));
            }
        } else {
            lastAcRulesH = 0.0f;
            autoRulesMaxScroll = 0.0f;
            autoRulesScroll = 0.0f;
            autoRulesTargetScroll = 0.0f;
        }

        // Config cards list
        ConfigManager cm = ConfigManager.getInstance();
        List<String> configs = cm.listConfigs();
        float listY = acY + acH + 7.0f;
        float listH = Math.max(24.0f, (y + h - pad) - listY);
        float rowH = 38.0f;
        float rowGap = 7.0f;
        float totalH = Math.max(0.0f, configs.size() * (rowH + rowGap) - rowGap);
        configMaxScroll = Math.max(0.0f, totalH - listH);
        configTargetScroll = SmoothScrollUtil.clampTarget(configTargetScroll, configMaxScroll);
        configScroll = SmoothScrollUtil.step(configScroll, configTargetScroll, configMaxScroll, dt);

        float cardW = configMaxScroll > 1.0f ? iw - 6.0f : iw;
        context.enableScissor(Math.round(ix), Math.round(listY), Math.round(ix + iw), Math.round(listY + listH));
        try {
            for (int i = 0; i < configs.size(); i++) {
                String name = configs.get(i);
                float ry = listY + i * (rowH + rowGap) - configScroll;
                if (ry + rowH < listY || ry > listY + listH) continue;

                boolean active = name.equalsIgnoreCase(cm.getActiveConfigName());
                boolean auto = name.equalsIgnoreCase(cm.getAutoLoadConfigName());
                boolean builtin = cm.isBuiltInPreset(name);

                Render2DHelper.drawRoundedRectFloat(context, ix, ry, cardW, rowH, 8.0f, SystemTheme.fade(SystemTheme.bg(), alpha));
                Render2DHelper.drawRoundedOutlineFloat(context, ix, ry, cardW, rowH, 8.0f, 1.0f,
                        SystemTheme.fade(active ? SystemTheme.primary() : SystemTheme.border(), alpha));

                Render2DHelper.drawScaledText(context, name, ix + 10.0f, ry + 8.0f,
                        SystemTheme.fade(SystemTheme.foreground(), alpha), 0.92f, false);

                String meta = (active ? "Active" : "Preset") + (auto ? "  •  AutoLoad" : "") + (builtin ? "  •  Built-in" : "");
                Render2DHelper.drawScaledText(context, meta, ix + 10.0f, ry + 21.0f,
                        SystemTheme.fade(active ? SystemTheme.SUCCESS : SystemTheme.mutedFg(), alpha), 0.72f, false);

                // Right action buttons: [Load] [Save] [Auto] [Del]
                float curX = ix + cardW - 10.0f;
                float ay = ry + 10.0f;
                float ah = 18.0f;

                boolean readOnlyPreset = cm.isBuiltInPreset(name) && !"Default".equalsIgnoreCase(name);
                if (!cm.isBuiltInPreset(name)) {
                    curX -= 32.0f;
                    drawSmallBtn(context, curX, ay, 32.0f, ah, "Del", mouseX, mouseY, SystemTheme.DANGER, false, alpha);
                    curX -= 5.0f;
                }
                curX -= 36.0f;
                drawSmallBtn(context, curX, ay, 36.0f, ah, "Auto", mouseX, mouseY, SystemTheme.FAVORITE_GOLD, auto, alpha);
                curX -= 5.0f;

                if (!readOnlyPreset) {
                    curX -= 38.0f;
                    drawSmallBtn(context, curX, ay, 38.0f, ah, "Save", mouseX, mouseY, SystemTheme.primary(), false, alpha);
                    curX -= 5.0f;
                }

                curX -= 40.0f;
                drawSmallBtn(context, curX, ay, 40.0f, ah, "Load", mouseX, mouseY, SystemTheme.SUCCESS, active, alpha);
            }
        } finally {
            context.disableScissor();
        }
        if (configMaxScroll > 1.0f) {
            float viewFrac = listH / (listH + configMaxScroll);
            float thumbH = Math.max(18.0f, listH * viewFrac);
            float thumbY = listY + (configScroll / configMaxScroll) * (listH - thumbH);
            Render2DHelper.drawRoundedRectFloat(context, ix + iw - 3.0f, thumbY, 2.2f, thumbH, 1.1f,
                    SystemTheme.fade(SystemTheme.border(), alpha));
        }
    }

    private static void drawTopActionBtn(GuiGraphicsExtractor context, float x, float y, float w, float h,
                                         String label, boolean hovered, boolean active, float alpha) {
        Render2DHelper.drawRoundedRectFloat(context, x, y, w, h, 6.5f,
                SystemTheme.fade(hovered || active ? SystemTheme.primary() : SystemTheme.elevated(), alpha));
        Render2DHelper.drawRoundedOutlineFloat(context, x, y, w, h, 6.5f, 1.0f,
                SystemTheme.fade(hovered || active ? SystemTheme.primary() : SystemTheme.border(), alpha));
        Render2DHelper.drawScaledText(context, label,
                x + (w - Render2DHelper.getTextWidth(label, 0.78f)) * 0.5f,
                y + 8.5f,
                SystemTheme.fade(hovered || active ? SystemTheme.onPrimary() : SystemTheme.foreground(), alpha),
                0.78f, false);
    }

    public boolean clickConfigs(double mx, double my, float x, float y, float w, float h, ClickGuiScreen host) {
        float pad = 12.0f;
        float ix = x + pad;
        float iy = y + pad;
        float iw = w - pad * 2.0f;
        float barH = 24.0f;
        float saveW = 48.0f;
        float copyW = 50.0f;
        float pasteW = 52.0f;
        float gap = 5.0f;
        float boxW = Math.max(80.0f, iw - saveW - copyW - pasteW - gap * 3.0f);

        if (isInside(mx, my, ix, iy, boxW, barH)) {
            configInputFocused = true;
            friendInputFocused = false;
            return true;
        }
        float saveX = ix + boxW + gap;
        if (isInside(mx, my, saveX, iy, saveW, barH)) {
            configInputFocused = false;
            ConfigManager cm = ConfigManager.getInstance();
            String target = configInput.isBlank() ? cm.getActiveConfigName() : configInput.trim();
            cm.saveConfig(target);
            host.showToast("Saved config '" + cm.getActiveConfigName() + "'");
            configInput = "";
            return true;
        }
        float copyX = saveX + saveW + gap;
        if (isInside(mx, my, copyX, iy, copyW, barH)) {
            configInputFocused = false;
            String code = ConfigManager.getInstance().exportActiveConfigCode();
            Minecraft mc = Minecraft.getInstance();
            if (mc != null && mc.keyboardHandler != null) {
                mc.keyboardHandler.setClipboard(code);
            }
            host.showToast("Copied config code");
            return true;
        }
        float pasteX = copyX + copyW + gap;
        if (isInside(mx, my, pasteX, iy, pasteW, barH)) {
            configInputFocused = false;
            Minecraft mc = Minecraft.getInstance();
            String clip = (mc != null && mc.keyboardHandler != null) ? mc.keyboardHandler.getClipboard() : "";
            String preferred = configInput.isBlank() ? null : configInput.trim();
            try {
                String imported = ConfigManager.getInstance().importConfigCode(clip, preferred);
                configInput = "";
                host.showToast("Imported '" + imported + "'");
            } catch (IllegalArgumentException | IllegalStateException e) {
                host.showToast("Import error: " + e.getMessage());
            }
            return true;
        }
        configInputFocused = false;

        // Auto-Config panel clicks
        ServerAutoConfigManager sac = ServerAutoConfigManager.getInstance();
        List<ServerAutoConfigManager.ServerMapping> rules = sac.getMappings();
        float acY = iy + barH + 7.0f;
        float rulesBoxH = autoRulesExpanded ? Math.min(82.0f, Math.max(24.0f, rules.size() * 20.0f + 4.0f)) : 0.0f;
        float acH = autoRulesExpanded ? (42.0f + rulesBoxH + 5.0f) : 42.0f;

        if (isInside(mx, my, ix, acY, iw, acH)) {
            float acPad = 6.0f;
            float acX = ix + acPad;
            float acW = iw - acPad * 2.0f;
            float btnGap = 5.0f;
            float acBtnY = acY + 5.0f;
            float acBtnH = 16.0f;
            float toggleW = Math.round((acW - btnGap * 3.0f) * 0.28f);
            float restoreW = Math.round((acW - btnGap * 3.0f) * 0.23f);
            float bindW = Math.round((acW - btnGap * 3.0f) * 0.27f);
            float rulesW = acW - toggleW - restoreW - bindW - btnGap * 3.0f;

            if (isInside(mx, my, acX, acBtnY, toggleW, acBtnH)) {
                boolean next = !sac.isEnabled();
                sac.setEnabled(next);
                host.showToast("Auto-Switch: " + (next ? "ON" : "OFF"));
                return true;
            }
            float restoreX = acX + toggleW + btnGap;
            if (isInside(mx, my, restoreX, acBtnY, restoreW, acBtnH)) {
                boolean next = !sac.isRestoreOnDisconnect();
                sac.setRestoreOnDisconnect(next);
                host.showToast("Restore on Disconnect: " + (next ? "ON" : "OFF"));
                return true;
            }
            float bindX = restoreX + restoreW + btnGap;
            if (isInside(mx, my, bindX, acBtnY, bindW, acBtnH)) {
                String hostName = ServerAutoConfigManager.normalizeHost(ServerDetection.serverAddress());
                if (hostName.isEmpty()) {
                    host.showToast("Connect to a server first");
                } else {
                    String activeCfg = ConfigManager.getInstance().getActiveConfigName();
                    sac.setRule(hostName, activeCfg);
                    host.showToast("Bound " + hostName + " -> " + activeCfg);
                }
                return true;
            }
            float rulesX = bindX + bindW + btnGap;
            if (isInside(mx, my, rulesX, acBtnY, rulesW, acBtnH)) {
                autoRulesExpanded = !autoRulesExpanded;
                if (!autoRulesExpanded) {
                    autoRulesScroll = 0.0f;
                    autoRulesTargetScroll = 0.0f;
                }
                return true;
            }

            if (autoRulesExpanded) {
                float rY = acY + 41.0f;
                float ruleRowH = 18.0f;
                float ruleGap = 2.0f;
                float ruleContentW = autoRulesMaxScroll > 1.0f ? acW - 5.0f : acW;
                if (isInside(mx, my, acX, rY, acW, rulesBoxH)) {
                    for (int i = 0; i < rules.size(); i++) {
                        float ry = rY + i * (ruleRowH + ruleGap) - autoRulesScroll;
                        if (ry + ruleRowH < rY || ry > rY + rulesBoxH) continue;
                        if (isInside(mx, my, acX + ruleContentW - 32.0f, ry + 2.0f, 28.0f, 14.0f)) {
                            String pat = rules.get(i).pattern();
                            sac.removeRule(pat);
                            host.showToast("Removed rule " + pat);
                            return true;
                        }
                    }
                }
            }
            return true;
        }

        ConfigManager cm = ConfigManager.getInstance();
        List<String> configs = cm.listConfigs();
        float listY = acY + acH + 7.0f;
        float listH = Math.max(24.0f, (y + h - pad) - listY);
        float rowH = 38.0f;
        float rowGap = 7.0f;
        float cardW = configMaxScroll > 1.0f ? iw - 6.0f : iw;
        if (isInside(mx, my, ix, listY, iw, listH)) {
            for (int i = 0; i < configs.size(); i++) {
                String name = configs.get(i);
                float ry = listY + i * (rowH + rowGap) - configScroll;
                if (ry + rowH < listY || ry > listY + listH) continue;
                if (my < ry || my > ry + rowH) continue;
                float curX = ix + cardW - 10.0f;
                float ay = ry + 10.0f;
                float ah = 18.0f;

                boolean readOnlyPreset = cm.isBuiltInPreset(name) && !"Default".equalsIgnoreCase(name);
                if (!cm.isBuiltInPreset(name)) {
                    curX -= 32.0f;
                    if (isInside(mx, my, curX, ay, 32.0f, ah)) {
                        cm.deleteConfig(name);
                        host.showToast("Deleted '" + name + "'");
                        return true;
                    }
                    curX -= 5.0f;
                }
                curX -= 36.0f;
                if (isInside(mx, my, curX, ay, 36.0f, ah)) {
                    cm.setAutoLoadConfig(name);
                    host.showToast("AutoLoad set to '" + name + "'");
                    return true;
                }
                curX -= 5.0f;

                if (!readOnlyPreset) {
                    curX -= 38.0f;
                    if (isInside(mx, my, curX, ay, 38.0f, ah)) {
                        cm.saveConfig(name);
                        host.showToast("Updated '" + cm.getActiveConfigName() + "'");
                        return true;
                    }
                    curX -= 5.0f;
                }

                curX -= 40.0f;
                if (isInside(mx, my, curX, ay, 40.0f, ah)) {
                    cm.loadConfig(name);
                    host.showToast("Loaded '" + name + "'");
                    return true;
                }
            }
        }
        return false;
    }

    public void renderFriends(GuiGraphicsExtractor context, float x, float y, float w, float h, int mouseX, int mouseY, float alpha) {
        renderFriends(context, 0.016f, x, y, w, h, mouseX, mouseY, alpha, null);
    }

    public void renderFriends(GuiGraphicsExtractor context, float x, float y, float w, float h,
                              int mouseX, int mouseY, float alpha, ClickGuiScreen.HoverTarget hoverTarget) {
        renderFriends(context, 0.016f, x, y, w, h, mouseX, mouseY, alpha, hoverTarget);
    }

    public void renderFriends(GuiGraphicsExtractor context, float dt, float x, float y, float w, float h,
                              int mouseX, int mouseY, float alpha, ClickGuiScreen.HoverTarget hoverTarget) {
        float pad = 12.0f;
        float ix = x + pad;
        float iy = y + pad;
        float iw = w - pad * 2.0f;

        // Add Friend Bar + MiddleClickFriend Chip
        float chipW = 98.0f;
        float btnW = 76.0f;
        float barH = 26.0f;
        float boxW = iw - btnW - chipW - 16.0f;
        Render2DHelper.drawRoundedRectFloat(context, ix, iy, boxW, barH, 7.0f, SystemTheme.fade(SystemTheme.bg(), alpha));
        Render2DHelper.drawRoundedOutlineFloat(context, ix, iy, boxW, barH, 7.0f, 1.0f,
                SystemTheme.fade(friendInputFocused ? SystemTheme.primary() : SystemTheme.border(), alpha));

        boolean showCaret = friendInputFocused && (System.currentTimeMillis() / 500L) % 2L == 0;
        String caret = showCaret ? "|" : "";
        if (friendInput.isEmpty()) {
            if (friendInputFocused) {
                Render2DHelper.drawScaledText(context, caret, ix + 8.0f, iy + 9.0f,
                        SystemTheme.fade(SystemTheme.foreground(), alpha), 0.85f, false);
                Render2DHelper.drawScaledText(context, Render2DHelper.trimToWidth("Type nickname (EN) or Ctrl+V...", 0.80f, boxW - 22.0f),
                        ix + 14.0f, iy + 9.5f, SystemTheme.fade(SystemTheme.mutedFg(), alpha * 0.65f), 0.80f, false);
            } else {
                Render2DHelper.drawScaledText(context, Render2DHelper.trimToWidth("Enter player nickname...", 0.85f, boxW - 16.0f),
                        ix + 8.0f, iy + 9.0f, SystemTheme.fade(SystemTheme.mutedFg(), alpha), 0.85f, false);
            }
        } else {
            Render2DHelper.drawScaledText(context, Render2DHelper.trimToWidth(friendInput + caret, 0.85f, boxW - 16.0f),
                    ix + 8.0f, iy + 9.0f, SystemTheme.fade(SystemTheme.foreground(), alpha), 0.85f, false);
        }

        boolean addHov = isInside(mouseX, mouseY, ix + boxW + 8.0f, iy, btnW, barH);
        Render2DHelper.drawRoundedRectFloat(context, ix + boxW + 8.0f, iy, btnW, barH, 7.0f,
                SystemTheme.fade(addHov ? SystemTheme.primary() : SystemTheme.elevated(), alpha));
        Render2DHelper.drawRoundedOutlineFloat(context, ix + boxW + 8.0f, iy, btnW, barH, 7.0f, 1.0f,
                SystemTheme.fade(SystemTheme.border(), alpha));
        Render2DHelper.drawScaledText(context, "Add Friend",
                ix + boxW + 8.0f + (btnW - Render2DHelper.getTextWidth("Add Friend", 0.78f)) * 0.5f, iy + 9.5f,
                SystemTheme.fade(addHov ? SystemTheme.onPrimary() : SystemTheme.foreground(), alpha), 0.78f, false);
        if (addHov && hoverTarget != null) {
            hoverTarget.title = "Add Friend";
            hoverTarget.description = "Save entered nickname to your Friends list (safe from Aura & NoFriendDamage)";
        }

        // MiddleClickFriend quick toggle chip
        dev.opticumeclient.client.modules.combat.MiddleClickFriendModule mcf =
                dev.opticumeclient.client.modules.ModuleManager.getInstance().getModule(dev.opticumeclient.client.modules.combat.MiddleClickFriendModule.class);
        boolean mcfActive = mcf != null && mcf.isEnabled();
        float chipX = ix + boxW + btnW + 16.0f;
        boolean chipHov = isInside(mouseX, mouseY, chipX, iy, chipW, barH);
        Render2DHelper.drawRoundedRectFloat(context, chipX, iy, chipW, barH, 7.0f,
                SystemTheme.fade(mcfActive ? SystemTheme.primary() : (chipHov ? SystemTheme.elevated() : SystemTheme.bg()), alpha));
        Render2DHelper.drawRoundedOutlineFloat(context, chipX, iy, chipW, barH, 7.0f, 1.0f,
                SystemTheme.fade(mcfActive ? SystemTheme.primary() : SystemTheme.border(), alpha));
        String chipLabel = mcfActive ? "MMB Friend: ON" : "MMB Friend: OFF";
        Render2DHelper.drawScaledText(context, chipLabel,
                chipX + (chipW - Render2DHelper.getTextWidth(chipLabel, 0.76f)) * 0.5f, iy + 9.5f,
                SystemTheme.fade(mcfActive ? SystemTheme.onPrimary() : (chipHov ? SystemTheme.foreground() : SystemTheme.mutedFg()), alpha), 0.76f, false);
        if (chipHov && hoverTarget != null) {
            hoverTarget.title = "Middle Mouse Button Friend (СКМ)";
            hoverTarget.description = "Middle-click (scroll wheel click) on any player in-world to add or remove them as a friend";
        }

        // Two clean sections side by side: Saved Friends + Online Players
        float listY = iy + barH + 10.0f;
        float listH = (y + h - pad) - listY;
        float colGap = 10.0f;
        float colW = (iw - colGap) * 0.5f;

        FriendManager fm = FriendManager.getInstance();
        List<String> friends = new ArrayList<>(fm.getFriends());
        Collections.sort(friends, String.CASE_INSENSITIVE_ORDER);
        List<String> online = getOnlinePlayers();

        // Left: Saved Friends
        Render2DHelper.drawRoundedRectFloat(context, ix, listY, colW, listH, 8.0f, SystemTheme.fade(SystemTheme.bg(), alpha));
        Render2DHelper.drawRoundedOutlineFloat(context, ix, listY, colW, listH, 8.0f, 1.0f, SystemTheme.fade(SystemTheme.border(), alpha));
        Render2DHelper.drawScaledText(context, "Saved Friends (" + friends.size() + ")", ix + 10.0f, listY + 8.0f,
                SystemTheme.fade(SystemTheme.mutedFg(), alpha), 0.78f, false);

        float rowH = 26.0f;
        float innerTop = listY + 24.0f;
        float innerH = Math.max(16.0f, listH - 28.0f);
        friendMaxScroll = Math.max(0.0f, friends.size() * (rowH + 4.0f) - 4.0f - innerH);
        friendTargetScroll = SmoothScrollUtil.clampTarget(friendTargetScroll, friendMaxScroll);
        friendScroll = SmoothScrollUtil.step(friendScroll, friendTargetScroll, friendMaxScroll, dt);

        context.enableScissor(Math.round(ix + 6), Math.round(innerTop), Math.round(ix + colW - 6), Math.round(innerTop + innerH));
        try {
            for (int i = 0; i < friends.size(); i++) {
                String fName = friends.get(i);
                float ry = innerTop + i * (rowH + 4.0f) - friendScroll;
                if (ry + rowH < innerTop || ry > innerTop + innerH) continue;
                Render2DHelper.drawRoundedRectFloat(context, ix + 8.0f, ry, colW - 16.0f, rowH, 6.0f, SystemTheme.fade(SystemTheme.surface(), alpha));
                UUID uuid = UUIDUtil.createOfflinePlayerUUID(fName);
                Render2DHelper.drawPlayerHeadByUuid(context, uuid, Math.round(ix + 13), Math.round(ry + 5), 16, alpha);
                Render2DHelper.drawScaledText(context, Render2DHelper.trimToWidth(fName, 0.82f, colW - 86.0f),
                        ix + 34.0f, ry + 8.5f, SystemTheme.fade(SystemTheme.foreground(), alpha), 0.82f, false);
                drawSmallBtn(context, ix + colW - 44.0f, ry + 5.0f, 30.0f, 16.0f, "Del", mouseX, mouseY, SystemTheme.DANGER, false, alpha);
            }
        } finally {
            context.disableScissor();
        }
        if (friendMaxScroll > 1.0f) {
            float viewFrac = innerH / (innerH + friendMaxScroll);
            float thumbH = Math.max(18.0f, innerH * viewFrac);
            float thumbY = innerTop + (friendScroll / friendMaxScroll) * (innerH - thumbH);
            Render2DHelper.drawRoundedRectFloat(context, ix + colW - 5.0f, thumbY, 2.0f, thumbH, 1.0f,
                    SystemTheme.fade(SystemTheme.border(), alpha));
        }

        // Right: Online Players (independent scroll)
        float rx = ix + colW + colGap;
        Render2DHelper.drawRoundedRectFloat(context, rx, listY, colW, listH, 8.0f, SystemTheme.fade(SystemTheme.bg(), alpha));
        Render2DHelper.drawRoundedOutlineFloat(context, rx, listY, colW, listH, 8.0f, 1.0f, SystemTheme.fade(SystemTheme.border(), alpha));
        Render2DHelper.drawScaledText(context, "Online Players (" + online.size() + ")", rx + 10.0f, listY + 8.0f,
                SystemTheme.fade(SystemTheme.mutedFg(), alpha), 0.78f, false);

        onlineMaxScroll = Math.max(0.0f, online.size() * (rowH + 4.0f) - 4.0f - innerH);
        onlineTargetScroll = SmoothScrollUtil.clampTarget(onlineTargetScroll, onlineMaxScroll);
        onlineScroll = SmoothScrollUtil.step(onlineScroll, onlineTargetScroll, onlineMaxScroll, dt);

        context.enableScissor(Math.round(rx + 6), Math.round(innerTop), Math.round(rx + colW - 6), Math.round(innerTop + innerH));
        try {
            for (int i = 0; i < online.size(); i++) {
                String pName = online.get(i);
                float ry = innerTop + i * (rowH + 4.0f) - onlineScroll;
                if (ry + rowH < innerTop || ry > innerTop + innerH) continue;
                boolean isFr = fm.isFriend(pName);
                boolean rowHov = isInside(mouseX, mouseY, rx + 8.0f, ry, colW - 16.0f, rowH) && mouseY >= innerTop && mouseY <= innerTop + innerH;
                Render2DHelper.drawRoundedRectFloat(context, rx + 8.0f, ry, colW - 16.0f, rowH, 6.0f,
                        SystemTheme.fade(rowHov ? SystemTheme.elevated() : SystemTheme.surface(), alpha));
                Render2DHelper.drawPlayerHeadByUuid(context, UUIDUtil.createOfflinePlayerUUID(pName),
                        Math.round(rx + 13), Math.round(ry + 5), 16, alpha);
                Render2DHelper.drawScaledText(context, Render2DHelper.trimToWidth(pName, 0.82f, colW - 92.0f),
                        rx + 34.0f, ry + 8.5f, SystemTheme.fade(SystemTheme.foreground(), alpha), 0.82f, false);
                drawSmallBtn(context, rx + colW - 48.0f, ry + 5.0f, 34.0f, 16.0f,
                        isFr ? "Friend" : "+ Add", mouseX, mouseY, SystemTheme.SUCCESS, isFr, alpha);
            }
        } finally {
            context.disableScissor();
        }
        if (onlineMaxScroll > 1.0f) {
            float viewFrac = innerH / (innerH + onlineMaxScroll);
            float thumbH = Math.max(18.0f, innerH * viewFrac);
            float thumbY = innerTop + (onlineScroll / onlineMaxScroll) * (innerH - thumbH);
            Render2DHelper.drawRoundedRectFloat(context, rx + colW - 5.0f, thumbY, 2.0f, thumbH, 1.0f,
                    SystemTheme.fade(SystemTheme.border(), alpha));
        }
    }

    public boolean clickFriends(double mx, double my, float x, float y, float w, float h, ClickGuiScreen host) {
        float pad = 12.0f;
        float ix = x + pad;
        float iy = y + pad;
        float iw = w - pad * 2.0f;
        float chipW = 98.0f;
        float btnW = 76.0f;
        float barH = 26.0f;
        float boxW = iw - btnW - chipW - 16.0f;

        if (isInside(mx, my, ix, iy, boxW, barH)) {
            friendInputFocused = true;
            configInputFocused = false;
            return true;
        }
        if (isInside(mx, my, ix + boxW + 8.0f, iy, btnW, barH)) {
            friendInputFocused = false;
            if (!friendInput.isBlank()) {
                FriendManager.getInstance().addFriend(friendInput.trim());
                host.showToast("Added friend '" + friendInput.trim() + "'");
                friendInput = "";
            }
            return true;
        }
        float chipX = ix + boxW + btnW + 16.0f;
        if (isInside(mx, my, chipX, iy, chipW, barH)) {
            dev.opticumeclient.client.modules.combat.MiddleClickFriendModule mcf =
                    dev.opticumeclient.client.modules.ModuleManager.getInstance().getModule(dev.opticumeclient.client.modules.combat.MiddleClickFriendModule.class);
            if (mcf != null) {
                mcf.toggle();
                host.showToast("MMB Friend " + (mcf.isEnabled() ? "Enabled" : "Disabled"));
            }
            return true;
        }
        friendInputFocused = false;

        float listY = iy + barH + 10.0f;
        float listH = (y + h - pad) - listY;
        float colGap = 10.0f;
        float colW = (iw - colGap) * 0.5f;
        float rowH = 26.0f;
        float innerTop = listY + 24.0f;
        float innerBot = innerTop + Math.max(16.0f, listH - 28.0f);

        FriendManager fm = FriendManager.getInstance();
        List<String> friends = new ArrayList<>(fm.getFriends());
        Collections.sort(friends, String.CASE_INSENSITIVE_ORDER);
        if (isInside(mx, my, ix, innerTop, colW, innerBot - innerTop)) {
            for (int i = 0; i < friends.size(); i++) {
                float ry = innerTop + i * (rowH + 4.0f) - friendScroll;
                if (ry + rowH < innerTop || ry > innerBot) continue;
                if (isInside(mx, my, ix + colW - 44.0f, ry + 5.0f, 30.0f, 16.0f)) {
                    String rem = friends.get(i);
                    fm.removeFriend(rem);
                    host.showToast("Removed '" + rem + "'");
                    return true;
                }
            }
        }

        float rx = ix + colW + colGap;
        List<String> online = getOnlinePlayers();
        if (isInside(mx, my, rx, innerTop, colW, innerBot - innerTop)) {
            for (int i = 0; i < online.size(); i++) {
                float ry = innerTop + i * (rowH + 4.0f) - onlineScroll;
                if (ry + rowH < innerTop || ry > innerBot) continue;
                if (isInside(mx, my, rx + 8.0f, ry, colW - 16.0f, rowH)) {
                    String pl = online.get(i);
                    fm.toggleFriend(pl);
                    host.showToast(fm.isFriend(pl) ? "Added '" + pl + "'" : "Removed '" + pl + "'");
                    return true;
                }
            }
        }
        return false;
    }

    public boolean scrollActive(boolean isConfigs, double verticalAmount) {
        return scrollActive(isConfigs, 0.0, 0.0f, 1.0f, verticalAmount);
    }

    public boolean scrollActive(boolean isConfigs, double mouseX, float contentX, float contentW, double verticalAmount) {
        return scrollActive(isConfigs, mouseX, -1.0, contentX, contentW, verticalAmount);
    }

    public boolean scrollActive(boolean isConfigs, double mouseX, double mouseY, float contentX, float contentW, double verticalAmount) {
        if (isConfigs) {
            if (autoRulesExpanded && lastAcRulesH > 0.0f && autoRulesMaxScroll > 0.0f
                    && mouseX >= lastAcRulesX && mouseX <= lastAcRulesX + lastAcRulesW
                    && mouseY >= lastAcRulesY && mouseY <= lastAcRulesY + lastAcRulesH) {
                autoRulesTargetScroll = SmoothScrollUtil.clampTarget(
                        autoRulesTargetScroll - (float) (verticalAmount * 20.0f), autoRulesMaxScroll);
                return true;
            }
            configTargetScroll = SmoothScrollUtil.clampTarget(
                    configTargetScroll - (float) (verticalAmount * 26.0f), configMaxScroll);
            return true;
        }
        float splitX = contentX + contentW * 0.5f;
        boolean overRight = contentW > 2.0f ? (mouseX >= splitX) : (onlineMaxScroll > friendMaxScroll);
        if (overRight && onlineMaxScroll > 0.0f) {
            onlineTargetScroll = SmoothScrollUtil.clampTarget(
                    onlineTargetScroll - (float) (verticalAmount * 26.0f), onlineMaxScroll);
        } else if (!overRight && friendMaxScroll > 0.0f) {
            friendTargetScroll = SmoothScrollUtil.clampTarget(
                    friendTargetScroll - (float) (verticalAmount * 26.0f), friendMaxScroll);
        } else if (onlineMaxScroll > 0.0f) {
            onlineTargetScroll = SmoothScrollUtil.clampTarget(
                    onlineTargetScroll - (float) (verticalAmount * 26.0f), onlineMaxScroll);
        } else {
            friendTargetScroll = SmoothScrollUtil.clampTarget(
                    friendTargetScroll - (float) (verticalAmount * 26.0f), friendMaxScroll);
        }
        return true;
    }

    public boolean keyPressed(int key, boolean isConfigs, ClickGuiScreen host) {
        return handleKey(key, false, false, isConfigs, host);
    }

    public boolean keyPressed(KeyEvent input, boolean isConfigs, ClickGuiScreen host) {
        return handleKey(input.key(), input.hasControlDownWithQuirk(), input.isPaste(), isConfigs, host);
    }

    private boolean handleKey(int key, boolean ctrlDown, boolean isPaste, boolean isConfigs, ClickGuiScreen host) {
        Minecraft mc = Minecraft.getInstance();
        if (configInputFocused && isConfigs) {
            if (key == InputConstants.KEY_BACKSPACE && !configInput.isEmpty()) {
                configInput = ctrlDown ? "" : configInput.substring(0, configInput.length() - 1);
                return true;
            }
            if ((isPaste || (ctrlDown && key == InputConstants.KEY_V)) && mc != null && mc.keyboardHandler != null) {
                String clip = mc.keyboardHandler.getClipboard();
                if (clip != null) {
                    String cleaned = clip.replaceAll("\\p{Cntrl}", "").trim();
                    String combined = configInput + cleaned;
                    configInput = combined.substring(0, Math.min(24, combined.length()));
                }
                return true;
            }
            if ((key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER) && !configInput.isBlank()) {
                ConfigManager.getInstance().saveConfig(configInput.trim());
                host.showToast("Saved '" + ConfigManager.getInstance().getActiveConfigName() + "'");
                configInput = "";
                configInputFocused = false;
                return true;
            }
            if (key == InputConstants.KEY_ESCAPE) {
                configInputFocused = false;
                return true;
            }
        }
        if (friendInputFocused && !isConfigs) {
            if (key == InputConstants.KEY_BACKSPACE && !friendInput.isEmpty()) {
                friendInput = ctrlDown ? "" : friendInput.substring(0, friendInput.length() - 1);
                return true;
            }
            if ((isPaste || (ctrlDown && key == InputConstants.KEY_V)) && mc != null && mc.keyboardHandler != null) {
                String clip = mc.keyboardHandler.getClipboard();
                if (clip != null) {
                    String cleaned = clip.replaceAll("[^a-zA-Z0-9_.-]", "");
                    String combined = friendInput + cleaned;
                    friendInput = combined.substring(0, Math.min(24, combined.length()));
                }
                return true;
            }
            if ((key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER) && !friendInput.isBlank()) {
                FriendManager.getInstance().addFriend(friendInput.trim());
                host.showToast("Added '" + friendInput.trim() + "'");
                friendInput = "";
                friendInputFocused = false;
                return true;
            }
            if (key == InputConstants.KEY_ESCAPE) {
                friendInputFocused = false;
                return true;
            }
        }
        return false;
    }

    public boolean charTyped(String ch, boolean isConfigs) {
        if (ch == null || ch.isEmpty()) return false;
        if (configInputFocused && isConfigs && configInput.length() < 24) {
            configInput += ch;
            return true;
        }
        if (friendInputFocused && !isConfigs && friendInput.length() < 24) {
            String candidate = ch;
            if (!candidate.matches("[a-zA-Z0-9_.-]")) {
                candidate = CommandFix.translateRuToEn(candidate);
            }
            if (candidate != null && candidate.matches("[a-zA-Z0-9_.-]")) {
                friendInput += candidate;
                return true;
            }
            return true;
        }
        return false;
    }

    private static List<String> getOnlinePlayers() {
        List<String> out = new ArrayList<>();
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && mc.getConnection() != null) {
            Collection<PlayerInfo> infos = mc.getConnection().getOnlinePlayers();
            String self = mc.player != null ? mc.player.getName().getString() : "";
            for (PlayerInfo pi : infos) {
                if (pi.getProfile() != null && pi.getProfile().name() != null) {
                    String n = pi.getProfile().name();
                    if (!n.equalsIgnoreCase(self)) out.add(n);
                }
            }
            Collections.sort(out, String.CASE_INSENSITIVE_ORDER);
        }
        return out;
    }

    private static void drawSmallBtn(GuiGraphicsExtractor context, float x, float y, float w, float h,
                                     String label, int mouseX, int mouseY, int accent, boolean active, float alpha) {
        boolean hov = isInside(mouseX, mouseY, x, y, w, h);
        int fill = active ? accent : (hov ? SystemTheme.elevated() : SystemTheme.surface());
        int outline = active || hov ? accent : SystemTheme.border();
        Render2DHelper.drawRoundedRectFloat(context, x, y, w, h, 4.0f, SystemTheme.fade(fill, alpha));
        Render2DHelper.drawRoundedOutlineFloat(context, x, y, w, h, 4.0f, 1.0f, SystemTheme.fade(outline, alpha));
        int tc = active ? (accent == SystemTheme.primary() ? SystemTheme.onPrimary() : 0xFF0A0A0A)
                : (hov ? accent : SystemTheme.foreground());
        Render2DHelper.drawScaledText(context, label,
                x + (w - Render2DHelper.getTextWidth(label, 0.72f)) * 0.5f,
                y + 5.0f, SystemTheme.fade(tc, alpha), 0.72f, false);
    }

    private static boolean isInside(double mx, double my, float x, float y, float w, float h) {
        return mx >= x && mx <= x + w && my >= y && my <= y + h;
    }
}
