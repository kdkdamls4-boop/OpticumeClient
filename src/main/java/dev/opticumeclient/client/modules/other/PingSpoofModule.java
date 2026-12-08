package dev.opticumeclient.client.modules.other;

import dev.opticumeclient.client.modules.Category;
import dev.opticumeclient.client.modules.Module;
import dev.opticumeclient.client.modules.combat.FakeLagModule;
import dev.opticumeclient.client.setting.BooleanSetting;
import dev.opticumeclient.client.setting.NumberSetting;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ServerboundKeepAlivePacket;
import net.minecraft.network.protocol.common.ServerboundPongPacket;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Delays outgoing KeepAlive (and optionally Transaction/Pong) packets to raise apparent latency.
 */
public class PingSpoofModule extends Module {
    private static PingSpoofModule INSTANCE;

    private record DelayedPing(Packet<?> packet, long releaseAtMs) {}

    private final NumberSetting delayMs = new NumberSetting("DelayMs", "Искусственная задержка пинга (мс)", 120.0, 20.0, 1500.0, 10.0);
    private final NumberSetting jitterMs = new NumberSetting("JitterMs", "Случайный разброс задержки (мс)", 15.0, 0.0, 150.0, 5.0);
    private final BooleanSetting includeTransactions = new BooleanSetting("Transactions", "Также задерживать Pong/Transaction пакеты", false);

    private final Deque<DelayedPing> queue = new ArrayDeque<>();
    private final ThreadLocal<Boolean> flushing = ThreadLocal.withInitial(() -> false);
    private volatile Connection activeConnection = null;

    public PingSpoofModule() {
        super("PingSpoof", "Увеличение отображаемого пинга за счёт задержки KeepAlive пакетов", Category.OTHER);
        INSTANCE = this;
        addSetting(delayMs);
        addSetting(jitterMs);
        addSetting(includeTransactions);
    }

    public static PingSpoofModule getInstance() {
        return INSTANCE;
    }

    @Override
    public String getDisplaySuffix() {
        return delayMs.getIntValue() + "ms";
    }

    @Override
    public void onDisable() {
        flushAll();
        activeConnection = null;
    }

    public void onDisconnect() {
        synchronized (queue) {
            queue.clear();
        }
        activeConnection = null;
    }

    public boolean onOutgoingPacket(Connection conn, Packet<?> packet) {
        if (!isEnabled() || flushing.get() || mc.player == null) {
            return false;
        }
        boolean isPing = packet instanceof ServerboundKeepAlivePacket
                || (includeTransactions.isEnabled() && packet instanceof ServerboundPongPacket);
        if (!isPing) {
            return false;
        }
        activeConnection = conn;
        long jitter = jitterMs.getIntValue() > 0 ? ThreadLocalRandom.current().nextLong(jitterMs.getIntValue() + 1L) : 0L;
        synchronized (queue) {
            if (queue.size() >= 120) {
                flushAllLocked();
            }
            queue.addLast(new DelayedPing(packet, System.currentTimeMillis() + delayMs.getIntValue() + jitter));
        }
        return true;
    }

    @Override
    public void onTick() {
        if (mc.player == null || mc.level == null) {
            flushAll();
            activeConnection = null;
            return;
        }
        long now = System.currentTimeMillis();
        synchronized (queue) {
            while (!queue.isEmpty() && queue.peekFirst().releaseAtMs() <= now) {
                sendQueued(queue.pollFirst().packet());
            }
        }
    }

    public void flushAll() {
        synchronized (queue) {
            flushAllLocked();
        }
    }

    private void flushAllLocked() {
        while (!queue.isEmpty()) {
            sendQueued(queue.pollFirst().packet());
        }
    }

    private void sendQueued(Packet<?> packet) {
        Connection conn = activeConnection;
        if (conn == null && mc.getConnection() != null) {
            conn = mc.getConnection().getConnection();
        }
        if (conn instanceof FakeLagModule.DirectPacketSender sender && conn.isConnected()) {
            flushing.set(true);
            try {
                sender.opticume$sendDirect(packet);
            } finally {
                flushing.set(false);
            }
        }
    }
}
