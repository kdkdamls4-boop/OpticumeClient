package dev.opticumeclient.client.modules.hud;

import dev.opticumeclient.client.config.ConfigDirtyTracker;
import dev.opticumeclient.client.hud.HudManager;
import dev.opticumeclient.client.modules.Category;
import dev.opticumeclient.client.modules.Module;
import dev.opticumeclient.client.modules.ModuleManager;
import dev.opticumeclient.client.setting.BooleanSetting;
import dev.opticumeclient.client.setting.ModeSetting;
import dev.opticumeclient.client.setting.NumberSetting;
import dev.opticumeclient.client.setting.RunSetting;
import dev.opticumeclient.client.ui.menu.MenuConfigStore;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Desire-style {@code Interface} module controlling HUD panel rendering and Global Minecraft UI theming:
 * - Switch between real Kawase Liquid Glass backdrop blur and solid Relic panels globally or per-widget
 * - Customize corner radius, glass opacity, blur strength/offset, and watermark/panel design
 * - Control global Minecraft UI Dark/Light theming and hover fill animation
 */
public class InterfaceModule extends Module {
    private static InterfaceModule instance;

    private boolean syncingMenuStore = false;

    private final ModeSetting bgMode = new ModeSetting("BgMode", "Глобальный фон виджетов HUD",
            "Жидкое стекло", "Жидкое стекло", "Обычный");
    private final ModeSetting design = new ModeSetting("Design", "Визуальный стиль панелей HUD",
            "Relic", "Relic", "Modern");
    private final ModeSetting watermarkStyle = new ModeSetting("Watermark", "Макет ватермарки",
            "Relic", "Relic", "Modern");
    private final NumberSetting cornerRadius = new NumberSetting("Radius", "Скругление углов HUD панелей",
            6.5, 1.0, 12.0, 0.5);
    private final NumberSetting glassOpacity = new NumberSetting("Opacity", "Непрозрачность заливки жидкого стекла",
            152.0, 40.0, 240.0, 4.0);
    private final NumberSetting blurPasses = new NumberSetting("BlurPasses", "Проходы размытия Kawase для HUD",
            2.0, 1.0, 4.0, 1.0);
    private final NumberSetting blurOffset = new NumberSetting("BlurRadius", "Радиус размытия жидкого стекла",
            2.0, 0.5, 4.0, 0.25);
    private final ModeSetting hudAnimStyle = new ModeSetting("HUD Anim", "Анимация появления и скрытия HUD-виджетов",
            "Scale Pop", "Scale Pop", "Bounce", "Slide Up", "Slide Down", "Fade", "Off");
    private final NumberSetting hudAnimSpeed = new NumberSetting("Anim Speed", "Скорость анимации HUD",
            1.0, 0.5, 2.0, 0.1);
    private final BooleanSetting rightClickMenu = new BooleanSetting("WidgetMenu", "ПКМ по виджету в чате открывает настройки фона", true);

    private final BooleanSetting globalMcTheme = new BooleanSetting("MC Theme", "Глобальная темизация всего интерфейса Minecraft",
            true) {
        @Override
        public void setValue(Boolean value) {
            boolean changed = value != null && !value.equals(getValue());
            super.setValue(value);
            if (changed && !syncingMenuStore) {
                MenuConfigStore.setGlobalMcTheme(Boolean.TRUE.equals(value));
            }
        }
    };
    private final ModeSetting buttonMode = new ModeSetting("UI Mode", "Режим темы ванильного интерфейса Minecraft",
            "Auto", "Auto", "Dark", "Light") {
        @Override
        public void setValue(String value) {
            String prev = getValue();
            super.setValue(value);
            if (!syncingMenuStore && getValue() != null && !getValue().equals(prev)) {
                MenuConfigStore.setButtonMode(getValue());
            }
        }
    };
    private final ModeSetting buttonHoverFx = new ModeSetting("Button Hover", "Анимация заполнения кнопок при наведении",
            "Fill Sweep", "Fill Sweep", "Center Fill", "Liquid Sheen", "Glow Lift") {
        @Override
        public void setValue(String value) {
            String prev = getValue();
            super.setValue(value);
            if (!syncingMenuStore && getValue() != null && !getValue().equals(prev)) {
                MenuConfigStore.setButtonHoverFx(getValue());
            }
        }
    };

    private final RunSetting smartArrange = new RunSetting("Smart Arrange", "Автоматически расставить активные HUD-виджеты без наложений", () -> {
        HudManager.getInstance().smartArrangeLayouts();
    });
    private final Map<String, String> widgetBgCache = new ConcurrentHashMap<>();

    public InterfaceModule() {
        super("Interface", "Настройка стиля HUD: Жидкое стекло, углы скругления, блюр и оформление", Category.HUD);
        instance = this;
        addSetting(bgMode);
        addSetting(design);
        addSetting(watermarkStyle);
        addSetting(cornerRadius);
        addSetting(glassOpacity);
        addSetting(blurPasses);
        addSetting(blurOffset);
        addSetting(hudAnimStyle);
        addSetting(hudAnimSpeed);
        addSetting(rightClickMenu);
        addSetting(globalMcTheme);
        addSetting(buttonMode);
        addSetting(buttonHoverFx);
        addSetting(smartArrange);
        buttonMode.visibleWhen(globalMcTheme::isEnabled);
        buttonHoverFx.visibleWhen(globalMcTheme::isEnabled);
        syncFromMenuStore();
        setEnabled(true);
    }

    public static InterfaceModule getInstance() {
        if (instance == null) {
            instance = ModuleManager.getInstance().getModule(InterfaceModule.class);
        }
        return instance;
    }

    private void syncFromMenuStore() {
        syncingMenuStore = true;
        try (var ignored = ConfigDirtyTracker.suppressScope()) {
            globalMcTheme.setValue(MenuConfigStore.isGlobalMcTheme());
            buttonMode.setValue(MenuConfigStore.getButtonMode());
            buttonHoverFx.setValue(MenuConfigStore.getButtonHoverFx());
        } catch (Throwable ignored) {
        } finally {
            syncingMenuStore = false;
        }
    }

    public static void syncFromMenuStoreIfLoaded() {
        if (instance != null && !instance.syncingMenuStore) {
            instance.syncFromMenuStore();
        }
    }

    @Override
    public String getDisplaySuffix() {
        return isGlobalLiquidGlass() ? "Glass" : "Solid";
    }

    public boolean isGlobalLiquidGlass() {
        return !isEnabled() || bgMode.is("Жидкое стекло");
    }

    public boolean isEffectiveLiquidGlass(String widgetName) {
        if (widgetName != null && !widgetName.isBlank()) {
            String saved = getWidgetBgOverride(widgetName);
            if ("glass".equals(saved)) return true;
            if ("solid".equals(saved)) return false;
        }
        return isGlobalLiquidGlass();
    }

    public void setWidgetBgOverride(String widgetName, String mode) {
        if (widgetName == null || widgetName.isBlank()) return;
        String resolved = mode != null ? mode : "global";
        widgetBgCache.put(widgetName, resolved);
        MenuConfigStore.save(obj -> obj.addProperty("hudBg_" + widgetName, resolved));
    }

    public String getWidgetBgOverride(String widgetName) {
        if (widgetName == null || widgetName.isBlank()) return "global";
        return widgetBgCache.computeIfAbsent(widgetName,
                name -> MenuConfigStore.getString("hudBg_" + name, "global"));
    }

    public void invalidateBgOverridesCache() {
        widgetBgCache.clear();
        syncFromMenuStore();
    }

    public static void invalidateCacheIfLoaded() {
        if (instance != null) {
            instance.invalidateBgOverridesCache();
        }
    }

    public boolean isRelicDesign() {
        return !isEnabled() || design.is("Relic");
    }

    public boolean isRelicWatermark() {
        return !isEnabled() || watermarkStyle.is("Relic");
    }

    public float getEffectiveRadius(float baseRadius) {
        if (!isEnabled()) return baseRadius;
        float r = cornerRadius.getFloatValue();
        // Scale proportionally relative to default 6.5 so smaller pills stay harmonious
        return Math.max(1.0f, baseRadius * (r / 6.5f));
    }

    public int getGlassOpacityAlpha() {
        return Math.max(40, Math.min(245, Math.round(glassOpacity.getFloatValue())));
    }

    public int getBlurPasses() {
        return Math.max(1, Math.min(4, blurPasses.getIntValue()));
    }

    public float getBlurOffset() {
        return Math.max(0.5f, Math.min(4.0f, blurOffset.getFloatValue()));
    }

    public boolean isRightClickMenuEnabled() {
        return rightClickMenu.isEnabled();
    }

    public boolean isGlobalMcThemeEnabled() {
        return globalMcTheme.isEnabled();
    }

    public String getButtonMode() {
        return buttonMode.getMode();
    }

    public String getButtonHoverFx() {
        return buttonHoverFx.getMode();
    }

    public String getHudAnimStyle() {
        return isEnabled() ? hudAnimStyle.getMode() : "Off";
    }

    public float getHudAnimSpeed() {
        return Math.max(0.5f, Math.min(2.0f, hudAnimSpeed.getFloatValue()));
    }
}
