package dev.opticumeclient.client.modules.visuals.targetesp.state;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.systems.RenderSystem.AutoStorageIndexBuffer;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.MeshData.DrawState;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.commands.CommandEncoder;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.pipeline.BlendFunction;
import com.mojang.renderpearl.api.pipeline.CompareOp;
import com.mojang.renderpearl.api.pipeline.IndexType;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.pipeline.UniformType;
import com.mojang.renderpearl.api.textures.FilterMode;
import dev.opticumeclient.client.modules.visuals.targetesp.ArgbUtil;
import dev.opticumeclient.client.modules.visuals.targetesp.BufferPool;
import dev.opticumeclient.client.modules.visuals.targetesp.EspBloomPass;
import dev.opticumeclient.client.modules.visuals.targetesp.EspResources;
import dev.opticumeclient.client.modules.visuals.targetesp.GlowDistortionPass;
import dev.opticumeclient.client.modules.visuals.targetesp.GlowQuadPipeline;
import dev.opticumeclient.client.modules.visuals.targetesp.PipelineBuilder;
import dev.opticumeclient.client.modules.visuals.targetesp.SurfaceLightingPass;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector4f;

import java.util.List;
import java.util.Optional;
import java.util.OptionalDouble;

/**
 * Shared textures, RenderPipelines, mesh builders, and math/color utilities for TargetESP renderers.
 */
public final class TargetEspGeometry {
    private static final Minecraft MC = Minecraft.getInstance();

    public static final Identifier TEX_TARGET = Identifier.fromNamespaceAndPath("opticumeclient", "targetesp/icons/world_render/target.png");
    public static final Identifier TEX_TARGET1 = Identifier.fromNamespaceAndPath("opticumeclient", "targetesp/icons/world_render/target1.png");
    public static final Identifier TEX_FIREPART2 = Identifier.fromNamespaceAndPath("opticumeclient", "targetesp/icons/world_render/firepart2.png");
    public static final Identifier TEX_ZENITH_GHOST = Identifier.fromNamespaceAndPath("opticumeclient", "targetesp/textures/targetesp/zenith_ghost.png");
    public static final Identifier TEX_BLOOM_WORLD = Identifier.fromNamespaceAndPath("opticumeclient", "targetesp/icons/world_render/bloom.png");
    public static final Identifier TEX_BLOOM_PARTICLE = Identifier.fromNamespaceAndPath("opticumeclient", "targetesp/images/particles/bloom.png");
    public static final Identifier TEX_GLOW = Identifier.fromNamespaceAndPath("opticumeclient", "targetesp/images/targetesp/glow.png");
    public static final Identifier TEX_PRIVATE_GLOW = EspResources.image("private/glow");

    public static final RenderPipeline PIPELINE_TARGET_ESP = PipelineBuilder.create(PipelineBuilder.PROJECTION_SNIPPET)
            .location("opticumeclient/target_esp")
            .vertexShader(EspResources.shader("dead_chams"))
            .fragmentShader(EspResources.shader("dead_chams"))
            .depthTest(CompareOp.ALWAYS_PASS)
            .writeDepth(false)
            .cull(false)
            .blend(BlendFunction.ADDITIVE)
            .vertexFormat(DefaultVertexFormat.POSITION_TEX_COLOR, PrimitiveTopology.QUADS)
            .sampler("Sampler0")
            .build();
    public static final RenderPipeline PIPELINE_GHOST_NO_DEPTH = PipelineBuilder.create(PipelineBuilder.PROJECTION_SNIPPET)
            .location("opticumeclient/target_esp_ghost_no_depth")
            .vertexShader(EspResources.shader("zenith_target_esp"))
            .fragmentShader(EspResources.shader("zenith_target_esp"))
            .depthTest(CompareOp.ALWAYS_PASS)
            .writeDepth(false)
            .cull(true)
            .blend(BlendFunction.ADDITIVE)
            .vertexFormat(DefaultVertexFormat.POSITION_TEX_COLOR, PrimitiveTopology.QUADS)
            .sampler("Sampler0")
            .build();
    public static final RenderPipeline PIPELINE_GHOST_DEPTH = PipelineBuilder.create(PipelineBuilder.PROJECTION_SNIPPET)
            .location("opticumeclient/target_esp_ghost_depth")
            .vertexShader(EspResources.shader("zenith_target_esp"))
            .fragmentShader(EspResources.shader("zenith_target_esp"))
            .depthTest(CompareOp.GREATER_THAN_OR_EQUAL)
            .writeDepth(false)
            .cull(true)
            .blend(BlendFunction.ADDITIVE)
            .vertexFormat(DefaultVertexFormat.POSITION_TEX_COLOR, PrimitiveTopology.QUADS)
            .sampler("Sampler0")
            .build();
    public static final RenderPipeline PIPELINE_CRYSTAL_DEPTH = PipelineBuilder.create(PipelineBuilder.PROJECTION_SNIPPET)
            .location("opticumeclient/target_esp_crystal_color")
            .vertexShader(EspResources.shader("target_esp_crystal"))
            .fragmentShader(EspResources.shader("target_esp_crystal"))
            .depthTest(CompareOp.GREATER_THAN_OR_EQUAL)
            .writeDepth(false)
            .cull(true)
            .blend(BlendFunction.TRANSLUCENT)
            .vertexFormat(DefaultVertexFormat.POSITION_TEX_COLOR, PrimitiveTopology.QUADS)
            .build();
    public static final RenderPipeline PIPELINE_CRYSTAL_NO_DEPTH = PipelineBuilder.create(PipelineBuilder.PROJECTION_SNIPPET)
            .location("opticumeclient/target_esp_crystal_color_no_depth")
            .vertexShader(EspResources.shader("target_esp_crystal"))
            .fragmentShader(EspResources.shader("target_esp_crystal"))
            .depthTest(CompareOp.ALWAYS_PASS)
            .writeDepth(false)
            .cull(true)
            .blend(BlendFunction.TRANSLUCENT)
            .vertexFormat(DefaultVertexFormat.POSITION_TEX_COLOR, PrimitiveTopology.QUADS)
            .build();
    public static final RenderPipeline PIPELINE_CRYSTAL_GLOW_DEPTH = PipelineBuilder.create(PipelineBuilder.PROJECTION_SNIPPET)
            .location("opticumeclient/target_esp_crystal_glow_depth")
            .vertexShader(EspResources.shader("dead_chams"))
            .fragmentShader(EspResources.shader("dead_chams"))
            .depthTest(CompareOp.GREATER_THAN_OR_EQUAL)
            .writeDepth(false)
            .cull(false)
            .blend(BlendFunction.ADDITIVE)
            .vertexFormat(DefaultVertexFormat.POSITION_TEX_COLOR, PrimitiveTopology.QUADS)
            .sampler("Sampler0")
            .build();
    public static final RenderPipeline PIPELINE_ORBIT_CRYSTAL_DEPTH = PipelineBuilder.create(PipelineBuilder.PROJECTION_SNIPPET)
            .location("opticumeclient/target_esp_orbit_crystal_depth")
            .vertexShader(EspResources.shader("target_esp_crystal"))
            .fragmentShader(EspResources.shader("target_esp_crystal"))
            .depthTest(CompareOp.GREATER_THAN_OR_EQUAL)
            .writeDepth(false)
            .cull(false)
            .blend(BlendFunction.LIGHTNING)
            .vertexFormat(DefaultVertexFormat.POSITION_TEX_COLOR, PrimitiveTopology.TRIANGLES)
            .build();
    public static final RenderPipeline PIPELINE_ORBIT_CRYSTAL_NO_DEPTH = PipelineBuilder.create(PipelineBuilder.PROJECTION_SNIPPET)
            .location("opticumeclient/target_esp_orbit_crystal_no_depth")
            .vertexShader(EspResources.shader("target_esp_crystal"))
            .fragmentShader(EspResources.shader("target_esp_crystal"))
            .depthTest(CompareOp.ALWAYS_PASS)
            .writeDepth(false)
            .cull(false)
            .blend(BlendFunction.LIGHTNING)
            .vertexFormat(DefaultVertexFormat.POSITION_TEX_COLOR, PrimitiveTopology.TRIANGLES)
            .build();
    public static final RenderPipeline PIPELINE_ORBIT_GLOW_DEPTH = PipelineBuilder.create(PipelineBuilder.PROJECTION_SNIPPET)
            .location("opticumeclient/target_esp_orbit_glow_depth")
            .vertexShader(EspResources.shader("target_esp_orbit_glow"))
            .fragmentShader(EspResources.shader("target_esp_orbit_glow"))
            .depthTest(CompareOp.GREATER_THAN_OR_EQUAL)
            .writeDepth(false)
            .cull(false)
            .blend(BlendFunction.LIGHTNING)
            .vertexFormat(DefaultVertexFormat.POSITION_TEX_COLOR, PrimitiveTopology.QUADS)
            .sampler("Sampler0")
            .build();
    public static final RenderPipeline PIPELINE_ORBIT_GLOW_NO_DEPTH = PipelineBuilder.create(PipelineBuilder.PROJECTION_SNIPPET)
            .location("opticumeclient/target_esp_orbit_glow_no_depth")
            .vertexShader(EspResources.shader("target_esp_orbit_glow"))
            .fragmentShader(EspResources.shader("target_esp_orbit_glow"))
            .depthTest(CompareOp.ALWAYS_PASS)
            .writeDepth(false)
            .cull(false)
            .blend(BlendFunction.LIGHTNING)
            .vertexFormat(DefaultVertexFormat.POSITION_TEX_COLOR, PrimitiveTopology.QUADS)
            .sampler("Sampler0")
            .build();
    public static final RenderPipeline PIPELINE_RING_NO_DEPTH = PipelineBuilder.create(PipelineBuilder.PROJECTION_SNIPPET)
            .location("opticumeclient/target_esp_ring")
            .vertexShader(EspResources.shader("target_esp_ring"))
            .fragmentShader(EspResources.shader("target_esp_ring"))
            .depthTest(CompareOp.ALWAYS_PASS)
            .writeDepth(false)
            .cull(false)
            .blend(BlendFunction.ADDITIVE)
            .vertexFormat(DefaultVertexFormat.POSITION_TEX_COLOR, PrimitiveTopology.QUADS)
            .build();
    public static final RenderPipeline PIPELINE_RING_DEPTH = PipelineBuilder.create(PipelineBuilder.PROJECTION_SNIPPET)
            .location("opticumeclient/target_esp_hoop")
            .vertexShader(EspResources.shader("target_esp_ring"))
            .fragmentShader(EspResources.shader("target_esp_ring"))
            .depthTest(CompareOp.GREATER_THAN_OR_EQUAL)
            .writeDepth(false)
            .cull(false)
            .blend(BlendFunction.ADDITIVE)
            .vertexFormat(DefaultVertexFormat.POSITION_TEX_COLOR, PrimitiveTopology.QUADS)
            .build();
    public static final RenderPipeline PIPELINE_RING_WAVE = PipelineBuilder.create(PipelineBuilder.PROJECTION_SNIPPET)
            .location("opticumeclient/target_esp_ring_wave")
            .vertexShader(EspResources.shader("target_esp_cube"))
            .fragmentShader(EspResources.shader("target_esp_cube"))
            .depthTest(CompareOp.ALWAYS_PASS)
            .writeDepth(false)
            .cull(false)
            .blend(BlendFunction.OVERLAY)
            .vertexFormat(DefaultVertexFormat.POSITION_TEX_COLOR, PrimitiveTopology.QUADS)
            .build();
    public static final RenderPipeline PIPELINE_LIGHTNING_ARC = PipelineBuilder.create(PipelineBuilder.PROJECTION_SNIPPET)
            .location("opticumeclient/target_esp_lightning_arc")
            .depthBias(1.0F, 1.0F)
            .vertexShader(EspResources.shader("dead_chams"))
            .fragmentShader(EspResources.shader("dead_chams"))
            .depthTest(CompareOp.GREATER_THAN_OR_EQUAL)
            .writeDepth(false)
            .cull(false)
            .blend(BlendFunction.ADDITIVE)
            .vertexFormat(DefaultVertexFormat.POSITION_TEX_COLOR, PrimitiveTopology.QUADS)
            .sampler("Sampler0")
            .build();
    public static final RenderPipeline PIPELINE_LIGHTNING = PipelineBuilder.create(PipelineBuilder.PROJECTION_SNIPPET)
            .location("opticumeclient/target_esp_lightning")
            .vertexShader(EspResources.shader("target_esp_lightning"))
            .fragmentShader(EspResources.shader("target_esp_lightning"))
            .depthTest(CompareOp.GREATER_THAN_OR_EQUAL)
            .writeDepth(false)
            .cull(false)
            .blend(BlendFunction.ADDITIVE)
            .vertexFormat(DefaultVertexFormat.POSITION_TEX_COLOR, PrimitiveTopology.QUADS)
            .build();
    public static final RenderPipeline PIPELINE_LIGHTNING_CORE = PipelineBuilder.create()
            .location("opticumeclient/target_esp_lightning_core")
            .vertexShader(EspResources.shader("target_fullscreen"))
            .fragmentShader(EspResources.shader("target_esp_lightning_core"))
            .depthTest(CompareOp.ALWAYS_PASS)
            .writeDepth(false)
            .cull(false)
            .blend(BlendFunction.TRANSLUCENT)
            .vertexFormat(PipelineBuilder.EMPTY_VERTEX_FORMAT, PrimitiveTopology.TRIANGLES)
            .sampler("InSampler")
            .build();
    public static final RenderPipeline PIPELINE_PENTAGRAM = PipelineBuilder.create(PipelineBuilder.PROJECTION_SNIPPET)
            .location("opticumeclient/target_esp_pentagram")
            .uniform("Globals", UniformType.UNIFORM_BUFFER)
            .vertexShader(EspResources.shader("target_esp_pentagram"))
            .fragmentShader(EspResources.shader("target_esp_pentagram"))
            .depthTest(CompareOp.ALWAYS_PASS)
            .writeDepth(false)
            .cull(false)
            .blend(BlendFunction.ADDITIVE)
            .vertexFormat(DefaultVertexFormat.POSITION_TEX_COLOR, PrimitiveTopology.QUADS)
            .build();
    public static final RenderPipeline PIPELINE_PRIVATE_DEPTH = GlowQuadPipeline.createPipeline("opticumeclient/target_esp_private_depth", CompareOp.GREATER_THAN_OR_EQUAL);
    public static final RenderPipeline PIPELINE_PRIVATE_NO_DEPTH = GlowQuadPipeline.createPipeline("opticumeclient/target_esp_private_no_depth", CompareOp.ALWAYS_PASS);

    private TargetEspGeometry() {
    }

    public static BufferBuilder beginQuads() {
        return BufferPool.getInstance().begin(PrimitiveTopology.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
    }

    public static BufferBuilder beginTriangles() {
        return BufferPool.getInstance().begin(PrimitiveTopology.TRIANGLES, DefaultVertexFormat.POSITION_TEX_COLOR);
    }

    public static void putVertex(BufferBuilder buffer, Matrix4f pose, float x, float y, float z, float u, float v, Vector4f color) {
        buffer.addVertex(pose, x, y, z).setUv(u, v).setColor(color.x, color.y, color.z, color.w);
    }

    public static void putQuadVertex(BufferBuilder buffer, Matrix4f pose, float x, float y, float z, float u, float v, int color) {
        putVertex(buffer, pose, x, y, z, u, v, ArgbUtil.toVector4f(color));
    }

    public static RenderPipeline crystalPipeline() {
        return TargetEspSettings.crystalsThroughWalls ? PIPELINE_CRYSTAL_NO_DEPTH : PIPELINE_CRYSTAL_DEPTH;
    }

    public static RenderPipeline crystalGlowPipeline() {
        return TargetEspSettings.crystalsThroughWalls ? PIPELINE_TARGET_ESP : PIPELINE_CRYSTAL_GLOW_DEPTH;
    }

    public static RenderPipeline orbitCrystalPipeline() {
        return TargetEspSettings.crystalsThroughWalls ? PIPELINE_ORBIT_CRYSTAL_NO_DEPTH : PIPELINE_ORBIT_CRYSTAL_DEPTH;
    }

    public static RenderPipeline orbitGlowPipeline() {
        return TargetEspSettings.crystalsThroughWalls ? PIPELINE_ORBIT_GLOW_NO_DEPTH : PIPELINE_ORBIT_GLOW_DEPTH;
    }

    public static void drawAdditiveQuads(BufferBuilder buffer, Identifier texture, boolean distort) {
        drawTextured(buffer, texture, distort, PIPELINE_TARGET_ESP);
    }

    public static void drawGhostQuads(BufferBuilder buffer, Identifier texture) {
        drawTextured(buffer, texture, false, TargetEspSettings.ghostThroughWalls ? PIPELINE_GHOST_NO_DEPTH : PIPELINE_GHOST_DEPTH);
    }

    public static void drawUntextured(BufferBuilder buffer, RenderPipeline pipeline) {
        drawUntextured(buffer, pipeline, false);
    }

    public static void drawTextured(BufferBuilder buffer, Identifier texture, boolean distort, RenderPipeline pipeline) {
        MeshData mesh = buffer.build();
        if (mesh != null) {
            GpuBuffer vbo = null;
            try {
                DrawState drawState = mesh.drawState();
                int indexCount = drawState.indexCount();
                AutoStorageIndexBuffer seq = RenderSystem.getSequentialBuffer(drawState.primitiveTopology());
                GpuBuffer ibo = seq.getBuffer(indexCount);
                IndexType indexType = seq.type();
                vbo = RenderSystem.getDevice().createBuffer(() -> "targetEspVertices", 32, mesh.vertexBuffer());
                if (distort && TargetEspSettings.distortionEnabled) {
                    GlowDistortionPass.INSTANCE.renderQuads(vbo, ibo, indexType, indexCount, TargetEspSettings.distortionStrength);
                }

                RenderTarget mainTarget = MC.gameRenderer.mainRenderTarget();
                if (mainTarget == null || mainTarget.getColorTextureView() == null || mainTarget.getDepthTextureView() == null) {
                    return;
                }
                CommandEncoder encoder = RenderSystem.getDevice().createCommandEncoder();
                AbstractTexture tex = MC.getTextureManager().getTexture(texture);
                try (RenderPass pass = encoder.createRenderPass(
                        () -> "targetEsp", mainTarget.getColorTextureView(), Optional.empty(), mainTarget.getDepthTextureView(), OptionalDouble.empty())) {
                    RenderSystem.bindDefaultUniforms(pass);
                    pass.setPipeline(PipelineBuilder.compile(pipeline));
                    pass.setUniform("Sampler0", tex.getTextureView(), tex.getSampler());
                    pass.setVertexBuffer(0, vbo.slice());
                    pass.setIndexBuffer(ibo, indexType);
                    pass.drawIndexed(indexCount, 1, 0, 0, 0);
                }
            } finally {
                if (vbo != null) vbo.close();
                mesh.close();
            }
        }
    }

    public static void drawUntextured(BufferBuilder buffer, RenderPipeline pipeline, boolean distort) {
        MeshData mesh = buffer.build();
        if (mesh != null) {
            GpuBuffer vbo = null;
            try {
                DrawState drawState = mesh.drawState();
                int indexCount = drawState.indexCount();
                AutoStorageIndexBuffer seq = RenderSystem.getSequentialBuffer(drawState.primitiveTopology());
                GpuBuffer ibo = seq.getBuffer(indexCount);
                IndexType indexType = seq.type();
                vbo = RenderSystem.getDevice().createBuffer(() -> "targetEspColorVertices", 32, mesh.vertexBuffer());
                if (distort && TargetEspSettings.distortionEnabled) {
                    GlowDistortionPass.INSTANCE.renderQuads(vbo, ibo, indexType, indexCount, TargetEspSettings.distortionStrength);
                }

                RenderTarget mainTarget = MC.gameRenderer.mainRenderTarget();
                if (mainTarget == null || mainTarget.getColorTextureView() == null || mainTarget.getDepthTextureView() == null) {
                    return;
                }
                CommandEncoder encoder = RenderSystem.getDevice().createCommandEncoder();
                try (RenderPass pass = encoder.createRenderPass(
                        () -> "targetEspColor", mainTarget.getColorTextureView(), Optional.empty(), mainTarget.getDepthTextureView(), OptionalDouble.empty())) {
                    RenderSystem.bindDefaultUniforms(pass);
                    pass.setPipeline(PipelineBuilder.compile(pipeline));
                    pass.setVertexBuffer(0, vbo.slice());
                    pass.setIndexBuffer(ibo, indexType);
                    pass.drawIndexed(indexCount, 1, 0, 0, 0);
                }
            } finally {
                if (vbo != null) vbo.close();
                mesh.close();
            }
        }
    }

    public static void drawToTarget(BufferBuilder buffer, RenderPipeline pipeline, RenderTarget target, boolean clear) {
        MeshData mesh = buffer.build();
        if (mesh != null) {
            GpuBuffer vbo = null;
            try {
                DrawState drawState = mesh.drawState();
                int indexCount = drawState.indexCount();
                AutoStorageIndexBuffer seq = RenderSystem.getSequentialBuffer(drawState.primitiveTopology());
                GpuBuffer ibo = seq.getBuffer(indexCount);
                IndexType indexType = seq.type();
                vbo = RenderSystem.getDevice().createBuffer(() -> "targetEspMaskVertices", 32, mesh.vertexBuffer());
                CommandEncoder encoder = RenderSystem.getDevice().createCommandEncoder();
                try (RenderPass pass = encoder.createRenderPass(
                        () -> "targetEspMask",
                        target.getColorTextureView(),
                        clear ? Optional.of(new Vector4f(0.0F)) : Optional.empty(),
                        target.getDepthTextureView(),
                        OptionalDouble.empty())) {
                    RenderSystem.bindDefaultUniforms(pass);
                    pass.setPipeline(PipelineBuilder.compile(pipeline));
                    pass.setVertexBuffer(0, vbo.slice());
                    pass.setIndexBuffer(ibo, indexType);
                    pass.drawIndexed(indexCount, 1, 0, 0, 0);
                }
            } finally {
                if (vbo != null) vbo.close();
                mesh.close();
            }
        }
    }

    public static void renderLightningCoreBloom(BufferBuilder coreBuf, BufferBuilder maskBuf, RenderPipeline pipeline, int color) {
        RenderTarget mainTarget = MC.gameRenderer.mainRenderTarget();
        if (mainTarget != null && mainTarget.getColorTextureView() != null && mainTarget.getDepthTextureView() != null) {
            TextureTarget bloomTarget = TargetEspState.getOrCreateBloomTarget(mainTarget.width, mainTarget.height);
            bloomTarget.copyDepthFrom(mainTarget);
            drawToTarget(maskBuf, pipeline, bloomTarget, true);
            EspBloomPass.renderSimple(bloomTarget, mainTarget, color, 4.0F, 1.25F, 1.0F);
            drawUntextured(coreBuf, pipeline);
            CommandEncoder encoder = RenderSystem.getDevice().createCommandEncoder();
            try (RenderPass pass = encoder.createRenderPass(() -> "targetEspLightningCore", mainTarget.getColorTextureView(), Optional.empty())) {
                pass.setPipeline(PipelineBuilder.compile(PIPELINE_LIGHTNING_CORE));
                pass.setUniform("InSampler", bloomTarget.getColorTextureView(), RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
                pass.draw(3, 1, 0, 0);
            }
        }
    }

    public static void emitLightBillboard(BufferBuilder buffer, Matrix4f pose, float size, int color) {
        SurfaceLightingPass.addLight(pose, 0.0F, 0.0F, 0.0F, size, color);
        Vector4f c = ArgbUtil.toVector4f(color);
        float h = size * 0.5F;
        putVertex(buffer, pose, -h, -h, 0.0F, 0.0F, 1.0F, c);
        putVertex(buffer, pose, -h, h, 0.0F, 0.0F, 0.0F, c);
        putVertex(buffer, pose, h, h, 0.0F, 1.0F, 0.0F, c);
        putVertex(buffer, pose, h, -h, 0.0F, 1.0F, 1.0F, c);
    }

    public static void emitCenteredLightBillboard(BufferBuilder buffer, Matrix4f pose, float halfSize, int color) {
        SurfaceLightingPass.addLight(pose, 0.0F, 0.0F, 0.0F, halfSize * 2.0F, color);
        Vector4f c = ArgbUtil.toVector4f(color);
        putVertex(buffer, pose, -halfSize, -halfSize, 0.0F, 1.0F, 1.0F, c);
        putVertex(buffer, pose, halfSize, -halfSize, 0.0F, 0.0F, 1.0F, c);
        putVertex(buffer, pose, halfSize, halfSize, 0.0F, 0.0F, 0.0F, c);
        putVertex(buffer, pose, -halfSize, halfSize, 0.0F, 1.0F, 0.0F, c);
    }

    public static void emitWorldBillboard(BufferBuilder buffer, Matrix4f basePose, double x, double y, double z, float size, int color) {
        PoseStack ps = new PoseStack();
        ps.mulPose(basePose);
        ps.translate(x, y, z);
        ps.rotate(MC.gameRenderer.mainCamera().rotation());
        emitLightBillboard(buffer, ps.last().pose(), size, color);
    }

    public static void emitPoseBillboard(BufferBuilder buffer, PoseStack ps, double x, double y, double z, float size, int color) {
        ps.pushPose();
        ps.translate(x, y, z);
        ps.rotate(MC.gameRenderer.mainCamera().rotation());
        emitLightBillboard(buffer, ps.last().pose(), size, color);
        ps.popPose();
    }

    public static void emitPlaneQuad(BufferBuilder buffer, Matrix4f pose, Vec3 center, Vec3 axisX, Vec3 axisY, float size, int color) {
        Vector4f c = ArgbUtil.toVector4f(color);
        float h = size * 0.5F;
        Vec3 p0 = center.subtract(axisX.scale(h)).subtract(axisY.scale(h));
        Vec3 p1 = center.subtract(axisX.scale(h)).add(axisY.scale(h));
        Vec3 p2 = center.add(axisX.scale(h)).add(axisY.scale(h));
        Vec3 p3 = center.add(axisX.scale(h)).subtract(axisY.scale(h));
        putVertex(buffer, pose, (float) p0.x, (float) p0.y, (float) p0.z, 0.0F, 0.0F, c);
        putVertex(buffer, pose, (float) p1.x, (float) p1.y, (float) p1.z, 0.0F, 1.0F, c);
        putVertex(buffer, pose, (float) p2.x, (float) p2.y, (float) p2.z, 1.0F, 1.0F, c);
        putVertex(buffer, pose, (float) p3.x, (float) p3.y, (float) p3.z, 1.0F, 0.0F, c);
    }

    public static void drawTube(BufferBuilder buffer, Matrix4f pose, List<Vec3> path, float revealFrac, float radius, int color, float seed, float dissolve) {
        int segs = path.size() - 1;
        if (segs <= 0 || revealFrac <= 0.0F || radius <= 1.0E-4F) {
            return;
        }
        float maxSeg = revealFrac * segs;
        for (int i = 0; i < segs && maxSeg > i; i++) {
            float segFrac = Mth.clamp(maxSeg - i, 0.0F, 1.0F);
            float h = hash01(i + 1, seed);
            float vis = 1.0F - smoothstep(Mth.clamp((dissolve - h * 0.75F) / 0.28F, 0.0F, 1.0F));
            if (vis <= 0.01F) continue;

            Vec3 a = path.get(i);
            Vec3 b = path.get(i + 1);
            Vec3 end = segFrac < 1.0F ? a.lerp(b, segFrac) : b;
            Vec3 dir = end.subtract(a);
            if (dir.lengthSqr() < 1.0E-8) continue;

            dir = dir.normalize();
            Vec3 up = Math.abs(dir.y) < 0.88 ? new Vec3(0.0, 1.0, 0.0) : new Vec3(1.0, 0.0, 0.0);
            Vec3 side = dir.cross(up);
            if (side.lengthSqr() < 1.0E-8) side = new Vec3(0.0, 0.0, 1.0);
            side = side.normalize();
            Vec3 binorm = dir.cross(side).normalize();

            if (i > 0) a = a.subtract(dir.scale(radius * 0.45));
            if (segFrac >= 1.0F && i < segs - 1) end = end.add(dir.scale(radius * 0.45));

            float t = (i + segFrac * 0.5F) / segs;
            float taper = Mth.lerp(t, 1.18F, 0.52F);
            float tipBoost = segFrac < 1.0F ? 1.18F : 1.0F;
            float r0 = radius * taper * tipBoost;
            float r1 = r0 * Mth.lerp(segFrac, 1.0F, 0.72F);
            float alpha = (1.0F - t * 0.12F) * (0.88F + h * 0.12F) * vis;
            int col = mulAlpha(color, alpha);

            final int sides = 6;
            for (int s = 0; s < sides; s++) {
                double a0 = (Math.PI * 2) * s / sides;
                double a1 = (Math.PI * 2) * (s + 1) / sides;
                Vec3 p0 = a.add(side.scale(Math.cos(a0) * r0)).add(binorm.scale(Math.sin(a0) * r0));
                Vec3 p1 = a.add(side.scale(Math.cos(a1) * r0)).add(binorm.scale(Math.sin(a1) * r0));
                Vec3 p2 = end.add(side.scale(Math.cos(a0) * r1)).add(binorm.scale(Math.sin(a0) * r1));
                Vec3 p3 = end.add(side.scale(Math.cos(a1) * r1)).add(binorm.scale(Math.sin(a1) * r1));
                putQuadVertex(buffer, pose, (float) p0.x, (float) p0.y, (float) p0.z, 0.0F, (float) s / sides, col);
                putQuadVertex(buffer, pose, (float) p1.x, (float) p1.y, (float) p1.z, 0.0F, (s + 1.0F) / sides, col);
                putQuadVertex(buffer, pose, (float) p3.x, (float) p3.y, (float) p3.z, segFrac, (s + 1.0F) / sides, col);
                putQuadVertex(buffer, pose, (float) p2.x, (float) p2.y, (float) p2.z, segFrac, (float) s / sides, col);
            }
        }
    }

    public static void drawRibbon(BufferBuilder buffer, Matrix4f pose, List<Vec3> path, float width, int color) {
        if (path.size() < 2 || width <= 1.0E-4F) return;
        Vec3 origin = Vec3.ZERO;
        Vec3[] segNorms = new Vec3[path.size() - 1];
        for (int i = 0; i < path.size() - 1; i++) {
            Vec3 p0 = path.get(i);
            Vec3 p1 = path.get(i + 1);
            Vec3 dir = p1.subtract(p0);
            if (dir.lengthSqr() < 1.0E-10) {
                segNorms[i] = i > 0 ? segNorms[i - 1] : new Vec3(1.0, 0.0, 0.0);
            } else {
                dir = dir.normalize();
                Vec3 mid = p0.add(p1).scale(0.5);
                Vec3 view = origin.subtract(mid);
                if (view.lengthSqr() < 1.0E-8) view = new Vec3(0.0, 0.0, 1.0);
                Vec3 n = dir.cross(view.normalize());
                if (n.lengthSqr() < 1.0E-8) {
                    n = dir.cross(new Vec3(0.0, 1.0, 0.0));
                    if (n.lengthSqr() < 1.0E-8) n = new Vec3(1.0, 0.0, 0.0);
                }
                n = n.normalize();
                if (i > 0 && n.dot(segNorms[i - 1]) < 0.0) n = n.scale(-1.0);
                segNorms[i] = n;
            }
        }

        Vec3[] offsets = new Vec3[path.size()];
        for (int i = 0; i < path.size(); i++) {
            Vec3 avg;
            if (i == 0) avg = segNorms[0];
            else if (i == path.size() - 1) avg = segNorms[segNorms.length - 1];
            else {
                avg = segNorms[i - 1].add(segNorms[i]);
                avg = avg.lengthSqr() < 1.0E-8 ? segNorms[i - 1] : avg.normalize();
            }
            float t = (float) i / Math.max(1, path.size() - 1);
            float taper = 0.72F + 0.28F * (float) Math.sin(Math.PI * Math.pow(t, 0.75));
            offsets[i] = avg.scale(width * taper);
        }

        for (int i = 0; i < path.size() - 1; i++) {
            Vec3 p0 = path.get(i);
            Vec3 p1 = path.get(i + 1);
            Vec3 a0 = p0.subtract(offsets[i]);
            Vec3 b0 = p0.add(offsets[i]);
            Vec3 a1 = p1.subtract(offsets[i + 1]);
            Vec3 b1 = p1.add(offsets[i + 1]);
            putQuadVertex(buffer, pose, (float) a0.x, (float) a0.y, (float) a0.z, 0.0F, 0.5F, color);
            putQuadVertex(buffer, pose, (float) b0.x, (float) b0.y, (float) b0.z, 1.0F, 0.5F, color);
            putQuadVertex(buffer, pose, (float) b1.x, (float) b1.y, (float) b1.z, 1.0F, 0.5F, color);
            putQuadVertex(buffer, pose, (float) a1.x, (float) a1.y, (float) a1.z, 0.0F, 0.5F, color);
        }
    }

    private static boolean isValidVec(Vec3 v) {
        return v != null && Double.isFinite(v.x) && Double.isFinite(v.y) && Double.isFinite(v.z);
    }

    public static Vec3[] orthonormalBasis(Vec3 normal) {
        if (!isValidVec(normal)) {
            return new Vec3[]{new Vec3(1.0, 0.0, 0.0), new Vec3(0.0, 1.0, 0.0)};
        }
        double lenSq = normal.lengthSqr();
        if (!Double.isFinite(lenSq) || lenSq < 1.0E-12) {
            return new Vec3[]{new Vec3(1.0, 0.0, 0.0), new Vec3(0.0, 1.0, 0.0)};
        }
        Vec3 n = normal.scale(1.0 / Math.sqrt(lenSq));
        Vec3 up = Math.abs(n.y) > 0.98 ? new Vec3(1.0, 0.0, 0.0) : new Vec3(0.0, 1.0, 0.0);
        Vec3 uRaw = up.cross(n);
        double uLenSq = uRaw.lengthSqr();
        if (!Double.isFinite(uLenSq) || uLenSq < 1.0E-12) {
            return new Vec3[]{new Vec3(1.0, 0.0, 0.0), new Vec3(0.0, 1.0, 0.0)};
        }
        Vec3 u = uRaw.scale(1.0 / Math.sqrt(uLenSq));
        Vec3 vRaw = n.cross(u);
        double vLenSq = vRaw.lengthSqr();
        if (!Double.isFinite(vLenSq) || vLenSq < 1.0E-12) {
            return new Vec3[]{new Vec3(1.0, 0.0, 0.0), new Vec3(0.0, 1.0, 0.0)};
        }
        Vec3 v = vRaw.scale(1.0 / Math.sqrt(vLenSq));
        return new Vec3[]{u, v};
    }

    public static Vec3[] upAlignedBasis(Vec3 normal) {
        if (!isValidVec(normal)) {
            return new Vec3[]{new Vec3(1.0, 0.0, 0.0), new Vec3(0.0, 1.0, 0.0)};
        }
        double lenSq = normal.lengthSqr();
        if (!Double.isFinite(lenSq) || lenSq < 1.0E-12) {
            return new Vec3[]{new Vec3(1.0, 0.0, 0.0), new Vec3(0.0, 1.0, 0.0)};
        }
        Vec3 n = normal.scale(1.0 / Math.sqrt(lenSq));
        Vec3 proj = new Vec3(0.0, 1.0, 0.0).subtract(n.scale(n.y));
        if (!isValidVec(proj) || proj.lengthSqr() < 1.0E-6) return orthonormalBasis(n);
        Vec3 v = proj.normalize();
        Vec3 uRaw = v.cross(n);
        if (!isValidVec(uRaw) || uRaw.lengthSqr() < 1.0E-12) return orthonormalBasis(n);
        Vec3 u = uRaw.normalize();
        return new Vec3[]{u, v};
    }

    public static Vec3[] rotateBasis(Vec3[] basis, double angle) {
        double c = Math.cos(angle);
        double s = Math.sin(angle);
        return new Vec3[]{basis[0].scale(c).add(basis[1].scale(s)), basis[0].scale(-s).add(basis[1].scale(c))};
    }

    public static int mulAlpha(int argb, float factor) {
        return ArgbUtil.pack(ArgbUtil.red(argb), ArgbUtil.green(argb), ArgbUtil.blue(argb),
                ArgbUtil.alpha(argb) * Mth.clamp(factor, 0.0F, 1.0F));
    }

    public static int lerpWhite(int argb, float t) {
        t = Mth.clamp(t, 0.0F, 1.0F);
        return ArgbUtil.pack(
                Math.round(Mth.lerpInt(t, ArgbUtil.red(argb), 255)),
                Math.round(Mth.lerpInt(t, ArgbUtil.green(argb), 255)),
                Math.round(Mth.lerpInt(t, ArgbUtil.blue(argb), 255)),
                ArgbUtil.alpha(argb));
    }

    public static int scaleRgb(int argb, float mul) {
        return ArgbUtil.pack(
                Math.min(255, Math.round(ArgbUtil.red(argb) * mul)),
                Math.min(255, Math.round(ArgbUtil.green(argb) * mul)),
                Math.min(255, Math.round(ArgbUtil.blue(argb) * mul)),
                ArgbUtil.alpha(argb));
    }

    public static int waveTimeColor(int c1, int c2, float offset) {
        float deg = ((float) System.currentTimeMillis() / 10.0F + offset) % 360.0F;
        float t = ((float) Math.sin(Math.toRadians(deg)) + 1.0F) * 0.5F;
        return ArgbUtil.lerpVec(c1, c2, t);
    }

    public static int waveCycleColor(int c1, int c2, int offset, boolean lighten) {
        int step = (int) ((System.currentTimeMillis() / 4L + offset) % 360L);
        if (step >= 180) step = 360 - step;
        int col = ArgbUtil.lerpVec(c1, c2, step / 180.0F);
        return lighten ? lerpWhite(col, 0.85F) : col;
    }

    public static int packBrightGlow(int argb) {
        float a = ArgbUtil.alpha(argb) / 255.0F;
        float r = ArgbUtil.red(argb) * a;
        float g = ArgbUtil.green(argb) * a;
        float b = ArgbUtil.blue(argb) * a;
        float peak = Math.max(r, Math.max(g, b)) * 0.5F;
        if (peak <= 0.0F) return 0;
        int outA = Mth.clamp(Math.round(peak), 1, 255);
        float scale = 255.0F / (outA * 2.0F);
        return ArgbUtil.pack(
                Mth.clamp(Math.round(r * scale), 0, 255),
                Mth.clamp(Math.round(g * scale), 0, 255),
                Mth.clamp(Math.round(b * scale), 0, 255),
                outA);
    }

    public static float smoothstep(float t) {
        t = Mth.clamp(t, 0.0F, 1.0F);
        return t * t * (3.0F - 2.0F * t);
    }

    public static float easeOutCubic(float t) {
        float inv = 1.0F - Mth.clamp(t, 0.0F, 1.0F);
        return 1.0F - inv * inv * inv;
    }

    public static float easeOutBack(float t) {
        float inv = Mth.clamp(t, 0.0F, 1.0F) - 1.0F;
        return 1.0F + 2.70158F * inv * inv * inv + 1.70158F * inv * inv;
    }

    public static float moveTowards(float cur, float target, float step) {
        if (!Float.isFinite(step) || step <= 0.0F || !Float.isFinite(target)) {
            return cur;
        }
        if (!Float.isFinite(cur)) {
            return target;
        }
        if (cur < target) return Math.min(cur + step, target);
        return cur > target ? Math.max(cur - step, target) : cur;
    }

    public static float hash01(int index, float seed) {
        float v = (float) Math.sin(index * 12.9898 + seed * 78.233) * 43758.547F;
        return v - (float) Math.floor(v);
    }

    public static float hashSeed(int index, float seed) {
        float v = (float) Math.sin(index * 78.233F + seed) * 43758.547F;
        return v - (float) Math.floor(v);
    }
}
