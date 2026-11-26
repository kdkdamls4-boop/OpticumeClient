package dev.opticumeclient.client.modules.visuals.targetesp.modes;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import dev.opticumeclient.client.modules.visuals.targetesp.ArgbUtil;
import dev.opticumeclient.client.modules.visuals.targetesp.BufferPool;
import dev.opticumeclient.client.modules.visuals.targetesp.GlowQuadPipeline;
import dev.opticumeclient.client.modules.visuals.targetesp.JellyShape;
import dev.opticumeclient.client.modules.visuals.targetesp.TargetEspFrame;
import dev.opticumeclient.client.modules.visuals.targetesp.state.TargetEspGeometry;
import dev.opticumeclient.client.modules.visuals.targetesp.state.TargetEspSettings;
import dev.opticumeclient.client.modules.visuals.targetesp.state.TargetEspState;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector4f;

/**
 * Renders Ring TargetESP modes (Type 1 Glow Ring, Type 2 Wave Ring, Type 3 Jelly).
 */
public final class TargetEspRingRenderer {
    private static final Minecraft MC = Minecraft.getInstance();
    private static final double[] COS_TABLE = buildTrigTable(true);
    private static final double[] SIN_TABLE = buildTrigTable(false);

    private TargetEspRingRenderer() {
    }

    private static double[] buildTrigTable(boolean cos) {
        double[] out = new double[73];
        for (int i = 0; i <= 72; i++) {
            double rad = Math.toRadians(i * 5.0);
            out[i] = cos ? Math.cos(rad) : Math.sin(rad);
        }
        return out;
    }

    public static void render(TargetEspFrame frame, Vec3 targetPos, LivingEntity target, int first, int second,
                              int hurtFirst, float fadeAlpha, float partialTick, float dt, long nowMs, boolean alive) {
        if ("Тип 3".equals(TargetEspSettings.ringType)) {
            float jellyAlpha = alive
                    ? TargetEspGeometry.easeOutCubic(TargetEspState.fade)
                    : 1.0F - (1.0F - TargetEspState.fade) * (1.0F - TargetEspState.fade);
            renderJelly(frame, targetPos, target, computeJellyHurtColor(target, first, dt, nowMs), jellyAlpha);
        } else if ("Тип 2".equals(TargetEspSettings.ringType)) {
            renderWaveRing(frame, targetPos, target, first, second, fadeAlpha, partialTick);
        } else {
            renderGlowRing(frame, targetPos, target, hurtFirst, fadeAlpha);
        }
    }

    private static void renderGlowRing(TargetEspFrame frame, Vec3 targetPos, LivingEntity target, int color, float alpha) {
        Vec3 rel = targetPos.subtract(MC.gameRenderer.mainCamera().position());
        float phase = TargetEspState.elapsed * TargetEspSettings.ringSpeed;
        float radius = target.getBbWidth() * 0.9F;
        float height = target.getBbHeight();
        float easeAlpha = TargetEspGeometry.easeOutCubic(alpha);
        int secondary = TargetEspGeometry.scaleRgb(color, 0.5F);
        final int steps = 144;
        final int trail = 32;
        Matrix4f pose = frame.poseStack().last().pose();
        BufferBuilder buffer = TargetEspGeometry.beginQuads();
        double yHead = Math.abs(Math.sin(phase)) * height;
        double yTail = Math.abs(Math.sin(phase - 0.4F)) * height;

        for (int i = 0; i < steps; i++) {
            double ang = (Math.PI * 2) * i / steps;
            double x = rel.x + Math.cos(ang) * radius;
            double z = rel.z + Math.sin(ang) * radius;
            int col = TargetEspGeometry.waveTimeColor(color, secondary, i * (360.0F / steps));
            TargetEspGeometry.emitWorldBillboard(buffer, pose, x, rel.y + yHead, z, 0.13F, TargetEspGeometry.mulAlpha(col, easeAlpha * 0.52F));

            for (int t = 1; t <= trail; t++) {
                float k = (float) t / trail;
                double y = yHead + (yTail - yHead) * k;
                float a = easeAlpha * (1.0F - k * 0.82F) * 0.17F;
                float sz = Mth.lerp(k, 0.115F, 0.085F);
                TargetEspGeometry.emitWorldBillboard(buffer, pose, x, rel.y + y, z, sz, TargetEspGeometry.mulAlpha(col, a));
            }
        }
        TargetEspGeometry.drawAdditiveQuads(buffer, TargetEspGeometry.TEX_GLOW, true);
    }

    private static void renderWaveRing(TargetEspFrame frame, Vec3 targetPos, LivingEntity target, int first, int second, float alpha, float partialTick) {
        float ringAlpha = alpha * 0.65F;
        if (ringAlpha <= 0.01F) return;

        Vec3 camPos = MC.gameRenderer.mainCamera().position();
        float height = target.getBbHeight();
        long periodMs = Math.max(1L, Math.round(1550.0 / TargetEspSettings.ringSpeed));
        double phase = (double) (System.currentTimeMillis() % periodMs) / periodMs * Math.PI * 2.0;
        float hurt = 0.0F;
        if (TargetEspSettings.redOnHit && target.hurtTime > 0) {
            hurt = Mth.clamp((target.hurtTime - partialTick) / 10.0F, 0.0F, 1.0F);
        }

        float expand = target.getBbWidth() * 0.25F;
        float radius = target.getBbWidth() + expand - expand * ringAlpha;
        float rx = (float) (targetPos.x - camPos.x);
        float ry = (float) (targetPos.y - camPos.y);
        float rz = (float) (targetPos.z - camPos.z);
        float baseY = ry + height * (float) (0.5 + 0.5 * Math.cos(phase));
        float waveH = (float) (Math.sin(phase) * height * 0.2875);
        Matrix4f pose = frame.poseStack().last().pose();
        BufferBuilder buffer = TargetEspGeometry.beginQuads();
        final int layers = 2;
        final float yStep = 0.005F;
        final float thickness = 0.008F;

        for (int layer = 0; layer < layers; layer++) {
            float y = baseY + yStep / layers * layer;
            float layerAlpha = ringAlpha * (1.0F - (float) layer / layers * 0.3F);
            int layerOff = layer * 10;

            for (int deg = 0; deg < 360; deg += 5) {
                int idx = deg / 5;
                int col = waveRingColor(first, second, deg * 5 + layerOff, hurt, 0.75F);
                Vector4f vc = ArgbUtil.toVector4f(TargetEspGeometry.mulAlpha(col, layerAlpha));
                float x0 = rx + (float) (COS_TABLE[idx] * radius);
                float z0 = rz + (float) (SIN_TABLE[idx] * radius);
                float x1 = rx + (float) (COS_TABLE[idx + 1] * radius);
                float z1 = rz + (float) (SIN_TABLE[idx + 1] * radius);
                float dx = x1 - x0;
                float dz = z1 - z0;
                float len = Mth.sqrt(dx * dx + dz * dz);
                float nx = len == 0.0F ? thickness : -dz / len * thickness;
                float nz = len == 0.0F ? 0.0F : dx / len * thickness;
                TargetEspGeometry.putVertex(buffer, pose, x0 + nx, y, z0 + nz, 0.0F, 0.0F, vc);
                TargetEspGeometry.putVertex(buffer, pose, x1 + nx, y, z1 + nz, 0.0F, 1.0F, vc);
                TargetEspGeometry.putVertex(buffer, pose, x1 - nx, y, z1 - nz, 1.0F, 1.0F, vc);
                TargetEspGeometry.putVertex(buffer, pose, x0 - nx, y, z0 - nz, 1.0F, 0.0F, vc);
            }
        }

        for (int deg = 0; deg < 360; deg += 5) {
            int idx = deg / 5;
            int col0 = waveRingColor(first, second, deg * 20, hurt, 0.65F);
            int col1 = waveRingColor(first, second, (deg + 5) * 20, hurt, 0.65F);
            Vector4f v0 = ArgbUtil.toVector4f(TargetEspGeometry.mulAlpha(col0, ringAlpha));
            Vector4f v0Fade = ArgbUtil.toVector4f(TargetEspGeometry.mulAlpha(col0, 0.0F));
            Vector4f v1 = ArgbUtil.toVector4f(TargetEspGeometry.mulAlpha(col1, ringAlpha));
            Vector4f v1Fade = ArgbUtil.toVector4f(TargetEspGeometry.mulAlpha(col1, 0.0F));
            float x0 = rx + (float) (COS_TABLE[idx] * radius);
            float z0 = rz + (float) (SIN_TABLE[idx] * radius);
            float x1 = rx + (float) (COS_TABLE[idx + 1] * radius);
            float z1 = rz + (float) (SIN_TABLE[idx + 1] * radius);
            float topY = baseY + waveH;
            TargetEspGeometry.putVertex(buffer, pose, x0, baseY, z0, 0.0F, 0.0F, v0);
            TargetEspGeometry.putVertex(buffer, pose, x0, topY, z0, 0.0F, 1.0F, v0Fade);
            TargetEspGeometry.putVertex(buffer, pose, x1, topY, z1, 1.0F, 1.0F, v1Fade);
            TargetEspGeometry.putVertex(buffer, pose, x1, baseY, z1, 1.0F, 0.0F, v1);
        }

        TargetEspGeometry.drawUntextured(buffer, TargetEspGeometry.PIPELINE_RING_WAVE);
    }

    private static int waveRingColor(int first, int second, int offset, float hurt, float lightenInv) {
        int base = TargetEspGeometry.waveCycleColor(first, second, offset, false);
        int col = TargetEspGeometry.lerpWhite(base, 1.0F - lightenInv);
        if (hurt > 0.0F) {
            int hurtCol = ArgbUtil.hsbGradient(-3329486, -29556, offset, 4);
            col = ArgbUtil.lerpVec(col, hurtCol, hurt);
        }
        return col;
    }

    private static void renderJelly(TargetEspFrame frame, Vec3 targetPos, LivingEntity target, int color, float alpha) {
        BufferBuilder buffer = BufferPool.getInstance().begin(PrimitiveTopology.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
        Vec3 rel = targetPos.subtract(MC.gameRenderer.mainCamera().position());
        PoseStack ps = new PoseStack();
        ps.mulPose(frame.poseStack().last().pose());
        double animMs = TargetEspState.elapsed * 240.0;
        Quaternionf camRot = MC.gameRenderer.mainCamera().rotation();
        JellyShape.generate(target.getBbWidth(), target.getBbHeight(), animMs, alpha,
                TargetEspSettings.jellyParticleSize, TargetEspSettings.jellyLayers, (px, py, pz, size, aByte) -> {
                    if (aByte != 0) {
                        ps.pushPose();
                        ps.translate(rel.x + px, rel.y + py, rel.z + pz);
                        ps.rotate(camRot);
                        GlowQuadPipeline.emitQuad(buffer, ps.last().pose(), size, color & 16777215 | aByte << 24);
                        ps.popPose();
                    }
                });
        TargetEspGeometry.drawTextured(buffer, TargetEspGeometry.TEX_PRIVATE_GLOW, false,
                TargetEspSettings.jellyThroughWalls ? TargetEspGeometry.PIPELINE_PRIVATE_NO_DEPTH : TargetEspGeometry.PIPELINE_PRIVATE_DEPTH);
    }

    private static int computeJellyHurtColor(LivingEntity target, int baseColor, float dt, long nowMs) {
        if (TargetEspState.jellyHurtTargetId != target.getId()) {
            TargetEspState.jellyHurtTargetId = target.getId();
            TargetEspState.jellyLastHurtTime = target.hurtTime;
            TargetEspState.jellyHurtStartMs = 0L;
            TargetEspState.jellyHurtAnim = 0.0F;
        }
        if (target.hurtTime > TargetEspState.jellyLastHurtTime) {
            TargetEspState.jellyHurtStartMs = nowMs;
        }
        TargetEspState.jellyLastHurtTime = target.hurtTime;
        if (!TargetEspSettings.redOnHit) {
            TargetEspState.jellyHurtAnim = 0.0F;
            return baseColor;
        }
        float prog = Mth.clamp((float) (nowMs - TargetEspState.jellyHurtStartMs) / 260.0F, 0.0F, 1.0F);
        float targetAnim = 1.0F - TargetEspGeometry.easeOutCubic(prog);
        float lerp = 1.0F - (float) Math.pow(0.9, dt * 60.0F);
        TargetEspState.jellyHurtAnim = Mth.lerp(lerp, TargetEspState.jellyHurtAnim, targetAnim);
        return TargetEspState.jellyHurtAnim < 0.05F ? baseColor : ArgbUtil.lerpVec(baseColor, -52686, TargetEspState.jellyHurtAnim);
    }
}
