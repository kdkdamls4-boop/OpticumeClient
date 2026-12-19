package dev.opticumeclient.client.gui;

import com.mojang.blaze3d.platform.InputConstants;
import dev.opticumeclient.client.autobuy.AutoBuyConfig;
import dev.opticumeclient.client.autobuy.AutoBuyReport;
import dev.opticumeclient.client.autobuy.ItemEntry;
import dev.opticumeclient.client.autobuy.Marker;
import dev.opticumeclient.client.command.CommandFix;
import dev.opticumeclient.client.render.ColorUtils;
import dev.opticumeclient.client.render.Render2DHelper;
import dev.opticumeclient.client.render.ThemeManager;
import dev.opticumeclient.client.util.ChatUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import org.joml.Matrix3x2fStack;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Modal window for picking any item from {@link BuiltInRegistries#ITEM} or from the player's hand,
 * configuring price, name filter, lore keyword, stack count, durability, enchantments, and NBT/PBV markers.
 */
public final class AutoBuyItemPickerModal {
    private static final float MODAL_W = 414.0f;
    private static final float MODAL_H = 278.0f;
    private static final float ITEM_ROW_H = 20.0f;

    private record CatalogItem(String id, String displayName, String searchBlob, ItemStack icon) {
    }

    private record EnchantChoice(String id, String label) {
    }

    private enum FieldFocus {
        NONE, SEARCH, PRICE, NAME, LORE, MIN_COUNT, MAX_COUNT, DURABILITY
    }

    private static List<CatalogItem> catalogCache = null;

    private static final String[] FALLBACK_ENCHANT_IDS = {
            "minecraft:sharpness", "minecraft:smite", "minecraft:bane_of_arthropods", "minecraft:knockback",
            "minecraft:fire_aspect", "minecraft:looting", "minecraft:sweeping_edge",
            "minecraft:protection", "minecraft:fire_protection", "minecraft:feather_falling",
            "minecraft:blast_protection", "minecraft:projectile_protection", "minecraft:thorns",
            "minecraft:respiration", "minecraft:aqua_affinity", "minecraft:depth_strider",
            "minecraft:frost_walker", "minecraft:soul_speed", "minecraft:swift_sneak",
            "minecraft:efficiency", "minecraft:silk_touch", "minecraft:unbreaking", "minecraft:fortune",
            "minecraft:power", "minecraft:punch", "minecraft:flame", "minecraft:infinity",
            "minecraft:multishot", "minecraft:quick_charge", "minecraft:piercing",
            "minecraft:loyalty", "minecraft:impaling", "minecraft:riptide", "minecraft:channeling",
            "minecraft:density", "minecraft:breach", "minecraft:wind_burst", "minecraft:mending"
    };

    private boolean open = false;
    private float openAnim = 0.0f;
    private boolean editMode = false;
    private String editingEntryId = null;
    private Runnable onChanged = null;

    private String searchQuery = "";
    private final List<CatalogItem> filteredItems = new ArrayList<>();
    private float listScroll = 0.0f;
    private float listTargetScroll = 0.0f;
    private float listMaxScroll = 0.0f;

    private String selectedItemId = "minecraft:diamond";
    private ItemStack selectedIcon = new ItemStack(Items.DIAMOND);
    private String priceInput = "";
    private String nameInput = "";
    private boolean matchDisplayName = false;
    private String loreInput = "";
    private String minCountInput = "";
    private String maxCountInput = "";
    private String minDurabilityInput = "";
    private boolean requireCustom = false;
    private String potionEffect = null;
    private final List<Marker> markers = new ArrayList<>();
    private final Map<String, Integer> requiredEnchantments = new LinkedHashMap<>();

    private final List<EnchantChoice> enchantChoices = new ArrayList<>();
    private int enchantPickerIdx = 0;
    private int enchantPickerLevel = 1;

    private FieldFocus focus = FieldFocus.NONE;

    public boolean isOpen() {
        return open;
    }

    public boolean isVisible() {
        return open || openAnim > 0.01f;
    }

    public boolean isTyping() {
        return open && focus != FieldFocus.NONE;
    }

    public void openAdd(Runnable onChanged) {
        ensureCatalogBuilt();
        rebuildEnchantChoices();
        this.onChanged = onChanged;
        this.editMode = false;
        this.editingEntryId = null;
        this.searchQuery = "";
        this.selectedItemId = "minecraft:diamond";
        this.selectedIcon = new ItemStack(Items.DIAMOND);
        this.priceInput = "";
        this.nameInput = new ItemStack(Items.DIAMOND).getHoverName().getString();
        this.matchDisplayName = false;
        this.loreInput = "";
        this.minCountInput = "";
        this.maxCountInput = "";
        this.minDurabilityInput = "";
        this.requireCustom = false;
        this.potionEffect = null;
        this.markers.clear();
        this.requiredEnchantments.clear();
        this.enchantPickerIdx = 0;
        this.enchantPickerLevel = 1;
        this.focus = FieldFocus.SEARCH;
        this.listScroll = 0.0f;
        this.listTargetScroll = 0.0f;
        rebuildFiltered();
        this.open = true;
    }

    public void openEdit(ItemEntry existing, Runnable onChanged) {
        if (existing == null) {
            openAdd(onChanged);
            return;
        }
        ensureCatalogBuilt();
        rebuildEnchantChoices();
        this.onChanged = onChanged;
        this.editMode = true;
        this.editingEntryId = existing.ensureEntryId();
        this.searchQuery = "";
        this.selectedItemId = existing.itemId != null ? existing.itemId : "minecraft:diamond";
        this.selectedIcon = resolveIcon(this.selectedItemId);
        this.priceInput = existing.maxUnitPrice > 0L ? Long.toString(existing.maxUnitPrice) : "";
        this.nameInput = existing.displayName != null ? existing.displayName : "";
        this.matchDisplayName = existing.matchDisplayName;
        this.loreInput = existing.loreKeyword != null ? existing.loreKeyword : "";
        this.minCountInput = existing.minCount > 0 ? Integer.toString(existing.minCount) : "";
        this.maxCountInput = existing.maxCount > 0 ? Integer.toString(existing.maxCount) : "";
        this.minDurabilityInput = existing.minDurabilityPercent > 0 ? Integer.toString(existing.minDurabilityPercent) : "";
        this.requireCustom = existing.requireCustom;
        this.potionEffect = existing.potionEffect;
        this.markers.clear();
        if (existing.markers != null) {
            for (Marker m : existing.markers) {
                if (m != null) this.markers.add(new Marker(m.type, m.key, m.value));
            }
        }
        this.requiredEnchantments.clear();
        if (existing.requiredEnchantments != null) {
            this.requiredEnchantments.putAll(existing.requiredEnchantments);
        }
        this.enchantPickerIdx = 0;
        this.enchantPickerLevel = 1;
        this.focus = FieldFocus.PRICE;
        this.listScroll = 0.0f;
        this.listTargetScroll = 0.0f;
        rebuildFiltered();
        this.open = true;
    }

    public void close() {
        this.open = false;
        this.focus = FieldFocus.NONE;
    }

    public void update(float dt) {
        float target = open ? 1.0f : 0.0f;
        float safeDt = Math.min(0.05f, Math.max(0.0001f, dt));
        openAnim += (target - openAnim) * (1.0f - (float) Math.exp(-18.0f * safeDt));
        if (Math.abs(target - openAnim) < 0.002f) {
            openAnim = target;
        }
        listTargetScroll = SmoothScrollUtil.clampTarget(listTargetScroll, listMaxScroll);
        listScroll = SmoothScrollUtil.step(listScroll, listTargetScroll, listMaxScroll, safeDt);
    }

    private float currentScale() {
        return Mth.lerp(Mth.clamp(openAnim, 0.0f, 1.0f), 0.92f, 1.0f);
    }

    private float currentSlideY() {
        return (1.0f - Mth.clamp(openAnim, 0.0f, 1.0f)) * 8.0f;
    }

    private static float modalWidth(int screenW) {
        return Math.max(300.0f, Math.min(MODAL_W, screenW - 16.0f));
    }

    private static float modalHeight(int screenH) {
        return Math.max(220.0f, Math.min(MODAL_H, screenH - 16.0f));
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

    public void render(GuiGraphicsExtractor context, float winX, float winY, float winW, float winH,
                       int screenW, int screenH, int mouseX, int mouseY) {
        if (openAnim <= 0.01f) return;

        float a = Mth.clamp(openAnim, 0.0f, 1.0f);
        Render2DHelper.drawRoundedRectFloat(context, winX, winY, winW, winH, 10.0f,
                SystemTheme.fade(0xFF000000, a * 0.58f));

        float mW = modalWidth(screenW);
        float mH = modalHeight(screenH);
        float mx = (screenW - mW) * 0.5f;
        float my = (screenH - mH) * 0.5f;
        float cx = screenW * 0.5f;
        float cy = screenH * 0.5f;
        double localMx = toModalX(mouseX, screenW);
        double localMy = toModalY(mouseY, screenH);
        int accent = ThemeManager.getInstance().getAccentColor(dev.opticumeclient.client.render.ThemeShimmerScope.GUI_ACCENTS, 0);

        Matrix3x2fStack pose = context.pose();
        pose.pushMatrix();
        pose.translate(cx, cy + currentSlideY());
        pose.scale(currentScale(), currentScale());
        pose.translate(-cx, -cy);
        try {
            drawChrome(context, mx, my, mW, mH, accent, a);

            float pad = 10.0f;
            String title = editMode ? "Редактировать предмет" : "Добавить предмет в AutoBuy";
            Render2DHelper.drawScaledText(context, title, mx + pad, my + 9.0f,
                    SystemTheme.fade(SystemTheme.foreground(), a), 0.84f, false);

            float handW = 58.0f;
            float closeW = 18.0f;
            float closeX = mx + mW - pad - closeW;
            float handX = closeX - 5.0f - handW;
            drawBtn(context, handX, my + 6.5f, handW, 16.0f, "Из руки", accent, false,
                    isInside(localMx, localMy, handX, my + 6.5f, handW, 16.0f), a);
            drawBtn(context, closeX, my + 6.5f, closeW, 16.0f, "×", SystemTheme.DANGER, false,
                    isInside(localMx, localMy, closeX, my + 6.5f, closeW, 16.0f), a);

            float bodyY = my + 27.0f;
            float bodyH = mH - 37.0f;
            float leftW = Math.round(Math.min(156.0f, mW * 0.37f));
            float rightX = mx + pad + leftW + 8.0f;
            float rightW = mx + mW - pad - rightX;

            // Left Pane: Search + Scrollable Registry List
            float searchH = 18.0f;
            drawFieldBox(context, mx + pad, bodyY, leftW, searchH, searchQuery,
                    "Поиск ID / имени...", focus == FieldFocus.SEARCH, accent, a);

            float listY = bodyY + searchH + 4.0f;
            float listH = Math.max(40.0f, bodyY + bodyH - listY);
            float totalH = filteredItems.size() * ITEM_ROW_H;
            listMaxScroll = Math.max(0.0f, totalH - listH);
            listTargetScroll = SmoothScrollUtil.clampTarget(listTargetScroll, listMaxScroll);
            listScroll = SmoothScrollUtil.clampTarget(listScroll, listMaxScroll);

            float rowW = listMaxScroll > 1.0f ? leftW - 4.0f : leftW;
            Render2DHelper.drawRoundedRectFloat(context, mx + pad, listY, leftW, listH, 5.0f,
                    SystemTheme.fade(SystemTheme.surface(), a * 0.7f));
            context.enableScissor(Math.round(mx + pad), Math.round(listY), Math.round(mx + pad + leftW), Math.round(listY + listH));
            try {
                boolean allowHov = isInside(localMx, localMy, mx + pad, listY, leftW, listH);
                int first = Math.max(0, (int) (listScroll / ITEM_ROW_H) - 1);
                int last = Math.min(filteredItems.size(), first + (int) (listH / ITEM_ROW_H) + 3);
                for (int i = first; i < last; i++) {
                    CatalogItem ci = filteredItems.get(i);
                    float ry = listY + i * ITEM_ROW_H - listScroll;
                    boolean sel = ci.id().equals(selectedItemId);
                    boolean hov = allowHov && isInside(localMx, localMy, mx + pad, ry, rowW, ITEM_ROW_H);
                    if (sel || hov) {
                        Render2DHelper.drawRoundedRectFloat(context, mx + pad + 1.0f, ry + 1.0f, rowW - 2.0f, ITEM_ROW_H - 2.0f, 4.0f,
                                sel ? ColorUtils.withAlpha(accent, Math.round(48 * a))
                                        : SystemTheme.fade(SystemTheme.elevated(), a));
                    }
                    drawScaledItem(context, ci.icon(), mx + pad + 4.0f, ry + 3.0f, 13.0f);
                    Render2DHelper.drawScaledText(context,
                            Render2DHelper.trimToWidth(ci.displayName(), 0.62f, rowW - 24.0f),
                            mx + pad + 20.0f, ry + 6.5f,
                            SystemTheme.fade(sel ? accent : SystemTheme.foreground(), a), 0.62f, false);
                }
            } finally {
                context.disableScissor();
            }
            if (listMaxScroll > 1.0f) {
                float thumbH = Math.max(14.0f, listH * (listH / (listH + listMaxScroll)));
                float thumbY = listY + (listScroll / listMaxScroll) * (listH - thumbH);
                Render2DHelper.drawRoundedRectFloat(context, mx + pad + leftW - 2.5f, thumbY, 2.0f, thumbH, 1.0f,
                        SystemTheme.fade(SystemTheme.border(), a));
            }

            // Divider
            Render2DHelper.drawRect(context, rightX - 4.5f, bodyY, 1.0f, bodyH,
                    SystemTheme.fade(SystemTheme.border(), a * 0.6f));

            // Right Pane: Selected item header + settings form
            float ry = bodyY;
            drawScaledItem(context, selectedIcon, rightX + 2.0f, ry + 1.0f, 16.0f);
            Render2DHelper.drawScaledText(context,
                    Render2DHelper.trimToWidth(selectedItemId, 0.64f, rightW - 24.0f),
                    rightX + 22.0f, ry + 5.0f, SystemTheme.fade(accent, a), 0.64f, false);
            ry += 21.0f;

            // Price & Name Filter checkbox
            float halfW = (rightW - 6.0f) * 0.5f;
            Render2DHelper.drawScaledText(context, "Макс. цена (k/m):", rightX, ry,
                    SystemTheme.fade(SystemTheme.mutedFg(), a), 0.56f, false);
            Render2DHelper.drawScaledText(context, "Ключ в лоре:", rightX + halfW + 6.0f, ry,
                    SystemTheme.fade(SystemTheme.mutedFg(), a), 0.56f, false);
            ry += 9.0f;
            drawFieldBox(context, rightX, ry, halfW, 17.0f, priceInput, "напр. 500k / 0", focus == FieldFocus.PRICE, accent, a);
            drawFieldBox(context, rightX + halfW + 6.0f, ry, halfW, 17.0f, loreInput, "опционально", focus == FieldFocus.LORE, accent, a);
            ry += 21.0f;

            // DisplayName + Match checkbox
            Render2DHelper.drawScaledText(context, "Имя предмета:", rightX, ry,
                    SystemTheme.fade(SystemTheme.mutedFg(), a), 0.56f, false);
            float chkW = 86.0f;
            ry += 9.0f;
            drawFieldBox(context, rightX, ry, rightW - chkW - 4.0f, 17.0f, nameInput, "Название...", focus == FieldFocus.NAME, accent, a);
            drawCheckBtn(context, rightX + rightW - chkW, ry, chkW, 17.0f, "Фильтр имени", matchDisplayName, accent,
                    isInside(localMx, localMy, rightX + rightW - chkW, ry, chkW, 17.0f), a);
            ry += 21.0f;

            // Count Min / Max / Min Durability
            float thirdW = (rightW - 8.0f) / 3.0f;
            Render2DHelper.drawScaledText(context, "Мин. шт:", rightX, ry, SystemTheme.fade(SystemTheme.mutedFg(), a), 0.54f, false);
            Render2DHelper.drawScaledText(context, "Макс. шт:", rightX + thirdW + 4.0f, ry, SystemTheme.fade(SystemTheme.mutedFg(), a), 0.54f, false);
            Render2DHelper.drawScaledText(context, "Прочн. %:", rightX + (thirdW + 4.0f) * 2.0f, ry, SystemTheme.fade(SystemTheme.mutedFg(), a), 0.54f, false);
            ry += 9.0f;
            drawFieldBox(context, rightX, ry, thirdW, 16.0f, minCountInput, "0", focus == FieldFocus.MIN_COUNT, accent, a);
            drawFieldBox(context, rightX + thirdW + 4.0f, ry, thirdW, 16.0f, maxCountInput, "0", focus == FieldFocus.MAX_COUNT, accent, a);
            drawFieldBox(context, rightX + (thirdW + 4.0f) * 2.0f, ry, thirdW, 16.0f, minDurabilityInput, "0%", focus == FieldFocus.DURABILITY, accent, a);
            ry += 20.0f;

            // Enchantment Picker row: [< Чара >] [Ур:N] [+Чара]
            Render2DHelper.drawScaledText(context, "Чары (" + requiredEnchantments.size() + "):", rightX, ry,
                    SystemTheme.fade(SystemTheme.mutedFg(), a), 0.56f, false);
            ry += 9.0f;
            float addEnchW = 44.0f;
            float lvlW = 36.0f;
            float enchPickW = Math.max(50.0f, rightW - addEnchW - lvlW - 6.0f);
            EnchantChoice curEnch = enchantChoices.isEmpty() ? new EnchantChoice("minecraft:sharpness", "Sharpness")
                    : enchantChoices.get(Math.floorMod(enchantPickerIdx, enchantChoices.size()));
            drawBtn(context, rightX, ry, enchPickW, 16.0f, "◄ " + curEnch.label() + " ►", accent, false,
                    isInside(localMx, localMy, rightX, ry, enchPickW, 16.0f), a);
            drawBtn(context, rightX + enchPickW + 3.0f, ry, lvlW, 16.0f, "Ур:" + enchantPickerLevel, accent, false,
                    isInside(localMx, localMy, rightX + enchPickW + 3.0f, ry, lvlW, 16.0f), a);
            drawBtn(context, rightX + enchPickW + lvlW + 6.0f, ry, addEnchW, 16.0f, "+ Чара", accent, true,
                    isInside(localMx, localMy, rightX + enchPickW + lvlW + 6.0f, ry, addEnchW, 16.0f), a);
            ry += 19.0f;

            // Selected enchants summary (click to clear last or remove clicked)
            String enchSummary = formatEnchantsSummary();
            float clrEnchW = requiredEnchantments.isEmpty() ? 0.0f : 42.0f;
            Render2DHelper.drawScaledText(context,
                    Render2DHelper.trimToWidth(enchSummary, 0.56f, rightW - clrEnchW - 4.0f),
                    rightX, ry + 3.0f,
                    SystemTheme.fade(requiredEnchantments.isEmpty() ? SystemTheme.mutedFg() : accent, a), 0.56f, false);
            if (!requiredEnchantments.isEmpty()) {
                drawBtn(context, rightX + rightW - clrEnchW, ry, clrEnchW, 14.0f, "Сброс", SystemTheme.DANGER, false,
                        isInside(localMx, localMy, rightX + rightW - clrEnchW, ry, clrEnchW, 14.0f), a);
            }
            ry += 17.0f;

            // Markers preview + requireCustom toggle
            float customChkW = 92.0f;
            float clrMarkW = markers.isEmpty() ? 0.0f : 38.0f;
            float markInfoW = Math.max(30.0f, rightW - customChkW - clrMarkW - (markers.isEmpty() ? 4.0f : 8.0f));
            String markTxt = markers.isEmpty() ? "Маркеры: нет" : "NBT/PBV: " + markers.size() + " шт.";
            Render2DHelper.drawScaledText(context, Render2DHelper.trimToWidth(markTxt, 0.56f, markInfoW),
                    rightX, ry + 4.0f,
                    SystemTheme.fade(markers.isEmpty() ? SystemTheme.mutedFg() : SystemTheme.SUCCESS, a), 0.56f, false);
            if (!markers.isEmpty()) {
                drawBtn(context, rightX + markInfoW + 4.0f, ry + 1.0f, clrMarkW, 14.0f, "Очист", SystemTheme.DANGER, false,
                        isInside(localMx, localMy, rightX + markInfoW + 4.0f, ry + 1.0f, clrMarkW, 14.0f), a);
            }
            drawCheckBtn(context, rightX + rightW - customChkW, ry, customChkW, 16.0f, "Только кастом", requireCustom, accent,
                    isInside(localMx, localMy, rightX + rightW - customChkW, ry, customChkW, 16.0f), a);

            // Bottom Save / Delete / Cancel buttons
            float botH = 20.0f;
            float botY = my + mH - pad - botH;
            float cancelW = 54.0f;
            float delW = editMode ? 54.0f : 0.0f;
            float saveW = Math.max(60.0f, rightW - cancelW - delW - (editMode ? 8.0f : 4.0f));
            drawBtn(context, rightX, botY, saveW, botH, editMode ? "Сохранить" : "Добавить", accent, true,
                    isInside(localMx, localMy, rightX, botY, saveW, botH), a);
            if (editMode) {
                float delX = rightX + saveW + 4.0f;
                drawBtn(context, delX, botY, delW, botH, "Удалить", SystemTheme.DANGER, false,
                        isInside(localMx, localMy, delX, botY, delW, botH), a);
            }
            float cancelX = rightX + rightW - cancelW;
            drawBtn(context, cancelX, botY, cancelW, botH, "Отмена", SystemTheme.mutedFg(), false,
                    isInside(localMx, localMy, cancelX, botY, cancelW, botH), a);
        } finally {
            pose.popMatrix();
        }
    }

    public boolean mouseClicked(double screenMx, double screenMy, int button, int screenW, int screenH, ClickGuiScreen host) {
        if (!open) return false;
        if (button != 0 && button != 1) return true;
        double mx = toModalX(screenMx, screenW);
        double my = toModalY(screenMy, screenH);
        float mW = modalWidth(screenW);
        float mH = modalHeight(screenH);
        float modX = (screenW - mW) * 0.5f;
        float modY = (screenH - mH) * 0.5f;
        if (!isInside(mx, my, modX, modY, mW, mH)) {
            close();
            return true;
        }

        float pad = 10.0f;
        float handW = 58.0f;
        float closeW = 18.0f;
        float closeX = modX + mW - pad - closeW;
        float handX = closeX - 5.0f - handW;
        if (isInside(mx, my, closeX, modY + 6.5f, closeW, 16.0f)) {
            close();
            return true;
        }
        if (isInside(mx, my, handX, modY + 6.5f, handW, 16.0f)) {
            importFromMainHand(host);
            return true;
        }

        float bodyY = modY + 27.0f;
        float bodyH = mH - 37.0f;
        float leftW = Math.round(Math.min(156.0f, mW * 0.37f));
        float rightX = modX + pad + leftW + 8.0f;
        float rightW = modX + mW - pad - rightX;

        // Left pane clicks
        float searchH = 18.0f;
        if (isInside(mx, my, modX + pad, bodyY, leftW, searchH)) {
            if (button == 1 && !searchQuery.isEmpty()) {
                searchQuery = "";
                rebuildFiltered();
            }
            focus = FieldFocus.SEARCH;
            return true;
        }
        float listY = bodyY + searchH + 4.0f;
        float listH = Math.max(40.0f, bodyY + bodyH - listY);
        if (isInside(mx, my, modX + pad, listY, leftW, listH)) {
            focus = FieldFocus.NONE;
            int idx = (int) ((my - listY + listScroll) / ITEM_ROW_H);
            if (idx >= 0 && idx < filteredItems.size()) {
                CatalogItem chosen = filteredItems.get(idx);
                selectedItemId = chosen.id();
                selectedIcon = chosen.icon();
                if (!editMode || nameInput.isBlank()) {
                    nameInput = chosen.displayName();
                }
                matchDisplayName = false;
                markers.clear();
                requireCustom = false;
                potionEffect = null;
            }
            return true;
        }

        // Right pane clicks
        float ry = bodyY + 21.0f;
        float halfW = (rightW - 6.0f) * 0.5f;
        ry += 9.0f;
        if (isInside(mx, my, rightX, ry, halfW, 17.0f)) {
            focus = FieldFocus.PRICE;
            return true;
        }
        if (isInside(mx, my, rightX + halfW + 6.0f, ry, halfW, 17.0f)) {
            focus = FieldFocus.LORE;
            return true;
        }
        ry += 21.0f + 9.0f;
        float chkW = 86.0f;
        if (isInside(mx, my, rightX, ry, rightW - chkW - 4.0f, 17.0f)) {
            focus = FieldFocus.NAME;
            return true;
        }
        if (isInside(mx, my, rightX + rightW - chkW, ry, chkW, 17.0f)) {
            matchDisplayName = !matchDisplayName;
            focus = FieldFocus.NONE;
            return true;
        }
        ry += 21.0f + 9.0f;
        float thirdW = (rightW - 8.0f) / 3.0f;
        if (isInside(mx, my, rightX, ry, thirdW, 16.0f)) {
            focus = FieldFocus.MIN_COUNT;
            return true;
        }
        if (isInside(mx, my, rightX + thirdW + 4.0f, ry, thirdW, 16.0f)) {
            focus = FieldFocus.MAX_COUNT;
            return true;
        }
        if (isInside(mx, my, rightX + (thirdW + 4.0f) * 2.0f, ry, thirdW, 16.0f)) {
            focus = FieldFocus.DURABILITY;
            return true;
        }
        ry += 20.0f + 9.0f;
        float addEnchW = 44.0f;
        float lvlW = 36.0f;
        float enchPickW = Math.max(50.0f, rightW - addEnchW - lvlW - 6.0f);
        if (isInside(mx, my, rightX, ry, enchPickW, 16.0f)) {
            focus = FieldFocus.NONE;
            if (!enchantChoices.isEmpty()) {
                int delta = (button == 1 || mx < rightX + enchPickW * 0.45f) ? -1 : 1;
                enchantPickerIdx = Math.floorMod(enchantPickerIdx + delta, enchantChoices.size());
            }
            return true;
        }
        if (isInside(mx, my, rightX + enchPickW + 3.0f, ry, lvlW, 16.0f)) {
            focus = FieldFocus.NONE;
            if (button == 1) {
                enchantPickerLevel = enchantPickerLevel <= 1 ? 10 : enchantPickerLevel - 1;
            } else {
                enchantPickerLevel = enchantPickerLevel >= 10 ? 1 : enchantPickerLevel + 1;
            }
            return true;
        }
        if (isInside(mx, my, rightX + enchPickW + lvlW + 6.0f, ry, addEnchW, 16.0f)) {
            focus = FieldFocus.NONE;
            if (!enchantChoices.isEmpty()) {
                EnchantChoice ch = enchantChoices.get(Math.floorMod(enchantPickerIdx, enchantChoices.size()));
                requiredEnchantments.put(ch.id(), enchantPickerLevel);
            }
            return true;
        }
        ry += 19.0f;
        if (!requiredEnchantments.isEmpty() && isInside(mx, my, rightX + rightW - 42.0f, ry, 42.0f, 14.0f)) {
            requiredEnchantments.clear();
            focus = FieldFocus.NONE;
            return true;
        }
        ry += 17.0f;
        float customChkW = 92.0f;
        float clrMarkW = markers.isEmpty() ? 0.0f : 38.0f;
        float markInfoW = Math.max(30.0f, rightW - customChkW - clrMarkW - (markers.isEmpty() ? 4.0f : 8.0f));
        if (!markers.isEmpty() && isInside(mx, my, rightX + markInfoW + 4.0f, ry + 1.0f, clrMarkW, 14.0f)) {
            markers.clear();
            requireCustom = false;
            focus = FieldFocus.NONE;
            return true;
        }
        if (isInside(mx, my, rightX + rightW - customChkW, ry, customChkW, 16.0f)) {
            requireCustom = !requireCustom;
            focus = FieldFocus.NONE;
            return true;
        }

        // Bottom buttons
        float botH = 20.0f;
        float botY = modY + mH - pad - botH;
        float cancelW = 54.0f;
        float delW = editMode ? 54.0f : 0.0f;
        float saveW = Math.max(60.0f, rightW - cancelW - delW - (editMode ? 8.0f : 4.0f));
        if (isInside(mx, my, rightX, botY, saveW, botH)) {
            saveEntry(host);
            return true;
        }
        if (editMode && isInside(mx, my, rightX + saveW + 4.0f, botY, delW, botH)) {
            if (editingEntryId != null && AutoBuyConfig.cfg().removeUserEntry(editingEntryId)) {
                close();
                if (onChanged != null) onChanged.run();
                notifyUser(host, "Предмет удалён");
            }
            return true;
        }
        if (isInside(mx, my, rightX + rightW - cancelW, botY, cancelW, botH)) {
            close();
            return true;
        }

        focus = FieldFocus.NONE;
        return true;
    }

    public boolean mouseScrolled(double verticalAmount) {
        if (!open) return false;
        listTargetScroll = SmoothScrollUtil.clampTarget(listTargetScroll - (float) (verticalAmount * 28.0), listMaxScroll);
        return true;
    }

    public boolean keyPressed(KeyEvent input, ClickGuiScreen host) {
        if (!open) return false;
        int key = input.key();
        if (key == InputConstants.KEY_ESCAPE) {
            if (focus != FieldFocus.NONE) {
                focus = FieldFocus.NONE;
            } else {
                close();
            }
            return true;
        }
        boolean ctrl = input.hasControlDownWithQuirk();
        if (ctrl && key == InputConstants.KEY_V && focus != FieldFocus.NONE) {
            Minecraft mc = Minecraft.getInstance();
            String clip = (mc != null && mc.keyboardHandler != null) ? mc.keyboardHandler.getClipboard() : "";
            if (clip != null) {
                for (int i = 0; i < clip.length(); i++) {
                    appendChar(clip.charAt(i));
                }
            }
            return true;
        }
        if (key == InputConstants.KEY_BACKSPACE && focus != FieldFocus.NONE) {
            if (ctrl) {
                setFocusedText("");
            } else {
                String cur = getFocusedText();
                if (!cur.isEmpty()) {
                    setFocusedText(cur.substring(0, cur.length() - 1));
                }
            }
            if (focus == FieldFocus.SEARCH) rebuildFiltered();
            return true;
        }
        if ((key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER) && focus != FieldFocus.SEARCH) {
            saveEntry(host);
            return true;
        }
        return true;
    }

    public boolean charTyped(String ch) {
        if (!open) return false;
        if (focus == FieldFocus.NONE || ch == null || ch.isEmpty()) return true;
        appendChar(ch.charAt(0));
        return true;
    }

    private void appendChar(char c) {
        if (c < ' ' || c == 127) return;
        switch (focus) {
            case SEARCH -> {
                if (searchQuery.length() < 40) {
                    searchQuery += c;
                    rebuildFiltered();
                }
            }
            case PRICE -> {
                if (priceInput.length() < 16 && (Character.isDigit(c) || "kmкм.,".indexOf(Character.toLowerCase(c)) >= 0)) {
                    priceInput += c;
                }
            }
            case NAME -> {
                if (nameInput.length() < 48) {
                    nameInput += c;
                }
            }
            case LORE -> {
                if (loreInput.length() < 48) {
                    loreInput += c;
                }
            }
            case MIN_COUNT -> {
                if (minCountInput.length() < 3 && Character.isDigit(c)) minCountInput += c;
            }
            case MAX_COUNT -> {
                if (maxCountInput.length() < 3 && Character.isDigit(c)) maxCountInput += c;
            }
            case DURABILITY -> {
                if (minDurabilityInput.length() < 3 && Character.isDigit(c)) minDurabilityInput += c;
            }
            case NONE -> {
            }
        }
    }

    private String getFocusedText() {
        return switch (focus) {
            case SEARCH -> searchQuery;
            case PRICE -> priceInput;
            case NAME -> nameInput;
            case LORE -> loreInput;
            case MIN_COUNT -> minCountInput;
            case MAX_COUNT -> maxCountInput;
            case DURABILITY -> minDurabilityInput;
            case NONE -> "";
        };
    }

    private void setFocusedText(String val) {
        switch (focus) {
            case SEARCH -> searchQuery = val;
            case PRICE -> priceInput = val;
            case NAME -> nameInput = val;
            case LORE -> loreInput = val;
            case MIN_COUNT -> minCountInput = val;
            case MAX_COUNT -> maxCountInput = val;
            case DURABILITY -> minDurabilityInput = val;
            case NONE -> {
            }
        }
    }

    private void importFromMainHand(ClickGuiScreen host) {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.player == null) {
            notifyUser(host, "Зайдите в мир, чтобы взять предмет из руки");
            return;
        }
        ItemStack hand = mc.player.getMainHandItem();
        if (hand.isEmpty()) {
            notifyUser(host, "Возьмите предмет в основную руку");
            return;
        }
        ItemEntry parsed = ItemEntry.fromItemStack(hand, parseLongOrZero(priceInput));
        if (parsed == null) return;
        this.selectedItemId = parsed.itemId;
        this.selectedIcon = hand.copyWithCount(1);
        this.nameInput = parsed.displayName != null ? parsed.displayName : "";
        this.matchDisplayName = parsed.matchDisplayName;
        this.requireCustom = parsed.requireCustom;
        this.potionEffect = parsed.potionEffect;
        this.markers.clear();
        this.markers.addAll(parsed.markers);
        this.requiredEnchantments.clear();
        this.requiredEnchantments.putAll(parsed.requiredEnchantments);
        notifyUser(host, "Импортировано из руки: " + this.nameInput);
    }

    private void saveEntry(ClickGuiScreen host) {
        long maxPrice = 0L;
        if (!priceInput.isBlank()) {
            Long parsed = AutoBuyReport.parseItemPriceInput(priceInput);
            if (parsed == null) {
                notifyUser(host, "Некорректная цена (пример: 500k, 2.5m)");
                return;
            }
            maxPrice = parsed;
        }

        ItemEntry entry = new ItemEntry();
        entry.entryId = editMode ? editingEntryId : null;
        entry.itemId = selectedItemId;
        entry.displayName = nameInput.trim().isEmpty() ? selectedItemId : nameInput.trim();
        entry.searchQuery = entry.displayName;
        entry.matchDisplayName = matchDisplayName;
        entry.loreKeyword = loreInput.trim().isEmpty() ? null : loreInput.trim();
        entry.maxUnitPrice = maxPrice;
        entry.minCount = parseIntClamped(minCountInput, 0, 64);
        entry.maxCount = parseIntClamped(maxCountInput, 0, 64);
        if (entry.maxCount > 0 && entry.minCount > entry.maxCount) {
            entry.maxCount = entry.minCount;
        }
        entry.minDurabilityPercent = parseIntClamped(minDurabilityInput, 0, 100);
        entry.requireCustom = requireCustom;
        entry.potionEffect = potionEffect;
        entry.userAdded = true;
        entry.enabled = true;
        entry.server = "CUSTOM";
        entry.isArmor = entry.isArmor();
        entry.markers = new ArrayList<>();
        for (Marker m : markers) {
            entry.markers.add(new Marker(m.type, m.key, m.value));
        }
        entry.requiredEnchantments = new LinkedHashMap<>(requiredEnchantments);
        entry.ensureEntryId();

        AutoBuyConfig.cfg().addOrUpdateUserEntry(entry);
        close();
        if (onChanged != null) onChanged.run();
        notifyUser(host, (editMode ? "Обновлён: " : "Добавлен: ") + entry.displayName);
    }

    private static long parseLongOrZero(String s) {
        Long p = AutoBuyReport.parseItemPriceInput(s);
        return p != null ? p : 0L;
    }

    private static int parseIntClamped(String s, int min, int max) {
        if (s == null || s.isBlank()) return 0;
        try {
            return Math.max(min, Math.min(max, Integer.parseInt(s.trim())));
        } catch (NumberFormatException ignored) {
            return 0;
        }
    }

    private String formatEnchantsSummary() {
        if (requiredEnchantments.isEmpty()) {
            return "Не выбрано (любые чары)";
        }
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, Integer> e : requiredEnchantments.entrySet()) {
            if (!sb.isEmpty()) sb.append(", ");
            String shortId = e.getKey().replace("minecraft:", "");
            sb.append(shortId).append(" ").append(e.getValue());
        }
        return sb.toString();
    }

    private void rebuildFiltered() {
        filteredItems.clear();
        String q = searchQuery.trim().toLowerCase(Locale.ROOT);
        for (CatalogItem ci : catalogCache) {
            if (q.isEmpty() || CommandFix.matchesSearch(q, ci.searchBlob())) {
                filteredItems.add(ci);
            }
        }
        listScroll = 0.0f;
        listTargetScroll = 0.0f;
    }

    private void rebuildEnchantChoices() {
        enchantChoices.clear();
        try {
            Minecraft mc = Minecraft.getInstance();
            if (mc != null && mc.level != null) {
                HolderLookup.RegistryLookup<Enchantment> lookup = mc.level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT);
                lookup.listElements().forEach(holder -> {
                    String id = holder.unwrapKey().map(k -> k.identifier().toString()).orElse(null);
                    String label = holder.value().description().getString();
                    if (id != null && !id.isBlank()) {
                        enchantChoices.add(new EnchantChoice(id, label));
                    }
                });
            }
        } catch (Throwable ignored) {
        }
        if (enchantChoices.isEmpty()) {
            for (String id : FALLBACK_ENCHANT_IDS) {
                String shortName = id.replace("minecraft:", "").replace('_', ' ');
                enchantChoices.add(new EnchantChoice(id, shortName));
            }
        } else {
            enchantChoices.sort((a, b) -> a.label().compareToIgnoreCase(b.label()));
        }
    }

    private static void ensureCatalogBuilt() {
        if (catalogCache != null) return;
        List<CatalogItem> list = new ArrayList<>();
        for (Identifier id : BuiltInRegistries.ITEM.keySet()) {
            Item item = BuiltInRegistries.ITEM.getValue(id);
            if (item == Items.AIR) continue;
            ItemStack icon = new ItemStack(item);
            String fullId = id.toString();
            String disp = icon.getHoverName().getString();
            String blob = (fullId + " " + id.getPath().replace('_', ' ') + " " + disp).toLowerCase(Locale.ROOT);
            list.add(new CatalogItem(fullId, disp, blob, icon));
        }
        catalogCache = list;
    }

    private static ItemStack resolveIcon(String itemId) {
        if (itemId != null && !itemId.isBlank()) {
            Identifier id = Identifier.tryParse(itemId);
            if (id != null) {
                Item item = BuiltInRegistries.ITEM.getValue(id);
                if (item != Items.AIR) return new ItemStack(item);
            }
        }
        return new ItemStack(Items.CHEST);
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

    private static void notifyUser(ClickGuiScreen host, String msg) {
        if (host != null) {
            host.showToast(msg);
        } else {
            ChatUtils.sendClientMessage("§6[AutoBuy] §f" + msg);
        }
    }

    private static void drawChrome(GuiGraphicsExtractor context, float mx, float my, float mW, float mH,
                                   int accent, float a) {
        if (SystemTheme.isOpticumeStyle()) {
            Render2DHelper.drawGlow(context, mx, my + 2.0f, mW, mH, 10.0f, SystemTheme.fade(0xFF000000, a * 0.65f));
            Render2DHelper.drawGlow(context, mx, my, mW, mH, 7.0f, ColorUtils.withAlpha(accent, Math.round(28.0f * a)));
            Render2DHelper.drawRoundedRectFloat(context, mx, my, mW, mH, 9.0f,
                    SystemTheme.fade(SystemTheme.bg(), a * 0.96f));
            Render2DHelper.drawRoundedOutlineFloat(context, mx, my, mW, mH, 9.0f, 1.0f,
                    SystemTheme.fade(ColorUtils.interpolateColor(SystemTheme.border(), accent, 0.45f), a));
        } else {
            Render2DHelper.drawGlow(context, mx, my + 2.0f, mW, mH, 8.0f, SystemTheme.fade(0xFF000000, a * 0.45f));
            Render2DHelper.drawRoundedRectFloat(context, mx, my, mW, mH, 9.0f,
                    SystemTheme.fade(SystemTheme.bg(), a * 0.98f));
            Render2DHelper.drawRoundedOutlineFloat(context, mx, my, mW, mH, 9.0f, 1.0f,
                    SystemTheme.fade(SystemTheme.border(), a));
        }
    }

    private static void drawFieldBox(GuiGraphicsExtractor context, float x, float y, float w, float h,
                                     String value, String placeholder, boolean focused, int accent, float alpha) {
        Render2DHelper.drawRoundedRectFloat(context, x, y, w, h, 4.0f,
                SystemTheme.fade(focused ? SystemTheme.elevated() : SystemTheme.surface(), alpha));
        Render2DHelper.drawRoundedOutlineFloat(context, x, y, w, h, 4.0f, 0.75f,
                focused ? ColorUtils.withAlphaFactor(accent, alpha)
                        : SystemTheme.fade(SystemTheme.border(), alpha * 0.8f));
        String caret = focused && (System.currentTimeMillis() / 450L) % 2 == 0 ? "|" : "";
        String shown = value.isEmpty() && !focused ? placeholder : value + caret;
        int col = value.isEmpty() && !focused ? SystemTheme.mutedFg() : SystemTheme.foreground();
        Render2DHelper.drawScaledText(context, Render2DHelper.trimToWidth(shown, 0.60f, w - 8.0f),
                x + 4.5f, y + (h - 6.0f) * 0.5f, SystemTheme.fade(col, alpha), 0.60f, false);
    }

    private static void drawCheckBtn(GuiGraphicsExtractor context, float x, float y, float w, float h,
                                     String label, boolean checked, int accent, boolean hov, float alpha) {
        int bg = checked ? ColorUtils.withAlpha(accent, 42) : (hov ? SystemTheme.elevated() : SystemTheme.surface());
        Render2DHelper.drawRoundedRectFloat(context, x, y, w, h, 4.0f, SystemTheme.fade(bg, alpha));
        Render2DHelper.drawRoundedOutlineFloat(context, x, y, w, h, 4.0f, 0.75f,
                checked || hov ? ColorUtils.withAlphaFactor(accent, alpha * 0.85f)
                        : SystemTheme.fade(SystemTheme.border(), alpha * 0.75f));
        String txt = (checked ? "✓ " : "○ ") + label;
        Render2DHelper.drawScaledText(context, Render2DHelper.trimToWidth(txt, 0.56f, w - 6.0f),
                x + 4.0f, y + (h - 6.0f) * 0.5f,
                SystemTheme.fade(checked ? accent : SystemTheme.foreground(), alpha), 0.56f, false);
    }

    private static void drawBtn(GuiGraphicsExtractor context, float x, float y, float w, float h,
                                String label, int color, boolean active, boolean hov, float alpha) {
        int bg = active ? ColorUtils.withAlpha(color, hov ? 92 : 62)
                : (hov ? SystemTheme.elevated() : SystemTheme.bg());
        Render2DHelper.drawRoundedRectFloat(context, x, y, w, h, 4.0f, SystemTheme.fade(bg, alpha));
        Render2DHelper.drawRoundedOutlineFloat(context, x, y, w, h, 4.0f, 0.75f,
                (active || hov) ? ColorUtils.withAlphaFactor(color, alpha * 0.85f)
                        : SystemTheme.fade(SystemTheme.border(), alpha * 0.75f));
        String shown = Render2DHelper.trimToWidth(label, 0.58f, Math.max(8.0f, w - 6.0f));
        float tw = Render2DHelper.getTextWidth(shown, 0.58f);
        int txtCol = active ? SystemTheme.foreground() : (hov ? color : SystemTheme.foreground());
        Render2DHelper.drawScaledText(context, shown, x + (w - tw) * 0.5f, y + (h - 6.0f) * 0.5f,
                ColorUtils.withAlphaFactor(txtCol, alpha), 0.58f, false);
    }

    private static boolean isInside(double mx, double my, float x, float y, float w, float h) {
        return mx >= x && mx <= x + w && my >= y && my <= y + h;
    }
}
