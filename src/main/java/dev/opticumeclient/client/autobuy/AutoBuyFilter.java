package dev.opticumeclient.client.autobuy;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.ContainerScreen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Locale;
import java.util.Random;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Auction lot matching, seller/lore filtering, suspicious-price checks, and delay math for {@link AutoBuyEngine}.
 */
final class AutoBuyFilter {
    private static final Random RNG = ThreadLocalRandom.current();

    private AutoBuyFilter() {
    }

    static ItemEntry findBestMatchingEntry(Minecraft mc, AutoBuyConfig cfg, Lot lot, String targetedSeller) {
        String myName = mc.player.getGameProfile().name();
        if (myName != null && lot.seller != null && myName.equalsIgnoreCase(lot.seller)) return null;
        if (isSellerIgnored(cfg, lot, targetedSeller)) return null;
        if (cfg.minPriceEnabled && cfg.minPrice > 0L && lot.unitPrice < cfg.minPrice && !isSuspiciousPrice(lot)) {
            return null;
        }

        ItemEntry bestEntry = null;
        int bestScore = -1;
        ArrayList<ItemEntry> candidates = new ArrayList<>(cfg.entries);
        if (RNG.nextInt(2) == 0) {
            Collections.shuffle(candidates, RNG);
        }

        for (ItemEntry e : candidates) {
            if (e != null && e.enabled && e.maxUnitPrice > 0L && ItemMatcher.matches(e, lot)
                    && lot.unitPrice <= e.maxUnitPrice) {
                int score = (e.displayName != null ? e.displayName.length() * 2 : 0)
                        + (e.loreKeyword != null && !e.loreKeyword.isBlank() ? randomBetween(15, 50) : 0)
                        + (e.matchAnySword ? -randomBetween(10, 30) : 0)
                        + (e.requireCustom ? randomBetween(10, 30) : 0)
                        + (RNG.nextInt(20) - 10);
                if (score > bestScore) {
                    bestScore = score;
                    bestEntry = e;
                }
            }
        }
        return bestEntry;
    }

    static boolean isSellerIgnored(AutoBuyConfig cfg, Lot lot, String targetedSeller) {
        if (lot == null || cfg == null || cfg.banList == null || cfg.banList.isEmpty()) return false;
        if (lot.seller != null && !lot.seller.isBlank() && cfg.ignored(lot.seller)) return true;
        if (targetedSeller != null && !targetedSeller.isBlank() && cfg.ignored(targetedSeller)) return true;
        if (lot.lore != null && !lot.lore.isBlank()) {
            if (lot.seller == null || lot.seller.isBlank()) {
                String extracted = PriceParser.extractSeller(lot.lore);
                if (!extracted.isBlank() && cfg.ignored(extracted)) return true;
            }
            if (loreContainsBannedSeller(cfg, lot.lore)) return true;
        }
        return false;
    }

    static boolean loreContainsBannedSeller(AutoBuyConfig cfg, String rawLore) {
        if (rawLore == null || rawLore.isBlank() || cfg == null || cfg.banList == null || cfg.banList.isEmpty()) {
            return false;
        }
        String extracted = PriceParser.extractSeller(rawLore);
        if (extracted != null && !extracted.isBlank() && cfg.ignored(extracted)) return true;

        String cleanLore = PriceParser.stripFormatting(rawLore).replace('\u00A0', ' ');
        for (String rawLine : cleanLore.split("\n")) {
            String line = rawLine.trim();
            if (line.isEmpty()) continue;
            String lineLower = line.toLowerCase(Locale.ROOT);
            boolean isSellerLine = lineLower.contains("продавец") || lineLower.contains("выставил")
                    || lineLower.contains("продает") || lineLower.contains("продаёт")
                    || lineLower.contains("владелец") || lineLower.contains("торговец")
                    || lineLower.contains("seller") || lineLower.contains("owner")
                    || lineLower.contains("игрок") || lineLower.contains("ник")
                    || lineLower.contains("купить") || lineLower.contains("покупка")
                    || lineLower.contains("покупаете") || lineLower.contains("приобрести")
                    || lineLower.contains("продажа");
            if (!isSellerLine) continue;

            for (String banned : cfg.banList) {
                if (banned == null || banned.isBlank()) continue;
                String cleanBanned = AutoBuyConfig.cleanNickForCheck(banned);
                if (cleanBanned.isEmpty()) continue;
                String lowBanned = cleanBanned.toLowerCase(Locale.ROOT);
                if (AutoBuyConfig.containsWord(line.toLowerCase(Locale.ROOT), lowBanned)) return true;
                String alphaOnly = line.replaceAll("[^A-Za-z0-9_]", " ").toLowerCase(Locale.ROOT);
                if (AutoBuyConfig.containsWord(alphaOnly, lowBanned)) return true;
            }
        }
        return false;
    }

    static boolean isAuctionScreen(ContainerScreen gcs) {
        if (gcs == null || gcs.getMenu() == null) return false;
        ChestMenu handler = gcs.getMenu();
        if (handler.getRowCount() < 3) return false;
        String title = PriceParser.stripFormatting(gcs.getTitle().getString()).toLowerCase(Locale.ROOT);
        return title.contains("аукцион") || title.contains("auction") || title.contains("рынок")
                || title.contains("поиск") || title.contains("хранилище");
    }

    static boolean isConfirmScreen(ContainerScreen gcs) {
        if (gcs == null || gcs.getTitle() == null) return false;
        String title = PriceParser.stripFormatting(gcs.getTitle().getString()).toLowerCase(Locale.ROOT);
        return title.contains("покупка") || title.contains("подтвержд") || title.contains("купить");
    }

    static boolean isSuspiciousPrice(Lot lot) {
        if (lot == null) return false;
        long total = lot.totalPrice > 0L ? lot.totalPrice : lot.unitPrice * Math.max(1, lot.count);
        return (total >= 1L && total <= 15000L) || (lot.unitPrice >= 1L && lot.unitPrice <= 15000L);
    }

    static int findSlotWithItem(ChestMenu handler, int from, int to, String itemId) {
        ArrayList<Integer> slots = new ArrayList<>();
        for (int i = from; i < to; i++) slots.add(i);
        if (RNG.nextInt(2) == 0) Collections.shuffle(slots, RNG);
        for (int slot : slots) {
            ItemStack stack = handler.getSlot(slot).getItem();
            if (!stack.isEmpty() && BuiltInRegistries.ITEM.getKey(stack.getItem()).toString().equals(itemId)) {
                return slot;
            }
        }
        return -1;
    }

    static long computeSlotsHash(ChestMenu handler, int count) {
        long h = 1L;
        for (int i = 0; i < count; i++) {
            ItemStack stack = handler.getSlot(i).getItem();
            h = h * 31L + (stack.isEmpty() ? 0L : BuiltInRegistries.ITEM.getId(stack.getItem()) * 113L + stack.getCount());
        }
        return h;
    }

    static int calcBuyClickDelayTicks(AutoBuyConfig cfg) {
        int delayMs = cfg.delayMsForStage(0.18F, 28, 210);
        int clickInterval = Math.max(0, cfg.clickIntervalTicks) * 16;
        return Math.max(1, millisToTicks((delayMs + clickInterval + RNG.nextInt(28)) / 100));
    }

    static int calcRefreshDelayTicks(AutoBuyConfig cfg) {
        if (cfg.refreshIntervalTicks > 0) return Math.max(1, cfg.refreshIntervalTicks / 100);
        int delayMs = cfg.delayMsForStage(0.45F, 18, 160);
        return Math.max(0, millisToTicks((delayMs + RNG.nextInt(20)) / 100));
    }

    static int calcPreActionDelayTicks(AutoBuyConfig cfg) {
        int delayMs = cfg.delayMsForStage(0.7F, 10, 130);
        return Math.max(0, millisToTicks((delayMs + RNG.nextInt(18)) / 100));
    }

    static int calcCommandCooldownTicks(AutoBuyConfig cfg) {
        int delayMs = cfg.delayMsForStage(1.0F, 200, 1150);
        return Math.max(1, millisToTicks(delayMs + RNG.nextInt(60)));
    }

    private static int millisToTicks(int millis) {
        return (int) Math.ceil(Math.max(0, millis) / 50.0);
    }

    static int randomBetween(int min, int max) {
        return min >= max ? min : min + RNG.nextInt(max - min + 1);
    }
}
