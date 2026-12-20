package dev.opticumeclient.client.modules.optimization;

import dev.opticumeclient.client.modules.Category;
import dev.opticumeclient.client.modules.Module;
import dev.opticumeclient.client.setting.BooleanSetting;
import dev.opticumeclient.client.setting.ModeSetting;
import dev.opticumeclient.client.setting.MultiBoxSetting;
import dev.opticumeclient.client.setting.NumberSetting;
import net.minecraft.client.CloudStatus;
import net.minecraft.client.OptionInstance;
import net.minecraft.client.Options;
import net.minecraft.server.level.ParticleStatus;

import java.util.ArrayList;
import java.util.List;

/**
 * Ported from Desire OptimizationModule:
 * Safely tunes vanilla graphics & view-distance options when enabled and cleanly restores
 * the user's original values when disabled.
 */
public class VideoOptimizerModule extends Module {
    private static VideoOptimizerModule INSTANCE;

    private final MultiBoxSetting video = new MultiBoxSetting(
            "Video Tweaks",
            "Отключаемые тяжёлые эффекты ванильного рендера",
            new String[]{
                    "Clouds Off",
                    "Minimal Particles",
                    "Entity Shadows Off",
                    "Smooth Lighting Off",
                    "Biome Blend Off",
                    "Vignette Off",
                    "Weather Radius Min",
                    "Menu Blur Off",
                    "Improved Transparency Off",
                    "Chunk Fade Off",
                    "Fast Leaves"
            },
            "Clouds Off", "Minimal Particles", "Entity Shadows Off", "Vignette Off",
            "Weather Radius Min", "Menu Blur Off", "Improved Transparency Off"
    );

    private final BooleanSetting limitRender = new BooleanSetting("Limit Render Dist", "Ограничить дальность прорисовки", false);
    private final NumberSetting renderDistance = new NumberSetting("Render Distance", "Макс. чанков прорисовки", 10.0, 2.0, 32.0, 1.0);
    private final BooleanSetting limitSimulation = new BooleanSetting("Limit Sim Dist", "Ограничить дальность симуляции", false);
    private final NumberSetting simulationDistance = new NumberSetting("Simulation Dist", "Макс. чанков симуляции", 8.0, 5.0, 32.0, 1.0);
    private final BooleanSetting limitEntityScaling = new BooleanSetting("Limit Entity Dist", "Ограничить дальность рендера сущностей", true);
    private final NumberSetting entityScaling = new NumberSetting("Entity Dist Scale", "Множитель дистанции сущностей (0.5–1.0)", 0.75, 0.5, 1.0, 0.05);

    private final BooleanSetting adaptiveVisuals = new BooleanSetting("Adaptive Visuals", "Динамический FPS-бюджет для тяжёлых шейдеров, блюра и частиц", true);
    private final NumberSetting targetFps = new NumberSetting("Target FPS", "Целевой FPS для автоснижения нагрузки визуалов", 60.0, 30.0, 165.0, 5.0);
    private final ModeSetting adaptiveProfile = new ModeSetting("Adaptive Profile", "Агрессивность экономии GPU/CPU при просадке FPS", "Balanced", "Gentle", "Balanced", "Aggressive");

    private final List<String> overriddenKeys = new ArrayList<>();
    private int lastOptionsSignature = 0;

    public VideoOptimizerModule() {
        super("VideoOptimizer", "Тонкая оптимизация настроек графики с безопасным автовосстановлением", Category.OPTIMIZATION);
        renderDistance.visibleWhen(limitRender::isEnabled);
        simulationDistance.visibleWhen(limitSimulation::isEnabled);
        entityScaling.visibleWhen(limitEntityScaling::isEnabled);
        targetFps.visibleWhen(adaptiveVisuals::isEnabled);
        adaptiveProfile.visibleWhen(adaptiveVisuals::isEnabled);

        addSetting(video);
        addSetting(limitRender);
        addSetting(renderDistance);
        addSetting(limitSimulation);
        addSetting(simulationDistance);
        addSetting(limitEntityScaling);
        addSetting(entityScaling);
        addSetting(adaptiveVisuals);
        addSetting(targetFps);
        addSetting(adaptiveProfile);

        INSTANCE = this;
        setEnabled(true);
    }

    public static VideoOptimizerModule getInstance() {
        return INSTANCE;
    }

    @Override
    public String getDisplaySuffix() {
        if (adaptiveVisuals.isEnabled()) {
            int t = AdaptiveVisualsController.getInstance().getTier();
            return t > 0 ? ("Adaptive T" + t) : adaptiveProfile.getValue();
        }
        return "";
    }

    private void syncAdaptiveController() {
        AdaptiveVisualsController.getInstance().configure(
                isEnabled() && adaptiveVisuals.isEnabled(),
                targetFps.getIntValue(),
                adaptiveProfile.getValue()
        );
    }

    @Override
    public void onEnable() {
        syncAdaptiveController();
        applyOptions();
    }

    @Override
    public void onDisable() {
        AdaptiveVisualsController.getInstance().configure(false, targetFps.getIntValue(), adaptiveProfile.getValue());
        restoreOptions();
    }

    @Override
    public void onTick() {
        syncAdaptiveController();
        if (!isEnabled() || mc == null || mc.options == null) return;
        int sig = computeSignature();
        if (sig != lastOptionsSignature) {
            restoreOptions();
            applyOptions();
        }
    }

    private int computeSignature() {
        int h = 1;
        for (String opt : video.getOptions()) {
            h = 31 * h + (video.isEnabled(opt) ? 1 : 0);
        }
        h = 31 * h + (limitRender.isEnabled() ? renderDistance.getIntValue() : -1);
        h = 31 * h + (limitSimulation.isEnabled() ? simulationDistance.getIntValue() : -1);
        h = 31 * h + (limitEntityScaling.isEnabled() ? (int) Math.round(entityScaling.getValue() * 100.0) : -1);
        return h;
    }

    private void applyOptions() {
        if (mc == null || mc.options == null) return;
        Options options = mc.options;
        lastOptionsSignature = computeSignature();

        try {
            if (video.isEnabled("Clouds Off")) override("cloudStatus", options.cloudStatus(), CloudStatus.OFF);
            if (video.isEnabled("Minimal Particles")) override("particles", options.particles(), ParticleStatus.MINIMAL);
            if (video.isEnabled("Entity Shadows Off")) override("entityShadows", options.entityShadows(), false);
            if (video.isEnabled("Smooth Lighting Off")) override("ambientOcclusion", options.ambientOcclusion(), false);
            if (video.isEnabled("Biome Blend Off")) override("biomeBlendRadius", options.biomeBlendRadius(), 0);
            if (video.isEnabled("Vignette Off")) override("vignette", options.vignette(), false);
            if (video.isEnabled("Weather Radius Min")) override("weatherRadius", options.weatherRadius(), 3);
            if (video.isEnabled("Menu Blur Off")) override("menuBackgroundBlurriness", options.menuBackgroundBlurriness(), 0);
            if (video.isEnabled("Improved Transparency Off")) override("improvedTransparency", options.improvedTransparency(), false);
            if (video.isEnabled("Chunk Fade Off")) override("chunkSectionFadeInTime", options.chunkSectionFadeInTime(), 0.0);
            if (video.isEnabled("Fast Leaves")) override("cutoutLeaves", options.cutoutLeaves(), false);

            if (limitRender.isEnabled()) {
                int cap = renderDistance.getIntValue();
                if (options.renderDistance().get() > cap) {
                    override("renderDistance", options.renderDistance(), cap);
                }
            }
            if (limitSimulation.isEnabled()) {
                int cap = simulationDistance.getIntValue();
                if (options.simulationDistance().get() > cap) {
                    override("simulationDistance", options.simulationDistance(), cap);
                }
            }
            if (limitEntityScaling.isEnabled()) {
                double scaleCap = Math.min(1.0, entityScaling.getValue());
                if (options.entityDistanceScaling().get() > scaleCap) {
                    override("entityDistanceScaling", options.entityDistanceScaling(), scaleCap);
                }
            }
        } catch (Throwable ignored) {
        }
    }

    private void restoreOptions() {
        if (mc == null || mc.options == null) {
            overriddenKeys.clear();
            return;
        }
        Options options = mc.options;
        OptionsBackupStore store = OptionsBackupStore.getInstance();
        for (int i = overriddenKeys.size() - 1; i >= 0; i--) {
            String key = overriddenKeys.get(i);
            try {
                switch (key) {
                    case "cloudStatus" -> store.restoreKey(key, options.cloudStatus());
                    case "particles" -> store.restoreKey(key, options.particles());
                    case "entityShadows" -> store.restoreKey(key, options.entityShadows());
                    case "ambientOcclusion" -> store.restoreKey(key, options.ambientOcclusion());
                    case "biomeBlendRadius" -> store.restoreKey(key, options.biomeBlendRadius());
                    case "vignette" -> store.restoreKey(key, options.vignette());
                    case "weatherRadius" -> store.restoreKey(key, options.weatherRadius());
                    case "menuBackgroundBlurriness" -> store.restoreKey(key, options.menuBackgroundBlurriness());
                    case "improvedTransparency" -> store.restoreKey(key, options.improvedTransparency());
                    case "chunkSectionFadeInTime" -> store.restoreKey(key, options.chunkSectionFadeInTime());
                    case "cutoutLeaves" -> store.restoreKey(key, options.cutoutLeaves());
                    case "renderDistance" -> store.restoreKey(key, options.renderDistance());
                    case "simulationDistance" -> store.restoreKey(key, options.simulationDistance());
                    case "entityDistanceScaling" -> store.restoreKey(key, options.entityDistanceScaling());
                    default -> {
                    }
                }
            } catch (Throwable ignored) {
            }
        }
        overriddenKeys.clear();
    }

    private <T> void override(String key, OptionInstance<T> option, T value) {
        if (key == null || option == null || value == null) return;
        T original = option.get();
        if (value.equals(original)) return;
        OptionsBackupStore.getInstance().backupIfAbsent(key, original);
        overriddenKeys.add(key);
        option.set(value);
    }
}
