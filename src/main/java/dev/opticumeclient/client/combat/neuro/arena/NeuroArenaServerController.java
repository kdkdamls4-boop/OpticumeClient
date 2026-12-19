package dev.opticumeclient.client.combat.neuro.arena;

import dev.opticumeclient.client.combat.neuro.NeuroDatasetRecorder;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.decoration.Mannequin;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.Vec3;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * IntegratedServer-only controller for the 25x25 Neuro Arena and vanilla {@link Mannequin} sparring bot.
 * Never modifies non-arena player worlds (enforced by world folder + {@code opticume_neuro_arena.marker}).
 * Immediately despawns the bot if the integrated server is published to LAN.
 */
public final class NeuroArenaServerController {
    public static final String BOT_TAG = "opticume_neuro_bot";
    private static final int ARENA_HALF_EXTENT = 12;
    private static final int FLOOR_Y = 64;

    private static final AtomicBoolean EVENTS_REGISTERED = new AtomicBoolean(false);

    private static boolean arenaBuilt = false;
    private static int tickCounter = 0;
    private static int strafeSign = 1;
    private static int nextStrafeSwitchTick = 20;
    private static int nextAttackTick = 20;
    private static int nextJumpTick = 30;
    private static NeuroArenaConfig.BotMode lastNamedMode = null;

    private NeuroArenaServerController() {
    }

    public static void registerEvents() {
        if (!EVENTS_REGISTERED.compareAndSet(false, true)) {
            return;
        }
        ServerLifecycleEvents.SERVER_STARTED.register(NeuroArenaServerController::onServerStarted);
        ServerLifecycleEvents.SERVER_STOPPING.register(NeuroArenaServerController::onServerStopping);
        ServerTickEvents.END_SERVER_TICK.register(NeuroArenaServerController::onServerTick);
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> onClientDisconnect());
    }

    private static void resetBotTimers() {
        tickCounter = 0;
        strafeSign = 1;
        nextStrafeSwitchTick = 20;
        nextAttackTick = 20;
        nextJumpTick = 30;
    }

    private static void onServerStarted(MinecraftServer server) {
        arenaBuilt = false;
        resetBotTimers();
        lastNamedMode = null;
        if (!NeuroArenaGuard.isPrivateIntegratedServer(server)) {
            NeuroArenaConfig.setArenaServerActive(false);
            return;
        }
        if (!verifyOrMarkArenaWorld(server)) {
            NeuroArenaConfig.setArenaServerActive(false);
            return;
        }
        NeuroArenaConfig.setArenaServerActive(true);
        applyArenaGameRules(server);
        if (NeuroArenaConfig.consumePendingStartBot() || !NeuroArenaConfig.isBotEnabled()) {
            NeuroArenaConfig.setBotEnabled(true);
        }
    }

    private static void onServerStopping(MinecraftServer server) {
        if (NeuroArenaConfig.isArenaServerActive()) {
            ServerLevel overworld = server != null ? server.overworld() : null;
            if (overworld != null) {
                despawnTaggedBots(overworld);
            }
        }
        cleanupClientAndSessionState();
    }

    private static void onClientDisconnect() {
        cleanupClientAndSessionState();
    }

    private static void cleanupClientAndSessionState() {
        stopArenaOwnedRecording();
        NeuroArenaConfig.setArenaServerActive(false);
        NeuroArenaConfig.clearActiveBot();
        arenaBuilt = false;
        resetBotTimers();
        lastNamedMode = null;
    }

    private static void onServerTick(MinecraftServer server) {
        if (!NeuroArenaConfig.isArenaServerActive()) {
            return;
        }
        if (!NeuroArenaGuard.isPrivateIntegratedServer(server) || !isDedicatedArenaWorld(server)) {
            ServerLevel overworld = server != null ? server.overworld() : null;
            if (overworld != null) {
                despawnTaggedBots(overworld);
            }
            cleanupClientAndSessionState();
            return;
        }

        ServerLevel overworld = server.overworld();
        if (overworld == null) {
            return;
        }
        List<ServerPlayer> players = overworld.players();
        if (players.isEmpty()) {
            return;
        }
        ServerPlayer player = players.get(0);

        if (NeuroArenaConfig.consumePendingResetArena()) {
            arenaBuilt = false;
            resetBotTimers();
            despawnTaggedBots(overworld);
            NeuroArenaConfig.setBotEnabled(true);
        }
        if (NeuroArenaConfig.consumePendingStartBot()) {
            NeuroArenaConfig.setBotEnabled(true);
        }
        if (NeuroArenaConfig.consumePendingStopBot()) {
            NeuroArenaConfig.setBotEnabled(false);
        }

        if (!arenaBuilt) {
            applyArenaGameRules(server);
            buildArenaPlatform(overworld);
            teleportPlayerToSpawn(overworld, player);
            equipTrainingKit(player);
            arenaBuilt = true;
        }

        if (!NeuroArenaConfig.isBotEnabled()) {
            despawnTaggedBots(overworld);
            NeuroArenaConfig.clearActiveBot();
            stopArenaOwnedRecording();
            return;
        }

        Mannequin bot = findOrSpawnBot(overworld);
        if (bot == null) {
            return;
        }

        if (NeuroArenaConfig.isAutoRecord() && !NeuroDatasetRecorder.getInstance().isRecording()) {
            startArenaOwnedRecording();
        } else if (!NeuroArenaConfig.isAutoRecord() && NeuroArenaConfig.isArenaOwnedRecording()) {
            stopArenaOwnedRecording();
        }

        tickBotBehavior(overworld, player, bot);
    }

    private static boolean verifyOrMarkArenaWorld(MinecraftServer server) {
        try {
            Path root = server.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize();
            Path folder = root.getFileName();
            if (folder == null || !NeuroArenaLauncher.ARENA_WORLD_ID.equals(folder.toString())) {
                return false;
            }
            Path marker = root.resolve(NeuroArenaLauncher.ARENA_MARKER_FILE);
            if (Files.isRegularFile(marker)) {
                NeuroArenaConfig.consumePendingArenaCreation();
                return true;
            }
            if (NeuroArenaConfig.consumePendingArenaCreation()) {
                Files.writeString(marker, "opticume_neuro_arena_v1\n", StandardCharsets.UTF_8);
                return true;
            }
            return false;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static boolean isDedicatedArenaWorld(MinecraftServer server) {
        try {
            Path root = server.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize();
            Path folder = root.getFileName();
            return folder != null
                    && NeuroArenaLauncher.ARENA_WORLD_ID.equals(folder.toString())
                    && Files.isRegularFile(root.resolve(NeuroArenaLauncher.ARENA_MARKER_FILE));
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static void applyArenaGameRules(MinecraftServer server) {
        try {
            GameRules rules = server.overworld().getGameRules();
            rules.set(GameRules.SPAWN_MOBS, false, server);
            rules.set(GameRules.SPAWN_MONSTERS, false, server);
            rules.set(GameRules.ADVANCE_TIME, false, server);
            rules.set(GameRules.ADVANCE_WEATHER, false, server);
            rules.set(GameRules.KEEP_INVENTORY, true, server);
            rules.set(GameRules.IMMEDIATE_RESPAWN, true, server);
            rules.set(GameRules.MOB_DROPS, false, server);
            rules.set(GameRules.SHOW_ADVANCEMENT_MESSAGES, false, server);
        } catch (Throwable ignored) {
        }
    }

    private static void buildArenaPlatform(ServerLevel level) {
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int dx = -ARENA_HALF_EXTENT; dx <= ARENA_HALF_EXTENT; dx++) {
            for (int dz = -ARENA_HALF_EXTENT; dz <= ARENA_HALF_EXTENT; dz++) {
                boolean border = Math.abs(dx) == ARENA_HALF_EXTENT || Math.abs(dz) == ARENA_HALF_EXTENT;
                boolean lantern = (dx == 0 && dz == 0) || (Math.abs(dx) == 8 && Math.abs(dz) == 8);
                Block floorBlock = lantern
                        ? Blocks.SEA_LANTERN
                        : (((dx + dz) & 1) == 0 ? Blocks.SMOOTH_QUARTZ : Blocks.STONE_BRICKS);
                pos.set(dx, FLOOR_Y, dz);
                level.setBlock(pos, floorBlock.defaultBlockState(), 2);

                for (int y = FLOOR_Y + 1; y <= FLOOR_Y + 5; y++) {
                    pos.set(dx, y, dz);
                    if (border) {
                        Block wall = y <= FLOOR_Y + 2 ? Blocks.TINTED_GLASS : Blocks.BARRIER;
                        level.setBlock(pos, wall.defaultBlockState(), 2);
                    } else {
                        level.setBlock(pos, Blocks.AIR.defaultBlockState(), 2);
                    }
                }
            }
        }
    }

    private static void teleportPlayerToSpawn(ServerLevel level, ServerPlayer player) {
        player.teleportTo(level, 0.5, FLOOR_Y + 1.0, -5.5, Set.of(), 0.0f, 0.0f, true);
        player.setHealth(player.getMaxHealth());
        player.getFoodData().setFoodLevel(20);
        player.getFoodData().setSaturation(5.0f);
    }

    private static void equipTrainingKit(ServerPlayer player) {
        if (player.getInventory().isEmpty()) {
            player.getInventory().add(new ItemStack(Items.DIAMOND_SWORD));
            player.getInventory().add(new ItemStack(Items.COOKED_BEEF, 32));
            player.getInventory().add(new ItemStack(Items.GOLDEN_APPLE, 8));
            player.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET));
            player.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.IRON_CHESTPLATE));
            player.setItemSlot(EquipmentSlot.LEGS, new ItemStack(Items.IRON_LEGGINGS));
            player.setItemSlot(EquipmentSlot.FEET, new ItemStack(Items.IRON_BOOTS));
        }
    }

    private static void despawnTaggedBots(ServerLevel level) {
        List<Entity> toRemove = new ArrayList<>();
        for (Entity e : level.getAllEntities()) {
            if (e != null && e.entityTags().contains(BOT_TAG)) {
                toRemove.add(e);
            }
        }
        for (Entity e : toRemove) {
            e.remove(Entity.RemovalReason.DISCARDED);
        }
    }

    private static Mannequin findOrSpawnBot(ServerLevel level) {
        UUID currentUuid = NeuroArenaConfig.getActiveBotUuid();
        Mannequin found = null;
        List<Entity> duplicates = new ArrayList<>();
        for (Entity e : level.getAllEntities()) {
            if (e instanceof Mannequin m && m.entityTags().contains(BOT_TAG)) {
                if (m.isAlive() && (found == null || (currentUuid != null && currentUuid.equals(m.getUUID())))) {
                    if (found != null) duplicates.add(found);
                    found = m;
                } else {
                    duplicates.add(m);
                }
            }
        }
        for (Entity dup : duplicates) {
            dup.remove(Entity.RemovalReason.DISCARDED);
        }

        if (found != null) {
            NeuroArenaConfig.setActiveBot(found.getUUID(), found.getId());
            return found;
        }

        Mannequin bot = Mannequin.create(EntityTypes.MANNEQUIN, level);
        if (bot == null) {
            return null;
        }
        bot.snapTo(0.5, FLOOR_Y + 1.0, 5.5, 180.0f, 0.0f);
        bot.addTag(BOT_TAG);
        bot.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.DIAMOND_SWORD));
        bot.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET));
        bot.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.IRON_CHESTPLATE));
        bot.setItemSlot(EquipmentSlot.LEGS, new ItemStack(Items.IRON_LEGGINGS));
        bot.setItemSlot(EquipmentSlot.FEET, new ItemStack(Items.IRON_BOOTS));
        lastNamedMode = NeuroArenaConfig.getBotMode();
        bot.setCustomName(Component.literal("Neuro Bot [" + lastNamedMode.label() + "]"));
        bot.setCustomNameVisible(true);
        level.addFreshEntity(bot);
        NeuroArenaConfig.setActiveBot(bot.getUUID(), bot.getId());
        return bot;
    }

    private static void tickBotBehavior(ServerLevel level, ServerPlayer player, Mannequin bot) {
        tickCounter++;
        NeuroArenaConfig.BotMode mode = NeuroArenaConfig.getBotMode();
        if (mode != lastNamedMode) {
            lastNamedMode = mode;
            bot.setCustomName(Component.literal("Neuro Bot [" + mode.label() + "]"));
        }

        if (NeuroArenaConfig.isPracticeNoDeath()) {
            if (bot.getHealth() < 6.0f) {
                bot.setHealth(bot.getMaxHealth());
            }
            if (player.getHealth() < 6.0f) {
                player.setHealth(player.getMaxHealth());
                player.getFoodData().setFoodLevel(20);
            }
        }

        if (Math.abs(bot.getX() - 0.5) > 10.8 || Math.abs(bot.getZ() - 0.5) > 10.8 || bot.getY() < FLOOR_Y - 1.0) {
            bot.snapTo(0.5, FLOOR_Y + 1.0, 5.5, 180.0f, 0.0f);
            bot.setDeltaMovement(Vec3.ZERO);
        }
        if (Math.abs(player.getX() - 0.5) > 11.2 || Math.abs(player.getZ() - 0.5) > 11.2 || player.getY() < FLOOR_Y - 1.0) {
            teleportPlayerToSpawn(level, player);
        }

        Vec3 toPlayer = player.position().subtract(bot.position());
        double horizDist = Math.hypot(toPlayer.x, toPlayer.z);
        double dirX = horizDist > 1.0e-4 ? toPlayer.x / horizDist : 0.0;
        double dirZ = horizDist > 1.0e-4 ? toPlayer.z / horizDist : 1.0;

        float targetYaw = (float) (Math.toDegrees(Math.atan2(toPlayer.z, toPlayer.x)) - 90.0);
        float targetPitch = (float) -Math.toDegrees(Math.atan2(player.getEyeY() - bot.getEyeY(), Math.max(0.1, horizDist)));
        bot.setYRot(targetYaw);
        bot.setYHeadRot(targetYaw);
        bot.setXRot(Mth.clamp(targetPitch, -65.0f, 65.0f));

        // Preserve vanilla knockback velocity during peak hurtTime
        if (bot.hurtTime > 5) {
            return;
        }

        if (tickCounter >= nextStrafeSwitchTick) {
            strafeSign = -strafeSign;
            nextStrafeSwitchTick = tickCounter + switch (mode) {
                case STRAFE -> 28;
                case PVP_NORMAL -> 16 + (tickCounter % 13);
                case COMBO -> 8 + (tickCounter % 9);
                case VERTICAL -> 14 + (tickCounter % 11);
            };
        }

        double idealDist = switch (mode) {
            case STRAFE -> 3.0;
            case PVP_NORMAL -> 2.85;
            case COMBO -> 2.55;
            case VERTICAL -> 2.90;
        };
        double moveSpeed = switch (mode) {
            case STRAFE -> 0.22;
            case PVP_NORMAL -> 0.26;
            case COMBO -> 0.30;
            case VERTICAL -> 0.25;
        };

        double forwardDrive = 0.0;
        if (horizDist > idealDist + 0.35) {
            forwardDrive = 1.0;
        } else if (horizDist < idealDist - 0.35) {
            forwardDrive = -0.85;
        } else if (mode == NeuroArenaConfig.BotMode.PVP_NORMAL && (tickCounter % 18) < 6) {
            // Subtle W-tap spacing
            forwardDrive = -0.45;
        }

        double perpX = -dirZ * strafeSign;
        double perpZ = dirX * strafeSign;
        double wishX = dirX * forwardDrive + perpX * 0.95;
        double wishZ = dirZ * forwardDrive + perpZ * 0.95;
        double wishLen = Math.hypot(wishX, wishZ);
        if (wishLen > 1.0e-4) {
            wishX = (wishX / wishLen) * moveSpeed;
            wishZ = (wishZ / wishLen) * moveSpeed;
        }

        Vec3 curVel = bot.getDeltaMovement();
        double vy = curVel.y;
        if (bot.onGround() && tickCounter >= nextJumpTick) {
            vy = mode == NeuroArenaConfig.BotMode.VERTICAL ? 0.44 : 0.40;
            nextJumpTick = tickCounter + switch (mode) {
                case STRAFE -> 55;
                case PVP_NORMAL -> 26 + (tickCounter % 15);
                case COMBO -> 18 + (tickCounter % 11);
                case VERTICAL -> 12 + (tickCounter % 7);
            };
        }

        double blend = bot.hurtTime > 0 ? 0.25 : 0.68;
        double nx = Mth.lerp(blend, curVel.x, wishX);
        double nz = Mth.lerp(blend, curVel.z, wishZ);
        bot.setDeltaMovement(nx, vy, nz);
        bot.syncVelocity = true;

        if (mode != NeuroArenaConfig.BotMode.STRAFE && tickCounter >= nextAttackTick && horizDist <= 3.25) {
            bot.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
            float dmg = mode == NeuroArenaConfig.BotMode.COMBO ? 2.5f : 3.0f;
            player.hurtServer(level, level.damageSources().mobAttack(bot), dmg);
            nextAttackTick = tickCounter + (mode == NeuroArenaConfig.BotMode.COMBO ? 11 : 16);
        }
    }

    private static void startArenaOwnedRecording() {
        NeuroDatasetRecorder rec = NeuroDatasetRecorder.getInstance();
        String name = "arena_" + new SimpleDateFormat("HHmmss").format(new Date()) + ".csv";
        if (!rec.createDataset(name)) {
            rec.selectDataset(rec.getActiveDatasetName());
        }
        rec.startRecording();
        NeuroArenaConfig.setArenaOwnedRecording(true);
    }

    private static void stopArenaOwnedRecording() {
        if (NeuroArenaConfig.isArenaOwnedRecording()) {
            NeuroDatasetRecorder.getInstance().stopRecording();
            NeuroArenaConfig.setArenaOwnedRecording(false);
        }
    }
}
