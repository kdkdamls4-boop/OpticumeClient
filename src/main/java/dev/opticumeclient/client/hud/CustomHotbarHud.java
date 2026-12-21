package dev.opticumeclient.client.hud;

import dev.opticumeclient.client.gui.SystemTheme;
import dev.opticumeclient.client.modules.Category;
import dev.opticumeclient.client.modules.Module;
import dev.opticumeclient.client.render.ColorUtils;
import dev.opticumeclient.client.render.Render2DHelper;
import dev.opticumeclient.client.render.TextureAssets;
import dev.opticumeclient.client.render.Theme;
import dev.opticumeclient.client.render.ThemeManager;
import dev.opticumeclient.client.render.font.OpticumeFonts;
import dev.opticumeclient.client.setting.BooleanSetting;
import dev.opticumeclient.client.setting.ModeSetting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;

/**
 * Liquid Glass / Relic custom hotbar with animated slot selector, Corner & Full Slot digit modes,
 * and integrated custom Hearts, Hunger, and Experience bars replacing vanilla sprites via InGameHudMixin.
 */
public class CustomHotbarHud extends Module {
    private static CustomHotbarHud instance;
    private static boolean vanillaXpBarSuppressed = false;

    private final BooleanSetting smoothSelector = new BooleanSetting(
            "Smooth Selector", "Плавное скольжение рамки выбранного слота", true);
    private final ModeSetting slotNumbers = new ModeSetting(
            "Slot Numbers", "Цифры 1–9 на слотах хотбара (Corner / Full Slot)", "Off", "Off", "Corner", "Full Slot");
    private final BooleanSetting customHearts = new BooleanSetting(
            "Custom Hearts", "Кастомный индикатор здоровья вместо ванильных сердец", true);
    private final BooleanSetting customHunger = new BooleanSetting(
            "Custom Hunger", "Кастомный индикатор голода вместо ванильного", true);
    private final BooleanSetting customXp = new BooleanSetting(
            "Custom XP", "Кастомная полоса опыта и значок уровня вместо ванильных", true);
    private final ModeSetting statusStyle = new ModeSetting(
            "Status Style", "Стиль здоровья и голода (Glass Bars / Custom Icons)", "Glass Bars", "Glass Bars", "Custom Icons")
            .visibleWhen(() -> customHearts.isEnabled() || customHunger.isEnabled());
    private final BooleanSetting xpThemeColor = new BooleanSetting(
            "XP Theme Color", "Красить полосу опыта в градиент темы (выкл = изумрудный)", true)
            .visibleWhen(customXp::isEnabled);
    private final BooleanSetting showSaturation = new BooleanSetting(
            "Saturation", "Показывать насыщение на индикаторе голода", true)
            .visibleWhen(customHunger::isEnabled);

    private float animSlot = 0.0f;
    private float animHealth = 20.0f;
    private float trailHealth = 20.0f;
    private float animAbsorption = 0.0f;
    private float animFood = 20.0f;
    private float animSaturation = 5.0f;
    private float animXp = 0.0f;
    private float hurtPulse = 0.0f;
    private float prevRawHealth = 20.0f;
    private int lastPlayerId = Integer.MIN_VALUE;
    private long lastNanos = System.nanoTime();
    private final int[] gradPair = new int[2];

    public CustomHotbarHud() {
        super("CustomHotbar", "Стеклянный кастомный хотбар, полосы здоровья, голода и опыта", Category.HUD);
        instance = this;
        addSetting(smoothSelector);
        addSetting(slotNumbers);
        addSetting(customHearts);
        addSetting(customHunger);
        addSetting(customXp);
        addSetting(statusStyle);
        addSetting(xpThemeColor);
        addSetting(showSaturation);
        setEnabled(false);
    }

    public static CustomHotbarHud getInstance() {
        return instance;
    }

    public static boolean replacesVanillaHotbar() {
        return instance != null && instance.isEnabled();
    }

    public static boolean replacesVanillaHearts() {
        return replacesVanillaHotbar() && instance.customHearts.isEnabled();
    }

    public static boolean replacesVanillaHunger() {
        return replacesVanillaHotbar() && instance.customHunger.isEnabled();
    }

    public static boolean replacesVanillaXp() {
        return replacesVanillaHotbar() && instance.customXp.isEnabled();
    }

    public static void beginHudFrame() {
        vanillaXpBarSuppressed = false;
    }

    public static void markVanillaXpBarSuppressed() {
        vanillaXpBarSuppressed = true;
    }

    @Override
    public void onRender2D(GuiGraphicsExtractor context, float tickDelta) {
        if (!isEnabled() || mc.player == null || mc.getWindow() == null
                || (mc.gui != null && mc.gui.hud != null && mc.gui.hud.isHidden())) {
            return;
        }
        if (mc.gameMode == null || mc.gameMode.getPlayerMode() == GameType.SPECTATOR) {
            return;
        }

        TextureAssets.ensureInitialized();

        long now = System.nanoTime();
        float dt = Math.min(0.05f, Math.max(0.0001f, (now - lastNanos) / 1.0e9f));
        lastNanos = now;

        updateAnimations(mc.player, dt);

        int sw = mc.getWindow().getGuiScaledWidth();
        int sh = mc.getWindow().getGuiScaledHeight();

        float barW = 184.0f;
        float barH = 22.0f;
        float barX = (sw - barW) * 0.5f;
        float barY = sh - barH - 2.0f;

        ThemeManager.getInstance().getGradientPair(dev.opticumeclient.client.render.ThemeShimmerScope.HUD_WIDGETS, 0, 28, this.gradPair);
        int c1 = this.gradPair[0];
        int c2 = this.gradPair[1];

        HudPanelRenderer.beginWidget("CustomHotbar");
        try {
            renderHotbar(context, mc.player, barX, barY, barW, barH, c1, c2);

            float xpY = barY - 5.5f;
            float xpH = 4.0f;
            int xpStart = xpThemeColor.isEnabled() ? c1 : 0xFF10B981;
            int xpEnd = xpThemeColor.isEnabled() ? c2 : 0xFF84CC16;

            if (customXp.isEnabled() && vanillaXpBarSuppressed) {
                renderXpBar(context, barX, xpY, barW, xpH, xpStart, xpEnd);
            }

            float statusY = barY - 15.5f;
            float statusH = 8.5f;
            float sideW = 82.0f;

            if (customXp.isEnabled() && mc.gameMode.hasExperience() && mc.player.experienceLevel > 0) {
                renderXpLevelBadge(context, sw * 0.5f, statusY, statusH, mc.player.experienceLevel, xpEnd);
            }

            if (mc.gameMode.canHurtPlayer()) {
                if (customHearts.isEnabled()) {
                    renderHearts(context, mc.player, barX, statusY, sideW, statusH);
                }
                boolean hasVehicleHealth = mc.player.getVehicle() instanceof LivingEntity lv && lv.showVehicleHealth();
                if (customHunger.isEnabled() && !hasVehicleHealth) {
                    renderHunger(context, mc.player, barX + barW - sideW, statusY, sideW, statusH);
                }
            }
        } finally {
            HudPanelRenderer.endWidget();
        }
    }

    private void updateAnimations(Player player, float dt) {
        int selected = Mth.clamp(player.getInventory().getSelectedSlot(), 0, 8);
        if (smoothSelector.isEnabled()) {
            float selRate = 1.0f - (float) Math.exp(-22.0f * dt);
            animSlot += (selected - animSlot) * selRate;
        } else {
            animSlot = selected;
        }

        float rawHp = Math.max(0.0f, player.getHealth());
        float rawAbs = Math.max(0.0f, player.getAbsorptionAmount());
        float rawFood = Mth.clamp(player.getFoodData().getFoodLevel(), 0, 20);
        float rawSat = Mth.clamp(player.getFoodData().getSaturationLevel(), 0.0f, 20.0f);
        float rawXp = Mth.clamp(player.experienceProgress, 0.0f, 1.0f);

        if (lastPlayerId != player.getId()) {
            lastPlayerId = player.getId();
            animHealth = rawHp;
            trailHealth = rawHp;
            animAbsorption = rawAbs;
            animFood = rawFood;
            animSaturation = rawSat;
            animXp = rawXp;
            prevRawHealth = rawHp;
            hurtPulse = 0.0f;
            return;
        }

        if (rawHp + 0.05f < prevRawHealth) {
            hurtPulse = 1.0f;
        } else {
            hurtPulse = Math.max(0.0f, hurtPulse - dt * 2.8f);
        }
        prevRawHealth = rawHp;

        float fastRate = 1.0f - (float) Math.exp(-16.0f * dt);
        float slowRate = 1.0f - (float) Math.exp(-4.5f * dt);
        animHealth += (rawHp - animHealth) * fastRate;
        if (trailHealth < animHealth) {
            trailHealth = animHealth;
        } else {
            trailHealth += (animHealth - trailHealth) * slowRate;
        }
        animAbsorption += (rawAbs - animAbsorption) * fastRate;
        animFood += (rawFood - animFood) * fastRate;
        animSaturation += (rawSat - animSaturation) * fastRate;
        if (rawXp + 0.55f < animXp) {
            animXp = rawXp;
        } else {
            animXp += (rawXp - animXp) * fastRate;
        }
    }

    public static int resolveSlotDigitColor(boolean dark, boolean selected, boolean emptySlot,
                                            boolean fullSlot, int c1, int c2) {
        if (fullSlot) {
            if (dark) {
                if (selected) {
                    return ColorUtils.withAlpha(
                            ColorUtils.interpolateColor(0xFFFFFFFF, c2, 0.40f),
                            emptySlot ? 190 : 120
                    );
                }
                return emptySlot ? 0x76CBD5E1 : 0x42CBD5E1;
            }
            if (selected) {
                return ColorUtils.withAlpha(
                        ColorUtils.interpolateColor(0xFF141824, c2, 0.35f),
                        emptySlot ? 225 : 155
                );
            }
            return ColorUtils.rgba(24, 30, 46, emptySlot ? 165 : 105);
        }
        if (dark) {
            return selected ? 0xE6F8FAFC : 0x88CBD5E1;
        }
        return selected
                ? ColorUtils.withAlpha(ColorUtils.interpolateColor(0xFF0F172A, c1, 0.35f), 240)
                : 0xC41E293B;
    }

    private void renderHotbar(GuiGraphicsExtractor context, Player player,
                              float barX, float barY, float barW, float barH, int c1, int c2) {
        final float slotW = 20.0f;
        int selected = Mth.clamp(player.getInventory().getSelectedSlot(), 0, 8);
        HudPanelRenderer.drawSurface(context, "CustomHotbar", barX, barY, barW, barH, 6.0f, 232, 42);

        float selX = barX + 3.0f + animSlot * slotW;
        float selY = barY + 2.0f;
        Render2DHelper.drawRoundedRectFloat(context, selX, selY, 18.0f, 18.0f, 4.5f,
                ColorUtils.withAlpha(c1, 68));
        Render2DHelper.drawGradientRoundedRectFloat(context, selX + 3.0f, barY + barH - 2.4f, 12.0f, 1.5f, 0.75f,
                c1, c1, c2, c2);
        Render2DHelper.drawRoundedOutlineFloat(context, selX, selY, 18.0f, 18.0f, 4.5f, 0.9f,
                ColorUtils.withAlpha(c2, 210));

        boolean cornerDigits = slotNumbers.is("Corner");
        boolean fullSlotDigits = slotNumbers.is("Full Slot");

        boolean dark = SystemTheme.isDark();
        if (fullSlotDigits) {
            for (int i = 0; i < 9; i++) {
                ItemStack stack = player.getInventory().getItem(i);
                String digit = String.valueOf(i + 1);
                float pxSize = 15.0f;
                float textW = HudPanelRenderer.measureHud(OpticumeFonts.KEY_HUD_BOLD, digit, pxSize);
                float slotCenterX = barX + 3.0f + i * slotW + 9.0f;
                float dx = slotCenterX - textW * 0.5f;
                float dy = barY + (barH - pxSize) * 0.5f - 0.5f;
                int digitCol = resolveSlotDigitColor(dark, i == selected, stack.isEmpty(), true, c1, c2);
                HudPanelRenderer.drawHudText(context, OpticumeFonts.KEY_HUD_BOLD, digit, dx, dy, pxSize, digitCol);
            }
        }

        for (int i = 0; i < 9; i++) {
            int ix = Math.round(barX + 4.0f + i * slotW);
            int iy = Math.round(barY + 3.0f);
            ItemStack stack = player.getInventory().getItem(i);
            if (!stack.isEmpty()) {
                context.item(stack, ix, iy);
                context.itemDecorations(mc.font, stack, ix, iy);
            }
            if (cornerDigits) {
                int col = resolveSlotDigitColor(dark, i == selected, stack.isEmpty(), false, c1, c2);
                Render2DHelper.drawScaledText(context, String.valueOf(i + 1), ix + 1.0f, iy + 0.5f, col, 0.56f, dark);
            }
        }

        ItemStack offhand = player.getOffhandItem();
        if (!offhand.isEmpty()) {
            boolean leftSide = player.getMainArm() == HumanoidArm.RIGHT;
            float offW = 24.0f;
            float offX = leftSide ? (barX - offW - 5.0f) : (barX + barW + 5.0f);
            HudPanelRenderer.drawSurface(context, "CustomHotbar", offX, barY, offW, barH, 6.0f, 226, 36);
            int ix = Math.round(offX + 4.0f);
            int iy = Math.round(barY + 3.0f);
            context.item(offhand, ix, iy);
            context.itemDecorations(mc.font, offhand, ix, iy);
        }
    }

    private void renderXpBar(GuiGraphicsExtractor context, float x, float y, float w, float h, int startCol, int endCol) {
        HudPanelRenderer.drawSurface(context, "CustomHotbar", x, y, w, h, 2.0f, 215, 22);
        float innerW = w - 2.0f;
        float fillW = innerW * Mth.clamp(animXp, 0.0f, 1.0f);
        if (fillW > 1.2f) {
            float radius = Math.min(1.5f, fillW * 0.5f);
            int headCol = ColorUtils.interpolateColor(startCol, endCol, Mth.clamp(animXp, 0.0f, 1.0f));
            if (fillW > 4.0f) {
                Render2DHelper.drawGlow(context, x + 1.0f, y + 0.8f, fillW, h - 1.6f, 3.0f,
                        ColorUtils.withAlpha(headCol, 72));
            }
            Render2DHelper.drawGradientRoundedRectFloat(context, x + 1.0f, y + 0.9f, fillW, h - 1.8f, radius,
                    startCol, startCol, headCol, headCol);
        }
    }

    public static int resolveXpBadgeTextColor(boolean dark, int accentCol) {
        int baseText = dark ? 0xFFF8FAFC : 0xFF0F172A;
        return ColorUtils.interpolateColor(baseText, accentCol, 0.40f);
    }

    private void renderXpLevelBadge(GuiGraphicsExtractor context, float centerX, float statusY, float statusH,
                                    int level, int accentCol) {
        String lvlText = String.valueOf(level);
        float pxSize = 7.0f;
        float tw = HudPanelRenderer.measureHud(OpticumeFonts.KEY_HUD_BOLD, lvlText, pxSize);
        float badgeW = Math.min(20.0f, Math.max(14.0f, tw + 6.5f));
        float bx = centerX - badgeW * 0.5f;
        HudPanelRenderer.drawSurface(context, "CustomHotbar", bx, statusY, badgeW, statusH, 3.6f, 228, 28);
        Render2DHelper.drawRoundedOutlineFloat(context, bx, statusY, badgeW, statusH, 3.6f, 0.75f,
                ColorUtils.withAlpha(accentCol, 175));
        float drawSize = pxSize;
        if (tw > badgeW - 3.0f && tw > 0.01f) {
            drawSize = pxSize * ((badgeW - 3.0f) / tw);
            tw = HudPanelRenderer.measureHud(OpticumeFonts.KEY_HUD_BOLD, lvlText, drawSize);
        }
        int textCol = resolveXpBadgeTextColor(SystemTheme.isDark(), accentCol);
        HudPanelRenderer.drawHudText(context, OpticumeFonts.KEY_HUD_BOLD, lvlText,
                centerX - tw * 0.5f, statusY + (statusH - drawSize) * 0.5f - 0.3f, drawSize, textCol);
    }

    private void renderHearts(GuiGraphicsExtractor context, Player player, float x, float y, float w, float h) {
        float maxHp = Math.max(1.0f, player.getMaxHealth());
        float rawHp = Math.max(0.0f, player.getHealth());
        float rawAbs = Math.max(0.0f, player.getAbsorptionAmount());

        boolean poison = player.hasEffect(MobEffects.POISON);
        boolean wither = player.hasEffect(MobEffects.WITHER);
        boolean frozen = player.isFullyFrozen() || player.getTicksFrozen() > 0;
        boolean regen = player.hasEffect(MobEffects.REGENERATION);
        boolean hardcore = mc.level != null && mc.level.getLevelData().isHardcore();

        int colStart;
        int colEnd;
        if (wither) {
            colStart = 0xFF475569;
            colEnd = 0xFF7C3AED;
        } else if (poison) {
            colStart = 0xFF65A30D;
            colEnd = 0xFFA3E635;
        } else if (frozen) {
            colStart = 0xFF0284C7;
            colEnd = 0xFF7DD3FC;
        } else if (hardcore) {
            colStart = 0xFF991B1B;
            colEnd = 0xFFEF4444;
        } else {
            colStart = 0xFFEF4444;
            colEnd = 0xFFFB7185;
        }

        if (statusStyle.is("Custom Icons")) {
            renderHeartIcons(context, x, y, w, h, maxHp, rawHp, rawAbs, colEnd, regen);
            return;
        }

        HudPanelRenderer.drawSurface(context, "CustomHotbar", x, y, w, h, 3.8f, 224, hurtPulse > 0.1f ? 42 : 24);
        if (hurtPulse > 0.05f || rawHp <= 6.0f) {
            float warnAlpha = Math.max(hurtPulse, rawHp <= 6.0f ? (0.35f + 0.35f * (float) Math.sin(System.currentTimeMillis() * 0.01)) : 0.0f);
            Render2DHelper.drawRoundedOutlineFloat(context, x, y, w, h, 3.8f, 0.9f,
                    ColorUtils.withAlpha(0xFFEF4444, Math.round(180.0f * Mth.clamp(warnAlpha, 0.0f, 1.0f))));
        }

        float innerX = x + 1.0f;
        float innerY = y + 1.0f;
        float innerW = w - 2.0f;
        float innerH = h - 2.0f;

        float trailFrac = Mth.clamp(trailHealth / maxHp, 0.0f, 1.0f);
        float hpFrac = Mth.clamp(animHealth / maxHp, 0.0f, 1.0f);
        if (trailFrac > hpFrac + 0.005f) {
            Render2DHelper.drawRoundedRectFloat(context, innerX, innerY, innerW * trailFrac, innerH, 2.8f,
                    ColorUtils.rgba(254, 205, 211, 130));
        }
        if (hpFrac > 0.005f) {
            float fillW = Math.max(3.5f, innerW * hpFrac);
            Render2DHelper.drawGradientRoundedRectFloat(context, innerX, innerY, fillW, innerH, 2.8f,
                    colStart, colStart, colEnd, colEnd);
        }
        if (animAbsorption > 0.05f) {
            float absFrac = Mth.clamp(animAbsorption / 20.0f, 0.0f, 1.0f);
            float absW = Math.max(4.0f, innerW * absFrac);
            Render2DHelper.drawGradientRoundedRectFloat(context, innerX, y + 0.5f, absW, 1.5f, 0.75f,
                    0xFFF59E0B, 0xFFF59E0B, 0xFFFDE047, 0xFFFDE047);
        }

        float pulse = 1.0f + hurtPulse * 0.14f;
        float iconSize = 5.6f * pulse;
        float iconY = y + (h - iconSize) * 0.5f;
        Render2DHelper.drawTextureFloat(context, TextureAssets.HUD_HEART_ICON, x + 3.0f, iconY, iconSize, iconSize,
                ColorUtils.interpolateColor(colEnd, 0xFFFFFFFF, hurtPulse * 0.45f));

        String hpText = formatHalfValue(rawHp);
        float pxSize = 6.6f;
        float ty = y + (h - pxSize) * 0.5f - 0.3f;
        float rightEdge = x + w - 3.5f;
        float fillRightX = hpFrac > 0.005f ? (innerX + Math.max(3.5f, innerW * hpFrac)) : innerX;
        int surfaceBg = SystemTheme.isDark() ? 0xFF141517 : SystemTheme.surface();
        if (rawAbs > 0.05f) {
            String absText = " +" + formatHalfValue(rawAbs);
            float absW = HudPanelRenderer.measureHud(OpticumeFonts.KEY_HUD_SEMIBOLD, absText, pxSize);
            float absX = rightEdge - absW;
            int absBg = (fillRightX >= absX + absW * 0.5f) ? colEnd : surfaceBg;
            int absCol = SystemTheme.ensureContrastOn(0xFFFDE047, absBg);
            HudPanelRenderer.drawHudText(context, OpticumeFonts.KEY_HUD_SEMIBOLD, absText,
                    absX, ty, pxSize, absCol);
            rightEdge -= absW;
        }
        float hpW = HudPanelRenderer.measureHud(OpticumeFonts.KEY_HUD_BOLD, hpText, pxSize);
        float hpX = rightEdge - hpW;
        int hpBg = (fillRightX >= hpX + hpW * 0.5f) ? colEnd : surfaceBg;
        int hpCol = SystemTheme.contrastOn(hpBg);
        HudPanelRenderer.drawHudText(context, OpticumeFonts.KEY_HUD_BOLD, hpText,
                hpX, ty, pxSize, hpCol);
    }

    private void renderHeartIcons(GuiGraphicsExtractor context, float x, float y, float w, float h,
                                  float maxHp, float rawHp, float rawAbs, int heartColor, boolean regen) {
        HudPanelRenderer.drawSurface(context, "CustomHotbar", x, y, w, h, 3.8f, 172, 18);

        int filledHalfUnits = Mth.ceil(rawHp);
        int maxHearts = 10;
        float hpPerSlot = Math.max(2.0f, maxHp / 10.0f);
        float iconSize = 6.8f;
        float step = 7.9f;
        float baseX = x + 1.8f;
        float baseY = y + (h - iconSize) * 0.5f;
        int regenWaveSlot = regen ? (int) ((System.currentTimeMillis() / 90L) % 14L) : -1;

        for (int i = 0; i < maxHearts; i++) {
            float ix = baseX + i * step;
            float iy = baseY;
            if (rawHp <= 4.0f) {
                iy += ((i + (int) (System.currentTimeMillis() / 90L)) % 2 == 0) ? -0.4f : 0.4f;
            } else if (i == regenWaveSlot) {
                iy -= 1.0f;
            }

            Render2DHelper.drawTextureFloat(context, TextureAssets.HUD_HEART_ICON, ix, iy, iconSize, iconSize, 0x7011141E);

            float slotThreshold = (i + 1) * hpPerSlot;
            float prevThreshold = i * hpPerSlot;
            if (filledHalfUnits >= slotThreshold) {
                Render2DHelper.drawTextureFloat(context, TextureAssets.HUD_HEART_ICON, ix, iy, iconSize, iconSize, heartColor);
            } else if (filledHalfUnits > prevThreshold) {
                Render2DHelper.drawCroppedTextureFloat(context, TextureAssets.HUD_HEART_ICON,
                        ix, iy, iconSize * 0.5f, iconSize, 0.0f, 0.0f, 0.5f, 1.0f, heartColor);
            }
        }

        if (rawAbs > 0.05f) {
            String absText = "+" + formatHalfValue(rawAbs);
            float pxSize = 6.2f;
            float absW = HudPanelRenderer.measureHud(OpticumeFonts.KEY_HUD_BOLD, absText, pxSize);
            float bx = x + w - absW - 4.0f;
            float by = y + (h - pxSize) * 0.5f - 0.3f;
            Render2DHelper.drawRoundedRectFloat(context, bx - 2.0f, y + 1.0f, absW + 4.0f, h - 2.0f, 2.5f, 0xCC181B26);
            HudPanelRenderer.drawHudText(context, OpticumeFonts.KEY_HUD_BOLD, absText, bx, by, pxSize, 0xFFFDE047);
        }
    }

    private void renderHunger(GuiGraphicsExtractor context, Player player, float x, float y, float w, float h) {
        int rawFood = Mth.clamp(player.getFoodData().getFoodLevel(), 0, 20);
        boolean hungerEffect = player.hasEffect(MobEffects.HUNGER);
        int colStart = hungerEffect ? 0xFF65A30D : 0xFFD97706;
        int colEnd = hungerEffect ? 0xFF84CC16 : 0xFFFBBF24;

        if (statusStyle.is("Custom Icons")) {
            renderHungerIcons(context, x, y, w, h, rawFood, colEnd);
            return;
        }

        HudPanelRenderer.drawSurface(context, "CustomHotbar", x, y, w, h, 3.8f, 224, 24);
        float innerX = x + 1.0f;
        float innerY = y + 1.0f;
        float innerW = w - 2.0f;
        float innerH = h - 2.0f;

        float foodFrac = Mth.clamp(animFood / 20.0f, 0.0f, 1.0f);
        float fillX = innerX + innerW;
        if (foodFrac > 0.005f) {
            float fillW = Math.max(3.5f, innerW * foodFrac);
            fillX = innerX + innerW - fillW;
            Render2DHelper.drawGradientRoundedRectFloat(context, fillX, innerY, fillW, innerH, 2.8f,
                    colEnd, colEnd, colStart, colStart);
        }

        if (showSaturation.isEnabled() && animSaturation > 0.1f) {
            float satFrac = Mth.clamp(animSaturation / 20.0f, 0.0f, 1.0f);
            float satW = Math.max(4.0f, innerW * satFrac);
            Render2DHelper.drawGradientRoundedRectFloat(context, innerX + innerW - satW, y + h - 2.0f, satW, 1.4f, 0.7f,
                    0xFFFDE047, 0xFFFDE047, 0xFFF59E0B, 0xFFF59E0B);
        }

        float iconSize = 5.8f;
        Render2DHelper.drawTextureFloat(context, TextureAssets.HUD_HUNGER_ICON,
                x + w - iconSize - 3.0f, y + (h - iconSize) * 0.5f, iconSize, iconSize, colEnd);

        String foodText = String.valueOf(rawFood);
        float pxSize = 6.6f;
        float foodW = HudPanelRenderer.measureHud(OpticumeFonts.KEY_HUD_BOLD, foodText, pxSize);
        boolean overFill = foodFrac > 0.005f && fillX <= (x + 3.5f + foodW * 0.5f);
        int foodBg = overFill ? colEnd : (SystemTheme.isDark() ? 0xFF141517 : SystemTheme.surface());
        int foodCol = SystemTheme.contrastOn(foodBg);
        HudPanelRenderer.drawHudText(context, OpticumeFonts.KEY_HUD_BOLD, foodText,
                x + 3.5f, y + (h - pxSize) * 0.5f - 0.3f, pxSize, foodCol);
    }

    private void renderHungerIcons(GuiGraphicsExtractor context, float x, float y, float w, float h,
                                   int rawFood, int hungerColor) {
        HudPanelRenderer.drawSurface(context, "CustomHotbar", x, y, w, h, 3.8f, 172, 18);

        float iconSize = 6.8f;
        float step = 7.9f;
        float rightStart = x + w - 1.8f - iconSize;
        float baseY = y + (h - iconSize) * 0.5f;

        for (int i = 0; i < 10; i++) {
            float ix = rightStart - i * step;
            float iy = baseY;
            if (animSaturation <= 0.01f && ((i + (int) (System.currentTimeMillis() / 180L)) % 5 == 0)) {
                iy += 0.35f;
            }
            Render2DHelper.drawTextureFloat(context, TextureAssets.HUD_HUNGER_ICON, ix, iy, iconSize, iconSize, 0x7011141E);

            int fullVal = (i + 1) * 2;
            int halfVal = i * 2 + 1;
            if (rawFood >= fullVal) {
                Render2DHelper.drawTextureFloat(context, TextureAssets.HUD_HUNGER_ICON, ix, iy, iconSize, iconSize, hungerColor);
            } else if (rawFood >= halfVal) {
                Render2DHelper.drawCroppedTextureFloat(context, TextureAssets.HUD_HUNGER_ICON,
                        ix + iconSize * 0.5f, iy, iconSize * 0.5f, iconSize, 0.5f, 0.0f, 0.5f, 1.0f, hungerColor);
            }
        }

        if (showSaturation.isEnabled() && animSaturation > 0.1f) {
            float innerW = w - 4.0f;
            float satW = Math.max(4.0f, innerW * Mth.clamp(animSaturation / 20.0f, 0.0f, 1.0f));
            Render2DHelper.drawGradientRoundedRectFloat(context, x + w - 2.0f - satW, y + h - 1.5f, satW, 1.1f, 0.55f,
                    0xFFFDE047, 0xFFFDE047, 0xFFF59E0B, 0xFFF59E0B);
        }
    }

    private static String formatHalfValue(float val) {
        float rounded = Math.round(val * 2.0f) * 0.5f;
        if (Math.abs(rounded - Math.round(rounded)) < 0.05f) {
            return String.valueOf(Math.round(rounded));
        }
        return String.format(java.util.Locale.ROOT, "%.1f", rounded);
    }
}
