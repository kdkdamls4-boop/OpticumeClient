package dev.opticumeclient.client.autobuy;

import dev.opticumeclient.client.modules.other.AutoBuyModule;
import dev.opticumeclient.client.util.ChatUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.ContainerScreen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

public class PriceAutoParser {
    private static final Minecraft mc = Minecraft.getInstance();
    private static final int MAX_PAGE_SCANS = 25;

    private State state = State.IDLE;
    private List<ItemEntry> parseEntries = new ArrayList<>();
    private int currentIndex = 0;
    private int tickDelay = 0;
    private long minFoundPrice = -1L;
    private int pageScanCount = 0;
    private long lastScreenHash = 0L;
    private int timeoutTicks = 0;
    private int sortClicksRemaining = 0;
    private String currentItemLabel = "";
    private long prevHash = 0L;
    private int stableHashCount = 0;
    private AuctionSortMode targetSortMode = null;
    private boolean wasAutoBuyEnabled = false;
    private boolean allowDefaultFallback = true;
    private int updatedCount = 0;
    private int notFoundCount = 0;

    public static boolean canRunMarketAnalysis(Minecraft client) {
        return client != null && client.player != null && client.player.connection != null && !client.isLocalServer();
    }

    public synchronized void start() {
        this.startMarketAnalysis(null, false);
    }

    public synchronized void startMarketAnalysis(List<ItemEntry> explicitEntries, boolean allowDefaultFallback) {
        boolean prevAutoBuy = (this.state != State.IDLE && this.wasAutoBuyEnabled) || AutoBuyConfig.cfg().enabled;
        if (this.state != State.IDLE) {
            this.stop(false);
        }
        if (!canRunMarketAnalysis(mc)) {
            if (prevAutoBuy && !AutoBuyConfig.cfg().enabled) {
                AutoBuyConfig.cfg().enabled = true;
            }
            ChatUtils.sendClientMessage("§e[AutoBuy] Анализ рынка доступен только на сетевом сервере");
            return;
        }

        this.parseEntries = new ArrayList<>();
        List<ItemEntry> source = explicitEntries != null ? explicitEntries : AutoBuyConfig.cfg().entries;
        for (ItemEntry e : source) {
            if (e != null && e.enabled) {
                this.parseEntries.add(e);
            }
        }
        if (this.parseEntries.isEmpty()) {
            if (prevAutoBuy && !AutoBuyConfig.cfg().enabled) {
                AutoBuyConfig.cfg().enabled = true;
            }
            ChatUtils.sendClientMessage("§e[AutoBuy] Нет включённых предметов для парсинга");
            return;
        }

        this.currentIndex = 0;
        this.tickDelay = 0;
        this.timeoutTicks = 0;
        this.sortClicksRemaining = 0;
        this.allowDefaultFallback = allowDefaultFallback;
        this.updatedCount = 0;
        this.notFoundCount = 0;
        this.wasAutoBuyEnabled = prevAutoBuy;
        AutoBuyConfig.cfg().enabled = false;
        AutoBuyModule mod = AutoBuyModule.getInstance();
        if (mod != null && mod.isEnabled()) {
            mod.setEnabled(false);
        }

        this.currentItemLabel = "сортировка";
        this.state = State.PRE_OPEN;
        ChatUtils.sendClientMessage("§b[AutoBuy] Запуск анализа рынка: " + this.parseEntries.size() + " предмет(ов)");
    }

    public synchronized void stop() {
        this.stop(false);
    }

    public synchronized void stop(boolean restoreAutoBuy) {
        boolean shouldRestore = restoreAutoBuy && this.wasAutoBuyEnabled;
        this.wasAutoBuyEnabled = false;
        this.state = State.IDLE;
        this.parseEntries.clear();
        this.currentIndex = 0;
        this.currentItemLabel = "";
        this.targetSortMode = null;
        this.minFoundPrice = -1L;
        this.allowDefaultFallback = true;
        this.updatedCount = 0;
        this.notFoundCount = 0;
        if (shouldRestore) {
            AutoBuyConfig.cfg().enabled = true;
            AutoBuyModule mod = AutoBuyModule.getInstance();
            if (mod != null && !mod.isEnabled()) {
                mod.setEnabled(true);
            }
            AutoBuyConfig.save();
        }
    }

    public boolean isActive() {
        return this.state != State.IDLE;
    }

    public String statusLine() {
        if (this.state == State.IDLE) return "Парсер цен: ожидание";
        int current = Math.min(this.currentIndex + 1, Math.max(1, this.parseEntries.size()));
        return "Парсер: " + current + "/" + this.parseEntries.size() + " — " + this.currentItemLabel;
    }

    public synchronized void tick() {
        if (this.state == State.IDLE) return;
        if (mc.player == null || mc.player.connection == null) {
            this.stop();
            return;
        }
        if (this.tickDelay > 0) {
            this.tickDelay--;
            return;
        }

        switch (this.state) {
            case PRE_OPEN -> this.handlePreOpen();
            case PRE_WAIT -> this.handlePreWait();
            case PRE_SORT -> this.handlePreSort();
            case NEXT -> this.handleNext();
            case WAIT_SCREEN -> this.handleWaitScreen();
            case SCAN -> this.handleScan();
            case WAIT_PAGE -> this.handleWaitPage();
            case ADVANCE -> this.handleAdvance();
            case POST_OPEN -> this.handlePostOpen();
            case POST_WAIT -> this.handlePostWait();
            case POST_SORT -> this.handlePostSort();
            default -> this.stop();
        }
    }

    private void closeAnyOpenScreen() {
        if (mc == null || mc.gui == null) return;
        if (mc.gui.screen() instanceof AbstractContainerScreen<?>) {
            if (mc.player != null) {
                mc.player.closeContainer();
            }
        } else if (mc.gui.screen() != null) {
            mc.gui.setScreen(null);
        }
    }

    private void handlePreOpen() {
        if (this.isAuctionScreen()) {
            this.prepareSort(AuctionSortMode.CHEAPEST_PER_UNIT, 4, State.PRE_SORT);
        } else if (mc.gui.screen() != null) {
            this.closeAnyOpenScreen();
            this.tickDelay = 6;
        } else {
            mc.player.connection.sendCommand("ah");
            this.state = State.PRE_WAIT;
            this.timeoutTicks = 60;
        }
    }

    private void handlePreWait() {
        if (this.isAuctionScreen()) {
            this.prepareSort(AuctionSortMode.CHEAPEST_PER_UNIT, 4, State.PRE_SORT);
        } else if (--this.timeoutTicks <= 0) {
            this.state = State.NEXT;
            this.tickDelay = 8;
        }
    }

    private void handlePreSort() {
        if (!this.isAuctionScreen()) {
            this.state = State.NEXT;
            this.tickDelay = 8;
            return;
        }
        ChestMenu handler = this.getScreenHandler();
        int slot = AuctionSortMode.findButton(handler);
        if (slot < 0) {
            ChatUtils.sendClientMessage("§e[AutoBuy] Воронка «Сортировка» не найдена");
            this.state = State.NEXT;
            this.tickDelay = 8;
            return;
        }
        AuctionSortMode current = AuctionSortMode.current(handler.getSlot(slot).getItem());
        if ((this.targetSortMode != null && current == this.targetSortMode) || this.sortClicksRemaining <= 0) {
            this.state = State.NEXT;
            this.tickDelay = 8;
        } else {
            this.clickSlot(handler.containerId, slot);
            this.sortClicksRemaining--;
            this.tickDelay = 6;
        }
    }

    private void handlePostOpen() {
        this.currentItemLabel = "сортировка";
        if (this.isAuctionScreen()) {
            this.prepareSort(AuctionSortMode.NEWEST, 2, State.POST_SORT);
        } else if (mc.gui.screen() != null) {
            this.closeAnyOpenScreen();
            this.tickDelay = 6;
        } else {
            mc.player.connection.sendCommand("ah");
            this.state = State.POST_WAIT;
            this.timeoutTicks = 60;
        }
    }

    private void handlePostWait() {
        if (this.isAuctionScreen()) {
            this.prepareSort(AuctionSortMode.NEWEST, 2, State.POST_SORT);
        } else if (--this.timeoutTicks <= 0) {
            this.finish();
        }
    }

    private void handlePostSort() {
        if (!this.isAuctionScreen()) {
            this.finish();
            return;
        }
        ChestMenu handler = this.getScreenHandler();
        int slot = AuctionSortMode.findButton(handler);
        if (slot < 0) {
            this.finish();
            return;
        }
        AuctionSortMode current = AuctionSortMode.current(handler.getSlot(slot).getItem());
        if ((this.targetSortMode != null && current == this.targetSortMode) || this.sortClicksRemaining <= 0) {
            this.finish();
        } else {
            this.clickSlot(handler.containerId, slot);
            this.sortClicksRemaining--;
            this.tickDelay = 6;
        }
    }

    private void finish() {
        AutoBuyConfig.cfg().lastMarketParseAt = System.currentTimeMillis();
        if (this.notFoundCount > 0) {
            ChatUtils.sendClientMessage("§a[AutoBuy] Анализ рынка завершён! Обновлено: §f" + this.updatedCount
                    + "§a, не найдено на /ah: §e" + this.notFoundCount + " §7(оставлены с ценой 0)");
        } else {
            ChatUtils.sendClientMessage("§a[AutoBuy] Парсинг цен окончен! Обновлено: " + this.updatedCount + " предм.");
        }
        this.closeAnyOpenScreen();
        if (this.wasAutoBuyEnabled) {
            AutoBuyConfig.cfg().enabled = true;
            AutoBuyModule mod = AutoBuyModule.getInstance();
            if (mod != null && !mod.isEnabled()) {
                mod.setEnabled(true);
            }
        }
        AutoBuyConfig.save();
        this.stop(false);
    }

    private void handleNext() {
        if (this.currentIndex >= this.parseEntries.size()) {
            this.state = State.POST_OPEN;
            this.timeoutTicks = 60;
            this.tickDelay = 4;
            return;
        }
        ItemEntry entry = this.parseEntries.get(this.currentIndex);
        String label = entry.displayName != null && !entry.displayName.isBlank() ? entry.displayName : entry.itemId;
        if (entry.loreKeyword != null && !entry.loreKeyword.isBlank()) {
            label = label + " [" + entry.loreKeyword + "]";
        }

        this.currentItemLabel = label;
        this.minFoundPrice = -1L;
        this.pageScanCount = 0;
        this.lastScreenHash = 0L;
        if (mc.gui.screen() != null) {
            this.closeAnyOpenScreen();
            this.tickDelay = 4;
        } else {
            String rawQuery = entry.query();
            String query = rawQuery == null ? "" : rawQuery.replaceAll("[«»\"']", "").trim();
            if (query.isEmpty()) {
                this.currentIndex++;
                this.tickDelay = 2;
                return;
            }
            mc.player.connection.sendCommand("ah search " + query);
            this.state = State.WAIT_SCREEN;
            this.tickDelay = 0;
            this.timeoutTicks = 60;
        }
    }

    private void handleWaitScreen() {
        if (--this.timeoutTicks <= 0) {
            this.commitPriceAndAdvance();
        } else if (this.isAuctionScreen()) {
            this.startScan();
        }
    }

    private void startScan() {
        this.state = State.SCAN;
        this.timeoutTicks = 14;
        this.prevHash = 0L;
        this.stableHashCount = 0;
    }

    private void handleScan() {
        if (!this.isAuctionScreen()) {
            this.commitPriceAndAdvance();
            return;
        }
        ChestMenu handler = this.getScreenHandler();
        int rows = handler.getRowCount();
        int lotCount = (rows - 1) * 9;
        ItemEntry entry = this.parseEntries.get(this.currentIndex);
        int nonEmptyCount = 0;

        for (int i = 0; i < lotCount; i++) {
            ItemStack stack = handler.getSlot(i).getItem();
            if (!stack.isEmpty()) nonEmptyCount++;
            Lot lot = PriceParser.parse(i, stack);
            if (lot != null && !lot.barrier
                    && !AutoBuyFilter.isSuspiciousPrice(lot)
                    && ItemMatcher.matchesForParser(entry, lot)
                    && (this.minFoundPrice < 0L || lot.unitPrice < this.minFoundPrice)) {
                this.minFoundPrice = lot.unitPrice;
            }
        }

        long hash = this.computeSlotsHash(handler, lotCount);
        if (hash == this.prevHash) {
            this.stableHashCount++;
        } else {
            this.stableHashCount = 0;
            this.prevHash = hash;
        }

        this.timeoutTicks--;
        boolean isStable = nonEmptyCount > 0 && this.stableHashCount >= 2;
        if (isStable || this.timeoutTicks <= 0) {
            boolean canAdvancePage = this.isArmorPiece(entry) && this.minFoundPrice < 0L && this.pageScanCount + 1 < MAX_PAGE_SCANS;
            if (!canAdvancePage) {
                this.commitPriceAndAdvance();
            } else {
                int nextPageSlot = this.findNextPageButton(handler, rows);
                if (nextPageSlot < 0) {
                    this.commitPriceAndAdvance();
                } else {
                    this.lastScreenHash = this.computeSlotsHash(handler, lotCount);
                    this.clickSlot(handler.containerId, nextPageSlot);
                    this.state = State.WAIT_PAGE;
                    this.tickDelay = 3;
                    this.timeoutTicks = 30;
                    this.pageScanCount++;
                }
            }
        }
    }

    private void handleWaitPage() {
        if (!this.isAuctionScreen()) {
            this.commitPriceAndAdvance();
            return;
        }
        ChestMenu handler = this.getScreenHandler();
        int lotCount = (handler.getRowCount() - 1) * 9;
        if (this.computeSlotsHash(handler, lotCount) != this.lastScreenHash) {
            this.startScan();
        } else if (--this.timeoutTicks <= 0) {
            this.commitPriceAndAdvance();
        }
    }

    private void handleAdvance() {
        if (mc.gui.screen() != null) {
            this.closeAnyOpenScreen();
            this.tickDelay = 4;
        } else {
            this.currentIndex++;
            this.state = State.NEXT;
            this.tickDelay = 4;
        }
    }

    private void commitPriceAndAdvance() {
        ItemEntry entry = this.parseEntries.get(this.currentIndex);
        AutoBuyConfig cfg = AutoBuyConfig.cfg();
        boolean updated = applyParsedPrice(entry, this.minFoundPrice, cfg, this.allowDefaultFallback);
        if (updated) {
            this.updatedCount++;
        } else {
            this.notFoundCount++;
        }
        AutoBuyConfig.save();
        this.state = State.ADVANCE;
        this.tickDelay = 2;
    }

    public static boolean applyParsedPrice(ItemEntry entry, long minFoundPrice, AutoBuyConfig cfg, boolean allowDefaultFallback) {
        if (entry == null || cfg == null) {
            return false;
        }
        int pct = Math.max(1, Math.min(100, cfg.parsePercent));
        if (minFoundPrice > 0L) {
            entry.marketPrice = minFoundPrice;
            entry.maxUnitPrice = minFoundPrice * pct / 100L;
            return true;
        }
        if (allowDefaultFallback && entry.maxUnitPrice <= 0L && cfg.defaultPriceIfMissing > 0L) {
            entry.maxUnitPrice = cfg.defaultPriceIfMissing * pct / 100L;
            return true;
        }
        return false;
    }

    private void prepareSort(AuctionSortMode target, int fallbackClicks, State nextState) {
        this.targetSortMode = target;
        this.sortClicksRemaining = fallbackClicks;
        AuctionSortMode current = AuctionSortMode.current(this.getScreenHandler());
        if (current != null) {
            this.sortClicksRemaining = current.clicksTo(target);
        }
        this.state = nextState;
        this.tickDelay = 6;
    }

    private boolean isAuctionScreen() {
        return mc.gui.screen() instanceof ContainerScreen gcs && AutoBuyEngine.isAuctionScreen(gcs);
    }

    private ChestMenu getScreenHandler() {
        return ((ContainerScreen) mc.gui.screen()).getMenu();
    }

    private boolean isArmorPiece(ItemEntry e) {
        if (e == null || e.itemId == null) return false;
        return e.itemId.endsWith("_helmet") || e.itemId.endsWith("_chestplate")
                || e.itemId.endsWith("_leggings") || e.itemId.endsWith("_boots");
    }

    private int findNextPageButton(ChestMenu handler, int rows) {
        int from = (rows - 1) * 9;
        int to = rows * 9;
        int slot = -1;
        for (int i = from; i < to; i++) {
            ItemStack stack = handler.getSlot(i).getItem();
            if (!stack.isEmpty()) {
                String id = BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
                if (id.equals("minecraft:lime_dye") || id.equals("minecraft:green_dye")) {
                    slot = i;
                }
            }
        }
        return slot;
    }

    private long computeSlotsHash(ChestMenu handler, int count) {
        long h = 1L;
        for (int i = 0; i < count; i++) {
            ItemStack stack = handler.getSlot(i).getItem();
            h = h * 31L + (stack.isEmpty() ? 0L : BuiltInRegistries.ITEM.getId(stack.getItem()) * 113L + stack.getCount());
        }
        return h;
    }

    private void clickSlot(int syncId, int slot) {
        if (mc.gameMode != null && mc.player != null) {
            mc.gameMode.handleContainerInput(syncId, slot, 0, ContainerInput.PICKUP, mc.player);
        }
    }

    private enum State {
        IDLE, PRE_OPEN, PRE_WAIT, PRE_SORT, NEXT, WAIT_SCREEN, SCAN, WAIT_PAGE, ADVANCE, POST_OPEN, POST_WAIT, POST_SORT
    }
}
