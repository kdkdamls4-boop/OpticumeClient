package dev.opticumeclient.client.ui.bots;

import dev.opticumeclient.client.bots.BotSession;
import dev.opticumeclient.client.bots.BotSessionManager;
import dev.opticumeclient.client.bots.SessionState;
import dev.opticumeclient.client.gui.SystemTheme;
import dev.opticumeclient.client.render.ColorUtils;
import dev.opticumeclient.client.render.Render2DHelper;
import dev.opticumeclient.client.render.ThemeManager;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/**
 * Right details panel (telemetry, inventory/minimap/chat view, inline controls) for {@link ScreenBots}.
 */
final class BotDetailsPanel {
    private static final float SLOT_GAP = 3f;
    private static final Minecraft mc = Minecraft.getInstance();

    enum ViewMode {
        INVENTORY, SCREEN, CHAT
    }

    private ViewMode view = ViewMode.INVENTORY;
    private final Map<BotSession, BotMiniMap> miniMaps = new IdentityHashMap<>();

    void pruneMiniMaps(List<BotSession> sessions) {
        miniMaps.keySet().removeIf(session -> {
            if (sessions.contains(session)) return false;
            miniMaps.get(session).release();
            return true;
        });
    }

    void releaseAllMiniMaps() {
        for (BotMiniMap miniMap : miniMaps.values()) {
            miniMap.release();
        }
        miniMaps.clear();
    }

    void render(ScreenBots host, GuiGraphicsExtractor context, BotSession session,
                float x, float y, float w, float h, int mouseX, int mouseY) {
        BotSessionManager manager = BotSessionManager.getInstance();
        boolean onScreen = manager.isForeground(session);
        LocalPlayer player = onScreen ? mc.player : session.getPlayer();
        ClientLevel level = onScreen ? mc.level : session.getWorld();
        if (level == null) player = null;

        float ix = x + 10f;
        float iw = w - 20f;
        float cy = y + 9f;

        Render2DHelper.drawScaledText(context, Render2DHelper.trimToWidth(ScreenBots.displayName(session), 0.96f, iw - 90f),
                ix, cy, SystemTheme.foreground(), 0.96f, false);
        String state = onScreen ? "На экране" : ScreenBots.stateText(session);
        float stateW = Render2DHelper.getTextWidth(state, 0.72f);
        Render2DHelper.drawScaledText(context, state, ix + iw - stateW, cy + 1.5f, SystemTheme.mutedFg(), 0.72f, false);
        cy += 16f;

        float hp = player != null ? player.getHealth() : 0f;
        float maxHp = player != null ? Math.max(1f, player.getMaxHealth()) : 20f;
        String hpText = player != null ? Math.round(hp) + " / " + Math.round(maxHp) : "— / —";
        Render2DHelper.drawScaledText(context, hpText, ix, cy, SystemTheme.mutedFg(), 0.72f, false);
        float barX = ix + Render2DHelper.getTextWidth(hpText, 0.72f) + 8f;
        float barW = Math.max(20f, ix + iw - barX);
        Render2DHelper.drawRoundedRectFloat(context, barX, cy + 2.5f, barW, 3f, 1.5f, SystemTheme.fade(SystemTheme.border(), 0.6f));
        if (player != null) {
            float ratio = Mth.clamp(hp / maxHp, 0f, 1f);
            Render2DHelper.drawRoundedRectFloat(context, barX, cy + 2.5f, Math.max(3f, barW * ratio), 3f, 1.5f,
                    hp <= 6f ? ScreenBots.RED : ScreenBots.GREEN);
        }
        cy += 13f;

        float tileH = 24f;
        float tileGap = 5f;
        float tileW = (iw - tileGap * 2f) / 3f;
        String position = "—";
        String ping = "—";
        if (player != null) {
            String dimension = level.dimension() == Level.NETHER ? "Ад" : level.dimension() == Level.END ? "Энд" : "Мир";
            position = dimension + " " + player.getBlockX() + " " + player.getBlockY() + " " + player.getBlockZ();
            ping = ping(player) + " мс";
        }
        tile(context, ix, cy, tileW, tileH, "Сервер", ScreenBots.serverOf(session));
        tile(context, ix + tileW + tileGap, cy, tileW, tileH, "Позиция", position);
        tile(context, ix + (tileW + tileGap) * 2f, cy, tileW, tileH, "Пинг", ping);
        cy += tileH + 7f;

        float rowGap = 5f;
        float controlsY = y + h - 9f - (ScreenBots.BTN_H * 3f + rowGap * 2f);
        String label = switch (view) {
            case INVENTORY -> "Инвентарь";
            case SCREEN -> "Экран бота";
            case CHAT -> "Чат бота";
        };
        Render2DHelper.drawScaledText(context, label, ix, cy, SystemTheme.mutedFg(), 0.70f, false);
        float viewY = cy + 11f;
        float viewH = Math.max(30f, controlsY - 8f - viewY);
        switch (view) {
            case INVENTORY -> renderInventory(host, context, player, ix, viewY, iw, viewH, cy, mouseX, mouseY);
            case SCREEN -> renderMiniScreen(context, session, player, level, ix, viewY, iw, viewH, mouseX, mouseY);
            case CHAT -> renderChatLog(context, session, ix, viewY, iw, viewH);
        }

        renderControls(host, context, session, ix, controlsY, iw, rowGap, mouseX, mouseY);
    }

    private void tile(GuiGraphicsExtractor context, float x, float y, float w, float h, String title, String value) {
        Render2DHelper.drawRoundedRectFloat(context, x, y, w, h, 4f, SystemTheme.fade(SystemTheme.elevated(), 0.72f));
        float tw = Render2DHelper.getTextWidth(title, 0.62f);
        Render2DHelper.drawScaledText(context, title, x + (w - tw) * 0.5f, y + 3.5f, SystemTheme.mutedFg(), 0.62f, false);
        String vTrim = Render2DHelper.trimToWidth(value, 0.70f, w - 8f);
        float vw = Render2DHelper.getTextWidth(vTrim, 0.70f);
        Render2DHelper.drawScaledText(context, vTrim, x + (w - vw) * 0.5f, y + 12.5f, SystemTheme.foreground(), 0.70f, false);
    }

    private void renderInventory(ScreenBots host, GuiGraphicsExtractor context, LocalPlayer player,
                                 float x, float y, float w, float h, float labelY, int mouseX, int mouseY) {
        float sectionGap = 5f;
        float slot = Math.min((w - SLOT_GAP * 8f) / 9f, (h - SLOT_GAP * 4f - sectionGap * 2f) / 5f);
        slot = Math.max(10f, Math.min(slot, 32f));
        float gridW = slot * 9f + SLOT_GAP * 8f;
        float gx = x + (w - gridW) / 2f;

        ItemStack hovered = ItemStack.EMPTY;
        context.enableScissor(Math.round(x), Math.round(y), Math.round(x + w), Math.round(y + h));
        try {
            EquipmentSlot[] armor = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
            for (int col = 0; col < armor.length; col++) {
                ItemStack stack = player != null ? player.getItemBySlot(armor[col]) : ItemStack.EMPTY;
                if (slot(host, context, stack, gx + col * (slot + SLOT_GAP), y, slot, false, mouseX, mouseY)) hovered = stack;
            }
            ItemStack offhand = player != null ? player.getItemBySlot(EquipmentSlot.OFFHAND) : ItemStack.EMPTY;
            if (slot(host, context, offhand, gx + 8f * (slot + SLOT_GAP), y, slot, false, mouseX, mouseY)) hovered = offhand;

            float rowsY = y + slot + sectionGap + SLOT_GAP;
            for (int row = 0; row < 3; row++) {
                for (int col = 0; col < 9; col++) {
                    ItemStack stack = player != null ? player.getInventory().getItem(9 + row * 9 + col) : ItemStack.EMPTY;
                    if (slot(host, context, stack, gx + col * (slot + SLOT_GAP), rowsY + row * (slot + SLOT_GAP), slot, false, mouseX, mouseY)) {
                        hovered = stack;
                    }
                }
            }

            float hotbarY = rowsY + 3f * (slot + SLOT_GAP) + sectionGap;
            int selectedSlot = player != null ? player.getInventory().getSelectedSlot() : -1;
            for (int col = 0; col < 9; col++) {
                ItemStack stack = player != null ? player.getInventory().getItem(col) : ItemStack.EMPTY;
                if (slot(host, context, stack, gx + col * (slot + SLOT_GAP), hotbarY, slot, col == selectedSlot, mouseX, mouseY)) {
                    hovered = stack;
                }
            }
        } finally {
            context.disableScissor();
        }

        String right = !hovered.isEmpty() ? hovered.getHoverName().getString() : player == null ? "нет данных" : null;
        if (right != null) {
            right = Render2DHelper.trimToWidth(right, 0.68f, w - 70f);
            float rw = Render2DHelper.getTextWidth(right, 0.68f);
            Render2DHelper.drawScaledText(context, right, x + w - rw, labelY,
                    hovered.isEmpty() ? SystemTheme.mutedFg() : SystemTheme.foreground(), 0.68f, false);
        }
    }

    private boolean slot(ScreenBots host, GuiGraphicsExtractor context, ItemStack stack,
                         float x, float y, float size, boolean active, int mouseX, int mouseY) {
        boolean hov = ScreenBots.isHovered(mouseX, mouseY, x, y, size, size) && !stack.isEmpty();
        int accent = ThemeManager.getInstance().getAccentColor(0);
        int fill = active ? ColorUtils.withAlpha(accent, 42)
                : (hov ? SystemTheme.elevated() : SystemTheme.fade(SystemTheme.elevated(), 0.72f));
        Render2DHelper.drawRoundedRectFloat(context, x, y, size, size, 3.5f, fill);
        if (active) {
            Render2DHelper.drawRoundedOutlineFloat(context, x, y, size, size, 3.5f, 0.9f, ColorUtils.withAlpha(accent, 190));
        }
        if (!stack.isEmpty()) {
            float itemDraw = Math.min(16f, size - 2f);
            host.queueItemDraw(stack, Math.round(x + (size - itemDraw) / 2f), Math.round(y + (size - itemDraw) / 2f), itemDraw);
        }
        return hov;
    }

    private void renderChatLog(GuiGraphicsExtractor context, BotSession session, float x, float y, float w, float h) {
        Render2DHelper.drawRoundedRectFloat(context, x, y, w, h, 4f, SystemTheme.fade(SystemTheme.bg(), 0.75f));
        int count = Math.max(1, (int) ((h - 8f) / 10f));
        List<String> chat = session.getRecentChat(count);
        if (chat.isEmpty()) {
            Render2DHelper.drawCenteredText(context, "Чат пуст", x + w * 0.5f, y + h * 0.5f - 4f, SystemTheme.mutedFg(), false);
            return;
        }
        float lineY = y + h - 5f - chat.size() * 10f;
        for (String line : chat) {
            Render2DHelper.drawScaledText(context, Render2DHelper.trimToWidth(line, 0.72f, w - 12f),
                    x + 6f, lineY, SystemTheme.foreground(), 0.72f, false);
            lineY += 10f;
        }
    }

    private void renderMiniScreen(GuiGraphicsExtractor context, BotSession session, LocalPlayer player,
                                  ClientLevel level, float x, float y, float w, float h, int mouseX, int mouseY) {
        BotSessionManager manager = BotSessionManager.getInstance();
        Render2DHelper.drawRoundedRectFloat(context, x, y, w, h, 4f, 0xFF08080A);
        Render2DHelper.drawRoundedOutlineFloat(context, x, y, w, h, 4f, 0.8f, SystemTheme.fade(SystemTheme.border(), 0.75f));

        if (level == null || player == null) {
            String title;
            int color = 0xFFA1A1AA;
            switch (session.getState()) {
                case CONNECTING -> title = "Подключение…";
                case CONNECTED -> title = session == manager.getMainSession() ? "Не в игре" : "Загрузка мира…";
                case ERROR -> {
                    title = "Ошибка";
                    color = ScreenBots.RED;
                }
                default -> title = "Оффлайн";
            }
            if (session == manager.getMainSession()) title = "Не в игре";
            Render2DHelper.drawCenteredText(context, title, x + w * 0.5f, y + h * 0.5f - 10f, color, false);
            String reason = session.getDisconnectReason();
            if (reason != null && session.getState() != SessionState.CONNECTING) {
                Render2DHelper.drawCenteredText(context, Render2DHelper.trimToWidth(reason, 0.72f, w - 12f),
                        x + w * 0.5f, y + h * 0.5f + 4f, SystemTheme.mutedFg(), false);
            }
            long reconnectIn = manager.getReconnectInMs(session);
            if (reconnectIn >= 0) {
                Render2DHelper.drawCenteredText(context, "Реконнект через " + (reconnectIn / 1000L + 1) + "с",
                        x + w * 0.5f, y + h * 0.5f + 16f, ScreenBots.ORANGE, false);
            }
            return;
        }

        BotMiniMap map = miniMaps.computeIfAbsent(session, s -> new BotMiniMap());
        Identifier texture = map.update(level, player);
        float mapSize = Math.min(w, h);
        context.enableScissor(Math.round(x), Math.round(y), Math.round(x + w), Math.round(y + h));
        try {
            Render2DHelper.drawTexture(context, texture, x + (w - mapSize) * 0.5f, y + (h - mapSize) * 0.5f, mapSize, mapSize, 0xFFFFFFFF);
        } finally {
            context.disableScissor();
        }
        Render2DHelper.drawRect(context, x, y, w, h, 0x28000000);

        float scale = mapSize / BotMiniMap.SIZE;
        float centerX = x + w * 0.5f;
        float centerY = y + h * 0.5f;
        for (Entity entity : level.entitiesForRendering()) {
            if (entity == player) continue;
            float dx = (float) (entity.getX() - player.getX()) * scale;
            float dz = (float) (entity.getZ() - player.getZ()) * scale;
            if (Math.abs(dx) > w * 0.5f - 2f || Math.abs(dz) > h * 0.5f - 2f) continue;
            int dot;
            float r;
            if (entity instanceof Player) {
                dot = 0xFFFF4646;
                r = 1.6f;
            } else if (entity instanceof Enemy) {
                dot = 0xFFFFAA28;
                r = 1.3f;
            } else {
                continue;
            }
            Render2DHelper.drawCircle(context, centerX + dx, centerY + dz, r, dot);
        }

        float yaw = (float) Math.toRadians(player.getYRot());
        for (int i = 1; i <= 3; i++) {
            float step = i * 2.6f;
            Render2DHelper.drawCircle(context, centerX - Mth.sin(yaw) * step, centerY + Mth.cos(yaw) * step,
                    0.9f, ColorUtils.rgba(255, 255, 255, 230 - i * 50));
        }
        Render2DHelper.drawCircle(context, centerX, centerY, 2.4f, 0xFFFFFFFF);

        int modelX1 = (int) (x + w - 4f);
        int modelX0 = (int) (modelX1 - h * 0.45f);
        int modelY1 = (int) (y + h - 2f);
        int modelY0 = (int) (y + 6f);
        if (player.isAlive()) {
            InventoryScreen.extractEntityInInventoryFollowsMouse(context, modelX0, modelY0, modelX1, modelY1,
                    Math.max(10, (int) (h * 0.2f)), 0.0625f, mouseX, mouseY, player);
        } else {
            Render2DHelper.drawCenteredText(context, "МЁРТВ", x + w * 0.5f, y + h * 0.5f - 14f, ScreenBots.RED, false);
        }

        float textMaxW = Math.max(40f, w - (modelX1 - modelX0) - 14f);
        List<String> chat = session.getRecentChat(3);
        float lineY = y + h - 4f - chat.size() * 9f;
        if (session.getActionBar() != null && System.currentTimeMillis() - session.getActionBarAtMs() < 3000L) {
            String bar = Render2DHelper.trimToWidth(session.getActionBar(), 0.70f, textMaxW);
            Render2DHelper.drawScaledText(context, bar, x + 6f, lineY - 11f, 0xFFFFE678, 0.70f, false);
        }
        for (String line : chat) {
            String text = Render2DHelper.trimToWidth(line, 0.66f, textMaxW);
            float tw = Render2DHelper.getTextWidth(text, 0.66f);
            Render2DHelper.drawRoundedRectFloat(context, x + 4f, lineY - 1f, tw + 6f, 9f, 2f, 0x78000000);
            Render2DHelper.drawScaledText(context, text, x + 7f, lineY + 0.5f, 0xFFEBEBEB, 0.66f, false);
            lineY += 9f;
        }
    }

    private void renderControls(ScreenBots host, GuiGraphicsExtractor context, BotSession session,
                                float x, float y, float w, float gap, int mouseX, int mouseY) {
        BotSessionManager manager = BotSessionManager.getInstance();
        boolean isMain = session == manager.getMainSession();
        boolean onScreen = manager.isForeground(session);
        boolean online = isMain ? ScreenBots.mainOnline() : session.isActive();

        float third = (w - gap * 2f) / 3f;
        boolean canPlay = !onScreen && (isMain || session.isPlayable());
        host.button(context, x, y, third, ScreenBots.BTN_H, onScreen ? "На экране" : "Играть", 0, canPlay, mouseX, mouseY, () -> {
            if (isMain) manager.switchToMain();
            else manager.switchTo(session);
        });
        host.button(context, x + third + gap, y, third, ScreenBots.BTN_H, "Выйти в /hub", ScreenBots.ORANGE, online, mouseX, mouseY, () -> {
            manager.sendChat(session, "/hub");
            host.setStatus(ScreenBots.displayName(session) + ": /hub", false);
        });
        boolean running = session.getState() == SessionState.CONNECTED || session.getState() == SessionState.CONNECTING;
        host.button(context, x + (third + gap) * 2f, y, third, ScreenBots.BTN_H, running || isMain ? "Отключить" : "Подключить",
                0, !isMain, mouseX, mouseY, () -> {
                    if (running) {
                        manager.disconnectBot(session);
                        host.setStatus("Бот " + session.getName() + " отключён", false);
                    } else {
                        manager.connectBot(session);
                        host.setStatus("Бот " + session.getName() + " заходит на " + session.getServerAddress(), false);
                    }
                });

        float y2 = y + ScreenBots.BTN_H + gap;
        if (host.getInlineTarget() == session) {
            float okW = 40f;
            float closeW = ScreenBots.BTN_H;
            host.field(context, host.getInlineField(), x, y2, w - okW - closeW - 8f, ScreenBots.BTN_H, mouseX, mouseY);
            host.button(context, x + w - okW - closeW - 4f, y2, okW, ScreenBots.BTN_H, "OK", ScreenBots.GREEN, true,
                    mouseX, mouseY, host::submitInline);
            host.button(context, x + w - closeW, y2, closeW, ScreenBots.BTN_H, "X", 0, true,
                    mouseX, mouseY, host::closeInline);
        } else {
            boolean hasPass = !isMain && session.getPassword() != null && !session.getPassword().isBlank();
            host.button(context, x, y2, third, ScreenBots.BTN_H, "Реконнект",
                    !isMain && session.isAutoReconnect() ? ScreenBots.GREEN : 0, !isMain,
                    mouseX, mouseY, () -> manager.updateBot(session, null, null, !session.isAutoReconnect()));
            host.button(context, x + third + gap, y2, third, ScreenBots.BTN_H, "Авто-логин",
                    hasPass ? ScreenBots.GREEN : 0, !isMain,
                    mouseX, mouseY, () -> host.openInline(session, ScreenBots.InlineMode.PASSWORD));
            host.button(context, x + (third + gap) * 2f, y2, third, ScreenBots.BTN_H, "Сменить IP", 0, !isMain,
                    mouseX, mouseY, () -> host.openInline(session, ScreenBots.InlineMode.IP));
        }

        float y3 = y2 + ScreenBots.BTN_H + gap;
        float half = (w - gap) / 2f;
        host.button(context, x, y3, half, ScreenBots.BTN_H, "Экран бота",
                view == ViewMode.SCREEN ? ScreenBots.GREEN : 0, true, mouseX, mouseY,
                () -> view = view == ViewMode.SCREEN ? ViewMode.INVENTORY : ViewMode.SCREEN);
        host.button(context, x + half + gap, y3, half, ScreenBots.BTN_H, "Чат бота",
                view == ViewMode.CHAT ? ScreenBots.GREEN : 0, true, mouseX, mouseY,
                () -> view = view == ViewMode.CHAT ? ViewMode.INVENTORY : ViewMode.CHAT);
    }

    private static int ping(LocalPlayer player) {
        if (player.connection == null) return 0;
        PlayerInfo info = player.connection.getPlayerInfo(player.getUUID());
        return info != null ? info.getLatency() : 0;
    }
}
