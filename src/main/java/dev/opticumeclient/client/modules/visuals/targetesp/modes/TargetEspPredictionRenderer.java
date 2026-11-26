package dev.opticumeclient.client.modules.visuals.targetesp.modes;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.renderpearl.api.commands.CommandEncoder;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.textures.FilterMode;
import dev.opticumeclient.client.modules.visuals.PredictionsModule;
import dev.opticumeclient.client.modules.visuals.targetesp.EspBloomPass;
import dev.opticumeclient.client.modules.visuals.targetesp.PipelineBuilder;
import dev.opticumeclient.client.modules.visuals.targetesp.TargetEspFrame;
import dev.opticumeclient.client.modules.visuals.targetesp.state.TargetEspGeometry;
import dev.opticumeclient.client.modules.visuals.targetesp.state.TargetEspState;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Renders 3D trajectory beams, landing rings, and pearl hoops for {@link PredictionsModule}.
 */
public final class TargetEspPredictionRenderer {
    private static final Minecraft MC = Minecraft.getInstance();

    private TargetEspPredictionRenderer() {
    }

    public static void renderPredictionVisuals(
            TargetEspFrame frame,
            List<List<Vec3>> worldPaths,
            List<Integer> pathColors,
            List<Vec3> landingCenters,
            List<Integer> landingColors,
            List<Vec3> pearlCenters,
            List<Integer> pearlColors,
            float beamWidth,
            boolean throughWalls
    ) {
        if (MC.gameRenderer == null || MC.gameRenderer.mainCamera() == null) {
            return;
        }
        Vec3 camPos = MC.gameRenderer.mainCamera().position();
        Matrix4f pose = frame.poseStack().last().pose();
        double timeSec = (System.currentTimeMillis() % 1000000L) / 1000.0;

        if (!worldPaths.isEmpty()) {
            float baseRadius = 0.026F * Math.max(0.35F, beamWidth);
            int primaryCol = pathColors.get(0);

            List<List<Vec3>> relPaths = new ArrayList<>(worldPaths.size());
            for (List<Vec3> path : worldPaths) {
                List<Vec3> relPath = new ArrayList<>(path.size());
                for (Vec3 p : path) {
                    relPath.add(p.subtract(camPos));
                }
                relPaths.add(relPath);
            }

            RenderTarget mainTarget = MC.gameRenderer.mainRenderTarget();
            if (mainTarget != null && mainTarget.getColorTextureView() != null && mainTarget.getDepthTextureView() != null) {
                TextureTarget bloomTarget = TargetEspState.getOrCreateBloomTarget(mainTarget.width, mainTarget.height);
                bloomTarget.copyDepthFrom(mainTarget);
                BufferBuilder bloomBuf = TargetEspGeometry.beginQuads();
                for (int i = 0; i < relPaths.size(); i++) {
                    List<Vec3> relPath = relPaths.get(i);
                    if (relPath.size() < 2) continue;
                    int col = pathColors.get(i);
                    float seed = (float) (timeSec * 2.5 + i * 1.7);
                    TargetEspGeometry.drawTube(bloomBuf, pose, relPath, 1.0F, baseRadius * 1.85F,
                            TargetEspGeometry.mulAlpha(col, 0.95F), seed + 1.1F, 0.0F);
                }
                TargetEspGeometry.drawToTarget(bloomBuf, TargetEspGeometry.PIPELINE_LIGHTNING, bloomTarget, true);
                EspBloomPass.renderSimple(bloomTarget, mainTarget, primaryCol, 4.0F, 1.25F, 1.0F);

                BufferBuilder coreBuf = TargetEspGeometry.beginQuads();
                for (int i = 0; i < relPaths.size(); i++) {
                    List<Vec3> relPath = relPaths.get(i);
                    if (relPath.size() < 2) continue;
                    int col = pathColors.get(i);
                    int brightCol = TargetEspGeometry.lerpWhite(col, 0.28F);
                    int hotCoreCol = TargetEspGeometry.lerpWhite(col, 0.62F);
                    float seed = (float) (timeSec * 2.5 + i * 1.7);
                    TargetEspGeometry.drawTube(coreBuf, pose, relPath, 1.0F, baseRadius * 1.15F,
                            TargetEspGeometry.mulAlpha(col, 0.95F), seed, 0.0F);
                    TargetEspGeometry.drawTube(coreBuf, pose, relPath, 1.0F, baseRadius * 0.55F,
                            TargetEspGeometry.mulAlpha(brightCol, 0.96F), seed + 1.5F, 0.0F);
                    TargetEspGeometry.drawTube(coreBuf, pose, relPath, 1.0F, baseRadius * 0.25F,
                            TargetEspGeometry.mulAlpha(hotCoreCol, 0.92F), seed + 2.2F, 0.0F);
                }
                TargetEspGeometry.drawUntextured(coreBuf, TargetEspGeometry.PIPELINE_LIGHTNING);

                CommandEncoder enc = RenderSystem.getDevice().createCommandEncoder();
                try (RenderPass pass = enc.createRenderPass(() -> "targetEspLightningCore", mainTarget.getColorTextureView(), Optional.empty())) {
                    pass.setPipeline(PipelineBuilder.compile(TargetEspGeometry.PIPELINE_LIGHTNING_CORE));
                    pass.setUniform("InSampler", bloomTarget.getColorTextureView(), RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
                    pass.draw(3, 1, 0, 0);
                }
            }
        }

        if (!landingCenters.isEmpty()) {
            Vec3 axisX = new Vec3(1.0, 0.0, 0.0);
            Vec3 axisZ = new Vec3(0.0, 0.0, 1.0);
            float ringRadius = 0.48F;
            double cometBaseAngle = timeSec * 4.8;

            BufferBuilder ringBuf = TargetEspGeometry.beginQuads();
            for (int i = 0; i < landingCenters.size(); i++) {
                Vec3 relCenter = landingCenters.get(i).subtract(camPos).add(0.0, 0.03, 0.0);
                int col = landingColors.get(i);
                int brightCol = TargetEspGeometry.lerpWhite(col, 0.48F);
                TargetEspGeometry.emitPlaneQuad(ringBuf, pose, relCenter, axisX, axisZ, ringRadius * 2.72F,
                        TargetEspGeometry.mulAlpha(col, 0.28F));
                TargetEspGeometry.emitPlaneQuad(ringBuf, pose, relCenter, axisX, axisZ, ringRadius * 2.66F,
                        TargetEspGeometry.mulAlpha(brightCol, 0.96F));
            }
            TargetEspGeometry.drawUntextured(ringBuf, throughWalls ? TargetEspGeometry.PIPELINE_RING_NO_DEPTH : TargetEspGeometry.PIPELINE_RING_DEPTH);

            BufferBuilder cometBuf = TargetEspGeometry.beginQuads();
            for (int i = 0; i < landingCenters.size(); i++) {
                Vec3 relCenter = landingCenters.get(i).subtract(camPos).add(0.0, 0.03, 0.0);
                int col = landingColors.get(i);
                for (int c = 0; c < 2; c++) {
                    double headAngle = cometBaseAngle + c * Math.PI + i * 0.9;
                    for (int t = 0; t < 13; t++) {
                        float fade = 1.0F - t / 13.0F;
                        double a = headAngle - t * 0.085;
                        Vec3 pt = relCenter.add(axisX.scale(Math.cos(a) * ringRadius)).add(axisZ.scale(Math.sin(a) * ringRadius));
                        float alpha = fade * fade * 0.55F;
                        float size = 0.065F + fade * 0.095F;
                        TargetEspGeometry.emitWorldBillboard(cometBuf, pose, pt.x, pt.y, pt.z, size,
                                TargetEspGeometry.mulAlpha(TargetEspGeometry.lerpWhite(col, 0.72F), alpha));
                    }
                }
            }
            TargetEspGeometry.drawAdditiveQuads(cometBuf, TargetEspGeometry.TEX_BLOOM_WORLD, false);
        }

        if (!pearlCenters.isEmpty()) {
            double tiltRad = Math.toRadians(24.0);
            BufferBuilder pearlRingBuf = TargetEspGeometry.beginQuads();
            for (int i = 0; i < pearlCenters.size(); i++) {
                Vec3 relPearl = pearlCenters.get(i).subtract(camPos);
                int col = pearlColors.get(i);
                int brightCol = TargetEspGeometry.lerpWhite(col, 0.55F);
                double spin = timeSec * 3.6 + i * 0.7;
                Vec3 normal = new Vec3(Math.sin(tiltRad) * Math.cos(spin), Math.cos(tiltRad), Math.sin(tiltRad) * Math.sin(spin));
                Vec3[] basis = TargetEspGeometry.orthonormalBasis(normal);
                float hoopR = 0.28F;
                TargetEspGeometry.emitPlaneQuad(pearlRingBuf, pose, relPearl, basis[0], basis[1], hoopR * 2.72F,
                        TargetEspGeometry.mulAlpha(col, 0.26F));
                TargetEspGeometry.emitPlaneQuad(pearlRingBuf, pose, relPearl, basis[0], basis[1], hoopR * 2.66F,
                        TargetEspGeometry.mulAlpha(brightCol, 0.94F));
            }
            TargetEspGeometry.drawUntextured(pearlRingBuf, throughWalls ? TargetEspGeometry.PIPELINE_RING_NO_DEPTH : TargetEspGeometry.PIPELINE_RING_DEPTH);

            BufferBuilder pearlBloomBuf = TargetEspGeometry.beginQuads();
            for (int i = 0; i < pearlCenters.size(); i++) {
                Vec3 relPearl = pearlCenters.get(i).subtract(camPos);
                int col = pearlColors.get(i);
                int brightCol = TargetEspGeometry.lerpWhite(col, 0.55F);
                TargetEspGeometry.emitWorldBillboard(pearlBloomBuf, pose, relPearl.x, relPearl.y, relPearl.z,
                        0.52F, TargetEspGeometry.mulAlpha(col, 0.55F));
                TargetEspGeometry.emitWorldBillboard(pearlBloomBuf, pose, relPearl.x, relPearl.y, relPearl.z,
                        0.24F, TargetEspGeometry.mulAlpha(brightCol, 0.92F));
            }
            TargetEspGeometry.drawAdditiveQuads(pearlBloomBuf, TargetEspGeometry.TEX_BLOOM_WORLD, false);
        }
    }
}
