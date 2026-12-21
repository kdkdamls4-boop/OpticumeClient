package dev.opticumeclient.client.modules.visuals;

import dev.opticumeclient.client.gui.SystemTheme;
import dev.opticumeclient.client.hud.HudPanelRenderer;
import dev.opticumeclient.client.modules.Category;
import dev.opticumeclient.client.modules.Module;
import dev.opticumeclient.client.render.ColorUtils;
import dev.opticumeclient.client.render.Render2DHelper;
import dev.opticumeclient.client.render.TextureAssets;
import dev.opticumeclient.client.render.ThemeManager;
import dev.opticumeclient.client.render.ThemeShimmerScope;
import dev.opticumeclient.client.render.font.OpticumeFonts;
import dev.opticumeclient.client.setting.BooleanSetting;
import dev.opticumeclient.client.setting.NumberSetting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.ContainerScreen;
import net.minecraft.client.gui.screens.inventory.CraftingScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.gui.screens.inventory.ShulkerBoxScreen;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.equipment.Equippable;

import java.lang.ref.WeakReference;
import java.util.function.BiConsumer;

/**
 * Container & Inventory UX enhancements:
 * - Custom Liquid Glass container UI matching CustomHotbarHud (Inventory, Chest, Crafting, Shulker)
 * - Smooth opening animation & glass themed container backdrop
 * - Glowing accent border on hovered slot
 * - Compact durability percentage overlay on damaged gear
 * - Green upgrade arrow (▲) on armor pieces stronger than currently equipped
 */
public class BetterInventoryModule extends Module {
    private static BetterInventoryModule INSTANCE;

    private final BooleanSetting customUi = new BooleanSetting("CustomUI", "Стеклянный кастомный интерфейс инвентаря и сундуков в стиле CustomHotbar", true);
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
    private GuiGraphicsExtractor lastAdvanceGraphics = null;
    private boolean posePushed = false;
    private GuiGraphicsExtractor pushedGraphics = null;
    private final int[] gradPair = new int[2];
    private final ArmorScoreAccumulator armorScoreAcc = new ArmorScoreAccumulator();

    private static final class ArmorScoreAccumulator implements BiConsumer<Holder<Attribute>, AttributeModifier> {
        double score;

        void reset() {
            score = 0.0;
        }

        @Override
        public void accept(Holder<Attribute> attr, AttributeModifier mod) {
            if (attr.equals(Attributes.ARMOR)) {
                score += mod.amount();
            } else if (attr.equals(Attributes.ARMOR_TOUGHNESS)) {
                score += mod.amount() * 0.35;
            }
        }
    }

    public BetterInventoryModule() {
        super("BetterInventory", "Кастомный Liquid Glass инвентарь, плавное открытие, прочность, подсветка слота и подсказка брони", Category.VISUALS);
        INSTANCE = this;
        addSetting(customUi);
        addSetting(openAnimation);
        addSetting(animSpeed);
        addSetting(glassBackdrop);
        addSetting(slotHighlight);
        addSetting(durabilityPercent);
        addSetting(armorUpgradeHint);
    }

    public static boolean isSupportedCustomScreen(AbstractContainerScreen<?> screen) {
        return screen instanceof InventoryScreen
                || screen instanceof ContainerScreen
                || screen instanceof CraftingScreen
                || screen instanceof ShulkerBoxScreen;
    }

    public boolean isCustomUiEnabled() {
        return customUi.isEnabled();
    }

    public boolean isCustomUiActiveFor(AbstractContainerScreen<?> screen) {
        return isEnabled() && customUi.isEnabled() && isSupportedCustomScreen(screen);
    }

    public static Identifier resolveCustomEmptySlotIcon(Identifier vanillaSprite) {
        if (vanillaSprite == null) return null;
        return switch (vanillaSprite.getPath()) {
            case "container/slot/helmet" -> TextureAssets.SLOT_HELMET_ICON;
            case "container/slot/chestplate" -> TextureAssets.SLOT_CHESTPLATE_ICON;
            case "container/slot/leggings" -> TextureAssets.SLOT_LEGGINGS_ICON;
            case "container/slot/boots" -> TextureAssets.SLOT_BOOTS_ICON;
            case "container/slot/shield" -> TextureAssets.SLOT_SHIELD_ICON;
            default -> null;
        };
    }

    public boolean renderCustomEmptySlotIcon(AbstractContainerScreen<?> screen, GuiGraphicsExtractor graphics,
                                             Identifier vanillaSprite, int x, int y) {
        if (graphics == null || !isCustomUiActiveFor(screen)) return false;
        Identifier icon = resolveCustomEmptySlotIcon(vanillaSprite);
        if (icon == null) return false;
        TextureAssets.ensureInitialized();
        boolean dark = SystemTheme.isDark();
        int tint = dark ? ColorUtils.rgba(255, 255, 255, 96) : ColorUtils.withAlpha(SystemTheme.mutedFg(), 150);
        Render2DHelper.drawTextureFloat(graphics, icon, x + 2.0f, y + 2.0f, 12.0f, 12.0f, tint);
        return true;
    }

    public static BetterInventoryModule getInstance() {
        return INSTANCE;
    }

    @Override
    public void onDisable() {
        lastScreenRef = null;
        openProgress = 1.0f;
        lastRenderNs = 0L;
        lastAdvanceGraphics = null;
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
        float clampedDt = Math.max(0.0001f, Math.min(0.05f, dtSeconds));
        float decaySpeed = Math.max(6.0f, speed * 72.0f);
        float next = current + (1.0f - current) * (1.0f - (float) Math.exp(-decaySpeed * clampedDt));
        return next > 0.996f ? 1.0f : next;
    }

    public static float computeBetterTabZoom(float openAnim) {
        float clamped = Math.max(0.0f, Math.min(1.0f, openAnim));
        float inv = 1.0f - clamped;
        float ease = 1.0f - inv * inv * inv;
        return 0.90f + 0.10f * ease;
    }

    private void updateOpenAnim(AbstractContainerScreen<?> screen, GuiGraphicsExtractor graphics) {
        AbstractContainerScreen<?> prev = lastScreenRef != null ? lastScreenRef.get() : null;
        long nowNs = System.nanoTime();
        if (screen != prev) {
            lastScreenRef = screen != null ? new WeakReference<>(screen) : null;
            lastRenderNs = nowNs;
            lastAdvanceGraphics = graphics;
            openProgress = openAnimation.isEnabled() ? 0.0f : 1.0f;
        } else if (graphics != lastAdvanceGraphics) {
            // Advance strictly once per GuiGraphicsExtractor frame so background and slots share identical zoom.
            lastAdvanceGraphics = graphics;
            if (openAnimation.isEnabled() && openProgress < 1.0f) {
                float dt = lastRenderNs > 0L ? (nowNs - lastRenderNs) * 1.0e-9f : 1.0f / 60.0f;
                openProgress = advanceOpenProgress(openProgress, animSpeed.getFloatValue(), dt);
            } else {
                openProgress = 1.0f;
            }
            lastRenderNs = nowNs;
        }
    }

    public void onScreenRenderPre(AbstractContainerScreen<?> screen, GuiGraphicsExtractor graphics,
                                  int leftPos, int topPos, int imageWidth, int imageHeight) {
        safePopIfSameFrame(graphics);
        if (!isEnabled() || graphics == null) return;
        updateOpenAnim(screen, graphics);

        if (openAnimation.isEnabled() && openProgress < 0.996f) {
            float zoom = computeBetterTabZoom(openProgress);
            float cx = leftPos + imageWidth * 0.5f;
            float cy = topPos + imageHeight * 0.5f;
            graphics.pose().pushMatrix();
            graphics.pose().translate(cx, cy);
            graphics.pose().scale(zoom, zoom);
            graphics.pose().translate(-cx, -cy);
            posePushed = true;
            pushedGraphics = graphics;
        }

        if (glassBackdrop.isEnabled() && !isCustomUiActiveFor(screen)) {
            int accent = ThemeManager.getInstance().getAccentColor(0);
            float pad = 4.0f * openProgress;
            Render2DHelper.drawGlow(graphics, leftPos - pad, topPos - pad, imageWidth + pad * 2.0f, imageHeight + pad * 2.0f,
                    8.0f, ColorUtils.withAlpha(accent, Math.round(52.0f * openProgress)));
            Render2DHelper.drawRoundedOutlineFloat(graphics, leftPos - 1.0f, topPos - 1.0f, imageWidth + 2.0f, imageHeight + 2.0f,
                    3.5f, 1.0f, ColorUtils.withAlpha(accent, Math.round(145.0f * openProgress)));
        }
    }

    public void renderCustomContainerBackground(AbstractContainerScreen<?> screen, GuiGraphicsExtractor graphics,
                                                int leftPos, int topPos, int imageWidth, int imageHeight,
                                                int mouseX, int mouseY) {
        if (screen == null || graphics == null || !isCustomUiActiveFor(screen)) return;
        updateOpenAnim(screen, graphics);

        boolean bgPosePushed = false;
        if (!(posePushed && pushedGraphics == graphics) && openAnimation.isEnabled() && openProgress < 0.996f) {
            float zoom = computeBetterTabZoom(openProgress);
            float cx = leftPos + imageWidth * 0.5f;
            float cy = topPos + imageHeight * 0.5f;
            graphics.pose().pushMatrix();
            graphics.pose().translate(cx, cy);
            graphics.pose().scale(zoom, zoom);
            graphics.pose().translate(-cx, -cy);
            bgPosePushed = true;
        }

        ThemeManager.getInstance().getGradientPair(ThemeShimmerScope.HUD_WIDGETS, 0, 30, this.gradPair);
        int c1 = this.gradPair[0];
        int c2 = this.gradPair[1];
        boolean dark = SystemTheme.isDark();

        HudPanelRenderer.beginWidget("BetterInventory");
        try {
            // Outer Liquid Glass container surface matching CustomHotbarHud
            float panelX = leftPos - 2.0f;
            float panelY = topPos - 2.0f;
            float panelW = imageWidth + 4.0f;
            float panelH = imageHeight + 4.0f;
            HudPanelRenderer.drawSurface(graphics, "BetterInventory", panelX, panelY, panelW, panelH, 8.0f, 232, 42);

            // Subtle theme accent rim around the container
            Render2DHelper.drawRoundedOutlineFloat(graphics, panelX, panelY, panelW, panelH, 8.0f, 0.9f,
                    ColorUtils.withAlpha(ColorUtils.interpolateColor(c1, c2, 0.5f), dark ? 115 : 135));

            // Player preview card inside InventoryScreen
            if (screen instanceof InventoryScreen) {
                float cardX = leftPos + 25.0f;
                float cardY = topPos + 7.0f;
                float cardW = 51.0f;
                float cardH = 72.0f;
                int cardFill = dark ? ColorUtils.rgba(10, 12, 18, 125) : ColorUtils.rgba(18, 22, 32, 42);
                int cardBorder = dark ? ColorUtils.rgba(255, 255, 255, 34) : ColorUtils.withAlpha(c1, 78);
                Render2DHelper.drawRoundedRectFloat(graphics, cardX, cardY, cardW, cardH, 6.0f, cardFill);
                Render2DHelper.drawRoundedOutlineFloat(graphics, cardX, cardY, cardW, cardH, 6.0f, 0.8f, cardBorder);
                if (mc.player != null) {
                    InventoryScreen.extractEntityInInventoryFollowsMouse(graphics,
                            leftPos + 26, topPos + 8, leftPos + 75, topPos + 78,
                            30, 0.0625f, (float) mouseX, (float) mouseY, mc.player);
                }
            }

            // Smooth SDF crafting arrow centered in the gap between crafting grid and result slot
            if (screen instanceof InventoryScreen) {
                drawCraftingArrow(graphics, leftPos + 136.0f, topPos + 35.5f, c1, dark);
            } else if (screen instanceof CraftingScreen) {
                drawCraftingArrow(graphics, leftPos + 96.0f, topPos + 43.0f, c1, dark);
            }

            // Subtle 1px section divider above player inventory label (ContainerScreen only; Crafting/Shulker lack vertical gap)
            if (mc.player != null && screen instanceof ContainerScreen) {
                Inventory inv = mc.player.getInventory();
                int minInvY = Integer.MAX_VALUE;
                for (Slot slot : screen.getMenu().slots) {
                    if (slot.isActive() && slot.container == inv && slot.getContainerSlot() >= 9 && slot.getContainerSlot() < 36) {
                        minInvY = Math.min(minInvY, slot.y);
                    }
                }
                if (minInvY < Integer.MAX_VALUE) {
                    int divCol = dark ? ColorUtils.rgba(255, 255, 255, 28) : ColorUtils.rgba(20, 24, 34, 36);
                    Render2DHelper.drawRect(graphics, leftPos + 8.0f, topPos + minInvY - 14.0f, imageWidth - 16.0f, 1.0f, divCol);
                }
            }

            // Rounded glass slot wells matching CustomHotbarHud
            int slotFill = dark ? ColorUtils.rgba(255, 255, 255, 18) : ColorUtils.rgba(255, 255, 255, 108);
            int slotBorder = dark ? ColorUtils.rgba(255, 255, 255, 34) : ColorUtils.rgba(25, 30, 42, 42);
            int hoverFill = ColorUtils.withAlpha(c1, 52);
            int hoverBorder = ColorUtils.withAlpha(c2, 200);

            for (Slot slot : screen.getMenu().slots) {
                if (!slot.isActive()) continue;
                float sx = leftPos + slot.x - 0.5f;
                float sy = topPos + slot.y - 0.5f;
                boolean hovered = slotHighlight.isEnabled()
                        && mouseX >= leftPos + slot.x - 1 && mouseX < leftPos + slot.x + 17
                        && mouseY >= topPos + slot.y - 1 && mouseY < topPos + slot.y + 17;
                Render2DHelper.drawRoundedRectFloat(graphics, sx, sy, 17.0f, 17.0f, 3.5f, hovered ? hoverFill : slotFill);
                Render2DHelper.drawRoundedOutlineFloat(graphics, sx, sy, 17.0f, 17.0f, 3.5f, hovered ? 0.95f : 0.65f,
                        hovered ? hoverBorder : slotBorder);
            }
        } finally {
            HudPanelRenderer.endWidget();
            if (bgPosePushed) {
                try {
                    graphics.pose().popMatrix();
                } catch (IllegalStateException ignored) {
                }
            }
        }
    }

    private static void drawCraftingArrow(GuiGraphicsExtractor graphics, float x, float cy, int accent, boolean dark) {
        TextureAssets.ensureInitialized();
        int col = ColorUtils.withAlpha(accent, dark ? 225 : 210);
        Render2DHelper.drawTextureFloat(graphics, TextureAssets.UI_ARROW_RIGHT_ICON, x, cy - 7.0f, 14.0f, 14.0f, col);
    }

    public void renderCustomLabels(AbstractContainerScreen<?> screen, GuiGraphicsExtractor graphics,
                                   Component title, int titleX, int titleY,
                                   Component invTitle, int invX, int invY,
                                   boolean drawInvTitle) {
        if (screen == null || graphics == null || !isCustomUiActiveFor(screen)) return;
        int textCol = HudPanelRenderer.hudTextColor(0.96f);
        int mutedCol = HudPanelRenderer.hudMutedColor(0.88f);
        if (title != null) {
            HudPanelRenderer.drawHudText(graphics, OpticumeFonts.KEY_HUD_SEMIBOLD, title.getString(),
                    titleX, titleY - 0.5f, 8.0f, textCol);
        }
        if (drawInvTitle && invTitle != null) {
            HudPanelRenderer.drawHudText(graphics, OpticumeFonts.KEY_HUD_MEDIUM, invTitle.getString(),
                    invX, invY - 0.5f, 7.6f, mutedCol);
        }
    }

    public void onScreenRenderPost(AbstractContainerScreen<?> screen, GuiGraphicsExtractor graphics,
                                   Slot hoveredSlot, int leftPos, int topPos) {
        try {
            if (!isEnabled() || graphics == null || screen == null || mc.player == null) return;

            int accent = ThemeManager.getInstance().getAccentColor(0);
            if (slotHighlight.isEnabled() && hoveredSlot != null && !isCustomUiActiveFor(screen)) {
                float sx = leftPos + hoveredSlot.x;
                float sy = topPos + hoveredSlot.y;
                Render2DHelper.drawRoundedOutlineFloat(graphics, sx - 0.5f, sy - 0.5f, 17.0f, 17.0f, 3.5f, 1.0f, ColorUtils.withAlpha(accent, 230));
            }

            if (!durabilityPercent.isEnabled() && !armorUpgradeHint.isEnabled()) {
                return;
            }

            Inventory inv = mc.player.getInventory();
            for (Slot slot : screen.getMenu().slots) {
                if (!slot.isActive() || !slot.hasItem()) continue;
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
        } finally {
            safePopIfSameFrame(graphics);
            lastAdvanceGraphics = null;
        }
    }

    private double getArmorScore(ItemStack stack, EquipmentSlot slot) {
        if (stack == null || stack.isEmpty()) return 0.0;
        armorScoreAcc.reset();
        stack.forEachModifier(slot, armorScoreAcc);
        return armorScoreAcc.score;
    }
}
