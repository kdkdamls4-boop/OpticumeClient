package dev.opticumeclient.client.ui.bots;

import dev.opticumeclient.client.bots.BotSessionManager;
import dev.opticumeclient.client.gui.SystemTheme;
import dev.opticumeclient.client.render.Render2DHelper;
import net.minecraft.client.gui.GuiGraphicsExtractor;

import java.util.concurrent.ThreadLocalRandom;

/**
 * Add-bot form panel inside {@link ScreenBots}.
 */
final class BotAddFormView {
    private static final String[] NICK_PREFIXES = {
            "Shadow", "Night", "Cyber", "Swift", "Ghost", "Frost", "Storm", "Pixel", "Toxic", "Lucky"
    };

    final BotTextField nickField = new BotTextField("Ник", 16, c -> Character.isLetterOrDigit(c) && c < 128 || c == '_', false);
    final BotTextField ipField = new BotTextField("IP сервера", 64, c -> c > ' ' && c != 127, false);
    final BotTextField passField = new BotTextField("Пароль (авто /login)", 32, c -> c > ' ' && c != 127, true);

    void render(ScreenBots host, GuiGraphicsExtractor context, float x, float y, float w, int mouseX, int mouseY) {
        BotSessionManager manager = BotSessionManager.getInstance();
        float ix = x + 10f;
        float iw = Math.min(w - 20f, 300f);
        float cy = y + 9f;
        float fh = 18f;

        Render2DHelper.drawScaledText(context, "Новый бот", ix, cy, SystemTheme.foreground(), 0.96f, false);
        host.button(context, x + w - 10f - ScreenBots.BTN_H, cy - 2f, ScreenBots.BTN_H, ScreenBots.BTN_H,
                "X", 0, true, mouseX, mouseY, () -> host.setAdding(false));
        cy += 22f;

        Render2DHelper.drawScaledText(context, "Ник", ix, cy, SystemTheme.mutedFg(), 0.68f, false);
        cy += 10f;
        host.field(context, nickField, ix, cy, iw - fh - 4f, fh, mouseX, mouseY);
        host.button(context, ix + iw - fh, cy, fh, fh, "?", 0, true, mouseX, mouseY, () -> generateNick(host));
        cy += fh + 9f;

        Render2DHelper.drawScaledText(context, "IP сервера", ix, cy, SystemTheme.mutedFg(), 0.68f, false);
        cy += 10f;
        host.field(context, ipField, ix, cy, iw, fh, mouseX, mouseY);
        cy += fh + 9f;

        Render2DHelper.drawScaledText(context, "Пароль для авто /login — необязательно", ix, cy, SystemTheme.mutedFg(), 0.68f, false);
        cy += 10f;
        host.field(context, passField, ix, cy, iw, fh, mouseX, mouseY);
        cy += fh + 12f;

        boolean full = manager.getAllBots().size() >= manager.getMaxBots();
        host.button(context, ix, cy, 110f, fh, full ? "Лимит " + manager.getMaxBots() : "+ Добавить",
                ScreenBots.GREEN, !full, mouseX, mouseY, () -> addBot(host));
        Render2DHelper.drawScaledText(context,
                Render2DHelper.trimToWidth("Enter — добавить  ·  Tab — следующее поле", 0.65f, Math.max(20f, iw - 120f)),
                ix + 118f, cy + 5.5f, SystemTheme.mutedFg(), 0.65f, false);
    }

    void generateNick(ScreenBots host) {
        String prefix = NICK_PREFIXES[ThreadLocalRandom.current().nextInt(NICK_PREFIXES.length)];
        nickField.set(prefix + "_" + ThreadLocalRandom.current().nextInt(100, 9999));
        host.setFocusedField(nickField);
    }

    void addBot(ScreenBots host) {
        BotSessionManager manager = BotSessionManager.getInstance();
        String nick = nickField.text.toString().trim();
        String ip = ipField.text.toString().trim();
        if (!BotSessionManager.isValidNick(nick)) {
            host.setStatus("Ник: 3–16 символов, латиница, цифры и _", true);
            host.setFocusedField(nickField);
            return;
        }
        if (ip.isEmpty()) {
            host.setStatus("Укажите IP сервера", true);
            host.setFocusedField(ipField);
            return;
        }
        if (manager.getBot(nick) != null) {
            host.setStatus("Бот " + nick + " уже есть", true);
            return;
        }
        if (manager.getAllBots().size() >= manager.getMaxBots()) {
            host.setStatus("Достигнут лимит ботов (" + manager.getMaxBots() + ")", true);
            return;
        }
        if (manager.createBot(nick, ip, passField.text.toString(), false)) {
            host.setStatus("Бот " + nick + " заходит на " + ip, false);
            nickField.set("");
            host.setFocusedField(null);
            host.setAdding(false);
            host.setSelected(manager.getBot(nick));
        } else {
            host.setStatus("Не удалось создать бота", true);
        }
    }

    BotTextField nextTabField(BotTextField current) {
        if (current == nickField) return ipField;
        if (current == ipField) return passField;
        if (current == passField) return nickField;
        return current;
    }
}
