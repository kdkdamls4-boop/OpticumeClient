package dev.opticumeclient.client.gui;

import dev.opticumeclient.client.config.ConfigDirtyTracker;
import dev.opticumeclient.client.modules.Category;
import dev.opticumeclient.client.render.ColorUtils;
import dev.opticumeclient.client.render.Render2DHelper;
import dev.opticumeclient.client.render.TextureAssets;
import dev.opticumeclient.client.render.Theme;
import dev.opticumeclient.client.render.ThemeManager;
import dev.opticumeclient.client.render.ThemeShimmerScope;
import dev.opticumeclient.client.render.UiSpring;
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
    private static final float EXPANDED_ITEM_H = 17.0f;
    private static final float EXPANDED_STEP = 18.5f;
    private static final float SECTION_HEADER_H = 13.0f;
    private static final float DOCK_DIVIDER_GAP = 3.5f;

    record SideEntry(String label, Identifier icon, ClickGuiScreen.NavPage page, Category category,
                     boolean hudEditor, String sectionHeader, boolean dockDividerBefore) {
    }

    interface Host {
        boolean isEntryActive(SideEntry entry);
        void onEntrySelected(SideEntry entry);
        boolean isSearchOpen();
        String getPlayerName();
        String getActiveConfigName();
        default boolean isActiveConfigDirty() {
            return ConfigDirtyTracker.getInstance().isDirty();
        }
    }

    private static boolean sidebarCollapsed = false;

    private final Host host;
    private final List<SideEntry> sideEntries = new ArrayList<>();
    private final float[] dockScaleAnims;
    private final float[] rowHoverAnims;
    private final UiSpring activeIndicatorY = new UiSpring(0.0f, 420.0f, 0.86f);
    private final UiSpring activeIndicatorH = new UiSpring(EXPANDED_ITEM_H, 420.0f, 0.86f);
    private final UiSpring dockIndicatorY = new UiSpring(0.0f, 420.0f, 0.86f);
    private boolean indicatorInitialized = false;
    private boolean dockIndicatorInitialized = false;

    private float sidebarWidth = SIDEBAR_EXPANDED_W;
    private float sidebarScroll = 0.0f;
    private float sidebarTargetScroll = 0.0f;
    private float sidebarMaxScroll = 0.0f;
    private String dockTooltipLabel = null;
    private float dockTooltipY = 0.0f;

    ClickGuiSidebar(Host host) {
        this.host = host;
        this.sidebarWidth = sidebarCollapsed ? SIDEBAR_COLLAPSED_W : SIDEBAR_EXPANDED_W;

        sideEntries.add(new SideEntry("All Modules", TextureAssets.ICON_ALL, ClickGuiScreen.NavPage.ALL_MODULES, null, false, null, false));
        sideEntries.add(new SideEntry("Favorites", TextureAssets.ICON_FAVORITES, ClickGuiScreen.NavPage.FAVORITES, null, false, null, false));

        List<Category> cats = new ArrayList<>();
        for (Category c : Category.values()) {
            if (c != Category.FRIENDS) cats.add(c);
        }
        for (int i = 0; i < cats.size(); i++) {
            Category cat = cats.get(i);
            sideEntries.add(new SideEntry(cat.getDisplayName(), getCategoryIcon(cat), ClickGuiScreen.NavPage.CATEGORY, cat,
                    false, i == 0 ? "CATEGORIES" : null, i == 0));
        }

        sideEntries.add(new SideEntry("Themes", TextureAssets.DESIRE_GUI_PALETTE, ClickGuiScreen.NavPage.THEMES, null, false, "TOOLS", true));
        sideEntries.add(new SideEntry("Events", TextureAssets.DESIRE_GUI_EVENTS, ClickGuiScreen.NavPage.EVENTS, null, false, null, false));
        sideEntries.add(new SideEntry("AutoBuy", TextureAssets.DESIRE_GUI_AUTOBUY, ClickGuiScreen.NavPage.AUTOBUY, null, false, null, false));
        sideEntries.add(new SideEntry("Neuro GRU", TextureAssets.DESIRE_HUD_BOLT, ClickGuiScreen.NavPage.NEURO, null, false, null, false));
        sideEntries.add(new SideEntry("Configs", TextureAssets.ICON_CONFIGS, ClickGuiScreen.NavPage.CONFIGS, null, false, "SYSTEM", true));
        sideEntries.add(new SideEntry("Friends", TextureAssets.ICON_FRIENDS, ClickGuiScreen.NavPage.FRIENDS, null, false, null, false));
        sideEntries.add(new SideEntry("Scripts", TextureAssets.DESIRE_GUI_PENCIL, ClickGuiScreen.NavPage.SCRIPTS, null, false, null, false));
        sideEntries.add(new SideEntry("HUD Editor", TextureAssets.ICON_HUD_EDITOR, null, null, true, null, false));

        dockScaleAnims = new float[sideEntries.size()];
        rowHoverAnims = new float[sideEntries.size()];
        for (int i = 0; i < dockScaleAnims.length; i++) {
            dockScaleAnims[i] = 1.0f;
            rowHoverAnims[i] = 0.0f;
        }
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
        boolean opticume = SystemTheme.isOpticumeStyle();
        int[] pair = new int[2];
        ThemeManager.getInstance().getGradientPair(ThemeShimmerScope.GUI_BORDERS, 0, 24, pair);
        int accent = ThemeManager.getInstance().getAccentColor(ThemeShimmerScope.GUI_ACCENTS, 0);
        int secondary = pair[1];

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

            if (opticume) {
                Render2DHelper.drawGlow(context, navX, navY + 2.0f, navW, navH, 6.0f,
                        SystemTheme.fade(0xFF000000, alpha * 0.22f));
            }
            Render2DHelper.drawRoundedRectFloat(context, navX, navY, navW, navH, navRadius,
                    SystemTheme.fade(SystemTheme.bg(), alpha * (opticume ? Mth.lerp(expandRatio, 0.84f, 0.72f) : Mth.lerp(expandRatio, 0.95f, 0.92f))));
            if (opticume) {
                int borderBase = SystemTheme.border();
                int cTL = SystemTheme.fade(ColorUtils.interpolateColor(borderBase, accent, 0.24f), alpha * 0.78f);
                int cBR = SystemTheme.fade(ColorUtils.interpolateColor(borderBase, secondary, 0.24f), alpha * 0.78f);
                Render2DHelper.drawGradientRoundedOutlineFloat(context, navX, navY, navW, navH, navRadius, 0.85f, cTL, cTL, cBR, cBR);
            } else {
                Render2DHelper.drawRoundedOutlineFloat(context, navX, navY, navW, navH, navRadius, 0.85f,
                        SystemTheme.fade(SystemTheme.border(), alpha * 0.78f));
            }

            float dockAlpha = alpha * Mth.clamp(1.0f - expandRatio * 1.8f, 0.0f, 1.0f);
            float listAlpha = alpha * Mth.clamp((expandRatio - 0.22f) / 0.78f, 0.0f, 1.0f);

            if (dockAlpha > 0.02f) {
                renderVerticalDockIcons(context, dt, navX, navY, navW, navH, mouseX, mouseY, accent, secondary, opticume, dockAlpha);
            }
            if (listAlpha > 0.02f) {
                renderExpandedNavItems(context, dt, navX, navY, navW, navH, expandRatio, mouseX, mouseY, accent, secondary, opticume, listAlpha);
            }

            if (listAlpha > 0.02f && footReserve > 10.0f) {
                float footY = navBot + 5.0f;
                String uname = host.getPlayerName();
                int chipBg = SystemTheme.fade(SystemTheme.bg(), listAlpha * (opticume ? 0.78f : 0.94f));
                int chipBorder = SystemTheme.fade(SystemTheme.border(), listAlpha);
                Render2DHelper.drawRoundedRectFloat(context, navX, footY, navW, footH, 7.0f, chipBg);
                Render2DHelper.drawRoundedOutlineFloat(context, navX, footY, navW, footH, 7.0f, 0.9f, chipBorder);
                Render2DHelper.drawRoundedPlayerHeadByUuid(context, UUIDUtil.createOfflinePlayerUUID(uname),
                        Math.round(navX + 4.5f), Math.round(footY + 4.5f), 16, 4.0f,
                        chipBg, SystemTheme.fade(SystemTheme.border(), listAlpha * 0.85f), listAlpha);
                Render2DHelper.drawScaledText(context, Render2DHelper.trimToWidth(uname, 0.78f, Math.max(8.0f, navW - 30.0f)),
                        navX + 24.5f, footY + 5.0f, SystemTheme.fade(SystemTheme.foreground(), listAlpha), 0.78f, false);
                boolean dirty = host.isActiveConfigDirty();
                String cfgName = host.getActiveConfigName() + (dirty ? " *" : "");
                Render2DHelper.drawScaledText(context, Render2DHelper.trimToWidth(cfgName, 0.64f, Math.max(8.0f, navW - 30.0f)),
                        navX + 24.5f, footY + 14.5f,
                        SystemTheme.fade(dirty ? SystemTheme.WARNING : SystemTheme.mutedFg(), listAlpha), 0.64f, false);
            }
        } finally {
            context.disableScissor();
        }
    }

    private void renderExpandedNavItems(GuiGraphicsExtractor context, float dt,
                                        float navX, float navY, float navW, float navH, float expandRatio,
                                        int mouseX, int mouseY, int accent, int secondary, boolean opticume, float alpha) {
        float listTop = navY + 5.0f;
        float listBot = navY + navH - 5.0f;
        float listH = Math.max(30.0f, listBot - listTop);

        float contentH = computeExpandedSidebarHeight();
        sidebarMaxScroll = Math.max(0.0f, contentH - listH);
        sidebarTargetScroll = Mth.clamp(sidebarTargetScroll, 0.0f, sidebarMaxScroll);
        sidebarScroll = Mth.clamp(sidebarScroll, 0.0f, sidebarMaxScroll);

        context.enableScissor(Math.round(navX + 1.0f), Math.round(listTop), Math.round(navX + navW - 1.0f), Math.round(listBot));
        try {
            float itemH = EXPANDED_ITEM_H;
            float step = EXPANDED_STEP;
            float ix = navX + 4.0f;
            float iw = Math.max(12.0f, navW - 8.0f);
            float slideX = (1.0f - expandRatio) * -8.0f;
            float hoverRate = 1.0f - (float) Math.exp(-14.0f * dt);

            boolean foundActive = false;
            float activeRelY = 0.0f;
            float relY = 0.0f;
            for (int i = 0; i < sideEntries.size(); i++) {
                SideEntry entry = sideEntries.get(i);
                if (entry.sectionHeader() != null) {
                    relY += SECTION_HEADER_H;
                }
                float curY = listTop + relY - sidebarScroll;
                boolean active = host.isEntryActive(entry);
                if (active && !foundActive) {
                    foundActive = true;
                    activeRelY = relY;
                }
                boolean hov = !host.isSearchOpen() && expandRatio > 0.75f
                        && ClickGuiTooltipRenderer.isInside(mouseX, mouseY, ix, curY, iw, itemH)
                        && mouseY >= listTop && mouseY <= listBot;
                rowHoverAnims[i] += ((hov ? 1.0f : 0.0f) - rowHoverAnims[i]) * hoverRate;
                relY += step;
            }

            if (foundActive) {
                if (!indicatorInitialized) {
                    activeIndicatorY.setImmediate(activeRelY);
                    activeIndicatorH.setImmediate(itemH);
                    indicatorInitialized = true;
                } else {
                    activeIndicatorY.update(activeRelY, dt);
                    activeIndicatorH.update(itemH, dt);
                }

                float pillY = listTop + activeIndicatorY.getValue() - sidebarScroll;
                float pillH = activeIndicatorH.getValue();
                if (opticume) {
                    int fillL = ColorUtils.withAlpha(accent, Math.round(44.0f * alpha));
                    int fillR = ColorUtils.withAlpha(secondary, Math.round(32.0f * alpha));
                    Render2DHelper.drawGradientRoundedRectFloat(context, ix, pillY, iw, pillH, 5.0f, fillL, fillL, fillR, fillR);
                    int outL = ColorUtils.withAlphaFactor(accent, alpha * 0.78f);
                    int outR = ColorUtils.withAlphaFactor(secondary, alpha * 0.78f);
                    Render2DHelper.drawGradientRoundedOutlineFloat(context, ix, pillY, iw, pillH, 5.0f, 0.9f, outL, outL, outR, outR);
                    Render2DHelper.drawActiveCardIndicator(context, ix + 1.5f, pillY + 2.0f, pillH - 4.0f, 1.0f, accent, secondary);
                } else {
                    int sysPill = ColorUtils.interpolateColor(SystemTheme.elevated(), SystemTheme.primary(), 0.09f);
                    Render2DHelper.drawRoundedRectFloat(context, ix, pillY, iw, pillH, 5.0f,
                            SystemTheme.fade(sysPill, alpha * 0.96f));
                    Render2DHelper.drawRoundedOutlineFloat(context, ix, pillY, iw, pillH, 5.0f, 0.9f,
                            SystemTheme.fade(SystemTheme.border(), alpha));
                    Render2DHelper.drawRoundedRectFloat(context, ix + 1.5f, pillY + 4.0f, 2.0f, Math.max(4.0f, pillH - 8.0f), 1.0f,
                            SystemTheme.fade(SystemTheme.primary(), alpha));
                }
            }

            float curY = listTop - sidebarScroll;
            int activeTextCol = opticume ? accent : SystemTheme.primary();
            for (int i = 0; i < sideEntries.size(); i++) {
                SideEntry entry = sideEntries.get(i);
                if (entry.sectionHeader() != null) {
                    Render2DHelper.drawScaledText(context, entry.sectionHeader(), ix + 5.5f + slideX, curY + 4.0f,
                            SystemTheme.fade(SystemTheme.mutedFg(), alpha * 0.72f), 0.56f, false);
                    curY += SECTION_HEADER_H;
                }
                boolean active = host.isEntryActive(entry);
                float hAnim = rowHoverAnims[i];

                if (!active && hAnim > 0.01f) {
                    int hovFill = SystemTheme.fade(SystemTheme.elevated(), alpha * 0.60f * hAnim);
                    Render2DHelper.drawRoundedRectFloat(context, ix, curY, iw, itemH, 5.0f, hovFill);
                }

                int baseCol = ColorUtils.interpolateColor(SystemTheme.mutedFg(), SystemTheme.foreground(), hAnim);
                int col = active ? activeTextCol : baseCol;
                float iconOffset = active ? 7.0f : (5.5f + hAnim * 1.2f);
                float textOffset = active ? 21.5f : (20.0f + hAnim * 1.2f);

                Render2DHelper.drawTextureFloat(context, entry.icon(), ix + iconOffset + slideX, curY + 3.5f, 10.0f, 10.0f,
                        ColorUtils.withAlphaFactor(col, alpha));
                Render2DHelper.drawScaledText(context, entry.label(), ix + textOffset + slideX, curY + 5.0f,
                        ColorUtils.withAlphaFactor(col, alpha), 0.78f, false);

                curY += step;
            }
        } finally {
            context.disableScissor();
        }
    }

    private void renderVerticalDockIcons(GuiGraphicsExtractor context, float dt, float dockX, float dockY, float dockW, float dockH,
                                         int mouseX, int mouseY, int accent, int secondary, boolean opticume, float alpha) {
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
            float slotStep = computeDockStep(availH);
            float rate = 1.0f - (float) Math.exp(-18.0f * dt);

            float relY = 0.0f;
            boolean foundActive = false;
            float activeDockCyRel = 0.0f;
            for (SideEntry entry : sideEntries) {
                if (entry.dockDividerBefore()) {
                    relY += DOCK_DIVIDER_GAP;
                }
                if (host.isEntryActive(entry)) {
                    foundActive = true;
                    activeDockCyRel = relY + slotStep * 0.5f;
                    break;
                }
                relY += slotStep;
            }

            if (foundActive) {
                if (!dockIndicatorInitialized) {
                    dockIndicatorY.setImmediate(activeDockCyRel);
                    dockIndicatorInitialized = true;
                } else {
                    dockIndicatorY.update(activeDockCyRel, dt);
                }
                float indY = innerTop + dockIndicatorY.getValue() - sidebarScroll;
                if (opticume) {
                    Render2DHelper.drawGlow(context, dockX + 1.5f, indY - 3.5f, 2.0f, 7.0f, 4.0f,
                            ColorUtils.withAlphaFactor(accent, alpha * 0.65f));
                    Render2DHelper.drawRoundedRectFloat(context, dockX + 1.5f, indY - 3.5f, 2.0f, 7.0f, 1.0f,
                            ColorUtils.withAlphaFactor(accent, alpha));
                } else {
                    Render2DHelper.drawRoundedRectFloat(context, dockX + 1.5f, indY - 3.5f, 2.0f, 7.0f, 1.0f,
                            SystemTheme.fade(SystemTheme.primary(), alpha));
                }
            }

            float curY = innerTop - sidebarScroll;
            int activeCol = opticume ? accent : SystemTheme.primary();
            Matrix3x2fStack pose = context.pose();
            for (int i = 0; i < sideEntries.size(); i++) {
                SideEntry entry = sideEntries.get(i);
                if (entry.dockDividerBefore()) {
                    Render2DHelper.drawRect(context, dockX + 6.0f, curY + 1.5f, dockW - 12.0f, 1.0f,
                            SystemTheme.fade(SystemTheme.border(), alpha * 0.55f));
                    curY += DOCK_DIVIDER_GAP;
                }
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
                    float px = dockX + (dockW - pillS) * 0.5f;
                    float py = cy - pillS * 0.5f;
                    if (active && opticume) {
                        int fillL = ColorUtils.withAlpha(accent, Math.round(52.0f * alpha));
                        int fillR = ColorUtils.withAlpha(secondary, Math.round(42.0f * alpha));
                        Render2DHelper.drawGradientRoundedRectFloat(context, px, py, pillS, pillS, 5.0f, fillL, fillL, fillR, fillR);
                    } else {
                        int fill = active ? ColorUtils.withAlpha(activeCol, 34)
                                : ColorUtils.withAlphaFactor(SystemTheme.elevated(), 0.55f * boost);
                        Render2DHelper.drawRoundedRectFloat(context, px, py, pillS, pillS, 5.0f, ColorUtils.withAlphaFactor(fill, alpha));
                    }
                }

                float iconSize = 10.5f;
                float cx = dockX + dockW * 0.5f + boost * 1.4f;
                int iconCol = active ? activeCol : ColorUtils.interpolateColor(SystemTheme.mutedFg(), SystemTheme.foreground(), boost);
                pose.pushMatrix();
                pose.translate(cx, cy);
                pose.scale(zoom, zoom);
                Render2DHelper.drawTextureFloat(context, entry.icon(), -iconSize * 0.5f, -iconSize * 0.5f,
                        iconSize, iconSize, ColorUtils.withAlphaFactor(iconCol, alpha));
                pose.popMatrix();

                curY += slotStep;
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
            step = EXPANDED_STEP;
            curY = listTop - sidebarScroll;
        }

        if (my < listTop || my > listBot) return false;

        for (SideEntry entry : sideEntries) {
            if (dockMode) {
                if (entry.dockDividerBefore()) {
                    curY += DOCK_DIVIDER_GAP;
                }
            } else if (entry.sectionHeader() != null) {
                curY += SECTION_HEADER_H;
            }
            float itemH = dockMode ? step : EXPANDED_ITEM_H;
            if (my >= curY && my <= curY + itemH) {
                host.onEntrySelected(entry);
                return true;
            }
            curY += step;
        }
        return false;
    }

    void scroll(double verticalAmount) {
        sidebarTargetScroll = Mth.clamp(sidebarTargetScroll - (float) (verticalAmount * 20.0f), 0.0f, sidebarMaxScroll);
    }

    private float computeExpandedSidebarHeight() {
        float h = 0.0f;
        for (SideEntry e : sideEntries) {
            if (e.sectionHeader() != null) h += SECTION_HEADER_H;
            h += EXPANDED_STEP;
        }
        return h;
    }

    private float computeDockStep(float availH) {
        int dividers = 0;
        for (SideEntry e : sideEntries) {
            if (e.dockDividerBefore()) dividers++;
        }
        float rawStep = (availH - dividers * DOCK_DIVIDER_GAP) / Math.max(1, sideEntries.size());
        return Mth.clamp(rawStep, 16.5f, 22.0f);
    }

    private float computeDockContentHeight() {
        int dividers = 0;
        for (SideEntry e : sideEntries) {
            if (e.dockDividerBefore()) dividers++;
        }
        return sideEntries.size() * 17.5f + dividers * DOCK_DIVIDER_GAP;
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
