package dev.opticumeclient.client.render;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.pipeline.BlendFunction;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.CompareOp;
import com.mojang.renderpearl.api.pipeline.DepthStencilState;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.vertex.VertexFormat;
import dev.opticumeclient.client.render.font.OpticumeGuiContext;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.renderer.BindGroupLayouts;
import net.minecraft.client.renderer.state.gui.GuiElementRenderState;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import org.joml.Matrix3x2f;

/**
 * Analytical SDF circular corner-arc renderer with round caps ({@code sdArc}) and unified
 * Euclidean sub-pixel anti-aliasing for concentric window accents and resize grips.
 */
public final class CornerArcRenderState implements GuiElementRenderState {
    public static final int CORNER_TL = 1;
    public static final int CORNER_TR = 2;
    public static final int CORNER_BL = 4;
    public static final int CORNER_BR = 8;
    public static final int CORNER_ALL = CORNER_TL | CORNER_TR | CORNER_BL | CORNER_BR;

    private static final float INV_SQRT2 = 0.70710678f;
    private static final float PAD = 1.0f;

    private static final VertexFormat FORMAT = VertexFormat.builder(0)
            .addAttribute(DefaultVertexFormat.POSITION_SEMANTIC_NAME, GpuFormat.RGB32_FLOAT)
            .addAttribute(DefaultVertexFormat.UV0_SEMANTIC_NAME, GpuFormat.RG32_FLOAT)
            .addAttribute(DefaultVertexFormat.COLOR_SEMANTIC_NAME, GpuFormat.RGBA8_UNORM)
            .addAttribute(DefaultVertexFormat.UV3_SEMANTIC_NAME, GpuFormat.RG32_FLOAT)
            .addAttribute(DefaultVertexFormat.LINE_WIDTH_SEMANTIC_NAME, GpuFormat.R32_FLOAT)
            .build();

    private static volatile RenderPipeline pipeline;

    private final float x;
    private final float y;
    private final float w;
    private final float h;
    private final float inset;
    private final float arcR;
    private final float halfT;
    private final float apertureRad;
    private final int cornerMask;
    private final int color;
    private final Matrix3x2f pose;
    private final ScreenRectangle scissorArea;
    private ScreenRectangle cachedBounds;
    private boolean boundsComputed;

    private CornerArcRenderState(
            float x, float y, float w, float h,
            float inset, float arcR, float halfT, float apertureRad,
            int cornerMask, int color,
            Matrix3x2f pose, ScreenRectangle scissorArea
    ) {
        this.x = x;
        this.y = y;
        this.w = w;
        this.h = h;
        this.inset = inset;
        this.arcR = arcR;
        this.halfT = halfT;
        this.apertureRad = apertureRad;
        this.cornerMask = cornerMask;
        this.color = color;
        this.pose = pose;
        this.scissorArea = scissorArea;
    }

    public static boolean submit(
            GuiGraphicsExtractor context,
            float x, float y, float w, float h,
            float windowRadius, float inset, float thickness, float apertureRad,
            int cornerMask, int color
    ) {
        if (context == null || w <= 1.0f || h <= 1.0f || (cornerMask & CORNER_ALL) == 0) {
            return false;
        }
        if (((color >>> 24) & 0xFF) <= 0) {
            return true;
        }
        if (!(((Object) context) instanceof OpticumeGuiContext guiCtx)) {
            return false;
        }
        RenderPipeline pl = getPipeline();
        try {
            if (RenderSystem.getCompiledPipelineNullable(pl) == null) {
                return false;
            }
        } catch (Throwable ignored) {
            return false;
        }

        float safeInset = Math.max(0.0f, inset);
        float maxArcR = Math.max(2.0f, Math.min(w, h) * 0.5f - safeInset);
        float arcR = Mth.clamp(Math.max(2.0f, windowRadius - safeInset), 2.0f, maxArcR);
        float halfT = Math.max(0.20f, thickness * 0.5f);
        float safeAp = Mth.clamp(apertureRad, 0.05f, 1.50f);

        CornerArcRenderState state = new CornerArcRenderState(
                x, y, w, h, safeInset, arcR, halfT, safeAp,
                cornerMask & CORNER_ALL, color,
                new Matrix3x2f(context.pose()),
                guiCtx.opticume$peekScissor()
        );
        guiCtx.opticume$submitElement(state);
        return true;
    }

    private static RenderPipeline getPipeline() {
        if (pipeline == null) {
            synchronized (CornerArcRenderState.class) {
                if (pipeline == null) {
                    Identifier shaderId = Identifier.fromNamespaceAndPath("opticumeclient", "core/ui_corner_arc");
                    pipeline = RenderPipeline.builder()
                            .withLocation(Identifier.fromNamespaceAndPath("opticumeclient", "pipeline/ui_corner_arc"))
                            .withBindGroupLayout(BindGroupLayouts.GLOBALS)
                            .withBindGroupLayout(BindGroupLayouts.PROJECTION)
                            .withBindGroupLayout(BindGroupLayouts.DYNAMIC_TRANSFORMS)
                            .withVertexShader(shaderId)
                            .withFragmentShader(shaderId)
                            .withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT))
                            .withCull(false)
                            .withDepthStencilState(new DepthStencilState(CompareOp.ALWAYS_PASS, false))
                            .withVertexBinding(0, FORMAT)
                            .withPrimitiveTopology(PrimitiveTopology.QUADS)
                            .build();
                }
            }
        }
        return pipeline;
    }

    public static void prewarm() {
        try {
            RenderSystem.getCompiledPipelineNullable(getPipeline());
        } catch (Throwable ignored) {
        }
    }

    @Override
    public void buildVertices(VertexConsumer vc) {
        float offset = inset + arcR;
        float ext = arcR + halfT + PAD;

        if ((cornerMask & CORNER_TL) != 0) {
            emitCornerQuad(vc, x + offset, y + offset, ext, CORNER_TL);
        }
        if ((cornerMask & CORNER_TR) != 0) {
            emitCornerQuad(vc, x + w - offset, y + offset, ext, CORNER_TR);
        }
        if ((cornerMask & CORNER_BL) != 0) {
            emitCornerQuad(vc, x + offset, y + h - offset, ext, CORNER_BL);
        }
        if ((cornerMask & CORNER_BR) != 0) {
            emitCornerQuad(vc, x + w - offset, y + h - offset, ext, CORNER_BR);
        }
    }

    private void emitCornerQuad(VertexConsumer vc, float cx, float cy, float ext, int corner) {
        float x0 = cx - ext;
        float y0 = cy - ext;
        float x1 = cx + ext;
        float y1 = cy + ext;
        addCornerVertex(vc, x0, y0, -ext, -ext, corner);
        addCornerVertex(vc, x0, y1, -ext, +ext, corner);
        addCornerVertex(vc, x1, y1, +ext, +ext, corner);
        addCornerVertex(vc, x1, y0, +ext, -ext, corner);
    }

    private void addCornerVertex(VertexConsumer vc, float vx, float vy, float lx, float ly, int corner) {
        // Orthogonal isometric mapping so each corner bisector aligns with +Y in canonical sdArc space
        float u;
        float v;
        switch (corner) {
            case CORNER_TL -> {
                u = (lx - ly) * INV_SQRT2;
                v = -(lx + ly) * INV_SQRT2;
            }
            case CORNER_TR -> {
                u = (lx + ly) * INV_SQRT2;
                v = (lx - ly) * INV_SQRT2;
            }
            case CORNER_BL -> {
                u = (lx + ly) * INV_SQRT2;
                v = (-lx + ly) * INV_SQRT2;
            }
            default -> { // CORNER_BR
                u = (lx - ly) * INV_SQRT2;
                v = (lx + ly) * INV_SQRT2;
            }
        }
        vc.addVertexWith2DPose(pose, vx, vy)
                .setUv(u, v)
                .setColor(color)
                .setUv3(arcR, halfT)
                .setLineWidth(apertureRad);
    }

    @Override
    public RenderPipeline pipeline() {
        return getPipeline();
    }

    @Override
    public TextureSetup textureSetup() {
        return TextureSetup.noTexture();
    }

    @Override
    public ScreenRectangle scissorArea() {
        return scissorArea;
    }

    @Override
    public ScreenRectangle bounds() {
        if (!boundsComputed) {
            int rx = Mth.floor(x - PAD - halfT);
            int ry = Mth.floor(y - PAD - halfT);
            int rw = Math.max(1, Mth.ceil(w + (PAD + halfT) * 2.0f));
            int rh = Math.max(1, Mth.ceil(h + (PAD + halfT) * 2.0f));
            ScreenRectangle rect = new ScreenRectangle(rx, ry, rw, rh).transformMaxBounds(pose);
            cachedBounds = scissorArea != null ? rect.intersection(scissorArea) : rect;
            boundsComputed = true;
        }
        return cachedBounds;
    }
}
