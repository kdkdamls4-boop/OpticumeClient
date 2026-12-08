package dev.opticumeclient.client.modules.visuals;

import dev.opticumeclient.client.modules.Category;
import dev.opticumeclient.client.modules.Module;
import dev.opticumeclient.client.setting.ModeSetting;
import dev.opticumeclient.client.setting.NumberSetting;

/**
 * Disables or scales vanilla view-bobbing in GameRenderer.bobView.
 */
public class NoBobModule extends Module {
    private static NoBobModule INSTANCE;

    private final ModeSetting mode = new ModeSetting("Mode", "Режим подавления покачивания камеры", "Cancel", "Cancel", "Scale");
    private final NumberSetting bobIntensity = (NumberSetting) new NumberSetting("Intensity", "Сила покачивания камеры", 0.25, 0.0, 1.0, 0.05)
            .visibleWhen(() -> mode.is("Scale"));

    public NoBobModule() {
        super("NoBob", "Отключение или уменьшение покачивания экрана при ходьбе (ViewBobbing)", Category.VISUALS);
        INSTANCE = this;
        addSetting(mode);
        addSetting(bobIntensity);
    }

    public static NoBobModule getInstance() {
        return INSTANCE;
    }

    @Override
    public String getDisplaySuffix() {
        return mode.getMode();
    }

    public boolean shouldCancelBob() {
        return isEnabled() && (mode.is("Cancel") || bobIntensity.getValue() <= 0.01);
    }

    public float getBobScale() {
        return (isEnabled() && mode.is("Scale")) ? bobIntensity.getFloatValue() : 1.0f;
    }
}
