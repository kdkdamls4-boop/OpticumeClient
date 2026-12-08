package dev.opticumeclient.client.modules.visuals;

import dev.opticumeclient.client.modules.Category;
import dev.opticumeclient.client.modules.Module;
import dev.opticumeclient.client.setting.BooleanSetting;
import dev.opticumeclient.client.setting.NumberSetting;
import dev.opticumeclient.client.util.SoundUtil;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.sounds.SoundEvents;

import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/**
 * Quality-of-life chat enhancements:
 * - Stack consecutive duplicate messages with (xN)
 * - Optional [HH:mm:ss] timestamps
 * - Extended chat history beyond vanilla's 100-line cap
 * - Preserve chat history across server/dimension switches
 * - Highlight own username mentions with optional chime
 */
public class BetterChatModule extends Module {
    private static BetterChatModule INSTANCE;
    private static final DateTimeFormatter TS_FMT = DateTimeFormatter.ofPattern("HH:mm:ss");

    private final BooleanSetting stackDuplicates = new BooleanSetting("StackDuplicates", "Объединять повторяющиеся сообщения с (xN)", true);
    private final BooleanSetting timestamps = new BooleanSetting("Timestamps", "Добавлять время [ЧЧ:ММ:СС] перед сообщениями", true);
    private final BooleanSetting infiniteHistory = new BooleanSetting("ExtendHistory", "Увеличить историю чата сверх 100 строк", true);
    private final NumberSetting maxHistory = (NumberSetting) new NumberSetting("MaxHistory", "Максимум строк в истории чата", 1000.0, 100.0, 3000.0, 100.0)
            .visibleWhen(infiniteHistory::isEnabled);
    private final BooleanSetting keepHistoryOnSwitch = new BooleanSetting("KeepHistory", "Не очищать чат при смене мира/сервера", true);
    private final BooleanSetting highlightMentions = new BooleanSetting("Mentions", "Подсвечивать упоминания вашего ника", true);
    private final BooleanSetting mentionSound = (BooleanSetting) new BooleanSetting("MentionSound", "Звуковой сигнал при упоминании ника", false)
            .visibleWhen(highlightMentions::isEnabled);

    public BetterChatModule() {
        super("BetterChat", "Таймстампы, объединение повторов, расширенная история и подсветка упоминаний", Category.VISUALS);
        INSTANCE = this;
        addSetting(stackDuplicates);
        addSetting(timestamps);
        addSetting(infiniteHistory);
        addSetting(maxHistory);
        addSetting(keepHistoryOnSwitch);
        addSetting(highlightMentions);
        addSetting(mentionSound);
    }

    public static BetterChatModule getInstance() {
        return INSTANCE;
    }

    public boolean shouldStackDuplicates() {
        return isEnabled() && stackDuplicates.isEnabled();
    }

    public boolean shouldKeepHistoryOnClear(boolean clearRecent) {
        return isEnabled() && keepHistoryOnSwitch.isEnabled() && !clearRecent;
    }

    public int getMaxHistoryLimit() {
        return (isEnabled() && infiniteHistory.isEnabled()) ? maxHistory.getIntValue() : 100;
    }

    public Component decorateIncoming(Component message) {
        if (!isEnabled() || message == null) {
            return message;
        }
        Component out = message;
        if (highlightMentions.isEnabled() && mc.player != null) {
            String self = mc.player.getName().getString();
            String raw = message.getString();
            if (!self.isBlank() && raw != null && raw.toLowerCase(Locale.ROOT).contains(self.toLowerCase(Locale.ROOT))) {
                MutableComponent badge = Component.literal("★ ").withStyle(ChatFormatting.GOLD);
                out = badge.append(out);
                if (mentionSound.isEnabled()) {
                    SoundUtil.playUiSound(SoundEvents.EXPERIENCE_ORB_PICKUP, 0.45f);
                }
            }
        }
        if (timestamps.isEnabled()) {
            String ts = "[" + LocalTime.now().format(TS_FMT) + "] ";
            out = Component.literal(ts).withStyle(ChatFormatting.DARK_GRAY).append(out);
        }
        return out;
    }
}
