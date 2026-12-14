package dev.opticumeclient.tests;

import dev.opticumeclient.client.autobuy.AutoBuyConfig;
import dev.opticumeclient.client.autobuy.AutoBuyConfirmProcessor;
import dev.opticumeclient.client.autobuy.AutoBuyReport;
import dev.opticumeclient.client.autobuy.ItemEntry;
import dev.opticumeclient.client.autobuy.ItemMatcher;
import dev.opticumeclient.client.autobuy.Lot;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;

public final class AutoBuyCustomItemTest {
    private AutoBuyCustomItemTest() {
    }

    public static void runAll() {
        TestSupport.test("userAdded item is never overwritten or deduplicated by reconcileWithDatabase", () -> {
            TestSupport.withTempGameDir(gameDir -> {
                AutoBuyConfig cfg = AutoBuyConfig.cfg();

                // Deliberately collide itemId and displayName with ItemDatabase entries
                ItemEntry customTotem = new ItemEntry("minecraft:totem_of_undying", "Мой тотем", 555_000L);
                customTotem.userAdded = true;
                customTotem.matchDisplayName = false;
                customTotem.requireCustom = false;
                customTotem.minCount = 1;
                customTotem.maxCount = 1;
                cfg.addOrUpdateUserEntry(customTotem);

                cfg.reconcileWithDatabase();

                ItemEntry found = cfg.entries.stream()
                        .filter(e -> customTotem.entryId.equals(e.entryId))
                        .findFirst().orElse(null);
                TestSupport.assertNotNull(found, "userAdded entry survived reconcileWithDatabase");
                TestSupport.assertTrue(found.userAdded, "userAdded flag preserved");
                TestSupport.assertEquals("Мой тотем", found.displayName, "displayName not overwritten by DB");
                TestSupport.assertFalse(found.matchDisplayName, "matchDisplayName=false preserved");
                TestSupport.assertEquals(555_000L, found.maxUnitPrice, "maxUnitPrice preserved");
            });
        });

        TestSupport.test("ItemMatcher validates minCount/maxCount, requiredEnchantments, and matchDisplayName", () -> {
            ItemEntry entry = new ItemEntry("minecraft:diamond_sword", "Супер Меч", 1_000_000L);
            entry.matchDisplayName = false;
            entry.minCount = 1;
            entry.maxCount = 2;
            entry.requiredEnchantments.put("minecraft:sharpness", 5);

            Lot okLot = new Lot(0, "minecraft:diamond_sword", "Diamond Sword", "", "Seller", 1,
                    500_000L, 500_000L, 100, false, false, new HashMap<>(), new HashSet<>(), new HashMap<>());
            okLot.enchantments = Map.of("minecraft:sharpness", 5);
            TestSupport.assertTrue(ItemMatcher.matches(entry, okLot),
                    "matches when matchDisplayName=false, count in [1..2], and sharpness >= 5");

            Lot lowEnch = new Lot(0, "minecraft:diamond_sword", "Diamond Sword", "", "Seller", 1,
                    500_000L, 500_000L, 100, false, false, new HashMap<>(), new HashSet<>(), new HashMap<>());
            lowEnch.enchantments = Map.of("minecraft:sharpness", 4);
            TestSupport.assertFalse(ItemMatcher.matches(entry, lowEnch), "rejects sharpness 4 < required 5");
            TestSupport.assertFalse(ItemMatcher.matchesForParser(entry, lowEnch), "parser also rejects lower enchantment");

            Lot tooMany = new Lot(0, "minecraft:diamond_sword", "Diamond Sword", "", "Seller", 4,
                    500_000L, 2_000_000L, 100, false, false, new HashMap<>(), new HashSet<>(), new HashMap<>());
            tooMany.enchantments = Map.of("minecraft:sharpness", 6);
            TestSupport.assertFalse(ItemMatcher.matches(entry, tooMany), "rejects count 4 > maxCount 2");
            TestSupport.assertTrue(ItemMatcher.matchesForParser(entry, tooMany), "parser ignores stack count bounds");

            entry.matchDisplayName = true;
            TestSupport.assertFalse(ItemMatcher.matches(entry, okLot), "rejects mismatched name when matchDisplayName=true");
        });

        TestSupport.test("AutoBuyConfirmProcessor validates requireCustom without explicit markers and item constraints", () -> {
            ItemEntry customNoMarkers = new ItemEntry("minecraft:player_head", "Голова", 2_000_000L);
            customNoMarkers.matchDisplayName = false;
            customNoMarkers.requireCustom = true;

            Lot customLot = new Lot(0, "minecraft:player_head", "Голова", "", "Seller", 1,
                    1_500_000L, 1_500_000L, 100, false, true, new HashMap<>(), new HashSet<>(), new HashMap<>());
            Lot vanillaLot = new Lot(0, "minecraft:player_head", "Голова", "", "Seller", 1,
                    1_500_000L, 1_500_000L, 100, false, false, new HashMap<>(), new HashSet<>(), new HashMap<>());

            TestSupport.assertTrue(AutoBuyConfirmProcessor.validateConfirmLot(customNoMarkers, customLot),
                    "requireCustom with empty markers passes when lot.hasMarkers=true");
            TestSupport.assertFalse(AutoBuyConfirmProcessor.validateConfirmLot(customNoMarkers, vanillaLot),
                    "requireCustom with empty markers rejects when lot.hasMarkers=false");

            customNoMarkers.requiredEnchantments.put("minecraft:mending", 1);
            TestSupport.assertFalse(AutoBuyConfirmProcessor.validateConfirmLot(customNoMarkers, customLot),
                    "rejects lot missing required enchantment");
            customLot.enchantments = Map.of("minecraft:mending", 1);
            TestSupport.assertTrue(AutoBuyConfirmProcessor.validateConfirmLot(customNoMarkers, customLot),
                    "passes once required enchantment present");
        });

        TestSupport.test("ItemEntry.fromItemStack extracts custom name and PBV markers, and parseItemPriceInput parses k/m", () -> {
            ensureItemComponentsBound();
            ItemStack stack = new ItemStack(Items.NETHER_STAR);
            stack.set(DataComponents.CUSTOM_NAME, Component.literal("§6Талисман Теста"));
            CompoundTag root = new CompoundTag();
            CompoundTag pbv = new CompoundTag();
            pbv.putString("holyworld:custom_id", "test_talisman");
            root.put("PublicBukkitValues", pbv);
            stack.set(DataComponents.CUSTOM_DATA, CustomData.of(root));

            ItemEntry extracted = ItemEntry.fromItemStack(stack, 1_500_000L);
            TestSupport.assertNotNull(extracted, "fromItemStack builds entry");
            TestSupport.assertEquals("minecraft:nether_star", extracted.itemId, "itemId extracted");
            TestSupport.assertEquals("Талисман Теста", extracted.displayName, "formatting stripped from hover name");
            TestSupport.assertTrue(extracted.matchDisplayName, "custom name enables matchDisplayName");
            TestSupport.assertTrue(extracted.requireCustom, "custom data enables requireCustom");
            TestSupport.assertTrue(extracted.markers.stream().anyMatch(
                    m -> "holyworld:custom_id".equals(m.key) && "test_talisman".equals(m.value)),
                    "PBV marker extracted into ItemEntry");

            ItemStack plain = new ItemStack(Items.DIAMOND);
            ItemEntry plainEntry = ItemEntry.fromItemStack(plain, 50_000L);
            TestSupport.assertNotNull(plainEntry, "fromItemStack works on plain item");
            TestSupport.assertFalse(plainEntry.matchDisplayName, "plain vanilla item disables strict name filter");
            TestSupport.assertFalse(plainEntry.requireCustom, "plain vanilla item does not set requireCustom");

            TestSupport.assertEquals(500L, AutoBuyReport.parseItemPriceInput("500").longValue(), "plain 500 = 500$");
            TestSupport.assertEquals(50_000L, AutoBuyReport.parseItemPriceInput("50k").longValue(), "50k = 50_000$");
            TestSupport.assertEquals(2_500_000L, AutoBuyReport.parseItemPriceInput("2.5м").longValue(), "2.5м = 2_500_000$");
        });
    }

    private static void ensureItemComponentsBound() {
        for (net.minecraft.world.item.Item item : new net.minecraft.world.item.Item[]{Items.NETHER_STAR, Items.DIAMOND}) {
            var holder = item.builtInRegistryHolder();
            if (!holder.areComponentsBound()) {
                holder.bindComponents(DataComponentMap.EMPTY);
            }
        }
    }
}
