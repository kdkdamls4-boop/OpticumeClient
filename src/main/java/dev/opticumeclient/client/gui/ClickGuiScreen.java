package dev.opticumeclient.client.gui;

import com.mojang.blaze3d.platform.InputConstants;
import dev.opticumeclient.client.config.ConfigManager;
import dev.opticumeclient.client.hud.HudManager;
import dev.opticumeclient.client.modules.Category;
import dev.opticumeclient.client.modules.Module;
import dev.opticumeclient.client.render.Easing;
import dev.opticumeclient.client.render.Render2DHelper;
import dev.opticumeclient.client.render.TextureAssets;
import dev.opticumeclient.client.render.ThemeManager;
import dev.opticumeclient.client.render.UiSpring;
import dev.opticumeclient.client.render.UiTween;
import dev.opticumeclient.client.setting.BindSetting;
import dev.opticumeclient.client.setting.ColorSetting;
import dev.opticumeclient.client.setting.NumberSetting;
import dev.opticumeclient.client.setting.TextSetting;
import dev.opticumeclient.client.ui.menu.MenuConfigStore;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import org.joml.Matrix3x2fStack;

/**
 * OpticumeClient ClickGUI coordinator delegating window chrome, sidebar/dock, top bar,
 * tooltips, key hint bar, and module grid to specialized controllers.
 */
public class ClickGuiScreen extends Screen {
    public static float WINDOW_WIDTH = 625.0f;
    public static float WINDOW_HEIGHT = 375.0f;

    enum NavPage {
        ALL_MODULES,
        FAVORITES,
        CATEGORY,
        THEMES,
        EVENTS,
        AUTOBUY,
        NEURO,
        CONFIGS,
        FRIENDS,
        SCRIPTS
    }

    public static final class HoverTarget {
        public String title;
        public String description;
    }

    private static NavPage activePage = NavPage.CATEGORY;
    private static Category selectedCategory = Category.COMBAT;
    private static boolean stateLoaded = false;
    private static boolean favoritesLoaded = false;

    private final SystemSearchModal searchModal = new SystemSearchModal();
    private final SystemPages pages = new SystemPages();
    private final ThemesPage themesPage = new ThemesPage();
    private final EventsPage eventsPage = new EventsPage();
    private final AutoBuyPage autoBuyPage = new AutoBuyPage();
    private final NeuroPage neuroPage = new NeuroPage();
    private final ScriptsPage scriptsPage = new ScriptsPage();
    private final HoverTarget hoverTarget = new HoverTarget();

    private final ClickGuiWindowController windowController = new ClickGuiWindowController();
    private final ClickGuiModuleGrid moduleGrid = new ClickGuiModuleGrid();
    private final ClickGuiSidebar sidebar;
    private final ClickGuiTopBar topBar;

    private final float[] winBoundsBuf = new float[4];
    private final UiSpring openSpring = new UiSpring(0.0f, 380.0f, 0.88f);
    private final UiTween pageTransition = new UiTween(1.0f, 0.20f, Easing.EASE_OUT_QUINT);
    private NavPage lastRenderedPage = null;
    private Category lastRenderedCategory = null;

    private float lastWinCenterX = 0.0f;
    private float lastWinCenterY = 0.0f;
    private float lastWinScale = 1.0f;
    private float lastWinShiftY = 0.0f;
    private boolean lastTextInputActive = false;

    private boolean closing = false;
    private boolean hudEditorMode = false;
    private static boolean hudEditorModeGlobal = false;

    private Module bindingModule = null;
    private BindSetting activeBindingSetting = null;
    private Module focusedTextModule = null;
    private TextSetting focusedTextSetting = null;
    private NumberSetting draggingSlider = null;
    private float draggingSliderX = 0.0f;
    private float draggingSliderW = 1.0f;

    private ColorSetting draggingColor = null;
    private int colorDragMode = 0;
    private float colorBoxX, colorBoxY, colorBoxW, colorBoxH;
    private long lastNanos = System.nanoTime();

    public static void openOnAutoBuy() {
        activePage = NavPage.AUTOBUY;
        Minecraft.getInstance().setScreenAndShow(new ClickGuiScreen());
    }

    public ClickGuiScreen() {
        super(Component.literal("OpticumeClient ClickGUI"));
        ensureLoaded();
        moduleGrid.initCards();

        this.sidebar = new ClickGuiSidebar(new ClickGuiSidebar.Host() {
            @Override
            public boolean isEntryActive(ClickGuiSidebar.SideEntry e) {
                if (e.hudEditor()) return hudEditorMode;
                if (e.searchBtn()) return searchModal.isOpen();
                if (e.page() == NavPage.CATEGORY) return activePage == NavPage.CATEGORY && selectedCategory == e.category();
                return activePage == e.page();
            }

            @Override
            public void onEntrySelected(ClickGuiSidebar.SideEntry entry) {
                if (entry.hudEditor()) {
                    hudEditorMode = true;
                } else if (entry.searchBtn()) {
                    searchModal.open();
                } else if (entry.page() == NavPage.CATEGORY) {
                    activePage = NavPage.CATEGORY;
                    selectedCategory = entry.category();
                    moduleGrid.resetScroll();
                } else {
                    activePage = entry.page();
                    moduleGrid.resetScroll();
                    if (activePage == NavPage.EVENTS) eventsPage.resetScroll();
                    if (activePage == NavPage.AUTOBUY) autoBuyPage.resetScroll();
                    if (activePage == NavPage.NEURO) neuroPage.resetScroll();
                    if (activePage == NavPage.SCRIPTS) scriptsPage.resetScroll();
                }
            }

            @Override
            public boolean isSearchOpen() {
                return searchModal.isOpen();
            }

            @Override
            public String getPlayerName() {
                return (minecraft != null && minecraft.getUser() != null) ? minecraft.getUser().getName() : "Player";
            }

            @Override
            public String getActiveConfigName() {
                return ConfigManager.getInstance().getActiveConfigName();
            }
        });
        this.sidebar.syncWidthAfterLoad();

        this.topBar = new ClickGuiTopBar(new ClickGuiTopBar.Host() {
            @Override
            public boolean isSidebarCollapsed() {
                return ClickGuiSidebar.isCollapsed();
            }

            @Override
            public void toggleSidebar() {
                sidebar.toggleCollapsed();
            }

            @Override
            public void toggleDarkTheme() {
                SystemTheme.toggleDark();
                themesPage.syncToneTabToSystem();
                showToast((SystemTheme.isDark() ? "Dark" : "Light") + " · " + ThemeManager.getInstance().getCurrentTheme().getName());
            }

            @Override
            public void toggleStyle() {
                ClickGuiStyle next = SystemTheme.toggleStyle();
                showToast("Style: " + next.getDisplayName());
            }

            @Override
            public void openSearch() {
                unfocusAllInputs();
                searchModal.open();
            }

            @Override
            public void toggleExpandAll() {
                if (!isModulePage()) {
                    showToast("Switch to Modules tab to expand/collapse cards");
                    return;
                }
                moduleGrid.toggleExpandAll(activePage, selectedCategory, ClickGuiScreen.this);
            }

            @Override
            public boolean isBoundOnly() {
                return moduleGrid.isBoundOnly();
            }

            @Override
            public void toggleBoundOnly() {
                boolean nowBound = moduleGrid.toggleBoundOnly();
                showToast(nowBound ? "Filter: Bound only" : "Filter: All modules");
            }

            @Override
            public String getCurrentPageTitle() {
                return ClickGuiScreen.this.getCurrentPageTitle();
            }

            @Override
            public boolean isModulePage() {
                return ClickGuiScreen.this.isModulePage();
            }

            @Override
            public int getDisplayedModuleCount() {
                return moduleGrid.getDisplayedModules(activePage, selectedCategory).size();
            }

            @Override
            public boolean isThemesPage() {
                return activePage == NavPage.THEMES;
            }

            @Override
            public void openThemesPage() {
                unfocusAllInputs();
                activePage = NavPage.THEMES;
            }

            @Override
            public void cycleTheme() {
                ThemeManager.getInstance().nextTheme();
                showToast("Accent: " + ThemeManager.getInstance().getCurrentTheme().getName());
            }

            @Override
            public boolean hasAnyExpandedDisplayed() {
                return moduleGrid.hasAnyExpandedDisplayed(activePage, selectedCategory);
            }

            @Override
            public String getSizePresetLabel() {
                return windowController.getSizePresetLabel();
            }

            @Override
            public void cycleSizePreset() {
                showToast("GUI Size: " + windowController.cycleSizePreset());
            }

            @Override
            public void startWindowDrag(double mx, double my) {
                windowController.startDrag(mx, my);
            }

            @Override
            public void playClick() {
                ClickGuiScreen.this.playClick();
            }
        });
    }

    private void ensureLoaded() {
        SystemTheme.ensureLoaded();
        if (!stateLoaded) {
            stateLoaded = true;
            ClickGuiSidebar.setCollapsed(MenuConfigStore.getBoolean("clickGuiSidebarCollapsed", false));
            windowController.loadFromConfig();
        }
        if (!favoritesLoaded) {
            favoritesLoaded = true;
            ClickGuiModuleGrid.loadFavorites();
        }
    }

    public static int normalizeMouseButton(int rawButton) {
        if (rawButton == InputConstants.MOUSE_BUTTON_LEFT) return 0;
        if (rawButton == InputConstants.MOUSE_BUTTON_RIGHT) return 1;
        if (rawButton == InputConstants.MOUSE_BUTTON_MIDDLE) return 2;
        return rawButton;
    }

    public static boolean isMouseOverWindow(float mouseX, float mouseY) {
        return ClickGuiWindowController.isMouseOverWindow(mouseX, mouseY);
    }

    public static boolean isHudEditorModeActive() {
        return hudEditorModeGlobal;
    }

    private static float getContentY(float winY) {
        return winY + ClickGuiTopBar.TOPBAR_H + 1.0f;
    }

    private static float getContentH(float winH) {
        return Math.max(40.0f, winH - ClickGuiTopBar.TOPBAR_H - 1.0f - KeyHintBar.BAR_HEIGHT - 1.0f);
    }

    private double toLocalMouseX(double screenX) {
        if (Math.abs(lastWinScale - 1.0f) <= 1.0e-4f) {
            return screenX;
        }
        return lastWinCenterX + (screenX - lastWinCenterX) / Math.max(0.05f, lastWinScale);
    }

    private double toLocalMouseY(double screenY) {
        if (Math.abs(lastWinScale - 1.0f) <= 1.0e-4f && Math.abs(lastWinShiftY) <= 1.0e-4f) {
            return screenY;
        }
        return lastWinCenterY + (screenY - lastWinCenterY - lastWinShiftY) / Math.max(0.05f, lastWinScale);
    }

    @Override
    protected void init() {
        super.init();
        lastNanos = System.nanoTime();
        openSpring.setImmediate(0.0f);
        closing = false;
        lastTextInputActive = false;
        lastWinScale = 1.0f;
        lastWinShiftY = 0.0f;
        lastRenderedPage = activePage;
        lastRenderedCategory = selectedCategory;
        pageTransition.setImmediate(1.0f);
        ClickGuiTooltipRenderer.resetAnimations();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor context, int mouseX, int mouseY, float delta) {
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor context, int mouseX, int mouseY, float delta) {
        TextureAssets.ensureInitialized();
        hoverTarget.title = null;
        hoverTarget.description = null;
        sidebar.clearDockTooltip();

        long now = System.nanoTime();
        float dt = Math.min(0.05f, Math.max(0.0001f, (now - lastNanos) / 1.0e9f));
        lastNanos = now;

        SystemTheme.update(dt);
        searchModal.update(dt);
        syncTextInputFocus();

        float rawOpen = openSpring.update(closing ? 0.0f : 1.0f, dt);
        float alpha = Mth.clamp(rawOpen, 0.0f, 1.0f);
        if (closing && rawOpen <= 0.03f) {
            windowController.setTransform(lastWinCenterX, lastWinCenterY, 1.0f, 0.0f, true);
            if (minecraft != null && minecraft.gui != null) {
                minecraft.gui.setScreen(null);
            }
            return;
        }

        windowController.setHudEditorOnly(hudEditorMode);
        hudEditorModeGlobal = hudEditorMode && !closing;
        if (hudEditorMode) {
            ClickGuiWindowController.renderHudEditorBar(context, this.width, mouseX, mouseY);
            return;
        }

        sidebar.updateAnimations(dt);
        moduleGrid.updateScrollAnimation(dt);

        if (activePage != lastRenderedPage || (activePage == NavPage.CATEGORY && selectedCategory != lastRenderedCategory)) {
            lastRenderedPage = activePage;
            lastRenderedCategory = selectedCategory;
            pageTransition.setImmediate(0.0f);
            pageTransition.to(1.0f, 0.20f, Easing.EASE_OUT_QUINT, now);
        }

        windowController.computeWindowBounds(this.width, this.height, winBoundsBuf);
        float winX = winBoundsBuf[0];
        float winY = winBoundsBuf[1];
        float winW = winBoundsBuf[2];
        float winH = winBoundsBuf[3];

        float scale = Math.max(0.5f, 0.93f + 0.07f * rawOpen);
        float shiftY = (1.0f - rawOpen) * 10.0f;
        float centerX = winX + winW * 0.5f;
        float centerY = winY + winH * 0.5f;
        lastWinCenterX = centerX;
        lastWinCenterY = centerY;
        lastWinScale = scale;
        lastWinShiftY = shiftY;
        windowController.setTransform(centerX, centerY, scale, shiftY, closing);

        int localMouseX = closing ? Integer.MIN_VALUE : (int) Math.round(toLocalMouseX(mouseX));
        int localMouseY = closing ? Integer.MIN_VALUE : (int) Math.round(toLocalMouseY(mouseY));

        float effSideW = sidebar.getEffectiveWidth(winW);
        float divX = winX + effSideW;
        float rightX = divX + 1.0f;
        float rightW = Math.max(80.0f, winW - effSideW - 1.0f);
        float contentY = getContentY(winY);
        float contentH = getContentH(winH);
        float hintBarY = contentY + contentH + 1.0f;

        Matrix3x2fStack pose = context.pose();
        pose.pushMatrix();
        pose.translate(centerX, centerY + shiftY);
        pose.scale(scale, scale);
        pose.translate(-centerX, -centerY);
        try {
            windowController.renderShellBackground(context, winX, winY, winW, winH, alpha);

            sidebar.render(context, dt, winX, winY, effSideW, winH, localMouseX, localMouseY, alpha);

            Render2DHelper.drawRect(context, divX, winY + 1.0f, 1.0f, winH - 2.0f, SystemTheme.fade(SystemTheme.border(), alpha));

            topBar.render(context, rightX, winY, rightW, ClickGuiTopBar.TOPBAR_H, localMouseX, localMouseY, alpha, hoverTarget);

            Render2DHelper.drawRect(context, rightX, winY + ClickGuiTopBar.TOPBAR_H, rightW, 1.0f, SystemTheme.fade(SystemTheme.border(), alpha));

            // PageTransitionAnimation inside clipped content bounds (0 extra FBOs)
            float pt = Mth.clamp(pageTransition.get(now), 0.0f, 1.0f);
            float pageAlpha = alpha * pt;
            float slideY = (1.0f - pt) * 7.0f;
            float pageScale = Mth.lerp(pt, 0.97f, 1.0f);
            float pcx = rightX + rightW * 0.5f;
            float pcy = contentY + contentH * 0.5f;

            context.enableScissor(Math.round(rightX), Math.round(contentY), Math.round(rightX + rightW), Math.round(contentY + contentH));
            pose.pushMatrix();
            if (pt < 0.999f) {
                pose.translate(pcx, pcy + slideY);
                pose.scale(pageScale, pageScale);
                pose.translate(-pcx, -pcy);
            }
            try {
                renderContentArea(context, dt, rightX, contentY, rightW, contentH, localMouseX, localMouseY, pageAlpha);
            } finally {
                pose.popMatrix();
                context.disableScissor();
            }

            Render2DHelper.drawRect(context, rightX, contentY + contentH, rightW, 1.0f,
                    SystemTheme.fade(SystemTheme.border(), alpha * 0.85f));
            boolean bindingActive = (bindingModule != null || activeBindingSetting != null);
            KeyHintBar.render(context, rightX, hintBarY, rightW, bindingActive, searchModal.isOpen(), isModulePage(), alpha);

            windowController.renderShellChrome(context, winX, winY, winW, winH, localMouseX, localMouseY, alpha, hoverTarget);

            if (activePage == NavPage.THEMES && themesPage.hasVisibleOverlay()) {
                themesPage.renderOverlay(context, winX, winY, winW, winH, localMouseX, localMouseY, alpha);
            }
        } finally {
            pose.popMatrix();
        }

        boolean blockingOverlay = searchModal.isOpen()
                || (activePage == NavPage.AUTOBUY && autoBuyPage.hasOpenModal())
                || (activePage == NavPage.THEMES && themesPage.hasOpenOverlay());
        String dockLabel = sidebar.getDockTooltipLabel();
        if (!blockingOverlay && dockLabel != null && sidebar.getSidebarWidth() < 68.0f && !closing) {
            float screenDockRightX = centerX + (rightX - centerX) * scale;
            float screenDockY = centerY + shiftY + (sidebar.getDockTooltipY() - centerY) * scale;
            float screenWinY = centerY + shiftY + (winY - centerY) * scale;
            ClickGuiTooltipRenderer.renderDockTooltip(context, dockLabel, screenDockY,
                    screenDockRightX, screenWinY, winH * scale, dt, alpha);
        } else {
            ClickGuiTooltipRenderer.renderDockTooltip(context, null, 0.0f, rightX, winY, winH, dt, alpha);
        }

        if (activePage == NavPage.AUTOBUY && (autoBuyPage.hasOpenModal() || autoBuyPage.hasVisibleModal())) {
            autoBuyPage.renderOverlay(context, dt, winX, winY, winW, winH, this.width, this.height, mouseX, mouseY);
        }

        searchModal.render(context, winX, winY, winW, winH, this.width, this.height, mouseX, mouseY);

        if (!blockingOverlay && dockLabel == null && !closing) {
            ClickGuiTooltipRenderer.renderTooltip(context, hoverTarget.title, hoverTarget.description,
                    mouseX, mouseY, this.width, this.height, dt, alpha);
        } else {
            ClickGuiTooltipRenderer.renderTooltip(context, null, null, mouseX, mouseY, this.width, this.height, dt, alpha);
        }
    }

    private void renderContentArea(GuiGraphicsExtractor context, float dt, float cx, float cy, float cw, float ch,
                                   int mouseX, int mouseY, float alpha) {
        switch (activePage) {
            case THEMES -> themesPage.render(context, dt, cx, cy, cw, ch, mouseX, mouseY, alpha);
            case EVENTS -> eventsPage.render(context, dt, cx, cy, cw, ch, mouseX, mouseY, alpha);
            case AUTOBUY -> autoBuyPage.render(context, dt, cx, cy, cw, ch, mouseX, mouseY, alpha);
            case NEURO -> neuroPage.render(context, dt, cx, cy, cw, ch, mouseX, mouseY, alpha);
            case CONFIGS -> pages.renderConfigs(context, dt, cx, cy, cw, ch, mouseX, mouseY, alpha);
            case FRIENDS -> pages.renderFriends(context, dt, cx, cy, cw, ch, mouseX, mouseY, alpha, hoverTarget);
            case SCRIPTS -> scriptsPage.render(context, dt, cx, cy, cw, ch, mouseX, mouseY, alpha, hoverTarget);
            default -> moduleGrid.render(context, dt, cx, cy, cw, ch, mouseX, mouseY, alpha,
                    activePage, selectedCategory, searchModal.isOpen(), bindingModule, this, hoverTarget);
        }
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent click, boolean doubled) {
        if (closing) {
            return true;
        }
        double screenMx = click.x();
        double screenMy = click.y();
        int button = normalizeMouseButton(click.button());

        if (activeBindingSetting != null && !hudEditorMode) {
            if (click.button() != InputConstants.MOUSE_BUTTON_LEFT) {
                activeBindingSetting.setValue(-100 + click.button());
            }
            activeBindingSetting = null;
            return true;
        }

        if (bindingModule != null && !hudEditorMode) {
            bindingModule = null;
            return true;
        }

        if (hudEditorMode) {
            int hudAct = ClickGuiWindowController.clickHudEditorBar(screenMx, screenMy, this.width);
            if (hudAct == 1) {
                playClick();
                showToast("HUD layout reset to defaults");
                return true;
            }
            if (hudAct == 2) {
                playClick();
                hudEditorMode = false;
                hudEditorModeGlobal = false;
                HudManager.getInstance().closeEditorOverlay();
                return true;
            }
            return super.mouseClicked(click, doubled);
        }

        if (searchModal.isOpen()) {
            return searchModal.mouseClicked(screenMx, screenMy, this.width, this.height, this);
        }
        if (activePage == NavPage.AUTOBUY && autoBuyPage.hasOpenModal()) {
            return autoBuyPage.mouseClickedOverlay(screenMx, screenMy, button, this.width, this.height, this);
        }

        double mx = toLocalMouseX(screenMx);
        double my = toLocalMouseY(screenMy);

        if (activePage == NavPage.THEMES && themesPage.hasOpenOverlay()) {
            return themesPage.mouseClickedOverlay(mx, my, button, this);
        }

        float winW = windowController.getLastWinW();
        float winH = windowController.getLastWinH();
        float winX = windowController.getLastWinX();
        float winY = windowController.getLastWinY();

        if (!ClickGuiTooltipRenderer.isInside(mx, my, winX, winY, winW, winH)) {
            bindingModule = null;
            unfocusAllInputs();
            return super.mouseClicked(click, doubled);
        }

        if (windowController.tryStartResize(mx, my, button)) {
            return true;
        }

        float effSideW = sidebar.getEffectiveWidth(winW);
        float rightX = winX + effSideW + 1.0f;
        float rightW = Math.max(80.0f, winW - effSideW - 1.0f);

        if (ClickGuiTooltipRenderer.isInside(mx, my, rightX, winY, rightW, ClickGuiTopBar.TOPBAR_H)) {
            if (topBar.handleClick(mx, my, button, rightX, winY, rightW)) {
                return true;
            }
        }

        if (mx < rightX) {
            unfocusAllInputs();
            if (sidebar.handleClick(my, winY, rightX - winX - 1.0f, winH)) {
                playClick();
                return true;
            }
            return true;
        }

        float contentY = getContentY(winY);
        float contentH = getContentH(winH);
        if (my > contentY + contentH) {
            // Clicked on KeyHintBar area: consume safely without clicking cards behind
            return true;
        }

        if (activePage == NavPage.THEMES) return themesPage.mouseClicked(mx, my, button, rightX, contentY, rightW, contentH, this);
        if (activePage == NavPage.EVENTS) return eventsPage.mouseClicked(mx, my, button, rightX, contentY, rightW, contentH, this);
        if (activePage == NavPage.AUTOBUY) return autoBuyPage.mouseClicked(mx, my, button, this);
        if (activePage == NavPage.NEURO) return neuroPage.mouseClicked(mx, my, button, rightX, contentY, rightW, contentH, this);
        if (activePage == NavPage.CONFIGS) return pages.clickConfigs(mx, my, rightX, contentY, rightW, contentH, this);
        if (activePage == NavPage.FRIENDS) return pages.clickFriends(mx, my, rightX, contentY, rightW, contentH, this);
        if (activePage == NavPage.SCRIPTS) return scriptsPage.mouseClicked(mx, my, button, rightX, contentY, rightW, contentH, this);

        if (moduleGrid.handleClick(mx, my, button, rightX, contentY, rightW, contentH, activePage, selectedCategory, this)) {
            return true;
        }
        unfocusModuleTexts();
        return true;
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent click, double offsetX, double offsetY) {
        if (closing) {
            return true;
        }
        if (hudEditorMode) {
            return super.mouseDragged(click, offsetX, offsetY);
        }
        double mx = toLocalMouseX(click.x());
        double my = toLocalMouseY(click.y());

        if (windowController.handleMouseDragged(mx, my, this.width, this.height)) {
            return true;
        }
        if (activePage == NavPage.THEMES && themesPage.mouseDragged(mx, my)) return true;
        if (activePage == NavPage.NEURO && neuroPage.mouseDragged(mx, my)) return true;
        if (moduleGrid.handleScrollbarDrag(my,
                getContentY(windowController.getLastWinY()),
                getContentH(windowController.getLastWinH()))) {
            return true;
        }
        if (draggingSlider != null) {
            SystemModuleCard.updateSliderValue(draggingSlider, mx, draggingSliderX, draggingSliderW);
            return true;
        }
        if (draggingColor != null && colorDragMode != 0) {
            SystemModuleCard.updateColorDrag(draggingColor, colorDragMode, mx, my,
                    colorBoxX, colorBoxY, colorBoxW, colorBoxH);
            return true;
        }
        return super.mouseDragged(click, offsetX, offsetY);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent click) {
        windowController.handleMouseReleased();
        themesPage.mouseReleased();
        neuroPage.mouseReleased();
        moduleGrid.stopScrollbarDrag();
        draggingSlider = null;
        draggingColor = null;
        colorDragMode = 0;
        return super.mouseReleased(click);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
        if (closing) return true;
        if (hudEditorMode) return true;
        if (searchModal.isOpen()) return searchModal.mouseScrolled(verticalAmount);
        if (activePage == NavPage.AUTOBUY && autoBuyPage.hasOpenModal()) {
            return autoBuyPage.mouseScrolledOverlay(verticalAmount);
        }
        double mx = toLocalMouseX(mouseX);
        double my = toLocalMouseY(mouseY);
        float winW = windowController.getLastWinW();
        float winX = windowController.getLastWinX();
        float winY = windowController.getLastWinY();
        float winH = windowController.getLastWinH();
        float effSideW = sidebar.getEffectiveWidth(winW);
        if (ClickGuiTooltipRenderer.isInside(mx, my, winX, winY, effSideW, winH)) {
            sidebar.scroll(verticalAmount);
            return true;
        }
        if (activePage == NavPage.THEMES) return themesPage.mouseScrolled(mx, my, verticalAmount);
        if (activePage == NavPage.EVENTS) return eventsPage.mouseScrolled(verticalAmount);
        if (activePage == NavPage.AUTOBUY) return autoBuyPage.mouseScrolled(verticalAmount);
        if (activePage == NavPage.NEURO) return neuroPage.mouseScrolled(verticalAmount);
        if (activePage == NavPage.CONFIGS || activePage == NavPage.FRIENDS) {
            float rightX = winX + effSideW + 1.0f;
            float rightW = Math.max(80.0f, winW - effSideW - 1.0f);
            return pages.scrollActive(activePage == NavPage.CONFIGS, mx, my, rightX, rightW, verticalAmount);
        }
        if (activePage == NavPage.SCRIPTS) return scriptsPage.mouseScrolled(verticalAmount);
        if (isModulePage()) {
            moduleGrid.scroll(verticalAmount);
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, horizontalAmount, verticalAmount);
    }

    @Override
    public boolean keyPressed(KeyEvent input) {
        if (closing) return true;
        int key = input.key();

        if (hudEditorMode && key == InputConstants.KEY_ESCAPE) {
            if (HudManager.getInstance().closeEditorOverlayIfOpen()) {
                return true;
            }
            hudEditorMode = false;
            hudEditorModeGlobal = false;
            return true;
        }

        if (activeBindingSetting != null) {
            if (key == InputConstants.KEY_ESCAPE || key == InputConstants.KEY_DELETE || key == InputConstants.KEY_BACKSPACE) {
                activeBindingSetting.setValue(BindSetting.UNBOUND);
            } else {
                activeBindingSetting.setValue(key);
            }
            activeBindingSetting = null;
            return true;
        }

        if (bindingModule != null) {
            if (key == InputConstants.KEY_ESCAPE || key == InputConstants.KEY_DELETE || key == InputConstants.KEY_BACKSPACE) {
                bindingModule.setKeyBind(0);
            } else {
                bindingModule.setKeyBind(key);
            }
            bindingModule = null;
            return true;
        }

        if (searchModal.isOpen()) return searchModal.keyPressed(key, this);
        if (activePage == NavPage.AUTOBUY && autoBuyPage.hasOpenModal()) {
            return autoBuyPage.keyPressed(input, this);
        }
        if (activePage == NavPage.THEMES && themesPage.keyPressed(input, this)) return true;
        if (activePage == NavPage.EVENTS && eventsPage.keyPressed(key)) return true;
        if (activePage == NavPage.AUTOBUY && autoBuyPage.keyPressed(input, this)) return true;
        if (activePage == NavPage.NEURO && neuroPage.keyPressed(key, this)) return true;
        if (activePage == NavPage.SCRIPTS && scriptsPage.keyPressed(input, this)) return true;

        if (isFocusedTextVisible()) {
            boolean ctrlDown = input.hasControlDownWithQuirk();
            String val = focusedTextSetting.getText();
            if (key == InputConstants.KEY_BACKSPACE && !val.isEmpty()) {
                focusedTextSetting.setText(ctrlDown ? "" : val.substring(0, val.length() - 1));
            } else if (key == InputConstants.KEY_V && ctrlDown && minecraft != null && minecraft.keyboardHandler != null) {
                String clip = minecraft.keyboardHandler.getClipboard();
                if (clip != null) {
                    focusedTextSetting.setText(val + clip.replaceAll("\\p{Cntrl}", ""));
                }
            } else if (key == InputConstants.KEY_ESCAPE || key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER) {
                unfocusModuleTexts();
            }
            return true;
        }

        if (key == InputConstants.KEY_F && input.hasControlDownWithQuirk()) {
            searchModal.open();
            return true;
        }
        if (pages.keyPressed(input, activePage == NavPage.CONFIGS, this)) return true;
        if (key == InputConstants.KEY_ESCAPE || key == InputConstants.KEY_RSHIFT) {
            onClose();
            return true;
        }
        return super.keyPressed(input);
    }

    @Override
    public boolean charTyped(CharacterEvent input) {
        if (closing) return true;
        if (!input.isAllowedChatCharacter()) return super.charTyped(input);
        String ch = input.codepointAsString();
        if (searchModal.isOpen()) return searchModal.charTyped(ch);
        if (activePage == NavPage.THEMES && themesPage.charTyped(ch)) return true;
        if (activePage == NavPage.EVENTS && eventsPage.charTyped(ch)) return true;
        if (activePage == NavPage.AUTOBUY && autoBuyPage.charTyped(ch)) return true;
        if (activePage == NavPage.NEURO && neuroPage.charTyped(ch)) return true;
        if (activePage == NavPage.SCRIPTS && scriptsPage.charTyped(ch)) return true;
        if (isFocusedTextVisible()) {
            if (ch != null && !ch.isEmpty()) {
                char chr = ch.charAt(0);
                if (!Character.isISOControl(chr)) {
                    focusedTextSetting.setText(focusedTextSetting.getText() + chr);
                }
            }
            return true;
        }
        if ((activePage == NavPage.CONFIGS || activePage == NavPage.FRIENDS)
                && pages.charTyped(ch, activePage == NavPage.CONFIGS)) {
            return true;
        }
        return super.charTyped(input);
    }

    @Override
    public void onClose() {
        this.bindingModule = null;
        this.activeBindingSetting = null;
        this.hudEditorMode = false;
        hudEditorModeGlobal = false;
        windowController.setHudEditorOnly(false);
        HudManager.getInstance().closeEditorOverlay();
        try {
            ConfigManager.getInstance().saveActiveConfigQuietly();
        } catch (Throwable ignored) {
        }
        closing = true;
    }

    @Override
    public void removed() {
        this.bindingModule = null;
        this.activeBindingSetting = null;
        this.hudEditorMode = false;
        hudEditorModeGlobal = false;
        windowController.setHudEditorOnly(false);
        HudManager.getInstance().closeEditorOverlay();
        unfocusAllInputs();
        lastTextInputActive = false;
        ClickGuiTooltipRenderer.resetAnimations();
        if (minecraft != null) {
            minecraft.textInputManager().stopTextInput(this);
        }
        super.removed();
    }

    private boolean isTextInputActive() {
        return searchModal.isOpen()
                || themesPage.isTyping()
                || eventsPage.isTyping()
                || autoBuyPage.isTyping()
                || neuroPage.isTyping()
                || scriptsPage.isTyping()
                || isFocusedTextVisible()
                || pages.hasFocusedInput();
    }

    private void syncTextInputFocus() {
        if (minecraft == null) return;
        boolean active = !closing && !hudEditorMode && isTextInputActive();
        if (active == lastTextInputActive) {
            return;
        }
        lastTextInputActive = active;
        if (active) {
            minecraft.textInputManager().startTextInput(this);
        } else {
            minecraft.textInputManager().stopTextInput(this);
        }
    }

    private void unfocusAllInputs() {
        pages.unfocusAll();
        themesPage.unfocus();
        eventsPage.unfocus();
        autoBuyPage.unfocus();
        neuroPage.unfocus();
        scriptsPage.unfocus();
        unfocusModuleTexts();
    }

    private void unfocusModuleTexts() {
        this.focusedTextModule = null;
        this.focusedTextSetting = null;
    }

    private boolean isFocusedTextVisible() {
        if (focusedTextSetting == null || focusedTextModule == null) {
            return false;
        }
        if (!isModulePage() || !focusedTextModule.isSettingShownInCard(focusedTextSetting)
                || !moduleGrid.getDisplayedModules(activePage, selectedCategory).contains(focusedTextModule)) {
            unfocusModuleTexts();
            return false;
        }
        return true;
    }

    public boolean isTextSettingFocused(TextSetting ts) {
        return ts != null && ts == focusedTextSetting && isModulePage();
    }

    public void setFocusedTextSetting(Module owner, TextSetting ts) {
        this.focusedTextModule = ts != null ? owner : null;
        this.focusedTextSetting = ts;
    }

    public void showToast(String msg) {
        topBar.showToast(msg);
    }

    public boolean isBinding(Module m) {
        return m == bindingModule;
    }

    public boolean isTypingOrBinding() {
        return isFocusedTextVisible()
                || bindingModule != null
                || activeBindingSetting != null
                || searchModal.isOpen()
                || themesPage.isTyping()
                || eventsPage.isTyping()
                || autoBuyPage.isTyping()
                || neuroPage.isTyping()
                || scriptsPage.isTyping()
                || pages.hasFocusedInput();
    }

    public void setBindingModule(Module m) {
        this.bindingModule = m;
    }

    public boolean isBindingSettingActive(BindSetting bs) {
        return bs != null && bs == activeBindingSetting;
    }

    public void setBindingSettingActive(BindSetting bs) {
        this.activeBindingSetting = bs;
    }

    public void startSliderDrag(NumberSetting ns, float sx, float sw) {
        this.draggingSlider = ns;
        this.draggingSliderX = sx;
        this.draggingSliderW = sw;
    }

    public void startColorDrag(ColorSetting cs, int mode, float x, float y, float w, float h) {
        this.draggingColor = cs;
        this.colorDragMode = mode;
        this.colorBoxX = x;
        this.colorBoxY = y;
        this.colorBoxW = w;
        this.colorBoxH = h;
    }

    public void toggleFavorite(Module m) {
        moduleGrid.toggleFavorite(m);
    }

    public void jumpToSearchResult(SystemSearchModal.SearchResult res) {
        unfocusAllInputs();
        if (res.category() != null) {
            activePage = NavPage.CATEGORY;
            selectedCategory = res.category();
        }
        moduleGrid.jumpTo(res);
    }

    private boolean isModulePage() {
        return activePage == NavPage.ALL_MODULES || activePage == NavPage.FAVORITES || activePage == NavPage.CATEGORY;
    }

    private String getCurrentPageTitle() {
        return switch (activePage) {
            case ALL_MODULES -> "All Modules";
            case FAVORITES -> "Favorites";
            case CATEGORY -> selectedCategory.getDisplayName();
            case THEMES -> "Themes";
            case EVENTS -> "Server Events";
            case AUTOBUY -> "AutoBuy";
            case NEURO -> "Neuro GRU";
            case CONFIGS -> "Configs";
            case FRIENDS -> "Friends";
            case SCRIPTS -> "Scripts";
        };
    }

    void playClick() {
        if (minecraft != null && minecraft.getSoundManager() != null) {
            minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
        }
    }
}
