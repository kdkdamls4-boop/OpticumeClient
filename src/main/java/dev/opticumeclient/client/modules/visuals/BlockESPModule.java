package dev.opticumeclient.client.modules.visuals;

import com.mojang.blaze3d.vertex.BufferBuilder;
import dev.opticumeclient.client.command.CommandDataStore;
import dev.opticumeclient.client.modules.Category;
import dev.opticumeclient.client.modules.Module;
import dev.opticumeclient.client.modules.visuals.targetesp.TargetEspFrame;
import dev.opticumeclient.client.render.ColorUtils;
import dev.opticumeclient.client.render.ThemeManager;
import dev.opticumeclient.client.render.WorldPrimitiveRenderer;
import dev.opticumeclient.client.setting.BooleanSetting;
import dev.opticumeclient.client.setting.ModeSetting;
import dev.opticumeclient.client.setting.NumberSetting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ShulkerBoxBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

/**
 * Chunk-budgeted BlockESP highlighting chests, spawners, shulkers, ancient debris,
 * diamond ore and custom block IDs added via {@code .blockesp add <id>}.
 */
public class BlockESPModule extends Module {
    private static BlockESPModule instance;

    private final ModeSetting mode = new ModeSetting("Mode", "Стиль обводки блоков", "Both", "Both", "Outline", "Fill");
    private final NumberSetting range = new NumberSetting("Range", "Радиус поиска блоков", 40.0, 16.0, 80.0, 4.0);
    private final NumberSetting maxBoxes = new NumberSetting("Max Blocks", "Лимит отображаемых блоков", 256.0, 32.0, 600.0, 32.0);
    private final BooleanSetting chests = new BooleanSetting("Chests", "Сундуки и бочки", true);
    private final BooleanSetting enderChests = new BooleanSetting("Ender Chests", "Эндер-сундуки", true);
    private final BooleanSetting shulkers = new BooleanSetting("Shulkers", "Шалкеры", true);
    private final BooleanSetting spawners = new BooleanSetting("Spawners", "Спавнеры", true);
    private final BooleanSetting debris = new BooleanSetting("Ancient Debris", "Древние обломки", true);
    private final BooleanSetting diamondOre = new BooleanSetting("Diamond Ore", "Алмазная руда", false);
    private final BooleanSetting customIds = new BooleanSetting("Custom (.blockesp)", "Блоки из команды .blockesp", true);

    private final Map<BlockPos, Integer> foundBlocks = new LinkedHashMap<>();
    private final Set<Block> cachedCustomBlocks = Collections.newSetFromMap(new IdentityHashMap<>());
    private final Predicate<BlockState> sectionPredicate = this::matchesAnyEnabledBlock;
    private final BlockPos.MutableBlockPos scanCursor = new BlockPos.MutableBlockPos();

    private long cachedCustomVersion = -1L;
    private int lastFilterMask = -1;
    private int lastRange = -1;
    private int scanChunkIdx = 0;
    private int scanSecOffset = 0;
    private int pruneCounter = 0;

    private boolean fChests;
    private boolean fEnderChests;
    private boolean fShulkers;
    private boolean fSpawners;
    private boolean fDebris;
    private boolean fDiamondOre;
    private boolean fCustomIds;
    private int cachedAccentColor = 0xFFFFFFFF;

    public BlockESPModule() {
        super("BlockESP", "Подсветка сундуков, спавнеров, шалкеров, руд и блоков из .blockesp", Category.VISUALS);
        instance = this;
        addSetting(mode);
        addSetting(range);
        addSetting(maxBoxes);
        addSetting(chests);
        addSetting(enderChests);
        addSetting(shulkers);
        addSetting(spawners);
        addSetting(debris);
        addSetting(diamondOre);
        addSetting(customIds);
    }

    public static BlockESPModule getInstance() {
        return instance;
    }

    @Override
    public void onDisable() {
        super.onDisable();
        foundBlocks.clear();
        resetScanCursor();
    }

    private void resetScanCursor() {
        scanChunkIdx = 0;
        scanSecOffset = 0;
    }

    private boolean syncCustomBlockCache() {
        long ver = CommandDataStore.getInstance().getBlockEspVersion();
        if (ver == cachedCustomVersion) {
            return false;
        }
        cachedCustomBlocks.clear();
        for (String idStr : CommandDataStore.getInstance().getBlockEspIds()) {
            Identifier id = Identifier.tryParse(idStr);
            if (id != null && BuiltInRegistries.BLOCK.containsKey(id)) {
                Block b = BuiltInRegistries.BLOCK.getValue(id);
                if (b != null && b != Blocks.AIR) {
                    cachedCustomBlocks.add(b);
                }
            }
        }
        cachedCustomVersion = ver;
        resetScanCursor();
        return true;
    }

    private boolean matchesAnyEnabledBlock(BlockState state) {
        return state != null && !state.isAir() && classifyBlock(state) != 0;
    }

    @Override
    public void onTick() {
        if (mc.player == null || mc.level == null) {
            foundBlocks.clear();
            resetScanCursor();
            return;
        }

        fChests = chests.isEnabled();
        fEnderChests = enderChests.isEnabled();
        fShulkers = shulkers.isEnabled();
        fSpawners = spawners.isEnabled();
        fDebris = debris.isEnabled();
        fDiamondOre = diamondOre.isEnabled();
        fCustomIds = customIds.isEnabled();
        cachedAccentColor = ThemeManager.getInstance().getAccentColor(0);

        boolean versionChanged = syncCustomBlockCache();
        int filterMask = (fChests ? 1 : 0)
                | (fEnderChests ? 2 : 0)
                | (fShulkers ? 4 : 0)
                | (fSpawners ? 8 : 0)
                | (fDebris ? 16 : 0)
                | (fDiamondOre ? 32 : 0)
                | (fCustomIds ? 64 : 0);

        int r = range.getIntValue();
        boolean settingsChanged = (filterMask != lastFilterMask) || (r != lastRange);
        if (settingsChanged) {
            lastFilterMask = filterMask;
            lastRange = r;
            resetScanCursor();
        }
        if (filterMask == 0) {
            foundBlocks.clear();
            return;
        }

        double maxDistSq = (r + 8.0) * (r + 8.0);
        BlockPos playerPos = mc.player.blockPosition();
        boolean fullValidate = versionChanged || settingsChanged || ((pruneCounter++ & 1) == 0);

        // Prune out-of-range or broken blocks
        Iterator<Map.Entry<BlockPos, Integer>> it = foundBlocks.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<BlockPos, Integer> e = it.next();
            BlockPos bp = e.getKey();
            if (bp.distSqr(playerPos) > maxDistSq) {
                it.remove();
                continue;
            }
            if (fullValidate) {
                int color = classifyBlock(mc.level.getBlockState(bp));
                if (color == 0) {
                    it.remove();
                } else {
                    e.setValue(color);
                }
            }
        }

        int cap = maxBoxes.getIntValue();
        if (foundBlocks.size() >= cap) {
            return;
        }

        // Budgeted LevelChunkSection scan (skips empty & non-matching palette sections)
        int minY = Math.max(mc.level.getMinY(), playerPos.getY() - 28);
        int maxY = Math.min(mc.level.getMaxY() - 1, playerPos.getY() + 28);
        if (maxY < minY) return;

        int minSecIdx = Math.max(0, mc.level.getSectionIndex(minY));
        int maxSecIdx = Math.min(mc.level.getSectionsCount() - 1, mc.level.getSectionIndex(maxY));
        if (maxSecIdx < minSecIdx) return;

        int px = playerPos.getX();
        int pz = playerPos.getZ();
        int pChunkX = px >> 4;
        int pChunkZ = pz >> 4;
        int chunkRadius = (r + 15) >> 4;
        int diameter = chunkRadius * 2 + 1;
        int totalChunks = diameter * diameter;
        int rSq = r * r;

        int remainingBlockBudget = 4096;
        int remainingSectionBudget = 24;
        int scannedChunksThisTick = 0;

        while (remainingBlockBudget > 0 && remainingSectionBudget > 0
                && scannedChunksThisTick < totalChunks && foundBlocks.size() < cap) {
            int idx = Math.floorMod(scanChunkIdx, totalChunks);
            int cx = pChunkX + (idx % diameter) - chunkRadius;
            int cz = pChunkZ + (idx / diameter) - chunkRadius;

            int minBlockX = cx << 4;
            int minBlockZ = cz << 4;
            int nearX = Math.max(minBlockX, Math.min(px, minBlockX + 15));
            int nearZ = Math.max(minBlockZ, Math.min(pz, minBlockZ + 15));
            int cdx = nearX - px;
            int cdz = nearZ - pz;
            if (cdx * cdx + cdz * cdz > rSq) {
                scanChunkIdx = (idx + 1) % totalChunks;
                scanSecOffset = 0;
                scannedChunksThisTick++;
                continue;
            }

            LevelChunk chunk = mc.level.getChunkSource().getChunk(cx, cz, ChunkStatus.FULL, false);
            if (chunk == null) {
                scanChunkIdx = (idx + 1) % totalChunks;
                scanSecOffset = 0;
                scannedChunksThisTick++;
                continue;
            }

            LevelChunkSection[] sections = chunk.getSections();
            int chunkMaxSec = Math.min(maxSecIdx, sections.length - 1);
            int curSec = minSecIdx + scanSecOffset;
            while (curSec <= chunkMaxSec && remainingBlockBudget > 0
                    && remainingSectionBudget > 0 && foundBlocks.size() < cap) {
                remainingSectionBudget--;
                LevelChunkSection sec = sections[curSec];
                if (sec != null && !sec.hasOnlyAir() && sec.maybeHas(sectionPredicate)) {
                    int secBaseY = chunk.getSectionYFromSectionIndex(curSec) << 4;
                    int lyStart = Math.max(0, minY - secBaseY);
                    int lyEnd = Math.min(15, maxY - secBaseY);
                    for (int ly = lyStart; ly <= lyEnd && foundBlocks.size() < cap; ly++) {
                        int wy = secBaseY + ly;
                        for (int lx = 0; lx < 16 && foundBlocks.size() < cap; lx++) {
                            int wx = minBlockX + lx;
                            int dx = wx - px;
                            int dxSq = dx * dx;
                            if (dxSq > rSq) continue;
                            for (int lz = 0; lz < 16; lz++) {
                                int wz = minBlockZ + lz;
                                int dz = wz - pz;
                                if (dxSq + dz * dz > rSq) continue;
                                BlockState state = sec.getBlockState(lx, ly, lz);
                                if (state.isAir()) continue;
                                int color = classifyBlock(state);
                                if (color != 0) {
                                    scanCursor.set(wx, wy, wz);
                                    if (!foundBlocks.containsKey(scanCursor)) {
                                        foundBlocks.put(scanCursor.immutable(), color);
                                        if (foundBlocks.size() >= cap) break;
                                    }
                                }
                            }
                        }
                    }
                    remainingBlockBudget -= (lyEnd - lyStart + 1) * 256;
                }
                curSec++;
                scanSecOffset++;
            }

            if (curSec > chunkMaxSec) {
                scanChunkIdx = (idx + 1) % totalChunks;
                scanSecOffset = 0;
                scannedChunksThisTick++;
            }
        }
    }

    private int classifyBlock(BlockState state) {
        Block block = state.getBlock();
        if (block == Blocks.AIR || block == Blocks.CAVE_AIR || block == Blocks.VOID_AIR) return 0;

        if (fChests && (block == Blocks.CHEST || block == Blocks.TRAPPED_CHEST || block == Blocks.BARREL)) {
            return 0xFFF59E0B;
        }
        if (fEnderChests && block == Blocks.ENDER_CHEST) {
            return 0xFFA855F7;
        }
        if (fShulkers && block instanceof ShulkerBoxBlock) {
            return 0xFFEC4899;
        }
        if (fSpawners && block == Blocks.SPAWNER) {
            return 0xFFEF4444;
        }
        if (fDebris && block == Blocks.ANCIENT_DEBRIS) {
            return 0xFFFF6D28;
        }
        if (fDiamondOre && (block == Blocks.DIAMOND_ORE || block == Blocks.DEEPSLATE_DIAMOND_ORE)) {
            return 0xFF22D3EE;
        }
        if (fCustomIds && !cachedCustomBlocks.isEmpty() && cachedCustomBlocks.contains(block)) {
            return cachedAccentColor;
        }
        return 0;
    }

    public void renderWorld(TargetEspFrame frame) {
        if (!isEnabled() || foundBlocks.isEmpty() || mc.level == null) return;

        boolean drawFill = mode.is("Fill") || mode.is("Both");
        boolean drawOutline = mode.is("Outline") || mode.is("Both");
        Vec3 cam = frame.cameraPos();
        Matrix4f pose = frame.poseStack().last().pose();

        if (drawFill) {
            BufferBuilder quadBuf = WorldPrimitiveRenderer.beginQuads();
            boolean anyFill = false;
            for (Map.Entry<BlockPos, Integer> entry : foundBlocks.entrySet()) {
                BlockPos bp = entry.getKey();
                int base = entry.getValue();
                float x1 = (float) (bp.getX() - cam.x);
                float y1 = (float) (bp.getY() - cam.y);
                float z1 = (float) (bp.getZ() - cam.z);
                emitBoxQuads(quadBuf, pose, x1, y1, z1, x1 + 1.0f, y1 + 1.0f, z1 + 1.0f, ColorUtils.withAlphaFactor(base, 0.22f));
                anyFill = true;
            }
            if (anyFill) {
                WorldPrimitiveRenderer.drawQuads(quadBuf, true, false);
            } else {
                WorldPrimitiveRenderer.discardQuietly(quadBuf);
            }
        }

        if (drawOutline) {
            BufferBuilder lineBuf = WorldPrimitiveRenderer.beginLines();
            boolean anyLine = false;
            for (Map.Entry<BlockPos, Integer> entry : foundBlocks.entrySet()) {
                BlockPos bp = entry.getKey();
                int base = entry.getValue();
                float x1 = (float) (bp.getX() - cam.x);
                float y1 = (float) (bp.getY() - cam.y);
                float z1 = (float) (bp.getZ() - cam.z);
                emitBoxLines(lineBuf, pose, x1, y1, z1, x1 + 1.0f, y1 + 1.0f, z1 + 1.0f, ColorUtils.withAlphaFactor(base, 0.90f));
                anyLine = true;
            }
            if (anyLine) {
                WorldPrimitiveRenderer.drawLines(lineBuf, false);
            } else {
                WorldPrimitiveRenderer.discardQuietly(lineBuf);
            }
        }
    }

    public static void emitBoxQuads(BufferBuilder buf, Matrix4f pose, float x1, float y1, float z1, float x2, float y2, float z2, int col) {
        // Bottom & Top
        buf.addVertex(pose, x1, y1, z1).setColor(col); buf.addVertex(pose, x2, y1, z1).setColor(col);
        buf.addVertex(pose, x2, y1, z2).setColor(col); buf.addVertex(pose, x1, y1, z2).setColor(col);
        buf.addVertex(pose, x1, y2, z1).setColor(col); buf.addVertex(pose, x1, y2, z2).setColor(col);
        buf.addVertex(pose, x2, y2, z2).setColor(col); buf.addVertex(pose, x2, y2, z1).setColor(col);
        // Sides
        buf.addVertex(pose, x1, y1, z1).setColor(col); buf.addVertex(pose, x1, y2, z1).setColor(col);
        buf.addVertex(pose, x2, y2, z1).setColor(col); buf.addVertex(pose, x2, y1, z1).setColor(col);
        buf.addVertex(pose, x1, y1, z2).setColor(col); buf.addVertex(pose, x2, y1, z2).setColor(col);
        buf.addVertex(pose, x2, y2, z2).setColor(col); buf.addVertex(pose, x1, y2, z2).setColor(col);
        buf.addVertex(pose, x1, y1, z1).setColor(col); buf.addVertex(pose, x1, y1, z2).setColor(col);
        buf.addVertex(pose, x1, y2, z2).setColor(col); buf.addVertex(pose, x1, y2, z1).setColor(col);
        buf.addVertex(pose, x2, y1, z1).setColor(col); buf.addVertex(pose, x2, y2, z1).setColor(col);
        buf.addVertex(pose, x2, y2, z2).setColor(col); buf.addVertex(pose, x2, y1, z2).setColor(col);
    }

    public static void emitBoxLines(BufferBuilder buf, Matrix4f pose, float x1, float y1, float z1, float x2, float y2, float z2, int col) {
        buf.addVertex(pose, x1, y1, z1).setColor(col); buf.addVertex(pose, x2, y1, z1).setColor(col);
        buf.addVertex(pose, x2, y1, z1).setColor(col); buf.addVertex(pose, x2, y1, z2).setColor(col);
        buf.addVertex(pose, x2, y1, z2).setColor(col); buf.addVertex(pose, x1, y1, z2).setColor(col);
        buf.addVertex(pose, x1, y1, z2).setColor(col); buf.addVertex(pose, x1, y1, z1).setColor(col);

        buf.addVertex(pose, x1, y2, z1).setColor(col); buf.addVertex(pose, x2, y2, z1).setColor(col);
        buf.addVertex(pose, x2, y2, z1).setColor(col); buf.addVertex(pose, x2, y2, z2).setColor(col);
        buf.addVertex(pose, x2, y2, z2).setColor(col); buf.addVertex(pose, x1, y2, z2).setColor(col);
        buf.addVertex(pose, x1, y2, z2).setColor(col); buf.addVertex(pose, x1, y2, z1).setColor(col);

        buf.addVertex(pose, x1, y1, z1).setColor(col); buf.addVertex(pose, x1, y2, z1).setColor(col);
        buf.addVertex(pose, x2, y1, z1).setColor(col); buf.addVertex(pose, x2, y2, z1).setColor(col);
        buf.addVertex(pose, x2, y1, z2).setColor(col); buf.addVertex(pose, x2, y2, z2).setColor(col);
        buf.addVertex(pose, x1, y1, z2).setColor(col); buf.addVertex(pose, x1, y2, z2).setColor(col);
    }
}
