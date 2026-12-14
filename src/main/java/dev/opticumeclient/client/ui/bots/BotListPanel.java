package dev.opticumeclient.client.ui.bots;

import dev.opticumeclient.client.bots.BotSession;
import dev.opticumeclient.client.bots.BotSessionManager;
import dev.opticumeclient.client.gui.SystemTheme;
import dev.opticumeclient.client.render.ColorUtils;
import dev.opticumeclient.client.render.Render2DHelper;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.util.Mth;

import java.util.List;

/**
 * Left session list panel for {@link ScreenBots}.
 */
final class BotListPanel {
    private static final float ROW_H = 32f;

    float scroll;
    float targetScroll;
    float maxScroll;
    float listX, listY, listW, listH;

    void render(ScreenBots host, GuiGraphicsExtractor context, List<BotSession> sessions,
                float x, float y, float w, float h, int mouseX, int mouseY, int accent) {
        BotSessionManager manager = BotSessionManager.getInstance();
        Render2DHelper.drawRoundedRectFloat(context, x, y, w, h, 6f, SystemTheme.fade(SystemTheme.surface(), 0.78f));
        Render2DHelper.drawRoundedOutlineFloat(context, x, y, w, h, 6f, 0.8f, SystemTheme.fade(SystemTheme.border(), 0.55f));

        listX = x;
        listY = y + 5f;
        listW = w;
        listH = h - 5f - ScreenBots.BTN_H - 12f;

        host.setClipBounds(listY, listY + listH);
        context.enableScissor(Math.round(listX), Math.round(listY), Math.round(listX + listW), Math.round(listY + listH));
        try {
            for (int i = 0; i < sessions.size(); i++) {
                BotSession session = sessions.get(i);
                float ry = listY + scroll + i * (ROW_H + 3f);
                if (ry + ROW_H < listY || ry > listY + listH) continue;

                boolean sel = session == host.getSelected() && !host.isAdding();
                boolean hov = ScreenBots.isHovered(mouseX, mouseY, x + 5f, ry, w - 10f, ROW_H)
                        && mouseY >= listY && mouseY <= listY + listH;
                if (sel || hov) {
                    int fill = sel ? ColorUtils.withAlpha(accent, 42)
                            : SystemTheme.fade(SystemTheme.elevated(), 0.72f);
                    Render2DHelper.drawRoundedRectFloat(context, x + 5f, ry, w - 10f, ROW_H, 5f, fill);
                    if (sel) {
                        Render2DHelper.drawRoundedOutlineFloat(context, x + 5f, ry, w - 10f, ROW_H, 5f, 0.8f,
                                ColorUtils.withAlpha(accent, 140));
                    }
                }
                Render2DHelper.drawCircle(context, x + 13f, ry + 11f, 2.2f, ScreenBots.stateColor(session));
                Render2DHelper.drawScaledText(context, Render2DHelper.trimToWidth(ScreenBots.displayName(session), 0.78f, w - 30f),
                        x + 20f, ry + 6.5f, SystemTheme.foreground(), 0.78f, false);
                Render2DHelper.drawScaledText(context, Render2DHelper.trimToWidth(ScreenBots.listSubtitle(session), 0.65f, w - 30f),
                        x + 20f, ry + 18f, SystemTheme.mutedFg(), 0.65f, false);

                host.hit(x + 5f, ry, w - 10f, ROW_H, () -> host.selectSession(session));
            }
        } finally {
            context.disableScissor();
            host.resetClipBounds();
        }

        float contentH = sessions.size() * (ROW_H + 3f) - 3f;
        maxScroll = Math.min(listH - contentH, 0f);
        targetScroll = Mth.clamp(targetScroll, maxScroll, 0f);
        scroll = Mth.clamp(scroll, maxScroll, 0f);

        float by = y + h - ScreenBots.BTN_H - 6f;
        float bw = (w - 14f) / 2f;
        boolean full = manager.getAllBots().size() >= manager.getMaxBots();
        host.button(context, x + 5f, by, bw, ScreenBots.BTN_H, full ? "Лимит " + manager.getMaxBots() : "+ добавить",
                host.isAdding() ? ScreenBots.GREEN : 0, !full, mouseX, mouseY, host::toggleAddForm);
        BotSession target = host.getSelected();
        host.button(context, x + 9f + bw, by, bw, ScreenBots.BTN_H, "Удалить", 0,
                !host.isAdding() && target != null && target != manager.getMainSession(),
                mouseX, mouseY, () -> host.removeBot(target));
    }

    void updateScroll(float delta) {
        scroll += (targetScroll - scroll) * (1.0f - (float) Math.exp(-16.0f * Math.min(0.05f, delta)));
    }

    boolean handleScroll(double mouseX, double mouseY, double verticalAmount) {
        if (ScreenBots.isHovered(mouseX, mouseY, listX, listY, listW, listH)) {
            targetScroll = Mth.clamp(targetScroll + (float) (verticalAmount * 30.0), maxScroll, 0f);
        }
        return true;
    }
}
