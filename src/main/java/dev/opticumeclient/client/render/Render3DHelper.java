package dev.opticumeclient.client.render;

import net.minecraft.client.Minecraft; 
import net.minecraft.client.renderer.RenderPipelines; 
import net.minecraft.client.gui.GuiGraphicsExtractor; 
import net.minecraft.client.Camera; 
import com.mojang.blaze3d.vertex.PoseStack; 
import net.minecraft.world.entity.Entity; 
import net.minecraft.resources.Identifier; 
import net.minecraft.world.phys.AABB; 
import net.minecraft.util.Mth; 
import net.minecraft.world.phys.Vec3; 
import org.joml.Matrix3x2fStack;

import java.util.Arrays;
import java.util.Comparator;

/**
 * RenderPearl / Vulkan-safe 3D projection and 2D-batched rendering engine for OpticumeClient (Minecraft 26.3).
 * Supports smooth 240 FPS entity interpolation, textured 3D camera-facing billboards
 * (Ghosts fireflies, CaptureMark, HitBubbles, Star/Heart/Snowflake particles),
 * 3D ribbons, ChinaHat cones, JumpCircles, and Corner-Box ESP projections.
 */
public class Render3DHelper {

    private static final int MAX_LINES = 4096;
    private static final int MAX_SPRITES = 2048;

    private static final class LineSlot {
        float x1, y1, x2, y2, thickness;
        int color;
        boolean glow;
    }

    private static final class SpriteSlot {
        float screenX, screenY, pixelSize;
        Identifier texture;
        int color;
        float rotationDeg;
        boolean glowHalo;
    }

    private static final LineSlot[] LINE_POOL = new LineSlot[MAX_LINES];
    private static final SpriteSlot[] SPRITE_POOL = new SpriteSlot[MAX_SPRITES];
    private static int lineCount = 0;
    private static int spriteCount = 0;

    private static final Comparator<SpriteSlot> SPRITE_TEXTURE_COMPARATOR = (a, b) -> {
        if (a.texture == b.texture) return 0;
        if (a.texture == null) return -1;
        if (b.texture == null) return 1;
        int hDiff = Integer.compare(a.texture.hashCode(), b.texture.hashCode());
        return hDiff != 0 ? hDiff : a.texture.compareTo(b.texture);
    };

    private static final org.joml.Matrix4f CACHED_VIEW_PROJ = new org.joml.Matrix4f();
    private static final org.joml.Vector4f CLIP_COORD = new org.joml.Vector4f();
    private static final float[] SCRATCH_PROJ = new float[3];
    private static final float[] LINE_P1 = new float[3];
    private static final float[] LINE_P2 = new float[3];
    private static final float[] BOX_CORNERS_SX = new float[8];
    private static final float[] BOX_CORNERS_SY = new float[8];
    private static final boolean[] BOX_CORNERS_OK = new boolean[8];

    private static double cachedCamX, cachedCamY, cachedCamZ;
    private static int cachedSw, cachedSh;
    private static boolean matrixValid = false;

    public static void updateFrameCache() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.gameRenderer == null) {
            matrixValid = false;
            return;
        }
        Camera camera = mc.gameRenderer.mainCamera();
        if (camera == null) {
            matrixValid = false;
            return;
        }
        Vec3 camPos = camera.position();
        cachedCamX = camPos.x;
        cachedCamY = camPos.y;
        cachedCamZ = camPos.z;

        camera.getViewRotationProjectionMatrix(CACHED_VIEW_PROJ);

        if (mc.getWindow() != null) {
            cachedSw = mc.getWindow().getGuiScaledWidth();
            cachedSh = mc.getWindow().getGuiScaledHeight();
        } else {
            cachedSw = 1920;
            cachedSh = 1080;
        }

        matrixValid = true;
    }

    public static void setupRender3D() {
        updateFrameCache();
    }

    public static void endRender3D() {
        matrixValid = false;
    }

    /**
     * Smooth 60-240+ FPS interpolated entity world position.
     */
    public static Vec3 getLerpedPos(Entity entity, float tickDelta) {
        double x = Mth.lerp(tickDelta, entity.xOld, entity.getX());
        double y = Mth.lerp(tickDelta, entity.yOld, entity.getY());
        double z = Mth.lerp(tickDelta, entity.zOld, entity.getZ());
        return new Vec3(x, y, z);
    }

    public static AABB getLerpedBox(Entity entity, float tickDelta) {
        Vec3 lerped = getLerpedPos(entity, tickDelta);
        Vec3 current = entity.position();
        return entity.getBoundingBox().move(lerped.x - current.x, lerped.y - current.y, lerped.z - current.z);
    }

    /**
     * Zero-allocation projection of world coordinates into {@code out3} = [screenX, screenY, depthDistance].
     * Returns false if behind camera near plane or far outside viewport.
     */
    public static boolean worldToScreen(double worldX, double worldY, double worldZ, float[] out3) {
        if (out3 == null || out3.length < 3) return false;
        if (!matrixValid) {
            updateFrameCache();
        }
        if (!matrixValid) return false;

        float relX = (float) (worldX - cachedCamX);
        float relY = (float) (worldY - cachedCamY);
        float relZ = (float) (worldZ - cachedCamZ);

        CLIP_COORD.set(relX, relY, relZ, 1.0f);
        CACHED_VIEW_PROJ.transform(CLIP_COORD);

        if (CLIP_COORD.w <= 0.05f) {
            return false;
        }

        float ndcX = CLIP_COORD.x / CLIP_COORD.w;
        float ndcY = CLIP_COORD.y / CLIP_COORD.w;

        if (ndcX < -3.5f || ndcX > 3.5f || ndcY < -3.5f || ndcY > 3.5f) {
            return false;
        }

        out3[0] = (ndcX + 1.0f) * 0.5f * cachedSw;
        out3[1] = (1.0f - ndcY) * 0.5f * cachedSh;
        out3[2] = CLIP_COORD.w;
        return true;
    }

    public static boolean worldToScreen(Vec3 worldPos, float[] out3) {
        if (worldPos == null) return false;
        return worldToScreen(worldPos.x, worldPos.y, worldPos.z, out3);
    }

    /**
     * Projects a 3D world position to 2D screen coordinates [screenX, screenY, depthDistance].
     * Uses Camera.getViewRotationProjectionMatrix for accurate dynamic FOV and pitch projection.
     * Returns null if behind camera near plane.
     */
    public static float[] worldToScreen(Vec3 worldPos) {
        if (!worldToScreen(worldPos, SCRATCH_PROJ)) {
            return null;
        }
        return new float[]{SCRATCH_PROJ[0], SCRATCH_PROJ[1], SCRATCH_PROJ[2]};
    }

    public static void queueLine2D(float x1, float y1, float x2, float y2, float thickness, int color, boolean glow) {
        if (lineCount >= MAX_LINES) return;
        LineSlot slot = LINE_POOL[lineCount];
        if (slot == null) {
            slot = new LineSlot();
            LINE_POOL[lineCount] = slot;
        }
        slot.x1 = x1;
        slot.y1 = y1;
        slot.x2 = x2;
        slot.y2 = y2;
        slot.thickness = thickness;
        slot.color = color;
        slot.glow = glow;
        lineCount++;
    }

    public static void queueLine3D(Vec3 start, Vec3 end, int color) {
        queueLine3D(start, end, 1.5f, color, false);
    }

    public static void queueLine3D(Vec3 start, Vec3 end, float thickness, int color, boolean glow) {
        if (start == null || end == null) return;
        queueLine3D(start.x, start.y, start.z, end.x, end.y, end.z, thickness, color, glow);
    }

    public static void queueLine3D(double x1, double y1, double z1, double x2, double y2, double z2, float thickness, int color, boolean glow) {
        if (lineCount >= MAX_LINES) return;
        if (worldToScreen(x1, y1, z1, LINE_P1) && worldToScreen(x2, y2, z2, LINE_P2)) {
            queueLine2D(LINE_P1[0], LINE_P1[1], LINE_P2[0], LINE_P2[1], thickness, color, glow);
        }
    }

    /**
     * Queues a camera-facing textured 3D billboard sprite (firefly, star, heart, snowflake, capture mark, hitbubble).
     */
    public static void queueBillboardSprite(Vec3 worldPos, float worldScale, Identifier texture, int color, float rotationDeg, boolean glowHalo) {
        if (worldPos == null || spriteCount >= MAX_SPRITES) return;
        if (!worldToScreen(worldPos.x, worldPos.y, worldPos.z, SCRATCH_PROJ)) return;

        int sh = cachedSh > 0 ? cachedSh : (Minecraft.getInstance().getWindow() != null ? Minecraft.getInstance().getWindow().getGuiScaledHeight() : 1080);
        float dist = Math.max(0.35f, SCRATCH_PROJ[2]);
        float pixelSize = (worldScale * sh * 0.65f) / dist;
        if (pixelSize < 1.5f || pixelSize > sh * 1.4f) return;

        SpriteSlot slot = SPRITE_POOL[spriteCount];
        if (slot == null) {
            slot = new SpriteSlot();
            SPRITE_POOL[spriteCount] = slot;
        }
        slot.screenX = SCRATCH_PROJ[0];
        slot.screenY = SCRATCH_PROJ[1];
        slot.pixelSize = pixelSize;
        slot.texture = texture;
        slot.color = color;
        slot.rotationDeg = rotationDeg;
        slot.glowHalo = glowHalo;
        spriteCount++;
    }

    public static void drawBox(PoseStack matrices, AABB box, int color) {
        drawBoxColor(box, color, 1.5f, true);
    }

    public static void drawBox(PoseStack matrices, AABB box, float r, float g, float b, float a, boolean outline) {
        int color = ColorUtils.rgba(
                (int) (Math.max(0f, Math.min(1f, r)) * 255),
                (int) (Math.max(0f, Math.min(1f, g)) * 255),
                (int) (Math.max(0f, Math.min(1f, b)) * 255),
                (int) (Math.max(0f, Math.min(1f, a)) * 255)
        );
        drawBoxColor(box, color, 1.5f, true);
    }

    public static void drawBoxColor(AABB box, int color, float thickness, boolean glow) {
        if (box == null || lineCount >= MAX_LINES) return;
        for (int i = 0; i < 8; i++) {
            double cx = (i & 1) == 0 ? box.minX : box.maxX;
            double cy = (i & 2) == 0 ? box.minY : box.maxY;
            double cz = (i & 4) == 0 ? box.minZ : box.maxZ;
            boolean ok = worldToScreen(cx, cy, cz, SCRATCH_PROJ);
            BOX_CORNERS_OK[i] = ok;
            if (ok) {
                BOX_CORNERS_SX[i] = SCRATCH_PROJ[0];
                BOX_CORNERS_SY[i] = SCRATCH_PROJ[1];
            }
        }
        queueBoxEdge(0, 1, thickness, color, glow);
        queueBoxEdge(1, 5, thickness, color, glow);
        queueBoxEdge(5, 4, thickness, color, glow);
        queueBoxEdge(4, 0, thickness, color, glow);

        queueBoxEdge(2, 3, thickness, color, glow);
        queueBoxEdge(3, 7, thickness, color, glow);
        queueBoxEdge(7, 6, thickness, color, glow);
        queueBoxEdge(6, 2, thickness, color, glow);

        queueBoxEdge(0, 2, thickness, color, glow);
        queueBoxEdge(1, 3, thickness, color, glow);
        queueBoxEdge(5, 7, thickness, color, glow);
        queueBoxEdge(4, 6, thickness, color, glow);
    }

    private static void queueBoxEdge(int a, int b, float thickness, int color, boolean glow) {
        if (BOX_CORNERS_OK[a] && BOX_CORNERS_OK[b]) {
            queueLine2D(BOX_CORNERS_SX[a], BOX_CORNERS_SY[a], BOX_CORNERS_SX[b], BOX_CORNERS_SY[b], thickness, color, glow);
        }
    }

    /**
     * Zero-allocation projection of an AABB into {@code outRect} = [minX, minY, maxX, maxY].
     */
    public static boolean projectBox2D(double minXWorld, double minYWorld, double minZWorld,
                                       double maxXWorld, double maxYWorld, double maxZWorld,
                                       float[] outRect) {
        if (outRect == null || outRect.length < 4) return false;
        float minX = Float.MAX_VALUE;
        float minY = Float.MAX_VALUE;
        float maxX = -Float.MAX_VALUE;
        float maxY = -Float.MAX_VALUE;
        int valid = 0;
        for (int i = 0; i < 8; i++) {
            double cx = (i & 1) == 0 ? minXWorld : maxXWorld;
            double cy = (i & 2) == 0 ? minYWorld : maxYWorld;
            double cz = (i & 4) == 0 ? minZWorld : maxZWorld;
            if (worldToScreen(cx, cy, cz, SCRATCH_PROJ)) {
                valid++;
                float sx = SCRATCH_PROJ[0];
                float sy = SCRATCH_PROJ[1];
                if (sx < minX) minX = sx;
                if (sy < minY) minY = sy;
                if (sx > maxX) maxX = sx;
                if (sy > maxY) maxY = sy;
            }
        }
        if (valid < 2 || maxX <= minX || maxY <= minY) return false;
        outRect[0] = minX;
        outRect[1] = minY;
        outRect[2] = maxX;
        outRect[3] = maxY;
        return true;
    }

    public static boolean projectBox2D(AABB box, float[] outRect) {
        if (box == null) return false;
        return projectBox2D(box.minX, box.minY, box.minZ, box.maxX, box.maxY, box.maxZ, outRect);
    }

    /**
     * Projects all 8 corners of a 3D Box into a 2D bounding rectangle [minX, minY, maxX, maxY].
     */
    public static float[] projectBox2D(AABB box) {
        float[] out = new float[4];
        return projectBox2D(box, out) ? out : null;
    }

    public static void drawTargetRing(Vec3 pos, double radius, int color, float rotationAngle) {
        if (pos == null) return;
        int segments = 32;
        double rotRad = Math.toRadians(rotationAngle);
        double prevX = 0.0, prevY = 0.0, prevZ = 0.0;
        for (int i = 0; i <= segments; i++) {
            double angle = rotRad + i * Math.PI * 2.0 / segments;
            double currX = pos.x + Math.cos(angle) * radius;
            double currY = pos.y + 0.05;
            double currZ = pos.z + Math.sin(angle) * radius;
            if (i > 0) {
                queueLine3D(prevX, prevY, prevZ, currX, currY, currZ, 2.0f, color, true);
            }
            prevX = currX;
            prevY = currY;
            prevZ = currZ;
        }
    }

    public static void drawTargetRing(PoseStack matrices, Vec3 pos, float radius, float r, float g, float b, float a) {
        if (pos == null) return;
        int color = ColorUtils.rgba(
                (int) (Math.max(0f, Math.min(1f, r)) * 255),
                (int) (Math.max(0f, Math.min(1f, g)) * 255),
                (int) (Math.max(0f, Math.min(1f, b)) * 255),
                (int) (Math.max(0f, Math.min(1f, a)) * 255)
        );
        int segments = 32;
        double prevX = 0.0, prevY = 0.0, prevZ = 0.0;
        for (int i = 0; i <= segments; i++) {
            double angle = i * Math.PI * 2.0 / segments;
            double currX = pos.x + Math.cos(angle) * radius;
            double currY = pos.y + 0.05;
            double currZ = pos.z + Math.sin(angle) * radius;
            if (i > 0) {
                queueLine3D(prevX, prevY, prevZ, currX, currY, currZ, 2.0f, color, true);
            }
            prevX = currX;
            prevY = currY;
            prevZ = currZ;
        }
    }

    public static void flush2D(GuiGraphicsExtractor context) {
        TextureAssets.ensureInitialized();

        if (lineCount > 0) {
            for (int i = 0; i < lineCount; i++) {
                LineSlot line = LINE_POOL[i];
                drawSmoothLine(context, line.x1, line.y1, line.x2, line.y2, line.thickness, line.color, line.glow);
            }
            lineCount = 0;
        }

        if (spriteCount > 0) {
            // Step 1: Draw all glowHalos in ONE batch (TextureAssets.GLOW_RADIAL bound once)
            for (int i = 0; i < spriteCount; i++) {
                SpriteSlot s = SPRITE_POOL[i];
                if (s.glowHalo) {
                    int size = Math.max(2, Math.round(s.pixelSize));
                    int glowSize = Math.round(size * 1.85f);
                    float glowHalf = glowSize * 0.5f;
                    int haloColor = ColorUtils.withAlphaFactor(s.color, 0.42f);
                    Render2DHelper.drawTexture(context, TextureAssets.GLOW_RADIAL, s.screenX - glowHalf, s.screenY - glowHalf, glowSize, glowSize, haloColor);
                }
            }

            // Step 2: Sort SPRITE_POOL[0..spriteCount) by texture identifier (zero allocations)
            if (spriteCount > 1) {
                Arrays.sort(SPRITE_POOL, 0, spriteCount, SPRITE_TEXTURE_COMPARATOR);
            }

            // Step 3: Draw main sprites consecutively by texture batch
            Matrix3x2fStack matrices = context.pose();
            for (int i = 0; i < spriteCount; i++) {
                SpriteSlot s = SPRITE_POOL[i];
                int size = Math.max(2, Math.round(s.pixelSize));
                float half = size * 0.5f;

                if (Math.abs(s.rotationDeg) > 0.5f) {
                    matrices.pushMatrix();
                    matrices.translate(s.screenX, s.screenY);
                    matrices.rotate((float) Math.toRadians(s.rotationDeg));
                    try {
                        context.blit(RenderPipelines.GUI_TEXTURED, s.texture, Math.round(-half), Math.round(-half), 0.0f, 0.0f, size, size, size, size, s.color);
                    } catch (Throwable ignored) {
                    }
                    matrices.popMatrix();
                } else {
                    Render2DHelper.drawTexture(context, s.texture, s.screenX - half, s.screenY - half, size, size, s.color);
                }
            }
            spriteCount = 0;
        }
        matrixValid = false;
    }

    public static void drawSmoothLine(GuiGraphicsExtractor context, float x1, float y1, float x2, float y2, float thickness, int color, boolean glow) {
        float dx = x2 - x1;
        float dy = y2 - y1;
        float dist = (float) Math.hypot(dx, dy);
        if (dist < 0.5f || dist > 2600.0f) return;

        float angle = (float) Math.atan2(dy, dx);
        float halfT = Math.max(0.5f, thickness * 0.5f);
        int len = Math.round(dist);

        Matrix3x2fStack matrices = context.pose();
        matrices.pushMatrix();
        matrices.translate(x1, y1);
        matrices.rotate(angle);

        if (glow) {
            int glowColor = ColorUtils.withAlphaFactor(color, 0.28f);
            float glowH = halfT + 1.5f;
            context.fill(-1, Math.round(-glowH), len + 1, Math.round(glowH), glowColor);
        }
        context.fill(0, Math.round(-halfT), len, Math.round(halfT), color);

        matrices.popMatrix();
    }
}
