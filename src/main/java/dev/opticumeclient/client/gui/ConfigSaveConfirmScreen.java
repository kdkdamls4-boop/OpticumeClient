package dev.opticumeclient.client.gui;

import com.mojang.blaze3d.platform.InputConstants;
import dev.opticumeclient.client.config.ConfigDirtyTracker;
import dev.opticumeclient.client.config.ConfigManager;
import dev.opticumeclient.client.config.ConfigPolicyStore;
import dev.opticumeclient.client.config.ConfigRecoveryManager;
import dev.opticumeclient.client.modules.optimization.AdaptiveVisualsController;
import dev.opticumeclient.client.render.ColorUtils;
import dev.opticumeclient.client.render.KawaseBlurRenderer;
import dev.opticumeclient.client.render.Render2DHelper;
import dev.opticumeclient.client.render.ThemeManager;
import dev.opticumeclient.client.util.ChatUtils;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/**
 * In-game confirmation modal displayed on window restore (Policy 3A) when the active config has
 * unsaved edits and Auto-Save is disabled or the config is protected/read-only.
 */
public final class ConfigSaveConfirmScreen extends Screen {
    private static final float CARD_W = 336.0f;
    private static final float CARD_H = 148.0f;

    private final Screen parent;
    private final String configName;
    private final boolean readOnlyOrProtected;

    public ConfigSaveConfirmScreen(Screen parent) {
        super(Component.literal("Unsaved Config Changes"));
        this.parent = parent;
        ConfigManager cm = ConfigManager.getInstance();
        String active = cm.getActiveConfigName();
        this.configName = (active == null || active.isBlank()) ? "Default" : active;
        this.readOnlyOrProtected = cm.isReadOnlyBuiltIn(this.configName)
                || ConfigPolicyStore.getInstance().isProtected(this.configName);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor context, int mouseX, int mouseY, float delta) {
        Render2DHelper.drawRect(context, 0, 0, width, height, 0x80000000);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor context, int mouseX, int mouseY, float delta) {
        SystemTheme.ensureLoaded();
        SystemTheme.update(delta);

        int accent = ThemeManager.getInstance().getAccentColor(dev.opticumeclient.client.render.ThemeShimmerScope.GUI_ACCENTS, 0);
        boolean opticume = SystemTheme.isOpticumeStyle();
        boolean useGlass = opticume && AdaptiveVisualsController.getInstance().isLiquidGlassAllowed();

        float cx = Math.max(10.0f, (width - CARD_W) * 0.5f);
        float cy = Math.max(10.0f, (height - CARD_H) * 0.5f);

        if (useGlass) {
            KawaseBlurRenderer.requestWorldBlur(SystemTheme.getBlurPasses(), SystemTheme.getBlurOffset());
            Render2DHelper.drawBlurredRoundedRect(context, cx, cy, CARD_W, CARD_H, 10.0f,
                    SystemTheme.fade(SystemTheme.bg(), 0.80f), 1.0f);
        } else {
            Render2DHelper.drawRoundedRectFloat(context, cx, cy, CARD_W, CARD_H, 10.0f,
                    SystemTheme.fade(SystemTheme.bg(), 0.96f));
        }
        Render2DHelper.drawRoundedOutlineFloat(context, cx, cy, CARD_W, CARD_H, 10.0f, 1.0f,
                opticume ? ColorUtils.withAlpha(accent, 155) : SystemTheme.border());

        float pad = 14.0f;
        float ix = cx + pad;
        float iw = CARD_W - pad * 2.0f;

        Render2DHelper.drawScaledText(context, "Unsaved Configuration Changes",
                ix, cy + 14.0f, SystemTheme.foreground(), 0.95f, false);

        String badgeText = readOnlyOrProtected ? "Protected" : "Auto-Save OFF";
        float badgeW = Render2DHelper.getTextWidth(badgeText, 0.70f) + 10.0f;
        float badgeX = cx + CARD_W - pad - badgeW;
        int badgeCol = readOnlyOrProtected ? SystemTheme.WARNING : SystemTheme.primary();
        Render2DHelper.drawRoundedRectFloat(context, badgeX, cy + 12.0f, badgeW, 15.0f, 4.0f,
                ColorUtils.withAlpha(badgeCol, 42));
        Render2DHelper.drawRoundedOutlineFloat(context, badgeX, cy + 12.0f, badgeW, 15.0f, 4.0f, 1.0f,
                ColorUtils.withAlpha(badgeCol, 180));
        Render2DHelper.drawScaledText(context, badgeText, badgeX + 5.0f, cy + 16.0f, badgeCol, 0.70f, false);

        String line1 = "Profile '" + Render2DHelper.trimToWidth(configName, 0.80f, 160.0f)
                + "' has unsaved edits in memory.";
        String line2 = readOnlyOrProtected
                ? "Protected profile cannot be overwritten directly — use Save as Copy."
                : "A crash-recovery snapshot was saved before minimizing.";
        String line3 = "Dirty state: " + (ConfigDirtyTracker.getInstance().isDirty() ? "Modified (*)" : "Clean")
                + (ConfigRecoveryManager.getInstance().getLastWriteTimeMs() > 0L ? "  •  Recovery Ready" : "");

        Render2DHelper.drawScaledText(context, Render2DHelper.trimToWidth(line1, 0.78f, iw),
                ix, cy + 38.0f, SystemTheme.foreground(), 0.78f, false);
        Render2DHelper.drawScaledText(context, Render2DHelper.trimToWidth(line2, 0.72f, iw),
                ix, cy + 53.0f, SystemTheme.mutedFg(), 0.72f, false);
        Render2DHelper.drawScaledText(context, Render2DHelper.trimToWidth(line3, 0.70f, iw),
                ix, cy + 68.0f, SystemTheme.WARNING, 0.70f, false);

        // 2x2 Action Grid: [Save] [Save as Copy] / [Keep Unsaved] [Discard]
        float btnGap = 7.0f;
        float btnW = (iw - btnGap) * 0.5f;
        float btnH = 24.0f;
        float row1Y = cy + 86.0f;
        float row2Y = row1Y + btnH + 6.0f;

        drawActionButton(context, ix, row1Y, btnW, btnH,
                readOnlyOrProtected ? "Save (Locked)" : "Save",
                mouseX, mouseY, SystemTheme.SUCCESS, !readOnlyOrProtected);
        drawActionButton(context, ix + btnW + btnGap, row1Y, btnW, btnH,
                "Save as Copy",
                mouseX, mouseY, accent, true);
        drawActionButton(context, ix, row2Y, btnW, btnH,
                "Keep Unsaved",
                mouseX, mouseY, SystemTheme.primary(), true);
        drawActionButton(context, ix + btnW + btnGap, row2Y, btnW, btnH,
                "Discard",
                mouseX, mouseY, SystemTheme.DANGER, true);
    }

    private void drawActionButton(GuiGraphicsExtractor context, float x, float y, float w, float h,
                                  String label, int mouseX, int mouseY, int accent, boolean enabled) {
        boolean hovered = enabled && isInside(mouseX, mouseY, x, y, w, h);
        int bg = !enabled ? SystemTheme.surface()
                : (hovered ? ColorUtils.withAlpha(accent, 225) : SystemTheme.elevated());
        int outline = !enabled ? SystemTheme.border()
                : (hovered ? accent : ColorUtils.withAlpha(accent, 145));
        int tc = !enabled ? SystemTheme.mutedFg()
                : (hovered ? SystemTheme.contrastOn(accent) : SystemTheme.foreground());

        Render2DHelper.drawRoundedRectFloat(context, x, y, w, h, 6.0f, bg);
        Render2DHelper.drawRoundedOutlineFloat(context, x, y, w, h, 6.0f, 1.0f, outline);
        float tw = Render2DHelper.getTextWidth(label, 0.78f);
        Render2DHelper.drawScaledText(context, label, x + (w - tw) * 0.5f, y + 8.0f, tc, 0.78f, false);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent click, boolean doubled) {
        if (click.button() != InputConstants.MOUSE_BUTTON_LEFT) {
            return super.mouseClicked(click, doubled);
        }
        double mx = click.x();
        double my = click.y();

        float cx = Math.max(10.0f, (width - CARD_W) * 0.5f);
        float cy = Math.max(10.0f, (height - CARD_H) * 0.5f);
        float pad = 14.0f;
        float ix = cx + pad;
        float iw = CARD_W - pad * 2.0f;
        float btnGap = 7.0f;
        float btnW = (iw - btnGap) * 0.5f;
        float btnH = 24.0f;
        float row1Y = cy + 86.0f;
        float row2Y = row1Y + btnH + 6.0f;

        ConfigManager cm = ConfigManager.getInstance();
        if (isInside(mx, my, ix, row1Y, btnW, btnH)) {
            if (!readOnlyOrProtected && cm.saveConfig(configName)) {
                ChatUtils.sendClientMessage("§a[Config] §fКонфиг §b" + cm.getActiveConfigName() + " §fсохранён.");
                onClose();
            }
            return true;
        }
        if (isInside(mx, my, ix + btnW + btnGap, row1Y, btnW, btnH)) {
            String copyName = cm.saveAsCopy(configName);
            if (copyName != null) {
                ChatUtils.sendClientMessage("§a[Config] §fСохранена копия конфига §b" + copyName);
            }
            onClose();
            return true;
        }
        if (isInside(mx, my, ix, row2Y, btnW, btnH)) {
            onClose();
            return true;
        }
        if (isInside(mx, my, ix + btnW + btnGap, row2Y, btnW, btnH)) {
            if (cm.discardUnsavedChanges()) {
                ChatUtils.sendClientMessage("§e[Config] §fНесохранённые изменения отменены.");
            }
            onClose();
            return true;
        }
        return super.mouseClicked(click, doubled);
    }

    @Override
    public boolean keyPressed(KeyEvent input) {
        if (input.key() == InputConstants.KEY_ESCAPE) {
            onClose();
            return true;
        }
        return super.keyPressed(input);
    }

    @Override
    public void onClose() {
        if (minecraft != null && minecraft.gui != null) {
            if (minecraft.level == null) {
                Screen target = (parent != null && !(parent instanceof AbstractContainerScreen<?>))
                        ? parent
                        : new TitleScreen();
                minecraft.gui.setScreen(target);
            } else {
                minecraft.gui.setScreen(parent);
            }
        }
    }

    private static boolean isInside(double mx, double my, float x, float y, float w, float h) {
        return mx >= x && mx <= x + w && my >= y && my <= y + h;
    }
}
