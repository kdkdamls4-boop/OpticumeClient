package dev.opticumeclient.client.hud;

import dev.opticumeclient.client.config.ConfigDirtyTracker;
import dev.opticumeclient.client.config.ConfigManager;
import dev.opticumeclient.client.gui.ClickGuiScreen;
import dev.opticumeclient.client.gui.ClickGuiWindowController;
import dev.opticumeclient.client.gui.SystemTheme;
import dev.opticumeclient.client.modules.Category;
import dev.opticumeclient.client.modules.Module;
import dev.opticumeclient.client.modules.ModuleManager;
import dev.opticumeclient.client.modules.hud.InterfaceModule;
import dev.opticumeclient.client.render.Animation;
import dev.opticumeclient.client.render.ColorUtils;
import dev.opticumeclient.client.render.Easing;
import dev.opticumeclient.client.render.Render2DHelper;
import dev.opticumeclient.client.render.Theme;
import dev.opticumeclient.client.render.ThemeManager;
import dev.opticumeclient.client.render.ThemeShimmerScope;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.ChatScreen;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.BooleanSupplier;

/**
 * Central HUD Manager for OpticumeClient (Minecraft 26.3).
 * Manages HUD modules and provides interactive Drag-and-Drop in ChatScreen and ClickGUI HUD Editor
 * with 8px neighbor magnetic snapping, smoothly fading guide lines, and {@link HudEditorOverlay}.
 */
public class HudManager {
    private static final HudManager INSTANCE = new HudManager();

    private final List<Module> hudModules = new ArrayList<>();
    private final List<DraggableWidget> widgets = new ArrayList<>();
    private final List<HudSnapEngine.GuideState> guideStates = new ArrayList<>();
    private final List<HudSnapEngine.RectBounds> snapOthersBuf = new ArrayList<>();
    private final HudEditorOverlay editorOverlay = new HudEditorOverlay();
    private final Map<Module, Float> moduleAnimProgress = new IdentityHashMap<>();
    private final float[] animTransformBuf = new float[4];

    private DraggableWidget draggedWidget = null;
    private float dragStartX = 0.0f;
    private float dragStartY = 0.0f;
    private boolean wasMouseDown = false;
    private boolean editMode = false;
    private long lastRenderNanos = System.nanoTime();

    public static class DraggableWidget {
        private final String name;
        private float x;
        private float y;
        private float width;
        private float height;
        private final float defaultX;
        private final float defaultY;
        private final BooleanSupplier enabledSupplier;
        private final BiConsumer<Float, Float> positionChangedCallback;
        private Module ownerModule;
        private boolean dragging = false;
        private float dragOffsetX = 0.0f;
        private float dragOffsetY = 0.0f;
        private float scale = 1.0f;
        private final Animation hoverAnim = new Animation(0.0f, 160L, Easing.EASE_OUT_QUAD);

        public DraggableWidget(String name, float defaultX, float defaultY, float width, float height,
                               BooleanSupplier enabledSupplier, BiConsumer<Float, Float> positionChangedCallback) {
            this.name = name;
            this.x = defaultX;
            this.y = defaultY;
            this.defaultX = defaultX;
            this.defaultY = defaultY;
            this.width = width;
            this.height = height;
            this.enabledSupplier = enabledSupplier != null ? enabledSupplier : () -> true;
            this.positionChangedCallback = positionChangedCallback;
        }

        public DraggableWidget(String name, float defaultX, float defaultY, float width, float height,
                               BooleanSupplier enabledSupplier) {
            this(name, defaultX, defaultY, width, height, enabledSupplier, null);
        }

        public Module getOwnerModule() {
            return ownerModule;
        }

        public void setOwnerModule(Module ownerModule) {
            this.ownerModule = ownerModule;
        }

        public boolean isEnabled() {
            return enabledSupplier.getAsBoolean();
        }

        public boolean isHovered(float mouseX, float mouseY) {
            return mouseX >= x && mouseX <= x + getScaledWidth() && mouseY >= y && mouseY <= y + getScaledHeight();
        }

        public void setPosition(float newX, float newY) {
            boolean changed = Float.compare(this.x, newX) != 0 || Float.compare(this.y, newY) != 0;
            this.x = newX;
            this.y = newY;
            if (positionChangedCallback != null) {
                positionChangedCallback.accept(this.x, this.y);
            }
            if (changed) {
                ConfigDirtyTracker.getInstance().markMutated();
            }
        }

        public void syncExternalPosition(float extX, float extY) {
            if (!dragging) {
                this.x = extX;
                this.y = extY;
                if (!"TabList".equals(this.name)) {
                    Minecraft mc = Minecraft.getInstance();
                    if (mc != null && mc.getWindow() != null) {
                        clampDisplayToViewport(mc.getWindow().getGuiScaledWidth(), mc.getWindow().getGuiScaledHeight());
                    }
                }
            }
        }

        public void clampDisplayToViewport(float screenW, float screenH) {
            this.x = clampCoordForViewport(this.x, getScaledWidth(), screenW);
            this.y = clampCoordForViewport(this.y, getScaledHeight(), screenH);
        }

        public void setBounds(float width, float height) {
            this.width = Math.max(24.0f, width);
            this.height = Math.max(14.0f, height);
        }

        public void resetPosition() {
            setPosition(defaultX, defaultY);
            if (Float.compare(this.scale, 1.0f) != 0) {
                this.scale = 1.0f;
                ConfigDirtyTracker.getInstance().markMutated();
            }
            this.dragging = false;
        }

        public void renderEditFrame(GuiGraphicsExtractor context, float mouseX, float mouseY) {
            boolean hovered = isHovered(mouseX, mouseY);
            hoverAnim.animateTo((hovered || dragging) ? 1.0f : 0.0f, 150L, Easing.EASE_OUT_QUAD);
            float anim = hoverAnim.getValue();

            int[] pair = new int[2];
            ThemeManager.getInstance().getGradientPair(ThemeShimmerScope.HUD_WIDGETS, 0, 30, pair);
            int accent = pair[0];
            int accent2 = pair[1];

            float sw = getScaledWidth();
            float sh = getScaledHeight();

            int baseOutlineAlpha = (int) (45 + 190 * anim);
            int outlineColor = dragging
                    ? accent2
                    : ColorUtils.withAlpha(accent, baseOutlineAlpha);

            Render2DHelper.drawRoundedOutlineFloat(
                    context,
                    x - 2.0f,
                    y - 2.0f,
                    sw + 4.0f,
                    sh + 4.0f,
                    5.0f,
                    dragging ? 1.5f : 1.0f,
                    outlineColor
            );

            if (anim > 0.05f || dragging) {
                int handleColor = ColorUtils.withAlpha(accent2, (int) (235 * Math.max(0.4f, anim)));
                float hs = 3.0f;
                Render2DHelper.drawRect(context, x - 2.5f, y - 2.5f, hs, hs, handleColor);
                Render2DHelper.drawRect(context, x + sw - 0.5f, y - 2.5f, hs, hs, handleColor);
                Render2DHelper.drawRect(context, x - 2.5f, y + sh - 0.5f, hs, hs, handleColor);
                Render2DHelper.drawRect(context, x + sw - 0.5f, y + sh - 0.5f, hs, hs, handleColor);

                String scaleTag = Math.abs(scale - 1.0f) > 0.02f ? String.format(" %.2fx", scale) : "";
                String badge = name + scaleTag + (dragging ? String.format(" [%d, %d]", Math.round(x), Math.round(y)) : "");
                float badgeScale = 0.70f;
                float textW = Render2DHelper.getTextWidth(badge, badgeScale);
                float pillW = textW + 8.0f;
                float pillH = 11.0f;
                float pillX = x - 2.0f;
                float pillY = (y > 16.0f) ? (y - pillH - 3.5f) : (y + sh + 3.5f);

                int badgeBg = SystemTheme.fade(SystemTheme.surface(), Math.max(0.75f, anim));
                Render2DHelper.drawRoundedRectFloat(context, pillX, pillY, pillW, pillH, 3.0f, badgeBg);
                Render2DHelper.drawRoundedOutlineFloat(context, pillX, pillY, pillW, pillH, 3.0f, 1.0f, outlineColor);
                Render2DHelper.drawScaledText(context, badge, pillX + 4.0f, pillY + 2.5f,
                        SystemTheme.fade(SystemTheme.foreground(), Math.max(0.65f, anim)), badgeScale, false);
            }
        }

        public String getName() { return name; }
        public float getX() { return x; }
        public float getY() { return y; }
        public float getWidth() { return width; }
        public float getHeight() { return height; }
        public float getScale() { return scale; }
        public void setScale(float scale) {
            float clamped = net.minecraft.util.Mth.clamp(scale, 0.55f, 1.65f);
            if (Float.compare(this.scale, clamped) != 0) {
                this.scale = clamped;
                ConfigDirtyTracker.getInstance().markMutated();
            }
        }
        public float getScaledWidth() { return width * scale; }
        public float getScaledHeight() { return height * scale; }
        public boolean isDragging() { return dragging; }
        public void setDragging(boolean dragging) { this.dragging = dragging; }
        public float getDragOffsetX() { return dragOffsetX; }
        public void setDragOffsetX(float dragOffsetX) { this.dragOffsetX = dragOffsetX; }
        public float getDragOffsetY() { return dragOffsetY; }
        public void setDragOffsetY(float dragOffsetY) { this.dragOffsetY = dragOffsetY; }
    }

    private HudManager() {}

    public static HudManager getInstance() {
        return INSTANCE;
    }

    public void register(Module module) {
        if (module != null && module.getCategory() == Category.HUD && !hudModules.contains(module)) {
            hudModules.add(module);
        }
    }

    public DraggableWidget registerWidget(DraggableWidget widget) {
        if (widget != null) {
            widgets.removeIf(w -> w.getName().equalsIgnoreCase(widget.getName()));
            widgets.add(widget);
        }
        return widget;
    }

    public DraggableWidget getWidget(String name) {
        for (DraggableWidget w : widgets) {
            if (w.getName().equalsIgnoreCase(name)) {
                return w;
            }
        }
        return null;
    }

    private DraggableWidget getWidgetForModule(Module m) {
        if (m == null) return null;
        DraggableWidget direct = getWidget(m.getName());
        if (direct != null) return direct;
        String key = m.getName() != null ? m.getName().toLowerCase(Locale.ROOT) : "";
        String mapped = switch (key) {
            case "bettertab" -> "TabList";
            case "bpsgraph" -> "BPS Graph";
            case "radar" -> "2D Radar";
            default -> null;
        };
        return mapped != null ? getWidget(mapped) : null;
    }

    public Module resolveOwnerModule(DraggableWidget widget) {
        if (widget == null) return null;
        if (widget.getOwnerModule() != null) {
            return widget.getOwnerModule();
        }
        String targetModName = mapWidgetToModuleName(widget.getName());
        for (Module m : hudModules) {
            if (m.getName().equalsIgnoreCase(targetModName)) {
                widget.setOwnerModule(m);
                return m;
            }
        }
        ModuleManager mm = ModuleManager.getInstance();
        if (mm != null) {
            for (Module m : mm.getModules()) {
                if (m.getName().equalsIgnoreCase(targetModName)) {
                    widget.setOwnerModule(m);
                    return m;
                }
            }
        }
        return null;
    }

    public static String mapWidgetToModuleName(String widgetName) {
        if (widgetName == null) return "";
        return switch (widgetName.toLowerCase(Locale.ROOT)) {
            case "tablist" -> "BetterTab";
            case "bps graph" -> "BPSGraph";
            case "2d radar" -> "Radar";
            default -> widgetName;
        };
    }

    public List<DraggableWidget> getWidgets() {
        return Collections.unmodifiableList(widgets);
    }

    public boolean isAnyWidgetHovered(float mouseX, float mouseY) {
        for (DraggableWidget w : widgets) {
            if (w.isEnabled() && w.isHovered(mouseX, mouseY)) {
                return true;
            }
        }
        return false;
    }

    public boolean isEditorOverlayOpen() {
        return editorOverlay.isOpen();
    }

    public boolean closeEditorOverlayIfOpen() {
        if (editorOverlay.isOpen()) {
            editorOverlay.close();
            return true;
        }
        return false;
    }

    public void closeEditorOverlay() {
        editorOverlay.close();
    }

    public void resetAllLayouts() {
        for (DraggableWidget w : widgets) {
            w.resetPosition();
        }
        guideStates.clear();
        editorOverlay.close();
        ConfigManager.getInstance().saveHudChangeQuietly();
    }

    /** Arranges all enabled HUD widgets cleanly in left/right columns with 8px gaps without overlaps. */
    public void smartArrangeLayouts() {
        Minecraft mc = Minecraft.getInstance();
        float screenW = mc != null && mc.getWindow() != null ? mc.getWindow().getGuiScaledWidth() : 960.0f;
        float screenH = mc != null && mc.getWindow() != null ? mc.getWindow().getGuiScaledHeight() : 540.0f;
        float gap = HudSnapEngine.NEIGHBOR_GAP;
        float leftY = 8.0f;
        float rightY = 8.0f;
        for (DraggableWidget w : widgets) {
            if (!w.isEnabled() || "TabList".equals(w.getName())) continue;
            float ww = Math.max(24.0f, w.getScaledWidth());
            float wh = Math.max(16.0f, w.getScaledHeight());
            if ("DynamicIsland".equals(w.getName()) || "Watermark".equals(w.getName())) {
                w.setPosition(Math.max(2.0f, (screenW - ww) * 0.5f), "DynamicIsland".equals(w.getName()) ? 8.0f : 44.0f);
                continue;
            }
            if (leftY + wh <= screenH - 28.0f) {
                w.setPosition(8.0f, leftY);
                leftY += wh + gap;
            } else {
                float rx = Math.max(8.0f, screenW - ww - 8.0f);
                float ry = Math.min(rightY, Math.max(8.0f, screenH - wh - 8.0f));
                w.setPosition(rx, ry);
                rightY += wh + gap;
            }
        }
        guideStates.clear();
        editorOverlay.close();
        ConfigManager.getInstance().saveHudChangeQuietly();
    }

    /** Non-destructive viewport bounds clamp used at render time without mutating saved coordinates. */
    public static float clampCoordForViewport(float pos, float size, float screenSize) {
        float max = Math.max(2.0f, screenSize - size - 2.0f);
        return net.minecraft.util.Mth.clamp(pos, 2.0f, max);
    }

    public boolean isEditMode() {
        return editMode;
    }

    public void render(GuiGraphicsExtractor context, float tickDelta) {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.getWindow() == null) return;

        long now = System.nanoTime();
        float dt = Math.min(0.05f, Math.max(0.0001f, (now - lastRenderNanos) / 1.0e9f));
        lastRenderNanos = now;

        boolean inChat = mc.gui.screen() instanceof ChatScreen;
        boolean inClickGui = mc.gui.screen() instanceof ClickGuiScreen;
        boolean inHudEditorMode = inClickGui && ClickGuiScreen.isHudEditorModeActive();
        this.editMode = inChat || inClickGui;

        float screenW = mc.getWindow().getGuiScaledWidth();
        float screenH = mc.getWindow().getGuiScaledHeight();

        // Non-destructive viewport bounds check (never mutates saved posX/posY on temporary window resize)
        // Clamping only occurs permanently when the user explicitly drags a widget.
        for (DraggableWidget w : widgets) {
            if (!w.isDragging() && !"TabList".equals(w.getName())) {
                w.clampDisplayToViewport(screenW, screenH);
            }
        }

        float mouseX = (float) mc.mouseHandler.getScaledXPos(mc.getWindow());
        float mouseY = (float) mc.mouseHandler.getScaledYPos(mc.getWindow());

        boolean overClickGuiWindow = inClickGui && ClickGuiScreen.isMouseOverWindow(mouseX, mouseY);
        boolean overHudBar = inHudEditorMode && ClickGuiWindowController.isOverHudEditorBar(mouseX, mouseY, (int) screenW);

        if (inChat || inClickGui) {
            boolean lmbDown = mc.mouseHandler.isLeftPressed();

            if (editorOverlay.isDraggingSlider()) {
                if (lmbDown) {
                    editorOverlay.handleMouseDrag(mouseX);
                } else {
                    editorOverlay.handleMouseRelease();
                }
                HudSnapEngine.updateGuideStates(guideStates, Collections.emptyList(), dt);
            } else {
                boolean overOverlay = editorOverlay.isPointInside(mouseX, mouseY);
                if (lmbDown && !wasMouseDown) {
                    boolean canStartDrag = !overOverlay && !overHudBar
                            && ((inChat && mouseY < screenH - 26.0f) || (inClickGui && !overClickGuiWindow));
                    if (canStartDrag) {
                        for (int i = widgets.size() - 1; i >= 0; i--) {
                            DraggableWidget w = widgets.get(i);
                            if (w.isEnabled() && w.isHovered(mouseX, mouseY)) {
                                draggedWidget = w;
                                dragStartX = w.getX();
                                dragStartY = w.getY();
                                w.setDragging(true);
                                w.setDragOffsetX(mouseX - w.getX());
                                w.setDragOffsetY(mouseY - w.getY());
                                editorOverlay.close();
                                break;
                            }
                        }
                    }
                    HudSnapEngine.updateGuideStates(guideStates, Collections.emptyList(), dt);
                } else if (lmbDown && draggedWidget != null) {
                    if (!draggedWidget.isEnabled()) {
                        draggedWidget.setDragging(false);
                        draggedWidget = null;
                        HudSnapEngine.updateGuideStates(guideStates, Collections.emptyList(), dt);
                    } else {
                        float rawX = mouseX - draggedWidget.getDragOffsetX();
                        float rawY = mouseY - draggedWidget.getDragOffsetY();
                        float clampedX = Math.max(2.0f, Math.min(screenW - draggedWidget.getScaledWidth() - 2.0f, rawX));
                        float clampedY = Math.max(2.0f, Math.min(screenH - draggedWidget.getScaledHeight() - 2.0f, rawY));

                        draggedWidget.setPosition(clampedX, clampedY);
                        applySmartSnapping(draggedWidget, screenW, screenH, dt);
                    }
                } else {
                    if (draggedWidget != null) {
                        boolean moved = Math.abs(draggedWidget.getX() - dragStartX) > 0.5f
                                || Math.abs(draggedWidget.getY() - dragStartY) > 0.5f;
                        draggedWidget.setDragging(false);
                        draggedWidget = null;
                        if (moved) {
                            ConfigManager.getInstance().saveHudChangeQuietly();
                        }
                    }
                    HudSnapEngine.updateGuideStates(guideStates, Collections.emptyList(), dt);
                }
            }
            wasMouseDown = lmbDown;
        } else {
            if (draggedWidget != null) {
                boolean moved = Math.abs(draggedWidget.getX() - dragStartX) > 0.5f
                        || Math.abs(draggedWidget.getY() - dragStartY) > 0.5f;
                draggedWidget.setDragging(false);
                draggedWidget = null;
                if (moved) {
                    ConfigManager.getInstance().saveHudChangeQuietly();
                }
            }
            editorOverlay.closeImmediate();
            guideStates.clear();
            wasMouseDown = false;
        }

        // Render all enabled HUD modules with configurable global entrance animation
        InterfaceModule ifaceAnim = InterfaceModule.getInstance();
        String animStyle = ifaceAnim != null ? ifaceAnim.getHudAnimStyle() : "Scale Pop";
        float animSpeed = ifaceAnim != null ? ifaceAnim.getHudAnimSpeed() : 1.0f;
        boolean animOff = "Off".equalsIgnoreCase(animStyle);

        for (Module m : hudModules) {
            boolean enabled = m.isEnabled();
            float prevP = moduleAnimProgress.getOrDefault(m, enabled ? 0.0f : 0.0f);
            float p;
            if (animOff) {
                p = enabled ? 1.0f : 0.0f;
            } else {
                float targetP = enabled ? 1.0f : 0.0f;
                float step = dt * 9.5f * animSpeed;
                if (prevP < targetP) {
                    p = Math.min(targetP, prevP + step);
                } else {
                    p = Math.max(targetP, prevP - step * 1.4f);
                }
            }
            moduleAnimProgress.put(m, p);
            if (!enabled || p <= 0.01f) continue;

            computeHudAnimTransform(animStyle, p, animTransformBuf);
            float animScale = animTransformBuf[0];
            float animDx = animTransformBuf[1];
            float animDy = animTransformBuf[2];
            float animAlpha = animTransformBuf[3];

            DraggableWidget w = getWidgetForModule(m);
            float sc = (w != null) ? w.getScale() : 1.0f;
            boolean needTransform = w != null && (Math.abs(sc - 1.0f) > 0.005f
                    || Math.abs(animScale - 1.0f) > 0.003f
                    || Math.abs(animDx) > 0.05f
                    || Math.abs(animDy) > 0.05f);

            HudPanelRenderer.setWidgetAnimAlpha(animAlpha);
            try {
                if (needTransform) {
                    float cx = w.getX() + w.getScaledWidth() * 0.5f;
                    float cy = w.getY() + w.getScaledHeight() * 0.5f;
                    var pose = context.pose();
                    pose.pushMatrix();
                    if (Math.abs(animDx) > 0.05f || Math.abs(animDy) > 0.05f) {
                        pose.translate(animDx, animDy);
                    }
                    if (Math.abs(animScale - 1.0f) > 0.003f) {
                        pose.translate(cx, cy);
                        pose.scale(animScale, animScale);
                        pose.translate(-cx, -cy);
                    }
                    if (Math.abs(sc - 1.0f) > 0.005f) {
                        pose.translate(w.getX(), w.getY());
                        pose.scale(sc, sc);
                        pose.translate(-w.getX(), -w.getY());
                    }
                    try {
                        m.onRender2D(context, tickDelta);
                    } finally {
                        pose.popMatrix();
                    }
                } else {
                    m.onRender2D(context, tickDelta);
                }
            } finally {
                HudPanelRenderer.setWidgetAnimAlpha(1.0f);
            }
        }

        // Render edit overlays, Snap Guides, and HudEditorOverlay
        if (inChat || inClickGui) {
            renderSnapGuides(context);
            boolean blockWidgetHover = (inClickGui && overClickGuiWindow && draggedWidget == null)
                    || editorOverlay.isPointInside(mouseX, mouseY);
            float effectiveMouseX = blockWidgetHover ? -10000.0f : mouseX;
            float effectiveMouseY = blockWidgetHover ? -10000.0f : mouseY;
            for (DraggableWidget w : widgets) {
                if (w.isEnabled()) {
                    w.renderEditFrame(context, effectiveMouseX, effectiveMouseY);
                }
            }
            if (inChat) {
                renderEditorHintBanner(context, screenW, screenH);
            }
            editorOverlay.render(context, dt, mouseX, mouseY, screenW, screenH, inHudEditorMode, this);
        }
    }

    private void applySmartSnapping(DraggableWidget el, float screenW, float screenH, float dt) {
        snapOthersBuf.clear();
        for (int i = 0, n = widgets.size(); i < n; i++) {
            DraggableWidget other = widgets.get(i);
            if (other == el || !other.isEnabled()) continue;
            snapOthersBuf.add(new HudSnapEngine.RectBounds(
                    other.getName(), other.getX(), other.getY(), other.getScaledWidth(), other.getScaledHeight()
            ));
        }

        HudSnapEngine.RectBounds target = new HudSnapEngine.RectBounds(
                el.getName(), el.getX(), el.getY(), el.getScaledWidth(), el.getScaledHeight()
        );
        HudSnapEngine.SnapOutcome outcome = HudSnapEngine.computeSnap(target, snapOthersBuf, screenW, screenH);
        if (outcome.xSnapped() || outcome.ySnapped()) {
            el.setPosition(outcome.x(), outcome.y());
        }
        HudSnapEngine.updateGuideStates(guideStates, outcome.matchedGuides(), dt);
    }

    private void renderSnapGuides(GuiGraphicsExtractor context) {
        if (guideStates.isEmpty()) return;

        int[] pair = new int[2];
        ThemeManager.getInstance().getGradientPair(ThemeShimmerScope.HUD_WIDGETS, 0, 30, pair);
        int baseCore = ColorUtils.interpolateColor(pair[0], pair[1], 0.5f);

        for (int i = 0, n = guideStates.size(); i < n; i++) {
            HudSnapEngine.GuideState state = guideStates.get(i);
            float a = state.getAlpha();
            if (a <= 0.01f) continue;

            HudSnapEngine.SnapGuide line = state.getGuide();
            int coreColor = ColorUtils.withAlpha(baseCore, Math.round(255.0f * a));
            int glowColor = ColorUtils.withAlpha(baseCore, Math.round(85.0f * a));
            int dotColor = SystemTheme.fade(SystemTheme.foreground(), a);

            if (line.vertical()) {
                float h = Math.max(1.0f, line.y2() - line.y1());
                Render2DHelper.drawRect(context, line.x1() - 1.5f, line.y1(), 3.0f, h, glowColor);
                Render2DHelper.drawRect(context, line.x1() - 0.5f, line.y1(), 1.0f, h, coreColor);
                Render2DHelper.drawCircle(context, line.x1(), (line.y1() + line.y2()) * 0.5f, 2.5f, dotColor);
            } else {
                float w = Math.max(1.0f, line.x2() - line.x1());
                Render2DHelper.drawRect(context, line.x1(), line.y1() - 1.5f, w, 3.0f, glowColor);
                Render2DHelper.drawRect(context, line.x1(), line.y1() - 0.5f, w, 1.0f, coreColor);
                Render2DHelper.drawCircle(context, (line.x1() + line.x2()) * 0.5f, line.y1(), 2.5f, dotColor);
            }
        }
    }

    private void renderEditorHintBanner(GuiGraphicsExtractor context, float screenW, float screenH) {
        String hint = "HUD Layout Editor • Drag with LMB (8px Snap) • RMB for Widget Options";
        float scale = 0.72f;
        float textW = Render2DHelper.getTextWidth(hint, scale);
        float boxW = textW + 16.0f;
        float boxH = 14.0f;
        float boxX = (screenW - boxW) * 0.5f;
        float boxY = screenH - 36.0f;

        int accent = ThemeManager.getInstance().getAccentColor(ThemeShimmerScope.HUD_WIDGETS, 0);
        Render2DHelper.drawRoundedRectFloat(context, boxX, boxY, boxW, boxH, 4.0f,
                SystemTheme.fade(SystemTheme.surface(), 0.90f));
        Render2DHelper.drawRoundedOutlineFloat(context, boxX, boxY, boxW, boxH, 4.0f, 1.0f,
                ColorUtils.withAlpha(accent, 140));
        Render2DHelper.drawScaledText(context, hint, boxX + 8.0f, boxY + 3.5f, SystemTheme.foreground(), scale, false);
    }

    public void onMousePress(int button) {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.getWindow() == null || mc.gui == null) return;
        boolean inChat = mc.gui.screen() instanceof ChatScreen;
        boolean inGui = mc.gui.screen() instanceof ClickGuiScreen;
        if (!inChat && !inGui) {
            editorOverlay.close();
            return;
        }
        boolean inHudEditorMode = inGui && ClickGuiScreen.isHudEditorModeActive();
        InterfaceModule iface = InterfaceModule.getInstance();
        boolean menuAllowed = inHudEditorMode || iface == null || iface.isRightClickMenuEnabled();
        if (!menuAllowed) {
            editorOverlay.close();
            return;
        }

        float screenW = mc.getWindow().getGuiScaledWidth();
        float screenH = mc.getWindow().getGuiScaledHeight();
        float mx = (float) mc.mouseHandler.getScaledXPos(mc.getWindow());
        float my = (float) mc.mouseHandler.getScaledYPos(mc.getWindow());

        if (inGui && !inHudEditorMode && ClickGuiScreen.isMouseOverWindow(mx, my)) {
            return;
        }
        if (inHudEditorMode && ClickGuiWindowController.isOverHudEditorBar(mx, my, (int) screenW)) {
            editorOverlay.close();
            return;
        }

        if (editorOverlay.isOpen()) {
            if (editorOverlay.isPointInside(mx, my)) {
                if (button == 0 || button == 1) {
                    editorOverlay.handleMousePress(mx, my, button, screenW, screenH, this);
                }
                return;
            } else if (button == 0) {
                editorOverlay.close();
                return;
            }
        }

        if (button == 1) {
            DraggableWidget hit = null;
            for (int i = widgets.size() - 1; i >= 0; i--) {
                DraggableWidget w = widgets.get(i);
                if (w.isEnabled() && w.isHovered(mx, my)) {
                    hit = w;
                    break;
                }
            }
            if (hit != null) {
                if (editorOverlay.isOpen() && editorOverlay.getTargetWidget() == hit) {
                    editorOverlay.close();
                } else {
                    editorOverlay.open(hit);
                }
            } else {
                editorOverlay.close();
            }
        } else {
            editorOverlay.close();
        }
    }

    public boolean onMouseScroll(double verticalAmount) {
        if (verticalAmount == 0.0) return false;
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.getWindow() == null || mc.gui == null) return false;
        boolean inChat = mc.gui.screen() instanceof ChatScreen;
        boolean inGui = mc.gui.screen() instanceof ClickGuiScreen;
        if (!inChat && !inGui) return false;

        float mx = (float) mc.mouseHandler.getScaledXPos(mc.getWindow());
        float my = (float) mc.mouseHandler.getScaledYPos(mc.getWindow());
        boolean inHudEditorMode = inGui && ClickGuiScreen.isHudEditorModeActive();
        if (inGui && !inHudEditorMode && ClickGuiScreen.isMouseOverWindow(mx, my)) return false;

        if (editorOverlay.isOpen() && editorOverlay.isPointInside(mx, my)) {
            editorOverlay.handleMouseScroll(verticalAmount);
            return true;
        }

        for (int i = widgets.size() - 1; i >= 0; i--) {
            DraggableWidget w = widgets.get(i);
            if (w.isEnabled() && w.isHovered(mx, my)) {
                w.setScale(w.getScale() + (verticalAmount > 0 ? 0.05f : -0.05f));
                ConfigManager.getInstance().saveHudChangeQuietly();
                return true;
            }
        }
        return false;
    }

    /**
     * Pure-Java HUD entrance animation transform helper.
     * Writes {@code [scale, dx, dy, alpha]} into {@code out4}.
     */
    public static void computeHudAnimTransform(String style, float progress, float[] out4) {
        if (out4 == null || out4.length < 4) return;
        float p = Math.max(0.0f, Math.min(1.0f, progress));
        String mode = style != null ? style : "Scale Pop";
        switch (mode) {
            case "Off" -> {
                out4[0] = 1.0f;
                out4[1] = 0.0f;
                out4[2] = 0.0f;
                out4[3] = p > 0.5f ? 1.0f : 0.0f;
            }
            case "Bounce" -> {
                float c1 = 1.70158f;
                float c3 = c1 + 1.0f;
                float pm1 = p - 1.0f;
                float e = 1.0f + c3 * pm1 * pm1 * pm1 + c1 * pm1 * pm1;
                out4[0] = 0.72f + (1.0f - 0.72f) * e;
                out4[1] = 0.0f;
                out4[2] = 0.0f;
                out4[3] = Math.max(0.0f, Math.min(1.0f, p * 1.4f));
            }
            case "Slide Up" -> {
                float inv = 1.0f - p;
                float e = 1.0f - inv * inv * inv;
                out4[0] = 0.94f + 0.06f * e;
                out4[1] = 0.0f;
                out4[2] = (1.0f - e) * 14.0f;
                out4[3] = e;
            }
            case "Slide Down" -> {
                float inv = 1.0f - p;
                float e = 1.0f - inv * inv * inv;
                out4[0] = 0.94f + 0.06f * e;
                out4[1] = 0.0f;
                out4[2] = -(1.0f - e) * 14.0f;
                out4[3] = e;
            }
            case "Fade" -> {
                float inv = 1.0f - p;
                float e = 1.0f - inv * inv * inv;
                out4[0] = 0.96f + 0.04f * e;
                out4[1] = 0.0f;
                out4[2] = 0.0f;
                out4[3] = e;
            }
            default -> { // Scale Pop
                float inv = 1.0f - p;
                float e = 1.0f - inv * inv * inv;
                out4[0] = 0.78f + 0.22f * e;
                out4[1] = 0.0f;
                out4[2] = 0.0f;
                out4[3] = e;
            }
        }
    }

    public List<Module> getHudModules() {
        return hudModules;
    }
}
