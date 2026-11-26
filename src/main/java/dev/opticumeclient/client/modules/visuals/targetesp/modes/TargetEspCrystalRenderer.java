package dev.opticumeclient.client.modules.visuals.targetesp.modes;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.opticumeclient.client.modules.visuals.targetesp.ArgbUtil;
import dev.opticumeclient.client.modules.visuals.targetesp.CubeParticleRenderer;
import dev.opticumeclient.client.modules.visuals.targetesp.TargetEspFrame;
import dev.opticumeclient.client.modules.visuals.targetesp.state.TargetEspGeometry;
import dev.opticumeclient.client.modules.visuals.targetesp.state.TargetEspSettings;
import dev.opticumeclient.client.modules.visuals.targetesp.state.TargetEspState;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.joml.Vector4f;

import java.util.Random;

/**
 * Renders Crystal TargetESP modes (Types 1..5).
 */
public final class TargetEspCrystalRenderer {
    private static final Minecraft MC = Minecraft.getInstance();

    private static final float[][] OCTA_VERTS = {
            {0.0F, 1.5F, 0.0F}, {0.0F, -1.5F, 0.0F},
            {1.0F, 0.0F, 0.0F}, {-1.0F, 0.0F, 0.0F},
            {0.0F, 0.0F, 1.0F}, {0.0F, 0.0F, -1.0F}
    };
    private static final int[][] OCTA_FACES = {
            {0, 4, 2}, {0, 3, 4}, {0, 5, 3}, {0, 2, 5},
            {1, 2, 4}, {1, 4, 3}, {1, 3, 5}, {1, 5, 2}
    };
    private static final float[] OCTA_SHADE = {1.0F, 0.8F, 0.6F, 0.9F, 0.7F, 0.5F, 0.4F, 0.6F};

    private static final float[][] SWARM_SEED = {
            {18.0F, 0.16F, 0.42F}, {205.0F, 0.78F, 0.95F}, {112.0F, 0.35F, 0.6F},
            {300.0F, 0.58F, 0.82F}, {55.0F, 0.48F, 0.35F}, {238.0F, 0.2F, 1.05F},
            {150.0F, 0.68F, 0.58F}, {342.0F, 0.88F, 0.9F}, {88.0F, 0.55F, 0.48F},
            {275.0F, 0.4F, 1.12F}, {24.0F, 0.72F, 0.68F}, {190.0F, 0.3F, 0.38F},
            {128.0F, 0.62F, 0.94F}, {318.0F, 0.83F, 0.55F}, {63.0F, 0.12F, 0.76F},
            {224.0F, 0.5F, 1.08F}, {165.0F, 0.92F, 0.45F}, {355.0F, 0.26F, 0.87F},
            {98.0F, 0.66F, 0.62F}, {260.0F, 0.44F, 1.0F}, {38.0F, 0.76F, 0.52F},
            {208.0F, 0.57F, 0.72F}, {330.0F, 0.14F, 0.58F}, {82.0F, 0.32F, 0.5F},
            {176.0F, 0.5F, 0.68F}, {286.0F, 0.7F, 0.56F}, {44.0F, 0.88F, 0.74F}
    };

    private TargetEspCrystalRenderer() {
    }

    public static void render(TargetEspFrame frame, Vec3 targetPos, LivingEntity target, int rawFirst, int rawSecond,
                              int hurtFirst, float alpha, float crystal4DeltaSec, long nowMs) {
        if (!TargetEspState.lastCrystalType.equals(TargetEspSettings.crystalType)) {
            TargetEspState.crystalSwarmPts.clear();
            TargetEspState.crystalSwarmEntityId = Integer.MIN_VALUE;
            TargetEspState.crystalOrbitPts.clear();
            TargetEspState.crystalOrbitEntityId = Integer.MIN_VALUE;
            TargetEspState.lastCrystalType = TargetEspSettings.crystalType;
        }

        switch (TargetEspSettings.crystalType) {
            case "Тип 2" -> renderType2(frame, targetPos, target, hurtFirst, alpha, nowMs);
            case "Тип 3" -> renderType3(frame, targetPos, target, hurtFirst, alpha, nowMs);
            case "Тип 4" -> renderType4(frame, targetPos, target, rawFirst, alpha, crystal4DeltaSec, nowMs);
            case "Тип 5" -> renderType5(frame, targetPos, target, hurtFirst, rawSecond, alpha, nowMs);
            default -> renderType1(frame, targetPos, target, hurtFirst, rawSecond, alpha, nowMs);
        }
    }

    private static void renderType1(TargetEspFrame frame, Vec3 targetPos, LivingEntity target, int first, int second, float alpha, long nowMs) {
        Vec3 rel = targetPos.subtract(MC.gameRenderer.mainCamera().position());
        ensureSwarmPoints(target);
        float spin = (float) (nowMs % 360000L) / 11.5F;
        float bobT = (float) nowMs * 0.001F;
        float spread = 1.18F - 0.18F * alpha;
        float sin = (float) Math.sin(Math.toRadians(spin));
        float cos = (float) Math.cos(Math.toRadians(spin));
        BufferBuilder glowBuf = TargetEspGeometry.beginQuads();
        PoseStack ps = frame.poseStack();

        for (int i = 0; i < TargetEspState.crystalSwarmPts.size(); i++) {
            Vector3f pt = TargetEspState.crystalSwarmPts.get(i);
            float rx = (pt.x * cos - pt.z * sin) * spread;
            float rz = (pt.x * sin + pt.z * cos) * spread;
            float ry = pt.y + (float) (0.035 * Math.sin(bobT * 1.7 + i * 2.41));
            TargetEspGeometry.emitPoseBillboard(glowBuf, ps, rel.x + rx, rel.y + ry, rel.z + rz, 0.68F,
                    TargetEspGeometry.mulAlpha(first, alpha * 0.3F));
            TargetEspGeometry.emitPoseBillboard(glowBuf, ps, rel.x + rx, rel.y + ry, rel.z + rz, 0.36F,
                    TargetEspGeometry.mulAlpha(TargetEspGeometry.lerpWhite(first, 0.28F), alpha * 0.42F));
        }
        TargetEspGeometry.drawTextured(glowBuf, TargetEspGeometry.TEX_BLOOM_WORLD, true, TargetEspGeometry.crystalGlowPipeline());

        BufferBuilder crystalBuf = TargetEspGeometry.beginQuads();
        for (int i = 0; i < TargetEspState.crystalSwarmPts.size(); i++) {
            Vector3f pt = TargetEspState.crystalSwarmPts.get(i);
            float rx = (pt.x * cos - pt.z * sin) * spread;
            float rz = (pt.x * sin + pt.z * cos) * spread;
            float ry = pt.y + (float) (0.035 * Math.sin(bobT * 1.7 + i * 2.41));
            float rot = spin * (i % 2 == 0 ? 1.15F : -0.9F) + i * 37.7F;
            float h = (float) Math.sin(i * 91.345F + 12.17F) * 43758.547F;
            h -= (float) Math.floor(h);
            float sz = 0.075F + h * 0.115F;
            float whiten = 0.03F + ((float) Math.sin(bobT * 0.8F + i * 1.73F) + 1.0F) * 0.06F;
            int outerCol = ArgbUtil.pack(ArgbUtil.red(first), ArgbUtil.green(first), ArgbUtil.blue(first), Math.round(255.0F * alpha));
            int cTop = TargetEspGeometry.lerpWhite(outerCol, whiten);
            int cBot = ArgbUtil.lerpVec(cTop, -1, 0.7F);
            ps.pushPose();
            ps.translate(rel.x, rel.y, rel.z);
            drawFacetedCrystal(crystalBuf, ps, rx, ry, rz, sz * 1.08F, cTop, cBot, rot, true, i, true);
            drawFacetedCrystal(crystalBuf, ps, rx, ry, rz, sz, cTop, cBot, rot, true, i, false);
            ps.popPose();
        }
        TargetEspGeometry.drawUntextured(crystalBuf, TargetEspGeometry.crystalPipeline());
    }

    private static void renderType2(TargetEspFrame frame, Vec3 targetPos, LivingEntity target, int color, float alpha, long nowMs) {
        Vec3 rel = targetPos.subtract(MC.gameRenderer.mainCamera().position());
        ensureOrbitPoints(target);
        float spin = (float) (nowMs % 360000L) / 7.25F;
        float bobT = (float) nowMs * 0.001F;
        float height = target.getBbHeight();
        float spread = 1.25F - 0.5F * alpha;
        float sin = (float) Math.sin(Math.toRadians(spin));
        float cos = (float) Math.cos(Math.toRadians(spin));
        int col = TargetEspGeometry.mulAlpha(color, alpha);
        PoseStack ps = frame.poseStack();
        BufferBuilder buf = TargetEspGeometry.beginQuads();

        for (int i = 0; i < TargetEspState.crystalOrbitPts.size(); i++) {
            Vector3f pt = TargetEspState.crystalOrbitPts.get(i);
            float rx = (pt.x * cos - pt.z * sin) * spread;
            float rz = (pt.x * sin + pt.z * cos) * spread;
            float ry = pt.y + (float) (0.05 * Math.sin(bobT * 2.0F + i * 1337));
            ps.pushPose();
            ps.translate(rel.x, rel.y, rel.z);
            drawPointedPrism(buf, ps, rx, ry, rz, 0.15F, col, height, spin + i * 19.3F);
            ps.popPose();
            TargetEspGeometry.emitPoseBillboard(buf, ps, rel.x + rx, rel.y + ry, rel.z + rz, 0.9625F,
                    TargetEspGeometry.mulAlpha(color, alpha * 0.2F));
            TargetEspGeometry.emitPoseBillboard(buf, ps, rel.x + rx, rel.y + ry, rel.z + rz, 0.4375F,
                    TargetEspGeometry.mulAlpha(color, alpha * 0.22F));
        }
        TargetEspGeometry.drawTextured(buf, TargetEspGeometry.TEX_BLOOM_WORLD, true, TargetEspGeometry.crystalGlowPipeline());
    }

    private static void renderType3(TargetEspFrame frame, Vec3 targetPos, LivingEntity target, int color, float alpha, long nowMs) {
        Vec3 camPos = MC.gameRenderer.mainCamera().position();
        Vec3 center = target.position().add(0.0, target.getBbHeight() / 2.0, 0.0);
        float radius = target.getBbWidth() * 1.5F;
        float height = target.getBbHeight();
        float spread = 1.25F - 0.5F * alpha;
        float spin = (float) (nowMs % 360000L) / 2.5F + alpha;
        PoseStack ps = frame.poseStack();
        BufferBuilder triBuf = TargetEspGeometry.beginTriangles();

        for (int deg = 0; deg < 360; deg += 20) {
            double ang = Math.toRadians(deg + spin * 0.3F);
            float px = (float) Math.sin(ang) * radius * spread;
            float pz = (float) Math.cos(ang) * radius * spread;
            float py = 0.1F + height * Math.abs((float) Math.sin(deg));
            Vec3 worldPt = targetPos.add(px, py, pz);
            ps.pushPose();
            ps.translate(worldPt.x - camPos.x, worldPt.y - camPos.y, worldPt.z - camPos.z);
            Vector3f dir = safeNormalizedDirection((float) (center.x - worldPt.x), (float) (center.y - worldPt.y), (float) (center.z - worldPt.z));
            ps.rotate(new Quaternionf().rotationTo(new Vector3f(0.0F, 1.0F, 0.0F), dir));
            drawOctahedron(triBuf, ps, 0.1F, TargetEspGeometry.mulAlpha(color, alpha));
            ps.popPose();
        }
        TargetEspGeometry.drawUntextured(triBuf, TargetEspGeometry.orbitCrystalPipeline());

        BufferBuilder glowBuf = TargetEspGeometry.beginQuads();
        for (int deg = 0; deg < 360; deg += 20) {
            double ang = Math.toRadians(deg + spin * 0.3F);
            float px = (float) Math.sin(ang) * radius * spread;
            float pz = (float) Math.cos(ang) * radius * spread;
            float py = 0.1F + height * Math.abs((float) Math.sin(deg));
            Vec3 worldPt = targetPos.add(px, py, pz);
            TargetEspGeometry.emitPoseBillboard(glowBuf, ps, worldPt.x - camPos.x, worldPt.y - camPos.y, worldPt.z - camPos.z,
                    1.5F * alpha, TargetEspGeometry.mulAlpha(color, alpha * 0.2F));
            TargetEspGeometry.emitPoseBillboard(glowBuf, ps, worldPt.x - camPos.x, worldPt.y - camPos.y, worldPt.z - camPos.z,
                    0.6F * alpha, TargetEspGeometry.mulAlpha(color, alpha * 0.2F));
        }
        TargetEspGeometry.drawTextured(glowBuf, TargetEspGeometry.TEX_BLOOM_PARTICLE, false, TargetEspGeometry.orbitGlowPipeline());
    }

    private static void renderType4(TargetEspFrame frame, Vec3 targetPos, LivingEntity target, int baseColor, float alpha, float deltaSec, long nowMs) {
        float hurtSin = (float) Math.sin(target.hurtTime * Math.PI / 10.0);
        TargetEspState.crystal4HurtAnim += (hurtSin - TargetEspState.crystal4HurtAnim) * (float) Math.sin(Math.min(deltaSec / 0.1F, 1.0F) * Math.PI / 2.0);
        int cycle = (int) ((nowMs / 10L + 1L) % 360L);
        cycle = cycle >= 180 ? 360 - cycle : cycle;
        int bright = ArgbUtil.pack(
                Math.min(255, Math.round(ArgbUtil.red(baseColor) / 0.75F)),
                Math.min(255, Math.round(ArgbUtil.green(baseColor) / 0.75F)),
                Math.min(255, Math.round(ArgbUtil.blue(baseColor) / 0.75F)),
                255.0);
        int col = ArgbUtil.lerpVec(baseColor, bright, cycle / 180.0F);
        if (TargetEspSettings.redOnHit) {
            col = ArgbUtil.lerpVec(col, -39836, TargetEspState.crystal4HurtAnim);
        }
        col &= 16777215;

        float spin = (float) Math.cos(nowMs / 2000.0) * 360.0F + TargetEspState.crystal4HurtAnim * 20.0F;
        float sizeScale = (1.0F - 0.3F * TargetEspState.crystal4HurtAnim) * alpha;
        Camera cam = MC.gameRenderer.mainCamera();
        Vec3 camPos = cam.position();
        PoseStack ps = frame.poseStack();

        for (int pass = 0; pass < 3; pass++) {
            BufferBuilder buf = CubeParticleRenderer.begin(pass == 2, pass == 0);
            for (int deg = 0; deg < 360; deg += 12) {
                float rad = (float) Math.toRadians(deg + spin);
                float px = (float) (Math.sin(rad) * target.getBbWidth() * 1.5 * 0.7F);
                float pz = (float) (Math.cos(rad) * target.getBbWidth() * 1.5 * 0.7F);
                double py = target.getBbHeight() * Math.abs(Math.sin(((int) (deg * 10430.378350470453) & 65535) * Math.PI * 2.0 / 65536.0));
                ps.pushPose();
                ps.translate(targetPos.x + px - camPos.x, targetPos.y + py - camPos.y, targetPos.z + pz - camPos.z);
                if (pass == 0) {
                    ps.rotate(cam.rotation());
                    CubeParticleRenderer.emitGlowQuad(buf, ps.last().pose(), 0.3F * sizeScale, col | (int) (alpha * 0.35F * 255.0F) << 24);
                } else {
                    Vector3f dir = safeNormalizedDirection(-px, (float) (-py), -pz);
                    ps.rotate(new Quaternionf().rotationTo(new Vector3f(0.0F, 1.0F, 0.0F), dir));
                    if (pass == 1) {
                        CubeParticleRenderer.emitSolidCube(buf, ps.last().pose(), 0.06F * sizeScale, col | (int) (alpha * 0.2F * 255.0F) << 24);
                    } else {
                        CubeParticleRenderer.emitWireCube(buf, ps.last().pose(), 0.06F * sizeScale, col | (int) (alpha * 255.0F) << 24);
                    }
                }
                ps.popPose();
            }
            CubeParticleRenderer.draw(buf, pass == 2, pass == 0 ? CubeParticleRenderer.PARTICLES_1 : null, !TargetEspSettings.crystalsThroughWalls);
        }
    }

    private static void renderType5(TargetEspFrame frame, Vec3 targetPos, LivingEntity target, int first, int second, float alpha, long nowMs) {
        Vec3 rel = targetPos.subtract(MC.gameRenderer.mainCamera().position());
        ensureSwarmPoints(target);
        final int ringCount = 12;
        final int swarmCount = 20;
        final int total = ringCount + swarmCount;
        float ringSpin = (float) (nowMs % 360000L) / 40.0F;
        float swarmSpin = (float) (nowMs % 360000L) / 11.5F;
        float bobT = (float) nowMs * 0.001F;
        float width = target.getBbWidth() * 1.27F;
        float sizeScale = 0.08F * (0.85F + 0.55F * alpha);
        float height = target.getBbHeight();
        float spread = 1.18F - 0.18F * alpha;
        PoseStack ps = frame.poseStack();
        BufferBuilder glowBuf = TargetEspGeometry.beginQuads();

        for (int i = 0; i < total; i++) {
            TargetEspState.CrystalNode node = computeRhombNode(i, ringCount, swarmCount, ringSpin, swarmSpin, bobT, width, height, sizeScale, spread);
            TargetEspGeometry.emitPoseBillboard(glowBuf, ps, rel.x + node.x(), rel.y + node.y(), rel.z + node.z(),
                    0.18F + node.size() * 3.6F, TargetEspGeometry.mulAlpha(first, alpha * 0.24F));
            TargetEspGeometry.emitPoseBillboard(glowBuf, ps, rel.x + node.x(), rel.y + node.y(), rel.z + node.z(),
                    0.09F + node.size() * 1.8F, TargetEspGeometry.mulAlpha(TargetEspGeometry.lerpWhite(first, 0.28F), alpha * 0.34F));
        }
        TargetEspGeometry.drawAdditiveQuads(glowBuf, TargetEspGeometry.TEX_BLOOM_WORLD, true);

        int coreCol = ArgbUtil.pack(ArgbUtil.red(first), ArgbUtil.green(first), ArgbUtil.blue(first), Math.round(255.0F * alpha));
        int outerCol = ArgbUtil.pack(ArgbUtil.red(first), ArgbUtil.green(first), ArgbUtil.blue(first), Math.round(155.0F * alpha));
        BufferBuilder rhombBuf = TargetEspGeometry.beginQuads();
        ps.pushPose();
        ps.translate(rel.x, rel.y, rel.z);
        for (int i = 0; i < total; i++) {
            TargetEspState.CrystalNode node = computeRhombNode(i, ringCount, swarmCount, ringSpin, swarmSpin, bobT, width, height, sizeScale, spread);
            drawPointedRhomb(rhombBuf, ps, node.x(), node.y(), node.z(), node.size() * 1.08F, outerCol, second, node.spin(), i, height, true);
            drawPointedRhomb(rhombBuf, ps, node.x(), node.y(), node.z(), node.size(), coreCol, second, node.spin(), i, height, false);
        }
        ps.popPose();
        TargetEspGeometry.drawUntextured(rhombBuf, TargetEspGeometry.crystalPipeline());
    }

    private static TargetEspState.CrystalNode computeRhombNode(
            int idx, int ringCount, int swarmCount, float ringSpin, float swarmSpin, float bobT,
            float width, float height, float sizeScale, float spread) {
        if (idx >= ringCount) {
            int sIdx = idx - ringCount;
            int ptIdx = sIdx * TargetEspState.crystalSwarmPts.size() / swarmCount;
            Vector3f pt = TargetEspState.crystalSwarmPts.get(ptIdx);
            float rad = (float) Math.toRadians(swarmSpin);
            float sin = Mth.sin(rad);
            float cos = Mth.cos(rad);
            float rx = pt.x * cos - pt.z * sin;
            float rz = pt.x * sin + pt.z * cos;
            float dist = Mth.sqrt(rx * rx + rz * rz);
            float minDist = width * 0.82F;
            float targetDist = Math.max(dist * 1.18F, minDist);
            if (dist > 1.0E-5F) {
                float k = targetDist / dist;
                rx *= k;
                rz *= k;
            }
            rx *= spread;
            rz *= spread;
            float ry = pt.y + (float) Math.sin(bobT * 1.7F + sIdx * 2.41F) * 0.035F;
            float sz = sizeScale * (0.88F + TargetEspGeometry.hashSeed(sIdx, 6.8F) * 0.5F);
            float rot = swarmSpin * (sIdx % 2 == 0 ? 1.15F : -0.9F) + sIdx * 37.7F;
            return new TargetEspState.CrystalNode(rx, ry, rz, sz, rot);
        } else {
            float deg = 360.0F * idx / ringCount;
            float rad = (float) Math.toRadians(deg + ringSpin);
            float r = width * (0.82F + Math.abs((float) Math.sin(rad * 2.0F)) * 0.42F) * spread;
            float x = (float) Math.sin(rad) * r;
            float z = (float) Math.cos(rad) * r;
            float yFrac = 0.18F + Math.abs((float) Math.sin(rad * 1.75F + ringSpin * 0.02F));
            float y = height * (0.08F + 0.82F * yFrac);
            float sz = sizeScale * (0.82F + Math.abs((float) Math.sin(rad * 1.35F)) * 0.45F);
            float rot = ringSpin * 1.5F + deg * 14.0F;
            return new TargetEspState.CrystalNode(x, y, z, sz, rot);
        }
    }

    private static void drawPointedPrism(BufferBuilder buffer, PoseStack ps, float x, float y, float z, float scale, int color, float targetHeight, float spinDeg) {
        ps.pushPose();
        ps.translate(x, y, z);
        aimTowardCenter(ps, x, y, z, targetHeight);
        ps.rotate(Axis.ZP.rotationDegrees(spinDeg));
        ps.scale(scale * 1.34F, scale * 1.34F, scale * 0.84F);
        Matrix4f pose = ps.last().pose();
        final float r = 0.36F;
        final float tip = 1.12F;
        emitPrismTri(buffer, pose, 0.0F, 0.0F, tip, -r, 0.0F, 0.0F, 0.0F, r, 0.0F, color);
        emitPrismTri(buffer, pose, 0.0F, 0.0F, tip, 0.0F, r, 0.0F, r, 0.0F, 0.0F, color);
        emitPrismTri(buffer, pose, 0.0F, 0.0F, tip, r, 0.0F, 0.0F, 0.0F, -r, 0.0F, color);
        emitPrismTri(buffer, pose, 0.0F, 0.0F, tip, 0.0F, -r, 0.0F, -r, 0.0F, 0.0F, color);
        emitPrismTri(buffer, pose, 0.0F, 0.0F, -tip, 0.0F, r, 0.0F, -r, 0.0F, 0.0F, color);
        emitPrismTri(buffer, pose, 0.0F, 0.0F, -tip, r, 0.0F, 0.0F, 0.0F, r, 0.0F, color);
        emitPrismTri(buffer, pose, 0.0F, 0.0F, -tip, 0.0F, -r, 0.0F, r, 0.0F, 0.0F, color);
        emitPrismTri(buffer, pose, 0.0F, 0.0F, -tip, -r, 0.0F, 0.0F, 0.0F, -r, 0.0F, color);
        ps.popPose();
    }

    private static void drawPointedRhomb(BufferBuilder buffer, PoseStack ps, float x, float y, float z, float scale,
                                         int primary, int secondary, float spinDeg, int seedIdx, float targetHeight, boolean highlight) {
        ps.pushPose();
        ps.translate(x, y, z);
        aimTowardCenter(ps, x, y, z, targetHeight);
        ps.rotate(Axis.ZP.rotationDegrees(spinDeg));
        ps.scale(scale * 1.3F, scale * 1.3F, scale * 1.3F);
        Matrix4f pose = ps.last().pose();
        float bodyScale = 0.92F + TargetEspGeometry.hashSeed(seedIdx, 1.7F) * 0.16F;
        float w = 0.54F * bodyScale;
        float tipF = 0.76F * (0.92F + TargetEspGeometry.hashSeed(seedIdx, 4.3F) * 0.16F);
        float tipB = 1.12F * (0.92F + TargetEspGeometry.hashSeed(seedIdx, 8.1F) * 0.12F);
        float ox = (TargetEspGeometry.hashSeed(seedIdx, 12.6F) - 0.5F) * 0.07F;
        float oy = (TargetEspGeometry.hashSeed(seedIdx, 17.2F) - 0.5F) * 0.07F;
        int alpha = ArgbUtil.alpha(primary);
        int secPacked = ArgbUtil.pack(ArgbUtil.red(secondary), ArgbUtil.green(secondary), ArgbUtil.blue(secondary), alpha);
        int cFront = highlight ? TargetEspGeometry.lerpWhite(primary, 0.58F) : primary;
        int cBack = highlight ? TargetEspGeometry.lerpWhite(secPacked, 0.42F) : secPacked;
        int cMid = highlight ? TargetEspGeometry.lerpWhite(primary, 0.18F) : primary;

        emitFacetTri(buffer, pose, ox, oy, tipF, -w, 0.0F, 0.0F, 0.0F, w, 0.0F, cFront, cMid, cMid);
        emitFacetTri(buffer, pose, ox, oy, tipF, 0.0F, w, 0.0F, w, 0.0F, 0.0F, cFront, cMid, cMid);
        emitFacetTri(buffer, pose, ox, oy, tipF, w, 0.0F, 0.0F, 0.0F, -w, 0.0F, cFront, cMid, cMid);
        emitFacetTri(buffer, pose, ox, oy, tipF, 0.0F, -w, 0.0F, -w, 0.0F, 0.0F, cFront, cMid, cMid);
        emitFacetTri(buffer, pose, -ox * 0.45F, -oy * 0.45F, -tipB, 0.0F, w, 0.0F, -w, 0.0F, 0.0F, cBack, cMid, cMid);
        emitFacetTri(buffer, pose, -ox * 0.45F, -oy * 0.45F, -tipB, w, 0.0F, 0.0F, 0.0F, w, 0.0F, cBack, cMid, cMid);
        emitFacetTri(buffer, pose, -ox * 0.45F, -oy * 0.45F, -tipB, 0.0F, -w, 0.0F, w, 0.0F, 0.0F, cBack, cMid, cMid);
        emitFacetTri(buffer, pose, -ox * 0.45F, -oy * 0.45F, -tipB, -w, 0.0F, 0.0F, 0.0F, -w, 0.0F, cBack, cMid, cMid);
        ps.popPose();
    }

    private static void drawFacetedCrystal(BufferBuilder buffer, PoseStack ps, float x, float y, float z, float scale,
                                           int primary, int secondary, float spinDeg, boolean twoTone, int seedIdx, boolean flipOrder) {
        ps.pushPose();
        ps.translate(x, y, z);
        ps.rotate(Axis.XP.rotationDegrees(spinDeg * 0.61F + 23.0F));
        ps.rotate(Axis.YP.rotationDegrees(spinDeg * 1.27F + 51.0F));
        ps.rotate(Axis.ZP.rotationDegrees(spinDeg + 17.0F));
        ps.scale(scale * 1.3F, scale * 1.3F, scale * 1.3F);
        Matrix4f pose = ps.last().pose();
        float w = 0.62F * (0.92F + TargetEspGeometry.hashSeed(seedIdx, 1.7F) * 0.16F);
        float tipF = 0.76F * (0.92F + TargetEspGeometry.hashSeed(seedIdx, 4.3F) * 0.16F);
        float tipB = 0.76F * (0.92F + TargetEspGeometry.hashSeed(seedIdx, 8.1F) * 0.16F);
        float ox = (TargetEspGeometry.hashSeed(seedIdx, 12.6F) - 0.5F) * 0.08F;
        float oy = (TargetEspGeometry.hashSeed(seedIdx, 17.2F) - 0.5F) * 0.08F;
        int cLight = twoTone ? TargetEspGeometry.lerpWhite(primary, 0.58F) : primary;
        int cSec = twoTone ? ArgbUtil.pack(ArgbUtil.red(secondary), ArgbUtil.green(secondary), ArgbUtil.blue(secondary), ArgbUtil.alpha(primary)) : primary;
        int cTop = flipOrder ? cSec : cLight;
        int cBot = flipOrder ? cLight : cSec;

        emitFacetTri(buffer, pose, ox, oy, tipF, -w, 0.0F, 0.0F, 0.0F, w, 0.0F, cTop, primary, primary);
        emitFacetTri(buffer, pose, ox, oy, tipF, 0.0F, w, 0.0F, w, 0.0F, 0.0F, cTop, primary, primary);
        emitFacetTri(buffer, pose, ox, oy, tipF, w, 0.0F, 0.0F, 0.0F, -w, 0.0F, cTop, primary, primary);
        emitFacetTri(buffer, pose, ox, oy, tipF, 0.0F, -w, 0.0F, -w, 0.0F, 0.0F, cTop, primary, primary);
        emitFacetTri(buffer, pose, -ox * 0.6F, -oy * 0.6F, -tipB, 0.0F, w, 0.0F, -w, 0.0F, 0.0F, cBot, primary, primary);
        emitFacetTri(buffer, pose, -ox * 0.6F, -oy * 0.6F, -tipB, w, 0.0F, 0.0F, 0.0F, w, 0.0F, cBot, primary, primary);
        emitFacetTri(buffer, pose, -ox * 0.6F, -oy * 0.6F, -tipB, 0.0F, -w, 0.0F, w, 0.0F, 0.0F, cBot, primary, primary);
        emitFacetTri(buffer, pose, -ox * 0.6F, -oy * 0.6F, -tipB, -w, 0.0F, 0.0F, 0.0F, -w, 0.0F, cBot, primary, primary);
        ps.popPose();
    }

    private static void drawOctahedron(BufferBuilder buffer, PoseStack ps, float scale, int color) {
        ps.pushPose();
        ps.scale(scale, scale, scale);
        Matrix4f pose = ps.last().pose();
        for (int i = 0; i < OCTA_FACES.length; i++) {
            int col = ArgbUtil.pack(
                    Math.round(ArgbUtil.red(color) * OCTA_SHADE[i]),
                    Math.round(ArgbUtil.green(color) * OCTA_SHADE[i]),
                    Math.round(ArgbUtil.blue(color) * OCTA_SHADE[i]),
                    ArgbUtil.alpha(color));
            float[] a = OCTA_VERTS[OCTA_FACES[i][0]];
            float[] b = OCTA_VERTS[OCTA_FACES[i][1]];
            float[] c = OCTA_VERTS[OCTA_FACES[i][2]];
            Vector4f vc = ArgbUtil.toVector4f(col);
            TargetEspGeometry.putVertex(buffer, pose, a[0], a[1], a[2], 0.5F, 0.5F, vc);
            TargetEspGeometry.putVertex(buffer, pose, b[0], b[1], b[2], 0.5F, 0.5F, vc);
            TargetEspGeometry.putVertex(buffer, pose, c[0], c[1], c[2], 0.5F, 0.5F, vc);
        }
        ps.popPose();
    }

    private static Vector3f safeNormalizedDirection(float dx, float dy, float dz) {
        if (!Float.isFinite(dx) || !Float.isFinite(dy) || !Float.isFinite(dz)) {
            return new Vector3f(0.0F, 1.0F, 0.0F);
        }
        float lenSq = dx * dx + dy * dy + dz * dz;
        if (!Float.isFinite(lenSq) || lenSq < 1.0E-8F) {
            return new Vector3f(0.0F, 1.0F, 0.0F);
        }
        float inv = 1.0F / (float) Math.sqrt(lenSq);
        return new Vector3f(dx * inv, dy * inv, dz * inv);
    }

    private static void aimTowardCenter(PoseStack ps, float x, float y, float z, float targetHeight) {
        float dx = -x;
        float dy = targetHeight * 0.5F - y;
        float dz = -z;
        float lenSq = dx * dx + dy * dy + dz * dz;
        if (lenSq > 1.0E-8F) {
            float inv = 1.0F / (float) Math.sqrt(lenSq);
            float pitch = -((float) Math.toDegrees(Math.asin(Mth.clamp(dy * inv, -1.0F, 1.0F))));
            float yaw = (float) Math.toDegrees(Math.atan2(dx, dz));
            ps.rotate(Axis.YP.rotationDegrees(yaw));
            ps.rotate(Axis.XP.rotationDegrees(pitch));
        }
    }

    private static void emitPrismTri(BufferBuilder buffer, Matrix4f pose, float x0, float y0, float z0,
                                     float x1, float y1, float z1, float x2, float y2, float z2, int color) {
        Vector4f vc = ArgbUtil.toVector4f(color);
        TargetEspGeometry.putVertex(buffer, pose, x0, y0, z0, 0.5F, 0.5F, vc);
        TargetEspGeometry.putVertex(buffer, pose, x1, y1, z1, 0.5F, 0.5F, vc);
        TargetEspGeometry.putVertex(buffer, pose, x2, y2, z2, 0.5F, 0.5F, vc);
        TargetEspGeometry.putVertex(buffer, pose, x2, y2, z2, 0.5F, 0.5F, vc);
    }

    private static void emitFacetTri(BufferBuilder buffer, Matrix4f pose, float x0, float y0, float z0,
                                     float x1, float y1, float z1, float x2, float y2, float z2, int c0, int c1, int c2) {
        Vector4f v0 = ArgbUtil.toVector4f(c0);
        Vector4f v1 = ArgbUtil.toVector4f(c1);
        Vector4f v2 = ArgbUtil.toVector4f(c2);
        TargetEspGeometry.putVertex(buffer, pose, x0, y0, z0, 0.5F, 0.5F, v0);
        TargetEspGeometry.putVertex(buffer, pose, x2, y2, z2, 0.5F, 0.5F, v2);
        TargetEspGeometry.putVertex(buffer, pose, x1, y1, z1, 0.5F, 0.5F, v1);
        TargetEspGeometry.putVertex(buffer, pose, x1, y1, z1, 0.5F, 0.5F, v1);
    }

    private static void ensureSwarmPoints(LivingEntity target) {
        if (TargetEspState.crystalSwarmEntityId != target.getId()) {
            TargetEspState.crystalSwarmEntityId = target.getId();
            TargetEspState.crystalSwarmPts.clear();
            float w = target.getBbWidth() * 0.85F + 0.12F;
            float h = target.getBbHeight();
            for (float[] s : SWARM_SEED) {
                float rad = (float) Math.toRadians(s[0]);
                float r = w * s[2];
                TargetEspState.crystalSwarmPts.add(new Vector3f(Mth.cos(rad) * r, Mth.clamp(s[1] * h, 0.08F, h - 0.04F), Mth.sin(rad) * r));
            }
        }
    }

    private static void ensureOrbitPoints(LivingEntity target) {
        float w = target.getBbWidth() * 1.5F;
        float h = target.getBbHeight();
        if (TargetEspState.crystalOrbitEntityId != target.getId() || TargetEspState.crystalOrbitWidth != w || TargetEspState.crystalOrbitHeight != h) {
            TargetEspState.crystalOrbitEntityId = target.getId();
            TargetEspState.crystalOrbitWidth = w;
            TargetEspState.crystalOrbitHeight = h;
            TargetEspState.crystalOrbitPts.clear();
            Random rnd = new Random(target.getId() * 133769420L);
            int count = (int) (w + h * 12.0F);
            for (int i = 0; i < count; i++) {
                Vector3f best = null;
                float bestDist = -1.0F;
                for (int k = 0; k < 15; k++) {
                    float ang = rnd.nextFloat() * 360.0F;
                    float y = rnd.nextFloat() * h;
                    float rad = (float) Math.toRadians(ang);
                    float x = (float) Math.sin(rad) * w;
                    float z = (float) Math.cos(rad) * w;
                    if (TargetEspState.crystalOrbitPts.isEmpty()) {
                        best = new Vector3f(x, y, z);
                        break;
                    }
                    float minD = Float.MAX_VALUE;
                    for (Vector3f p : TargetEspState.crystalOrbitPts) {
                        float dx = p.x - x, dy = p.y - y, dz = p.z - z;
                        minD = Math.min(minD, dx * dx + dy * dy + dz * dz);
                    }
                    if (minD > bestDist) {
                        bestDist = minD;
                        best = new Vector3f(x, y, z);
                    }
                }
                if (best != null) TargetEspState.crystalOrbitPts.add(best);
            }
        }
    }
}
