package dev.opticumeclient.client.gui;

import dev.opticumeclient.client.render.ColorUtils;
import dev.opticumeclient.client.render.Easing;
import dev.opticumeclient.client.render.Render2DHelper;
import dev.opticumeclient.client.render.TextureAssets;
import dev.opticumeclient.client.render.ThemeManager;
import dev.opticumeclient.client.render.ThemeShimmerScope;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;

/**
 * Renders and handles clicks for the top bar of {@link ClickGuiScreen},
 * including page title, animated toast notifications, module count badge,
 * adaptive search pill, style switcher, theme/accent/size/filter pills.
 */
final class ClickGuiTopBar {
    static final float TOPBAR_H = 34.0f;

    private static final double TOAST_IN_SEC = 0.22;
    private static final double TOAST_HOLD_SEC = 2.05;
    private static final double TOAST_OUT_SEC = 0.35;

    interface Host {
        boolean isSidebarCollapsed();
        void toggleSidebar();
        void toggleDarkTheme();
        void toggleStyle();
        void openSearch();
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

    private static final class Layout {
        float btnSize;
        float btnY;
        float sideBtnX;
        float themeBtnX;
        float collapseBtnX;
        float boundBtnX;
        float styleBtnX;
        float accentBtnX;
        float sizeBtnX;
        float searchBtnX;

        float boundPillW;
        float stylePillW;
        float accentPillW;
        float sizePillW;
        float searchPillW;
        int searchMode; // 0=hidden, 1=icon(20), 2=Search(50), 3=Search Ctrl+F(82)
        boolean showSizePill;

        float titleX;
        float titleMaxW;
    }

    private final Host host;
    private final Layout layout = new Layout();
    private volatile String toastText = "";
    private volatile long toastStartNs = 0L;

    ClickGuiTopBar(Host host) {
        this.host = host;
    }

    void showToast(String msg) {
        this.toastText = msg != null ? msg : "";
        this.toastStartNs = System.nanoTime();
    }

    private void computeLayout(float tx, float ty, float tw, float th,
                               String themeName, String sizeLabel, String styleLabel) {
        Layout l = this.layout;
        l.btnSize = 20.0f;
        l.btnY = ty + (th - l.btnSize) * 0.5f;
        l.sideBtnX = tx + 10.0f;

        l.boundPillW = 40.0f;
        l.stylePillW = Math.max(46.0f, Render2DHelper.getTextWidth(styleLabel, 0.70f) + 12.0f);
        float maxAccentW = tw >= 480.0f ? 96.0f : 82.0f;
        l.accentPillW = Math.min(maxAccentW, Render2DHelper.getTextWidth(themeName, 0.70f) + 18.0f);
        l.sizePillW = Math.max(42.0f, Render2DHelper.getTextWidth(sizeLabel, 0.70f) + 12.0f);

        float gap = 4.0f;
        l.themeBtnX = tx + tw - 10.0f - l.btnSize;
        l.collapseBtnX = l.themeBtnX - (l.btnSize + gap);
        l.boundBtnX = l.collapseBtnX - (l.boundPillW + gap);
        l.styleBtnX = l.boundBtnX - (l.stylePillW + gap);
        l.accentBtnX = l.styleBtnX - (l.accentPillW + gap);
        l.sizeBtnX = l.accentBtnX - (l.sizePillW + gap);

        l.titleX = l.sideBtnX + l.btnSize + 8.0f;
        float minTitleReserve = 66.0f;
        l.showSizePill = tw >= 440.0f && l.sizeBtnX >= l.titleX + minTitleReserve;
        float rightMostAfterSize = l.showSizePill ? l.sizeBtnX : l.accentBtnX;
        float freeForSearchAndTitle = rightMostAfterSize - l.titleX - gap;

        if (freeForSearchAndTitle >= minTitleReserve + 86.0f) {
            l.searchMode = 3;
            l.searchPillW = 82.0f;
        } else if (freeForSearchAndTitle >= minTitleReserve + 54.0f) {
            l.searchMode = 2;
            l.searchPillW = 50.0f;
        } else if (freeForSearchAndTitle >= minTitleReserve + 22.0f) {
            l.searchMode = 1;
            l.searchPillW = 20.0f;
        } else {
            l.searchMode = 0;
            l.searchPillW = 0.0f;
        }

        l.searchBtnX = l.searchMode > 0 ? (rightMostAfterSize - l.searchPillW - gap) : rightMostAfterSize;
        float titleRightLimit = l.searchMode > 0 ? l.searchBtnX : rightMostAfterSize;
        l.titleMaxW = Math.max(0.0f, titleRightLimit - l.titleX - 6.0f);
    }

    void render(GuiGraphicsExtractor context, float tx, float ty, float tw, float th,
                int mouseX, int mouseY, float alpha, ClickGuiScreen.HoverTarget hoverTarget) {
        String themeName = ThemeManager.getInstance().getCurrentTheme().getName();
        String sizeLabel = host.getSizePresetLabel();
        ClickGuiStyle curStyle = SystemTheme.style();
        String styleLabel = curStyle.getDisplayName();
        boolean opticume = (curStyle == ClickGuiStyle.OPTICUME);

        computeLayout(tx, ty, tw, th, themeName, sizeLabel, styleLabel);
        Layout l = this.layout;

        context.enableScissor(Math.round(tx), Math.round(ty), Math.round(tx + tw), Math.round(ty + th));
        try {
            boolean sidebarCollapsed = host.isSidebarCollapsed();
            drawIconToolButton(context, l.sideBtnX, l.btnY, l.btnSize, TextureAssets.ICON_SIDEBAR,
                    mouseX, mouseY, sidebarCollapsed, opticume, alpha);
            if (ClickGuiTooltipRenderer.isInside(mouseX, mouseY, l.sideBtnX, l.btnY, l.btnSize, l.btnSize)) {
                hoverTarget.title = sidebarCollapsed ? "Expand Sidebar" : "MacOS Dock Mode";
                hoverTarget.description = sidebarCollapsed ? "Restore full sidebar navigation" : "Collapse sidebar into vertical macOS Dock icons";
            }

            if (l.titleMaxW >= 24.0f) {
                String title = host.getCurrentPageTitle();
                String shownTitle = Render2DHelper.trimToWidth(title, 1.02f, l.titleMaxW);
                Render2DHelper.drawScaledText(context, shownTitle, l.titleX, ty + 13.0f,
                        SystemTheme.fade(SystemTheme.foreground(), alpha), 1.02f, false);

                float badgeX = l.titleX + Render2DHelper.getTextWidth(shownTitle, 1.02f) + 8.0f;
                float badgeMaxW = (l.searchMode > 0 ? l.searchBtnX : (l.showSizePill ? l.sizeBtnX : l.accentBtnX)) - badgeX - 6.0f;

                float toastAlpha = 0.0f;
                float toastSlideY = 0.0f;
                String activeToast = this.toastText;
                long activeStartNs = this.toastStartNs;
                if (!activeToast.isEmpty() && activeStartNs > 0L) {
                    double elapsed = (System.nanoTime() - activeStartNs) / 1.0e9;
                    double totalDur = TOAST_IN_SEC + TOAST_HOLD_SEC + TOAST_OUT_SEC;
                    if (elapsed >= 0.0 && elapsed < totalDur) {
                        if (elapsed < TOAST_IN_SEC) {
                            float t = Easing.EASE_OUT_QUINT.apply((float) (elapsed / TOAST_IN_SEC));
                            toastAlpha = t;
                            toastSlideY = (1.0f - t) * 5.0f;
                        } else if (elapsed < TOAST_IN_SEC + TOAST_HOLD_SEC) {
                            toastAlpha = 1.0f;
                            toastSlideY = 0.0f;
                        } else {
                            float outT = (float) ((elapsed - TOAST_IN_SEC - TOAST_HOLD_SEC) / TOAST_OUT_SEC);
                            float fade = 1.0f - Easing.EASE_OUT_CUBIC.apply(Mth.clamp(outT, 0.0f, 1.0f));
                            toastAlpha = fade;
                            toastSlideY = -2.5f * (1.0f - fade);
                        }
                    } else {
                        this.toastText = "";
                        activeToast = "";
                    }
                }

                if (toastAlpha > 0.02f && badgeMaxW >= 24.0f && !activeToast.isEmpty()) {
                    String shownToast = Render2DHelper.trimToWidth(activeToast, 0.72f, Math.max(12.0f, badgeMaxW - 12.0f));
                    float pillW = Math.min(badgeMaxW, Render2DHelper.getTextWidth(shownToast, 0.72f) + 12.0f);
                    float pillY = ty + 10.0f + toastSlideY;
                    float ta = alpha * toastAlpha;
                    Render2DHelper.drawRoundedRectFloat(context, badgeX, pillY, pillW, 15.0f, 4.0f,
                            SystemTheme.fade(SystemTheme.elevated(), ta));
                    Render2DHelper.drawRoundedOutlineFloat(context, badgeX, pillY, pillW, 15.0f, 4.0f, 0.8f,
                            ColorUtils.withAlphaFactor(SystemTheme.SUCCESS, ta * 0.45f));
                    Render2DHelper.drawScaledText(context, shownToast, badgeX + 6.0f, pillY + 4.0f,
                            SystemTheme.fade(SystemTheme.SUCCESS, ta), 0.72f, false);
                }

                float countFade = 1.0f - toastAlpha;
                if (host.isModulePage() && countFade > 0.02f) {
                    String cnt = host.getDisplayedModuleCount() + " modules";
                    float pw = Render2DHelper.getTextWidth(cnt, 0.72f) + 10.0f;
                    if (pw <= badgeMaxW) {
                        float ca = alpha * countFade;
                        Render2DHelper.drawRoundedRectFloat(context, badgeX, ty + 10.5f, pw, 14.0f, 4.0f,
                                SystemTheme.fade(SystemTheme.elevated(), ca));
                        Render2DHelper.drawScaledText(context, cnt, badgeX + 5.0f, ty + 14.0f,
                                SystemTheme.fade(SystemTheme.mutedFg(), ca), 0.72f, false);
                    }
                }
            }

            int pillBg = SystemTheme.fade(SystemTheme.bg(), alpha * (opticume ? 0.82f : 0.94f));
            int pillHover = SystemTheme.fade(SystemTheme.elevated(), alpha * 0.94f);
            int pillBorder = SystemTheme.fade(SystemTheme.border(), alpha * 0.88f);
            int accent = ThemeManager.getInstance().getAccentColor(ThemeShimmerScope.GUI_ACCENTS, 0);

            // 1. Dark/Light Theme Button
            Identifier themeIcon = SystemTheme.isDark() ? TextureAssets.ICON_SUN : TextureAssets.ICON_MOON;
            drawIconToolButton(context, l.themeBtnX, l.btnY, l.btnSize, themeIcon, mouseX, mouseY, false, opticume, alpha);
            if (ClickGuiTooltipRenderer.isInside(mouseX, mouseY, l.themeBtnX, l.btnY, l.btnSize, l.btnSize)) {
                hoverTarget.title = SystemTheme.isDark() ? "Light Theme" : "Dark Theme";
                hoverTarget.description = "Switch between Dark and Light ClickGUI palettes";
            }

            // 2. Collapse/Expand All Button
            boolean anyExpanded = host.hasAnyExpandedDisplayed();
            drawIconToolButton(context, l.collapseBtnX, l.btnY, l.btnSize, TextureAssets.ICON_COLLAPSE,
                    mouseX, mouseY, anyExpanded, opticume, alpha);
            if (ClickGuiTooltipRenderer.isInside(mouseX, mouseY, l.collapseBtnX, l.btnY, l.btnSize, l.btnSize)) {
                hoverTarget.title = anyExpanded ? "Collapse All" : "Expand All";
                hoverTarget.description = "Toggle settings expansion on all visible module cards";
            }

            // 3. Bound Filter Pill
            boolean boundOnly = host.isBoundOnly();
            boolean bHov = ClickGuiTooltipRenderer.isInside(mouseX, mouseY, l.boundBtnX, l.btnY, l.boundPillW, l.btnSize);
            int activeFill = opticume ? accent : SystemTheme.primary();
            Render2DHelper.drawRoundedRectFloat(context, l.boundBtnX, l.btnY, l.boundPillW, l.btnSize, 5.5f,
                    boundOnly ? SystemTheme.fade(activeFill, alpha * 0.90f) : (bHov ? pillHover : pillBg));
            Render2DHelper.drawRoundedOutlineFloat(context, l.boundBtnX, l.btnY, l.boundPillW, l.btnSize, 5.5f, 0.9f,
                    boundOnly ? ColorUtils.withAlphaFactor(activeFill, alpha) : pillBorder);
            float boundTw = Render2DHelper.getTextWidth("Bound", 0.70f);
            Render2DHelper.drawScaledText(context, "Bound", l.boundBtnX + (l.boundPillW - boundTw) * 0.5f, l.btnY + 7.0f,
                    SystemTheme.fade(boundOnly ? SystemTheme.contrastOn(activeFill) : SystemTheme.foreground(), alpha), 0.70f, false);
            if (bHov) {
                hoverTarget.title = "Bound Filter: " + (boundOnly ? "ON" : "OFF");
                hoverTarget.description = "Show only modules with an assigned hotkey";
            }

            // 4. Style Switcher Pill (System / Opticume)
            boolean stHov = ClickGuiTooltipRenderer.isInside(mouseX, mouseY, l.styleBtnX, l.btnY, l.stylePillW, l.btnSize);
            int stBg = opticume ? ColorUtils.interpolateColor(pillBg, accent, stHov ? 0.24f : 0.14f) : (stHov ? pillHover : pillBg);
            int stBorder = opticume ? ColorUtils.withAlphaFactor(accent, alpha * 0.65f) : pillBorder;
            Render2DHelper.drawRoundedRectFloat(context, l.styleBtnX, l.btnY, l.stylePillW, l.btnSize, 5.5f, stBg);
            Render2DHelper.drawRoundedOutlineFloat(context, l.styleBtnX, l.btnY, l.stylePillW, l.btnSize, 5.5f, 0.9f, stBorder);
            float stTw = Render2DHelper.getTextWidth(styleLabel, 0.70f);
            Render2DHelper.drawScaledText(context, styleLabel, l.styleBtnX + (l.stylePillW - stTw) * 0.5f, l.btnY + 7.0f,
                    SystemTheme.fade(opticume ? SystemTheme.foreground() : SystemTheme.primary(), alpha), 0.70f, false);
            if (stHov) {
                hoverTarget.title = "ClickGUI Style: " + styleLabel;
                hoverTarget.description = "Switch between System (Shadcn) and Opticume (Liquid Glass)";
            }

            // 5. Accent Theme Pill
            boolean aHov = ClickGuiTooltipRenderer.isInside(mouseX, mouseY, l.accentBtnX, l.btnY, l.accentPillW, l.btnSize);
            Render2DHelper.drawRoundedRectFloat(context, l.accentBtnX, l.btnY, l.accentPillW, l.btnSize, 5.5f,
                    aHov ? pillHover : pillBg);
            Render2DHelper.drawRoundedOutlineFloat(context, l.accentBtnX, l.btnY, l.accentPillW, l.btnSize, 5.5f, 0.9f,
                    host.isThemesPage() ? ColorUtils.withAlphaFactor(accent, alpha * 0.9f) : pillBorder);
            Render2DHelper.drawRoundedRectFloat(context, l.accentBtnX + 5.5f, l.btnY + (l.btnSize - 6.5f) * 0.5f, 6.5f, 6.5f, 3.25f,
                    ColorUtils.withAlphaFactor(accent, alpha));
            Render2DHelper.drawScaledText(context, Render2DHelper.trimToWidth(themeName, 0.70f, l.accentPillW - 18.0f),
                    l.accentBtnX + 14.5f, l.btnY + 7.0f, SystemTheme.fade(SystemTheme.foreground(), alpha), 0.70f, false);
            if (aHov) {
                hoverTarget.title = "Theme: " + themeName;
                hoverTarget.description = "LMB cycle theme accent · RMB open Themes Editor";
            }

            // 6. Window Size Pill
            if (l.showSizePill) {
                boolean szHov = ClickGuiTooltipRenderer.isInside(mouseX, mouseY, l.sizeBtnX, l.btnY, l.sizePillW, l.btnSize);
                Render2DHelper.drawRoundedRectFloat(context, l.sizeBtnX, l.btnY, l.sizePillW, l.btnSize, 5.5f,
                        szHov ? pillHover : pillBg);
                Render2DHelper.drawRoundedOutlineFloat(context, l.sizeBtnX, l.btnY, l.sizePillW, l.btnSize, 5.5f, 0.9f, pillBorder);
                float szTw = Render2DHelper.getTextWidth(sizeLabel, 0.70f);
                Render2DHelper.drawScaledText(context, sizeLabel, l.sizeBtnX + (l.sizePillW - szTw) * 0.5f, l.btnY + 7.0f,
                        SystemTheme.fade(SystemTheme.foreground(), alpha), 0.70f, false);
                if (szHov) {
                    hoverTarget.title = "GUI Size: " + sizeLabel;
                    hoverTarget.description = "Click to cycle preset or drag bottom-right corner";
                }
            }

            // 7. Adaptive Clickable Search Pill
            if (l.searchMode > 0) {
                boolean srHov = ClickGuiTooltipRenderer.isInside(mouseX, mouseY, l.searchBtnX, l.btnY, l.searchPillW, l.btnSize);
                Render2DHelper.drawRoundedRectFloat(context, l.searchBtnX, l.btnY, l.searchPillW, l.btnSize, 5.5f,
                        srHov ? pillHover : pillBg);
                Render2DHelper.drawRoundedOutlineFloat(context, l.searchBtnX, l.btnY, l.searchPillW, l.btnSize, 5.5f, 0.9f,
                        srHov && opticume ? ColorUtils.withAlphaFactor(accent, alpha * 0.8f) : pillBorder);
                if (l.searchMode == 1) {
                    Render2DHelper.drawTextureFloat(context, TextureAssets.ICON_SEARCH, l.searchBtnX + 4.5f, l.btnY + 4.5f, 11.0f, 11.0f,
                            SystemTheme.fade(srHov ? SystemTheme.foreground() : SystemTheme.mutedFg(), alpha));
                } else {
                    Render2DHelper.drawTextureFloat(context, TextureAssets.ICON_SEARCH, l.searchBtnX + 5.5f, l.btnY + 5.5f, 9.0f, 9.0f,
                            SystemTheme.fade(srHov ? SystemTheme.foreground() : SystemTheme.mutedFg(), alpha));
                    Render2DHelper.drawScaledText(context, "Search", l.searchBtnX + 17.0f, l.btnY + 7.0f,
                            SystemTheme.fade(srHov ? SystemTheme.foreground() : SystemTheme.mutedFg(), alpha), 0.68f, false);
                    if (l.searchMode == 3) {
                        Render2DHelper.drawScaledText(context, "Ctrl+F", l.searchBtnX + 47.0f, l.btnY + 7.0f,
                                SystemTheme.fade(SystemTheme.mutedFg(), alpha * 0.85f), 0.65f, false);
                    }
                }
                if (srHov) {
                    hoverTarget.title = "Quick Search";
                    hoverTarget.description = "Search modules, categories, or settings (Ctrl+F)";
                }
            }
        } finally {
            context.disableScissor();
        }
    }

    boolean handleClick(double mx, double my, int button, float rightX, float winY, float rightW) {
        String themeName = ThemeManager.getInstance().getCurrentTheme().getName();
        String sizeLabel = host.getSizePresetLabel();
        String styleLabel = SystemTheme.style().getDisplayName();
        computeLayout(rightX, winY, rightW, TOPBAR_H, themeName, sizeLabel, styleLabel);
        Layout l = this.layout;

        if (ClickGuiTooltipRenderer.isInside(mx, my, l.sideBtnX, l.btnY, l.btnSize, l.btnSize)) {
            host.playClick();
            host.toggleSidebar();
            return true;
        }
        if (ClickGuiTooltipRenderer.isInside(mx, my, l.themeBtnX, l.btnY, l.btnSize, l.btnSize)) {
            host.playClick();
            host.toggleDarkTheme();
            return true;
        }
        if (ClickGuiTooltipRenderer.isInside(mx, my, l.collapseBtnX, l.btnY, l.btnSize, l.btnSize)) {
            host.playClick();
            host.toggleExpandAll();
            return true;
        }
        if (ClickGuiTooltipRenderer.isInside(mx, my, l.boundBtnX, l.btnY, l.boundPillW, l.btnSize)) {
            host.playClick();
            host.toggleBoundOnly();
            return true;
        }
        if (ClickGuiTooltipRenderer.isInside(mx, my, l.styleBtnX, l.btnY, l.stylePillW, l.btnSize)) {
            host.playClick();
            host.toggleStyle();
            return true;
        }
        if (ClickGuiTooltipRenderer.isInside(mx, my, l.accentBtnX, l.btnY, l.accentPillW, l.btnSize)) {
            host.playClick();
            if (button == 1) {
                host.openThemesPage();
            } else {
                host.cycleTheme();
            }
            return true;
        }
        if (l.showSizePill && ClickGuiTooltipRenderer.isInside(mx, my, l.sizeBtnX, l.btnY, l.sizePillW, l.btnSize)) {
            host.playClick();
            host.cycleSizePreset();
            return true;
        }
        if (l.searchMode > 0 && ClickGuiTooltipRenderer.isInside(mx, my, l.searchBtnX, l.btnY, l.searchPillW, l.btnSize)) {
            host.playClick();
            host.openSearch();
            return true;
        }

        if (button == 0) {
            host.startWindowDrag(mx, my);
            return true;
        }
        return false;
    }

    private static void drawIconToolButton(GuiGraphicsExtractor context, float x, float y, float size,
                                           Identifier icon, int mouseX, int mouseY, boolean active,
                                           boolean opticume, float alpha) {
        boolean hov = ClickGuiTooltipRenderer.isInside(mouseX, mouseY, x, y, size, size);
        int accent = opticume ? ThemeManager.getInstance().getAccentColor(ThemeShimmerScope.GUI_ACCENTS, 0) : SystemTheme.primary();
        int baseBg = SystemTheme.bg();
        int bg = active ? ColorUtils.withAlpha(accent, 42)
                : (hov ? SystemTheme.fade(SystemTheme.elevated(), alpha * 0.94f)
                : SystemTheme.fade(baseBg, alpha * (opticume ? 0.82f : 0.94f)));
        Render2DHelper.drawRoundedRectFloat(context, x, y, size, size, 5.5f, active ? ColorUtils.withAlphaFactor(bg, alpha) : bg);
        Render2DHelper.drawRoundedOutlineFloat(context, x, y, size, size, 5.5f, 0.9f,
                active ? ColorUtils.withAlphaFactor(accent, alpha * 0.85f) : SystemTheme.fade(SystemTheme.border(), alpha * 0.88f));
        int iconTint = active ? ColorUtils.withAlphaFactor(accent, alpha)
                : SystemTheme.fade(hov ? SystemTheme.foreground() : SystemTheme.mutedFg(), alpha);
        Render2DHelper.drawTextureFloat(context, icon, x + 4.5f, y + 4.5f, size - 9.0f, size - 9.0f, iconTint);
    }
}
