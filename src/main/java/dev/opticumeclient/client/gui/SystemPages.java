package dev.opticumeclient.client.gui;

import com.mojang.blaze3d.platform.InputConstants;
import dev.opticumeclient.client.command.CommandFix;
import dev.opticumeclient.client.config.ConfigAutoSaveService;
import dev.opticumeclient.client.config.ConfigDirtyTracker;
import dev.opticumeclient.client.config.ConfigManager;
import dev.opticumeclient.client.config.ConfigPolicyStore;
import dev.opticumeclient.client.config.ConfigRecoveryManager;
import dev.opticumeclient.client.config.ServerAutoConfigManager;
import dev.opticumeclient.client.friend.FriendManager;
import dev.opticumeclient.client.render.ColorUtils;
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
    private boolean autoSaveExpanded = false;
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

        // Compact Server Auto-Config Accordion (23px collapsed, mutually exclusive with Auto-Save & Recovery)
        ServerAutoConfigManager sac = ServerAutoConfigManager.getInstance();
        List<ServerAutoConfigManager.ServerMapping> rules = sac.getMappings();
        float acY = iy + barH + 5.0f;
        float headerH = 23.0f;
        float rulesBoxH = autoRulesExpanded ? Math.min(72.0f, Math.max(24.0f, rules.size() * 20.0f + 4.0f)) : 0.0f;
        float acH = autoRulesExpanded ? (headerH + rulesBoxH + 5.0f) : headerH;

        Render2DHelper.drawRoundedRectFloat(context, ix, acY, iw, acH, 6.5f, SystemTheme.fade(SystemTheme.bg(), alpha));
        Render2DHelper.drawRoundedOutlineFloat(context, ix, acY, iw, acH, 6.5f, 1.0f,
                SystemTheme.fade(sac.isEnabled() ? SystemTheme.primary() : SystemTheme.border(), alpha * 0.75f));

        float acPad = 6.0f;
        float acX = ix + acPad;
        float acW = iw - acPad * 2.0f;
        float btnGap = 3.0f;
        float acBtnY = acY + 4.0f;
        float acBtnH = 15.0f;
        float rulesW = 64.0f;
        float bindW = 40.0f;
        float restoreW = 34.0f;
        float toggleW = 34.0f;
        float acBtnsTotal = rulesW + bindW + restoreW + toggleW + btnGap * 3.0f;
        float acLeftW = Math.max(48.0f, acW - acBtnsTotal - 6.0f);

        String host = ServerAutoConfigManager.normalizeHost(ServerDetection.serverAddress());
        String statusTxt;
        int statusCol;
        if (host.isEmpty()) {
            statusTxt = "Server Auto-Config • Idle";
            statusCol = SystemTheme.mutedFg();
        } else if (sac.isAutoSwitchedActive()) {
            statusTxt = host + " -> " + sac.getLastMatchedConfig();
            statusCol = SystemTheme.SUCCESS;
        } else {
            ServerAutoConfigManager.ServerMapping match = sac.findMatchingRule(host);
            statusTxt = host + " -> " + (match != null ? match.configName() : "none");
            statusCol = match != null ? SystemTheme.primary() : SystemTheme.mutedFg();
        }
        Render2DHelper.drawScaledText(context, Render2DHelper.trimToWidth(statusTxt, 0.70f, acLeftW),
                acX + 2.0f, acY + 8.0f, SystemTheme.fade(statusCol, alpha), 0.70f, false);

        float curAcX = acX + acW;
        curAcX -= rulesW;
        drawSmallBtn(context, curAcX, acBtnY, rulesW, acBtnH,
                "Rules(" + rules.size() + ")" + (autoRulesExpanded ? " ▲" : " ▾"),
                mouseX, mouseY, SystemTheme.primary(), autoRulesExpanded, alpha);
        curAcX -= (btnGap + bindW);
        drawSmallBtn(context, curAcX, acBtnY, bindW, acBtnH, "+Bind",
                mouseX, mouseY, SystemTheme.primary(), false, alpha);
        curAcX -= (btnGap + restoreW);
        drawSmallBtn(context, curAcX, acBtnY, restoreW, acBtnH, "Rest",
                mouseX, mouseY, SystemTheme.SUCCESS, sac.isRestoreOnDisconnect(), alpha);
        curAcX -= (btnGap + toggleW);
        drawSmallBtn(context, curAcX, acBtnY, toggleW, acBtnH, sac.isEnabled() ? "ON" : "OFF",
                mouseX, mouseY, SystemTheme.primary(), sac.isEnabled(), alpha);

        if (autoRulesExpanded) {
            float rY = acY + headerH + 1.0f;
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

        // Compact Auto-Save & Recovery Accordion (23px collapsed)
        ConfigManager cm = ConfigManager.getInstance();
        ConfigPolicyStore policy = ConfigPolicyStore.getInstance();
        ConfigRecoveryManager recovery = ConfigRecoveryManager.getInstance();
        boolean activeDirty = ConfigDirtyTracker.getInstance().isDirty();
        float asY = acY + acH + 5.0f;
        float asH = autoSaveExpanded ? (headerH + 45.0f) : headerH;

        Render2DHelper.drawRoundedRectFloat(context, ix, asY, iw, asH, 6.5f, SystemTheme.fade(SystemTheme.bg(), alpha));
        Render2DHelper.drawRoundedOutlineFloat(context, ix, asY, iw, asH, 6.5f, 1.0f,
                SystemTheme.fade(activeDirty ? SystemTheme.WARNING : (policy.isGlobalAutoSaveEnabled() ? SystemTheme.primary() : SystemTheme.border()), alpha * 0.78f));

        float asX = ix + acPad;
        float asW = iw - acPad * 2.0f;
        float asBtnY = asY + 4.0f;
        float optsW = 46.0f;
        float minW = 72.0f;
        float recBtnW = 30.0f;
        float asBtnW = 28.0f;
        float asBtnsTotal = optsW + minW + recBtnW + asBtnW + btnGap * 3.0f;
        float asLeftW = Math.max(48.0f, asW - asBtnsTotal - 6.0f);

        String asHeaderTxt = "Auto-Save & Recovery" + (activeDirty ? "  •  Unsaved *" : "");
        Render2DHelper.drawScaledText(context, Render2DHelper.trimToWidth(asHeaderTxt, 0.70f, asLeftW),
                asX + 2.0f, asY + 8.0f,
                SystemTheme.fade(activeDirty ? SystemTheme.WARNING : SystemTheme.foreground(), alpha), 0.70f, false);

        float curAsX = asX + asW;
        curAsX -= optsW;
        drawSmallBtn(context, curAsX, asBtnY, optsW, acBtnH, autoSaveExpanded ? "Opts ▲" : "Opts ▾",
                mouseX, mouseY, SystemTheme.primary(), autoSaveExpanded, alpha);
        curAsX -= (btnGap + minW);
        drawSmallBtn(context, curAsX, asBtnY, minW, acBtnH, policy.getMinimizePromptMode().getDisplayName(),
                mouseX, mouseY, SystemTheme.primary(), policy.getMinimizePromptMode() != ConfigPolicyStore.MinimizePromptMode.OFF, alpha);
        curAsX -= (btnGap + recBtnW);
        drawSmallBtn(context, curAsX, asBtnY, recBtnW, acBtnH, "Rec",
                mouseX, mouseY, SystemTheme.SUCCESS, policy.isRecoveryEnabled(), alpha);
        curAsX -= (btnGap + asBtnW);
        drawSmallBtn(context, curAsX, asBtnY, asBtnW, acBtnH, "AS",
                mouseX, mouseY, SystemTheme.primary(), policy.isGlobalAutoSaveEnabled(), alpha);

        if (autoSaveExpanded) {
            float r1Y = asY + 24.0f;
            float r2Y = asY + 45.0f;
            float rBtnH = 16.0f;
            float cGap = 4.0f;
            float c1W = Math.round((asW - cGap * 2.0f) * 0.34f);
            float c2W = Math.round((asW - cGap * 2.0f) * 0.33f);
            float c3W = asW - c1W - c2W - cGap * 2.0f;

            drawSmallBtn(context, asX, r1Y, c1W, rBtnH,
                    "Global AS: " + (policy.isGlobalAutoSaveEnabled() ? "ON" : "OFF"),
                    mouseX, mouseY, SystemTheme.primary(), policy.isGlobalAutoSaveEnabled(), alpha);
            drawSmallBtn(context, asX + c1W + cGap, r1Y, c2W, rBtnH,
                    "Recovery: " + (policy.isRecoveryEnabled() ? "ON" : "OFF"),
                    mouseX, mouseY, SystemTheme.SUCCESS, policy.isRecoveryEnabled(), alpha);
            drawSmallBtn(context, asX + c1W + c2W + cGap * 2.0f, r1Y, c3W, rBtnH,
                    "Focus Ask: " + (policy.isPromptOnFocusLoss() ? "ON" : "OFF"),
                    mouseX, mouseY, SystemTheme.WARNING, policy.isPromptOnFocusLoss(), alpha);

            float i1W = 86.0f;
            float i2W = 86.0f;
            drawSmallBtn(context, asX, r2Y, i1W, rBtnH, "AS Int: " + policy.getAutoSaveIntervalSec() + "s",
                    mouseX, mouseY, SystemTheme.primary(), false, alpha);
            drawSmallBtn(context, asX + i1W + cGap, r2Y, i2W, rBtnH, "Rec Int: " + policy.getRecoveryIntervalSec() + "s",
                    mouseX, mouseY, SystemTheme.SUCCESS, false, alpha);

            long lastSaved = ConfigAutoSaveService.getInstance().getLastAutoSaveSuccessMs();
            String savedInfo = lastSaved > 0L
                    ? ("Saved " + new java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.ROOT).format(new java.util.Date(lastSaved)))
                    : (cm.canAutoSaveActive() ? "Active AS: Ready" : "Active AS: Manual");
            float infoX = asX + i1W + i2W + cGap * 2.0f + 4.0f;
            float infoW = Math.max(20.0f, asX + asW - infoX);
            Render2DHelper.drawScaledText(context, Render2DHelper.trimToWidth(savedInfo, 0.68f, infoW),
                    infoX, r2Y + 5.0f, SystemTheme.fade(SystemTheme.mutedFg(), alpha), 0.68f, false);
        }

        // Conditional Recovery Banner (only when startup/pending recovery exists)
        float nextY = asY + asH + 5.0f;
        if (recovery.hasPendingRecovery()) {
            float recH = 24.0f;
            Render2DHelper.drawRoundedRectFloat(context, ix, nextY, iw, recH, 6.5f,
                    SystemTheme.fade(ColorUtils.interpolateColor(SystemTheme.bg(), SystemTheme.WARNING, 0.12f), alpha));
            Render2DHelper.drawRoundedOutlineFloat(context, ix, nextY, iw, recH, 6.5f, 1.0f,
                    SystemTheme.fade(SystemTheme.WARNING, alpha * 0.90f));

            float rBtnY = nextY + 4.0f;
            float rBtnH = 16.0f;
            float dW = 46.0f;
            float sW = 46.0f;
            float rstW = 46.0f;
            float curRX = ix + iw - 6.0f;
            curRX -= dW;
            drawSmallBtn(context, curRX, rBtnY, dW, rBtnH, "Dismiss", mouseX, mouseY, SystemTheme.DANGER, false, alpha);
            curRX -= (3.0f + sW);
            drawSmallBtn(context, curRX, rBtnY, sW, rBtnH, "Save As", mouseX, mouseY, SystemTheme.primary(), false, alpha);
            curRX -= (3.0f + rstW);
            drawSmallBtn(context, curRX, rBtnY, rstW, rBtnH, "Restore", mouseX, mouseY, SystemTheme.SUCCESS, true, alpha);

            float recTxtW = Math.max(40.0f, curRX - (ix + 12.0f));
            String recLabel = "Recovery: " + recovery.getPendingSourceConfig() + " (" + recovery.formatPendingTimestamp() + ")";
            Render2DHelper.drawScaledText(context, Render2DHelper.trimToWidth(recLabel, 0.72f, recTxtW),
                    ix + 8.0f, nextY + 8.5f, SystemTheme.fade(SystemTheme.WARNING, alpha), 0.72f, false);
            nextY += recH + 5.0f;
        }

        // Config cards list
        List<String> configs = cm.listConfigs();
        float listY = nextY;
        float listH = Math.max(24.0f, (y + h - pad) - listY);
        float rowH = 38.0f;
        float rowGap = 6.0f;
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
                boolean readOnlyPreset = cm.isReadOnlyBuiltIn(name);
                boolean prot = policy.isProtected(name);
                boolean cfgAs = policy.isAutoSaveEnabled(name);
                boolean unsavedHere = active && activeDirty;

                Render2DHelper.drawRoundedRectFloat(context, ix, ry, cardW, rowH, 8.0f, SystemTheme.fade(SystemTheme.bg(), alpha));
                int cardOutline = active ? (unsavedHere ? SystemTheme.WARNING : SystemTheme.primary()) : SystemTheme.border();
                Render2DHelper.drawRoundedOutlineFloat(context, ix, ry, cardW, rowH, 8.0f, 1.0f, SystemTheme.fade(cardOutline, alpha));

                // Right action buttons: [Load] [Save] [AS] [Lock] [Auto] [Del]
                float curX = ix + cardW - 8.0f;
                float ay = ry + 10.0f;
                float ah = 18.0f;
                float cGap = 3.0f;

                if (!builtin) {
                    curX -= 24.0f;
                    drawSmallBtn(context, curX, ay, 24.0f, ah, "Del", mouseX, mouseY,
                            prot ? SystemTheme.mutedFg() : SystemTheme.DANGER, false, alpha * (prot ? 0.55f : 1.0f));
                    curX -= cGap;
                }
                curX -= 32.0f;
                drawSmallBtn(context, curX, ay, 32.0f, ah, "Auto", mouseX, mouseY, SystemTheme.FAVORITE_GOLD, auto, alpha);
                curX -= cGap;

                if (!readOnlyPreset) {
                    curX -= 32.0f;
                    drawSmallBtn(context, curX, ay, 32.0f, ah, "Lock", mouseX, mouseY, SystemTheme.WARNING, prot, alpha);
                    curX -= cGap;

                    curX -= 24.0f;
                    drawSmallBtn(context, curX, ay, 24.0f, ah, "AS", mouseX, mouseY, SystemTheme.primary(), cfgAs, alpha);
                    curX -= cGap;

                    curX -= 34.0f;
                    drawSmallBtn(context, curX, ay, 34.0f, ah, "Save", mouseX, mouseY, SystemTheme.primary(), false, alpha);
                    curX -= cGap;
                }

                curX -= 34.0f;
                drawSmallBtn(context, curX, ay, 34.0f, ah, "Load", mouseX, mouseY, SystemTheme.SUCCESS, active, alpha);

                float leftMaxW = Math.max(40.0f, curX - (ix + 14.0f));
                String title = name + (unsavedHere ? " *" : "");
                Render2DHelper.drawScaledText(context, Render2DHelper.trimToWidth(title, 0.90f, leftMaxW),
                        ix + 9.0f, ry + 7.5f,
                        SystemTheme.fade(unsavedHere ? SystemTheme.WARNING : SystemTheme.foreground(), alpha), 0.90f, false);

                StringBuilder meta = new StringBuilder(active ? (unsavedHere ? "Active *" : "Active") : "Preset");
                if (auto) meta.append(" • AutoLoad");
                if (builtin) meta.append(readOnlyPreset ? " • Built-in" : " • Default");
                if (prot && !readOnlyPreset) meta.append(" • Protected");
                else if (cfgAs) meta.append(" • AS");
                int metaCol = unsavedHere ? SystemTheme.WARNING : (active ? SystemTheme.SUCCESS : SystemTheme.mutedFg());
                Render2DHelper.drawScaledText(context, Render2DHelper.trimToWidth(meta.toString(), 0.70f, leftMaxW),
                        ix + 9.0f, ry + 21.5f, SystemTheme.fade(metaCol, alpha), 0.70f, false);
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

        // Auto-Config Accordion clicks
        ServerAutoConfigManager sac = ServerAutoConfigManager.getInstance();
        List<ServerAutoConfigManager.ServerMapping> rules = sac.getMappings();
        float acY = iy + barH + 5.0f;
        float headerH = 23.0f;
        float rulesBoxH = autoRulesExpanded ? Math.min(72.0f, Math.max(24.0f, rules.size() * 20.0f + 4.0f)) : 0.0f;
        float acH = autoRulesExpanded ? (headerH + rulesBoxH + 5.0f) : headerH;
        float acPad = 6.0f;
        float acX = ix + acPad;
        float acW = iw - acPad * 2.0f;
        float btnGap = 3.0f;

        if (isInside(mx, my, ix, acY, iw, acH)) {
            float acBtnY = acY + 4.0f;
            float acBtnH = 15.0f;
            float rulesW = 64.0f;
            float bindW = 40.0f;
            float restoreW = 34.0f;
            float toggleW = 34.0f;
            float curAcX = acX + acW;

            curAcX -= rulesW;
            if (isInside(mx, my, curAcX, acBtnY, rulesW, acBtnH)) {
                autoRulesExpanded = !autoRulesExpanded;
                if (autoRulesExpanded) {
                    autoSaveExpanded = false;
                } else {
                    autoRulesScroll = 0.0f;
                    autoRulesTargetScroll = 0.0f;
                }
                return true;
            }
            curAcX -= (btnGap + bindW);
            if (isInside(mx, my, curAcX, acBtnY, bindW, acBtnH)) {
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
            curAcX -= (btnGap + restoreW);
            if (isInside(mx, my, curAcX, acBtnY, restoreW, acBtnH)) {
                boolean next = !sac.isRestoreOnDisconnect();
                sac.setRestoreOnDisconnect(next);
                host.showToast("Restore on Disconnect: " + (next ? "ON" : "OFF"));
                return true;
            }
            curAcX -= (btnGap + toggleW);
            if (isInside(mx, my, curAcX, acBtnY, toggleW, acBtnH)) {
                boolean next = !sac.isEnabled();
                sac.setEnabled(next);
                host.showToast("Auto-Switch: " + (next ? "ON" : "OFF"));
                return true;
            }

            if (autoRulesExpanded) {
                float rY = acY + headerH + 1.0f;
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

        // Auto-Save & Recovery Accordion clicks
        ConfigManager cm = ConfigManager.getInstance();
        ConfigPolicyStore policy = ConfigPolicyStore.getInstance();
        ConfigRecoveryManager recovery = ConfigRecoveryManager.getInstance();
        float asY = acY + acH + 5.0f;
        float asH = autoSaveExpanded ? (headerH + 45.0f) : headerH;
        float asX = ix + acPad;
        float asW = iw - acPad * 2.0f;

        if (isInside(mx, my, ix, asY, iw, asH)) {
            float asBtnY = asY + 4.0f;
            float asBtnH = 15.0f;
            float optsW = 46.0f;
            float minW = 72.0f;
            float recBtnW = 30.0f;
            float asBtnW = 28.0f;
            float curAsX = asX + asW;

            curAsX -= optsW;
            if (isInside(mx, my, curAsX, asBtnY, optsW, asBtnH)) {
                autoSaveExpanded = !autoSaveExpanded;
                if (autoSaveExpanded) {
                    autoRulesExpanded = false;
                }
                return true;
            }
            curAsX -= (btnGap + minW);
            if (isInside(mx, my, curAsX, asBtnY, minW, asBtnH)) {
                ConfigPolicyStore.MinimizePromptMode next = policy.getMinimizePromptMode().next();
                policy.setMinimizePromptMode(next);
                host.showToast("Minimize Ask: " + next.getDisplayName());
                return true;
            }
            curAsX -= (btnGap + recBtnW);
            if (isInside(mx, my, curAsX, asBtnY, recBtnW, asBtnH)) {
                boolean next = !policy.isRecoveryEnabled();
                policy.setRecoveryEnabled(next);
                host.showToast("Recovery: " + (next ? "ON" : "OFF"));
                return true;
            }
            curAsX -= (btnGap + asBtnW);
            if (isInside(mx, my, curAsX, asBtnY, asBtnW, asBtnH)) {
                boolean next = !policy.isGlobalAutoSaveEnabled();
                policy.setGlobalAutoSaveEnabled(next);
                host.showToast("Global Auto-Save: " + (next ? "ON" : "OFF"));
                return true;
            }

            if (autoSaveExpanded) {
                float r1Y = asY + 24.0f;
                float r2Y = asY + 45.0f;
                float rBtnH = 16.0f;
                float cGap = 4.0f;
                float c1W = Math.round((asW - cGap * 2.0f) * 0.34f);
                float c2W = Math.round((asW - cGap * 2.0f) * 0.33f);
                float c3W = asW - c1W - c2W - cGap * 2.0f;

                if (isInside(mx, my, asX, r1Y, c1W, rBtnH)) {
                    boolean next = !policy.isGlobalAutoSaveEnabled();
                    policy.setGlobalAutoSaveEnabled(next);
                    host.showToast("Global Auto-Save: " + (next ? "ON" : "OFF"));
                    return true;
                }
                if (isInside(mx, my, asX + c1W + cGap, r1Y, c2W, rBtnH)) {
                    boolean next = !policy.isRecoveryEnabled();
                    policy.setRecoveryEnabled(next);
                    host.showToast("Recovery: " + (next ? "ON" : "OFF"));
                    return true;
                }
                if (isInside(mx, my, asX + c1W + c2W + cGap * 2.0f, r1Y, c3W, rBtnH)) {
                    boolean next = !policy.isPromptOnFocusLoss();
                    policy.setPromptOnFocusLoss(next);
                    host.showToast("Focus Ask: " + (next ? "ON" : "OFF"));
                    return true;
                }

                float i1W = 86.0f;
                float i2W = 86.0f;
                if (isInside(mx, my, asX, r2Y, i1W, rBtnH)) {
                    int next = cycleIntervalSec(policy.getAutoSaveIntervalSec());
                    policy.setAutoSaveIntervalSec(next);
                    host.showToast("Auto-Save interval: " + next + "s");
                    return true;
                }
                if (isInside(mx, my, asX + i1W + cGap, r2Y, i2W, rBtnH)) {
                    int next = cycleIntervalSec(policy.getRecoveryIntervalSec());
                    policy.setRecoveryIntervalSec(next);
                    host.showToast("Recovery interval: " + next + "s");
                    return true;
                }
            }
            return true;
        }

        float nextY = asY + asH + 5.0f;
        if (recovery.hasPendingRecovery()) {
            float recH = 24.0f;
            if (isInside(mx, my, ix, nextY, iw, recH)) {
                float rBtnY = nextY + 4.0f;
                float rBtnH = 16.0f;
                float dW = 46.0f;
                float sW = 46.0f;
                float rstW = 46.0f;
                float curRX = ix + iw - 6.0f;

                curRX -= dW;
                if (isInside(mx, my, curRX, rBtnY, dW, rBtnH)) {
                    recovery.dismissPendingRecovery();
                    host.showToast("Recovery dismissed");
                    return true;
                }
                curRX -= (3.0f + sW);
                if (isInside(mx, my, curRX, rBtnY, sW, rBtnH)) {
                    String preferred = configInput.isBlank() ? null : configInput.trim();
                    String saved = recovery.saveRecoveryAs(preferred);
                    configInput = "";
                    host.showToast(saved != null ? ("Saved recovery as '" + saved + "'") : "Failed to save recovery");
                    return true;
                }
                curRX -= (3.0f + rstW);
                if (isInside(mx, my, curRX, rBtnY, rstW, rBtnH)) {
                    if (recovery.restoreRecovery()) {
                        host.showToast("Restored '" + cm.getActiveConfigName() + "' (*)");
                    }
                    return true;
                }
                return true;
            }
            nextY += recH + 5.0f;
        }

        List<String> configs = cm.listConfigs();
        float listY = nextY;
        float listH = Math.max(24.0f, (y + h - pad) - listY);
        float rowH = 38.0f;
        float rowGap = 6.0f;
        float cardW = configMaxScroll > 1.0f ? iw - 6.0f : iw;
        if (isInside(mx, my, ix, listY, iw, listH)) {
            for (int i = 0; i < configs.size(); i++) {
                String name = configs.get(i);
                float ry = listY + i * (rowH + rowGap) - configScroll;
                if (ry + rowH < listY || ry > listY + listH) continue;
                if (my < ry || my > ry + rowH) continue;
                float curX = ix + cardW - 8.0f;
                float ay = ry + 10.0f;
                float ah = 18.0f;
                float cGap = 3.0f;

                boolean builtin = cm.isBuiltInPreset(name);
                boolean readOnlyPreset = cm.isReadOnlyBuiltIn(name);
                if (!builtin) {
                    curX -= 24.0f;
                    if (isInside(mx, my, curX, ay, 24.0f, ah)) {
                        if (policy.isProtected(name)) {
                            host.showToast("'" + name + "' is Protected — unlock first");
                        } else if (cm.deleteConfig(name)) {
                            host.showToast("Deleted '" + name + "'");
                        }
                        return true;
                    }
                    curX -= cGap;
                }
                curX -= 32.0f;
                if (isInside(mx, my, curX, ay, 32.0f, ah)) {
                    cm.setAutoLoadConfig(name);
                    host.showToast("AutoLoad set to '" + name + "'");
                    return true;
                }
                curX -= cGap;

                if (!readOnlyPreset) {
                    curX -= 32.0f;
                    if (isInside(mx, my, curX, ay, 32.0f, ah)) {
                        boolean next = !policy.isProtected(name);
                        policy.setProtected(name, next);
                        host.showToast(name + (next ? " Locked (Protected)" : " Unlocked"));
                        return true;
                    }
                    curX -= cGap;

                    curX -= 24.0f;
                    if (isInside(mx, my, curX, ay, 24.0f, ah)) {
                        boolean next = !policy.isAutoSaveEnabled(name);
                        if (!policy.setAutoSave(name, next)) {
                            host.showToast("Unlock '" + name + "' before enabling Auto-Save");
                        } else {
                            host.showToast(name + " Auto-Save: " + (next ? "ON" : "OFF"));
                        }
                        return true;
                    }
                    curX -= cGap;

                    curX -= 34.0f;
                    if (isInside(mx, my, curX, ay, 34.0f, ah)) {
                        cm.saveConfig(name);
                        host.showToast("Saved '" + cm.getActiveConfigName() + "'");
                        return true;
                    }
                    curX -= cGap;
                }

                curX -= 34.0f;
                if (isInside(mx, my, curX, ay, 34.0f, ah)) {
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
        int tc = active ? SystemTheme.contrastOn(accent)
                : (hov ? (SystemTheme.isDark() ? accent : SystemTheme.ensureContrastOn(accent, SystemTheme.elevated())) : SystemTheme.foreground());
        Render2DHelper.drawScaledText(context, label,
                x + (w - Render2DHelper.getTextWidth(label, 0.72f)) * 0.5f,
                y + 5.0f, SystemTheme.fade(tc, alpha), 0.72f, false);
    }

    private static int cycleIntervalSec(int current) {
        return switch (current) {
            case 15 -> 30;
            case 30 -> 60;
            case 60 -> 120;
            case 120 -> 300;
            default -> 15;
        };
    }

    private static boolean isInside(double mx, double my, float x, float y, float w, float h) {
        return mx >= x && mx <= x + w && my >= y && my <= y + h;
    }
}
