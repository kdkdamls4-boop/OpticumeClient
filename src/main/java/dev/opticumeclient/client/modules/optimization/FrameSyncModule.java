package dev.opticumeclient.client.modules.optimization;

import dev.opticumeclient.client.modules.Category;
import dev.opticumeclient.client.modules.Module;
import dev.opticumeclient.client.setting.BooleanSetting;
import dev.opticumeclient.client.setting.NumberSetting;
import net.minecraft.client.Options;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;

public class FrameSyncModule extends Module {
    private static FrameSyncModule INSTANCE;

    private final BooleanSetting disableVsync = new BooleanSetting("Disable VSync Overhead", "Отключение ожидания swapchain и снятие лимита FPS (с бэкапом options.txt)", true);
    private final NumberSetting particleCap = new NumberSetting("Particle Cap", "Лимит ванильных частиц", 256.0, 32.0, 2048.0, 32.0);
    private final BooleanSetting particleCulling = new BooleanSetting("Particle Culling", "Отсечение далёких частиц", true);
    private final NumberSetting particleDistance = new NumberSetting("Particle Distance", "Дистанция видимости частиц", 28.0, 8.0, 64.0, 4.0);
    private final BooleanSetting particleThinning = new BooleanSetting("Thin Distant Particles", "Прореживание далёких частиц в 2–4 раза", true);
    private final BooleanSetting simpleParticlePhysics = new BooleanSetting("Simple Particle Physics", "Упрощённая физика частиц дальше 16 блоков (только в воздухе)", true);
    private final BooleanSetting particleLightCache = new BooleanSetting("Particle Light Cache", "Кэширование освещённости частиц на тик", true);
    private final BooleanSetting dynamicEntityDistance = new BooleanSetting("Dynamic Entity Distance", "Динамическое снижение дистанции сущностей при низком FPS (с гистерезисом)", true);
    private final BooleanSetting skipUnfocused = new BooleanSetting("Background FPS Limit", "Снижение FPS при неактивном окне", true);
    private final NumberSetting backgroundFps = new NumberSetting("Background FPS", "Лимит FPS в свёрнутом окне", 20.0, 5.0, 60.0, 5.0);

    private boolean displaySyncApplied = false;
    private boolean lastDisableVsyncState = false;
    private int dynamicCullTier = 0; // 0=off, 1=28m, 2=16m

    public FrameSyncModule() {
        super("FrameSync", "Оптимизация синхронизации кадров, swapchain и частиц", Category.OPTIMIZATION);
        particleDistance.visibleWhen(particleCulling::isEnabled);
        backgroundFps.visibleWhen(skipUnfocused::isEnabled);
        addSetting(disableVsync);
        addSetting(particleCap);
        addSetting(particleCulling);
        addSetting(particleDistance);
        addSetting(particleThinning);
        addSetting(simpleParticlePhysics);
        addSetting(particleLightCache);
        addSetting(dynamicEntityDistance);
        addSetting(skipUnfocused);
        addSetting(backgroundFps);
        INSTANCE = this;
        setEnabled(true);
    }

    public static FrameSyncModule getInstance() {
        return INSTANCE;
    }

    @Override
    public void onEnable() {
        displaySyncApplied = false;
        lastDisableVsyncState = disableVsync.isEnabled();
        applyDisplaySyncIfNeeded();
    }

    @Override
    public void onTick() {
        if (!isEnabled() || mc == null || mc.options == null) return;
        boolean wantDisable = disableVsync.isEnabled();
        if (wantDisable != lastDisableVsyncState) {
            lastDisableVsyncState = wantDisable;
            if (wantDisable) {
                displaySyncApplied = false;
            } else {
                restoreDisplaySync();
                return;
            }
        }
        if (wantDisable && !displaySyncApplied) {
            applyDisplaySyncIfNeeded();
        }
    }

    @Override
    public void onDisable() {
        dynamicCullTier = 0;
        restoreDisplaySync();
    }

    private void applyDisplaySyncIfNeeded() {
        if (!isEnabled() || !disableVsync.isEnabled() || mc == null || mc.options == null) return;
        if (displaySyncApplied) return;
        OptionsBackupStore store = OptionsBackupStore.getInstance();
        Boolean curVsync = mc.options.enableVsync().get();
        Integer curLimit = mc.options.framerateLimit().get();
        if (Boolean.TRUE.equals(curVsync)) {
            store.backupIfAbsent("enableVsync", curVsync);
            mc.options.enableVsync().set(false);
        }
        if (curLimit != null && curLimit != Options.UNLIMITED_FRAMERATE_CUTOFF) {
            store.backupIfAbsent("framerateLimit", curLimit);
            mc.options.framerateLimit().set(Options.UNLIMITED_FRAMERATE_CUTOFF);
        }
        displaySyncApplied = true;
    }

    private void restoreDisplaySync() {
        displaySyncApplied = false;
        if (mc == null || mc.options == null) return;
        OptionsBackupStore store = OptionsBackupStore.getInstance();
        store.restoreKey("enableVsync", mc.options.enableVsync());
        store.restoreKey("framerateLimit", mc.options.framerateLimit());
    }

    public boolean isParticleCapReached(int currentCount) {
        if (!isEnabled()) return false;
        return currentCount >= particleCap.getIntValue();
    }

    private float resolveEffectiveFps() {
        AdaptiveVisualsController avc = AdaptiveVisualsController.getInstance();
        if (avc != null) {
            float ema = avc.getEmaFps();
            if (Float.isFinite(ema) && ema > 0.5f && ema < 5000.0f) {
                return ema;
            }
        }
        return mc != null ? mc.getFps() : 120.0f;
    }

    public boolean shouldCullDynamicEntity(Entity entity, double camX, double camY, double camZ) {
        if (!isEnabled() || !dynamicEntityDistance.isEnabled() || mc == null || mc.player == null) return false;
        if (entity == mc.player) return false;

        EntityCullingModule culling = EntityCullingModule.getInstance();
        boolean keepPlayers = culling == null || culling.isKeepPlayersEnabled();
        if (entity instanceof Player && keepPlayers) {
            return false;
        }
        if (entity instanceof ItemEntity && culling != null && !culling.isItemCullingEnabled()) {
            return false;
        }

        float fps = resolveEffectiveFps();
        // Hysteresis prevents flickering near 30/60 FPS boundaries
        if (dynamicCullTier == 0) {
            if (fps < 26.0f) dynamicCullTier = 2;
            else if (fps < 52.0f) dynamicCullTier = 1;
        } else if (dynamicCullTier == 1) {
            if (fps < 26.0f) dynamicCullTier = 2;
            else if (fps > 62.0f) dynamicCullTier = 0;
        } else {
            if (fps > 62.0f) dynamicCullTier = 0;
            else if (fps > 36.0f) dynamicCullTier = 1;
        }

        if (dynamicCullTier == 0) {
            return false;
        }
        double maxDist = (dynamicCullTier == 2) ? 16.0 : 28.0;
        double dx = entity.getX() - camX;
        double dy = entity.getY() - camY;
        double dz = entity.getZ() - camZ;
        if (dx * dx + dy * dy + dz * dz > maxDist * maxDist) {
            OptimizationCoordinator.recordCulledEntity();
            return true;
        }
        return false;
    }

    public BooleanSetting getDisableVsync() {
        return disableVsync;
    }

    public NumberSetting getParticleCap() {
        return particleCap;
    }

    public BooleanSetting getDynamicEntityDistance() {
        return dynamicEntityDistance;
    }

    public BooleanSetting getSkipUnfocused() {
        return skipUnfocused;
    }

    public boolean isParticleCullingEnabled() {
        return isEnabled() && particleCulling.isEnabled();
    }

    public double getParticleDistance() {
        return particleDistance.getValue();
    }

    public boolean isParticleThinningEnabled() {
        return isEnabled() && particleThinning.isEnabled();
    }

    public boolean isSimpleParticlePhysicsEnabled() {
        return isEnabled() && simpleParticlePhysics.isEnabled();
    }

    public boolean isParticleLightCacheEnabled() {
        return isEnabled() && particleLightCache.isEnabled();
    }

    public boolean isSkipUnfocusedEnabled() {
        return isEnabled() && skipUnfocused.isEnabled();
    }

    public int getBackgroundFpsLimit() {
        return Math.max(5, backgroundFps.getIntValue());
    }
}
