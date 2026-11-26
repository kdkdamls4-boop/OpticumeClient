package dev.opticumeclient.client.gui;

import dev.opticumeclient.client.modules.Category;
import dev.opticumeclient.client.render.ColorUtils;
import dev.opticumeclient.client.render.Render2DHelper;
import dev.opticumeclient.client.render.TextureAssets;
import dev.opticumeclient.client.render.ThemeManager;
import dev.opticumeclient.client.ui.menu.MenuConfigStore;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.core.UUIDUtil;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import org.joml.Matrix3x2fStack;

import java.util.ArrayList;
import java.util.List;

/**
 * Left navigation sidebar &amp; collapsible macOS Dock icon bar for {@link ClickGuiScreen}.
 */
final class ClickGuiSidebar {
    static final float SIDEBAR_EXPANDED_W = 136.0f;
    static final float SIDEBAR_COLLAPSED_W = 42.0f;

    record SideEntry(String label, Identifier icon, ClickGuiScreen.NavPage page, Category category,
                     boolean hudEditor, boolean searchBtn, boolean dividerAfter) {
    }

    interface Host {
        boolean isEntryActive(SideEntry entry);
        void onEntrySelected(SideEntry entry);
        boolean isSearchOpen();
        String getPlayerName();
        String getActiveConfigName();
    }

    private static boolean sidebarCollapsed = false;

    private final Host host;
    private final List<SideEntry> sideEntries = new ArrayList<>();
    private final float[] dockScaleAnims;

    private float sidebarWidth = SIDEBAR_EXPANDED_W;
    private float sidebarScroll = 0.0f;
    private float sidebarTargetScroll = 0.0f;
    private float sidebarMaxScroll = 0.0f;
    private String dockTooltipLabel = null;
    private float dockTooltipY = 0.0f;

    ClickGuiSidebar(Host host) {
        this.host = host;
        this.sidebarWidth = sidebarCollapsed ? SIDEBAR_COLLAPSED_W : SIDEBAR_EXPANDED_W;

        sideEntries.add(new SideEntry("All Modules", TextureAssets.ICON_ALL, ClickGuiScreen.NavPage.ALL_MODULES, null, false, false, false));
        sideEntries.add(new SideEntry("Favorites", TextureAssets.ICON_FAVORITES, ClickGuiScreen.NavPage.FAVORITES, null, false, false, true));

        List<Category> cats = new ArrayList<>();
        for (Category c : Category.values()) {
            if (c != Category.FRIENDS) cats.add(c);
        }
        for (int i = 0; i < cats.size(); i++) {
            Category cat = cats.get(i);
            sideEntries.add(new SideEntry(cat.getDisplayName(), getCategoryIcon(cat), ClickGuiScreen.NavPage.CATEGORY, cat,
                    false, false, i == cats.size() - 1));
        }

        sideEntries.add(new SideEntry("Themes", TextureAssets.DESIRE_GUI_PALETTE, ClickGuiScreen.NavPage.THEMES, null, false, false, false));
        sideEntries.add(new SideEntry("Events", TextureAssets.DESIRE_GUI_EVENTS, ClickGuiScreen.NavPage.EVENTS, null, false, false, false));
        sideEntries.add(new SideEntry("AutoBuy", TextureAssets.DESIRE_GUI_AUTOBUY, ClickGuiScreen.NavPage.AUTOBUY, null, false, false, false));
        sideEntries.add(new SideEntry("Neuro GRU", TextureAssets.DESIRE_HUD_BOLT, ClickGuiScreen.NavPage.NEURO, null, false, false, true));
        sideEntries.add(new SideEntry("Configs", TextureAssets.ICON_CONFIGS, ClickGuiScreen.NavPage.CONFIGS, null, false, false, false));
        sideEntries.add(new SideEntry("Friends", TextureAssets.ICON_FRIENDS, ClickGuiScreen.NavPage.FRIENDS, null, false, false, false));
        sideEntries.add(new SideEntry("Scripts", TextureAssets.DESIRE_GUI_PENCIL, ClickGuiScreen.NavPage.SCRIPTS, null, false, false, false));
        sideEntries.add(new SideEntry("HUD Editor", TextureAssets.ICON_HUD_EDITOR, null, null, true, false, true));
        sideEntries.add(new SideEntry("Search (Ctrl+F)", TextureAssets.ICON_SEARCH, null, null, false, true, false));

        dockScaleAnims = new float[sideEntries.size()];
        for (int i = 0; i < dockScaleAnims.length; i++) dockScaleAnims[i] = 1.0f;
    }

    static void setCollapsed(boolean collapsed) {
        sidebarCollapsed = collapsed;
    }

    static boolean isCollapsed() {
        return sidebarCollapsed;
    }

    void syncWidthAfterLoad() {
        this.sidebarWidth = sidebarCollapsed ? SIDEBAR_COLLAPSED_W : SIDEBAR_EXPANDED_W;
    }

    void toggleCollapsed() {
        sidebarCollapsed = !sidebarCollapsed;
        sidebarScroll = 0.0f;
        sidebarTargetScroll = 0.0f;
        MenuConfigStore.save(obj -> obj.addProperty("clickGuiSidebarCollapsed", sidebarCollapsed));
    }

    void updateAnimations(float dt) {
        float targetSideW = sidebarCollapsed ? SIDEBAR_COLLAPSED_W : SIDEBAR_EXPANDED_W;
        sidebarWidth += (targetSideW - sidebarWidth) * (1.0f - (float) Math.exp(-15.0f * dt));
        sidebarScroll += (sidebarTargetScroll - sidebarScroll) * (1.0f - (float) Math.exp(-16.0f * dt));
    }

    float getEffectiveWidth(float winW) {
        return Math.min(sidebarWidth, Math.max(SIDEBAR_COLLAPSED_W, winW * 0.36f));
    }

    float getSidebarWidth() {
        return sidebarWidth;
    }

    void clearDockTooltip() {
        dockTooltipLabel = null;
    }

    String getDockTooltipLabel() {
        return dockTooltipLabel;
    }

    float getDockTooltipY() {
        return dockTooltipY;
    }

    void render(GuiGraphicsExtractor context, float dt, float sx, float sy, float sw, float sh,
                int mouseX, int mouseY, float alpha) {
        float expandRatio = Mth.clamp((sw - SIDEBAR_COLLAPSED_W) / (SIDEBAR_EXPANDED_W - SIDEBAR_COLLAPSED_W), 0.0f, 1.0f);
        int accent = ThemeManager.getInstance().getAccentColor(0);

        context.enableScissor(Math.round(sx), Math.round(sy), Math.round(sx + sw), Math.round(sy + sh));
        try {
            float centeredLogoX = sx + (sw - 18.0f) * 0.5f;
            float expandedLogoX = sx + 10.0f;
            float logoX = Mth.lerp(expandRatio, centeredLogoX, expandedLogoX);
            Render2DHelper.drawTextureFloat(context, TextureAssets.MINI_LOGO, logoX, sy + 8.5f, 18.0f, 18.0f,
                    ColorUtils.withAlphaFactor(0xFFFFFFFF, alpha));
            if (expandRatio > 0.08f) {
                float titleAlpha = alpha * Mth.clamp((expandRatio - 0.12f) / 0.88f, 0.0f, 1.0f);
                Render2DHelper.drawScaledText(context, "Opticume", sx + 34.0f, sy + 10.0f,
                        SystemTheme.fade(SystemTheme.foreground(), titleAlpha), 0.94f, false);
                Render2DHelper.drawScaledText(context, "26.3", sx + 34.0f, sy + 21.0f,
                        SystemTheme.fade(SystemTheme.mutedFg(), titleAlpha), 0.66f, false);
            }

            float footH = 25.0f;
            float footReserve = (footH + 7.0f) * expandRatio;
            float navX = sx + 5.0f;
            float navW = Math.max(20.0f, sw - 10.0f);
            float navY = sy + ClickGuiTopBar.TOPBAR_H + 2.0f;
            float navBot = sy + sh - 7.0f - footReserve;
            float navH = Math.max(40.0f, navBot - navY);
            float navRadius = Mth.lerp(expandRatio, 11.5f, 9.0f);

            Render2DHelper.drawGlow(context, navX, navY + 2.0f, navW, navH, 6.0f,
                    SystemTheme.fade(0xFF000000, alpha * 0.32f));
            Render2DHelper.drawRoundedRectFloat(context, navX, navY, navW, navH, navRadius,
                    SystemTheme.fade(SystemTheme.bg(), alpha * Mth.lerp(expandRatio, 0.92f, 0.86f)));
            Render2DHelper.drawRoundedOutlineFloat(context, navX, navY, navW, navH, navRadius, 0.9f,
                    SystemTheme.fade(SystemTheme.border(), alpha * 0.92f));

            float dockAlpha = alpha * Mth.clamp(1.0f - expandRatio * 1.8f, 0.0f, 1.0f);
            float listAlpha = alpha * Mth.clamp((expandRatio - 0.22f) / 0.78f, 0.0f, 1.0f);

            if (dockAlpha > 0.02f) {
                renderVerticalDockIcons(context, dt, navX, navY, navW, navH, mouseX, mouseY, accent, dockAlpha);
            }
            if (listAlpha > 0.02f) {
                renderExpandedNavItems(context, navX, navY, navW, navH, expandRatio, mouseX, mouseY, accent, listAlpha);
            }

            if (listAlpha > 0.02f && footReserve > 10.0f) {
                float footY = navBot + 5.0f;
                String uname = host.getPlayerName();
                int chipBg = SystemTheme.fade(SystemTheme.bg(), listAlpha * 0.92f);
                int chipBorder = SystemTheme.fade(SystemTheme.border(), listAlpha);
                Render2DHelper.drawRoundedRectFloat(context, navX, footY, navW, footH, 7.0f, chipBg);
                Render2DHelper.drawRoundedOutlineFloat(context, navX, footY, navW, footH, 7.0f, 0.9f, chipBorder);
                Render2DHelper.drawRoundedPlayerHeadByUuid(context, UUIDUtil.createOfflinePlayerUUID(uname),
                        Math.round(navX + 4.5f), Math.round(footY + 4.5f), 16, 4.0f,
                        chipBg, SystemTheme.fade(SystemTheme.border(), listAlpha * 0.85f), listAlpha);
                Render2DHelper.drawScaledText(context, Render2DHelper.trimToWidth(uname, 0.78f, Math.max(8.0f, navW - 30.0f)),
                        navX + 24.5f, footY + 5.0f, SystemTheme.fade(SystemTheme.foreground(), listAlpha), 0.78f, false);
                Render2DHelper.drawScaledText(context, host.getActiveConfigName(),
                        navX + 24.5f, footY + 14.5f, SystemTheme.fade(SystemTheme.mutedFg(), listAlpha), 0.64f, false);
            }
        } finally {
            context.disableScissor();
        }
    }

    private void renderExpandedNavItems(GuiGraphicsExtractor context,
                                        float navX, float navY, float navW, float navH, float expandRatio,
                                        int mouseX, int mouseY, int accent, float alpha) {
        float listTop = navY + 5.0f;
        float listBot = navY + navH - 5.0f;
        float listH = Math.max(30.0f, listBot - listTop);

        float contentH = computeExpandedSidebarHeight();
        sidebarMaxScroll = Math.max(0.0f, contentH - listH);
        sidebarTargetScroll = Mth.clamp(sidebarTargetScroll, 0.0f, sidebarMaxScroll);
        sidebarScroll = Mth.clamp(sidebarScroll, 0.0f, sidebarMaxScroll);

        context.enableScissor(Math.round(navX + 1.0f), Math.round(listTop), Math.round(navX + navW - 1.0f), Math.round(listBot));
        try {
            float curY = listTop - sidebarScroll;
            float itemH = 18.0f;
            float step = 19.5f;
            float ix = navX + 4.0f;
            float iw = Math.max(12.0f, navW - 8.0f);
            float slideX = (1.0f - expandRatio) * -8.0f;

            for (int i = 0; i < sideEntries.size(); i++) {
                SideEntry entry = sideEntries.get(i);
                boolean active = host.isEntryActive(entry);
                boolean hov = !host.isSearchOpen() && expandRatio > 0.75f
                        && ClickGuiTooltipRenderer.isInside(mouseX, mouseY, ix, curY, iw, itemH)
                        && mouseY >= listTop && mouseY <= listBot;

                if (active || hov) {
                    int fill = active ? ColorUtils.withAlpha(accent, 34) : ColorUtils.withAlphaFactor(SystemTheme.elevated(), 0.55f);
                    Render2DHelper.drawRoundedRectFloat(context, ix, curY, iw, itemH, 5.0f, ColorUtils.withAlphaFactor(fill, alpha));
                    if (active) {
                        Render2DHelper.drawRoundedOutlineFloat(context, ix, curY, iw, itemH, 5.0f, 0.9f,
                                ColorUtils.withAlphaFactor(accent, alpha * 0.72f));
                    }
                }
                int col = active ? accent : (hov ? SystemTheme.foreground() : SystemTheme.mutedFg());
                Render2DHelper.drawTextureFloat(context, entry.icon(), ix + 5.5f + slideX, curY + 4.0f, 10.0f, 10.0f,
                        ColorUtils.withAlphaFactor(col, alpha));
                Render2DHelper.drawScaledText(context, entry.label(), ix + 20.0f + slideX, curY + 5.5f,
                        ColorUtils.withAlphaFactor(col, alpha), 0.78f, false);

                curY += step;
                if (entry.dividerAfter()) {
                    curY += 2.0f;
                    Render2DHelper.drawRect(context, navX + 6.0f, curY, navW - 12.0f, 1.0f,
                            SystemTheme.fade(SystemTheme.border(), alpha * 0.65f));
                    curY += 4.5f;
                }
            }
        } finally {
            context.disableScissor();
        }
    }

    private void renderVerticalDockIcons(GuiGraphicsExtractor context, float dt, float dockX, float dockY, float dockW, float dockH,
                                         int mouseX, int mouseY, int accent, float alpha) {
        float innerTop = dockY + 5.0f;
        float innerBot = dockY + dockH - 5.0f;
        float availH = Math.max(20.0f, innerBot - innerTop);
        float contentH = computeDockContentHeight();
        sidebarMaxScroll = Math.max(0.0f, contentH - availH);
        sidebarTargetScroll = Mth.clamp(sidebarTargetScroll, 0.0f, sidebarMaxScroll);
        sidebarScroll = Mth.clamp(sidebarScroll, 0.0f, sidebarMaxScroll);

        context.enableScissor(Math.round(dockX + 1.0f), Math.round(innerTop), Math.round(dockX + dockW - 1.0f), Math.round(innerBot));
        try {
            boolean inDock = !host.isSearchOpen() && sidebarWidth < 68.0f
                    && ClickGuiTooltipRenderer.isInside(mouseX, mouseY, dockX - 2.0f, innerTop, dockW + 4.0f, availH);
            float curY = innerTop - sidebarScroll;
            float slotStep = computeDockStep(availH);
            float rate = 1.0f - (float) Math.exp(-18.0f * dt);

            Matrix3x2fStack pose = context.pose();
            for (int i = 0; i < sideEntries.size(); i++) {
                SideEntry entry = sideEntries.get(i);
                boolean active = host.isEntryActive(entry);
                float cy = curY + slotStep * 0.5f;

                float targetZoom = 1.0f;
                boolean directHover = inDock && Math.abs(mouseY - cy) <= slotStep * 0.52f;
                if (inDock) {
                    float normDist = Math.abs(mouseY - cy) / 24.0f;
                    targetZoom = 1.0f + 0.34f * (float) Math.exp(-normDist * normDist * 2.2f);
                }
                dockScaleAnims[i] += (targetZoom - dockScaleAnims[i]) * rate;

                if (directHover) {
                    dockTooltipLabel = entry.label();
                    dockTooltipY = cy;
                }

                float zoom = dockScaleAnims[i];
                float boost = Math.max(0.0f, (zoom - 1.0f) / 0.34f);

                if (active || boost > 0.15f) {
                    float pillS = Math.min(dockW - 5.0f, 16.5f * zoom);
                    int fill = active ? ColorUtils.withAlpha(accent, 48)
                            : ColorUtils.withAlphaFactor(SystemTheme.elevated(), 0.55f * boost);
                    Render2DHelper.drawRoundedRectFloat(context, dockX + (dockW - pillS) * 0.5f, cy - pillS * 0.5f,
                            pillS, pillS, 5.0f, ColorUtils.withAlphaFactor(fill, alpha));
                }
                if (active) {
                    Render2DHelper.drawRoundedRectFloat(context, dockX + 1.5f, cy - 3.5f, 2.0f, 7.0f, 1.0f,
                            ColorUtils.withAlphaFactor(accent, alpha));
                }

                float iconSize = 10.5f;
                float cx = dockX + dockW * 0.5f + boost * 1.4f;
                int iconCol = active ? accent : ColorUtils.interpolateColor(SystemTheme.mutedFg(), 0xFFFFFFFF, boost);
                pose.pushMatrix();
                pose.translate(cx, cy);
                pose.scale(zoom, zoom);
                Render2DHelper.drawTextureFloat(context, entry.icon(), -iconSize * 0.5f, -iconSize * 0.5f,
                        iconSize, iconSize, ColorUtils.withAlphaFactor(iconCol, alpha));
                pose.popMatrix();

                curY += slotStep;
                if (entry.dividerAfter()) {
                    curY += 3.5f;
                    Render2DHelper.drawRect(context, dockX + 6.0f, curY - 2.0f, dockW - 12.0f, 1.0f,
                            SystemTheme.fade(SystemTheme.border(), alpha * 0.55f));
                }
            }
        } finally {
            context.disableScissor();
        }
    }

    boolean handleClick(double my, float sy, float sw, float sh) {
        boolean dockMode = (sw < 68.0f);
        float curY;
        float step;
        float listTop;
        float listBot;

        if (dockMode) {
            float dockY = sy + ClickGuiTopBar.TOPBAR_H + 2.0f;
            float dockH = Math.max(40.0f, sh - ClickGuiTopBar.TOPBAR_H - 9.0f);
            listTop = dockY + 5.0f;
            listBot = dockY + dockH - 5.0f;
            step = computeDockStep(listBot - listTop);
            curY = listTop - sidebarScroll;
        } else {
            float navY = sy + ClickGuiTopBar.TOPBAR_H + 2.0f;
            float navBot = sy + sh - 7.0f - (25.0f + 7.0f);
            listTop = navY + 5.0f;
            listBot = navBot - 5.0f;
            step = 19.5f;
            curY = listTop - sidebarScroll;
        }

        if (my < listTop || my > listBot) return false;

        for (SideEntry entry : sideEntries) {
            float itemH = dockMode ? step : 18.0f;
            if (my >= curY && my <= curY + itemH) {
                host.onEntrySelected(entry);
                return true;
            }
            curY += step;
            if (entry.dividerAfter()) {
                curY += dockMode ? 3.5f : 6.5f;
            }
        }
        return false;
    }

    void scroll(double verticalAmount) {
        sidebarTargetScroll = Mth.clamp(sidebarTargetScroll - (float) (verticalAmount * 20.0f), 0.0f, sidebarMaxScroll);
    }

    private float computeExpandedSidebarHeight() {
        float h = 0.0f;
        for (SideEntry e : sideEntries) {
            h += 19.5f;
            if (e.dividerAfter()) h += 6.5f;
        }
        return h;
    }

    private float computeDockStep(float availH) {
        int dividers = 0;
        for (SideEntry e : sideEntries) {
            if (e.dividerAfter()) dividers++;
        }
        float rawStep = (availH - dividers * 3.5f) / Math.max(1, sideEntries.size());
        return Mth.clamp(rawStep, 16.5f, 22.0f);
    }

    private float computeDockContentHeight() {
        int dividers = 0;
        for (SideEntry e : sideEntries) {
            if (e.dividerAfter()) dividers++;
        }
        return sideEntries.size() * 17.5f + dividers * 3.5f;
    }

    private static Identifier getCategoryIcon(Category cat) {
        return switch (cat) {
            case COMBAT -> TextureAssets.ICON_COMBAT;
            case VISUALS -> TextureAssets.ICON_VISUALS;
            case OPTIMIZATION -> TextureAssets.ICON_OPTIMIZATION;
            case HUD -> TextureAssets.ICON_HUD;
            case MOVEMENT -> TextureAssets.ICON_MOVEMENT;
            case OTHER -> TextureAssets.DESIRE_HUD_LAYERS;
            case FRIENDS -> TextureAssets.ICON_FRIENDS;
        };
    }
}
