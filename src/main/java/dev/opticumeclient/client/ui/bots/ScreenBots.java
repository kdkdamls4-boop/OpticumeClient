package dev.opticumeclient.client.ui.bots;

import com.mojang.blaze3d.platform.InputConstants;
import dev.opticumeclient.client.bots.BotSession;
import dev.opticumeclient.client.bots.BotSessionManager;
import dev.opticumeclient.client.gui.ClickGuiScreen;
import dev.opticumeclient.client.gui.SystemTheme;
import dev.opticumeclient.client.render.BlurredRectRenderState;
import dev.opticumeclient.client.render.ColorUtils;
import dev.opticumeclient.client.render.KawaseBlurRenderer;
import dev.opticumeclient.client.render.Render2DHelper;
import dev.opticumeclient.client.render.ThemeManager;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

/**
 * Desire-ported multi-session bot dashboard rendered with OpticumeClient 2D Liquid Glass UI.
 */
public class ScreenBots extends Screen {
    private static final ScreenBots INSTANCE = new ScreenBots();
    private static final Minecraft mc = Minecraft.getInstance();

    static final float PAD = 10f;
    static final float BTN_H = 16f;
    static final int GREEN = 0xFF34C45C;
    static final int ORANGE = 0xFFE68A10;
    static final int RED = 0xFFEB5050;
    static final int YELLOW = 0xFFFFC846;

    private final BotListPanel listPanel = new BotListPanel();
    private final BotDetailsPanel detailsPanel = new BotDetailsPanel();
    private final BotAddFormView addFormView = new BotAddFormView();
    private final BotTextField chatField = new BotTextField("Напишите сообщение", 256, c -> c >= ' ' && c != 127, false);
    private final BotTextField inlineField = new BotTextField("", 64, c -> c > ' ' && c != 127, false);

    private BotSession inlineTarget;
    private InlineMode inlineMode;
    private BotSession selected;
    private boolean adding;
    private boolean chatToAll;

    private BotTextField focused;
    private String status;
    private boolean statusError;
    private long statusAtMs;

    private final List<Hit> hits = new ArrayList<>();
    private final List<ItemDraw> items = new ArrayList<>();
    private float clipTop = Float.NEGATIVE_INFINITY;
    private float clipBottom = Float.POSITIVE_INFINITY;

    private ScreenBots() {
        super(Component.literal("Bots"));
    }

    public static ScreenBots getInstance() {
        return INSTANCE;
    }

    @Override
    protected void init() {
        super.init();
        if (addFormView.ipField.text.isEmpty()) {
            ServerData server = mc.getCurrentServer();
            if (server != null && server.ip != null) {
                addFormView.ipField.set(server.ip);
            }
        }
        closeInline();
        focused = null;
        adding = false;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor context, int mouseX, int mouseY, float delta) {
    }

    @Override
    public void onClose() {
        focused = null;
        closeInline();
        super.onClose();
    }

    @Override
    public void removed() {
        focused = null;
        detailsPanel.releaseAllMiniMaps();
        if (minecraft != null) {
            minecraft.textInputManager().stopTextInput(this);
        }
        super.removed();
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor context, int mouseX, int mouseY, float delta) {
        if (minecraft != null) {
            if (focused != null) minecraft.textInputManager().startTextInput(this);
            else minecraft.textInputManager().stopTextInput(this);
        }
        hits.clear();
        items.clear();

        listPanel.updateScroll(delta);
        renderWindow(context, mouseX, mouseY);

        for (ItemDraw item : items) {
            if (item.slotSize() > 0.0f && item.slotSize() < 15.5f) {
                float sc = item.slotSize() / 16.0f;
                context.pose().pushMatrix();
                context.pose().translate(item.x(), item.y());
                context.pose().scale(sc, sc);
                try {
                    context.item(item.stack(), 0, 0);
                    context.itemDecorations(font, item.stack(), 0, 0);
                } finally {
                    context.pose().popMatrix();
                }
            } else {
                context.item(item.stack(), item.x(), item.y());
                context.itemDecorations(font, item.stack(), item.x(), item.y());
            }
        }
    }

    private void renderWindow(GuiGraphicsExtractor context, int mouseX, int mouseY) {
        BotSessionManager manager = BotSessionManager.getInstance();
        int accent = ThemeManager.getInstance().getAccentColor(0);

        float winW = Math.min(width - 30f, 620f);
        float winH = Math.min(height - 30f, 400f);
        float winX = (width - winW) / 2f;
        float winY = (height - winH) / 2f;

        Render2DHelper.drawRect(context, 0f, 0f, width, height, 0x32000000);
        KawaseBlurRenderer.requestWorldBlur(3, 2.0f);
        int glassTint = ColorUtils.withAlpha(SystemTheme.bg(), SystemTheme.isDark() ? 115 : 165);
        if (!BlurredRectRenderState.trySubmit(context, winX, winY, winW, winH, 12f, glassTint, 1.0f)) {
            Render2DHelper.drawRoundedRectFloat(context, winX, winY, winW, winH, 12f, SystemTheme.fade(SystemTheme.bg(), 0.85f));
        }
        Render2DHelper.drawRoundedOutlineFloat(context, winX, winY, winW, winH, 12f, 0.6f, SystemTheme.fade(SystemTheme.border(), 0.85f));

        Render2DHelper.drawScaledText(context, "Боты", winX + PAD + 2f, winY + 10f, SystemTheme.foreground(), 1.0f, false);
        String counter = manager.getActiveBotsCount() + " / " + manager.getMaxBots();
        float counterW = Render2DHelper.getTextWidth(counter, 0.80f);
        Render2DHelper.drawScaledText(context, counter, winX + winW - PAD - 2f - counterW, winY + 11f,
                SystemTheme.mutedFg(), 0.80f, false);

        if (status != null && System.currentTimeMillis() - statusAtMs < 4000L) {
            float sx = winX + PAD + 14f + Render2DHelper.getTextWidth("Боты", 1.0f);
            float maxW = Math.max(40f, winX + winW - PAD - 20f - counterW - sx);
            Render2DHelper.drawScaledText(context, Render2DHelper.trimToWidth(status, 0.76f, maxW),
                    sx, winY + 11.5f, statusError ? RED : GREEN, 0.76f, false);
        }

        List<BotSession> sessions = new ArrayList<>();
        sessions.add(manager.getMainSession());
        sessions.addAll(manager.getAllBots());
        detailsPanel.pruneMiniMaps(sessions);
        if (selected == null || !sessions.contains(selected)) {
            selected = manager.getActiveSession();
        }
        if (inlineTarget != null && inlineTarget != selected) {
            closeInline();
        }

        float top = winY + 28f;
        float chatH = 20f;
        float bodyH = winH - (top - winY) - PAD - chatH - 8f;
        float leftW = Math.min(168f, winW * 0.29f);

        listPanel.render(this, context, sessions, winX + PAD, top, leftW, bodyH, mouseX, mouseY, accent);

        float rx = winX + PAD + leftW + 8f;
        float rw = winX + winW - PAD - rx;
        Render2DHelper.drawRoundedRectFloat(context, rx, top, rw, bodyH, 6f, SystemTheme.fade(SystemTheme.surface(), 0.78f));
        Render2DHelper.drawRoundedOutlineFloat(context, rx, top, rw, bodyH, 6f, 0.8f, SystemTheme.fade(SystemTheme.border(), 0.55f));
        if (adding) {
            addFormView.render(this, context, rx, top, rw, mouseX, mouseY);
        } else {
            detailsPanel.render(this, context, selected, rx, top, rw, bodyH, mouseX, mouseY);
        }

        renderChatBar(context, winX + PAD, top + bodyH + 8f, winW - PAD * 2f, chatH, mouseX, mouseY);
    }

    private void renderChatBar(GuiGraphicsExtractor context, float x, float y, float w, float h, int mouseX, int mouseY) {
        float allW = 92f;
        float sendW = 24f;
        field(context, chatField, x, y, w - allW - sendW - 8f, h, mouseX, mouseY);
        button(context, x + w - allW - sendW - 4f, y, sendW, h, ">", 0, !chatField.text.isEmpty(), mouseX, mouseY, this::sendChatBar);
        button(context, x + w - allW, y, allW, h, "от всех ботов", chatToAll ? GREEN : 0, true, mouseX, mouseY,
                () -> chatToAll = !chatToAll);
    }

    void button(GuiGraphicsExtractor context, float x, float y, float w, float h, String label, int fill, boolean enabled,
                int mouseX, int mouseY, Runnable action) {
        boolean hov = enabled && isHovered(mouseX, mouseY, x, y, w, h) && mouseY >= clipTop && mouseY <= clipBottom;
        int bg;
        if (!enabled) {
            bg = SystemTheme.fade(SystemTheme.elevated(), 0.35f);
        } else if (fill != 0) {
            bg = hov ? ColorUtils.interpolateColor(fill, 0xFFFFFFFF, 0.14f) : fill;
        } else {
            bg = SystemTheme.fade(hov ? SystemTheme.elevated() : SystemTheme.bg(), 0.85f);
        }
        Render2DHelper.drawRoundedRectFloat(context, x, y, w, h, 4f, bg);
        Render2DHelper.drawRoundedOutlineFloat(context, x, y, w, h, 4f, 0.7f, SystemTheme.fade(SystemTheme.border(), 0.65f));
        float scale = h >= 18f ? 0.74f : 0.68f;
        String shown = Render2DHelper.trimToWidth(label, scale, w - 6f);
        float tw = Render2DHelper.getTextWidth(shown, scale);
        int labelCol = !enabled ? SystemTheme.mutedFg()
                : (fill != 0 ? SystemTheme.contrastOn(bg) : SystemTheme.foreground());
        Render2DHelper.drawScaledText(context, shown, x + (w - tw) * 0.5f, y + (h - 7f) * 0.5f,
                labelCol, scale, false);
        if (enabled) hit(x, y, w, h, action);
    }

    void field(GuiGraphicsExtractor context, BotTextField field, float x, float y, float w, float h, int mouseX, int mouseY) {
        boolean focus = focused == field;
        boolean hov = isHovered(mouseX, mouseY, x, y, w, h);
        field.render(context, x, y, w, h, focus, hov, () -> hit(x, y, w, h, () -> focused = field));
    }

    void hit(float x, float y, float w, float h, Runnable action) {
        float top = Math.max(y, clipTop);
        float bottom = Math.min(y + h, clipBottom);
        if (bottom <= top) return;
        hits.add(new Hit(x, top, w, bottom - top, action));
    }

    void queueItemDraw(ItemStack stack, int x, int y) {
        queueItemDraw(stack, x, y, 16.0f);
    }

    void queueItemDraw(ItemStack stack, int x, int y, float slotSize) {
        items.add(new ItemDraw(stack, x, y, slotSize));
    }

    void setClipBounds(float top, float bottom) {
        this.clipTop = top;
        this.clipBottom = bottom;
    }

    void resetClipBounds() {
        this.clipTop = Float.NEGATIVE_INFINITY;
        this.clipBottom = Float.POSITIVE_INFINITY;
    }

    BotSession getSelected() { return selected; }
    void setSelected(BotSession session) { this.selected = session; }
    boolean isAdding() { return adding; }
    void setAdding(boolean adding) { this.adding = adding; }
    void setFocusedField(BotTextField field) { this.focused = field; }
    BotSession getInlineTarget() { return inlineTarget; }
    BotTextField getInlineField() { return inlineField; }

    void selectSession(BotSession session) {
        selected = session;
        adding = false;
        closeInline();
    }

    void toggleAddForm() {
        adding = !adding;
        closeInline();
        if (adding) {
            if (addFormView.ipField.text.isEmpty()) {
                ServerData server = mc.getCurrentServer();
                if (server != null && server.ip != null) addFormView.ipField.set(server.ip);
            }
            focused = addFormView.nickField;
        }
    }

    void removeBot(BotSession session) {
        if (session == null || session == BotSessionManager.getInstance().getMainSession()) return;
        BotSessionManager.getInstance().removeBot(session.getName());
        if (inlineTarget == session) closeInline();
        selected = null;
        setStatus("Бот " + session.getName() + " удалён", false);
    }

    private void sendChatBar() {
        BotSessionManager manager = BotSessionManager.getInstance();
        String text = chatField.text.toString().trim();
        focused = chatField;
        if (text.isEmpty()) return;

        if (chatToAll) {
            int sent = 0;
            for (BotSession bot : manager.getAllBots()) {
                if (!bot.isActive()) continue;
                manager.sendChat(bot, text);
                sent++;
            }
            if (sent == 0) {
                setStatus("Нет ботов онлайн", true);
                return;
            }
            setStatus("Отправлено от " + sent + " ботов", false);
        } else {
            BotSession target = selected;
            boolean online = target == manager.getMainSession() ? mainOnline() : target != null && target.isActive();
            if (!online) {
                setStatus(target == null ? "Бот не выбран" : displayName(target) + " не в сети", true);
                return;
            }
            manager.sendChat(target, text);
        }
        chatField.set("");
    }

    static boolean mainOnline() {
        return BotSessionManager.getInstance().getMainSession().isActive();
    }

    void openInline(BotSession session, InlineMode mode) {
        inlineTarget = session;
        inlineMode = mode;
        switch (mode) {
            case IP -> {
                inlineField.placeholder = "IP сервера";
                inlineField.masked = false;
                inlineField.set(session.getServerAddress() == null ? "" : session.getServerAddress());
            }
            case PASSWORD -> {
                inlineField.placeholder = "Пароль (пусто — без авто-логина)";
                inlineField.masked = true;
                inlineField.set(session.getPassword() == null ? "" : session.getPassword());
            }
        }
        focused = inlineField;
    }

    void closeInline() {
        if (focused == inlineField) focused = null;
        inlineTarget = null;
        inlineMode = null;
        inlineField.set("");
    }

    void submitInline() {
        BotSession target = inlineTarget;
        if (target == null) return;
        BotSessionManager manager = BotSessionManager.getInstance();
        String value = inlineField.text.toString().trim();
        switch (inlineMode) {
            case IP -> {
                if (value.isEmpty() || value.contains(" ")) {
                    setStatus("Некорректный IP", true);
                    focused = inlineField;
                    return;
                }
                manager.updateBot(target, value, null, target.isAutoReconnect());
                setStatus("IP бота " + target.getName() + ": " + value, false);
            }
            case PASSWORD -> {
                manager.updateBot(target, null, value, target.isAutoReconnect());
                setStatus(value.isEmpty() ? "Авто-логин выключен" : "Пароль сохранён", false);
            }
        }
        closeInline();
    }

    void setStatus(String text, boolean error) {
        status = text;
        statusError = error;
        statusAtMs = System.currentTimeMillis();
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent click, boolean doubled) {
        if (ClickGuiScreen.normalizeMouseButton(click.button()) != 0) return super.mouseClicked(click, doubled);
        double mx = click.x();
        double my = click.y();
        for (int i = hits.size() - 1; i >= 0; i--) {
            Hit hit = hits.get(i);
            if (isHovered(mx, my, hit.x, hit.y, hit.w, hit.h)) {
                focused = null;
                hit.action.run();
                return true;
            }
        }
        focused = null;
        return super.mouseClicked(click, doubled);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
        return listPanel.handleScroll(mouseX, mouseY, verticalAmount);
    }

    @Override
    public boolean keyPressed(KeyEvent input) {
        int key = input.key();
        boolean ctrl = input.hasControlDownWithQuirk();

        if (focused != null) {
            switch (key) {
                case InputConstants.KEY_ESCAPE -> {
                    if (focused == inlineField) closeInline();
                    focused = null;
                }
                case InputConstants.KEY_RETURN, InputConstants.KEY_NUMPADENTER -> {
                    if (focused == inlineField) submitInline();
                    else if (focused == chatField) sendChatBar();
                    else addFormView.addBot(this);
                }
                case InputConstants.KEY_TAB -> focused = addFormView.nextTabField(focused);
                case InputConstants.KEY_BACKSPACE -> {
                    if (ctrl) focused.set("");
                    else focused.backspace();
                }
                case InputConstants.KEY_V -> {
                    if (ctrl) {
                        String clip = mc.keyboardHandler != null ? mc.keyboardHandler.getClipboard() : null;
                        if (clip != null) focused.type(clip.trim());
                    }
                }
                default -> {
                }
            }
            return true;
        }

        if (key == InputConstants.KEY_ESCAPE) {
            if (adding) adding = false;
            else onClose();
            return true;
        }
        return super.keyPressed(input);
    }

    @Override
    public boolean charTyped(CharacterEvent input) {
        if (focused != null) {
            focused.type(input.codepointAsString());
            return true;
        }
        return super.charTyped(input);
    }

    static String displayName(BotSession session) {
        return session == BotSessionManager.getInstance().getMainSession() ? mc.getUser().getName() : session.getName();
    }

    static String listSubtitle(BotSession session) {
        BotSessionManager manager = BotSessionManager.getInstance();
        if (manager.isForeground(session)) return "Ты играешь";
        if (session == manager.getMainSession()) return "основной аккаунт";
        return stateText(session);
    }

    static String serverOf(BotSession session) {
        BotSessionManager manager = BotSessionManager.getInstance();
        if (session != manager.getMainSession()) {
            String address = session.getServerAddress();
            return address == null || address.isBlank() ? "—" : address;
        }
        if (mc.getCurrentServer() != null) return mc.getCurrentServer().ip;
        return mc.level != null && manager.isForeground(session) ? "одиночный мир" : "—";
    }

    static int stateColor(BotSession session) {
        BotSessionManager manager = BotSessionManager.getInstance();
        if (session == manager.getMainSession()) {
            return mc.level != null || session.isActive() ? GREEN : 0xFF696973;
        }
        return switch (session.getState()) {
            case CONNECTED -> GREEN;
            case CONNECTING -> YELLOW;
            case ERROR -> RED;
            default -> 0xFF696973;
        };
    }

    static String stateText(BotSession session) {
        return switch (session.getState()) {
            case CONNECTED -> session.isPlayable() ? "онлайн " + formatUptime(session.getUptime()) : "загрузка";
            case CONNECTING -> "подключение";
            case ERROR -> "ошибка";
            default -> "оффлайн";
        };
    }

    private static String formatUptime(long ms) {
        long seconds = ms / 1000L;
        long hours = seconds / 3600L;
        long minutes = (seconds / 60L) % 60L;
        return hours > 0 ? String.format("%d:%02d:%02d", hours, minutes, seconds % 60L)
                : String.format("%d:%02d", minutes, seconds % 60L);
    }

    static boolean isHovered(double mx, double my, float x, float y, float w, float h) {
        return mx >= x && mx <= x + w && my >= y && my <= y + h;
    }

    private record Hit(float x, float y, float w, float h, Runnable action) {
    }

    private record ItemDraw(ItemStack stack, int x, int y, float slotSize) {
    }

    enum InlineMode {
        IP, PASSWORD
    }
}
