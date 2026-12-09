package dev.opticumeclient.client.modules.combat;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.opticumeclient.client.friend.FriendManager;
import dev.opticumeclient.client.modules.Category;
import dev.opticumeclient.client.modules.Module;
import dev.opticumeclient.client.modules.visuals.targetesp.TargetEspFrame;
import dev.opticumeclient.client.render.ColorUtils;
import dev.opticumeclient.client.render.Render3DHelper;
import dev.opticumeclient.client.render.ThemeManager;
import dev.opticumeclient.client.setting.BooleanSetting;
import dev.opticumeclient.client.setting.NumberSetting;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayDeque;
import java.util.Deque;

/**
 * Outgoing movement packet delay in combat range with real-time server position ESP box.
 */
public class FakeLagModule extends Module {
    private static FakeLagModule INSTANCE;

    public interface DirectPacketSender {
        void opticume$sendDirect(Packet<?> packet);
    }

    private record DelayedPacket(Packet<?> packet, long releaseAtMs) {}

    private final NumberSetting delayMs = new NumberSetting("DelayMs", "Задержка исходящих пакетов (мс)", 140.0, 30.0, 600.0, 10.0);
    private final NumberSetting minRange = new NumberSetting("MinRange", "Минимальная дистанция до цели", 2.2, 0.0, 5.0, 0.1);
    private final NumberSetting maxRange = new NumberSetting("MaxRange", "Максимальная дистанция до цели", 5.5, 2.5, 8.0, 0.1);
    private final BooleanSetting onlyCombat = new BooleanSetting("OnlyCombat", "Работать только при цели рядом", true);
    private final BooleanSetting flushOnAttack = new BooleanSetting("FlushOnAttack", "Сбрасывать очередь перед ударом", true);
    private final BooleanSetting flushOnHurt = new BooleanSetting("FlushOnHurt", "Сбрасывать очередь при получении урона", true);
    private final BooleanSetting renderServerBox = new BooleanSetting("RenderServerBox", "Отображать серверный хитбокс", true);

    private final Deque<DelayedPacket> queue = new ArrayDeque<>();
    private final ThreadLocal<Boolean> flushing = ThreadLocal.withInitial(() -> false);
    private volatile Connection activeConnection = null;
    private volatile Vec3 serverPos = null;
    private volatile boolean holding = false;
    private volatile boolean cachedShouldLag = false;

    public FakeLagModule() {
        super("FakeLag", "Буферизация исходящего движения рядом с врагом с рендером серверной позиции", Category.COMBAT);
        INSTANCE = this;
        addSetting(delayMs);
        addSetting(minRange);
        addSetting(maxRange);
        addSetting(onlyCombat);
        addSetting(flushOnAttack);
        addSetting(flushOnHurt);
        addSetting(renderServerBox);
    }

    public static FakeLagModule getInstance() {
        return INSTANCE;
    }

    @Override
    public String getDisplaySuffix() {
        return delayMs.getIntValue() + "ms";
    }

    @Override
    public void onDisable() {
        flushAll();
        serverPos = null;
        holding = false;
        cachedShouldLag = false;
        activeConnection = null;
    }

    public void onDisconnect() {
        synchronized (queue) {
            queue.clear();
        }
        serverPos = null;
        holding = false;
        cachedShouldLag = false;
        activeConnection = null;
    }

    public boolean onOutgoingPacket(Connection conn, Packet<?> packet) {
        if (!isEnabled() || flushing.get() || mc.player == null || mc.level == null) {
            return false;
        }
        if (!(packet instanceof ServerboundMovePlayerPacket mp)) {
            return false;
        }
        activeConnection = conn;

        if (!cachedShouldLag) {
            flushAll();
            updateServerPosFromPacket(mp);
            return false;
        }

        if (serverPos == null) {
            serverPos = mc.player.position();
        }
        holding = true;
        synchronized (queue) {
            if (queue.size() >= 80) {
                flushAllLocked();
            }
            queue.addLast(new DelayedPacket(packet, System.currentTimeMillis() + delayMs.getIntValue()));
        }
        return true;
    }

    public void onAttack() {
        if (isEnabled() && flushOnAttack.isEnabled()) {
            flushAll();
        }
    }

    public void onHurt() {
        if (isEnabled() && flushOnHurt.isEnabled()) {
            flushAll();
        }
    }

    public void onServerTeleport() {
        flushAll();
        serverPos = mc.player != null ? mc.player.position() : null;
    }

    @Override
    public void onTick() {
        if (mc.player == null || mc.level == null) {
            cachedShouldLag = false;
            flushAll();
            serverPos = null;
            holding = false;
            activeConnection = null;
            return;
        }
        boolean lag = shouldLagNow();
        cachedShouldLag = lag;
        if (!lag) {
            flushAll();
            serverPos = mc.player.position();
            holding = false;
            return;
        }

        long now = System.currentTimeMillis();
        synchronized (queue) {
            while (!queue.isEmpty() && queue.peekFirst().releaseAtMs() <= now) {
                sendQueued(queue.pollFirst().packet());
            }
            holding = !queue.isEmpty();
        }
    }

    public void renderWorld(TargetEspFrame frame) {
        Vec3 pos = this.serverPos;
        if (!isEnabled() || !renderServerBox.isEnabled() || mc.player == null || !holding || pos == null) {
            return;
        }
        float hw = mc.player.getBbWidth() * 0.5f;
        float h = mc.player.getBbHeight();
        AABB box = new AABB(pos.x - hw, pos.y, pos.z - hw,
                pos.x + hw, pos.y + h, pos.z + hw);
        int col = ColorUtils.withAlpha(ThemeManager.getInstance().getAccentColor(0), 210);
        Render3DHelper.drawBoxColor(box, col, 1.8f, true);
    }

    @Override
    public void onRender3D(PoseStack matrices, float tickDelta) {
        // Rendered inside GameRendererMixin with world projection
    }

    public void flushAll() {
        synchronized (queue) {
            flushAllLocked();
        }
        holding = false;
    }

    private void flushAllLocked() {
        while (!queue.isEmpty()) {
            sendQueued(queue.pollFirst().packet());
        }
    }

    private void sendQueued(Packet<?> packet) {
        if (packet instanceof ServerboundMovePlayerPacket mp) {
            updateServerPosFromPacket(mp);
        }
        Connection conn = activeConnection;
        if (conn == null && mc.getConnection() != null) {
            conn = mc.getConnection().getConnection();
        }
        if (conn instanceof DirectPacketSender sender && conn.isConnected()) {
            flushing.set(true);
            try {
                sender.opticume$sendDirect(packet);
            } finally {
                flushing.set(false);
            }
        }
    }

    private void updateServerPosFromPacket(ServerboundMovePlayerPacket mp) {
        if (mp.hasPosition()) {
            double x = mp.getX(serverPos != null ? serverPos.x : 0.0);
            double y = mp.getY(serverPos != null ? serverPos.y : 0.0);
            double z = mp.getZ(serverPos != null ? serverPos.z : 0.0);
            serverPos = new Vec3(x, y, z);
        } else if (serverPos == null && mc.player != null) {
            serverPos = mc.player.position();
        }
    }

    private boolean shouldLagNow() {
        if (mc.player == null || mc.level == null) return false;
        if (!onlyCombat.isEnabled()) return true;

        double minR = Math.min(minRange.getValue(), maxRange.getValue());
        double maxR = Math.max(minRange.getValue(), maxRange.getValue());

        OpticumeAuraModule aura = OpticumeAuraModule.getInstance();
        if (aura != null && aura.isEnabled() && aura.getTarget() != null && aura.getTarget().isAlive()) {
            double d = mc.player.distanceTo(aura.getTarget());
            return d >= minR && d <= maxR;
        }

        Vec3 eyes = mc.player.getEyePosition();
        for (Entity e : mc.level.entitiesForRendering()) {
            if (!(e instanceof Player p) || p == mc.player || !p.isAlive()) continue;
            if (FriendManager.getInstance().isFriend(p) || AntiBotModule.isBot(p)) continue;
            double d = OpticumeAuraModule.getDistanceToBox(eyes, p.getBoundingBox());
            if (d >= minR && d <= maxR) {
                return true;
            }
        }
        return false;
    }
}
