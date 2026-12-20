package dev.opticumeclient.client.modules.optimization;

import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;

import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Shared runtime coordinator queried by Stage 6 optimization mixins in MC 26.3.
 * Connects {@link EntityCullingModule} and {@link FrameSyncModule} cleanly without duplicating logic
 * and without per-call heap allocations in hot render/tick paths.
 */
public final class OptimizationCoordinator {
    private static final ThreadLocal<Integer> WORLD_ENTITY_EXTRACT_DEPTH = ThreadLocal.withInitial(() -> 0);
    private static final ThreadLocal<Integer> WORLD_BLOCK_ENTITY_EXTRACT_DEPTH = ThreadLocal.withInitial(() -> 0);
    private static final AtomicInteger PARTICLE_THIN_COUNTER = new AtomicInteger(0);
    private static final AtomicLong CULLED_ENTITIES = new AtomicLong(0L);
    private static final AtomicLong CULLED_BLOCK_ENTITIES = new AtomicLong(0L);
    private static final AtomicLong CULLED_PARTICLES = new AtomicLong(0L);

    private OptimizationCoordinator() {
    }

    public static void recordCulledEntity() {
        CULLED_ENTITIES.incrementAndGet();
    }

    public static void recordCulledBlockEntity() {
        CULLED_BLOCK_ENTITIES.incrementAndGet();
    }

    public static void recordCulledParticle() {
        CULLED_PARTICLES.incrementAndGet();
    }

    public static long getCulledEntities() {
        return CULLED_ENTITIES.get();
    }

    public static long getCulledBlockEntities() {
        return CULLED_BLOCK_ENTITIES.get();
    }

    public static long getCulledParticles() {
        return CULLED_PARTICLES.get();
    }

    public static void resetTelemetryCounters() {
        CULLED_ENTITIES.set(0L);
        CULLED_BLOCK_ENTITIES.set(0L);
        CULLED_PARTICLES.set(0L);
    }

    public static void setWorldEntityExtract(boolean active) {
        int depth = WORLD_ENTITY_EXTRACT_DEPTH.get();
        WORLD_ENTITY_EXTRACT_DEPTH.set(active ? depth + 1 : Math.max(0, depth - 1));
    }

    public static boolean isWorldEntityExtractActive() {
        return WORLD_ENTITY_EXTRACT_DEPTH.get() > 0;
    }

    public static void setWorldBlockEntityExtract(boolean active) {
        int depth = WORLD_BLOCK_ENTITY_EXTRACT_DEPTH.get();
        WORLD_BLOCK_ENTITY_EXTRACT_DEPTH.set(active ? depth + 1 : Math.max(0, depth - 1));
    }

    public static boolean isWorldBlockEntityExtractActive() {
        return WORLD_BLOCK_ENTITY_EXTRACT_DEPTH.get() > 0;
    }

    public static void resetExtractDepths() {
        WORLD_ENTITY_EXTRACT_DEPTH.set(0);
        WORLD_BLOCK_ENTITY_EXTRACT_DEPTH.set(0);
    }

    public static boolean isPoolingEntityStates() {
        if (!isWorldEntityExtractActive()) return false;
        EntityCullingModule culling = EntityCullingModule.getInstance();
        return culling != null && culling.isRenderStatePoolEnabled();
    }

    public static boolean isPoolingBlockEntityStates() {
        if (!isWorldBlockEntityExtractActive()) return false;
        EntityCullingModule culling = EntityCullingModule.getInstance();
        return culling != null && culling.isRenderStatePoolEnabled();
    }

    public static boolean shouldCullBlockEntity(BlockEntity blockEntity) {
        if (blockEntity == null) return false;
        EntityCullingModule culling = EntityCullingModule.getInstance();
        if (culling == null || !culling.isBlockEntityCullingEnabled()) return false;
        var pos = blockEntity.getBlockPos();
        double d2 = distSqToCamera(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5);
        if (d2 < 0.0) return false;
        double limit = culling.getBlockEntityDistance();
        return d2 > limit * limit;
    }

    public static boolean shouldCullNameTag(Entity entity) {
        if (entity == null || entity instanceof Player) return false;
        EntityCullingModule culling = EntityCullingModule.getInstance();
        if (culling == null || !culling.isNameTagCullingEnabled()) return false;
        double d2 = distSqToCamera(entity.getX(), entity.getY(), entity.getZ());
        if (d2 < 0.0) return false;
        double limit = culling.getNameTagDistance();
        return d2 > limit * limit;
    }

    public static boolean isSingleItemCopy() {
        EntityCullingModule culling = EntityCullingModule.getInstance();
        return culling != null && culling.isSingleItemCopyEnabled();
    }

    public static boolean shouldSkipRestingItemTick(ItemEntity item) {
        if (item == null || !item.level().isClientSide()) return false;
        EntityCullingModule culling = EntityCullingModule.getInstance();
        if (culling == null || !culling.isRestingItemsEnabled()) return false;
        if (!item.onGround() || item.getDeltaMovement().lengthSqr() > 1.0E-6) return false;
        double d2 = distSqToCamera(item.getX(), item.getY(), item.getZ());
        return d2 > (24.0 * 24.0);
    }

    public static boolean shouldCullParticle(double x, double y, double z) {
        FrameSyncModule frame = FrameSyncModule.getInstance();
        if (frame == null || !frame.isParticleCullingEnabled()) return false;
        double d2 = distSqToCamera(x, y, z);
        if (d2 < 0.0) return false;
        double limit = frame.getParticleDistance();
        return d2 > limit * limit;
    }

    public static boolean shouldThinParticle(double x, double y, double z) {
        FrameSyncModule frame = FrameSyncModule.getInstance();
        if (frame == null || !frame.isParticleThinningEnabled()) return false;
        double d2 = distSqToCamera(x, y, z);
        if (d2 < 0.0) return false;
        int n = PARTICLE_THIN_COUNTER.incrementAndGet();
        if (d2 > 32.0 * 32.0) return (n & 3) != 0;
        if (d2 > 16.0 * 16.0) return (n & 1) != 0;
        return false;
    }

    public static boolean shouldSimplifyParticlePhysics(double x, double y, double z) {
        FrameSyncModule frame = FrameSyncModule.getInstance();
        if (frame == null || !frame.isSimpleParticlePhysicsEnabled()) return false;
        double d2 = distSqToCamera(x, y, z);
        return d2 > 16.0 * 16.0;
    }

    public static boolean isParticleLightCache() {
        FrameSyncModule frame = FrameSyncModule.getInstance();
        return frame != null && frame.isParticleLightCacheEnabled();
    }

    public static int limitBackgroundFramerate(int currentLimit) {
        FrameSyncModule frame = FrameSyncModule.getInstance();
        if (frame == null || !frame.isEnabled() || !frame.isSkipUnfocusedEnabled()) {
            return currentLimit;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.isWindowActive()) {
            return currentLimit;
        }
        return Math.min(currentLimit, frame.getBackgroundFpsLimit());
    }

    public static double distSqToCamera(double x, double y, double z) {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.level == null) return -1.0;
        double cx;
        double cy;
        double cz;
        if (mc.gameRenderer != null) {
            Camera cam = mc.gameRenderer.mainCamera();
            if (cam != null && cam.isInitialized()) {
                Vec3 pos = cam.position();
                cx = pos.x;
                cy = pos.y;
                cz = pos.z;
                double dx = x - cx;
                double dy = y - cy;
                double dz = z - cz;
                return dx * dx + dy * dy + dz * dz;
            }
        }
        Entity view = mc.getCameraEntity();
        if (view == null) view = mc.player;
        if (view == null) return -1.0;
        double dx = x - view.getX();
        double dy = y - view.getEyeY();
        double dz = z - view.getZ();
        return dx * dx + dy * dy + dz * dz;
    }
}
