package dev.opticumeclient.client.autobuy;

import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

public class ItemEntry {
    public String entryId;
    public String itemId;
    public String displayName;
    public String searchQuery;
    public String loreKeyword;
    public String potionEffect;
    public long maxUnitPrice;
    public long marketPrice;
    public long minUnitPrice;
    public int minDurabilityPercent;
    public int minCount = 0;
    public int maxCount = 0;
    public boolean isArmor;
    public boolean matchAnySword;
    public boolean requireCustom;
    public boolean matchDisplayName = true;
    public boolean userAdded = false;
    public boolean enabled = true;
    public String server = "HW";
    public List<Marker> markers = new ArrayList<>();
    public Map<String, Integer> requiredEnchantments = new LinkedHashMap<>();

    public ItemEntry() {
    }

    public ItemEntry(String itemId, long maxUnitPrice) {
        this.itemId = itemId;
        this.maxUnitPrice = maxUnitPrice;
    }

    public ItemEntry(String itemId, String displayName, long maxUnitPrice) {
        this.itemId = itemId;
        this.displayName = displayName;
        this.maxUnitPrice = maxUnitPrice;
    }

    public boolean matches(String otherItemId) {
        if (otherItemId == null) {
            return false;
        }
        return this.matchAnySword ? otherItemId.endsWith("_sword") : otherItemId.equals(this.itemId);
    }

    public boolean isArmor() {
        if (this.isArmor) {
            return true;
        }
        if (this.itemId != null) {
            String id = this.itemId.toLowerCase(Locale.ROOT);
            return id.endsWith("_helmet") || id.endsWith("_chestplate") || id.endsWith("_leggings")
                    || id.endsWith("_boots") || id.contains("turtle_helmet") || id.contains("elytra");
        }
        return false;
    }

    public String label() {
        String name = this.displayName != null && !this.displayName.isBlank() ? this.displayName : this.itemId;
        if (this.loreKeyword != null && !this.loreKeyword.isBlank()) {
            name = name + " [" + this.loreKeyword + "]";
        }
        if (this.matchAnySword) {
            name = "Меч+" + name;
        }
        return name;
    }

    public String query() {
        if (this.searchQuery != null && !this.searchQuery.isBlank()) {
            return this.searchQuery;
        }
        return this.displayName != null && !this.displayName.isBlank() ? this.displayName : this.itemId;
    }

    public List<Marker> resolveMarkers() {
        if (this.markers != null && !this.markers.isEmpty()) {
            return this.markers;
        }

        String nameLow = this.displayName == null ? "" : this.displayName.trim().toLowerCase(Locale.ROOT);
        String queryLow = this.searchQuery == null ? "" : this.searchQuery.trim().toLowerCase(Locale.ROOT);

        for (ItemEntry db : ItemDatabase.LIST) {
            if (db.markers == null || db.markers.isEmpty()) continue;
            if (this.server != null && db.server != null && !this.server.equalsIgnoreCase(db.server)) continue;

            String dbName = db.displayName == null ? "" : db.displayName.toLowerCase(Locale.ROOT);
            String dbQuery = db.searchQuery == null ? "" : db.searchQuery.toLowerCase(Locale.ROOT);
            boolean idOk = (db.matchAnySword || (db.itemId != null && db.itemId.equals(this.itemId)))
                    && (!db.matchAnySword || (this.itemId != null && this.itemId.endsWith("_sword")));
            if (idOk) {
                if (!nameLow.isEmpty() && nameLow.equals(dbName)) {
                    return db.markers;
                }
                if (!queryLow.isEmpty() && queryLow.equals(dbQuery)) {
                    return db.markers;
                }
            }
        }
        return this.markers;
    }

    public String ensureEntryId() {
        if (this.entryId == null || this.entryId.isBlank()) {
            String prefix = this.userAdded ? "user_" : "item_";
            this.entryId = prefix + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        }
        return this.entryId;
    }

    public ItemEntry copy() {
        ItemEntry c = new ItemEntry();
        c.entryId = this.entryId;
        c.itemId = this.itemId;
        c.displayName = this.displayName;
        c.searchQuery = this.searchQuery;
        c.loreKeyword = this.loreKeyword;
        c.potionEffect = this.potionEffect;
        c.maxUnitPrice = this.maxUnitPrice;
        c.marketPrice = this.marketPrice;
        c.minUnitPrice = this.minUnitPrice;
        c.minDurabilityPercent = this.minDurabilityPercent;
        c.minCount = this.minCount;
        c.maxCount = this.maxCount;
        c.isArmor = this.isArmor;
        c.matchAnySword = this.matchAnySword;
        c.requireCustom = this.requireCustom;
        c.matchDisplayName = this.matchDisplayName;
        c.userAdded = this.userAdded;
        c.enabled = this.enabled;
        c.server = this.server;
        c.markers = new ArrayList<>();
        if (this.markers != null) {
            for (Marker m : this.markers) {
                if (m != null) {
                    c.markers.add(new Marker(m.type, m.key, m.value));
                }
            }
        }
        c.requiredEnchantments = new LinkedHashMap<>();
        if (this.requiredEnchantments != null) {
            c.requiredEnchantments.putAll(this.requiredEnchantments);
        }
        return c;
    }

    public static ItemEntry fromItemStack(ItemStack stack, long maxUnitPrice) {
        if (stack == null || stack.isEmpty()) {
            return null;
        }
        String id = BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
        ItemEntry entry = new ItemEntry();
        entry.itemId = id;
        String hover = PriceParser.stripFormatting(stack.getHoverName().getString()).trim();
        entry.displayName = hover.isEmpty() ? id : hover;
        entry.searchQuery = hover;
        boolean hasCustomName = stack.get(DataComponents.CUSTOM_NAME) != null
                || stack.get(DataComponents.ITEM_NAME) != null;
        entry.matchDisplayName = hasCustomName;
        entry.userAdded = true;
        entry.enabled = true;
        entry.server = "CUSTOM";
        entry.maxUnitPrice = Math.max(0L, maxUnitPrice);
        entry.isArmor = entry.isArmor();
        entry.ensureEntryId();

        Lot parsed = PriceParser.parseForMatch(stack);
        if (parsed != null) {
            if (parsed.enchantments != null && !parsed.enchantments.isEmpty()) {
                entry.requiredEnchantments.putAll(parsed.enchantments);
            }
            if (parsed.potionEffects != null && !parsed.potionEffects.isEmpty()) {
                entry.potionEffect = parsed.potionEffects.iterator().next();
            }
            for (Map.Entry<String, String> pbvEntry : parsed.pbv.entrySet()) {
                entry.markers.add(Marker.pbv(pbvEntry.getKey(), pbvEntry.getValue()));
            }
            for (String ce : parsed.customEnch) {
                entry.markers.add(Marker.customEnch(ce));
            }
            for (Map.Entry<String, String> cdEntry : parsed.customData.entrySet()) {
                entry.markers.add(Marker.customData(cdEntry.getKey(), cdEntry.getValue()));
            }
            entry.requireCustom = !entry.markers.isEmpty() || stack.get(DataComponents.CUSTOM_DATA) != null;
        }
        return entry;
    }
}
