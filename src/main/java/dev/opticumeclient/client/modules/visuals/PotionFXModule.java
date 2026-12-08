package dev.opticumeclient.client.modules.visuals;

import dev.opticumeclient.client.modules.Category;
import dev.opticumeclient.client.modules.Module;
import dev.opticumeclient.client.render.ColorUtils;
import dev.opticumeclient.client.render.Render2DHelper;
import dev.opticumeclient.client.render.ThemeManager;
import dev.opticumeclient.client.setting.BooleanSetting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.util.Mth;

/**
 * Visual decluttering and status feedback for potion effects & low-health combat vignette:
 * - Hide vanilla top-right potion badges
 * - Cull own swirling potion particles near the player
 * - Subtle peripheral low-health or active-potion screen glow
 */
public class PotionFXModule extends Module {
    private static PotionFXModule INSTANCE;

    private final BooleanSetting hideVanillaHudIcons = new BooleanSetting("HideVanillaIcons", "Скрывать ванильные иконки эффектов справа сверху", true);
    private final BooleanSetting hideOwnParticles = new BooleanSetting("HideOwnParticles", "Убирать собственные мешающие частицы зелий", true);
    private final BooleanSetting lowHealthVignette = new BooleanSetting("LowHealthGlow", "Мягкая красная подсветка краёв экрана при малом HP", true);
    private final BooleanSetting activePotionEdgeGlow = new BooleanSetting("PotionEdgeGlow", "Лёгкое свечение по краям при активных баффах", false);

    public PotionFXModule() {
        super("PotionFX", "Очистка лишних эффектов зелий и мягкая индикация низкого здоровья", Category.VISUALS);
        INSTANCE = this;
        addSetting(hideVanillaHudIcons);
        addSetting(hideOwnParticles);
        addSetting(lowHealthVignette);
        addSetting(activePotionEdgeGlow);
    }

    public static PotionFXModule getInstance() {
        return INSTANCE;
    }

    public boolean shouldHideVanillaEffects() {
        return isEnabled() && hideVanillaHudIcons.isEnabled();
    }

    public boolean shouldCullOwnParticle(double x, double y, double z) {
        if (!isEnabled() || !hideOwnParticles.isEnabled() || mc.player == null) {
            return false;
        }
        double dx = x - mc.player.getX();
        double dy = y - (mc.player.getY() + mc.player.getBbHeight() * 0.5);
        double dz = z - mc.player.getZ();
        return (dx * dx + dy * dy + dz * dz) <= 0.95;
    }

    @Override
    public void onRender2D(GuiGraphicsExtractor context, float tickDelta) {
        if (!isEnabled() || mc.player == null || mc.getWindow() == null) return;
        float sw = mc.getWindow().getGuiScaledWidth();
        float sh = mc.getWindow().getGuiScaledHeight();

        if (lowHealthVignette.isEnabled()) {
            float hp = mc.player.getHealth();
            if (hp <= 8.0f && hp > 0.0f) {
                float strength = Mth.clamp((8.0f - hp) / 7.0f, 0.0f, 1.0f);
                float pulse = 0.65f + 0.35f * Mth.sin(System.currentTimeMillis() * 0.008f);
                int alpha = Math.round(58.0f * strength * pulse);
                drawEdgeBorder(context, sw, sh, ColorUtils.withAlpha(0xFFE53935, alpha), 12.0f);
            }
        }

        if (activePotionEdgeGlow.isEnabled() && !mc.player.getActiveEffects().isEmpty()) {
            int accent = ThemeManager.getInstance().getAccentColor(0);
            drawEdgeBorder(context, sw, sh, ColorUtils.withAlpha(accent, 28), 6.0f);
        }
    }

    private static void drawEdgeBorder(GuiGraphicsExtractor ctx, float sw, float sh, int color, float thickness) {
        Render2DHelper.drawRect(ctx, 0.0f, 0.0f, sw, thickness, color);
        Render2DHelper.drawRect(ctx, 0.0f, sh - thickness, sw, thickness, color);
        Render2DHelper.drawRect(ctx, 0.0f, thickness, thickness, sh - thickness * 2.0f, color);
        Render2DHelper.drawRect(ctx, sw - thickness, thickness, thickness, sh - thickness * 2.0f, color);
    }
}
