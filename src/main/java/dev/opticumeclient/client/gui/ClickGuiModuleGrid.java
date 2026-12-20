package dev.opticumeclient.client.gui;

import com.google.gson.JsonArray;
import dev.opticumeclient.client.modules.Category;
import dev.opticumeclient.client.modules.Module;
import dev.opticumeclient.client.modules.ModuleManager;
import dev.opticumeclient.client.render.Render2DHelper;
import dev.opticumeclient.client.ui.menu.MenuConfigStore;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.util.Mth;

import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Manages the masonry module card grid, scrolling, favorites, and bound-filter state
 * for {@link ClickGuiScreen}, backed by {@link ModuleGridFilterCache} and reusable layout buffers.
 */
final class ClickGuiModuleGrid {
    private static final Set<String> FAVORITE_MODULES = new HashSet<>();
    private static long favoritesVersion = 0L;

    private final Map<Module, SystemModuleCard> cardMap = new HashMap<>();
    private final ModuleGridFilterCache filterCache = new ModuleGridFilterCache();
    private float[] colHeightsBuf = new float[4];
    private float[] cardHeightsBuf = new float[64];

    private float targetScroll = 0.0f;
    private float currentScroll = 0.0f;
    private float maxScroll = 0.0f;
    private Module pendingJumpModule = null;
    private boolean boundOnly = false;
    private boolean draggingScrollbar = false;

    void initCards() {
        cardMap.clear();
        for (Module m : ModuleManager.getInstance().getModules()) {
            cardMap.put(m, new SystemModuleCard(m));
        }
        filterCache.invalidate();
    }

    static void loadFavorites() {
        FAVORITE_MODULES.clear();
        FAVORITE_MODULES.addAll(MenuConfigStore.getStringSet("clickGuiFavorites"));
        favoritesVersion++;
    }

    void toggleFavorite(Module m) {
        String name = m.getName();
        if (FAVORITE_MODULES.contains(name)) {
            FAVORITE_MODULES.remove(name);
        } else {
            FAVORITE_MODULES.add(name);
        }
        favoritesVersion++;
        MenuConfigStore.save(obj -> {
            JsonArray arr = new JsonArray();
            for (String f : FAVORITE_MODULES) arr.add(f);
            obj.add("clickGuiFavorites", arr);
        });
    }

    boolean isBoundOnly() {
        return boundOnly;
    }

    boolean toggleBoundOnly() {
        boundOnly = !boundOnly;
        targetScroll = 0.0f;
        return boundOnly;
    }

    void resetScroll() {
        targetScroll = 0.0f;
    }

    void updateScrollAnimation(float dt) {
        currentScroll += (targetScroll - currentScroll) * (1.0f - (float) Math.exp(-16.0f * dt));
    }

    void scroll(double verticalAmount) {
        targetScroll = Mth.clamp(targetScroll - (float) (verticalAmount * 26.0f), 0.0f, maxScroll);
    }

    void stopScrollbarDrag() {
        draggingScrollbar = false;
    }

    boolean handleScrollbarDrag(double my, float contentY, float contentH) {
        if (!draggingScrollbar) return false;
        updateScrollbarDrag(my, contentY, contentH);
        return true;
    }

    void jumpTo(SystemSearchModal.SearchResult res) {
        if (res.module() != null) {
            if (res.settingMatch()) {
                res.module().setExpanded(true);
                if (res.parentGroup() != null) {
                    res.parentGroup().setExpanded(true);
                }
            }
            SystemModuleCard card = cardMap.get(res.module());
            if (card != null) {
                card.triggerFlash();
            }
            pendingJumpModule = res.module();
        }
    }

    private static ModuleGridFilterCache.Scope toScope(ClickGuiScreen.NavPage page) {
        if (page == ClickGuiScreen.NavPage.FAVORITES) {
            return ModuleGridFilterCache.Scope.FAVORITES;
        }
        if (page == ClickGuiScreen.NavPage.CATEGORY) {
            return ModuleGridFilterCache.Scope.CATEGORY;
        }
        return ModuleGridFilterCache.Scope.ALL_MODULES;
    }

    List<Module> getDisplayedModules(ClickGuiScreen.NavPage page, Category category) {
        return filterCache.getFiltered(
                ModuleManager.getInstance().getModules(),
                toScope(page),
                category,
                boundOnly,
                FAVORITE_MODULES,
                favoritesVersion,
                Module.getKeyBindVersion()
        );
    }

    boolean hasAnyExpandedDisplayed(ClickGuiScreen.NavPage page, Category category) {
        List<Module> displayed = getDisplayedModules(page, category);
        for (int i = 0, n = displayed.size(); i < n; i++) {
            if (displayed.get(i).isExpanded()) return true;
        }
        return false;
    }

    void toggleExpandAll(ClickGuiScreen.NavPage page, Category category, ClickGuiScreen host) {
        List<Module> list = getDisplayedModules(page, category);
        boolean anyExpanded = false;
        for (int i = 0, n = list.size(); i < n; i++) {
            if (list.get(i).isExpanded()) {
                anyExpanded = true;
                break;
            }
        }
        boolean target = !anyExpanded;
        for (int i = 0, n = list.size(); i < n; i++) {
            Module m = list.get(i);
            SystemModuleCard c = cardMap.get(m);
            if (c != null && c.hasVisibleSettings()) {
                m.setExpanded(target);
            }
        }
        host.showToast(target ? "Expanded all modules" : "Collapsed all modules");
    }

    void render(GuiGraphicsExtractor context, float dt, float cx, float cy, float cw, float ch,
                int mouseX, int mouseY, float alpha, ClickGuiScreen.NavPage page, Category category,
                boolean searchOpen, Module bindingModule, ClickGuiScreen host, ClickGuiScreen.HoverTarget hoverTarget) {
        List<Module> modules = getDisplayedModules(page, category);
        int modCount = modules.size();
        float pad = 10.0f;
        float gap = 7.5f;
        int cols = cw >= 440.0f ? 3 : 2;
        float colW = (cw - pad * 2.0f - gap * (cols - 1)) / cols;
        if (colHeightsBuf.length < cols) {
            colHeightsBuf = new float[cols];
        }
        Arrays.fill(colHeightsBuf, 0, cols, 0.0f);
        if (cardHeightsBuf.length < modCount) {
            cardHeightsBuf = new float[Math.max(modCount, cardHeightsBuf.length * 2)];
        }

        boolean allowHover = !searchOpen && ClickGuiTooltipRenderer.isInside(mouseX, mouseY, cx, cy, cw, ch);

        for (int i = 0; i < modCount; i++) {
            Module m = modules.get(i);
            SystemModuleCard card = cardMap.get(m);
            if (card == null) {
                cardHeightsBuf[i] = 0.0f;
                continue;
            }
            int minCol = 0;
            for (int c = 1; c < cols; c++) {
                if (colHeightsBuf[c] < colHeightsBuf[minCol]) minCol = c;
            }
            card.width = colW;
            card.x = cx + pad + minCol * (colW + gap);
            card.y = cy + pad + colHeightsBuf[minCol] - currentScroll;
            card.updateAnimations(dt, mouseX, mouseY, allowHover);
            float cardH = card.computeHeight();
            cardHeightsBuf[i] = cardH;
            colHeightsBuf[minCol] += cardH + gap;
        }

        float tallest = 0.0f;
        for (int c = 0; c < cols; c++) {
            tallest = Math.max(tallest, colHeightsBuf[c]);
        }
        maxScroll = Math.max(0.0f, tallest - gap + pad * 2.0f - ch);

        if (pendingJumpModule != null) {
            SystemModuleCard targetCard = cardMap.get(pendingJumpModule);
            if (targetCard != null) {
                float cardTopInContent = targetCard.y + currentScroll - cy;
                targetScroll = Mth.clamp(cardTopInContent - pad, 0.0f, maxScroll);
            }
            pendingJumpModule = null;
        }

        targetScroll = Mth.clamp(targetScroll, 0.0f, maxScroll);
        currentScroll = Mth.clamp(currentScroll, 0.0f, maxScroll);

        context.enableScissor(Math.round(cx), Math.round(cy), Math.round(cx + cw), Math.round(cy + ch));
        try {
            if (modules.isEmpty()) {
                Render2DHelper.drawCenteredText(context,
                        page == ClickGuiScreen.NavPage.FAVORITES ? "Star modules with ☆ to add Favorites" : "No modules match filter",
                        cx + cw * 0.5f, cy + ch * 0.45f, SystemTheme.fade(SystemTheme.mutedFg(), alpha), false);
            } else {
                for (int i = 0; i < modCount; i++) {
                    Module m = modules.get(i);
                    SystemModuleCard card = cardMap.get(m);
                    if (card == null) continue;
                    float cardH = cardHeightsBuf[i];
                    if (card.y + cardH < cy || card.y > cy + ch) continue;
                    card.render(context, dt, mouseX, mouseY, alpha,
                            FAVORITE_MODULES.contains(m.getName()), m == bindingModule, host, hoverTarget);
                }
            }
        } finally {
            context.disableScissor();
        }

        if (maxScroll > 1.0f) {
            float trackTop = 6.0f;
            float trackBot = 14.0f;
            float trackH = Math.max(22.0f, ch - trackTop - trackBot);
            float viewRatio = ch / (ch + maxScroll);
            float thumbH = Math.max(22.0f, trackH * viewRatio);
            float thumbY = cy + trackTop + (currentScroll / maxScroll) * (trackH - thumbH);
            float sbX = cx + cw - 5.0f;
            Render2DHelper.drawRoundedRectFloat(context, sbX, thumbY, 2.5f, thumbH, 1.2f,
                    SystemTheme.fade(SystemTheme.border(), alpha));
        }
    }

    boolean handleClick(double mx, double my, int button, float rightX, float contentY, float rightW, float contentH,
                        ClickGuiScreen.NavPage page, Category category, ClickGuiScreen host) {
        float sbHitH = Math.max(0.0f, contentH - 14.0f);
        if (ClickGuiTooltipRenderer.isInside(mx, my, rightX + rightW - 10.0f, contentY, 10.0f, sbHitH) && maxScroll > 1.0f) {
            draggingScrollbar = true;
            updateScrollbarDrag(my, contentY, contentH);
            return true;
        }
        List<Module> displayed = getDisplayedModules(page, category);
        for (int i = 0, n = displayed.size(); i < n; i++) {
            Module m = displayed.get(i);
            SystemModuleCard card = cardMap.get(m);
            if (card == null) continue;
            if (card.handleClick(mx, my, button, host, contentY, contentY + contentH)) {
                return true;
            }
        }
        return false;
    }

    private void updateScrollbarDrag(double my, float cy, float ch) {
        if (maxScroll <= 1.0f) return;
        float frac = Mth.clamp((float) ((my - cy - 10.0) / Math.max(1.0f, ch - 26.0f)), 0.0f, 1.0f);
        targetScroll = frac * maxScroll;
        currentScroll = targetScroll;
    }
}
