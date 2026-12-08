package dev.opticumeclient.client.modules.visuals;

import dev.opticumeclient.client.modules.Category;
import dev.opticumeclient.client.modules.Module;
import dev.opticumeclient.client.setting.BooleanSetting;
import dev.opticumeclient.client.setting.ModeSetting;
import dev.opticumeclient.client.setting.NumberSetting;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Items;

/**
 * Eliminates or scales dynamic FOV distortions caused by sprinting, Speed potions, bows, or fluids.
 */
public class NoFovModule extends Module {
    private static NoFovModule INSTANCE;

    private final ModeSetting mode = new ModeSetting("Mode", "Режим стабилизации поля зрения", "Static", "Static", "Scaled");
    private final NumberSetting dynamicScale = (NumberSetting) new NumberSetting("DynamicScale", "Сила динамического FOV (0 = статичный)", 0.0, 0.0, 1.0, 0.05)
            .visibleWhen(() -> mode.is("Scaled"));
    private final BooleanSetting ignoreSprint = new BooleanSetting("IgnoreSprint", "Убирать FOV-зум при спринте", true);
    private final BooleanSetting ignoreSpeed = new BooleanSetting("IgnoreSpeed", "Убирать FOV от эффекта Скорости", true);
    private final BooleanSetting ignoreBow = new BooleanSetting("IgnoreBow", "Убирать приближение при натяжении лука", false);
    private final BooleanSetting ignoreFluid = new BooleanSetting("IgnoreFluid", "Убирать FOV-эффект под водой/лавой", true);

    public NoFovModule() {
        super("NoFov", "Стабилизация FOV: отключает изменение обзора от бега, зелий, лука и воды", Category.VISUALS);
        INSTANCE = this;
        addSetting(mode);
        addSetting(dynamicScale);
        addSetting(ignoreSprint);
        addSetting(ignoreSpeed);
        addSetting(ignoreBow);
        addSetting(ignoreFluid);
    }

    public static NoFovModule getInstance() {
        return INSTANCE;
    }

    @Override
    public String getDisplaySuffix() {
        return mode.getMode();
    }

    public boolean shouldIgnoreFluidFov() {
        return isEnabled() && (mode.is("Static") || ignoreFluid.isEnabled());
    }

    public float computeFovModifier(Player player, boolean firstPerson, float fovEffectScale, float vanillaValue) {
        if (!isEnabled() || player == null) {
            return vanillaValue;
        }
        if (firstPerson && player.isScoping()) {
            return vanillaValue;
        }
        if (mode.is("Static")) {
            boolean usingBow = player.isUsingItem() && player.getUseItem().is(Items.BOW);
            return computeStaticBowFov(ignoreBow.isEnabled(), usingBow, player.getTicksUsingItem(), fovEffectScale);
        }

        float modifier = 1.0f;
        if (player.getAbilities().flying) {
            modifier *= 1.1f;
        }

        float walkSpeed = player.getAbilities().getWalkingSpeed();
        if (walkSpeed != 0.0f) {
            double attrSpeed = player.getAttributeValue(Attributes.MOVEMENT_SPEED);
            boolean sprinting = player.isSprinting();
            boolean suppressAllSpeed = ignoreSprint.isEnabled() && ignoreSpeed.isEnabled();
            if (!suppressAllSpeed) {
                float effSpeed = (float) attrSpeed;
                if (ignoreSprint.isEnabled() && sprinting) {
                    effSpeed /= 1.3f;
                }
                if (ignoreSpeed.isEnabled()) {
                    effSpeed = sprinting ? walkSpeed * 1.3f : walkSpeed;
                }
                modifier *= (effSpeed / walkSpeed + 1.0f) * 0.5f;
            }
        }

        if (!ignoreBow.isEnabled() && player.isUsingItem() && player.getUseItem().is(Items.BOW)) {
            float pull = Math.min(1.0f, player.getTicksUsingItem() / 20.0f);
            modifier *= 1.0f - pull * pull * 0.15f;
        }

        float scale = mode.is("Scaled") ? dynamicScale.getFloatValue() * fovEffectScale : 0.0f;
        return 1.0f + (modifier - 1.0f) * scale;
    }

    public static float computeStaticBowFov(boolean ignoreBow, boolean usingBow, int ticksUsing, float fovEffectScale) {
        if (ignoreBow || !usingBow) {
            return 1.0f;
        }
        float pull = Math.min(1.0f, Math.max(0, ticksUsing) / 20.0f);
        float bowMod = 1.0f - pull * pull * 0.15f;
        return 1.0f + (bowMod - 1.0f) * fovEffectScale;
    }
}
