package dev.opticumeclient.client.gui;

import dev.opticumeclient.client.render.ColorUtils;
import dev.opticumeclient.client.render.Render2DHelper;
import dev.opticumeclient.client.render.TextureAssets;
import dev.opticumeclient.client.render.ThemeManager;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.resources.Identifier;

/**
 * Renders and handles clicks for the top bar of {@link ClickGuiScreen},
 * including page title, toast notifications, module count badge, theme/accent/size/filter pills.
 */
final class ClickGuiTopBar {
    static final float TOPBAR_H = 34.0f;

    interface Host {
        boolean isSidebarCollapsed();
        void toggleSidebar();
        void toggleDarkTheme();
        void toggleExpandAll();
        boolean isBoundOnly();
        void toggleBoundOnly();
        String getCurrentPageTitle();
        boolean isModulePage();
        int getDisplayedModuleCount();
        boolean isThemesPage();
        void openThemesPage();
        void cycleTheme();
        boolean hasAnyExpandedDisplayed();
        String getSizePresetLabel();
        void cycleSizePreset();
        void startWindowDrag(double mx, double my);
        void playClick();
    }

    private final Host host;
    private String toastText = "";
    private long toastTimestamp = 0L;

    ClickGuiTopBar(Host host) {
        this.host = host;
    }

    void showToast(String msg) {
        this.toastText = msg;
        this.toastTimestamp = System.currentTimeMillis();
    }

    void render(GuiGraphicsExtractor context, float tx, float ty, float tw, float th,
                int mouseX, int mouseY, float alpha, ClickGuiScreen.HoverTarget hoverTarget) {
        context.enableScissor(Math.round(tx), Math.round(ty), Math.round(tx + tw), Math.round(ty + th));

        float btnSize = 20.0f;
        float sideBtnX = tx + 10.0f;
        float btnY = ty + (th - btnSize) * 0.5f;
        boolean sidebarCollapsed = host.isSidebarCollapsed();
        drawIconToolButton(context, sideBtnX, btnY, btnSize, TextureAssets.ICON_SIDEBAR, mouseX, mouseY, sidebarCollapsed, alpha);
        if (ClickGuiTooltipRenderer.isInside(mouseX, mouseY, sideBtnX, btnY, btnSize, btnSize)) {
            hoverTarget.title = sidebarCollapsed ? "Expand Sidebar" : "MacOS Dock Mode";
            hoverTarget.description = sidebarCollapsed ? "Restore full sidebar navigation" : "Collapse sidebar into vertical macOS Dock icons";
        }

        String themeName = ThemeManager.getInstance().getCurrentTheme().getName();
        float accentPillW = Math.min(92.0f, Render2DHelper.getTextWidth(themeName, 0.72f) + 20.0f);
        String sizeLabel = host.getSizePresetLabel();
        float sizePillW = Math.max(46.0f, Render2DHelper.getTextWidth(sizeLabel, 0.72f) + 14.0f);
        float boundPillW = 44.0f;

        float themeBtnX = tx + tw - 10.0f - btnSize;
        float collapseBtnX = themeBtnX - (btnSize + 5.0f);
        float boundBtnX = collapseBtnX - (boundPillW + 5.0f);
        float accentBtnX = boundBtnX - (accentPillW + 5.0f);
        float sizeBtnX = accentBtnX - (sizePillW + 5.0f);

        float titleX = sideBtnX + btnSize + 10.0f;
        float titleMaxW = Math.max(0.0f, sizeBtnX - titleX - 6.0f);
        String title = host.getCurrentPageTitle();
        if (titleMaxW >= 24.0f) {
            String shownTitle = Render2DHelper.trimToWidth(title, 1.02f, titleMaxW);
            Render2DHelper.drawScaledText(context, shownTitle, titleX, ty + 13.0f,
                    SystemTheme.fade(SystemTheme.foreground(), alpha), 1.02f, false);

            float badgeX = titleX + Render2DHelper.getTextWidth(shownTitle, 1.02f) + 8.0f;
            float badgeMaxW = sizeBtnX - badgeX - 6.0f;
            if (!toastText.isEmpty() && System.currentTimeMillis() - toastTimestamp < 2600L) {
                float pillW = Render2DHelper.getTextWidth(toastText, 0.72f) + 12.0f;
                if (pillW <= badgeMaxW) {
                    Render2DHelper.drawRoundedRectFloat(context, badgeX, ty + 10.0f, pillW, 15.0f, 4.0f,
                            SystemTheme.fade(SystemTheme.elevated(), alpha));
                    Render2DHelper.drawScaledText(context, toastText, badgeX + 6.0f, ty + 14.0f,
                            SystemTheme.fade(SystemTheme.SUCCESS, alpha), 0.72f, false);
                }
            } else if (host.isModulePage()) {
                String cnt = host.getDisplayedModuleCount() + " modules";
                float pw = Render2DHelper.getTextWidth(cnt, 0.72f) + 10.0f;
                if (pw <= badgeMaxW) {
                    Render2DHelper.drawRoundedRectFloat(context, badgeX, ty + 10.5f, pw, 14.0f, 4.0f,
                            SystemTheme.fade(SystemTheme.elevated(), alpha));
                    Render2DHelper.drawScaledText(context, cnt, badgeX + 5.0f, ty + 14.0f,
                            SystemTheme.fade(SystemTheme.mutedFg(), alpha), 0.72f, false);
                }
            }
        }

        int glassPillBg = SystemTheme.fade(SystemTheme.isDark() ? 0xE01D1F27 : SystemTheme.bg(), alpha * 0.86f);
        int glassPillHover = SystemTheme.fade(SystemTheme.elevated(), alpha * 0.94f);
        int glassBorder = SystemTheme.fade(SystemTheme.border(), alpha * 0.85f);
        int accent = ThemeManager.getInstance().getAccentColor(0);

        float rx = themeBtnX;
        Identifier themeIcon = SystemTheme.isDark() ? TextureAssets.ICON_SUN : TextureAssets.ICON_MOON;
        drawIconToolButton(context, rx, btnY, btnSize, themeIcon, mouseX, mouseY, false, alpha);
        if (ClickGuiTooltipRenderer.isInside(mouseX, mouseY, rx, btnY, btnSize, btnSize)) {
            hoverTarget.title = SystemTheme.isDark() ? "Light Theme" : "Dark Theme";
            hoverTarget.description = "Switch between Dark and Light ClickGUI palettes";
        }

        boolean anyExpanded = host.hasAnyExpandedDisplayed();
        rx = collapseBtnX;
        drawIconToolButton(context, rx, btnY, btnSize, TextureAssets.ICON_COLLAPSE, mouseX, mouseY, anyExpanded, alpha);
        if (ClickGuiTooltipRenderer.isInside(mouseX, mouseY, rx, btnY, btnSize, btnSize)) {
            hoverTarget.title = anyExpanded ? "Collapse All" : "Expand All";
            hoverTarget.description = "Toggle settings expansion on all visible module cards";
        }

        boolean boundOnly = host.isBoundOnly();
        rx = boundBtnX;
        boolean bHov = ClickGuiTooltipRenderer.isInside(mouseX, mouseY, rx, btnY, boundPillW, btnSize);
        Render2DHelper.drawRoundedRectFloat(context, rx, btnY, boundPillW, btnSize, 5.5f,
                boundOnly ? SystemTheme.fade(accent, alpha * 0.88f) : (bHov ? glassPillHover : glassPillBg));
        Render2DHelper.drawRoundedOutlineFloat(context, rx, btnY, boundPillW, btnSize, 5.5f, 0.9f,
                boundOnly ? ColorUtils.withAlphaFactor(accent, alpha) : glassBorder);
        float boundTw = Render2DHelper.getTextWidth("Bound", 0.72f);
        Render2DHelper.drawScaledText(context, "Bound", rx + (boundPillW - boundTw) * 0.5f, btnY + 7.0f,
                SystemTheme.fade(boundOnly ? 0xFFFFFFFF : SystemTheme.foreground(), alpha), 0.72f, false);
        if (bHov) {
            hoverTarget.title = "Bound Filter: " + (boundOnly ? "ON" : "OFF");
            hoverTarget.description = "Show only modules with an assigned hotkey";
        }

        rx = accentBtnX;
        boolean aHov = ClickGuiTooltipRenderer.isInside(mouseX, mouseY, rx, btnY, accentPillW, btnSize);
        Render2DHelper.drawRoundedRectFloat(context, rx, btnY, accentPillW, btnSize, 5.5f,
                aHov ? glassPillHover : glassPillBg);
        Render2DHelper.drawRoundedOutlineFloat(context, rx, btnY, accentPillW, btnSize, 5.5f, 0.9f,
                host.isThemesPage() ? ColorUtils.withAlphaFactor(accent, alpha * 0.9f) : glassBorder);
        Render2DHelper.drawRoundedRectFloat(context, rx + 5.5f, btnY + (btnSize - 6.5f) * 0.5f, 6.5f, 6.5f, 3.25f,
                ColorUtils.withAlphaFactor(accent, alpha));
        Render2DHelper.drawScaledText(context, Render2DHelper.trimToWidth(themeName, 0.72f, accentPillW - 19.0f),
                rx + 15.0f, btnY + 7.0f, SystemTheme.fade(SystemTheme.foreground(), alpha), 0.72f, false);
        if (aHov) {
            hoverTarget.title = "Theme: " + themeName;
            hoverTarget.description = "LMB cycle theme accent · RMB open Themes Editor";
        }

        rx = sizeBtnX;
        if (rx >= sideBtnX + btnSize + 4.0f) {
            boolean szHov = ClickGuiTooltipRenderer.isInside(mouseX, mouseY, rx, btnY, sizePillW, btnSize);
            Render2DHelper.drawRoundedRectFloat(context, rx, btnY, sizePillW, btnSize, 5.5f,
                    szHov ? glassPillHover : glassPillBg);
            Render2DHelper.drawRoundedOutlineFloat(context, rx, btnY, sizePillW, btnSize, 5.5f, 0.9f, glassBorder);
            float szTw = Render2DHelper.getTextWidth(sizeLabel, 0.72f);
            Render2DHelper.drawScaledText(context, sizeLabel, rx + (sizePillW - szTw) * 0.5f, btnY + 7.0f,
                    SystemTheme.fade(SystemTheme.foreground(), alpha), 0.72f, false);
            if (szHov) {
                hoverTarget.title = "GUI Size: " + sizeLabel;
                hoverTarget.description = "Click to cycle preset or drag bottom-right corner";
            }
        }
        context.disableScissor();
    }

    boolean handleClick(double mx, double my, int button, float rightX, float winY, float rightW) {
        float btnSize = 20.0f;
        float btnY = winY + (TOPBAR_H - btnSize) * 0.5f;
        float sideBtnX = rightX + 10.0f;
        if (ClickGuiTooltipRenderer.isInside(mx, my, sideBtnX, btnY, btnSize, btnSize)) {
            host.playClick();
            host.toggleSidebar();
            return true;
        }

        float rx = rightX + rightW - 10.0f - btnSize;
        if (ClickGuiTooltipRenderer.isInside(mx, my, rx, btnY, btnSize, btnSize)) {
            host.playClick();
            host.toggleDarkTheme();
            return true;
        }
        rx -= (btnSize + 5.0f);
        if (ClickGuiTooltipRenderer.isInside(mx, my, rx, btnY, btnSize, btnSize)) {
            host.playClick();
            host.toggleExpandAll();
            return true;
        }
        float boundPillW = 44.0f;
        rx -= (boundPillW + 5.0f);
        if (ClickGuiTooltipRenderer.isInside(mx, my, rx, btnY, boundPillW, btnSize)) {
            host.playClick();
            host.toggleBoundOnly();
            return true;
        }
        String themeName = ThemeManager.getInstance().getCurrentTheme().getName();
        float accentPillW = Math.min(92.0f, Render2DHelper.getTextWidth(themeName, 0.72f) + 20.0f);
        rx -= (accentPillW + 5.0f);
        if (ClickGuiTooltipRenderer.isInside(mx, my, rx, btnY, accentPillW, btnSize)) {
            host.playClick();
            if (button == 1) {
                host.openThemesPage();
            } else {
                host.cycleTheme();
            }
            return true;
        }
        String sizeLabel = host.getSizePresetLabel();
        float sizePillW = Math.max(46.0f, Render2DHelper.getTextWidth(sizeLabel, 0.72f) + 14.0f);
        rx -= (sizePillW + 5.0f);
        if (rx >= sideBtnX + btnSize + 4.0f && ClickGuiTooltipRenderer.isInside(mx, my, rx, btnY, sizePillW, btnSize)) {
            host.playClick();
            host.cycleSizePreset();
            return true;
        }

        if (button == 0) {
            host.startWindowDrag(mx, my);
            return true;
        }
        return false;
    }

    private static void drawIconToolButton(GuiGraphicsExtractor context, float x, float y, float size,
                                           Identifier icon, int mouseX, int mouseY, boolean active, float alpha) {
        boolean hov = ClickGuiTooltipRenderer.isInside(mouseX, mouseY, x, y, size, size);
        int accent = ThemeManager.getInstance().getAccentColor(0);
        int bg = active ? ColorUtils.withAlpha(accent, 42)
                : (hov ? SystemTheme.fade(SystemTheme.elevated(), alpha * 0.94f)
                : SystemTheme.fade(SystemTheme.isDark() ? 0xE01D1F27 : SystemTheme.bg(), alpha * 0.86f));
        Render2DHelper.drawRoundedRectFloat(context, x, y, size, size, 5.5f, active ? ColorUtils.withAlphaFactor(bg, alpha) : bg);
        Render2DHelper.drawRoundedOutlineFloat(context, x, y, size, size, 5.5f, 0.9f,
                active ? ColorUtils.withAlphaFactor(accent, alpha * 0.85f) : SystemTheme.fade(SystemTheme.border(), alpha * 0.85f));
        int iconTint = active ? ColorUtils.withAlphaFactor(accent, alpha)
                : SystemTheme.fade(hov ? SystemTheme.foreground() : SystemTheme.mutedFg(), alpha);
        Render2DHelper.drawTextureFloat(context, icon, x + 4.5f, y + 4.5f, size - 9.0f, size - 9.0f, iconTint);
    }
}
