package dev.opticumeclient.client.ui.menu;

import com.mojang.blaze3d.platform.InputConstants;
import dev.opticumeclient.client.gui.ClickGuiScreen;
import dev.opticumeclient.client.render.KawaseBlurRenderer;
import dev.opticumeclient.client.render.TextureAssets;
import dev.opticumeclient.client.services.media.AudioSpectrumBridge;
import dev.opticumeclient.client.services.media.SmtcBridge;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen;
import net.minecraft.client.gui.screens.options.OptionsScreen;
import net.minecraft.client.gui.screens.worldselection.SelectWorldScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.multiplayer.ServerList;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import org.joml.Matrix3x2fStack;

import java.util.concurrent.CompletableFuture;

/**
 * OpticumeClient Main Menu coordinator delegating layout, views, and gallery overlay
 * to {@link MenuLayoutCalculator}, {@link DesireMenuView}, {@link OsuLazerMenuView}, and {@link MenuGalleryOverlay}.
 */
public class OpticumeMainMenuScreen extends Screen {
    private static final float PRESS_DELAY = 0.14f;
    private static volatile boolean bypassNextTitleScreen;

    private final MenuLayoutCalculator layout = new MenuLayoutCalculator();
    private final MenuSpring parallaxX = new MenuSpring();
    private final MenuSpring parallaxY = new MenuSpring();

    private final MenuMusicWidget musicWidget = new MenuMusicWidget();
    private final OsuLazerMenuView lazerView = new OsuLazerMenuView(new OsuLazerMenuView.Host() {
        @Override
        public void runAction(int id) {
            executeLazerAction(id);
        }

        @Override
        public void playClick() {
            OpticumeMainMenuScreen.this.playClick();
        }
    });

    private final MenuGalleryOverlay galleryOverlay;
    private final DesireMenuView desireView;

    private volatile String worldsHint = "";
    private volatile String serversHint = "";

    private float time = 0.0f;
    private final float[] menuAudioBands = new float[4];
    private float smoothMenuBeat = 0.0f;
    private int wallpaperFrom = 0;
    private int wallpaperShown = 0;
    private float wallpaperFade = 1.0f;
    private int pendingAction = -1;
    private float pendingTimer = 0.0f;
    private long lastNanos = System.nanoTime();

    public OpticumeMainMenuScreen() {
        super(Component.literal("OpticumeClient Menu"));
        this.wallpaperShown = MenuWallpapers.selectedIndex();
        this.wallpaperFrom = this.wallpaperShown;
        this.galleryOverlay = new MenuGalleryOverlay(new MenuGalleryOverlay.Host() {
            @Override
            public void playClick() {
                OpticumeMainMenuScreen.this.playClick();
            }

            @Override
            public void showWallpaper(int index) {
                OpticumeMainMenuScreen.this.showWallpaper(index);
            }
        }, this.wallpaperShown);

        this.desireView = new DesireMenuView(new DesireMenuView.Host() {
            @Override
            public void playClick() {
                OpticumeMainMenuScreen.this.playClick();
            }

            @Override
            public void onButtonTriggered(int index) {
                pendingAction = index;
                pendingTimer = 0.0f;
            }

            @Override
            public void openAltScreen() {
                if (minecraft != null && minecraft.gui != null) {
                    minecraft.gui.setScreen(new OpticumeAltScreen(OpticumeMainMenuScreen.this));
                }
            }

            @Override
            public void openGalleryScreen() {
                if (minecraft != null && minecraft.gui != null) {
                    minecraft.gui.setScreen(new OpticumeGalleryScreen(OpticumeMainMenuScreen.this));
                }
            }

            @Override
            public void openProxyScreen() {
                if (minecraft != null && minecraft.gui != null) {
                    minecraft.gui.setScreen(new ProxyScreen(OpticumeMainMenuScreen.this));
                }
            }

            @Override
            public void onOsuLazerSelected() {
                lazerView.reset(MenuLayoutPreferences.isOsuStartExpanded());
            }

            @Override
            public String getPlayerName() {
                return (minecraft != null && minecraft.getUser() != null) ? minecraft.getUser().getName() : "Player";
            }

            @Override
            public String getWorldsHint() {
                return worldsHint;
            }

            @Override
            public String getServersHint() {
                return serversHint;
            }

            @Override
            public boolean isGalleryOpen() {
                return galleryOverlay.isOpen();
            }

            @Override
            public boolean hasPendingAction() {
                return pendingAction >= 0;
            }

            @Override
            public int getWallpaperShown() {
                return wallpaperShown;
            }
        });
    }

    public static void requestVanillaBypass() {
        bypassNextTitleScreen = true;
    }

    public static boolean consumeVanillaBypass() {
        boolean v = bypassNextTitleScreen;
        bypassNextTitleScreen = false;
        return v;
    }

    private void refreshStatsAsync() {
        Minecraft mc = this.minecraft != null ? this.minecraft : Minecraft.getInstance();
        if (mc == null) return;
        CompletableFuture.supplyAsync(() -> {
            try {
                if (mc.getLevelSource() != null) {
                    int w = mc.getLevelSource().findLevelCandidates().levels().size();
                    return w == 1 ? "1 world" : (w + " worlds");
                }
            } catch (Throwable ignored) {
            }
            return "";
        }).thenAccept(s -> this.worldsHint = s);

        CompletableFuture.supplyAsync(() -> {
            try {
                ServerList list = new ServerList(mc);
                list.load();
                int c = list.size();
                return c == 1 ? "1 server" : (c + " servers");
            } catch (Throwable ignored) {
            }
            return "";
        }).thenAccept(s -> this.serversHint = s);
    }

    @Override
    protected void init() {
        super.init();
        if (minecraft != null && minecraft.gameRenderer != null) {
            minecraft.gameRenderer.panorama().startSpin();
        }
        this.time = 0.0f;
        this.pendingAction = -1;
        this.wallpaperShown = MenuWallpapers.selectedIndex();
        this.wallpaperFrom = this.wallpaperShown;
        this.wallpaperFade = 1.0f;
        this.galleryOverlay.reset(this.wallpaperShown);
        this.desireView.reset();
        this.layout.resetAnim();
        this.lazerView.reset(MenuLayoutPreferences.isOsuStartExpanded());
        this.lastNanos = System.nanoTime();
        this.layout.recomputeLayout(1.0f, wallpaperShown);
        refreshStatsAsync();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public boolean shouldCloseOnEsc() {
        return false;
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor context, int mouseX, int mouseY, float delta) {
        // Rendered inside extractRenderState for ordered blur stratum composition
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor context, int mouseX, int mouseY, float delta) {
        TextureAssets.ensureInitialized();

        long now = System.nanoTime();
        float dt = Math.min(0.05f, Math.max(0.0001f, (now - lastNanos) / 1.0e9f));
        lastNanos = now;
        time += dt;
        layout.recomputeLayout(dt, wallpaperShown);

        float mxFixed = layout.toFixed(minecraft, mouseX);
        float myFixed = layout.toFixed(minecraft, mouseY);

        float nx = Mth.clamp(mxFixed / Math.max(1.0f, layout.fixedW) * 2.0f - 1.0f, -1.0f, 1.0f);
        float ny = Mth.clamp(myFixed / Math.max(1.0f, layout.fixedH) * 2.0f - 1.0f, -1.0f, 1.0f);
        parallaxX.update(nx, dt, 18.0f, 1.0f);
        parallaxY.update(ny, dt, 18.0f, 1.0f);

        galleryOverlay.update(dt);
        float menuFade = 1.0f - MenuSpring.clamp01(galleryOverlay.getAnimValue());
        MenuLayoutPreferences.MenuLayoutMode activeMode = layout.getCurrentMode(wallpaperShown);
        desireView.updateModeState(activeMode, dt);

        if (wallpaperFade < 1.0f) {
            wallpaperFade = Math.min(1.0f, wallpaperFade + dt / 0.85f);
        }

        if (pendingAction >= 0) {
            pendingTimer += dt;
            if (pendingTimer >= PRESS_DELAY) {
                int act = pendingAction;
                pendingAction = -1;
                pendingTimer = 0.0f;
                executeButton(act);
                return;
            }
        }

        MenuWallpapers.Wallpaper shownWp = MenuWallpapers.get(wallpaperShown);
        if (wallpaperFade < 1.0f) {
            MenuWallpapers.Wallpaper fromWp = MenuWallpapers.get(wallpaperFrom);
            MenuBackdrop.render(context, () -> super.extractPanorama(context, delta),
                    fromWp, width, height, parallaxX.value, parallaxY.value, 1.0f, 1.045f);
            if (shownWp != null && !shownWp.panorama()) {
                MenuBackdrop.renderWallpaperCover(context, shownWp, width, height, parallaxX.value, parallaxY.value, wallpaperFade, 1.045f);
            }
        } else {
            MenuBackdrop.render(context, () -> super.extractPanorama(context, delta),
                    shownWp, width, height, parallaxX.value, parallaxY.value, 1.0f, 1.045f);
        }

        context.nextStratum();
        context.blurBeforeThisStratum();
        KawaseBlurRenderer.requestMenuBlur(1, 0.85f);

        float fixToGui = MenuLayoutCalculator.FIXED_GUI_SCALE / layout.getWindowGuiScale(minecraft);
        Matrix3x2fStack pose = context.pose();
        pose.pushMatrix();
        try {
            pose.scale(fixToGui, fixToGui);

            boolean musicPlaying = SmtcBridge.getInstance().getSnapshot().playing();
            AudioSpectrumBridge audioBridge = AudioSpectrumBridge.getInstance();
            audioBridge.notifyConsumerActive();
            float beat;
            if (audioBridge.isWorkerAlive()) {
                audioBridge.getBands(menuAudioBands);
                float rawBeat = Mth.clamp(menuAudioBands[0] * 0.72f + menuAudioBands[1] * 0.38f, 0.0f, 1.0f);
                float k = rawBeat > smoothMenuBeat ? Math.min(1.0f, dt * 32.0f) : Math.min(1.0f, dt * 10.0f);
                smoothMenuBeat += (rawBeat - smoothMenuBeat) * k;
                beat = Math.max(smoothMenuBeat, musicPlaying ? 0.06f : 0.0f);
            } else {
                beat = musicPlaying
                        ? (float) Math.pow(Math.max(0.0, Math.sin(time * 6.7)), 6.0)
                        : (0.5f + 0.5f * (float) Math.sin(time * 1.6)) * 0.18f;
            }

            if (menuFade > 0.004f) {
                if (activeMode == MenuLayoutPreferences.MenuLayoutMode.OSU_LAZER) {
                    desireView.drawFloatingMotes(context, layout, dt, beat, menuFade);
                    lazerView.render(context, layout.fixedW, layout.fixedH, layout.uiScale, mxFixed, myFixed, dt, time, beat, menuFade);
                } else {
                    desireView.renderNonLazerView(context, layout, musicWidget, activeMode, mxFixed, myFixed, dt, time, beat, menuFade);
                }
                desireView.drawStyleCornerControl(context, layout, mxFixed, myFixed, activeMode, menuFade);
            }
            if (galleryOverlay.getAnimValue() > 0.004f) {
                galleryOverlay.drawOverlay(context, layout, mxFixed, myFixed, dt);
            }
        } finally {
            pose.popMatrix();
        }
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubled) {
        if (ClickGuiScreen.normalizeMouseButton(event.button()) != 0) return super.mouseClicked(event, doubled);
        float mx = layout.toFixed(minecraft, event.x());
        float my = layout.toFixed(minecraft, event.y());

        if (galleryOverlay.isOpen()) {
            return galleryOverlay.mouseClicked(layout, mx, my);
        }
        if (pendingAction >= 0) return true;
        if (desireView.handleStyleCornerClick(layout, mx, my)) {
            return true;
        }

        MenuLayoutPreferences.MenuLayoutMode mode = layout.getCurrentMode(wallpaperShown);
        if (mode == MenuLayoutPreferences.MenuLayoutMode.OSU_LAZER) {
            if (lazerView.mouseClicked(mx, my)) {
                return true;
            }
            return super.mouseClicked(event, doubled);
        }

        if (desireView.mouseClicked(layout, musicWidget, mode, mx, my, time)) {
            return true;
        }
        return super.mouseClicked(event, doubled);
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dragX, double dragY) {
        if (!galleryOverlay.isOpen()) {
            if (layout.getCurrentMode(wallpaperShown) == MenuLayoutPreferences.MenuLayoutMode.OSU_LAZER
                    && lazerView.mouseDragged(layout.toFixed(minecraft, event.x()), layout.toFixed(minecraft, event.y()))) {
                return true;
            }
            return super.mouseDragged(event, dragX, dragY);
        }
        if (!galleryOverlay.isDragging()) return super.mouseDragged(event, dragX, dragY);
        galleryOverlay.mouseDragged(layout, layout.toFixed(minecraft, event.x()));
        return true;
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        if (!galleryOverlay.isDragging()) {
            if (!galleryOverlay.isOpen() && layout.getCurrentMode(wallpaperShown) == MenuLayoutPreferences.MenuLayoutMode.OSU_LAZER
                    && lazerView.mouseReleased(layout.toFixed(minecraft, event.x()), layout.toFixed(minecraft, event.y()))) {
                return true;
            }
            return super.mouseReleased(event);
        }
        galleryOverlay.mouseReleased(layout, layout.toFixed(minecraft, event.x()), layout.toFixed(minecraft, event.y()));
        return true;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
        if (!galleryOverlay.isOpen()) return super.mouseScrolled(mouseX, mouseY, horizontalAmount, verticalAmount);
        galleryOverlay.mouseScrolled(horizontalAmount, verticalAmount);
        return true;
    }

    @Override
    public boolean keyPressed(KeyEvent input) {
        int key = input.key();
        if (galleryOverlay.isOpen()) {
            galleryOverlay.keyPressed(key);
            return true;
        }
        if (layout.getCurrentMode(wallpaperShown) == MenuLayoutPreferences.MenuLayoutMode.OSU_LAZER && lazerView.keyPressed(key)) {
            return true;
        }
        if (key == InputConstants.KEY_ESCAPE) return true;
        return super.keyPressed(input);
    }

    private void showWallpaper(int index) {
        if (index == wallpaperShown) return;
        wallpaperFrom = wallpaperShown;
        wallpaperShown = index;
        wallpaperFade = 0.0f;
    }

    private void executeButton(int index) {
        if (minecraft == null || minecraft.gui == null) return;
        switch (index) {
            case 0 -> minecraft.gui.setScreen(new SelectWorldScreen(this));
            case 1 -> minecraft.gui.setScreen(new JoinMultiplayerScreen(this));
            case 2 -> minecraft.gui.setScreen(new OpticumeAltScreen(this));
            case 3 -> minecraft.gui.setScreen(new OptionsScreen(this, minecraft.options));
            case 4 -> minecraft.stop();
            default -> {
            }
        }
    }

    private void executeLazerAction(int id) {
        if (minecraft == null || minecraft.gui == null) return;
        switch (id) {
            case 5 -> minecraft.gui.setScreen(new OpticumeGalleryScreen(this));
            case 6 -> minecraft.gui.setScreen(new ProxyScreen(this));
            default -> executeButton(id);
        }
    }

    private void playClick() {
        if (minecraft != null && minecraft.getSoundManager() != null) {
            minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
        }
    }
}
