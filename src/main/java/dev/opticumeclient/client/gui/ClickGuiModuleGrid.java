package dev.opticumeclient.client.gui;

import com.google.gson.JsonArray;
import dev.opticumeclient.client.modules.Category;
import dev.opticumeclient.client.modules.Module;
import dev.opticumeclient.client.modules.ModuleManager;
import dev.opticumeclient.client.render.Render2DHelper;
import dev.opticumeclient.client.ui.menu.MenuConfigStore;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.util.Mth;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Manages the masonry module card grid, scrolling, favorites, and bound-filter state
 * for {@link ClickGuiScreen}.
 */
final class ClickGuiModuleGrid {
    private static final Set<String> FAVORITE_MODULES = new HashSet<>();

    private final Map<Module, SystemModuleCard> cardMap = new HashMap<>();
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
    }

    static void loadFavorites() {
        FAVORITE_MODULES.clear();
        FAVORITE_MODULES.addAll(MenuConfigStore.getStringSet("clickGuiFavorites"));
    }

    void toggleFavorite(Module m) {
        String name = m.getName();
        if (FAVORITE_MODULES.contains(name)) {
            FAVORITE_MODULES.remove(name);
        } else {
            FAVORITE_MODULES.add(name);
        }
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
            }
            SystemModuleCard card = cardMap.get(res.module());
            if (card != null) {
                card.triggerFlash();
            }
            pendingJumpModule = res.module();
        }
    }

    List<Module> getDisplayedModules(ClickGuiScreen.NavPage page, Category category) {
        List<Module> all = ModuleManager.getInstance().getModules();
        List<Module> filtered = new ArrayList<>();
        for (Module m : all) {
            if (boundOnly && m.getKeyBind() <= 0) continue;
            if (page == ClickGuiScreen.NavPage.FAVORITES && !FAVORITE_MODULES.contains(m.getName())) continue;
            if (page == ClickGuiScreen.NavPage.CATEGORY && m.getCategory() != category) continue;
            filtered.add(m);
        }
        if (page == ClickGuiScreen.NavPage.ALL_MODULES || page == ClickGuiScreen.NavPage.FAVORITES) {
            filtered.sort(Comparator.comparing(Module::getName, String.CASE_INSENSITIVE_ORDER));
        }
        return filtered;
    }

    boolean hasAnyExpandedDisplayed(ClickGuiScreen.NavPage page, Category category) {
        for (Module m : getDisplayedModules(page, category)) {
            if (m.isExpanded()) return true;
        }
        return false;
    }

    void toggleExpandAll(ClickGuiScreen.NavPage page, Category category, ClickGuiScreen host) {
        List<Module> list = getDisplayedModules(page, category);
        boolean anyExpanded = false;
        for (Module m : list) {
            if (m.isExpanded()) {
                anyExpanded = true;
                break;
            }
        }
        boolean target = !anyExpanded;
        for (Module m : list) {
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
        float pad = 8.5f;
        float gap = 6.5f;
        int cols = cw >= 390.0f ? 3 : 2;
        float colW = (cw - pad * 2.0f - gap * (cols - 1)) / cols;
        float[] colHeights = new float[cols];
        boolean allowHover = !searchOpen && ClickGuiTooltipRenderer.isInside(mouseX, mouseY, cx, cy, cw, ch);

        for (Module m : modules) {
            SystemModuleCard card = cardMap.get(m);
            if (card == null) continue;
            int minCol = 0;
            for (int c = 1; c < cols; c++) {
                if (colHeights[c] < colHeights[minCol]) minCol = c;
            }
            card.width = colW;
            card.x = cx + pad + minCol * (colW + gap);
            card.y = cy + pad + colHeights[minCol] - currentScroll;
            card.updateAnimations(dt, mouseX, mouseY, allowHover);
            colHeights[minCol] += card.computeHeight() + gap;
        }

        float tallest = 0.0f;
        for (float h : colHeights) tallest = Math.max(tallest, h);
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
        if (modules.isEmpty()) {
            Render2DHelper.drawCenteredText(context,
                    page == ClickGuiScreen.NavPage.FAVORITES ? "Star modules with ☆ to add Favorites" : "No modules match filter",
                    cx + cw * 0.5f, cy + ch * 0.45f, SystemTheme.fade(SystemTheme.mutedFg(), alpha), false);
        } else {
            for (Module m : modules) {
                SystemModuleCard card = cardMap.get(m);
                if (card == null) continue;
                float cardH = card.computeHeight();
                if (card.y + cardH < cy || card.y > cy + ch) continue;
                card.render(context, dt, mouseX, mouseY, alpha,
                        FAVORITE_MODULES.contains(m.getName()), m == bindingModule, host, hoverTarget);
            }
        }
        context.disableScissor();

        if (maxScroll > 1.0f) {
            float trackH = ch - 12.0f;
            float viewRatio = ch / (ch + maxScroll);
            float thumbH = Math.max(22.0f, trackH * viewRatio);
            float thumbY = cy + 6.0f + (currentScroll / maxScroll) * (trackH - thumbH);
            float sbX = cx + cw - 5.0f;
            Render2DHelper.drawRoundedRectFloat(context, sbX, thumbY, 2.5f, thumbH, 1.2f,
                    SystemTheme.fade(SystemTheme.border(), alpha));
        }
    }

    boolean handleClick(double mx, double my, int button, float rightX, float contentY, float rightW, float contentH,
                        ClickGuiScreen.NavPage page, Category category, ClickGuiScreen host) {
        if (ClickGuiTooltipRenderer.isInside(mx, my, rightX + rightW - 10.0f, contentY, 10.0f, contentH) && maxScroll > 1.0f) {
            draggingScrollbar = true;
            updateScrollbarDrag(my, contentY, contentH);
            return true;
        }
        for (Module m : getDisplayedModules(page, category)) {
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
        float frac = Mth.clamp((float) ((my - cy - 12.0) / Math.max(1.0f, ch - 24.0f)), 0.0f, 1.0f);
        targetScroll = frac * maxScroll;
        currentScroll = targetScroll;
    }
}
