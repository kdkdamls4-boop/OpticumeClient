package dev.opticumeclient.client.gui;

import com.mojang.blaze3d.platform.InputConstants;
import dev.opticumeclient.client.autobuy.AutoBuyConfig;
import dev.opticumeclient.client.autobuy.AutoBuyConfigManager;
import dev.opticumeclient.client.autobuy.AutoBuyEngine;
import dev.opticumeclient.client.autobuy.AutoBuyPresets;
import dev.opticumeclient.client.autobuy.AutoBuyReport;
import dev.opticumeclient.client.autobuy.ItemDatabase;
import dev.opticumeclient.client.autobuy.ItemEntry;
import dev.opticumeclient.client.modules.other.AutoBuyModule;
import dev.opticumeclient.client.render.ColorUtils;
import dev.opticumeclient.client.render.Render2DHelper;
import dev.opticumeclient.client.render.ThemeManager;
import dev.opticumeclient.client.util.ChatUtils;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.joml.Matrix3x2fStack;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/**
 * Desire-inspired AutoBuy Catalog & Presets page integrated directly inside {@link ClickGuiScreen}.
 */
public final class AutoBuyPage {
    public enum FilterMode {
        ALL("Все"),
        ENABLED("Вкл"),
        DISABLED("Выкл"),
        MINE("Мои");

        final String label;

        FilterMode(String label) {
            this.label = label;
        }
    }

    public enum Section {
        ALL("Все предметы", Items.CHEST),
        WEAPON("Оружие", Items.NETHERITE_SWORD),
        ARMOR("Броня", Items.NETHERITE_CHESTPLATE),
        TOOLS("Инструменты", Items.NETHERITE_PICKAXE),
        TALISMANS("Талисманы", Items.TOTEM_OF_UNDYING),
        CONSUMABLES("Расходники", Items.EXPERIENCE_BOTTLE),
        CUSTOM("Кастомные", Items.NETHER_STAR),
        RESOURCES("Ресурсы", Items.NETHERITE_INGOT);

        final String label;
        private final Item iconItem;
        private ItemStack iconCache;

        Section(String label, Item icon) {
            this.label = label;
            this.iconItem = icon;
        }

        ItemStack getIcon() {
            if (iconCache != null && !iconCache.isEmpty()) {
                return iconCache;
            }
            if (iconItem == null) {
                return ItemStack.EMPTY;
            }
            try {
                ItemStack created = new ItemStack(iconItem);
                if (!created.isEmpty()) {
                    iconCache = created;
                    return created;
                }
            } catch (Throwable ignored) {
                // DataComponents may not be bound yet while still on the Main Menu before joining a world
            }
            return ItemStack.EMPTY;
        }

        static Section of(ItemEntry e) {
            String id = e.itemId == null ? "" : e.itemId.toLowerCase(Locale.ROOT);
            int colon = id.indexOf(':');
            if (colon >= 0) id = id.substring(colon + 1);

            if (e.matchAnySword || id.endsWith("_sword") || id.equals("bow") || id.equals("crossbow")
                    || id.equals("trident") || id.equals("mace")) return WEAPON;
            if (e.isArmor() || id.equals("shield")) return ARMOR;
            if (id.endsWith("_pickaxe") || id.endsWith("_axe") || id.endsWith("_shovel") || id.endsWith("_hoe")
                    || id.equals("shears") || id.equals("fishing_rod") || id.equals("flint_and_steel")) return TOOLS;
            if (id.equals("totem_of_undying") || id.equals("player_head")) return TALISMANS;
            if (id.endsWith("potion") || id.equals("experience_bottle") || id.endsWith("golden_apple")
                    || id.equals("ender_pearl") || id.equals("chorus_fruit") || id.equals("firework_rocket")
                    || id.endsWith("_spawn_egg")) return CONSUMABLES;
            if (e.requireCustom) return CUSTOM;
            return RESOURCES;
        }
    }

    private enum Tier {
        INFINITY(0xFF5AFF78, 0xFF106928),
        ETERNITY(0xFFCD78FF, 0xFF4E188C),
        STINGER(0xFFFF4848, 0xFF760812);

        final int bright;
        final int dark;

        Tier(int bright, int dark) {
            this.bright = bright;
            this.dark = dark;
        }
    }

    private static final long PRICE_STEP = 50_000L;
    private static final float MARQUEE_SPEED = 24.0f;
    private static final float MARQUEE_DELAY = 0.35f;

    private Section section = Section.ALL;
    private FilterMode filter = FilterMode.ALL;
    private String searchQuery = "";
    private boolean searchFocused = false;

    private final Map<String, ItemStack> iconCache = new HashMap<>();
    private final Map<ItemEntry, float[]> anims = new HashMap<>();
    private final Map<Section, float[]> sectionAnims = new EnumMap<>(Section.class);
    private final Map<Section, Integer> counts = new EnumMap<>(Section.class);
    private final List<ItemEntry> shown = new ArrayList<>();
    private final List<Section> cachedVisibleSections = new ArrayList<>();
    private final String[] cachedSectionCountStrings = new String[Section.values().length];

    private boolean viewDirty = true;
    private long lastConfigRevision = -1L;
    private List<ItemEntry> lastEntriesRef = null;
    private Section lastCollectedSection = null;
    private FilterMode lastCollectedFilter = null;
    private String lastCollectedQuery = null;
    private int cachedTotalEntries = 0;
    private int cachedEnabledEntries = 0;
    private String cachedActiveFrac = "0 / 0";
    private long lastProfitVal = Long.MIN_VALUE;
    private String cachedProfitTxt = "+0";
    private long lastSpentVal = Long.MIN_VALUE;
    private String cachedSpentTxt = "Потр: 0";

    private ItemEntry editingItem = null;
    private String priceBuffer = "";

    private final AutoBuyPresetConfirmModal presetConfirmModal = new AutoBuyPresetConfirmModal();
    private final AutoBuyConfigsModal configsModal = new AutoBuyConfigsModal();
    private final AutoBuyItemPickerModal itemPickerModal = new AutoBuyItemPickerModal();
    private ClickGuiScreen lastHost = null;

    private float scroll = 0.0f;
    private float targetScroll = 0.0f;
    private float maxScroll = 0.0f;

    private float lastX, lastY, lastW, lastH;

    public boolean hasOpenModal() {
        return presetConfirmModal.isOpen() || configsModal.isOpen() || itemPickerModal.isOpen();
    }

    public boolean hasVisibleModal() {
        return presetConfirmModal.isVisible() || configsModal.isVisible() || itemPickerModal.isVisible();
    }

    public void closeModals() {
        presetConfirmModal.close();
        configsModal.close();
        itemPickerModal.close();
    }

    public void refresh() {
        AutoBuyConfig.ensureLoaded();
        if (ItemDatabase.LIST.isEmpty()) {
            ItemDatabase.reload();
            viewDirty = true;
        }
        if (AutoBuyConfig.cfg().entries.isEmpty()) {
            AutoBuyConfig.cfg().reconcileWithDatabase();
            AutoBuyConfig.save();
            viewDirty = true;
        }
    }

    public void resetScroll() {
        scroll = 0.0f;
        targetScroll = 0.0f;
    }

    public void unfocus() {
        stopEditing();
        searchFocused = false;
    }

    public boolean isTyping() {
        return editingItem != null || searchFocused || configsModal.isTyping() || itemPickerModal.isTyping();
    }

    public void renderOverlay(GuiGraphicsExtractor context, float dt, float winX, float winY, float winW, float winH,
                              int screenW, int screenH, int mouseX, int mouseY) {
        presetConfirmModal.update(dt);
        configsModal.update(dt);
        itemPickerModal.update(dt);

        if (presetConfirmModal.isVisible()) {
            presetConfirmModal.render(context, winX, winY, winW, winH, screenW, screenH, mouseX, mouseY);
        }
        if (configsModal.isVisible()) {
            configsModal.render(context, winX, winY, winW, winH, screenW, screenH, mouseX, mouseY);
        }
        if (itemPickerModal.isVisible()) {
            itemPickerModal.render(context, winX, winY, winW, winH, screenW, screenH, mouseX, mouseY);
        }
    }

    public boolean mouseClickedOverlay(double screenMx, double screenMy, int button,
                                       int screenW, int screenH, ClickGuiScreen host) {
        if (host != null) {
            this.lastHost = host;
        }
        if (itemPickerModal.isOpen()) {
            return itemPickerModal.mouseClicked(screenMx, screenMy, button, screenW, screenH, host);
        }
        if (configsModal.isOpen()) {
            return configsModal.mouseClicked(screenMx, screenMy, button, screenW, screenH, host);
        }
        if (presetConfirmModal.isOpen()) {
            return presetConfirmModal.mouseClicked(screenMx, screenMy, button, screenW, screenH, host);
        }
        return false;
    }

    public boolean mouseScrolledOverlay(double verticalAmount) {
        if (itemPickerModal.isOpen()) {
            return itemPickerModal.mouseScrolled(verticalAmount);
        }
        if (configsModal.isOpen()) {
            return configsModal.mouseScrolled(verticalAmount);
        }
        return presetConfirmModal.isOpen();
    }

    public void render(GuiGraphicsExtractor context, float dt, float x, float y, float w, float h,
                       int mouseX, int mouseY, float alpha) {
        refresh();
        lastX = x;
        lastY = y;
        lastW = w;
        lastH = h;

        scroll += (targetScroll - scroll) * (1.0f - (float) Math.exp(-16.0f * dt));
        ensureCollected();

        float pad = 8.0f;
        float ix = x + pad;
        float iy = y + pad;
        float iw = w - pad * 2.0f;
        float ih = h - pad * 2.0f;

        float sideW = Math.min(130.0f, Math.max(108.0f, iw * 0.24f));
        float mainX = ix + sideW + 8.0f;
        float mainW = ix + iw - mainX;

        drawSidebar(context, dt, ix, iy, sideW, ih, mouseX, mouseY, alpha);
        Render2DHelper.drawRect(context, ix + sideW + 3.5f, iy, 1.0f, ih,
                SystemTheme.fade(SystemTheme.border(), alpha * 0.65f));

        float topBarH = 22.0f;
        drawToolbar(context, mainX, iy, mainW, topBarH, mouseX, mouseY, alpha);

        float secBarY = iy + topBarH + 5.0f;
        boolean compactRows = isCompactPresetRows(mainW);
        float secBarH = compactRows ? 37.0f : 18.0f;
        drawFilterAndPresetRow(context, mainX, secBarY, mainW, secBarH, mouseX, mouseY, alpha);

        float listY = secBarY + secBarH + 6.0f;
        float listH = Math.max(40.0f, iy + ih - listY);
        drawGrid(context, dt, mainX, listY, mainW, listH, mouseX, mouseY, alpha);
    }

    private static boolean isCompactPresetRows(float mainW) {
        return mainW < 365.0f;
    }

    private void drawSidebar(GuiGraphicsExtractor context, float dt, float x, float y, float w, float h,
                             int mouseX, int mouseY, float alpha) {
        int accent = ThemeManager.getInstance().getAccentColor(dev.opticumeclient.client.render.ThemeShimmerScope.GUI_ACCENTS, 0);
        AutoBuyConfigManager mgr = AutoBuyConfigManager.getInstance();

        // Top Profile switcher card + [+ Предмет] button
        float profH = 20.0f;
        boolean profHov = isInside(mouseX, mouseY, x, y, w, profH);
        Render2DHelper.drawRoundedRectFloat(context, x, y, w, profH, 4.5f,
                SystemTheme.fade(profHov ? SystemTheme.elevated() : SystemTheme.surface(), alpha * 0.9f));
        Render2DHelper.drawRoundedOutlineFloat(context, x, y, w, profH, 4.5f, 0.8f,
                profHov ? ColorUtils.withAlphaFactor(accent, alpha * 0.85f)
                        : SystemTheme.fade(SystemTheme.border(), alpha * 0.75f));
        String profLabel = "Профиль: " + mgr.getActiveProfileName();
        Render2DHelper.drawScaledText(context, Render2DHelper.trimToWidth(profLabel, 0.60f, w - 20.0f),
                x + 5.0f, y + 6.5f, SystemTheme.fade(SystemTheme.foreground(), alpha), 0.60f, false);
        Render2DHelper.drawScaledText(context, "⚙", x + w - 12.0f, y + 6.0f,
                ColorUtils.withAlphaFactor(accent, alpha), 0.66f, false);

        float addY = y + profH + 3.0f;
        float addH = 17.0f;
        boolean addHov = isInside(mouseX, mouseY, x, addY, w, addH);
        drawActionButton(context, x, addY, w, addH, "+ Предмет", false, addHov, accent, alpha);

        float secStartY = addY + addH + 5.0f;
        float boxH = 44.0f;
        float by = y + h - boxH;
        float availSecH = Math.max(40.0f, by - 4.0f - secStartY);

        List<Section> sections = visibleSections();
        float gap = 2.0f;
        float rowH = sections.isEmpty() ? 16.0f
                : Math.min(17.0f, Math.max(13.0f, (availSecH - Math.max(0, sections.size() - 1) * gap) / sections.size()));

        for (int i = 0; i < sections.size(); i++) {
            Section s = sections.get(i);
            float ry = secStartY + i * (rowH + gap);
            if (ry + rowH > by - 2.0f) break;
            float[] anim = sectionAnims.computeIfAbsent(s, k -> new float[2]);
            boolean hov = isInside(mouseX, mouseY, x, ry, w, rowH);
            anim[0] += ((hov ? 1.0f : 0.0f) - anim[0]) * (1.0f - (float) Math.exp(-16.0f * dt));
            anim[1] += ((s == section ? 1.0f : 0.0f) - anim[1]) * (1.0f - (float) Math.exp(-16.0f * dt));

            if (anim[0] > 0.01f || anim[1] > 0.01f) {
                int fill = s == section ? ColorUtils.withAlpha(accent, 34)
                        : ColorUtils.withAlphaFactor(SystemTheme.elevated(), 0.7f * anim[0]);
                Render2DHelper.drawRoundedRectFloat(context, x, ry, w, rowH, 4.5f,
                        ColorUtils.withAlphaFactor(fill, alpha));
                if (s == section) {
                    Render2DHelper.drawRoundedOutlineFloat(context, x, ry, w, rowH, 4.5f, 0.8f,
                            ColorUtils.withAlphaFactor(accent, alpha * 0.72f));
                }
            }

            float iconSize = Math.min(10.5f, rowH - 4.0f);
            ItemStack iconStack = s.getIcon();
            if (!iconStack.isEmpty()) {
                drawScaledItem(context, iconStack, x + 4.5f, ry + (rowH - iconSize) * 0.5f, iconSize);
            }

            int textCol = s == section ? SystemTheme.foreground() : (hov ? SystemTheme.foreground() : SystemTheme.mutedFg());
            Render2DHelper.drawScaledText(context, Render2DHelper.trimToWidth(s.label, 0.66f, w - 42.0f),
                    x + 17.5f, ry + (rowH - 6.5f) * 0.5f, SystemTheme.fade(textCol, alpha), 0.66f, false);

            String cnt = cachedSectionCountStrings[s.ordinal()];
            if (cnt == null) cnt = "0";
            float cw = Math.max(14.0f, Render2DHelper.getTextWidth(cnt, 0.58f) + 6.0f);
            float cx = x + w - cw - 3.5f;
            float badgeH = Math.min(10.0f, rowH - 4.0f);
            float badgeY = ry + (rowH - badgeH) * 0.5f;
            Render2DHelper.drawRoundedRectFloat(context, cx, badgeY, cw, badgeH, 3.0f,
                    s == section ? ColorUtils.withAlpha(accent, Math.round(48 * alpha))
                            : SystemTheme.fade(SystemTheme.elevated(), alpha));
            float tw = Render2DHelper.getTextWidth(cnt, 0.58f);
            Render2DHelper.drawScaledText(context, cnt, cx + (cw - tw) * 0.5f, badgeY + (badgeH - 5.5f) * 0.5f,
                    ColorUtils.withAlphaFactor(s == section ? accent : SystemTheme.mutedFg(), alpha), 0.58f, false);
        }

        // Bottom active summary + stats
        AutoBuyConfig cfg = AutoBuyConfig.cfg();
        int total = cachedTotalEntries;
        int enabled = cachedEnabledEntries;

        Render2DHelper.drawRoundedRectFloat(context, x, by, w, boxH, 5.5f,
                SystemTheme.fade(SystemTheme.elevated(), alpha * 0.85f));
        Render2DHelper.drawRoundedOutlineFloat(context, x, by, w, boxH, 5.5f, 0.8f,
                SystemTheme.fade(SystemTheme.border(), alpha * 0.7f));

        Render2DHelper.drawScaledText(context, "Активно", x + 6.0f, by + 5.5f,
                SystemTheme.fade(SystemTheme.mutedFg(), alpha), 0.64f, false);
        String frac = cachedActiveFrac;
        float fw = Render2DHelper.getTextWidth(frac, 0.64f);
        Render2DHelper.drawScaledText(context, frac, x + w - fw - 6.0f, by + 5.5f,
                SystemTheme.fade(SystemTheme.foreground(), alpha), 0.64f, false);

        float barW = w - 12.0f;
        Render2DHelper.drawRoundedRectFloat(context, x + 6.0f, by + 15.0f, barW, 3.0f, 1.5f,
                SystemTheme.fade(SystemTheme.bg(), alpha));
        if (total > 0 && enabled > 0) {
            float fillW = Math.max(3.0f, barW * enabled / (float) total);
            Render2DHelper.drawRoundedRectFloat(context, x + 6.0f, by + 15.0f, fillW, 3.0f, 1.5f,
                    ColorUtils.withAlphaFactor(accent, alpha));
        }

        long profit = cfg.totalEarned - cfg.totalSpent;
        if (profit != lastProfitVal) {
            lastProfitVal = profit;
            cachedProfitTxt = (profit >= 0 ? "+" : "") + AutoBuyReport.formatMoney(profit);
        }
        String profitTxt = cachedProfitTxt;
        Render2DHelper.drawScaledText(context, "Профит:", x + 6.0f, by + 23.0f,
                SystemTheme.fade(SystemTheme.mutedFg(), alpha), 0.62f, false);
        float pw = Render2DHelper.getTextWidth(profitTxt, 0.62f);
        int profCol = profit > 0 ? 0xFF4ADE80 : (profit < 0 ? 0xFFF87171 : SystemTheme.foreground());
        Render2DHelper.drawScaledText(context, profitTxt, x + w - pw - 6.0f, by + 23.0f,
                ColorUtils.withAlphaFactor(profCol, alpha), 0.62f, false);

        if (cfg.totalSpent != lastSpentVal) {
            lastSpentVal = cfg.totalSpent;
            cachedSpentTxt = "Потр: " + AutoBuyReport.formatMoney(cfg.totalSpent);
        }
        Render2DHelper.drawScaledText(context, Render2DHelper.trimToWidth(cachedSpentTxt, 0.58f, w - 12.0f),
                x + 6.0f, by + 33.0f, SystemTheme.fade(SystemTheme.mutedFg(), alpha * 0.85f), 0.58f, false);
    }

    private void drawToolbar(GuiGraphicsExtractor context, float x, float y, float w, float h,
                             int mouseX, int mouseY, float alpha) {
        int accent = ThemeManager.getInstance().getAccentColor(dev.opticumeclient.client.render.ThemeShimmerScope.GUI_ACCENTS, 0);
        AutoBuyConfig cfg = AutoBuyConfig.cfg();
        boolean parsing = AutoBuyEngine.INSTANCE.parser.isActive();

        // Action buttons right-aligned: [AutoBuy ON/OFF] [Парсер] [Вкл все] [Выкл все]
        float gap = w < 300.0f ? 2.5f : 4.0f;
        float scale = w < 300.0f ? Math.max(0.72f, (w - 86.0f) / 222.0f) : 1.0f;
        float disW = 48.0f * scale;
        float enW = 46.0f * scale;
        float parseW = 54.0f * scale;
        float abW = 62.0f * scale;

        float disX = x + w - disW;
        float enX = disX - gap - enW;
        float parseX = enX - gap - parseW;
        float abX = parseX - gap - abW;

        drawActionButton(context, disX, y + 1.0f, disW, h - 2.0f, "Выкл все", false,
                isInside(mouseX, mouseY, disX, y + 1.0f, disW, h - 2.0f), 0xFFEF4444, alpha);
        drawActionButton(context, enX, y + 1.0f, enW, h - 2.0f, "Вкл все", false,
                isInside(mouseX, mouseY, enX, y + 1.0f, enW, h - 2.0f), accent, alpha);
        drawActionButton(context, parseX, y + 1.0f, parseW, h - 2.0f, parsing ? "Стоп" : "Парсер", parsing,
                isInside(mouseX, mouseY, parseX, y + 1.0f, parseW, h - 2.0f), 0xFFF59E0B, alpha);
        drawActionButton(context, abX, y + 1.0f, abW, h - 2.0f, cfg.enabled ? "AutoBuy ON" : "AutoBuy OFF",
                cfg.enabled, isInside(mouseX, mouseY, abX, y + 1.0f, abW, h - 2.0f), SystemTheme.SUCCESS, alpha);

        // Search input box on left
        float searchW = Math.max(40.0f, abX - gap - x);
        boolean sHov = isInside(mouseX, mouseY, x, y + 1.0f, searchW, h - 2.0f);
        Render2DHelper.drawRoundedRectFloat(context, x, y + 1.0f, searchW, h - 2.0f, 5.0f,
                SystemTheme.fade(searchFocused ? SystemTheme.elevated() : (sHov ? SystemTheme.surface() : SystemTheme.bg()), alpha));
        Render2DHelper.drawRoundedOutlineFloat(context, x, y + 1.0f, searchW, h - 2.0f, 5.0f, 0.9f,
                searchFocused ? ColorUtils.withAlphaFactor(accent, alpha) : SystemTheme.fade(SystemTheme.border(), alpha));

        String caret = searchFocused && ((System.currentTimeMillis() / 450L) % 2 == 0) ? "|" : "";
        String shownText = searchQuery.isEmpty() && !searchFocused ? "Поиск предмета..." : searchQuery + caret;
        int txtCol = searchQuery.isEmpty() && !searchFocused ? SystemTheme.mutedFg() : SystemTheme.foreground();
        Render2DHelper.drawScaledText(context, Render2DHelper.trimToWidth(shownText, 0.68f, searchW - 12.0f),
                x + 6.0f, y + 7.5f, SystemTheme.fade(txtCol, alpha), 0.68f, false);
    }

    private void drawFilterAndPresetRow(GuiGraphicsExtractor context, float x, float y, float w, float h,
                                        int mouseX, int mouseY, float alpha) {
        int accent = ThemeManager.getInstance().getAccentColor(dev.opticumeclient.client.render.ThemeShimmerScope.GUI_ACCENTS, 0);
        boolean compactRows = isCompactPresetRows(w);
        float row1H = 18.0f;

        // Filter segmented bar on left
        FilterMode[] modes = FilterMode.values();
        float segW = compactRows ? 31.0f : 33.0f;
        float barW = segW * modes.length + 4.0f;
        Render2DHelper.drawRoundedRectFloat(context, x, y, barW, row1H, 4.5f,
                SystemTheme.fade(SystemTheme.bg(), alpha));
        Render2DHelper.drawRoundedOutlineFloat(context, x, y, barW, row1H, 4.5f, 0.8f,
                SystemTheme.fade(SystemTheme.border(), alpha * 0.7f));
        for (FilterMode mode : modes) {
            float sx = x + 2.0f + mode.ordinal() * segW;
            boolean active = filter == mode;
            boolean hov = isInside(mouseX, mouseY, sx, y + 2.0f, segW, row1H - 4.0f);
            if (active || hov) {
                Render2DHelper.drawRoundedRectFloat(context, sx, y + 2.0f, segW, row1H - 4.0f, 3.5f,
                        active ? ColorUtils.withAlpha(accent, Math.round(52 * alpha))
                                : SystemTheme.fade(SystemTheme.elevated(), alpha * 0.6f));
            }
            float tw = Render2DHelper.getTextWidth(mode.label, 0.60f);
            Render2DHelper.drawScaledText(context, mode.label, sx + (segW - tw) * 0.5f, y + 6.0f,
                    ColorUtils.withAlphaFactor(active ? accent : (hov ? SystemTheme.foreground() : SystemTheme.mutedFg()), alpha),
                    0.60f, false);
        }

        boolean hasUndo = AutoBuyConfigManager.getInstance().hasUndoSnapshot();
        AutoBuyPresets.Preset[] presets = AutoBuyPresets.Preset.values();

        if (compactRows) {
            // Undo button on right of Filter row
            if (hasUndo) {
                float undoW = 48.0f;
                float undoX = x + w - undoW;
                boolean uHov = isInside(mouseX, mouseY, undoX, y, undoW, row1H);
                drawActionButton(context, undoX, y, undoW, row1H, "<- Откат", false, uHov, SystemTheme.WARNING, alpha);
            }
            // Second row: evenly distributed presets
            float pY = y + row1H + 3.0f;
            float pH = 16.0f;
            float pGap = 3.0f;
            float pw = (w - pGap * (presets.length - 1)) / presets.length;
            for (int i = 0; i < presets.length; i++) {
                AutoBuyPresets.Preset p = presets[i];
                float px = x + i * (pw + pGap);
                boolean hov = isInside(mouseX, mouseY, px, pY, pw, pH);
                drawActionButton(context, px, pY, pw, pH, p.label, false, hov,
                        p == AutoBuyPresets.Preset.CLEAR ? 0xFFEF4444 : accent, alpha);
            }
        } else {
            // Single row: presets + optional [Undo] on right
            float px = x + w;
            if (hasUndo) {
                float undoW = 34.0f;
                px -= undoW;
                boolean uHov = isInside(mouseX, mouseY, px, y, undoW, row1H);
                drawActionButton(context, px, y, undoW, row1H, "Undo", false, uHov, SystemTheme.WARNING, alpha);
                px -= 4.0f;
            }
            for (int i = presets.length - 1; i >= 0; i--) {
                AutoBuyPresets.Preset p = presets[i];
                float pw = Math.max(38.0f, Render2DHelper.getTextWidth(p.label, 0.58f) + 10.0f);
                px -= pw;
                boolean hov = isInside(mouseX, mouseY, px, y, pw, row1H);
                drawActionButton(context, px, y, pw, row1H, p.label, false, hov,
                        p == AutoBuyPresets.Preset.CLEAR ? 0xFFEF4444 : accent, alpha);
                px -= 4.0f;
            }
        }
    }

    private void drawGrid(GuiGraphicsExtractor context, float dt, float x, float y, float w, float h,
                          int mouseX, int mouseY, float alpha) {
        int cols = w >= 320.0f ? 3 : 2;
        float gap = 6.0f;
        float cardW = (w - gap * (cols - 1)) / cols;
        float cardH = 54.0f;

        int rows = (shown.size() + cols - 1) / cols;
        float contentH = Math.max(0.0f, rows * (cardH + gap) - gap);
        maxScroll = Math.max(0.0f, contentH - h);
        targetScroll = Mth.clamp(targetScroll, 0.0f, maxScroll);
        scroll = Mth.clamp(scroll, 0.0f, maxScroll);

        if (shown.isEmpty()) {
            Render2DHelper.drawCenteredText(context,
                    searchQuery.isEmpty() ? "В этом разделе пусто" : "Ничего не найдено",
                    x + w * 0.5f, y + h * 0.42f, SystemTheme.fade(SystemTheme.mutedFg(), alpha), false);
            return;
        }

        context.enableScissor(Math.round(x - 1.0f), Math.round(y), Math.round(x + w + 2.0f), Math.round(y + h));
        try {
            boolean live = isInside(mouseX, mouseY, x, y, w, h);
            for (int i = 0; i < shown.size(); i++) {
                int col = i % cols;
                int row = i / cols;
                float cx = x + col * (cardW + gap);
                float cy = y + row * (cardH + gap) - scroll;
                if (cy + cardH < y || cy > y + h) continue;
                drawCard(context, dt, shown.get(i), cx, cy, cardW, cardH, live, mouseX, mouseY, alpha);
            }
        } finally {
            context.disableScissor();
        }

        if (maxScroll > 1.0f) {
            float trackH = Math.max(20.0f, h - 8.0f);
            float thumbH = Math.max(18.0f, trackH * (h / (h + maxScroll)));
            float thumbY = y + 4.0f + (scroll / maxScroll) * (trackH - thumbH);
            Render2DHelper.drawRoundedRectFloat(context, x + w - 2.0f, thumbY, 2.5f, thumbH, 1.2f,
                    SystemTheme.fade(SystemTheme.border(), alpha));
        }
    }

    private void drawCard(GuiGraphicsExtractor context, float dt, ItemEntry item,
                          float cx, float cy, float cw, float ch,
                          boolean live, int mouseX, int mouseY, float alpha) {
        int accent = ThemeManager.getInstance().getAccentColor(dev.opticumeclient.client.render.ThemeShimmerScope.GUI_ACCENTS, 0);
        // [0] hover, [1] enabled, [2] marqueeOffset, [3] hoverTime
        float[] anim = anims.computeIfAbsent(item, k -> new float[]{0f, item.enabled ? 1f : 0f, 0f, 0f});
        boolean hovered = live && isInside(mouseX, mouseY, cx, cy, cw, ch);
        anim[0] += ((hovered ? 1.0f : 0.0f) - anim[0]) * (1.0f - (float) Math.exp(-15.0f * dt));
        anim[1] += ((item.enabled ? 1.0f : 0.0f) - anim[1]) * (1.0f - (float) Math.exp(-15.0f * dt));

        int baseBg = ColorUtils.interpolateColor(SystemTheme.surface(), SystemTheme.elevated(), anim[0] * 0.7f);
        if (anim[1] > 0.02f) {
            baseBg = ColorUtils.interpolateColor(baseBg, ColorUtils.withAlpha(accent, 42), anim[1] * 0.35f);
        }
        Render2DHelper.drawRoundedRectFloat(context, cx, cy, cw, ch, 5.5f, SystemTheme.fade(baseBg, alpha));
        Render2DHelper.drawRoundedOutlineFloat(context, cx, cy, cw, ch, 5.5f, 0.85f,
                item.enabled ? ColorUtils.withAlphaFactor(accent, alpha * (0.45f + 0.45f * anim[1]))
                        : SystemTheme.fade(SystemTheme.border(), alpha * 0.7f));

        float pad = 6.0f;
        float slotSize = 20.0f;
        float sx = cx + pad;
        float sy = cy + pad;
        Render2DHelper.drawRoundedRectFloat(context, sx, sy, slotSize, slotSize, 4.0f,
                item.enabled ? ColorUtils.withAlpha(accent, Math.round(32 * alpha))
                        : SystemTheme.fade(SystemTheme.bg(), alpha));
        drawScaledItem(context, getStack(item), sx + 3.0f, sy + 3.0f, 14.0f);

        // Toggle switch on top-right
        float togW = 16.0f;
        float togH = 9.0f;
        float tx = cx + cw - pad - togW;
        float ty = sy + 2.0f;
        Render2DHelper.drawRoundedRectFloat(context, tx, ty, togW, togH, 4.5f,
                item.enabled ? ColorUtils.withAlphaFactor(accent, alpha)
                        : SystemTheme.fade(SystemTheme.border(), alpha));
        float knobX = tx + 1.5f + anim[1] * (togW - 9.0f);
        Render2DHelper.drawRoundedRectFloat(context, knobX, ty + 1.5f, 6.0f, 6.0f, 3.0f,
                SystemTheme.fade(0xFFFFFFFF, alpha));

        float actionReserved = 0.0f;
        if (item.userAdded) {
            float btnS = 10.0f;
            float delX = tx - 3.0f - btnS;
            float editX = delX - 2.0f - btnS;
            boolean delHov = live && isInside(mouseX, mouseY, delX, sy + 1.0f, btnS, btnS);
            boolean editHov = live && isInside(mouseX, mouseY, editX, sy + 1.0f, btnS, btnS);
            Render2DHelper.drawRoundedRectFloat(context, editX, sy + 1.0f, btnS, btnS, 2.5f,
                    SystemTheme.fade(editHov ? SystemTheme.elevated() : SystemTheme.bg(), alpha));
            Render2DHelper.drawScaledText(context, "✎", editX + 2.0f, sy + 2.5f,
                    ColorUtils.withAlphaFactor(editHov ? accent : SystemTheme.mutedFg(), alpha), 0.56f, false);
            Render2DHelper.drawRoundedRectFloat(context, delX, sy + 1.0f, btnS, btnS, 2.5f,
                    SystemTheme.fade(delHov ? ColorUtils.withAlpha(SystemTheme.DANGER, 60) : SystemTheme.bg(), alpha));
            Render2DHelper.drawScaledText(context, "×", delX + 2.5f, sy + 2.0f,
                    ColorUtils.withAlphaFactor(delHov ? SystemTheme.DANGER : SystemTheme.mutedFg(), alpha), 0.62f, false);
            actionReserved = btnS * 2.0f + 7.0f;
        }

        // Name (with tier shimmer) + market price
        float textX = sx + slotSize + 6.0f;
        float textMaxW = Math.max(16.0f, tx - actionReserved - textX - 4.0f);
        String name = item.displayName != null && !item.displayName.isBlank() ? item.displayName : item.itemId;
        if (name == null) name = "Предмет";

        drawItemTitle(context, dt, name, anim, hovered, textX, sy + 2.0f, textMaxW,
                SystemTheme.fade(item.enabled ? accent : SystemTheme.foreground(), alpha), alpha);

        boolean hasMarket = item.marketPrice > 0L;
        String marketStr = hasMarket ? "Рынок " + formatPrice(item.marketPrice) + "$" : "Рынок —";
        int marketCol = hasMarket ? 0xFF6EC882 : SystemTheme.mutedFg();
        Render2DHelper.drawScaledText(context, Render2DHelper.trimToWidth(marketStr, 0.56f, textMaxW),
                textX, sy + 12.0f, ColorUtils.withAlphaFactor(marketCol, alpha), 0.56f, false);

        // Bottom row: [Price Field] [+50k] [0]
        float fy = cy + ch - pad - 15.0f;
        float fh = 15.0f;
        float zeroW = 16.0f;
        float plusW = 28.0f;
        float zeroX = cx + cw - pad - zeroW;
        float plusX = zeroX - 3.0f - plusW;
        float fieldX = cx + pad;
        float fieldW = Math.max(30.0f, plusX - 3.0f - fieldX);

        boolean editing = editingItem == item;
        Render2DHelper.drawRoundedRectFloat(context, fieldX, fy, fieldW, fh, 3.5f,
                editing ? ColorUtils.withAlpha(accent, Math.round(48 * alpha))
                        : SystemTheme.fade(SystemTheme.bg(), alpha));
        Render2DHelper.drawRoundedOutlineFloat(context, fieldX, fy, fieldW, fh, 3.5f, 0.7f,
                editing ? ColorUtils.withAlphaFactor(accent, alpha)
                        : SystemTheme.fade(SystemTheme.border(), alpha * 0.7f));

        String priceText;
        int priceCol;
        if (editing) {
            priceText = (priceBuffer.isEmpty() ? "" : formatPrice(Long.parseLong(priceBuffer)))
                    + ((System.currentTimeMillis() / 450L) % 2 == 0 ? "|" : "");
            priceCol = SystemTheme.foreground();
        } else if (item.maxUnitPrice > 0L) {
            priceText = "до " + formatPrice(item.maxUnitPrice) + "$";
            priceCol = SystemTheme.foreground();
        } else {
            priceText = "Любая цена";
            priceCol = SystemTheme.mutedFg();
        }
        Render2DHelper.drawScaledText(context, Render2DHelper.trimToWidth(priceText, 0.58f, fieldW - 8.0f),
                fieldX + 4.0f, fy + 4.5f, SystemTheme.fade(priceCol, alpha), 0.58f, false);

        boolean pHov = live && isInside(mouseX, mouseY, plusX, fy, plusW, fh);
        drawActionButton(context, plusX, fy, plusW, fh, "+50k", false, pHov, accent, alpha);

        boolean zHov = live && isInside(mouseX, mouseY, zeroX, fy, zeroW, fh);
        drawActionButton(context, zeroX, fy, zeroW, fh, "0", false, zHov, 0xFFEF4444, alpha);
    }

    private void drawItemTitle(GuiGraphicsExtractor context, float dt, String name, float[] anim, boolean hovered,
                               float nx, float ny, float maxW, int color, float alpha) {
        float fullW = Render2DHelper.getTextWidth(name, 0.66f);
        anim[3] = hovered ? anim[3] + dt : 0.0f;
        if (fullW <= maxW) {
            anim[2] = 0.0f;
            drawRichTierText(context, name, nx, ny, 0.66f, color, alpha);
            return;
        }
        float loop = fullW + 14.0f;
        if (hovered && anim[3] > MARQUEE_DELAY) {
            anim[2] = (anim[2] + MARQUEE_SPEED * dt) % loop;
        } else if (anim[2] > 0.0f) {
            anim[2] = Math.max(0.0f, anim[2] - MARQUEE_SPEED * 2.5f * dt);
        }

        if (anim[2] <= 0.1f) {
            drawRichTierText(context, Render2DHelper.trimToWidth(name, 0.66f, maxW), nx, ny, 0.66f, color, alpha);
            return;
        }

        context.enableScissor(Math.round(nx), Math.round(ny - 2.0f), Math.round(nx + maxW), Math.round(ny + 11.0f));
        try {
            drawRichTierText(context, name, nx - anim[2], ny, 0.66f, color, alpha);
            drawRichTierText(context, name, nx - anim[2] + loop, ny, 0.66f, color, alpha);
        } finally {
            context.disableScissor();
        }
    }

    private static void drawRichTierText(GuiGraphicsExtractor context, String value, float tx, float ty,
                                         float scale, int baseColor, float alpha) {
        String upper = value.toUpperCase(Locale.ROOT);
        int at = -1;
        Tier tier = null;
        for (Tier t : Tier.values()) {
            int idx = upper.indexOf(t.name());
            if (idx >= 0 && (at < 0 || idx < at)) {
                at = idx;
                tier = t;
            }
        }
        if (tier == null) {
            Render2DHelper.drawScaledText(context, value, tx, ty, baseColor, scale, false);
            return;
        }
        int end = at + tier.name().length();
        String before = value.substring(0, at);
        String word = value.substring(at, end);
        String after = value.substring(end);
        if (!before.isEmpty()) {
            Render2DHelper.drawScaledText(context, before, tx, ty, baseColor, scale, false);
            tx += Render2DHelper.getTextWidth(before, scale);
        }
        float pulse = (float) ((Math.sin(System.currentTimeMillis() / 420.0) + 1.0) * 0.5);
        int tierCol = ColorUtils.interpolateColor(tier.dark, tier.bright, 0.35f + 0.65f * pulse);
        Render2DHelper.drawScaledText(context, word, tx, ty, ColorUtils.withAlphaFactor(tierCol, alpha), scale, false);
        tx += Render2DHelper.getTextWidth(word, scale);
        if (!after.isEmpty()) {
            drawRichTierText(context, after, tx, ty, scale, baseColor, alpha);
        }
    }

    private static void drawActionButton(GuiGraphicsExtractor context, float x, float y, float w, float h,
                                         String label, boolean active, boolean hovered, int accentColor, float alpha) {
        int bg = active ? ColorUtils.withAlpha(accentColor, 46)
                : (hovered ? SystemTheme.elevated() : SystemTheme.bg());
        Render2DHelper.drawRoundedRectFloat(context, x, y, w, h, 4.0f, SystemTheme.fade(bg, alpha));
        Render2DHelper.drawRoundedOutlineFloat(context, x, y, w, h, 4.0f, 0.75f,
                (active || hovered) ? ColorUtils.withAlphaFactor(accentColor, alpha * 0.8f)
                        : SystemTheme.fade(SystemTheme.border(), alpha * 0.7f));
        String shown = Render2DHelper.trimToWidth(label, 0.58f, Math.max(8.0f, w - 6.0f));
        float tw = Render2DHelper.getTextWidth(shown, 0.58f);
        int txtCol = active ? accentColor : (hovered ? SystemTheme.foreground() : SystemTheme.mutedFg());
        Render2DHelper.drawScaledText(context, shown, x + (w - tw) * 0.5f, y + (h - 6.0f) * 0.5f,
                ColorUtils.withAlphaFactor(txtCol, alpha), 0.58f, false);
    }

    public boolean mouseClicked(double mx, double my, int button) {
        return mouseClicked(mx, my, button, lastHost);
    }

    public boolean mouseClicked(double mx, double my, int button, ClickGuiScreen host) {
        if (host != null) {
            this.lastHost = host;
        }
        if (button != 0 && button != 1) return false;
        refresh();
        ensureCollected();

        float pad = 8.0f;
        float ix = lastX + pad;
        float iy = lastY + pad;
        float iw = lastW - pad * 2.0f;
        float ih = lastH - pad * 2.0f;
        float sideW = Math.min(130.0f, Math.max(108.0f, iw * 0.24f));
        float mainX = ix + sideW + 8.0f;
        float mainW = ix + iw - mainX;

        // Sidebar profile & add item buttons
        float profH = 20.0f;
        if (isInside(mx, my, ix, iy, sideW, profH)) {
            unfocus();
            configsModal.open(() -> {
                viewDirty = true;
                resetScroll();
            });
            return true;
        }
        float addY = iy + profH + 3.0f;
        float addH = 17.0f;
        if (isInside(mx, my, ix, addY, sideW, addH)) {
            unfocus();
            itemPickerModal.openAdd(() -> {
                viewDirty = true;
                resetScroll();
            });
            return true;
        }

        // Sidebar section clicks
        float secStartY = addY + addH + 5.0f;
        float boxH = 44.0f;
        float by = iy + ih - boxH;
        float availSecH = Math.max(40.0f, by - 4.0f - secStartY);
        List<Section> sections = visibleSections();
        float rowGap = 2.0f;
        float rowH = sections.isEmpty() ? 16.0f
                : Math.min(17.0f, Math.max(13.0f, (availSecH - Math.max(0, sections.size() - 1) * rowGap) / sections.size()));
        for (int i = 0; i < sections.size(); i++) {
            float ry = secStartY + i * (rowH + rowGap);
            if (ry + rowH > by - 2.0f) break;
            if (isInside(mx, my, ix, ry, sideW, rowH)) {
                unfocus();
                if (section != sections.get(i)) {
                    section = sections.get(i);
                    viewDirty = true;
                    resetScroll();
                }
                return true;
            }
        }

        // Toolbar clicks
        float topBarH = 22.0f;
        float gap = mainW < 300.0f ? 2.5f : 4.0f;
        float scale = mainW < 300.0f ? Math.max(0.72f, (mainW - 86.0f) / 222.0f) : 1.0f;
        float disW = 48.0f * scale;
        float enW = 46.0f * scale;
        float parseW = 54.0f * scale;
        float abW = 62.0f * scale;
        float disX = mainX + mainW - disW;
        float enX = disX - gap - enW;
        float parseX = enX - gap - parseW;
        float abX = parseX - gap - abW;
        float searchW = Math.max(40.0f, abX - gap - mainX);

        if (isInside(mx, my, disX, iy + 1.0f, disW, topBarH - 2.0f)) {
            setAllShown(false);
            return true;
        }
        if (isInside(mx, my, enX, iy + 1.0f, enW, topBarH - 2.0f)) {
            setAllShown(true);
            return true;
        }
        if (isInside(mx, my, parseX, iy + 1.0f, parseW, topBarH - 2.0f)) {
            unfocus();
            if (AutoBuyEngine.INSTANCE.parser.isActive()) AutoBuyEngine.INSTANCE.parser.stop();
            else AutoBuyEngine.INSTANCE.parser.start();
            return true;
        }
        if (isInside(mx, my, abX, iy + 1.0f, abW, topBarH - 2.0f)) {
            unfocus();
            AutoBuyConfig cfg = AutoBuyConfig.cfg();
            cfg.enabled = !cfg.enabled;
            AutoBuyModule mod = AutoBuyModule.getInstance();
            if (mod != null) mod.setEnabled(cfg.enabled);
            AutoBuyConfig.save();
            return true;
        }
        if (isInside(mx, my, mainX, iy + 1.0f, searchW, topBarH - 2.0f)) {
            stopEditing();
            if (button == 1 && !searchQuery.isEmpty()) {
                searchQuery = "";
                viewDirty = true;
            }
            searchFocused = true;
            return true;
        }

        // Filter & preset row
        float secBarY = iy + topBarH + 5.0f;
        boolean compactRows = isCompactPresetRows(mainW);
        float secBarH = compactRows ? 37.0f : 18.0f;
        float row1H = 18.0f;
        float segW = compactRows ? 31.0f : 33.0f;
        for (FilterMode mode : FilterMode.values()) {
            float sx = mainX + 2.0f + mode.ordinal() * segW;
            if (isInside(mx, my, sx, secBarY + 2.0f, segW, row1H - 4.0f)) {
                unfocus();
                if (filter != mode) {
                    filter = mode;
                    viewDirty = true;
                }
                resetScroll();
                return true;
            }
        }

        boolean hasUndo = AutoBuyConfigManager.getInstance().hasUndoSnapshot();
        AutoBuyPresets.Preset[] presets = AutoBuyPresets.Preset.values();
        if (compactRows) {
            if (hasUndo) {
                float undoW = 48.0f;
                float undoX = mainX + mainW - undoW;
                if (isInside(mx, my, undoX, secBarY, undoW, row1H)) {
                    unfocus();
                    if (AutoBuyConfigManager.getInstance().restoreUndoSnapshot()) {
                        viewDirty = true;
                        resetScroll();
                        notifyHost(host, "Откат AutoBuy выполнен");
                    }
                    return true;
                }
            }
            float pY = secBarY + row1H + 3.0f;
            float pH = 16.0f;
            float pGap = 3.0f;
            float pw = (mainW - pGap * (presets.length - 1)) / presets.length;
            for (int i = 0; i < presets.length; i++) {
                AutoBuyPresets.Preset p = presets[i];
                float px = mainX + i * (pw + pGap);
                if (isInside(mx, my, px, pY, pw, pH)) {
                    unfocus();
                    presetConfirmModal.open(p, () -> {
                        viewDirty = true;
                        resetScroll();
                    });
                    return true;
                }
            }
        } else {
            float px = mainX + mainW;
            if (hasUndo) {
                float undoW = 34.0f;
                px -= undoW;
                if (isInside(mx, my, px, secBarY, undoW, row1H)) {
                    unfocus();
                    if (AutoBuyConfigManager.getInstance().restoreUndoSnapshot()) {
                        viewDirty = true;
                        resetScroll();
                        notifyHost(host, "Откат AutoBuy выполнен");
                    }
                    return true;
                }
                px -= 4.0f;
            }
            for (int i = presets.length - 1; i >= 0; i--) {
                AutoBuyPresets.Preset p = presets[i];
                float pw = Math.max(38.0f, Render2DHelper.getTextWidth(p.label, 0.58f) + 10.0f);
                px -= pw;
                if (isInside(mx, my, px, secBarY, pw, row1H)) {
                    unfocus();
                    presetConfirmModal.open(p, () -> {
                        viewDirty = true;
                        resetScroll();
                    });
                    return true;
                }
                px -= 4.0f;
            }
        }

        // Cards grid clicks
        float listY = secBarY + secBarH + 6.0f;
        float listH = Math.max(40.0f, iy + lastH - pad * 2.0f - listY);
        int cols = mainW >= 320.0f ? 3 : 2;
        float cardGap = 6.0f;
        float cardW = (mainW - cardGap * (cols - 1)) / cols;
        float cardH = 54.0f;

        if (isInside(mx, my, mainX, listY, mainW, listH)) {
            for (int i = 0; i < shown.size(); i++) {
                float cx = mainX + (i % cols) * (cardW + cardGap);
                float cy = listY + (i / cols) * (cardH + cardGap) - scroll;
                if (!isInside(mx, my, cx, cy, cardW, cardH)) continue;

                ItemEntry entry = shown.get(i);
                float cardPad = 6.0f;
                float fy = cy + cardH - cardPad - 15.0f;
                float fh = 15.0f;
                float zeroW = 16.0f;
                float plusW = 28.0f;
                float zeroX = cx + cardW - cardPad - zeroW;
                float plusX = zeroX - 3.0f - plusW;
                float fieldX = cx + cardPad;
                float fieldW = Math.max(30.0f, plusX - 3.0f - fieldX);

                if (isInside(mx, my, fieldX, fy, fieldW, fh)) {
                    unfocus();
                    if (button == 1) {
                        entry.maxUnitPrice = 0L;
                        AutoBuyConfig.save();
                    } else {
                        startEditing(entry);
                    }
                    return true;
                }
                if (isInside(mx, my, plusX, fy, plusW, fh)) {
                    unfocus();
                    long step = button == 1 ? -PRICE_STEP : PRICE_STEP;
                    entry.maxUnitPrice = Math.max(0L, entry.maxUnitPrice + step);
                    AutoBuyConfig.save();
                    return true;
                }
                if (isInside(mx, my, zeroX, fy, zeroW, fh)) {
                    unfocus();
                    entry.maxUnitPrice = 0L;
                    AutoBuyConfig.save();
                    return true;
                }
                if (entry.userAdded) {
                    float sy = cy + cardPad;
                    float togW = 16.0f;
                    float tx = cx + cardW - cardPad - togW;
                    float btnS = 10.0f;
                    float delX = tx - 3.0f - btnS;
                    float editX = delX - 2.0f - btnS;
                    if (isInside(mx, my, delX, sy + 1.0f, btnS, btnS)) {
                        unfocus();
                        AutoBuyConfig.cfg().removeUserEntry(entry.ensureEntryId());
                        viewDirty = true;
                        notifyHost(host, "Предмет удалён");
                        return true;
                    }
                    if (isInside(mx, my, editX, sy + 1.0f, btnS, btnS)) {
                        unfocus();
                        itemPickerModal.openEdit(entry, () -> viewDirty = true);
                        return true;
                    }
                }
                if (my < fy) {
                    unfocus();
                    entry.enabled = !entry.enabled;
                    viewDirty = true;
                    AutoBuyConfig.save();
                    return true;
                }
                return true;
            }
        }

        unfocus();
        return false;
    }

    public boolean mouseScrolled(double verticalAmount) {
        if (hasOpenModal()) {
            return mouseScrolledOverlay(verticalAmount);
        }
        targetScroll = Mth.clamp(targetScroll - (float) (verticalAmount * 28.0), 0.0f, maxScroll);
        return true;
    }

    public boolean keyPressed(KeyEvent input, ClickGuiScreen host) {
        if (host != null) {
            this.lastHost = host;
        }
        if (itemPickerModal.isOpen()) {
            return itemPickerModal.keyPressed(input, host);
        }
        if (configsModal.isOpen()) {
            return configsModal.keyPressed(input, host);
        }
        if (presetConfirmModal.isOpen()) {
            return presetConfirmModal.keyPressed(input.key(), host);
        }
        return keyPressed(input.key());
    }

    public boolean keyPressed(int key) {
        if (itemPickerModal.isOpen()) {
            return itemPickerModal.keyPressed(new KeyEvent(key, 0, 0), lastHost);
        }
        if (configsModal.isOpen()) {
            return configsModal.keyPressed(new KeyEvent(key, 0, 0), lastHost);
        }
        if (presetConfirmModal.isOpen()) {
            return presetConfirmModal.keyPressed(key, lastHost);
        }
        if (searchFocused) {
            if (key == InputConstants.KEY_BACKSPACE && !searchQuery.isEmpty()) {
                searchQuery = searchQuery.substring(0, searchQuery.length() - 1);
                viewDirty = true;
                resetScroll();
                return true;
            }
            if (key == InputConstants.KEY_ESCAPE || key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER) {
                searchFocused = false;
                return true;
            }
            return true;
        }

        if (editingItem == null) return false;
        if (key == InputConstants.KEY_BACKSPACE) {
            if (!priceBuffer.isEmpty()) {
                priceBuffer = priceBuffer.substring(0, priceBuffer.length() - 1);
                commitPrice();
            }
        } else if (key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER || key == InputConstants.KEY_ESCAPE) {
            stopEditing();
        }
        return true;
    }

    public boolean charTyped(String ch) {
        if (ch == null || ch.isEmpty()) return false;
        if (itemPickerModal.isOpen()) {
            return itemPickerModal.charTyped(ch);
        }
        if (configsModal.isOpen()) {
            return configsModal.charTyped(ch);
        }
        if (presetConfirmModal.isOpen()) {
            return true;
        }
        if (searchFocused) {
            char c = ch.charAt(0);
            if (c >= ' ' && c != 127 && searchQuery.length() < 40) {
                searchQuery += c;
                viewDirty = true;
                resetScroll();
            }
            return true;
        }
        if (editingItem == null) return false;
        char chr = ch.charAt(0);
        if (chr >= '0' && chr <= '9') {
            if (priceBuffer.length() < 12) {
                priceBuffer = priceBuffer.isEmpty() && chr == '0' ? "" : priceBuffer + chr;
                commitPrice();
            }
        } else if (chr == 'k' || chr == 'K' || chr == 'к' || chr == 'К') {
            multiplyPrice(1000L);
        } else if (chr == 'm' || chr == 'M' || chr == 'м' || chr == 'М') {
            multiplyPrice(1_000_000L);
        }
        return true;
    }

    private void ensureCollected() {
        AutoBuyConfig cfg = AutoBuyConfig.cfg();
        long rev = AutoBuyConfig.getRevision();
        if (!viewDirty
                && rev == lastConfigRevision
                && cfg.entries == lastEntriesRef
                && section == lastCollectedSection
                && filter == lastCollectedFilter
                && Objects.equals(searchQuery, lastCollectedQuery)) {
            return;
        }
        collect(cfg, rev);
    }

    private void collect(AutoBuyConfig cfg, long rev) {
        shown.clear();
        counts.clear();
        cachedVisibleSections.clear();
        Section[] allSections = Section.values();
        int[] sectionCounts = new int[allSections.length];
        int[] sectionTotals = new int[allSections.length];
        int totalEntries = 0;
        int enabledEntries = 0;

        String q = searchQuery.trim().toLowerCase(Locale.ROOT);
        for (ItemEntry e : cfg.entries) {
            if (e == null) continue;
            totalEntries++;
            if (e.enabled) enabledEntries++;
            Section s = Section.of(e);
            sectionTotals[s.ordinal()]++;

            if (!matchesQuery(e, q) || !matchesFilter(e)) continue;
            sectionCounts[Section.ALL.ordinal()]++;
            sectionCounts[s.ordinal()]++;
            if (section == Section.ALL || section == s) shown.add(e);
        }

        for (Section s : allSections) {
            int cnt = sectionCounts[s.ordinal()];
            counts.put(s, cnt);
            cachedSectionCountStrings[s.ordinal()] = String.valueOf(cnt);
            if (s == Section.ALL || sectionTotals[s.ordinal()] > 0 || s == section) {
                cachedVisibleSections.add(s);
            }
        }
        cachedTotalEntries = totalEntries;
        cachedEnabledEntries = enabledEntries;
        cachedActiveFrac = enabledEntries + " / " + totalEntries;

        lastConfigRevision = rev;
        lastEntriesRef = cfg.entries;
        lastCollectedSection = section;
        lastCollectedFilter = filter;
        lastCollectedQuery = searchQuery;
        viewDirty = false;
    }

    private List<Section> visibleSections() {
        return cachedVisibleSections;
    }

    private static boolean matchesQuery(ItemEntry e, String q) {
        if (q.isEmpty()) return true;
        return (e.displayName != null && e.displayName.toLowerCase(Locale.ROOT).contains(q))
                || (e.itemId != null && e.itemId.toLowerCase(Locale.ROOT).contains(q))
                || (e.searchQuery != null && e.searchQuery.toLowerCase(Locale.ROOT).contains(q))
                || (e.loreKeyword != null && e.loreKeyword.toLowerCase(Locale.ROOT).contains(q));
    }

    private boolean matchesFilter(ItemEntry e) {
        return switch (filter) {
            case ALL -> true;
            case ENABLED -> e.enabled;
            case DISABLED -> !e.enabled;
            case MINE -> e.userAdded;
        };
    }

    private static void notifyHost(ClickGuiScreen host, String msg) {
        if (host != null) {
            host.showToast(msg);
        } else {
            ChatUtils.sendClientMessage("§6[AutoBuy] §f" + msg);
        }
    }

    private void setAllShown(boolean enabled) {
        unfocus();
        for (ItemEntry e : new ArrayList<>(shown)) {
            e.enabled = enabled;
        }
        viewDirty = true;
        AutoBuyConfig.save();
    }

    private ItemStack getStack(ItemEntry entry) {
        if (entry == null) return ItemStack.EMPTY;
        String key = (entry.itemId != null ? entry.itemId : "") + "#" + entry.matchAnySword + "#" + entry.requireCustom;
        ItemStack cached = iconCache.get(key);
        if (cached != null && !cached.isEmpty()) return cached;
        try {
            ItemStack stack = new ItemStack(Items.CHEST);
            if (entry.matchAnySword) {
                stack = new ItemStack(Items.NETHERITE_SWORD);
            } else if (entry.itemId != null && !entry.itemId.isBlank()) {
                Identifier id = Identifier.tryParse(entry.itemId);
                if (id != null) {
                    Item item = BuiltInRegistries.ITEM.getValue(id);
                    if (item != Items.AIR) stack = new ItemStack(item);
                }
            }
            if (entry.requireCustom) {
                stack.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true);
            }
            iconCache.put(key, stack);
            return stack;
        } catch (Throwable ignored) {
            return ItemStack.EMPTY;
        }
    }

    private static void drawScaledItem(GuiGraphicsExtractor context, ItemStack stack, float x, float y, float size) {
        if (stack == null || stack.isEmpty()) return;
        Matrix3x2fStack pose = context.pose();
        float scale = size / 16.0f;
        pose.pushMatrix();
        try {
            pose.translate(x, y);
            pose.scale(scale, scale);
            try {
                context.fakeItem(stack, 0, 0);
            } catch (Throwable ignored) {
            }
        } finally {
            pose.popMatrix();
        }
    }

    private void startEditing(ItemEntry item) {
        this.editingItem = item;
        this.priceBuffer = item.maxUnitPrice > 0 ? String.valueOf(item.maxUnitPrice) : "";
    }

    private void stopEditing() {
        if (this.editingItem != null) {
            commitPrice();
            this.editingItem = null;
            this.priceBuffer = "";
            AutoBuyConfig.save();
        }
    }

    private void commitPrice() {
        if (this.editingItem != null) {
            try {
                long val = priceBuffer.isEmpty() ? 0L : Long.parseLong(priceBuffer);
                this.editingItem.maxUnitPrice = Math.max(0L, val);
                AutoBuyConfig.save();
            } catch (NumberFormatException ignored) {
            }
        }
    }

    private void multiplyPrice(long mult) {
        if (this.editingItem != null) {
            long cur = priceBuffer.isEmpty() ? 1L : Long.parseLong(priceBuffer);
            cur = Math.min(100_000_000_000L, cur * mult);
            this.priceBuffer = String.valueOf(cur);
            this.editingItem.maxUnitPrice = cur;
            AutoBuyConfig.save();
        }
    }

    private static String formatPrice(long v) {
        if (v <= 0L) return "0";
        StringBuilder sb = new StringBuilder(Long.toString(v));
        for (int i = sb.length() - 3; i > 0; i -= 3) {
            sb.insert(i, ' ');
        }
        return sb.toString();
    }

    private static boolean isInside(double mx, double my, float x, float y, float w, float h) {
        return mx >= x && mx <= x + w && my >= y && my <= y + h;
    }
}
