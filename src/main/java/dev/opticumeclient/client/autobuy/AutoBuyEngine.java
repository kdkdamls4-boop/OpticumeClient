package dev.opticumeclient.client.autobuy;

import dev.opticumeclient.client.modules.other.AutoBuyModule;
import dev.opticumeclient.client.util.ChatUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.ContainerScreen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.concurrent.ThreadLocalRandom;

public class AutoBuyEngine {
    public static final AutoBuyEngine INSTANCE = new AutoBuyEngine();

    public static AutoBuyEngine getInstance() {
        return INSTANCE;
    }

    private static Minecraft mc() {
        return Minecraft.getInstance();
    }

    public final PriceAutoParser parser = new PriceAutoParser();
    public final AutoSeller seller = new AutoSeller();
    public final RelistManager relist = new RelistManager();
    public final AutoPay autoPay = new AutoPay();

    private final AutoBuyAfkController afkController = new AutoBuyAfkController();
    private final AutoBuyConfirmProcessor confirmProcessor = new AutoBuyConfirmProcessor();

    private int relistCooldown = -1;
    private int buyCooldownTicks = 0;
    private long lastSlotsHash = 0L;
    private int unchangedHashTicks = 0;
    private int refreshCooldownTicks = 0;
    private int commandCooldownTicks = 0;
    private int noScreenTicks = 0;

    private int pauseBeforeActionTicks = 0;
    private int randomMicroPauseTicks = 0;
    private long lastRefreshCheckMs = 0L;
    private long lastAutoParseMs = 0L;

    private AutoBuyEngine() {
    }

    public void onTick() {
        Minecraft mc = mc();
        if (mc == null || mc.player == null || mc.gameMode == null) {
            if (this.parser.isActive() || this.seller.isActive() || this.relist.isActive()) {
                this.resetRuntimeState();
            }
            return;
        }

        try {
            AutoBuyModule mod = AutoBuyModule.getInstance();
            if (mod != null) mod.syncSettings();
        } catch (Exception e) {
            System.err.println("[OpticumeClient] AutoBuyEngine syncSettings error: " + e.getMessage());
        }

        AutoBuyConfig cfg = AutoBuyConfig.cfg();
        if (cfg.autoPay) {
            try {
                this.autoPay.tick();
            } catch (Exception e) {
                System.err.println("[OpticumeClient] AutoBuyEngine autoPay tick error: " + e.getMessage());
            }
        }

        this.afkController.tickSpeedJitter();

        if (this.randomMicroPauseTicks > 0) {
            this.randomMicroPauseTicks--;
            return;
        }

        boolean wasParserActive = this.parser.isActive();
        try {
            this.parser.tick();
        } catch (Exception e) {
            System.err.println("[OpticumeClient] AutoBuyEngine parser tick error: " + e.getMessage());
            this.parser.stop(false);
        }
        if (wasParserActive && !this.parser.isActive()) {
            this.lastAutoParseMs = System.currentTimeMillis();
        }
        if (this.parser.isActive()) return;

        this.afkController.update(mc, cfg.enabled);

        if (!cfg.enabled) {
            this.confirmProcessor.awaitingConfirmationTicks = 0;
            return;
        }

        if (this.pauseBeforeActionTicks > 0) {
            this.pauseBeforeActionTicks--;
            return;
        }

        try {
            if (ThreadLocalRandom.current().nextInt(2) == 0) this.relist.tick();
        } catch (Exception e) {
            System.err.println("[OpticumeClient] AutoBuyEngine relist tick error: " + e.getMessage());
        }
        if (this.relist.isActive()) return;

        if (cfg.autoSell) {
            try {
                if (ThreadLocalRandom.current().nextInt(2) == 0) this.seller.tick();
            } catch (Exception e) {
                System.err.println("[OpticumeClient] AutoBuyEngine seller tick error: " + e.getMessage());
            }
        } else if (this.seller.isActive()) {
            this.seller.stop();
        }
        if (this.seller.isActive()) return;

        try {
            this.confirmProcessor.tickAwaitingConfirmation(mc);
            if (this.checkAutoParseTimer(mc, cfg)) return;
            this.checkAutoRelistTimer();
            this.processAuctionScreen(mc);
            this.confirmProcessor.process(this, mc);
            this.processAutoRefresh(mc);
        } catch (Exception e) {
            System.err.println("[OpticumeClient] AutoBuyEngine core pipeline error: " + e.getMessage());
        }
    }

    private boolean checkAutoParseTimer(Minecraft mc, AutoBuyConfig cfg) {
        if (!PriceAutoParser.canRunMarketAnalysis(mc)) {
            return false;
        }
        if (!cfg.autoParse || this.confirmProcessor.awaitingInventoryArrival
                || this.confirmProcessor.awaitingConfirmationTicks > 0
                || this.parser.isActive() || this.relist.isActive() || this.seller.isActive()) {
            return false;
        }
        if (mc.gui != null && mc.gui.screen() instanceof ContainerScreen gcs && isConfirmScreen(gcs)) {
            return false;
        }
        boolean hasEnabled = false;
        boolean hasUnpriced = false;
        for (ItemEntry e : cfg.entries) {
            if (e != null && e.enabled) {
                hasEnabled = true;
                if (e.maxUnitPrice <= 0L) {
                    hasUnpriced = true;
                }
            }
        }
        if (!hasEnabled) return false;

        long now = System.currentTimeMillis();
        long intervalMs = Math.max(60L, cfg.parseIntervalSeconds) * 1000L;
        if (this.lastAutoParseMs == 0L) {
            this.lastAutoParseMs = now;
            if (!hasUnpriced) {
                return false;
            }
        } else if (now - this.lastAutoParseMs < intervalMs) {
            return false;
        }

        this.lastAutoParseMs = now;
        this.parser.start();
        return this.parser.isActive();
    }

    /**
     * Handles incoming server packets for AutoBuy tracking/cooldowns.
     * @return {@code true} if the packet should be cancelled/suppressed.
     */
    public boolean onReceivePacket(Packet<?> packet) {
        return AutoBuyPacketHandler.handleReceivePacket(this, packet);
    }

    void applyCommandCooldown(int ticks) {
        this.commandCooldownTicks = Math.max(this.commandCooldownTicks, ticks);
    }

    private void processAutoRefresh(Minecraft mc) {
        AutoBuyConfig cfg = AutoBuyConfig.cfg();
        if (!cfg.autoRefresh || mc == null || mc.gui == null) return;
        if (mc.gui.screen() instanceof ContainerScreen gcs && isAuctionScreen(gcs)) {
            ChestMenu handler = gcs.getMenu();
            int lotSlotsCount = (handler.getRowCount() - 1) * 9;
            long hash = AutoBuyFilter.computeSlotsHash(handler, lotSlotsCount);
            long nowMs = System.currentTimeMillis();
            if (nowMs - this.lastRefreshCheckMs >= 120L) {
                this.lastRefreshCheckMs = nowMs;
                if (hash != this.lastSlotsHash) {
                    this.lastSlotsHash = hash;
                    this.unchangedHashTicks = 0;
                    if (this.refreshCooldownTicks <= 0) {
                        this.triggerRefreshClick(handler, handler.containerId, handler.getRowCount());
                        this.refreshCooldownTicks = AutoBuyFilter.calcRefreshDelayTicks(cfg);
                    }
                } else {
                    this.unchangedHashTicks++;
                    if (this.unchangedHashTicks >= 1 + ThreadLocalRandom.current().nextInt(2) && this.refreshCooldownTicks <= 0) {
                        this.triggerRefreshClick(handler, handler.containerId, handler.getRowCount());
                        this.refreshCooldownTicks = AutoBuyFilter.calcRefreshDelayTicks(cfg);
                        this.unchangedHashTicks = 0;
                    }
                }
            }
        }
    }

    private void checkAutoRelistTimer() {
        AutoBuyConfig cfg = AutoBuyConfig.cfg();
        if (!cfg.enabled) {
            this.relistCooldown = -1;
            return;
        }
        if (cfg.autoRelist) {
            if (this.relistCooldown < 0) {
                this.relistCooldown = Math.max(5, cfg.relistIntervalSeconds * 10) + AutoBuyFilter.randomBetween(-20, 50);
            }
            if (--this.relistCooldown <= 0) {
                int base = Math.max(5, cfg.relistIntervalSeconds * 10);
                this.relistCooldown = base + AutoBuyFilter.randomBetween(-base / 4, base / 3);
                if (ThreadLocalRandom.current().nextInt(3) == 0) {
                    this.relistCooldown += AutoBuyFilter.randomBetween(5, 20);
                } else {
                    this.relist.start();
                }
                return;
            }
        } else {
            this.relistCooldown = -1;
        }
        this.pauseBeforeActionTicks = Math.max(0, AutoBuyFilter.calcPreActionDelayTicks(cfg) - 1);
    }

    public void resetRuntimeState() {
        this.parser.stop(false);
        this.seller.stop();
        this.relist.stop();
        this.confirmProcessor.resetPendingPurchase();
        this.confirmProcessor.clearTarget();
        this.pauseBeforeActionTicks = 0;
        this.randomMicroPauseTicks = 0;
    }

    public void onPlayerTeleport() {
        Minecraft mc = mc();
        AutoBuyConfig cfg = AutoBuyConfig.cfg();
        AutoBuyModule mod = AutoBuyModule.getInstance();
        boolean parserWasActive = this.parser.isActive();
        boolean activeRuntime = cfg.enabled || parserWasActive || this.seller.isActive() || this.relist.isActive()
                || (mod != null && mod.isEnabled());
        this.resetRuntimeState();
        if (activeRuntime) {
            cfg.enabled = false;
            if (mod != null && mc != null) {
                mc.execute(() -> mod.setEnabled(false));
            }
            AutoBuyConfig.save();
            if (mc != null && mc.player != null) {
                ChatUtils.sendClientMessage("§c[AutoBuy] Персонаж телепортировался — AutoBuy отключён!");
            }
        }
    }

    private void processAuctionScreen(Minecraft mc) {
        if (mc == null || mc.gui == null) return;
        AutoBuyConfig cfg = AutoBuyConfig.cfg();
        if (this.buyCooldownTicks > 0) this.buyCooldownTicks--;
        if (this.refreshCooldownTicks > 0) this.refreshCooldownTicks--;
        if (this.commandCooldownTicks > 0) this.commandCooldownTicks--;

        if (ThreadLocalRandom.current().nextInt(20) == 0) {
            this.randomMicroPauseTicks = AutoBuyFilter.randomBetween(1, 3);
            return;
        }

        Screen screen = mc.gui.screen();
        if (!(screen instanceof ContainerScreen gcs)) {
            this.unchangedHashTicks = 0;
            if (screen == null) {
                this.noScreenTicks++;
                if (this.noScreenTicks >= Math.max(1, AutoBuyFilter.calcCommandCooldownTicks(cfg) / 2)) {
                    this.reopenAuction(mc);
                }
            } else {
                this.noScreenTicks = 0;
            }
            return;
        }

        this.noScreenTicks = 0;
        if (!isAuctionScreen(gcs)) {
            this.unchangedHashTicks = 0;
            return;
        }
        if (this.buyCooldownTicks > 0) return;

        ChestMenu handler = gcs.getMenu();
        int syncId = handler.containerId;
        int rows = handler.getRowCount();
        int lotSlotsCount = (rows - 1) * 9;
        if (this.checkAndCorrectSort(handler, syncId)) return;

        long hash = AutoBuyFilter.computeSlotsHash(handler, lotSlotsCount);
        if (hash != this.lastSlotsHash) {
            this.unchangedHashTicks = 0;
            this.lastSlotsHash = hash;
        } else {
            this.unchangedHashTicks++;
        }

        ArrayList<Lot> lots = new ArrayList<>();
        for (int slot = 0; slot < lotSlotsCount; slot++) {
            ItemStack stack = handler.getSlot(slot).getItem();
            Lot lot = PriceParser.parse(slot, stack);
            if (lot != null && !lot.barrier) lots.add(lot);
        }

        Lot chosenLot = null;
        ItemEntry chosenEntry = null;
        for (Lot lot : lots) {
            ItemEntry entry = AutoBuyFilter.findBestMatchingEntry(mc, cfg, lot, this.confirmProcessor.targetedSeller);
            if (entry != null) {
                chosenLot = lot;
                chosenEntry = entry;
                break;
            }
        }

        if (chosenLot != null && chosenEntry != null) {
            this.confirmProcessor.setTargetFromLot(chosenLot, chosenEntry);
            if (this.confirmProcessor.targetedSuspicious) {
                AutoBuyOverlay.showSuspiciousNotification();
                if (mc.gui.hud != null) {
                    mc.gui.hud.setOverlayMessage(Component.literal("§c§lПодозрительная цена!"), false);
                }
            }
            this.buyCooldownTicks = AutoBuyFilter.calcBuyClickDelayTicks(cfg);
            if (ThreadLocalRandom.current().nextInt(8) == 0) {
                this.buyCooldownTicks += Math.max(1, AutoBuyFilter.calcPreActionDelayTicks(cfg));
                this.confirmProcessor.targetedItemId = null;
                this.confirmProcessor.targetedSeller = null;
                this.confirmProcessor.targetedSuspicious = false;
                return;
            }
            this.clickSlot(syncId, chosenLot.slot);
            if (this.confirmProcessor.awaitingConfirmationTicks <= 0) {
                this.confirmProcessor.awaitingConfirmationTicks = 60;
            }
        }
    }

    private boolean checkAndCorrectSort(ChestMenu handler, int syncId) {
        int hopperSlot = AuctionSortMode.findButton(handler);
        if (hopperSlot < 0) return false;
        AuctionSortMode currentMode = AuctionSortMode.current(handler.getSlot(hopperSlot).getItem());
        if (currentMode != null && currentMode != AuctionSortMode.NEWEST) {
            this.clickSlot(syncId, hopperSlot);
            this.buyCooldownTicks = Math.max(this.buyCooldownTicks, 6);
            this.lastSlotsHash = 0L;
            this.unchangedHashTicks = 0;
            return true;
        }
        return false;
    }

    private void reopenAuction(Minecraft mc) {
        AutoBuyConfig cfg = AutoBuyConfig.cfg();
        if (this.commandCooldownTicks <= 0 && mc != null && mc.player != null && mc.player.connection != null) {
            mc.player.connection.sendCommand("ah");
            this.commandCooldownTicks = AutoBuyFilter.calcCommandCooldownTicks(cfg);
        }
    }

    public static boolean isAuctionScreen(ContainerScreen gcs) {
        return AutoBuyFilter.isAuctionScreen(gcs);
    }

    private void triggerRefreshClick(ChestMenu handler, int syncId, int rows) {
        if (this.refreshCooldownTicks > 0) return;
        int total = rows * 9;
        int slot = -1;
        int cfgSlot = AutoBuyConfig.cfg().refreshSlot;
        if (cfgSlot >= 0 && cfgSlot < total) {
            ItemStack stack = handler.getSlot(cfgSlot).getItem();
            if (!stack.isEmpty() && BuiltInRegistries.ITEM.getKey(stack.getItem()).toString().equals("minecraft:emerald")) {
                slot = cfgSlot;
            }
        }
        if (slot < 0) {
            slot = AutoBuyFilter.findSlotWithItem(handler, (rows - 1) * 9, total, "minecraft:emerald");
        }
        if (slot >= 0) {
            this.clickSlot(syncId, slot);
            this.refreshCooldownTicks = AutoBuyFilter.calcRefreshDelayTicks(AutoBuyConfig.cfg());
            this.lastSlotsHash = 0L;
            this.unchangedHashTicks = 0;
        }
    }

    public static boolean isConfirmScreen(ContainerScreen gcs) {
        return AutoBuyFilter.isConfirmScreen(gcs);
    }

    public synchronized void onInsufficientFunds() {
        this.confirmProcessor.onInsufficientFunds();
    }

    void clickSlot(int syncId, int slot) {
        Minecraft mc = mc();
        if (mc != null && mc.gameMode != null && mc.player != null) {
            mc.gameMode.handleContainerInput(syncId, slot, 0, ContainerInput.PICKUP, mc.player);
        }
    }

    public static boolean isSuspiciousPrice(Lot lot) {
        return AutoBuyFilter.isSuspiciousPrice(lot);
    }

    public synchronized void triggerSuspiciousEscape() {
        Minecraft mc = mc();
        if (mc != null) {
            this.confirmProcessor.triggerSuspiciousEscape(mc);
        }
    }

    public void forceRefresh() {
        Minecraft mc = mc();
        this.refreshCooldownTicks = 0;
        this.lastSlotsHash = 0L;
        this.unchangedHashTicks = 999;
        this.lastRefreshCheckMs = 0L;
        if (mc != null && mc.gui != null && mc.gui.screen() instanceof ContainerScreen gcs && isAuctionScreen(gcs)) {
            ChestMenu handler = gcs.getMenu();
            this.triggerRefreshClick(handler, handler.containerId, handler.getRowCount());
        }
    }
}
