package dev.opticumeclient.client.modules.visuals;

import dev.opticumeclient.client.modules.Category;
import dev.opticumeclient.client.modules.Module;
import dev.opticumeclient.client.render.ColorUtils;
import dev.opticumeclient.client.render.Render2DHelper;
import dev.opticumeclient.client.render.ThemeManager;
import dev.opticumeclient.client.setting.BooleanSetting;
import dev.opticumeclient.client.setting.NumberSetting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.equipment.Equippable;

import java.lang.ref.WeakReference;

/**
 * Container & Inventory UX enhancements:
 * - Smooth opening animation & glass themed container backdrop
 * - Glowing accent border on hovered slot
 * - Compact durability percentage overlay on damaged gear
 * - Green upgrade arrow (▲) on armor pieces stronger than currently equipped
 */
public class BetterInventoryModule extends Module {
    private static BetterInventoryModule INSTANCE;

    private final BooleanSetting openAnimation = new BooleanSetting("OpenAnimation", "Плавная анимация открытия контейнера", true);
    private final NumberSetting animSpeed = (NumberSetting) new NumberSetting("AnimSpeed", "Скорость анимации открытия", 0.22, 0.08, 0.50, 0.02)
            .visibleWhen(openAnimation::isEnabled);
    private final BooleanSetting glassBackdrop = new BooleanSetting("GlassBackdrop", "Стеклянная рамка и свечение за окном инвентаря", true);
    private final BooleanSetting slotHighlight = new BooleanSetting("SlotHighlight", "Акцентная подсветка наведённого слота", true);
    private final BooleanSetting durabilityPercent = new BooleanSetting("Durability%", "Процент прочности на повреждённых предметах", true);
    private final BooleanSetting armorUpgradeHint = new BooleanSetting("ArmorHint", "Стрелка ▲ на более сильной броне в инвентаре", true);

    private WeakReference<AbstractContainerScreen<?>> lastScreenRef = null;
    private float openProgress = 1.0f;
    private long lastRenderNs = 0L;
    private boolean posePushed = false;
    private GuiGraphicsExtractor pushedGraphics = null;

    public BetterInventoryModule() {
        super("BetterInventory", "Плавное открытие инвентаря, проценты прочности, подсветка слота и подсказка апгрейда брони", Category.VISUALS);
        INSTANCE = this;
        addSetting(openAnimation);
        addSetting(animSpeed);
        addSetting(glassBackdrop);
        addSetting(slotHighlight);
        addSetting(durabilityPercent);
        addSetting(armorUpgradeHint);
    }

    public static BetterInventoryModule getInstance() {
        return INSTANCE;
    }

    @Override
    public void onDisable() {
        lastScreenRef = null;
        openProgress = 1.0f;
        lastRenderNs = 0L;
        posePushed = false;
        pushedGraphics = null;
    }

    private void safePopIfSameFrame(GuiGraphicsExtractor graphics) {
        if (posePushed) {
            if (graphics != null && graphics == pushedGraphics) {
                try {
                    graphics.pose().popMatrix();
                } catch (IllegalStateException ignored) {
                }
            }
            posePushed = false;
            pushedGraphics = null;
        }
    }

    public boolean hasCachedScreenForTest() {
        return lastScreenRef != null && lastScreenRef.get() != null;
    }

    public static float advanceOpenProgress(float current, float speed, float dtSeconds) {
        float clampedDt = Math.max(0.0f, Math.min(0.05f, dtSeconds));
        return Math.min(1.0f, current + speed * clampedDt * 15.0f);
    }

    public void onScreenRenderPre(AbstractContainerScreen<?> screen, GuiGraphicsExtractor graphics,
                                  int leftPos, int topPos, int imageWidth, int imageHeight) {
        safePopIfSameFrame(graphics);
        if (!isEnabled() || graphics == null) return;
        AbstractContainerScreen<?> prev = lastScreenRef != null ? lastScreenRef.get() : null;
        long nowNs = System.nanoTime();
        if (screen != prev) {
            lastScreenRef = screen != null ? new WeakReference<>(screen) : null;
            lastRenderNs = nowNs;
            openProgress = openAnimation.isEnabled() ? 0.86f : 1.0f;
        } else if (openAnimation.isEnabled() && openProgress < 1.0f) {
            float dt = lastRenderNs > 0L ? (nowNs - lastRenderNs) * 1.0e-9f : 1.0f / 60.0f;
            lastRenderNs = nowNs;
            openProgress = advanceOpenProgress(openProgress, animSpeed.getFloatValue(), dt);
        } else {
            lastRenderNs = nowNs;
            openProgress = 1.0f;
        }

        if (openAnimation.isEnabled() && openProgress < 0.995f) {
            float cx = leftPos + imageWidth * 0.5f;
            float cy = topPos + imageHeight * 0.5f;
            graphics.pose().pushMatrix();
            graphics.pose().translate(cx, cy);
            graphics.pose().scale(openProgress, openProgress);
            graphics.pose().translate(-cx, -cy);
            posePushed = true;
            pushedGraphics = graphics;
        }

        if (glassBackdrop.isEnabled()) {
            int accent = ThemeManager.getInstance().getAccentColor(0);
            float pad = 4.0f * openProgress;
            Render2DHelper.drawGlow(graphics, leftPos - pad, topPos - pad, imageWidth + pad * 2.0f, imageHeight + pad * 2.0f,
                    8.0f, ColorUtils.withAlpha(accent, Math.round(52.0f * openProgress)));
            Render2DHelper.drawRoundedOutlineFloat(graphics, leftPos - 1.0f, topPos - 1.0f, imageWidth + 2.0f, imageHeight + 2.0f,
                    3.5f, 1.0f, ColorUtils.withAlpha(accent, Math.round(145.0f * openProgress)));
        }
    }

    public void onScreenRenderPost(AbstractContainerScreen<?> screen, GuiGraphicsExtractor graphics,
                                   Slot hoveredSlot, int leftPos, int topPos) {
        safePopIfSameFrame(graphics);
        if (!isEnabled() || graphics == null || screen == null || mc.player == null) return;

        int accent = ThemeManager.getInstance().getAccentColor(0);
        if (slotHighlight.isEnabled() && hoveredSlot != null) {
            float sx = leftPos + hoveredSlot.x;
            float sy = topPos + hoveredSlot.y;
            Render2DHelper.drawRoundedOutline(graphics, sx - 0.5f, sy - 0.5f, 17.0f, 17.0f, 2.5f, 1.1f, ColorUtils.withAlpha(accent, 230));
        }

        if (!durabilityPercent.isEnabled() && !armorUpgradeHint.isEnabled()) {
            return;
        }

        Inventory inv = mc.player.getInventory();
        for (Slot slot : screen.getMenu().slots) {
            if (!slot.hasItem()) continue;
            ItemStack st = slot.getItem();
            float sx = leftPos + slot.x;
            float sy = topPos + slot.y;

            if (durabilityPercent.isEnabled() && st.isDamageableItem() && st.isDamaged() && st.getMaxDamage() > 0) {
                int pct = Math.max(1, Math.min(99, Math.round((1.0f - (float) st.getDamageValue() / st.getMaxDamage()) * 100.0f)));
                int col = pct > 50 ? 0xFF4ADE80 : (pct > 25 ? 0xFFFACC15 : 0xFFFF5252);
                Render2DHelper.drawScaledText(graphics, pct + "%", sx + 1.0f, sy + 10.0f, col, 0.56f, true);
            }

            if (armorUpgradeHint.isEnabled() && slot.container == inv && slot.getContainerSlot() < 36) {
                Equippable eq = st.get(DataComponents.EQUIPPABLE);
                if (eq != null && eq.slot().isArmor()) {
                    double candidateScore = getArmorScore(st, eq.slot());
                    ItemStack equipped = mc.player.getItemBySlot(eq.slot());
                    double currentScore = equipped.isEmpty() ? 0.0 : getArmorScore(equipped, eq.slot());
                    if (candidateScore > currentScore + 0.01) {
                        Render2DHelper.drawScaledText(graphics, "▲", sx + 10.5f, sy + 0.5f, 0xFF4ADE80, 0.62f, true);
                    }
                }
            }
        }
    }

    private static double getArmorScore(ItemStack stack, EquipmentSlot slot) {
        if (stack == null || stack.isEmpty()) return 0.0;
        final double[] score = {0.0};
        stack.forEachModifier(slot, (attr, mod) -> {
            if (attr.equals(Attributes.ARMOR)) {
                score[0] += mod.amount();
            } else if (attr.equals(Attributes.ARMOR_TOUGHNESS)) {
                score[0] += mod.amount() * 0.35;
            }
        });
        return score[0];
    }
}
