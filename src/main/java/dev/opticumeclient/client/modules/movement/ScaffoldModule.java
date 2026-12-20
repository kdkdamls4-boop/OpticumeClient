package dev.opticumeclient.client.modules.movement;

import dev.opticumeclient.client.combat.RotationManager;
import dev.opticumeclient.client.modules.Category;
import dev.opticumeclient.client.modules.Module;
import dev.opticumeclient.client.modules.visuals.targetesp.TargetEspFrame;
import dev.opticumeclient.client.render.ColorUtils;
import dev.opticumeclient.client.render.Render2DHelper;
import dev.opticumeclient.client.render.Render3DHelper;
import dev.opticumeclient.client.render.ThemeManager;
import dev.opticumeclient.client.setting.BooleanSetting;
import dev.opticumeclient.client.setting.ModeSetting;
import dev.opticumeclient.client.setting.NumberSetting;
import dev.opticumeclient.client.util.InventoryUtil;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import java.util.Set;

/**
 * Automatic bridge/scaffold placement with silent rotations, Tower modes,
 * SafeWalk/Eagle edge assist, and centered HUD block counter.
 */
public class ScaffoldModule extends Module {
    private static ScaffoldModule INSTANCE;

    private static final Set<Block> BLACKLIST = Set.of(
            Blocks.AIR, Blocks.WATER, Blocks.LAVA, Blocks.CHEST, Blocks.TRAPPED_CHEST,
            Blocks.ENDER_CHEST, Blocks.CRAFTING_TABLE, Blocks.FURNACE, Blocks.BLAST_FURNACE,
            Blocks.ANVIL, Blocks.ENCHANTING_TABLE, Blocks.TNT, Blocks.SAND, Blocks.RED_SAND,
            Blocks.GRAVEL, Blocks.COBWEB, Blocks.CAMPFIRE, Blocks.SOUL_CAMPFIRE
    );

    private record PlaceTarget(BlockPos neighbor, Direction face, Vec3 hitVec, BlockPos placePos) {}

    private final ModeSetting rotation = new ModeSetting("Rotation", "Режим ротации при постройке", "Diagonal", "Diagonal", "Down", "Snap", "Grim");
    private final ModeSetting moveFix = new ModeSetting("MoveFix", "Режим MoveFix при строительстве", "Free", "Free", "Focus", "Off");
    private final ModeSetting switchMode = new ModeSetting("Switch", "Режим выбора слота с блоками", "Silent", "Silent", "Hold");
    private final ModeSetting tower = new ModeSetting("Tower", "Быстрая башня вверх", "Off", "Off", "Vanilla", "Motion");
    private final BooleanSetting safeWalk = new BooleanSetting("SafeWalk", "Не давать упасть с края блока", true);
    private final BooleanSetting eagle = new BooleanSetting("Eagle", "Автоприсед на самом краю блока", false);
    private final NumberSetting placeDelay = new NumberSetting("Delay", "Задержка между установкой блоков (тики)", 0.0, 0.0, 5.0, 1.0);
    private final BooleanSetting swing = new BooleanSetting("Swing", "Анимация взмаха рукой", true);
    private final BooleanSetting showBlockCount = new BooleanSetting("BlockCount", "Показывать счётчик блоков под прицелом", true);
    private final BooleanSetting renderBlock = new BooleanSetting("RenderBlock", "Подсвечивать последний поставленный блок", true);

    private PlaceTarget pendingTarget = null;
    private int pendingSlot = -1;
    private float[] pendingRot = null;
    private int delayTicks = 0;
    private BlockPos lastPlacedPos = null;
    private long lastPlacedAtMs = 0L;

    public ScaffoldModule() {
        super("Scaffold", "Автоматическая установка блоков под ноги с ротациями и Tower", Category.MOVEMENT);
        INSTANCE = this;
        addSetting(rotation);
        addSetting(moveFix);
        addSetting(switchMode);
        addSetting(tower);
        addSetting(safeWalk);
        addSetting(eagle);
        addSetting(placeDelay);
        addSetting(swing);
        addSetting(showBlockCount);
        addSetting(renderBlock);
    }

    public static ScaffoldModule getInstance() {
        return INSTANCE;
    }

    @Override
    public String getDisplaySuffix() {
        return rotation.getMode();
    }

    @Override
    public void onDisable() {
        pendingTarget = null;
        pendingSlot = -1;
        pendingRot = null;
        delayTicks = 0;
    }

    public boolean shouldForceEdgeSneak() {
        if (!isEnabled() || (!safeWalk.isEnabled() && !eagle.isEnabled()) || mc.player == null || mc.level == null) {
            return false;
        }
        if (!mc.player.onGround()) return false;
        BlockPos below = BlockPos.containing(mc.player.getX(), mc.player.getY() - 0.5, mc.player.getZ());
        return isAirLike(below);
    }

    @Override
    public void onPreTick() {
        pendingTarget = null;
        pendingSlot = -1;
        pendingRot = null;

        if (mc.player == null || mc.level == null || mc.gameMode == null) return;
        if (delayTicks > 0) {
            delayTicks--;
        }

        int slot = findBlockSlot();
        if (slot == -1) return;

        BlockPos below = computeTargetBlockPos();
        if (!isAirLike(below)) {
            if (!rotation.is("Snap") && !mc.player.onGround()) {
                RotationManager.getInstance().request("Scaffold", mc.player.getYRot() + 180.0f, 80.5f, 85,
                        RotationManager.MoveFixMode.fromString(moveFix.getMode()), 140.0f, 95.0f, true);
            }
            return;
        }

        PlaceTarget target = findPlaceTarget(below);
        if (target == null) return;

        pendingTarget = target;
        pendingSlot = slot;

        float[] rot = computeRotation(target);
        pendingRot = rot;
        RotationManager rm = RotationManager.getInstance();
        rm.setActiveStyleLabel("Scaffold:" + rotation.getMode());
        float speed = rotation.is("Snap") ? 180.0f : (rotation.is("Grim") ? 110.0f : 145.0f);
        rm.request("Scaffold", rot[0], rot[1], 90,
                RotationManager.MoveFixMode.fromString(moveFix.getMode()), speed, speed, true);
    }

    @Override
    public void onTick() {
        if (mc.player == null || mc.level == null || mc.gameMode == null) return;

        handleTower();

        if (pendingTarget == null || pendingSlot == -1 || delayTicks > 0) {
            return;
        }
        if (rotation.is("Grim") && pendingRot != null) {
            RotationManager rm = RotationManager.getInstance();
            if (Math.abs(Mth.wrapDegrees(pendingRot[0] - rm.getServerYaw())) > 22.0f
                    || Math.abs(pendingRot[1] - rm.getServerPitch()) > 18.0f) {
                return;
            }
        }

        int prevSlot = mc.player.getInventory().getSelectedSlot();
        if (prevSlot != pendingSlot) {
            if (switchMode.is("Hold")) {
                mc.player.getInventory().setSelectedSlot(pendingSlot);
            }
            InventoryUtil.setCarriedSlot(mc, pendingSlot);
        }

        BlockHitResult hit = new BlockHitResult(pendingTarget.hitVec(), pendingTarget.face(), pendingTarget.neighbor(), false);
        InteractionResult res = mc.gameMode.useItemOn(mc.player, InteractionHand.MAIN_HAND, hit);
        if (res.consumesAction()) {
            lastPlacedPos = pendingTarget.placePos();
            lastPlacedAtMs = System.currentTimeMillis();
            delayTicks = placeDelay.getIntValue();
            if (swing.isEnabled()) {
                mc.player.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, false);
            }
        }

        if (switchMode.is("Silent") && prevSlot != pendingSlot) {
            InventoryUtil.setCarriedSlot(mc, prevSlot);
        }
        pendingTarget = null;
        pendingSlot = -1;
        pendingRot = null;
    }

    private void handleTower() {
        if (tower.is("Off") || mc.options == null || !mc.options.keyJump.isDown()) return;
        if (mc.player.input != null && (Math.abs(mc.player.input.getMoveVector().x) > 0.1f || Math.abs(mc.player.input.getMoveVector().y) > 0.1f)) {
            return;
        }
        if (findBlockSlot() == -1) return;

        Vec3 vel = mc.player.getDeltaMovement();
        if (tower.is("Vanilla")) {
            if (mc.player.onGround()) {
                mc.player.setDeltaMovement(vel.x, 0.42, vel.z);
            }
        } else if (tower.is("Motion")) {
            if (mc.player.onGround() || vel.y < 0.08) {
                mc.player.setDeltaMovement(vel.x * 0.65, 0.419, vel.z * 0.65);
            }
        }
    }

    public void renderWorld(TargetEspFrame frame) {
        if (!isEnabled() || !renderBlock.isEnabled() || lastPlacedPos == null) return;
        long age = System.currentTimeMillis() - lastPlacedAtMs;
        if (age > 450L) return;
        float fade = 1.0f - age / 450.0f;
        int col = ColorUtils.withAlphaFactor(ThemeManager.getInstance().getAccentColor(0), fade);
        Render3DHelper.drawBoxColor(new AABB(lastPlacedPos), col, 1.8f, true);
    }

    @Override
    public void onRender2D(GuiGraphicsExtractor context, float tickDelta) {
        if (!isEnabled() || !showBlockCount.isEnabled() || mc.player == null || mc.getWindow() == null) return;
        int total = countTotalBlocks();
        String label = total + " blocks";
        float sw = mc.getWindow().getGuiScaledWidth();
        float sh = mc.getWindow().getGuiScaledHeight();
        float tw = Render2DHelper.getTextWidth(label, 0.80f);
        float pw = tw + 16.0f;
        float ph = 15.0f;
        float px = (sw - pw) * 0.5f;
        float py = sh * 0.5f + 16.0f;
        int accent = total <= 16 ? 0xFFFF5252 : ThemeManager.getInstance().getAccentColor(0);

        Render2DHelper.drawRoundedRect(context, px, py, pw, ph, 5.0f, 0xB811131A);
        Render2DHelper.drawRoundedOutlineFloat(context, px, py, pw, ph, 5.0f, 1.0f, ColorUtils.withAlpha(accent, 180));
        Render2DHelper.drawScaledText(context, label, px + 8.0f, py + 4.0f,
                total <= 16 ? 0xFFFF8A80 : 0xFFFFFFFF, 0.80f, false);
    }

    private float[] computeRotation(PlaceTarget target) {
        if (rotation.is("Down")) {
            return new float[]{mc.player.getYRot(), 89.0f};
        }
        if (rotation.is("Diagonal")) {
            float[] exact = RotationManager.getRotationsTo(mc.player.getEyePosition(), target.hitVec());
            float diagYaw = Mth.wrapDegrees(mc.player.getYRot() + 135.0f);
            float blendedYaw = Math.abs(Mth.wrapDegrees(exact[0] - diagYaw)) < 55.0f ? exact[0] : diagYaw;
            return new float[]{blendedYaw, Mth.clamp(exact[1], 68.0f, 89.0f)};
        }
        return RotationManager.getRotationsTo(mc.player.getEyePosition(), target.hitVec());
    }

    private BlockPos computeTargetBlockPos() {
        double x = mc.player.getX();
        double y = mc.player.getY() - 0.9;
        double z = mc.player.getZ();
        return BlockPos.containing(x, y, z);
    }

    private PlaceTarget findPlaceTarget(BlockPos pos) {
        for (Direction face : Direction.values()) {
            BlockPos neighbor = pos.relative(face.getOpposite());
            if (!isAirLike(neighbor)) {
                Vec3 hit = Vec3.atCenterOf(neighbor).add(
                        face.getStepX() * 0.5,
                        face.getStepY() * 0.5,
                        face.getStepZ() * 0.5
                );
                return new PlaceTarget(neighbor, face, hit, pos);
            }
        }
        // Check 1 block outward offsets so player can bridge smoothly
        Direction[] horiz = {Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST};
        for (Direction offset : horiz) {
            BlockPos anchor = pos.relative(offset);
            for (Direction face : Direction.values()) {
                BlockPos neighbor = anchor.relative(face.getOpposite());
                if (!isAirLike(neighbor)) {
                    Vec3 hit = Vec3.atCenterOf(neighbor).add(
                            face.getStepX() * 0.5,
                            face.getStepY() * 0.5,
                            face.getStepZ() * 0.5
                    );
                    return new PlaceTarget(neighbor, face, hit, anchor);
                }
            }
        }
        return null;
    }

    private boolean isAirLike(BlockPos pos) {
        if (mc.level == null) return true;
        BlockState state = mc.level.getBlockState(pos);
        return state.canBeReplaced() || state.getCollisionShape(mc.level, pos).isEmpty();
    }

    private int findBlockSlot() {
        if (mc.player == null) return -1;
        int cur = mc.player.getInventory().getSelectedSlot();
        if (isValidBlockStack(mc.player.getInventory().getItem(cur))) {
            return cur;
        }
        int best = -1;
        int bestCount = 0;
        for (int i = 0; i < 9; i++) {
            ItemStack st = mc.player.getInventory().getItem(i);
            if (isValidBlockStack(st) && st.getCount() > bestCount) {
                bestCount = st.getCount();
                best = i;
            }
        }
        return best;
    }

    private int countTotalBlocks() {
        if (mc.player == null) return 0;
        int sum = 0;
        for (int i = 0; i < 36; i++) {
            ItemStack st = mc.player.getInventory().getItem(i);
            if (isValidBlockStack(st)) {
                sum += st.getCount();
            }
        }
        return sum;
    }

    private static boolean isValidBlockStack(ItemStack stack) {
        if (stack == null || stack.isEmpty() || !(stack.getItem() instanceof BlockItem blockItem)) {
            return false;
        }
        return !BLACKLIST.contains(blockItem.getBlock());
    }
}
