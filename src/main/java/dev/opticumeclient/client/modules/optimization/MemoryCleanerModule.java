package dev.opticumeclient.client.modules.optimization;

import dev.opticumeclient.client.modules.Category;
import dev.opticumeclient.client.modules.Module;
import dev.opticumeclient.client.modules.visuals.NameTagsModule;
import dev.opticumeclient.client.render.Render2DHelper;
import dev.opticumeclient.client.render.font.OpticumeFonts;
import dev.opticumeclient.client.setting.BooleanSetting;
import dev.opticumeclient.client.setting.ModeSetting;
import dev.opticumeclient.client.setting.NumberSetting;

public class MemoryCleanerModule extends Module {
    private static MemoryCleanerModule INSTANCE;

    private final ModeSetting mode = new ModeSetting(
            "Mode",
            "Smart Trim регулярно чистит текстовые/UI-кэши без фризов; Deep Trim дополнительно сбрасывает кэши шрифтов и частиц при высоком heap",
            "Smart Trim",
            "Smart Trim",
            "Deep Trim"
    );
    private final NumberSetting interval = new NumberSetting("Interval", "Интервал очистки (сек)", 30.0, 5.0, 120.0, 5.0);
    private final BooleanSetting cleanRenderCaches = new BooleanSetting("Clean Render Caches", "Регулярная очистка кэшей текста, шрифтов и Nametags", true);
    private final NumberSetting threshold = new NumberSetting("Threshold", "Порог памяти для сброса частиц (%)", 85.0, 60.0, 95.0, 5.0);

    private long lastCleanTime = 0L;

    public MemoryCleanerModule() {
        super("MemoryCleaner", "Безопасная очистка кэшей и памяти без Stop-The-World фризов", Category.OPTIMIZATION);
        addSetting(mode);
        addSetting(interval);
        addSetting(cleanRenderCaches);
        addSetting(threshold);
        INSTANCE = this;
        setEnabled(true);
    }

    public static MemoryCleanerModule getInstance() {
        return INSTANCE;
    }

    @Override
    public void onTick() {
        if (!isEnabled()) return;

        // Migrate legacy saved mode safely
        if ("Aggressive GC".equalsIgnoreCase(mode.getValue())) {
            mode.setMode("Deep Trim");
        }

        long now = System.currentTimeMillis();
        long intervalMillis = (long) (interval.getValue() * 1000L);
        if (now - lastCleanTime < intervalMillis) return;
        lastCleanTime = now;

        Runtime runtime = Runtime.getRuntime();
        long usedMemory = runtime.totalMemory() - runtime.freeMemory();
        double usagePercent = ((double) usedMemory / Math.max(1L, runtime.maxMemory())) * 100.0;
        boolean deepMode = mode.is("Deep Trim");
        boolean highPressure = usagePercent >= threshold.getValue();

        if (cleanRenderCaches.isEnabled()) {
            NameTagsModule nameTags = NameTagsModule.getInstance();
            if (nameTags != null) {
                nameTags.trimStaleStates();
            }
            Render2DHelper.trimTextCaches();

            if (deepMode || highPressure) {
                OpticumeFonts.trimWidthCaches();
            }
            if (highPressure && mc != null && mc.particleEngine != null) {
                try {
                    mc.particleEngine.clearParticles();
                } catch (Throwable ignored) {
                }
            }
        }
    }

    @Override
    public String getDisplaySuffix() {
        return mode.getValue();
    }

    public ModeSetting getMode() {
        return mode;
    }

    public NumberSetting getInterval() {
        return interval;
    }

    public BooleanSetting getCleanRenderCaches() {
        return cleanRenderCaches;
    }

    public NumberSetting getThreshold() {
        return threshold;
    }
}
