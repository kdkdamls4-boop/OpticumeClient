package dev.opticumeclient.client.gui;

import com.mojang.blaze3d.platform.InputConstants;
import dev.opticumeclient.client.command.CommandFix;
import dev.opticumeclient.client.modules.Category;
import dev.opticumeclient.client.modules.Module;
import dev.opticumeclient.client.modules.ModuleManager;
import dev.opticumeclient.client.render.ColorUtils;
import dev.opticumeclient.client.render.Render2DHelper;
import dev.opticumeclient.client.render.TextureAssets;
import dev.opticumeclient.client.render.ThemeManager;
import dev.opticumeclient.client.render.ThemeShimmerScope;
import dev.opticumeclient.client.setting.GroupSetting;
import dev.opticumeclient.client.setting.Setting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.util.Mth;
import org.joml.Matrix3x2fStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Spotlight search overlay ported from System's {@code SearchBar}.
 * Matches categories, modules, groups, and nested settings with smooth scrolling and popover scale+alpha animation.
 */
public final class SystemSearchModal {
    public record SearchResult(String title, String subtitle, Category category, Module module,
                               boolean settingMatch, GroupSetting parentGroup) {
        public SearchResult(String title, String subtitle, Category category, Module module, boolean settingMatch) {
            this(title, subtitle, category, module, settingMatch, null);
        }
    }

    private static final float MODAL_W = 350.0f;
    private static final float MODAL_H = 248.0f;
    private static final float INPUT_H = 32.0f;
    private static final float ROW_H = 26.0f;
    private static final float LIST_H = MODAL_H - INPUT_H - 22.0f;

    private boolean open = false;
    private float openAnim = 0.0f;
    private String query = "";
    private int selectedIndex = 0;
    private float scroll = 0.0f;
    private float targetScroll = 0.0f;
    private float maxScroll = 0.0f;
    private final List<SearchResult> results = new ArrayList<>();

    public SystemSearchModal() {
        rebuildResults();
    }

    public boolean isOpen() {
        return open;
    }

    public void open() {
        this.open = true;
        this.query = "";
        this.selectedIndex = 0;
        this.scroll = 0.0f;
        this.targetScroll = 0.0f;
        rebuildResults();
    }

    public void close() {
        this.open = false;
    }

    public float getOpenAnim() {
        return openAnim;
    }

    private float currentScale() {
        float a = Mth.clamp(openAnim, 0.0f, 1.0f);
        return Mth.lerp(a, 0.92f, 1.0f);
    }

    private float currentSlideY() {
        float a = Mth.clamp(openAnim, 0.0f, 1.0f);
        return (1.0f - a) * 8.0f;
    }

    private double toModalX(double screenX, int screenW) {
        float sc = Math.max(0.05f, currentScale());
        float cx = screenW * 0.5f;
        return cx + (screenX - cx) / sc;
    }

    private double toModalY(double screenY, int screenH) {
        float sc = Math.max(0.05f, currentScale());
        float cy = screenH * 0.5f;
        return cy + (screenY - cy - currentSlideY()) / sc;
    }

    public void update(float dt) {
        float target = open ? 1.0f : 0.0f;
        float safeDt = Math.min(0.05f, Math.max(0.0001f, dt));
        openAnim += (target - openAnim) * (1.0f - (float) Math.exp(-18.0f * safeDt));
        if (Math.abs(target - openAnim) < 0.002f) openAnim = target;
        targetScroll = SmoothScrollUtil.clampTarget(targetScroll, maxScroll);
        scroll = SmoothScrollUtil.step(scroll, targetScroll, maxScroll, safeDt);
    }

    private static float modalWidth(int screenW) {
        return Math.max(200.0f, Math.min(MODAL_W, screenW - 16.0f));
    }

    private static float modalHeight(int screenH) {
        return Math.max(150.0f, Math.min(MODAL_H, screenH - 16.0f));
    }

    public void render(GuiGraphicsExtractor context, float winX, float winY, float winW, float winH,
                       int screenW, int screenH, int mouseX, int mouseY) {
        if (openAnim <= 0.01f) return;

        float a = Mth.clamp(openAnim, 0.0f, 1.0f);
        // Backdrop dim over entire ClickGUI window
        Render2DHelper.drawRoundedRectFloat(context, winX, winY, winW, winH, 10.0f,
                SystemTheme.fade(0xFF000000, a * 0.55f));

        float mW = modalWidth(screenW);
        float mH = modalHeight(screenH);
        float listH = Math.max(60.0f, mH - INPUT_H - 22.0f);
        float mx = (screenW - mW) * 0.5f;
        float my = (screenH - mH) * 0.5f;
        float cx = screenW * 0.5f;
        float cy = screenH * 0.5f;
        float scale = currentScale();
        float slideY = currentSlideY();

        double localMx = toModalX(mouseX, screenW);
        double localMy = toModalY(mouseY, screenH);
        boolean opticume = SystemTheme.isOpticumeStyle();
        int accent = ThemeManager.getInstance().getAccentColor(ThemeShimmerScope.GUI_ACCENTS, 0);

        Matrix3x2fStack pose = context.pose();
        pose.pushMatrix();
        pose.translate(cx, cy + slideY);
        pose.scale(scale, scale);
        pose.translate(-cx, -cy);
        try {
            if (opticume) {
                Render2DHelper.drawGlow(context, mx, my + 2.0f, mW, mH, 11.0f,
                        SystemTheme.fade(0xFF000000, a * 0.65f));
                Render2DHelper.drawGlow(context, mx, my, mW, mH, 8.0f,
                        ColorUtils.withAlpha(accent, Math.round(28.0f * a)));
                Render2DHelper.drawRoundedRectFloat(context, mx, my, mW, mH, 10.0f,
                        SystemTheme.fade(SystemTheme.bg(), a * 0.94f));
                Render2DHelper.drawRoundedOutlineFloat(context, mx, my, mW, mH, 10.0f, 1.0f,
                        SystemTheme.fade(ColorUtils.interpolateColor(SystemTheme.border(), accent, 0.45f), a));
            } else {
                Render2DHelper.drawGlow(context, mx, my + 2.0f, mW, mH, 8.0f,
                        SystemTheme.fade(0xFF000000, a * 0.45f));
                Render2DHelper.drawRoundedRectFloat(context, mx, my, mW, mH, 10.0f,
                        SystemTheme.fade(SystemTheme.bg(), a * 0.98f));
                Render2DHelper.drawRoundedOutlineFloat(context, mx, my, mW, mH, 10.0f, 1.0f,
                        SystemTheme.fade(SystemTheme.border(), a));
            }

            // Top search bar
            Render2DHelper.drawTextureFloat(context, TextureAssets.ICON_SEARCH, mx + 12.0f, my + 10.0f, 12.0f, 12.0f,
                    SystemTheme.fade(SystemTheme.mutedFg(), a));

            String display = query.isEmpty() ? "Search modules, categories or settings..." : query;
            String caret = open && (System.currentTimeMillis() / 500L) % 2L == 0 ? "_" : "";
            int textCol = query.isEmpty() ? SystemTheme.mutedFg() : SystemTheme.foreground();
            Render2DHelper.drawScaledText(context,
                    Render2DHelper.trimToWidth(query.isEmpty() ? display : display + caret, 0.90f, mW - 64.0f),
                    mx + 31.0f, my + 12.0f, SystemTheme.fade(textCol, a), 0.90f, false);

            Render2DHelper.drawRect(context, mx, my + INPUT_H, mW, 1.0f, SystemTheme.fade(SystemTheme.border(), a));

            // Results list
            float listX = mx + 6.0f;
            float listY = my + INPUT_H + 5.0f;
            float listW = mW - 12.0f;
            float totalH = results.size() * ROW_H;
            maxScroll = Math.max(0.0f, totalH - listH);
            targetScroll = SmoothScrollUtil.clampTarget(targetScroll, maxScroll);
            scroll = SmoothScrollUtil.clampTarget(scroll, maxScroll);

            float rowW = maxScroll > 1.0f ? listW - 5.0f : listW;

            context.enableScissor(Math.round(listX), Math.round(listY), Math.round(listX + listW), Math.round(listY + listH));
            try {
                if (results.isEmpty()) {
                    Render2DHelper.drawCenteredText(context, "No matches for \"" + query + "\"",
                            mx + mW * 0.5f, listY + listH * 0.42f, SystemTheme.fade(SystemTheme.mutedFg(), a), false);
                } else {
                    for (int i = 0; i < results.size(); i++) {
                        float ry = listY + i * ROW_H - scroll;
                        if (ry + ROW_H < listY || ry > listY + listH) continue;
                        SearchResult r = results.get(i);
                        boolean hov = open && localMx >= listX && localMx <= listX + rowW
                                && localMy >= Math.max(ry, listY) && localMy <= Math.min(ry + ROW_H, listY + listH);
                        boolean sel = (i == selectedIndex) || hov;
                        if (sel) {
                            Render2DHelper.drawRoundedRectFloat(context, listX, ry + 1.0f, rowW, ROW_H - 2.0f, 6.0f,
                                    SystemTheme.fade(SystemTheme.elevated(), a));
                        }

                        // Title & subtitle
                        Render2DHelper.drawScaledText(context,
                                Render2DHelper.trimToWidth(r.title(), 0.86f, rowW - 84.0f),
                                listX + 8.0f, ry + 5.0f, SystemTheme.fade(SystemTheme.foreground(), a), 0.86f, false);
                        Render2DHelper.drawScaledText(context,
                                Render2DHelper.trimToWidth(r.subtitle(), 0.70f, rowW - 84.0f),
                                listX + 8.0f, ry + 15.0f, SystemTheme.fade(SystemTheme.mutedFg(), a), 0.70f, false);

                        // Category badge on right
                        String tag = r.category() != null ? r.category().getDisplayName() : "Category";
                        float tagScale = 0.68f;
                        float tw = Render2DHelper.getTextWidth(tag, tagScale) + 8.0f;
                        float tx = listX + rowW - tw - 6.0f;
                        Render2DHelper.drawRoundedRectFloat(context, tx, ry + 6.5f, tw, 13.0f, 4.0f,
                                SystemTheme.fade(SystemTheme.surface(), a));
                        Render2DHelper.drawScaledText(context, tag, tx + 4.0f, ry + 9.5f,
                                SystemTheme.fade(r.module() != null && r.module().isEnabled() ? SystemTheme.SUCCESS : SystemTheme.mutedFg(), a),
                                tagScale, false);
                    }
                }
            } finally {
                context.disableScissor();
            }

            if (maxScroll > 1.0f) {
                float viewRatio = listH / (listH + maxScroll);
                float thumbH = Math.max(18.0f, (listH - 4.0f) * viewRatio);
                float thumbY = listY + 2.0f + (scroll / maxScroll) * (listH - 4.0f - thumbH);
                Render2DHelper.drawRoundedRectFloat(context, listX + listW - 3.0f, thumbY, 2.2f, thumbH, 1.1f,
                        SystemTheme.fade(SystemTheme.border(), a));
            }

            // Bottom hint bar
            Render2DHelper.drawScaledText(context, "↑↓ Navigate   •   Enter Jump   •   Esc Close",
                    mx + 12.0f, my + mH - 12.0f, SystemTheme.fade(SystemTheme.mutedFg(), a * 0.85f), 0.70f, false);
        } finally {
            pose.popMatrix();
        }
    }

    public boolean mouseClicked(double screenMx, double screenMy, int screenW, int screenH, ClickGuiScreen host) {
        if (!open) return false;
        double mx = toModalX(screenMx, screenW);
        double my = toModalY(screenMy, screenH);
        float mW = modalWidth(screenW);
        float mH = modalHeight(screenH);
        float listH = Math.max(60.0f, mH - INPUT_H - 22.0f);
        float modX = (screenW - mW) * 0.5f;
        float modY = (screenH - mH) * 0.5f;
        if (mx < modX || mx > modX + mW || my < modY || my > modY + mH) {
            close();
            return true;
        }
        float listX = modX + 6.0f;
        float listY = modY + INPUT_H + 5.0f;
        float listW = mW - 12.0f;
        if (mx >= listX && mx <= listX + listW && my >= listY && my <= listY + listH) {
            int idx = (int) ((my - listY + scroll) / ROW_H);
            if (idx >= 0 && idx < results.size()) {
                selectedIndex = idx;
                activateSelected(host);
            }
        }
        return true;
    }

    public boolean mouseScrolled(double verticalAmount) {
        if (!open) return false;
        targetScroll = SmoothScrollUtil.clampTarget(targetScroll - (float) (verticalAmount * 24.0f), maxScroll);
        return true;
    }

    public boolean keyPressed(int key, ClickGuiScreen host) {
        if (!open) return false;
        if (key == InputConstants.KEY_ESCAPE) {
            close();
            return true;
        }
        if (key == InputConstants.KEY_BACKSPACE) {
            if (!query.isEmpty()) {
                query = query.substring(0, query.length() - 1);
                rebuildResults();
            }
            return true;
        }
        if (key == InputConstants.KEY_UP && !results.isEmpty()) {
            selectedIndex = (selectedIndex - 1 + results.size()) % results.size();
            ensureSelectionVisible();
            return true;
        }
        if (key == InputConstants.KEY_DOWN && !results.isEmpty()) {
            selectedIndex = (selectedIndex + 1) % results.size();
            ensureSelectionVisible();
            return true;
        }
        if (key == InputConstants.KEY_RETURN) {
            activateSelected(host);
            return true;
        }
        return true;
    }

    public boolean charTyped(String ch) {
        if (!open) return false;
        if (query.length() < 32) {
            query += ch;
            rebuildResults();
        }
        return true;
    }

    private void ensureSelectionVisible() {
        float rowTop = selectedIndex * ROW_H;
        float rowBot = rowTop + ROW_H;
        if (rowTop < targetScroll) targetScroll = rowTop;
        else if (rowBot > targetScroll + LIST_H) targetScroll = rowBot - LIST_H;
        targetScroll = SmoothScrollUtil.clampTarget(targetScroll, maxScroll);
    }

    private void activateSelected(ClickGuiScreen host) {
        if (results.isEmpty() || selectedIndex < 0 || selectedIndex >= results.size()) return;
        SearchResult res = results.get(selectedIndex);
        close();
        host.jumpToSearchResult(res);
    }

    private void rebuildResults() {
        results.clear();
        String q = query.trim().toLowerCase(Locale.ROOT);
        for (Category c : Category.values()) {
            if (q.isEmpty() || CommandFix.matchesSearch(q, c.getDisplayName().toLowerCase(Locale.ROOT))) {
                results.add(new SearchResult(c.getDisplayName(), "Open category", c, null, false, null));
            }
        }
        for (Module m : ModuleManager.getInstance().getModules()) {
            String nameLow = m.getName().toLowerCase(Locale.ROOT);
            String descLow = m.getDescription() != null ? m.getDescription().toLowerCase(Locale.ROOT) : "";
            if (q.isEmpty()
                    || CommandFix.matchesSearch(q, nameLow)
                    || CommandFix.matchesSearch(q, descLow)) {
                String sub = m.getDescription() != null && !m.getDescription().isBlank() ? m.getDescription() : m.getCategory().getDisplayName();
                results.add(new SearchResult(m.getName(), sub, m.getCategory(), m, false, null));
            } else {
                collectMatchingSettings(m, m.getSettings(), null, q);
            }
        }
        selectedIndex = 0;
        scroll = 0.0f;
        targetScroll = 0.0f;
        maxScroll = Math.max(0.0f, results.size() * ROW_H - LIST_H);
    }

    private void collectMatchingSettings(Module m, List<Setting<?>> settings, GroupSetting parentGroup, String q) {
        for (int i = 0, n = settings.size(); i < n; i++) {
            Setting<?> s = settings.get(i);
            if (s instanceof GroupSetting gs) {
                if (CommandFix.matchesSearch(q, gs.getName().toLowerCase(Locale.ROOT))) {
                    results.add(new SearchResult(gs.getName(), "Group in " + m.getName(), m.getCategory(), m, true, gs));
                }
                collectMatchingSettings(m, gs.getChildren(), gs, q);
            } else if (CommandFix.matchesSearch(q, s.getName().toLowerCase(Locale.ROOT))) {
                String sub = parentGroup != null
                        ? (parentGroup.getName() + " in " + m.getName())
                        : ("Setting in " + m.getName());
                results.add(new SearchResult(s.getName(), sub, m.getCategory(), m, true, parentGroup));
            }
        }
    }
}
