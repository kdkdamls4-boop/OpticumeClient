package dev.opticumeclient.client.autobuy;

import dev.opticumeclient.client.util.ChatUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.ContainerScreen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.item.ItemStack;

import java.util.List;
import java.util.Locale;
import java.util.Random;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Handles auction purchase confirmation dialogs, inventory arrival tracking, and suspicious-price escapes.
 */
public final class AutoBuyConfirmProcessor {
    private static final Random RNG = ThreadLocalRandom.current();

    volatile ItemEntry targetedEntry = null;
    volatile String targetedItemId = null;
    volatile String targetedDisplayName = null;
    volatile String targetedLoreKeyword = null;
    volatile long targetedMaxUnitPrice = 0L;
    volatile boolean targetedRequireCustom = false;
    volatile List<Marker> targetedMarkers = null;
    volatile String targetedSeller = null;
    volatile boolean targetedSuspicious = false;
    private volatile boolean pendingPurchaseSuspicious = false;
    private long lastSuspiciousEscapeTime = 0L;

    private int confirmActionCooldown = 0;
    int awaitingConfirmationTicks = 0;
    boolean awaitingInventoryArrival = false;
    private String awaitingItemId = null;
    private int preBuyInventoryCount = 0;
    private int arrivalTimeoutTicks = 0;
    private PurchaseRecord pendingPurchaseRecord = null;

    void tickAwaitingConfirmation(Minecraft mc) {
        if (this.awaitingConfirmationTicks > 0) {
            boolean confirmOpen = mc.gui != null && mc.gui.screen() instanceof ContainerScreen gcs
                    && AutoBuyFilter.isConfirmScreen(gcs);
            if (!confirmOpen) {
                this.awaitingConfirmationTicks--;
                if (this.awaitingConfirmationTicks == 0 && !this.awaitingInventoryArrival) {
                    clearTarget();
                }
            }
        }
    }

    void clearTarget() {
        this.targetedEntry = null;
        this.targetedItemId = null;
        this.targetedMaxUnitPrice = 0L;
        this.targetedMarkers = null;
        this.targetedSeller = null;
        this.targetedSuspicious = false;
    }

    void setTargetFromLot(Lot chosenLot, ItemEntry chosenEntry) {
        this.targetedEntry = chosenEntry != null ? chosenEntry.copy() : null;
        this.targetedItemId = chosenLot.itemId;
        this.targetedDisplayName = chosenEntry.displayName;
        this.targetedLoreKeyword = chosenEntry.loreKeyword;
        this.targetedMaxUnitPrice = chosenEntry.maxUnitPrice;
        this.targetedRequireCustom = chosenEntry.requireCustom;
        this.targetedMarkers = chosenEntry.resolveMarkers();
        this.targetedSeller = (chosenLot.seller != null && !chosenLot.seller.isBlank()) ? chosenLot.seller : null;
        this.targetedSuspicious = AutoBuyFilter.isSuspiciousPrice(chosenLot);
    }

    public static boolean validateConfirmLot(ItemEntry entry, Lot confirmLot) {
        if (entry == null || confirmLot == null || entry.maxUnitPrice <= 0L) {
            return false;
        }
        if (confirmLot.unitPrice > entry.maxUnitPrice) {
            return false;
        }
        return ItemMatcher.matches(entry, confirmLot);
    }

    void process(AutoBuyEngine engine, Minecraft mc) {
        AutoBuyConfig cfg = AutoBuyConfig.cfg();
        if (this.awaitingInventoryArrival) {
            this.arrivalTimeoutTicks--;
            if (this.awaitingItemId != null && countItemInInventory(mc, this.awaitingItemId) > this.preBuyInventoryCount) {
                String boughtId = this.awaitingItemId;
                boolean wasSuspicious = this.pendingPurchaseSuspicious;
                if (this.pendingPurchaseRecord != null) {
                    this.pendingPurchaseRecord.success = true;
                    AutoBuyConfig.cfg().addHistory(this.pendingPurchaseRecord);
                }
                notifyPurchaseSuccess();
                boolean autoSellEnabled = AutoBuyConfig.cfg().autoSell;
                resetPendingPurchase();
                if (wasSuspicious && cfg.safeMode) {
                    triggerSuspiciousEscape(mc);
                } else if (autoSellEnabled && boughtId != null) {
                    engine.seller.trigger();
                }
            } else if (this.arrivalTimeoutTicks <= 0) {
                resetPendingPurchase();
            }
        }

        if (this.confirmActionCooldown > 0) {
            this.confirmActionCooldown--;
            return;
        }
        if (!(mc.gui.screen() instanceof ContainerScreen gcs) || !AutoBuyFilter.isConfirmScreen(gcs) || !cfg.enabled) {
            return;
        }
        this.awaitingConfirmationTicks = 0;

        ChestMenu handler = gcs.getMenu();
        int syncId = handler.containerId;
        Lot confirmLot = findConfirmLot(handler);
        ItemEntry targetEntry = this.targetedEntry;
        String targetId = this.targetedItemId;
        long maxPrice = this.targetedMaxUnitPrice;
        if (targetId == null || maxPrice <= 0L) {
            cancelConfirmation(engine, mc, handler, syncId);
            clearTarget();
            return;
        }
        if (confirmLot == null || !targetId.equals(confirmLot.itemId)) {
            cancelConfirmation(engine, mc, handler, syncId);
            clearTarget();
            return;
        }

        if (targetEntry != null) {
            if (!validateConfirmLot(targetEntry, confirmLot)) {
                cancelConfirmation(engine, mc, handler, syncId);
                clearTarget();
                return;
            }
        } else {
            String reqKeyword = this.targetedLoreKeyword;
            String reqDisplay = this.targetedDisplayName;
            if (reqKeyword != null && !reqKeyword.isBlank()) {
                boolean inLore = TextNormalizer.keywordIn(confirmLot.lore, reqKeyword);
                boolean inName = TextNormalizer.keywordIn(confirmLot.name, reqKeyword);
                if (!inLore && !inName) {
                    cancelConfirmation(engine, mc, handler, syncId);
                    clearTarget();
                    return;
                }
            } else if (reqDisplay != null && !reqDisplay.isBlank()
                    && !TextNormalizer.nameMatches(reqDisplay, confirmLot.name)) {
                cancelConfirmation(engine, mc, handler, syncId);
                clearTarget();
                return;
            }

            List<Marker> markers = this.targetedMarkers;
            if (markers != null && !markers.isEmpty()) {
                boolean matched = markers.stream().anyMatch(m -> ItemMatcher.markerMatches(m, confirmLot));
                if (!matched) {
                    cancelConfirmation(engine, mc, handler, syncId);
                    clearTarget();
                    return;
                }
            } else if (this.targetedRequireCustom && !confirmLot.hasMarkers) {
                cancelConfirmation(engine, mc, handler, syncId);
                clearTarget();
                return;
            }
        }

        boolean ignoredSeller = AutoBuyFilter.isSellerIgnored(cfg, confirmLot, this.targetedSeller)
                || (this.targetedSeller != null && cfg.ignored(this.targetedSeller))
                || (confirmLot.lore != null && AutoBuyFilter.loreContainsBannedSeller(cfg, confirmLot.lore));
        if (ignoredSeller || confirmLot.unitPrice > maxPrice) {
            cancelConfirmation(engine, mc, handler, syncId);
            clearTarget();
            return;
        }

        int confirmSlot = findConfirmGreenButton(handler);
        if (confirmSlot < 0) return;

        this.confirmActionCooldown = AutoBuyFilter.calcPreActionDelayTicks(cfg);
        if (RNG.nextInt(10) == 0) {
            cancelConfirmation(engine, mc, handler, syncId);
            this.targetedItemId = null;
            return;
        }

        boolean isSuspicious = this.targetedSuspicious || AutoBuyFilter.isSuspiciousPrice(confirmLot);
        if (isSuspicious) {
            AutoBuyOverlay.showSuspiciousNotification();
            if (mc.gui.hud != null) {
                mc.gui.hud.setOverlayMessage(Component.literal("§c§lПодозрительная цена!"), false);
            }
        }
        this.pendingPurchaseSuspicious = isSuspicious;

        String finalSeller = (confirmLot.seller != null && !confirmLot.seller.isBlank())
                ? confirmLot.seller
                : (this.targetedSeller != null ? this.targetedSeller : "");
        if (finalSeller.isBlank() && confirmLot.lore != null && !confirmLot.lore.isBlank()) {
            finalSeller = PriceParser.extractSeller(confirmLot.lore);
        }
        if (!finalSeller.isBlank() && cfg.ignored(finalSeller)) {
            cancelConfirmation(engine, mc, handler, syncId);
            this.targetedItemId = null;
            return;
        }

        this.preBuyInventoryCount = countItemInInventory(mc, confirmLot.itemId);
        engine.clickSlot(syncId, confirmSlot);
        this.awaitingInventoryArrival = true;
        this.awaitingItemId = confirmLot.itemId;
        this.arrivalTimeoutTicks = 20 + RNG.nextInt(10);
        long totalCost = confirmLot.totalPrice > 0L ? confirmLot.totalPrice : confirmLot.unitPrice * Math.max(1, confirmLot.count);
        String label = confirmLot.name != null && !confirmLot.name.isBlank() ? confirmLot.name : confirmLot.itemId;
        this.pendingPurchaseRecord = new PurchaseRecord(
                System.currentTimeMillis(), confirmLot.itemId, label, finalSeller, confirmLot.unitPrice, totalCost, confirmLot.count
        );
        clearTarget();
    }

    private void cancelConfirmation(AutoBuyEngine engine, Minecraft mc, ChestMenu handler, int syncId) {
        this.confirmActionCooldown = AutoBuyFilter.calcPreActionDelayTicks(AutoBuyConfig.cfg());
        this.targetedSeller = null;
        this.targetedSuspicious = false;
        int cancelSlot = findCancelRedButton(handler);
        if (cancelSlot < 0) {
            if (mc.player != null) mc.player.closeContainer();
        } else {
            engine.clickSlot(syncId, cancelSlot);
        }
    }

    private static Lot findConfirmLot(ChestMenu handler) {
        int totalSlots = handler.getRowCount() * 9;
        int mid = RNG.nextInt(Math.max(1, totalSlots / 2));
        for (int pass = 0; pass < 2; pass++) {
            int from = pass == 0 ? mid : 0;
            int to = pass == 0 ? totalSlots : mid;
            for (int i = from; i < to; i++) {
                ItemStack stack = handler.getSlot(i).getItem();
                if (!stack.isEmpty()) {
                    String id = BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
                    if (!id.contains("stained_glass") && !id.contains("concrete") && !id.contains("wool")) {
                        Lot lot = PriceParser.parse(i, stack);
                        if (lot != null && !lot.barrier) return lot;
                    }
                }
            }
        }
        return null;
    }

    private static int findConfirmGreenButton(ChestMenu handler) {
        int totalSlots = handler.getRowCount() * 9;
        int mid = RNG.nextInt(Math.max(1, totalSlots));
        for (int pass = 0; pass < 2; pass++) {
            int from = pass == 0 ? mid : 0;
            int to = pass == 0 ? totalSlots : mid;
            for (int i = from; i < to; i++) {
                String id = BuiltInRegistries.ITEM.getKey(handler.getSlot(i).getItem().getItem()).toString();
                if (id.contains("lime_stained_glass") || id.contains("green_stained_glass")
                        || id.contains("lime_concrete") || id.contains("green_wool") || id.contains("lime_wool")) {
                    return i;
                }
            }
        }
        return -1;
    }

    private static int findCancelRedButton(ChestMenu handler) {
        int totalSlots = handler.getRowCount() * 9;
        for (int i = 0; i < totalSlots; i++) {
            String id = BuiltInRegistries.ITEM.getKey(handler.getSlot(i).getItem().getItem()).toString();
            if (id.contains("red_stained_glass") || id.contains("red_concrete") || id.contains("red_wool")) {
                return i;
            }
        }
        return -1;
    }

    synchronized void onInsufficientFunds() {
        if (!this.awaitingInventoryArrival) return;
        if (this.pendingPurchaseRecord != null) {
            this.pendingPurchaseRecord.success = false;
            this.pendingPurchaseRecord.failReason = "недостаточно средств";
            AutoBuyConfig.cfg().addHistory(this.pendingPurchaseRecord);
        }
        ChatUtils.sendClientMessage("§c[AutoBuy] Недостаточно средств — покупка отменена");
        resetPendingPurchase();
    }

    private static int countItemInInventory(Minecraft mc, String itemId) {
        if (mc.player == null || itemId == null) return 0;
        Inventory inv = mc.player.getInventory();
        int total = 0;
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack stack = inv.getItem(i);
            if (!stack.isEmpty() && BuiltInRegistries.ITEM.getKey(stack.getItem()).toString().equals(itemId)) {
                total += stack.getCount();
            }
        }
        return total;
    }

    void resetPendingPurchase() {
        this.awaitingInventoryArrival = false;
        this.awaitingItemId = null;
        this.preBuyInventoryCount = 0;
        this.arrivalTimeoutTicks = 0;
        this.pendingPurchaseRecord = null;
        this.pendingPurchaseSuspicious = false;
    }

    private void notifyPurchaseSuccess() {
        String name = this.pendingPurchaseRecord != null && this.pendingPurchaseRecord.label != null
                && !this.pendingPurchaseRecord.label.isBlank()
                ? this.pendingPurchaseRecord.label
                : (this.awaitingItemId == null ? "?" : this.awaitingItemId);
        int count = this.pendingPurchaseRecord != null ? this.pendingPurchaseRecord.count : 1;
        String seller = this.pendingPurchaseRecord != null ? this.pendingPurchaseRecord.seller : null;
        long price = this.pendingPurchaseRecord != null
                ? (this.pendingPurchaseRecord.totalPrice > 0L ? this.pendingPurchaseRecord.totalPrice
                : this.pendingPurchaseRecord.pricePerUnit * Math.max(1, count))
                : 0L;

        StringBuilder sb = new StringBuilder();
        sb.append("§a[AutoBuy] Куплено: §f").append(name);
        if (count > 1) sb.append(" §7(×").append(count).append(")");
        if (seller != null && !seller.isBlank()) sb.append(" §7у игрока §f").append(seller);
        if (price > 0L) {
            sb.append(" §7за §6").append(String.format(Locale.ROOT, "%,d", price).replace(',', ' ')).append("$");
            AutoBuyReport.recordPurchase(price);
        }
        ChatUtils.sendClientMessage(sb.toString());
    }

    synchronized void triggerSuspiciousEscape(Minecraft mc) {
        long now = System.currentTimeMillis();
        if (now - this.lastSuspiciousEscapeTime < 3000L) return;
        this.lastSuspiciousEscapeTime = now;

        ChatUtils.sendClientMessage("§c[AutoBuy] Подозрительная цена! Выход в /hub...");
        AutoBuyOverlay.showSuspiciousNotification();
        mc.execute(() -> {
            if (mc.gui.hud != null) {
                mc.gui.hud.setOverlayMessage(Component.literal("§c§lПодозрительная цена! Выход в /hub"), false);
            }
            if (mc.player != null) {
                mc.player.closeContainer();
                if (mc.player.connection != null) {
                    mc.player.connection.sendCommand("hub");
                }
            }
        });
    }
}
