package dev.opticumeclient.client.hud;

import dev.opticumeclient.client.combat.RotationManager;
import dev.opticumeclient.client.modules.Category;
import dev.opticumeclient.client.modules.Module;
import dev.opticumeclient.client.render.ColorUtils;
import dev.opticumeclient.client.render.Render2DHelper;
import dev.opticumeclient.client.render.TextureAssets;
import dev.opticumeclient.client.render.Theme;
import dev.opticumeclient.client.render.ThemeManager;
import dev.opticumeclient.client.render.font.OpticumeFonts;
import dev.opticumeclient.client.setting.NumberSetting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.util.Mth;

import java.util.Locale;
import dev.opticumeclient.client.render.ThemeShimmerScope;

/**
 * Draggable Rotation 2.0 Telemetry Debug HUD displaying active owner &amp; style,
 * server yaw/pitch (with camera delta), GCD quantization error/residual/status,
 * MoveFix mode, and Sprint / W-Tap state.
 */
public class RotationDebugHud extends Module {
    private static RotationDebugHud instance;

    private final NumberSetting posX = new NumberSetting("PosX", "X позиция", 12.0, 0.0, 1920.0, 1.0);
    private final NumberSetting posY = new NumberSetting("PosY", "Y позиция", 140.0, 0.0, 1080.0, 1.0);
    private final HudManager.DraggableWidget dragWidget;

    public RotationDebugHud() {
        super("RotationDebug", "Телеметрия Combat Rotation 2.0 (Owner/Style, Yaw/Pitch, GCD, MoveFix, W-Tap)", Category.HUD);
        instance = this;
        addSetting(posX);
        addSetting(posY);
        setEnabled(false);

        this.dragWidget = HudManager.getInstance().registerWidget(new HudManager.DraggableWidget(
                "RotationDebug",
                posX.getFloatValue(),
                posY.getFloatValue(),
                192.0f,
                84.0f,
                this::isEnabled,
                (nx, ny) -> {
                    posX.setValue((double) Math.round(nx));
                    posY.setValue((double) Math.round(ny));
                }
        ));
    }

    public static RotationDebugHud getInstance() {
        return instance;
    }

    @Override
    public void onRender2D(GuiGraphicsExtractor context, float tickDelta) {
        if (!isEnabled() || mc.player == null) return;
        TextureAssets.ensureInitialized();

        RotationManager rm = RotationManager.getInstance();
        boolean active = rm.isActive();
        boolean editMode = HudManager.getInstance().isEditMode();

        String owner = active ? rm.getActiveOwner() : (editMode ? "OpticumeAura" : "Idle");
        if (owner == null || owner.isBlank()) {
            owner = active ? "Silent" : "Idle";
        }
        String style = active ? rm.getActiveStyleLabel() : (editMode ? "Organic" : "Camera");
        if (style == null || style.isBlank()) {
            style = rm.isReturning() ? "Return" : "Direct";
        }

        float camYaw = Mth.wrapDegrees(mc.player.getYRot());
        float camPitch = mc.player.getXRot();
        float srvYaw = active ? Mth.wrapDegrees(rm.getServerYaw()) : camYaw;
        float srvPitch = active ? rm.getServerPitch() : camPitch;
        float dYaw = Mth.wrapDegrees(srvYaw - camYaw);
        float dPitch = srvPitch - camPitch;

        boolean gcdFix = active ? rm.isGcdFixActive() : true;
        float gcdErr = active ? rm.getLastGcdError() : 0.0f;
        float resYaw = rm.getGcdResidualYaw();
        float resPitch = rm.getGcdResidualPitch();
        float mouseGcd = rm.getLastMouseGcd();

        RotationManager.MoveFixMode moveFix = rm.getMoveFixMode();
        boolean sprintBlocked = rm.shouldBlockSprint();
        int wTapTicks = rm.getWTapTicksRemaining();
        int holdTicks = rm.getHoldRemaining();

        String row1Val = owner + " · " + style + (rm.isReturning() ? " (Ret)" : "");
        String row2Val = String.format(Locale.US, "%.1f° / %.1f° (Δ %.1f / %.1f)", srvYaw, srvPitch, dYaw, dPitch);
        String row3Val = String.format(Locale.US, "%s · err %.3f° · res %+.2f/%+.2f",
                gcdFix ? "Fix ON" : "Fix OFF", gcdErr, resYaw, resPitch);
        String row4Val = moveFix.name() + String.format(Locale.US, " · GCD %.3f° · Hold %dt", mouseGcd, holdTicks);
        String row5Val = (sprintBlocked ? "BLOCKED" : "FREE")
                + (wTapTicks > 0 ? (" · W-Tap " + wTapTicks + "t") : " · W-Tap 0t");

        String mediumFont = OpticumeFonts.KEY_HUD_MEDIUM;
        String semiboldFont = OpticumeFonts.KEY_HUD_SEMIBOLD;
        float labelSize = 6.6f;
        float valSize = 6.7f;

        float maxContentW = 148.0f;
        maxContentW = Math.max(maxContentW, 44.0f + HudPanelRenderer.measureHud(semiboldFont, row1Val, valSize));
        maxContentW = Math.max(maxContentW, 44.0f + HudPanelRenderer.measureHud(mediumFont, row2Val, valSize));
        maxContentW = Math.max(maxContentW, 44.0f + HudPanelRenderer.measureHud(mediumFont, row3Val, valSize));
        maxContentW = Math.max(maxContentW, 44.0f + HudPanelRenderer.measureHud(mediumFont, row4Val, valSize));
        maxContentW = Math.max(maxContentW, 44.0f + HudPanelRenderer.measureHud(semiboldFont, row5Val, valSize));

        float w = Math.max(190.0f, Math.min(280.0f, maxContentW + 16.0f));
        float headerH = 19.0f;
        float rowH = 12.0f;
        float h = headerH + 5.0f * rowH + 6.0f;

        dragWidget.syncExternalPosition(posX.getFloatValue(), posY.getFloatValue());
        dragWidget.setBounds(w, h);
        float x = dragWidget.getX();
        float y = dragWidget.getY();

        int c1 = ThemeManager.getInstance().getAccentColor(ThemeShimmerScope.HUD_WIDGETS, 0);
        int labelCol = HudPanelRenderer.hudMutedColor(0.92f);
        int textCol = HudPanelRenderer.hudTextColor(0.96f);
        int gcdCol = !gcdFix ? 0xFFF87171 : (gcdErr <= Math.max(0.05f, mouseGcd * 0.65f) ? 0xFF4ADE80 : 0xFFFACC15);
        int moveFixCol = switch (moveFix) {
            case FREE -> 0xFF4ADE80;
            case FOCUS -> 0xFF38BDF8;
            case OFF -> 0xFFF87171;
        };
        int sprintCol = sprintBlocked ? 0xFFFB923C : 0xFF4ADE80;

        HudPanelRenderer.beginWidget("RotationDebug");
        try {
            String title = active ? "Rotation Debug · LIVE" : "Rotation Debug";
            HudPanelRenderer.drawHeaderPanel(context, "RotationDebug", x, y, w, h, headerH, 6.0f,
                    TextureAssets.DESIRE_HUD_GAUGE, title, 1.0f);

            float rx = x + 8.0f;
            float ry = y + headerH + 3.5f;
            float valRight = x + w - 8.0f;

            drawRow(context, mediumFont, semiboldFont, rx, ry, valRight, labelSize, valSize,
                    "Owner", row1Val, labelCol, active ? c1 : textCol);
            ry += rowH;
            drawRow(context, mediumFont, mediumFont, rx, ry, valRight, labelSize, valSize,
                    "Server", row2Val, labelCol, textCol);
            ry += rowH;
            drawRow(context, mediumFont, mediumFont, rx, ry, valRight, labelSize, valSize,
                    "GCD", row3Val, labelCol, gcdCol);
            ry += rowH;
            drawRow(context, mediumFont, mediumFont, rx, ry, valRight, labelSize, valSize,
                    "MoveFix", row4Val, labelCol, moveFixCol);
            ry += rowH;
            drawRow(context, mediumFont, semiboldFont, rx, ry, valRight, labelSize, valSize,
                    "Sprint", row5Val, labelCol, sprintCol);
        } finally {
            HudPanelRenderer.endWidget();
        }
    }

    private static void drawRow(GuiGraphicsExtractor context, String labelFont, String valueFont,
                                float x, float y, float rightX, float labelSize, float valueSize,
                                String label, String value, int labelCol, int valueCol) {
        HudPanelRenderer.drawHudText(context, labelFont, label, x, y, labelSize, labelCol);
        float maxValW = Math.max(40.0f, rightX - (x + 42.0f));
        String trimmed = value;
        if (HudPanelRenderer.measureHud(valueFont, trimmed, valueSize) > maxValW) {
            final String dots = "..";
            float budget = maxValW - HudPanelRenderer.measureHud(valueFont, dots, valueSize);
            if (budget <= 0.0f) {
                trimmed = dots;
            } else {
                int lo = 0;
                int hi = value.length();
                while (lo < hi) {
                    int mid = (lo + hi + 1) >>> 1;
                    if (HudPanelRenderer.measureHud(valueFont, value.substring(0, mid), valueSize) <= budget) lo = mid;
                    else hi = mid - 1;
                }
                trimmed = lo <= 0 ? dots : value.substring(0, lo) + dots;
            }
        }
        float vw = HudPanelRenderer.measureHud(valueFont, trimmed, valueSize);
        HudPanelRenderer.drawHudText(context, valueFont, trimmed, rightX - vw, y, valueSize, valueCol);
    }
}
