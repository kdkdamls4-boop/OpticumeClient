package dev.opticumeclient.client.ui.menu;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.blaze3d.platform.InputConstants;
import dev.opticumeclient.client.command.CommandFix;
import dev.opticumeclient.client.gui.ClickGuiScreen;
import dev.opticumeclient.client.gui.SystemTheme;
import dev.opticumeclient.client.render.ColorUtils;
import dev.opticumeclient.client.render.KawaseBlurRenderer;
import dev.opticumeclient.client.render.Render2DHelper;
import dev.opticumeclient.client.render.TextureAssets;
import dev.opticumeclient.client.render.ThemeManager;
import dev.opticumeclient.client.render.ThemeShimmerScope;
import dev.opticumeclient.client.services.auth.BanTrackerStore;
import dev.opticumeclient.client.services.auth.MicrosoftOAuthService;
import dev.opticumeclient.client.services.network.ProxyManager;
import dev.opticumeclient.mixin.MinecraftAccessor;
import net.minecraft.client.Minecraft;
import net.minecraft.client.User;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Working offline account switcher styled cleanly in the Desire glass aesthetic.
 * Persists saved nicknames in {@link MenuConfigStore} and switches {@code Minecraft.user}.
 */
public class OpticumeAltScreen extends Screen {
    private static final String[] NAME_PREFIXES = {"Opti", "Nova", "Aura", "Shadow", "Cryo", "Sky", "Velo", "Blade", "Frost", "Kuro"};
    private static final String[] NAME_SUFFIXES = {"PvP", "Ray", "Craft", "Fox", "Z", "MC", "Vibe", "Storm", "Byte", "Core"};
    private record CachedMsaToken(String token, long expiresAtMs) {
    }

    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("dd.MM.yyyy");
    private static final Random RANDOM = new Random();
    private static final AtomicLong AUTH_EPOCH = new AtomicLong(0L);
    private static final AtomicLong OP_SEQ = new AtomicLong(0L);
    private static final Map<String, CachedMsaToken> IN_MEMORY_MSA_TOKENS = new ConcurrentHashMap<>();
    private static final Map<String, Long> DELETED_MSA_SEQ = new ConcurrentHashMap<>();
    private static volatile String activeFlowUuidKey = "";

    private static final class AltEntry {
        final String name;
        boolean favorite;
        final String date;
        boolean msa;
        String uuidStr;
        String token;
        float hover;

        AltEntry(String name, boolean favorite, String date) {
            this(name, favorite, date, false, "", "");
        }

        AltEntry(String name, boolean favorite, String date, boolean msa, String uuidStr, String token) {
            this.name = name;
            this.favorite = favorite;
            this.date = date == null || date.isBlank() ? LocalDate.now().format(DATE_FMT) : date;
            this.msa = msa;
            this.uuidStr = uuidStr == null ? "" : uuidStr;
            this.token = token == null ? "" : token;
        }
    }

    private final Screen parent;
    private final List<AltEntry> entries = new ArrayList<>();
    private String inputName = "";
    private boolean inputFocused = false;
    private String statusMessage = "";
    private long statusTime = 0L;
    private float scroll = 0.0f;
    private float targetScroll = 0.0f;
    private float maxScroll = 0.0f;
    private float openProgress = 0.0f;
    private float openAgeSec = 0.0f;
    private long lastNanos = System.nanoTime();
    private float smoothNormX = 0.0f;
    private float smoothNormY = 0.0f;

    public OpticumeAltScreen(Screen parent) {
        super(Component.literal("AltManager"));
        this.parent = parent;
        loadEntries();
    }

    @Override
    protected void init() {
        super.init();
        loadEntries();
        if (minecraft != null && minecraft.gameRenderer != null) {
            minecraft.gameRenderer.panorama().startSpin();
        }
        lastNanos = System.nanoTime();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor context, int mouseX, int mouseY, float delta) {
        // Rendered inside extractRenderState for full panorama/wallpaper parity
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor context, int mouseX, int mouseY, float delta) {
        TextureAssets.ensureInitialized();
        long now = System.nanoTime();
        float dt = Math.min(0.05f, Math.max(0.0001f, (now - lastNanos) / 1.0e9f));
        lastNanos = now;

        openProgress = Math.min(1.0f, openProgress + dt * 5.0f);
        openAgeSec += dt;
        float reveal = openProgress * openProgress * (3.0f - 2.0f * openProgress);
        scroll += (targetScroll - scroll) * (1.0f - (float) Math.exp(-16.0f * dt));

        if (minecraft != null) {
            if (inputFocused) minecraft.textInputManager().startTextInput(this);
            else minecraft.textInputManager().stopTextInput(this);
        }

        float targetNormX = (mouseX / Math.max(1.0f, (float) width) - 0.5f) * 2.0f;
        float targetNormY = (mouseY / Math.max(1.0f, (float) height) - 0.5f) * 2.0f;
        float parFactor = 1.0f - (float) Math.exp(-dt * 12.0f);
        smoothNormX += (targetNormX - smoothNormX) * parFactor;
        smoothNormY += (targetNormY - smoothNormY) * parFactor;

        // Stratum 0: Fullscreen MenuBackdrop
        MenuBackdrop.render(context, () -> super.extractPanorama(context, delta),
                MenuWallpapers.selected(), width, height, smoothNormX, smoothNormY, 1.0f, 1.05f);
        // Stratum 1: Capture & light Kawase-blur Stratum 0 before drawing luminous Liquid Glass UI
        context.nextStratum();
        context.blurBeforeThisStratum();
        KawaseBlurRenderer.requestMenuBlur(1, 0.75f);

        // Panel geometry
        float panelW = Math.min(390.0f, width - 32.0f);
        float panelH = Math.min(310.0f, height - 32.0f);
        float panelX = (width - panelW) * 0.5f;
        float panelY = (height - panelH) * 0.5f + (1.0f - reveal) * 12.0f;
        boolean dark = OpticumeButtonStyle.resolveEffectiveDarkMode();
        OpticumeButtonStyle.ButtonPalette pal = OpticumeButtonStyle.getCurrentButtonPalette(true, 0);
        boolean shadow = pal.textShadow();
        int accent = ThemeManager.getInstance().getAccentColor(ThemeShimmerScope.VANILLA_UI, 0);
        int uiAccent = dark ? accent : SystemTheme.ensureContrastOn(accent, pal.bgIdle());

        Render2DHelper.drawGlow(context, panelX, panelY + 3.0f, panelW, panelH, 12.0f,
                ColorUtils.withAlpha(0xFF000000, Math.round((dark ? 52 : 24) * reveal)));
        Render2DHelper.drawBlurredRoundedRect(context, panelX, panelY, panelW, panelH, 14.0f,
                dark ? 0x100A0E18 : 0x8AF4F7FC, reveal);
        Render2DHelper.drawRoundedRectFloat(context, panelX, panelY, panelW, panelH, 14.0f,
                ColorUtils.withAlpha(dark ? 0xFFFFFFFF : 0xFFF4F7FC, Math.round((dark ? 16 : 196) * reveal)));
        Render2DHelper.drawRect(context, panelX + 16.0f, panelY + 1.0f, panelW - 32.0f, 0.8f,
                ColorUtils.withAlpha(0xFFFFFFFF, Math.round((dark ? 34 : 110) * reveal)));
        Render2DHelper.drawRoundedOutlineFloat(context, panelX, panelY, panelW, panelH, 14.0f, 0.65f,
                ColorUtils.withAlpha(dark ? 0xFFFFFFFF : 0xFF0F172A, Math.round((dark ? 42 : 48) * reveal)));

        // Header in EternalHeaven script font + glass pills
        float pad = 14.0f;
        boolean compact = panelW < 340.0f;
        float titleSize = compact ? 15.5f : 21.5f;
        OpticumeButtonStyle.drawScriptTitle(context, compact ? "Alts" : "AltManager",
                panelX + pad, panelY + (compact ? 11.0f : 8.5f), titleSize, pal.textIdle(), reveal, openAgeSec, shadow);

        float backW = compact ? 42.0f : 54.0f;
        float backH = 20.0f;
        float backX = panelX + panelW - pad - backW;
        float backY = panelY + 11.0f;
        boolean backHov = isInside(mouseX, mouseY, backX, backY, backW, backH);
        OpticumeButtonStyle.renderGlassButton(context, "alt_back", backX, backY, backW, backH,
                true, false, backHov, 0, reveal);
        OpticumeButtonStyle.drawUiCenteredText(context, "Back", backX + backW * 0.5f, backY + 6.5f, 7.2f,
                OpticumeButtonStyle.resolveGlassButtonTextColor("alt_back", true, false, 0, reveal), shadow);

        float proxyW = compact ? 44.0f : 56.0f;
        float proxyX = backX - proxyW - (compact ? 4.0f : 6.0f);
        boolean proxyOn = ProxyManager.getInstance().isEnabled();
        OpticumeButtonStyle.renderGlassButton(context, "alt_proxy", proxyX, backY, proxyW, backH,
                true, proxyOn, isInside(mouseX, mouseY, proxyX, backY, proxyW, backH), 0xFF4ADE80, reveal);
        int proxyTxt = OpticumeButtonStyle.resolveGlassButtonTextColor("alt_proxy", true, proxyOn, 0xFF4ADE80, reveal);
        if (proxyOn && !isInside(mouseX, mouseY, proxyX, backY, proxyW, backH)) {
            proxyTxt = ColorUtils.withAlpha(dark ? 0xFF86EFAC : 0xFF15803D, Math.round(240 * reveal));
        }
        OpticumeButtonStyle.drawUiCenteredText(context, proxyOn ? "Proxy*" : "Proxy", proxyX + proxyW * 0.5f, backY + 6.5f, 7.2f,
                proxyTxt, shadow);

        float msW = compact ? 50.0f : 66.0f;
        float msX = proxyX - msW - (compact ? 4.0f : 6.0f);
        boolean msBusy = MicrosoftOAuthService.getInstance().isRunning();
        OpticumeButtonStyle.renderGlassButton(context, "alt_ms", msX, backY, msW, backH,
                true, msBusy, isInside(mouseX, mouseY, msX, backY, msW, backH), 0xFF38BDF8, reveal);
        int msTxt = OpticumeButtonStyle.resolveGlassButtonTextColor("alt_ms", true, msBusy, 0xFF38BDF8, reveal);
        if (!isInside(mouseX, mouseY, msX, backY, msW, backH)) {
            int idleTint = msBusy ? (dark ? 0xFFFACC15 : 0xFFB45309) : (dark ? 0xFFBAE6FD : 0xFF0369A1);
            msTxt = ColorUtils.withAlpha(idleTint, Math.round(245 * reveal));
        }
        OpticumeButtonStyle.drawUiCenteredText(context, msBusy ? "Auth..." : (compact ? "MS" : "MS Login"), msX + msW * 0.5f, backY + 6.5f, 7.2f,
                msTxt, shadow);

        // Active account card (frosted glass)
        String currentName = (minecraft != null && minecraft.getUser() != null) ? minecraft.getUser().getName() : "Player";
        UUID currentUuid = UUIDUtil.createOfflinePlayerUUID(currentName);
        float cardY = panelY + 38.0f;
        float cardH = 38.0f;
        float innerW = panelW - pad * 2.0f;

        Render2DHelper.drawRoundedRectFloat(context, panelX + pad, cardY, innerW, cardH, 10.0f,
                ColorUtils.withAlpha(dark ? 0xFFFFFFFF : 0xFFE8EEF8, Math.round((dark ? 20 : 185) * reveal)));
        Render2DHelper.drawRect(context, panelX + pad + 10.0f, cardY + 0.8f, innerW - 20.0f, 0.7f,
                ColorUtils.withAlpha(0xFFFFFFFF, Math.round((dark ? 32 : 95) * reveal)));
        Render2DHelper.drawRoundedOutlineFloat(context, panelX + pad, cardY, innerW, cardH, 10.0f, 0.65f,
                ColorUtils.withAlpha(uiAccent, Math.round(140 * reveal)));

        Render2DHelper.drawPlayerHeadByUuid(context, currentUuid, Math.round(panelX + pad + 7), Math.round(cardY + 7), 24, reveal);
        OpticumeButtonStyle.drawUiText(context, currentName, panelX + pad + 39.0f, cardY + 9.0f, 8.2f,
                ColorUtils.withAlpha(pal.textIdle(), Math.round(248 * reveal)), shadow);
        OpticumeButtonStyle.drawUiText(context, "Active Session", panelX + pad + 39.0f, cardY + 21.5f, 6.4f,
                ColorUtils.withAlpha(pal.textMuted(), Math.round(220 * reveal)), shadow);

        // Input row: [ Nickname input ] [ Login ] [ Random ]
        float rowY = cardY + cardH + 10.0f;
        float rowH = 24.0f;
        float rndW = 58.0f;
        float loginW = 54.0f;
        float gap = 6.0f;
        float inputW = innerW - rndW - loginW - gap * 2.0f;

        boolean inputHov = isInside(mouseX, mouseY, panelX + pad, rowY, inputW, rowH);
        int inputBg = dark
                ? ColorUtils.withAlpha(0xFFFFFFFF, Math.round((inputFocused ? 28 : (inputHov ? 22 : 16)) * reveal))
                : ColorUtils.withAlpha(0xFFFFFFFF, Math.round((inputFocused ? 235 : (inputHov ? 220 : 200)) * reveal));
        int inputBorder = inputFocused
                ? ColorUtils.withAlpha(uiAccent, Math.round(180 * reveal))
                : ColorUtils.withAlpha(dark ? 0xFFFFFFFF : 0xFF0F172A, Math.round((inputHov ? 64 : 42) * reveal));
        Render2DHelper.drawRoundedRectFloat(context, panelX + pad, rowY, inputW, rowH, 8.0f, inputBg);
        Render2DHelper.drawRoundedOutlineFloat(context, panelX + pad, rowY, inputW, rowH, 8.0f, 0.65f, inputBorder);

        String displayInput = inputName.isEmpty() && !inputFocused ? "Enter nickname (3-16 chars)..." : inputName;
        String caret = inputFocused && (System.currentTimeMillis() / 500L) % 2L == 0 ? "|" : "";
        int inputTextColor = inputName.isEmpty() && !inputFocused
                ? ColorUtils.withAlpha(pal.textMuted(), Math.round(190 * reveal))
                : ColorUtils.withAlpha(pal.textIdle(), Math.round(248 * reveal));
        String rawInput = displayInput + caret;
        String shownInput = (inputName.isEmpty() && !inputFocused)
                ? OpticumeButtonStyle.trimUiText(rawInput, inputW - 16.0f, 7.2f)
                : OpticumeButtonStyle.tailScrollUiText(rawInput, inputW - 16.0f, 7.2f);
        OpticumeButtonStyle.drawUiText(context, shownInput, panelX + pad + 8.0f, rowY + 8.2f, 7.2f, inputTextColor, shadow);

        float loginX = panelX + pad + inputW + gap;
        boolean loginHov = isInside(mouseX, mouseY, loginX, rowY, loginW, rowH);
        boolean canLogin = !inputName.isBlank();
        OpticumeButtonStyle.renderGlassButton(context, "alt_login", loginX, rowY, loginW, rowH,
                canLogin, false, loginHov, accent, reveal);
        OpticumeButtonStyle.drawUiCenteredText(context, "Login", loginX + loginW * 0.5f, rowY + 8.2f, 7.2f,
                OpticumeButtonStyle.resolveGlassButtonTextColor("alt_login", canLogin, false, accent, reveal), shadow);

        float rndX = loginX + loginW + gap;
        boolean rndHov = isInside(mouseX, mouseY, rndX, rowY, rndW, rowH);
        OpticumeButtonStyle.renderGlassButton(context, "alt_random", rndX, rowY, rndW, rowH,
                true, false, rndHov, accent, reveal);
        OpticumeButtonStyle.drawUiCenteredText(context, "Random", rndX + rndW * 0.5f, rowY + 8.2f, 7.2f,
                OpticumeButtonStyle.resolveGlassButtonTextColor("alt_random", true, false, accent, reveal), shadow);

        // Saved accounts list
        String devCode = MicrosoftOAuthService.getInstance().getActiveUserCode();
        String devUrl = MicrosoftOAuthService.getInstance().getActiveVerifyUrl();
        boolean hasDeviceBanner = !devCode.isEmpty() && !devUrl.isEmpty();
        float bannerH = 30.0f;
        float listY = rowY + rowH + 10.0f;
        float listH = (panelY + panelH - pad - 14.0f - (hasDeviceBanner ? bannerH + 4.0f : 0.0f)) - listY;
        float itemH = 28.0f;
        float itemGap = 5.0f;
        float totalListH = Math.max(0.0f, entries.size() * (itemH + itemGap) - itemGap);
        maxScroll = Math.max(0.0f, totalListH - listH);
        targetScroll = Mth.clamp(targetScroll, 0.0f, maxScroll);
        scroll = Mth.clamp(scroll, 0.0f, maxScroll);

        context.enableScissor(Math.round(panelX + pad), Math.round(listY), Math.round(panelX + panelW - pad), Math.round(listY + listH));
        try {
            if (entries.isEmpty()) {
                OpticumeButtonStyle.drawUiCenteredText(context, "No saved alts yet — type a name and click Login",
                        panelX + panelW * 0.5f, listY + listH * 0.4f, 7.2f,
                        ColorUtils.withAlpha(pal.textMuted(), Math.round(210 * reveal)), shadow);
            } else {
                for (int i = 0; i < entries.size(); i++) {
                    AltEntry entry = entries.get(i);
                    float iy = listY + i * (itemH + itemGap) - scroll;
                    if (iy + itemH < listY || iy > listY + listH) continue;

                    boolean activeAcc = entry.name.equalsIgnoreCase(currentName);
                    boolean rowHov = isInside(mouseX, mouseY, panelX + pad, iy, innerW, itemH);
                    entry.hover += ((rowHov ? 1.0f : 0.0f) - entry.hover) * (1.0f - (float) Math.exp(-14.0f * dt));

                    int rowBg = activeAcc
                            ? ColorUtils.withAlpha(uiAccent, Math.round((dark ? 44 : 36) * reveal))
                            : (dark
                                ? ColorUtils.withAlpha(0xFFFFFFFF, Math.round(Mth.lerp(entry.hover, 14.0f, 30.0f) * reveal))
                                : ColorUtils.withAlpha(0xFFFFFFFF, Math.round(Mth.lerp(entry.hover, 170.0f, 225.0f) * reveal)));
                    int rowOutline = activeAcc
                            ? ColorUtils.withAlpha(uiAccent, Math.round(165 * reveal))
                            : ColorUtils.withAlpha(dark ? 0xFFFFFFFF : 0xFF0F172A, Math.round(Mth.lerp(entry.hover, 26.0f, 56.0f) * reveal));

                    Render2DHelper.drawRoundedRectFloat(context, panelX + pad, iy, innerW, itemH, 9.0f, rowBg);
                    Render2DHelper.drawRoundedOutlineFloat(context, panelX + pad, iy, innerW, itemH, 9.0f, 0.6f, rowOutline);

                    UUID accUuid = UUIDUtil.createOfflinePlayerUUID(entry.name);
                    Render2DHelper.drawPlayerHeadByUuid(context, accUuid, Math.round(panelX + pad + 6), Math.round(iy + 5), 18, reveal);
                    float textLeft = panelX + pad + 30.0f;
                    float textMaxW = Math.max(24.0f, (panelX + pad + innerW - 72.0f) - textLeft);
                    String msaSuffix = entry.msa ? " [MSA]" : "";
                    float msaReserve = entry.msa ? OpticumeButtonStyle.getUiTextWidth(msaSuffix, 6.4f) + 4.0f : 0.0f;
                    String shownEntryName = OpticumeButtonStyle.trimUiText(entry.name, Math.max(18.0f, textMaxW - msaReserve), 7.6f);
                    OpticumeButtonStyle.drawUiText(context, shownEntryName, textLeft, iy + 5.8f, 7.6f,
                            ColorUtils.withAlpha(pal.textIdle(), Math.round(248 * reveal)), shadow);
                    if (entry.msa) {
                        float nw = OpticumeButtonStyle.getUiTextWidth(shownEntryName, 7.6f);
                        OpticumeButtonStyle.drawUiText(context, "[MSA]", textLeft + nw + 4.0f, iy + 6.4f, 6.4f,
                                ColorUtils.withAlpha(dark ? 0xFF7DD3FC : 0xFF0369A1, Math.round(240 * reveal)), shadow);
                    }

                    BanTrackerStore.BanEntry ban = BanTrackerStore.getInstance().getBan(entry.name);
                    String subText = (ban != null)
                            ? ("BANNED" + (!ban.server().isBlank() ? " · " + ban.server() : ""))
                            : ((activeAcc ? "Active · " : "") + entry.date);
                    int subCol = ban != null
                            ? (dark ? 0xFFFCA5A5 : 0xFFB91C1C)
                            : pal.textMuted();
                    OpticumeButtonStyle.drawUiText(context, OpticumeButtonStyle.trimUiText(subText, textMaxW, 6.0f),
                            textLeft, iy + 16.5f, 6.0f,
                            ColorUtils.withAlpha(subCol, Math.round((ban != null ? 235 : 210) * reveal)), shadow);

                    // Ban toggle, Favorite star & Delete buttons
                    float delX = panelX + pad + innerW - 20.0f;
                    float starX = delX - 20.0f;
                    float banX = starX - 26.0f;
                    float btnY = iy + 6.0f;

                    boolean banHov = isInside(mouseX, mouseY, banX, btnY, 24.0f, 16.0f);
                    int banBgCol = ban != null ? 0xFFEF4444 : (dark ? 0xFFFFFFFF : 0xFF0F172A);
                    Render2DHelper.drawRoundedRectFloat(context, banX, btnY + 1.0f, 24.0f, 14.0f, 4.5f,
                            ColorUtils.withAlpha(banBgCol, Math.round((ban != null ? 78 : (banHov ? 36 : 16)) * reveal)));
                    int banTxtCol = ban != null
                            ? (dark ? 0xFFFEE2E2 : 0xFF991B1B)
                            : pal.textMuted();
                    OpticumeButtonStyle.drawUiCenteredText(context, "BAN", banX + 12.0f, btnY + 4.8f, 5.8f,
                            ColorUtils.withAlpha(banTxtCol, Math.round(235 * reveal)), shadow);

                    int starTint = entry.favorite
                            ? ColorUtils.withAlpha(dark ? 0xFFFACC15 : 0xFFD97706, Math.round(245 * reveal))
                            : ColorUtils.withAlpha(dark ? 0xFFFFFFFF : 0xFF334155, Math.round((rowHov ? 185 : 105) * reveal));
                    Render2DHelper.drawTexture(context, entry.favorite ? TextureAssets.ICON_STAR_FILLED : TextureAssets.ICON_FAVORITES,
                            starX + 2.0f, btnY + 2.0f, 12.0f, 12.0f, starTint);

                    // Delete button
                    boolean delHov = isInside(mouseX, mouseY, delX, btnY, 16.0f, 16.0f);
                    int delCol = delHov ? (dark ? 0xFFF87171 : 0xFFDC2626) : pal.textMuted();
                    OpticumeButtonStyle.drawUiCenteredText(context, "×", delX + 8.0f, btnY + 3.8f, 8.2f,
                            ColorUtils.withAlpha(delCol, Math.round((delHov ? 255 : 190) * reveal)), shadow);
                }
            }
        } finally {
            context.disableScissor();
        }
        OpticumeButtonStyle.drawGlassScrollThumb(context, panelX + panelW - pad + 2.0f, listY, listH, scroll, maxScroll, reveal);

        if (hasDeviceBanner) {
            float bannerY = listY + listH + 4.0f;
            boolean banHov = isInside(mouseX, mouseY, panelX + pad, bannerY, innerW, bannerH);
            Render2DHelper.drawRoundedRectFloat(context, panelX + pad, bannerY, innerW, bannerH, 8.0f,
                    ColorUtils.withAlpha(uiAccent, Math.round((banHov ? 44 : 28) * reveal)));
            Render2DHelper.drawRoundedOutlineFloat(context, panelX + pad, bannerY, innerW, bannerH, 8.0f, 0.6f,
                    ColorUtils.withAlpha(uiAccent, Math.round(150 * reveal)));
            OpticumeButtonStyle.drawUiText(context, "MS Code: " + devCode + "  (click to copy)",
                    panelX + pad + 8.0f, bannerY + 5.0f, 6.8f,
                    ColorUtils.withAlpha(pal.textIdle(), Math.round(248 * reveal)), shadow);
            OpticumeButtonStyle.drawUiText(context, devUrl,
                    panelX + pad + 8.0f, bannerY + 16.5f, 6.2f,
                    ColorUtils.withAlpha(dark ? 0xFF93C5FD : 0xFF1D4ED8, Math.round(235 * reveal)), shadow);
        }

        // Status toast footer
        long statusTtl = MicrosoftOAuthService.getInstance().isRunning() ? 60000L : 4500L;
        if (!statusMessage.isEmpty() && System.currentTimeMillis() - statusTime < statusTtl) {
            OpticumeButtonStyle.drawUiCenteredText(context, Render2DHelper.trimToWidth(statusMessage, 1.0f, innerW),
                    panelX + panelW * 0.5f, panelY + panelH - 13.5f, 6.8f,
                    ColorUtils.withAlpha(dark ? 0xFF86EFAC : 0xFF15803D, Math.round(240 * reveal)), shadow);
        }
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent click, boolean doubled) {
        int btn = ClickGuiScreen.normalizeMouseButton(click.button());
        if (btn != 0) return super.mouseClicked(click, doubled);
        double mx = click.x();
        double my = click.y();

        float panelW = Math.min(390.0f, width - 32.0f);
        float panelH = Math.min(310.0f, height - 32.0f);
        float panelX = (width - panelW) * 0.5f;
        float panelY = (height - panelH) * 0.5f;
        float pad = 14.0f;
        float innerW = panelW - pad * 2.0f;

        // Back, Proxy & MS Login buttons
        boolean compact = panelW < 340.0f;
        float backW = compact ? 42.0f : 54.0f;
        float backH = 20.0f;
        float backX = panelX + panelW - pad - backW;
        float backY = panelY + 11.0f;
        if (isInside(mx, my, backX, backY, backW, backH)) {
            playClick();
            onClose();
            return true;
        }
        float proxyW = compact ? 44.0f : 56.0f;
        float proxyX = backX - proxyW - (compact ? 4.0f : 6.0f);
        if (isInside(mx, my, proxyX, backY, proxyW, backH)) {
            playClick();
            if (minecraft != null && minecraft.gui != null) {
                minecraft.gui.setScreen(new ProxyScreen(this));
            }
            return true;
        }
        float msW = compact ? 50.0f : 66.0f;
        float msX = proxyX - msW - (compact ? 4.0f : 6.0f);
        if (isInside(mx, my, msX, backY, msW, backH)) {
            playClick();
            startMsaAuthFlow(null, null);
            return true;
        }

        // Input row
        float rowY = panelY + 38.0f + 38.0f + 10.0f;
        float rowH = 24.0f;
        float rndW = 58.0f;
        float loginW = 54.0f;
        float gap = 6.0f;
        float inputW = innerW - rndW - loginW - gap * 2.0f;

        if (isInside(mx, my, panelX + pad, rowY, inputW, rowH)) {
            inputFocused = true;
            return true;
        }
        inputFocused = false;

        float loginX = panelX + pad + inputW + gap;
        if (isInside(mx, my, loginX, rowY, loginW, rowH)) {
            if (!inputName.isBlank()) {
                playClick();
                loginAndSave(inputName.trim());
                inputName = "";
            }
            return true;
        }

        float rndX = loginX + loginW + gap;
        if (isInside(mx, my, rndX, rowY, rndW, rowH)) {
            playClick();
            String rnd = generateRandomName();
            loginAndSave(rnd);
            return true;
        }

        // List rows
        String devCode = MicrosoftOAuthService.getInstance().getActiveUserCode();
        String devUrl = MicrosoftOAuthService.getInstance().getActiveVerifyUrl();
        boolean hasDeviceBanner = !devCode.isEmpty() && !devUrl.isEmpty();
        float bannerH = 30.0f;
        float listY = rowY + rowH + 10.0f;
        float listH = (panelY + panelH - pad - 14.0f - (hasDeviceBanner ? bannerH + 4.0f : 0.0f)) - listY;
        if (hasDeviceBanner) {
            float bannerY = listY + listH + 4.0f;
            if (isInside(mx, my, panelX + pad, bannerY, innerW, bannerH)) {
                playClick();
                Minecraft mc = Minecraft.getInstance();
                if (mc != null && mc.keyboardHandler != null) {
                    mc.keyboardHandler.setClipboard(devCode);
                }
                status("Copied code " + devCode + " · open " + devUrl);
                return true;
            }
        }
        float itemH = 28.0f;
        float itemGap = 5.0f;
        if (isInside(mx, my, panelX + pad, listY, innerW, listH)) {
            for (int i = 0; i < entries.size(); i++) {
                float iy = listY + i * (itemH + itemGap) - scroll;
                if (my >= iy && my <= iy + itemH) {
                    float delX = panelX + pad + innerW - 20.0f;
                    float starX = delX - 20.0f;
                    float banX = starX - 26.0f;
                    AltEntry entry = entries.get(i);
                    if (mx >= delX && mx <= delX + 18.0f) {
                        playClick();
                        entries.remove(i);
                        saveEntries();
                        if (entry.msa) {
                            String delUuidKey = entry.uuidStr == null ? "" : entry.uuidStr.toLowerCase(Locale.ROOT);
                            if (!delUuidKey.isBlank()) {
                                DELETED_MSA_SEQ.put(delUuidKey, OP_SEQ.incrementAndGet());
                                IN_MEMORY_MSA_TOKENS.remove(delUuidKey);
                                if (delUuidKey.equalsIgnoreCase(activeFlowUuidKey)) {
                                    activeFlowUuidKey = "";
                                    MicrosoftOAuthService.getInstance().cancelActiveFlow();
                                }
                            }
                        }
                        status("Removed " + entry.name);
                        return true;
                    }
                    if (mx >= starX && mx <= starX + 18.0f) {
                        playClick();
                        entry.favorite = !entry.favorite;
                        sortEntries();
                        saveEntries();
                        return true;
                    }
                    if (mx >= banX && mx <= banX + 24.0f) {
                        playClick();
                        BanTrackerStore.getInstance().toggleManualBan(entry.name);
                        return true;
                    }
                    playClick();
                    if (entry.msa) {
                        String uuidKey = entry.uuidStr == null ? "" : entry.uuidStr.toLowerCase(Locale.ROOT);
                        final long opSeq = OP_SEQ.incrementAndGet();
                        CachedMsaToken cached = uuidKey.isBlank() ? null : IN_MEMORY_MSA_TOKENS.get(uuidKey);
                        if (cached != null && !cached.token().isBlank() && System.currentTimeMillis() < cached.expiresAtMs()) {
                            final long verifyEpoch = AUTH_EPOCH.incrementAndGet();
                            activeFlowUuidKey = "";
                            MicrosoftOAuthService.getInstance().cancelActiveFlow();
                            final String tok = cached.token();
                            final String expectedUuidStr = entry.uuidStr;
                            final String expectedNameStr = entry.name;
                            status("Verifying Microsoft session for " + expectedNameStr + "...");
                            MicrosoftOAuthService.getInstance().verifyTokenAsync(tok, verifyRes -> {
                                Minecraft mc = Minecraft.getInstance();
                                if (mc == null) return;
                                mc.execute(() -> {
                                    Long delSeq = uuidKey.isBlank() ? null : DELETED_MSA_SEQ.get(uuidKey);
                                    if ((delSeq != null && delSeq > opSeq) || AUTH_EPOCH.get() != verifyEpoch) {
                                        return;
                                    }
                                    if (verifyRes == MicrosoftOAuthService.VerifyResult.UNAVAILABLE) {
                                        status("Microsoft verification unavailable for " + expectedNameStr + " — click again to retry");
                                        return;
                                    }
                                    if (verifyRes == MicrosoftOAuthService.VerifyResult.REJECTED) {
                                        IN_MEMORY_MSA_TOKENS.remove(uuidKey);
                                        entry.token = "";
                                        status("Microsoft session rejected for " + expectedNameStr + " — sign in via browser");
                                        startMsaAuthFlow(expectedUuidStr, expectedNameStr);
                                        return;
                                    }
                                    try {
                                        applyMsaSession(expectedNameStr, UUID.fromString(expectedUuidStr), tok);
                                    } catch (Throwable t) {
                                        IN_MEMORY_MSA_TOKENS.remove(uuidKey);
                                        entry.token = "";
                                        status("Invalid saved UUID for " + expectedNameStr + " — sign in via browser");
                                        startMsaAuthFlow(expectedUuidStr, expectedNameStr);
                                    }
                                });
                            });
                            return true;
                        }
                        if (!uuidKey.isBlank()) {
                            IN_MEMORY_MSA_TOKENS.remove(uuidKey);
                        }
                        entry.token = "";
                        status("Microsoft session expired for " + entry.name + " — sign in via browser");
                        startMsaAuthFlow(entry.uuidStr, entry.name);
                        return true;
                    }
                    applySession(entry.name);
                    return true;
                }
            }
        }

        return super.mouseClicked(click, doubled);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
        targetScroll = Mth.clamp(targetScroll - (float) (verticalAmount * 20.0f), 0.0f, maxScroll);
        return true;
    }

    @Override
    public boolean keyPressed(KeyEvent input) {
        int key = input.key();
        if (inputFocused) {
            if (key == InputConstants.KEY_BACKSPACE) {
                if (!inputName.isEmpty()) {
                    inputName = inputName.substring(0, inputName.length() - 1);
                }
                return true;
            }
            if (key == InputConstants.KEY_RETURN) {
                if (!inputName.isBlank()) {
                    playClick();
                    loginAndSave(inputName.trim());
                    inputName = "";
                }
                inputFocused = false;
                return true;
            }
            if (key == InputConstants.KEY_ESCAPE) {
                inputFocused = false;
                return true;
            }
            // Ctrl+V paste support
            if (input.isPaste() && minecraft != null) {
                String clip = minecraft.keyboardHandler.getClipboard();
                if (clip != null) {
                    String cleaned = clip.replaceAll("[^a-zA-Z0-9_]", "");
                    inputName = (inputName + cleaned).substring(0, Math.min(16, (inputName + cleaned).length()));
                }
                return true;
            }
        }
        if (key == InputConstants.KEY_ESCAPE) {
            onClose();
            return true;
        }
        return super.keyPressed(input);
    }

    @Override
    public boolean charTyped(CharacterEvent input) {
        if (inputFocused && input.isAllowedChatCharacter()) {
            String ch = input.codepointAsString();
            if (!ch.matches("[a-zA-Z0-9_]")) {
                ch = CommandFix.translateRuToEn(ch);
            }
            if (ch != null && ch.matches("[a-zA-Z0-9_]") && inputName.length() < 16) {
                inputName += ch;
            }
            return true;
        }
        return super.charTyped(input);
    }

    @Override
    public void removed() {
        inputFocused = false;
        if (minecraft != null) {
            minecraft.textInputManager().stopTextInput(this);
        }
        super.removed();
    }

    @Override
    public void onClose() {
        if (minecraft != null && minecraft.gui != null) {
            minecraft.gui.setScreen(parent != null ? parent : new OpticumeMainMenuScreen());
        }
    }

    private void loginAndSave(String rawName) {
        String name = rawName.replaceAll("[^a-zA-Z0-9_]", "");
        if (name.length() < 1) return;
        if (name.length() > 16) name = name.substring(0, 16);

        boolean exists = false;
        for (AltEntry e : entries) {
            if (!e.msa && e.name.equalsIgnoreCase(name)) {
                exists = true;
                break;
            }
        }
        if (!exists) {
            entries.add(0, new AltEntry(name, false, LocalDate.now().format(DATE_FMT)));
            sortEntries();
            saveEntries();
        }
        applySession(name);
    }

    private void applySession(String name) {
        AUTH_EPOCH.incrementAndGet();
        activeFlowUuidKey = "";
        MicrosoftOAuthService.getInstance().cancelActiveFlow();
        Minecraft mc = Minecraft.getInstance();
        if (mc == null) return;
        UUID uuid = UUIDUtil.createOfflinePlayerUUID(name);
        User newUser = new User(name, uuid, "0", Optional.empty(), Optional.empty());
        ((MinecraftAccessor) (Object) mc).opticume$setUser(newUser);
        MenuConfigStore.save(obj -> obj.addProperty("selectedAccount", name));
        status("Signed in as " + name);
    }

    private void startMsaAuthFlow(String expectedUuid, String expectedName) {
        final long expectedEpoch = AUTH_EPOCH.incrementAndGet();
        final long opSeq = OP_SEQ.incrementAndGet();
        final String expectedUuidKey = expectedUuid == null ? "" : expectedUuid.toLowerCase(Locale.ROOT);
        activeFlowUuidKey = expectedUuidKey;
        MicrosoftOAuthService.getInstance().startDeviceCodeLogin(
                msg -> Minecraft.getInstance().execute(() -> {
                    if (AUTH_EPOCH.get() == expectedEpoch) {
                        status(msg);
                    }
                }),
                acc -> Minecraft.getInstance().execute(() -> {
                    if (AUTH_EPOCH.get() != expectedEpoch) {
                        return;
                    }
                    if (!expectedUuidKey.isBlank()) {
                        Long expDel = DELETED_MSA_SEQ.get(expectedUuidKey);
                        if (expDel != null && expDel > opSeq) {
                            return;
                        }
                    }
                    String uuidKey = acc.uuid().toString().toLowerCase(Locale.ROOT);
                    Long resDel = DELETED_MSA_SEQ.get(uuidKey);
                    if (resDel != null && resDel > opSeq) {
                        return;
                    }
                    if (expectedUuid != null && !expectedUuid.isBlank()
                            && !uuidKey.equalsIgnoreCase(expectedUuid)) {
                        String who = (expectedName != null && !expectedName.isBlank()) ? expectedName : expectedUuid;
                        status("Signed into wrong MSA (" + acc.username() + "); expected " + who);
                        return;
                    }
                    DELETED_MSA_SEQ.remove(uuidKey);
                    if (acc.accessToken() != null && !acc.accessToken().isEmpty()) {
                        IN_MEMORY_MSA_TOKENS.put(uuidKey, new CachedMsaToken(acc.accessToken(), acc.expiresAtMs()));
                    }
                    AltEntry msaEntry = new AltEntry(acc.username(), true, LocalDate.now().format(DATE_FMT),
                            true, acc.uuid().toString(), acc.accessToken());
                    List<AltEntry> latest = loadEntriesFromStore();
                    latest.removeIf(e -> e.msa && e.uuidStr != null && e.uuidStr.equalsIgnoreCase(uuidKey));
                    latest.add(0, msaEntry);
                    sortEntriesList(latest);
                    saveEntriesToStore(latest);
                    Minecraft mc = Minecraft.getInstance();
                    if (mc != null && mc.gui != null && mc.gui.screen() instanceof OpticumeAltScreen activeAlt) {
                        activeAlt.loadEntries();
                    }
                    applyMsaSession(acc.username(), acc.uuid(), acc.accessToken());
                }),
                err -> Minecraft.getInstance().execute(() -> {
                    if (AUTH_EPOCH.get() == expectedEpoch) {
                        status(err);
                    }
                })
        );
    }

    private void applyMsaSession(String name, UUID uuid, String accessToken) {
        AUTH_EPOCH.incrementAndGet();
        Minecraft mc = Minecraft.getInstance();
        if (mc == null) return;
        User newUser = new User(name, uuid, accessToken, Optional.empty(), Optional.empty());
        ((MinecraftAccessor) (Object) mc).opticume$setUser(newUser);
        MenuConfigStore.save(obj -> obj.addProperty("selectedAccount", name));
        status("MSA Signed in as " + name);
    }

    private String generateRandomName() {
        String prefix = NAME_PREFIXES[RANDOM.nextInt(NAME_PREFIXES.length)];
        String suffix = NAME_SUFFIXES[RANDOM.nextInt(NAME_SUFFIXES.length)];
        int num = 10 + RANDOM.nextInt(90);
        String name = prefix + suffix + num;
        return name.length() > 16 ? name.substring(0, 16) : name;
    }

    private void status(String msg) {
        this.statusMessage = msg;
        this.statusTime = System.currentTimeMillis();
    }

    private void sortEntries() {
        sortEntriesList(entries);
    }

    private static void sortEntriesList(List<AltEntry> list) {
        list.sort((a, b) -> Boolean.compare(b.favorite, a.favorite));
    }

    private void loadEntries() {
        entries.clear();
        entries.addAll(loadEntriesFromStore());
    }

    private static List<AltEntry> loadEntriesFromStore() {
        return parseEntries(MenuConfigStore.getArray("alts"));
    }

    static List<AltEntry> parseEntries(JsonArray arr) {
        List<AltEntry> out = new ArrayList<>();
        if (arr != null) {
            for (JsonElement el : arr) {
                if (el == null || !el.isJsonObject()) continue;
                try {
                    JsonObject obj = el.getAsJsonObject();
                    String n = getJsonString(obj, "name");
                    if (!n.matches("^[a-zA-Z0-9_]{1,16}$")) continue;
                    boolean fav = getJsonBoolean(obj, "favorite");
                    String date = getJsonString(obj, "date");
                    boolean msa = getJsonBoolean(obj, "msa");
                    String uuidStr = getJsonString(obj, "uuid");
                    CachedMsaToken cached = (msa && !uuidStr.isBlank())
                            ? IN_MEMORY_MSA_TOKENS.get(uuidStr.toLowerCase(Locale.ROOT))
                            : null;
                    String memToken = (cached != null && System.currentTimeMillis() < cached.expiresAtMs())
                            ? cached.token()
                            : "";
                    out.add(new AltEntry(n, fav, date, msa, uuidStr, memToken));
                } catch (RuntimeException ignored) {
                }
            }
        }
        sortEntriesList(out);
        return out;
    }

    /**
     * Parses valid account names from an {@code alts} JSON array safely, skipping malformed entries.
     */
    public static List<String> parseValidEntryNames(JsonArray arr) {
        List<AltEntry> parsed = parseEntries(arr);
        List<String> names = new ArrayList<>(parsed.size());
        for (AltEntry e : parsed) {
            names.add(e.name);
        }
        return names;
    }

    private static String getJsonString(JsonObject obj, String key) {
        if (obj == null || !obj.has(key)) return "";
        JsonElement el = obj.get(key);
        return (el != null && el.isJsonPrimitive()) ? el.getAsString() : "";
    }

    private static boolean getJsonBoolean(JsonObject obj, String key) {
        if (obj == null || !obj.has(key)) return false;
        JsonElement el = obj.get(key);
        return el != null && el.isJsonPrimitive() && el.getAsJsonPrimitive().isBoolean() && el.getAsBoolean();
    }

    private void saveEntries() {
        saveEntriesToStore(entries);
    }

    private static void saveEntriesToStore(List<AltEntry> list) {
        JsonArray arr = new JsonArray();
        for (AltEntry e : list) {
            JsonObject obj = new JsonObject();
            obj.addProperty("name", e.name);
            obj.addProperty("favorite", e.favorite);
            obj.addProperty("date", e.date);
            if (e.msa) {
                obj.addProperty("msa", true);
                obj.addProperty("uuid", e.uuidStr);
            }
            arr.add(obj);
        }
        MenuConfigStore.save(root -> root.add("alts", arr));
    }

    private void playClick() {
        if (minecraft != null && minecraft.getSoundManager() != null) {
            minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
        }
    }

    private static boolean isInside(double mx, double my, float x, float y, float w, float h) {
        return mx >= x && mx <= x + w && my >= y && my <= y + h;
    }
}
