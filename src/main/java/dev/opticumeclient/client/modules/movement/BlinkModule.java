package dev.opticumeclient.client.modules.movement;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.opticumeclient.client.modules.Category;
import dev.opticumeclient.client.modules.Module;
import dev.opticumeclient.client.modules.combat.FakeLagModule;
import dev.opticumeclient.client.modules.visuals.targetesp.TargetEspFrame;
import dev.opticumeclient.client.render.ColorUtils;
import dev.opticumeclient.client.render.Render3DHelper;
import dev.opticumeclient.client.render.ThemeManager;
import dev.opticumeclient.client.render.WorldPrimitiveRenderer;
import dev.opticumeclient.client.setting.BooleanSetting;
import dev.opticumeclient.client.setting.NumberSetting;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ServerboundResourcePackPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

/**
 * Packet Blink / PulseBlink module: holds outgoing packets until disable or pulse timer,
 * rendering a server ghost hitbox and 3D breadcrumb trail.
 */
public class BlinkModule extends Module {
    private static BlinkModule INSTANCE;

    private final BooleanSetting pulse = new BooleanSetting("Pulse", "Режим периодического сброса (PulseBlink)", false);
    private final NumberSetting pulseDelayMs = (NumberSetting) new NumberSetting("PulseDelayMs", "Интервал автосброса Pulse (мс)", 450.0, 100.0, 2000.0, 25.0)
            .visibleWhen(pulse::isEnabled);
    private final NumberSetting maxPackets = new NumberSetting("MaxPackets", "Лимит буфера пакетов до автосброса", 120.0, 20.0, 400.0, 10.0);
    private final BooleanSetting cancelMoveOnly = new BooleanSetting("MoveOnly", "Задерживать только пакеты перемещения", true);
    private final BooleanSetting disableOnAttack = new BooleanSetting("DisableOnAttack", "Сбрасывать и отключаться при ударе", true);
    private final BooleanSetting renderGhost = new BooleanSetting("RenderGhost", "Отображать серверную точку", true);
    private final BooleanSetting renderTrail = new BooleanSetting("RenderTrail", "Отображать линию пути", true);

    private final Deque<Packet<?>> packetQueue = new ArrayDeque<>();
    private final List<Vec3> trailPoints = new ArrayList<>();
    private final ThreadLocal<Boolean> flushing = ThreadLocal.withInitial(() -> false);
    private volatile Connection activeConnection = null;
    private volatile Vec3 originPos = null;
    private long lastPulseMs = 0L;

    public BlinkModule() {
        super("Blink", "Задержка исходящих пакетов движения (Blink / PulseBlink)", Category.MOVEMENT);
        INSTANCE = this;
        addSetting(pulse);
        addSetting(pulseDelayMs);
        addSetting(maxPackets);
        addSetting(cancelMoveOnly);
        addSetting(disableOnAttack);
        addSetting(renderGhost);
        addSetting(renderTrail);
    }

    public static BlinkModule getInstance() {
        return INSTANCE;
    }

    @Override
    public String getDisplaySuffix() {
        synchronized (packetQueue) {
            return String.valueOf(packetQueue.size());
        }
    }

    @Override
    public void onEnable() {
        synchronized (packetQueue) {
            packetQueue.clear();
        }
        Vec3 pos = mc.player != null ? mc.player.position() : null;
        originPos = pos;
        synchronized (trailPoints) {
            trailPoints.clear();
            if (pos != null) {
                trailPoints.add(pos);
            }
        }
        lastPulseMs = System.currentTimeMillis();
    }

    @Override
    public void onDisable() {
        flushAll();
        synchronized (trailPoints) {
            trailPoints.clear();
        }
        originPos = null;
        activeConnection = null;
    }

    public boolean onOutgoingPacket(Connection conn, Packet<?> packet) {
        if (packet instanceof ServerboundResourcePackPacket) {
            return false;
        }
        net.minecraft.client.player.LocalPlayer player = mc.player;
        if (!isEnabled() || flushing.get() || player == null || mc.level == null) {
            return false;
        }
        if (cancelMoveOnly.isEnabled() && !(packet instanceof ServerboundMovePlayerPacket)) {
            return false;
        }
        activeConnection = conn;
        if (originPos == null) {
            originPos = player.position();
        }
        synchronized (packetQueue) {
            packetQueue.addLast(packet);
            if (packetQueue.size() >= maxPackets.getIntValue()) {
                if (pulse.isEnabled()) {
                    flushAllLocked();
                    Vec3 pos = player.position();
                    originPos = pos;
                    synchronized (trailPoints) {
                        trailPoints.clear();
                        trailPoints.add(pos);
                    }
                } else {
                    flushAllLocked();
                    if (mc != null && !mc.isSameThread()) {
                        mc.execute(() -> setEnabled(false));
                    } else {
                        setEnabled(false);
                    }
                    return true;
                }
            }
        }
        return true;
    }

    public void onServerTeleport() {
        if (!isEnabled()) return;
        flushAll();
        if (mc.player != null) {
            Vec3 pos = mc.player.position();
            originPos = pos;
            synchronized (trailPoints) {
                trailPoints.clear();
                trailPoints.add(pos);
            }
        }
    }

    public void onDisconnect() {
        synchronized (packetQueue) {
            packetQueue.clear();
        }
        synchronized (trailPoints) {
            trailPoints.clear();
        }
        originPos = null;
        activeConnection = null;
        if (isEnabled()) {
            if (mc != null && !mc.isSameThread()) {
                mc.execute(() -> setEnabled(false));
            } else {
                setEnabled(false);
            }
        }
    }

    public void onAttack() {
        if (isEnabled() && disableOnAttack.isEnabled()) {
            setEnabled(false);
        }
    }

    @Override
    public void onTick() {
        if (mc.player == null || mc.level == null) {
            setEnabled(false);
            return;
        }
        Vec3 pos = mc.player.position();
        synchronized (trailPoints) {
            if (trailPoints.isEmpty() || trailPoints.get(trailPoints.size() - 1).distanceToSqr(pos) > 0.04) {
                trailPoints.add(pos);
                if (trailPoints.size() > 200) {
                    trailPoints.remove(0);
                }
            }
        }

        if (pulse.isEnabled()) {
            long now = System.currentTimeMillis();
            if (now - lastPulseMs >= pulseDelayMs.getIntValue()) {
                flushAll();
                originPos = pos;
                synchronized (trailPoints) {
                    trailPoints.clear();
                    trailPoints.add(pos);
                }
                lastPulseMs = now;
            }
        }
    }

    public void renderWorld(TargetEspFrame frame) {
        if (!isEnabled() || mc.player == null) return;
        int accent = ThemeManager.getInstance().getAccentColor(0);

        Vec3 ghostOrigin = this.originPos;
        if (renderGhost.isEnabled() && ghostOrigin != null) {
            float hw = mc.player.getBbWidth() * 0.5f;
            float h = mc.player.getBbHeight();
            AABB box = new AABB(ghostOrigin.x - hw, ghostOrigin.y, ghostOrigin.z - hw,
                    ghostOrigin.x + hw, ghostOrigin.y + h, ghostOrigin.z + hw);
            Render3DHelper.drawBoxColor(box, ColorUtils.withAlpha(accent, 210), 1.8f, true);
        }

        if (renderTrail.isEnabled() && frame != null) {
            List<Vec3> snapshot;
            synchronized (trailPoints) {
                if (trailPoints.size() < 2) return;
                snapshot = new ArrayList<>(trailPoints);
            }
            Vec3 cam = frame.cameraPos();
            Matrix4f pose = frame.poseStack().last().pose();
            BufferBuilder buf = WorldPrimitiveRenderer.beginLines();
            int lineCol = ColorUtils.withAlpha(accent, 190);
            for (int i = 1; i < snapshot.size(); i++) {
                Vec3 a = snapshot.get(i - 1);
                Vec3 b = snapshot.get(i);
                buf.addVertex(pose, (float) (a.x - cam.x), (float) (a.y + 0.08 - cam.y), (float) (a.z - cam.z)).setColor(lineCol);
                buf.addVertex(pose, (float) (b.x - cam.x), (float) (b.y + 0.08 - cam.y), (float) (b.z - cam.z)).setColor(lineCol);
            }
            WorldPrimitiveRenderer.drawLines(buf, true);
        }
    }

    @Override
    public void onRender3D(PoseStack matrices, float tickDelta) {
        // World geometry is batched via renderWorld(TargetEspFrame)
    }

    private void flushAll() {
        synchronized (packetQueue) {
            flushAllLocked();
        }
    }

    private void flushAllLocked() {
        Connection conn = activeConnection;
        if (conn == null && mc.getConnection() != null) {
            conn = mc.getConnection().getConnection();
        }
        if (!(conn instanceof FakeLagModule.DirectPacketSender sender) || !conn.isConnected()) {
            packetQueue.clear();
            return;
        }
        flushing.set(true);
        try {
            while (!packetQueue.isEmpty()) {
                sender.opticume$sendDirect(packetQueue.pollFirst());
            }
        } finally {
            flushing.set(false);
        }
    }
}
