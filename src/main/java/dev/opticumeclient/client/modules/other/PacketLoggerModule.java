package dev.opticumeclient.client.modules.other;

import dev.opticumeclient.client.modules.Category;
import dev.opticumeclient.client.modules.Module;
import dev.opticumeclient.client.setting.BooleanSetting;
import dev.opticumeclient.client.setting.ModeSetting;
import dev.opticumeclient.client.setting.NumberSetting;
import dev.opticumeclient.client.setting.TextSetting;
import dev.opticumeclient.client.util.ChatUtils;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ClientboundKeepAlivePacket;
import net.minecraft.network.protocol.common.ClientboundPingPacket;
import net.minecraft.network.protocol.common.ServerboundKeepAlivePacket;
import net.minecraft.network.protocol.common.ServerboundPongPacket;
import net.minecraft.network.protocol.game.ClientboundMoveEntityPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Debug packet inspector for outgoing C2S and incoming S2C traffic with filtering, rate limit, and file logging.
 */
public class PacketLoggerModule extends Module {
    private static PacketLoggerModule INSTANCE;
    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("HH:mm:ss.SSS");

    private final ModeSetting direction = new ModeSetting("Direction", "Направление логируемых пакетов", "Both", "Both", "Outgoing", "Incoming");
    private final TextSetting filter = new TextSetting("Filter", "Фильтр по подстроке имени пакета", "");
    private final BooleanSetting ignoreKeepAlive = new BooleanSetting("IgnorePing", "Скрывать KeepAlive / Ping пакеты", true);
    private final BooleanSetting ignoreMove = new BooleanSetting("IgnoreMove", "Скрывать частые пакеты движения", true);
    private final BooleanSetting chatLog = new BooleanSetting("ChatLog", "Выводить пакеты в клиентский чат", true);
    private final BooleanSetting fileLog = new BooleanSetting("FileLog", "Записывать лог в opticumeclient/packet_log.txt", false);
    private final NumberSetting rateLimitPerSec = new NumberSetting("RateLimit", "Максимум сообщений в секунду", 15.0, 1.0, 100.0, 1.0);

    private static final int MAX_PENDING_FILE_LINES = 512;

    private final Object rateLock = new Object();
    private long windowStartMs = 0L;
    private int countInWindow = 0;
    private final ConcurrentLinkedQueue<String> pendingFileLines = new ConcurrentLinkedQueue<>();
    private final AtomicInteger pendingCount = new AtomicInteger(0);

    public PacketLoggerModule() {
        super("PacketLogger", "Инспектор и логгер входящих/исходящих пакетов с фильтром", Category.OTHER);
        INSTANCE = this;
        addSetting(direction);
        addSetting(filter);
        addSetting(ignoreKeepAlive);
        addSetting(ignoreMove);
        addSetting(chatLog);
        addSetting(fileLog);
        addSetting(rateLimitPerSec);
    }

    public static PacketLoggerModule getInstance() {
        return INSTANCE;
    }

    @Override
    public String getDisplaySuffix() {
        return direction.getMode();
    }

    public void logOutgoing(Packet<?> packet) {
        if (!isEnabled() || packet == null || direction.is("Incoming")) return;
        logPacket("C2S", packet);
    }

    public void logIncoming(Packet<?> packet) {
        if (!isEnabled() || packet == null || direction.is("Outgoing")) return;
        logPacket("S2C", packet);
    }

    @Override
    public void onDisable() {
        flushFileLog(Integer.MAX_VALUE);
        pendingFileLines.clear();
        pendingCount.set(0);
    }

    @Override
    public void onTick() {
        flushFileLog(128);
    }

    public void enqueueFileLine(String stamped) {
        if (stamped == null || pendingCount.get() >= MAX_PENDING_FILE_LINES) {
            return;
        }
        pendingFileLines.offer(stamped);
        pendingCount.incrementAndGet();
    }

    public String drainPendingFileLines(int maxLines) {
        if (maxLines <= 0) return "";
        StringBuilder sb = new StringBuilder();
        int drained = 0;
        while (drained < maxLines) {
            String line = pendingFileLines.poll();
            if (line == null) break;
            pendingCount.updateAndGet(c -> Math.max(0, c - 1));
            sb.append(line);
            drained++;
        }
        return sb.toString();
    }

    private void flushFileLog(int maxLines) {
        if (mc == null || mc.gameDirectory == null || pendingFileLines.isEmpty()) return;
        String batch = drainPendingFileLines(maxLines);
        if (batch.isEmpty()) return;
        try {
            Path dirPath = mc.gameDirectory.toPath().resolve("opticumeclient");
            Files.createDirectories(dirPath);
            Path file = dirPath.resolve("packet_log.txt");
            Files.writeString(file, batch, StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (IOException ignored) {
        }
    }

    private void logPacket(String dir, Packet<?> packet) {
        if (ignoreKeepAlive.isEnabled() && (packet instanceof ServerboundKeepAlivePacket
                || packet instanceof ClientboundKeepAlivePacket
                || packet instanceof ServerboundPongPacket
                || packet instanceof ClientboundPingPacket)) {
            return;
        }
        if (ignoreMove.isEnabled() && (packet instanceof ServerboundMovePlayerPacket
                || packet instanceof ClientboundMoveEntityPacket)) {
            return;
        }

        String name = packet.getClass().getSimpleName();
        if (name.isEmpty()) {
            name = packet.type() != null ? packet.type().id().toString() : "Packet";
        }
        String f = filter.getValue() != null ? filter.getValue().trim().toLowerCase(Locale.ROOT) : "";
        if (!f.isEmpty() && !name.toLowerCase(Locale.ROOT).contains(f)) {
            return;
        }

        synchronized (rateLock) {
            long now = System.currentTimeMillis();
            if (now - windowStartMs >= 1000L) {
                windowStartMs = now;
                countInWindow = 0;
            }
            if (countInWindow >= rateLimitPerSec.getIntValue()) {
                return;
            }
            countInWindow++;
        }

        String line = "[" + dir + "] " + name;
        if (chatLog.isEnabled()) {
            if (mc != null && !mc.isSameThread()) {
                mc.execute(() -> ChatUtils.sendClientMessage(line));
            } else {
                ChatUtils.sendClientMessage(line);
            }
        }
        if (fileLog.isEnabled()) {
            String stamped = "[" + LocalTime.now().format(TIME_FMT) + "] " + line + System.lineSeparator();
            enqueueFileLine(stamped);
        }
    }
}
