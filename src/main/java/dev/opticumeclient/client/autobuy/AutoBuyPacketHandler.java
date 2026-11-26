package dev.opticumeclient.client.autobuy;

import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundDisguisedChatPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerChatPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ClientboundRespawnPacket;
import net.minecraft.network.protocol.game.ClientboundSetActionBarTextPacket;
import net.minecraft.network.protocol.game.ClientboundSystemChatPacket;

import java.util.Locale;

/**
 * Handles incoming chat, actionbar, and teleport/respawn packets for {@link AutoBuyEngine}.
 */
final class AutoBuyPacketHandler {
    private AutoBuyPacketHandler() {
    }

    static boolean handleReceivePacket(AutoBuyEngine engine, Packet<?> packet) {
        if (packet instanceof ClientboundPlayerPositionPacket || packet instanceof ClientboundRespawnPacket) {
            engine.onPlayerTeleport();
            return false;
        }

        String rawMsg = extractMessage(packet);
        if (rawMsg == null) return false;

        AutoBuyConfig cfg = AutoBuyConfig.cfg();
        String msg = rawMsg.toLowerCase(Locale.ROOT);
        if (msg.contains("недостаточно средств")) {
            engine.onInsufficientFunds();
        }
        if (msg.contains("не можете больше выставлять")) {
            engine.seller.onAuctionFull();
        }

        Long saleEarned = AutoBuyReport.parseSalePrice(rawMsg);
        if (saleEarned != null && saleEarned > 0L) {
            AutoBuyReport.recordSale(saleEarned);
            engine.seller.onSold();
        } else if (msg.contains("купил у вас") || msg.contains("купила у вас") || msg.contains("приобрел у вас")) {
            long fallbackPrice = engine.seller.lastListedPrice;
            if (fallbackPrice > 0L) {
                AutoBuyReport.recordSale(fallbackPrice);
            }
            engine.seller.onSold();
        }

        Long buySpent = AutoBuyReport.parseBuyPrice(rawMsg);
        if (buySpent != null && buySpent > 0L) {
            AutoBuyReport.recordPurchase(buySpent);
            if (cfg.safeMode && buySpent >= 1L && buySpent <= 15000L) {
                engine.triggerSuspiciousEscape();
            }
        }

        if (msg.contains("успешно выставили")) {
            engine.seller.onListed();
        }

        if (msg.contains("подождите") && msg.contains("для использования этой команды")) {
            engine.seller.onCommandCooldown();
            engine.applyCommandCooldown(AutoBuyFilter.calcCommandCooldownTicks(cfg));
            if (cfg.enabled) {
                return true;
            }
        }

        if (cfg.enabled && ((msg.contains("вы уже") && msg.contains("аукцион")) || msg.contains("вы уже на аукционе"))) {
            return true;
        }

        if (engine.autoPay.isWaitingForMoneyResponse()) {
            Long bal = AutoPay.parseBalance(rawMsg);
            if (bal != null) {
                engine.autoPay.setWaitingForMoneyResponse(false);
                engine.autoPay.onBalance(bal);
                return true;
            }
        }

        if (!msg.contains("пополнен") && !msg.contains("купил у вас")) {
            engine.autoPay.onChatMessage(rawMsg);
        }
        return false;
    }

    private static String extractMessage(Packet<?> packet) {
        if (packet instanceof ClientboundSystemChatPacket g) {
            return g.content().getString();
        } else if (packet instanceof ClientboundDisguisedChatPacket p) {
            return p.message().getString();
        } else if (packet instanceof ClientboundSetActionBarTextPacket o) {
            return o.text().getString();
        } else if (packet instanceof ClientboundPlayerChatPacket c) {
            return c.unsignedContent().map(Component::getString)
                    .orElse(c.body() != null ? c.body().content() : null);
        }
        return null;
    }
}
