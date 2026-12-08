package dev.opticumeclient.client.modules.other;

import dev.opticumeclient.client.command.CommandDataStore;
import dev.opticumeclient.client.hud.HudAlertBus;
import dev.opticumeclient.client.modules.Category;
import dev.opticumeclient.client.modules.Module;
import dev.opticumeclient.client.setting.BooleanSetting;
import dev.opticumeclient.client.util.ChatUtils;
import dev.opticumeclient.client.util.SoundUtil;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.GameType;

import java.util.Collection;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/**
 * Active staff/moderator/spectator detector with instant toast/chat/sound alerts,
 * AutoDisable integration, and optional emergency /hub escape.
 */
public class AntiStaffModule extends Module {
    public enum AlertKind {
        NONE,
        STAFF,
        STAFF_NEAR
    }

    private static AntiStaffModule INSTANCE;

    private static final String[] STAFF_KEYWORDS = {
            "admin", "moder", "helper", "curator", "owner", "dev", "staff", "support",
            "builder", "yt", "media", "модер", "хелпер", "админ", "куратор", "ст.", "гл."
    };

    private final BooleanSetting detectSpectators = new BooleanSetting("DetectSpectators", "Обнаруживать игроков в режиме наблюдателя", true);
    private final BooleanSetting detectKeywords = new BooleanSetting("DetectKeywords", "Искать префиксы/ники персонала и .staff", true);
    private final BooleanSetting detectNear = new BooleanSetting("DetectNear", "Отдельная тревога когда стафф в прогрузке рядом", true);
    private final BooleanSetting alertToast = new BooleanSetting("AlertToast", "Показывать уведомление в HUD", true);
    private final BooleanSetting alertChat = new BooleanSetting("AlertChat", "Писать предупреждение в чат", true);
    private final BooleanSetting alertSound = new BooleanSetting("AlertSound", "Звуковой сигнал тревоги", true);
    private final BooleanSetting triggerAutoDisable = new BooleanSetting("TriggerAutoDisable", "Вызывать AutoDisable при тревоге рядом", false);
    private final BooleanSetting autoHub = new BooleanSetting("AutoHub", "Отправлять /hub при появлении модератора рядом", false);

    private final Set<String> knownStaff = new HashSet<>();
    private final Set<String> knownNearStaff = new HashSet<>();

    public AntiStaffModule() {
        super("AntiStaff", "Тревога при заходе модераторов, спектаторов или появлении стаффа рядом", Category.OTHER);
        INSTANCE = this;
        addSetting(detectSpectators);
        addSetting(detectKeywords);
        addSetting(detectNear);
        addSetting(alertToast);
        addSetting(alertChat);
        addSetting(alertSound);
        addSetting(triggerAutoDisable);
        addSetting(autoHub);
    }

    public static AntiStaffModule getInstance() {
        return INSTANCE;
    }

    @Override
    public String getDisplaySuffix() {
        return String.valueOf(knownStaff.size());
    }

    @Override
    public void onDisable() {
        knownStaff.clear();
        knownNearStaff.clear();
    }

    @Override
    public void onTick() {
        if (mc.player == null || mc.getConnection() == null) {
            knownStaff.clear();
            knownNearStaff.clear();
            return;
        }

        Set<String> currentStaff = new HashSet<>();
        Set<String> currentNear = new HashSet<>();
        Collection<PlayerInfo> tabList = mc.getConnection().getOnlinePlayers();
        String selfName = mc.player.getName().getString();

        for (PlayerInfo entry : tabList) {
            if (entry.getProfile() == null) continue;
            String name = entry.getProfile().name();
            if (name == null || name.isBlank() || name.equalsIgnoreCase(selfName)) continue;

            boolean isSpec = detectSpectators.isEnabled() && entry.getGameMode() == GameType.SPECTATOR;
            boolean isKeyword = false;
            if (detectKeywords.isEnabled()) {
                isKeyword = CommandDataStore.getInstance().isCustomStaff(name);
                if (!isKeyword) {
                    String display = entry.getTabListDisplayName() != null ? entry.getTabListDisplayName().getString() : name;
                    String lower = (name + " " + display).toLowerCase(Locale.ROOT);
                    for (String kw : STAFF_KEYWORDS) {
                        if (lower.contains(kw)) {
                            isKeyword = true;
                            break;
                        }
                    }
                }
            }

            if (isSpec || isKeyword) {
                currentStaff.add(name);
                boolean near = false;
                if (mc.level != null) {
                    for (Player p : mc.level.players()) {
                        if (p != mc.player && p.getName().getString().equalsIgnoreCase(name)) {
                            near = true;
                            break;
                        }
                    }
                }
                if (near) {
                    currentNear.add(name);
                }

                AlertKind kind = decideAlert(!knownStaff.contains(name), near, detectNear.isEnabled(), knownNearStaff.contains(name));
                if (kind == AlertKind.STAFF_NEAR) {
                    emitAlert("Staff Near!", name + (isSpec ? " [SPEC]" : "") + " появился рядом!", true);
                } else if (kind == AlertKind.STAFF) {
                    emitAlert("AntiStaff", name + (isSpec ? " [SPEC]" : " [STAFF]"), false);
                }
            }
        }

        knownStaff.clear();
        knownStaff.addAll(currentStaff);
        knownNearStaff.clear();
        knownNearStaff.addAll(currentNear);
    }

    public static AlertKind decideAlert(boolean isNewStaff, boolean near, boolean detectNear, boolean alreadyNear) {
        if (near && detectNear && !alreadyNear) {
            return AlertKind.STAFF_NEAR;
        }
        if (isNewStaff) {
            return AlertKind.STAFF;
        }
        return AlertKind.NONE;
    }

    private void emitAlert(String title, String body, boolean highPriority) {
        if (alertToast.isEnabled()) {
            HudAlertBus.getInstance().addCustomAlert(title, body, false);
        }
        if (alertChat.isEnabled()) {
            ChatUtils.sendError(title + ": " + body);
        }
        if (alertSound.isEnabled()) {
            SoundUtil.playUiSound(SoundEvents.NOTE_BLOCK_BELL.value(), highPriority ? 0.9f : 0.6f);
        }
        if (highPriority) {
            if (triggerAutoDisable.isEnabled()) {
                AutoDisableModule.onStaffAlert();
            }
            if (autoHub.isEnabled() && mc.player != null && mc.player.connection != null) {
                mc.player.connection.sendCommand("hub");
            }
        }
    }
}
